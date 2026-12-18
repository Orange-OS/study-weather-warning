from __future__ import annotations

import asyncio
import json
import logging
from contextlib import asynccontextmanager
from typing import Any

from fastapi import FastAPI, Request
from fastapi.exceptions import RequestValidationError
from fastapi.middleware.gzip import GZipMiddleware
from fastapi.responses import JSONResponse, Response
from fastapi.middleware.cors import CORSMiddleware
from starlette.concurrency import run_in_threadpool
from starlette.exceptions import HTTPException as StarletteHTTPException
from starlette.types import ASGIApp, Message, Receive, Scope, Send

from . import __version__
from .errors import BusyError, ProblemError
from .schemas import FilledContoursRequest
from .schemas import GribFieldRequest
from .service import compute_field
from .settings import Settings
from .grib import read_grib_field

logger = logging.getLogger("weather_grid.api")


def _problem_response(problem: ProblemError) -> JSONResponse:
    return JSONResponse(
        problem.to_problem(),
        status_code=problem.status,
        headers=problem.headers or None,
        media_type="application/problem+json",
    )


def _oversized_response(limit: int) -> Response:
    body = {
        "type": "urn:weather-grid:request-too-large",
        "title": "请求超出服务限制",
        "status": 413,
        "detail": f"请求正文最多 {limit} 字节。",
    }
    return Response(
        content=json.dumps(body, ensure_ascii=False).encode("utf-8"),
        status_code=413,
        media_type="application/problem+json",
        headers={"Connection": "close"},
    )


class BodySizeLimitMiddleware:
    """限制请求正文大小，同时为下游缓存已读取的正文。"""

    def __init__(self, app: ASGIApp, max_bytes: int) -> None:
        self.app = app
        self.max_bytes = max_bytes

    async def __call__(self, scope: Scope, receive: Receive, send: Send) -> None:
        if scope["type"] != "http" or scope.get("method") in {"GET", "HEAD", "OPTIONS"}:
            await self.app(scope, receive, send)
            return
        declared = None
        for name, value in scope.get("headers", []):
            if name.lower() == b"content-length":
                try:
                    declared = int(value)
                except ValueError:
                    declared = None
                break
        if declared is not None and declared > self.max_bytes:
            await _oversized_response(self.max_bytes)(scope, receive, send)
            return

        chunks: list[bytes] = []
        total = 0
        more_body = True
        while more_body:
            message: Message = await receive()
            if message["type"] == "http.disconnect":
                return
            if message["type"] != "http.request":
                continue
            chunk = message.get("body", b"")
            total += len(chunk)
            if total > self.max_bytes:
                await _oversized_response(self.max_bytes)(scope, receive, send)
                return
            chunks.append(chunk)
            more_body = bool(message.get("more_body", False))

        body = b"".join(chunks)
        delivered = False

        async def replay() -> Message:
            nonlocal delivered
            if not delivered:
                delivered = True
                return {"type": "http.request", "body": body, "more_body": False}
            return await receive()

        await self.app(scope, replay, send)


def _validation_problem(exc: RequestValidationError) -> ProblemError:
    fields: list[dict[str, Any]] = []
    for error in exc.errors():
        location = ".".join(str(item) for item in error.get("loc", ()))
        fields.append(
            {
                "path": location,
                "type": error.get("type", "validation_error"),
                "message": error.get("msg", "字段校验失败"),
            }
        )
    return ProblemError(
        code="invalid-request",
        title="请求参数校验失败",
        detail="请求结构或字段值不符合接口约定，请查看 errors。",
        status=422,
        errors=fields,
    )


def create_app(settings: Settings | None = None) -> FastAPI:
    settings = settings or Settings.from_env()

    @asynccontextmanager
    async def lifespan(application: FastAPI):
        application.state.compute_slots = asyncio.Semaphore(settings.max_concurrency)
        yield

    app = FastAPI(
        title="网格插值与色斑 GeoJSON 服务",
        version=__version__,
        description=(
            "接收离散站点或规则网格的 JSON，按所选方法插值到目标经纬网，"
            "再按请求中的色阶生成分带着色的 GeoJSON。"
        ),
        lifespan=lifespan,
    )

    @app.exception_handler(ProblemError)
    async def handle_problem(_: Request, exc: ProblemError) -> JSONResponse:
        return _problem_response(exc)

    @app.exception_handler(RequestValidationError)
    async def handle_validation(_: Request, exc: RequestValidationError) -> JSONResponse:
        return _problem_response(_validation_problem(exc))

    @app.exception_handler(StarletteHTTPException)
    async def handle_http(_: Request, exc: StarletteHTTPException) -> JSONResponse:
        titles = {404: "接口不存在", 405: "请求方法不支持"}
        return _problem_response(
            ProblemError(
                code=f"http-{exc.status_code}",
                title=titles.get(exc.status_code, "HTTP 请求错误"),
                detail=str(exc.detail),
                status=exc.status_code,
                headers=exc.headers or {},
            )
        )

    @app.exception_handler(Exception)
    async def handle_unexpected(_: Request, exc: Exception) -> JSONResponse:
        logger.exception(
            "未预期的计算或序列化故障",
            exc_info=(type(exc), exc, exc.__traceback__),
        )
        return _problem_response(
            ProblemError(
                code="internal-error",
                title="服务内部错误",
                detail="请求处理过程中发生了未预期的错误。",
                status=500,
            )
        )

    @app.get("/healthz", tags=["service"], summary="进程存活检查")
    async def healthz() -> dict[str, str]:
        return {"status": "ok", "version": __version__}

    @app.post(
        "/api/v1/filled-contours",
        response_class=Response,
        responses={
            200: {
                "description": "分带着色的 GeoJSON FeatureCollection",
                "content": {"application/geo+json": {"schema": {"type": "object"}}},
            },
            413: {"description": "请求超出服务限制"},
            422: {"description": "请求结构或数据语义错误"},
            429: {"description": "同时计算的请求数已达上限"},
        },
        tags=["contours"],
        summary="插值并生成色斑 GeoJSON",
    )
    async def filled_contours(
        payload: FilledContoursRequest, request: Request
    ) -> Response:
        slots: asyncio.Semaphore = request.app.state.compute_slots
        if slots.locked():
            raise BusyError()
        await slots.acquire()
        try:
            result = await run_in_threadpool(compute_field, payload, settings)
        finally:
            slots.release()
        content = json.dumps(
            result.geojson,
            ensure_ascii=False,
            allow_nan=False,
            separators=(",", ":"),
        ).encode("utf-8")
        return Response(content=content, media_type="application/geo+json")

    @app.post(
        "/api/v1/grib/field",
        tags=["grib"],
        summary="读取 GRIB2 文件中的一个网格场",
        responses={
            200: {"description": "规则子网格与数值数组"},
            404: {"description": "文件或要素时次不存在"},
            413: {"description": "查询网格节点数超出上限"},
            422: {"description": "参数或网格格式不符合要求"},
        },
    )
    async def grib_field(payload: GribFieldRequest, request: Request) -> JSONResponse:
        slots: asyncio.Semaphore = request.app.state.compute_slots
        if slots.locked():
            raise BusyError()
        await slots.acquire()
        try:
            result = await run_in_threadpool(read_grib_field, payload, settings)
        finally:
            slots.release()
        return JSONResponse(result)

    # 后加入的中间件包在外层。压缩先处理业务响应，跨域最后补上响应头。
    app.add_middleware(BodySizeLimitMiddleware, max_bytes=settings.max_request_bytes)
    app.add_middleware(GZipMiddleware, minimum_size=settings.gzip_min_size)
    if settings.cors_origins:
        app.add_middleware(
            CORSMiddleware,
            allow_origins=list(settings.cors_origins),
            allow_methods=["GET", "POST", "OPTIONS"],
            allow_headers=["Content-Type", "Accept", "Accept-Encoding"],
        )
    return app


app = create_app()
