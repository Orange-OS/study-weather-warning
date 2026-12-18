from __future__ import annotations

from dataclasses import dataclass, field
from typing import Any


@dataclass
class ProblemError(Exception):
    """可以直接转换为 RFC problem details 的业务错误。"""

    code: str
    title: str
    detail: str
    status: int = 422
    errors: list[dict[str, Any]] = field(default_factory=list)
    headers: dict[str, str] = field(default_factory=dict)

    def __post_init__(self) -> None:
        super().__init__(self.detail)

    def to_problem(self) -> dict[str, Any]:
        body: dict[str, Any] = {
            "type": f"urn:weather-grid:{self.code}",
            "title": self.title,
            "status": self.status,
            "detail": self.detail,
        }
        if self.errors:
            body["errors"] = self.errors
        return body


class DataError(ProblemError):
    def __init__(self, code: str, detail: str, *, errors: list[dict[str, Any]] | None = None) -> None:
        super().__init__(
            code=code,
            title="请求数据不符合要求",
            detail=detail,
            status=422,
            errors=errors or [],
        )


class LimitError(ProblemError):
    def __init__(self, code: str, detail: str) -> None:
        super().__init__(code=code, title="请求超出服务限制", detail=detail, status=413)


class BusyError(ProblemError):
    def __init__(self) -> None:
        super().__init__(
            code="busy",
            title="计算任务已满",
            detail="当前同时计算的请求数已达到上限，请稍后重试。",
            status=429,
            headers={"Retry-After": "1"},
        )


class GeometryGenerationError(ProblemError):
    def __init__(self, detail: str) -> None:
        super().__init__(
            code="geometry-generation-failed",
            title="色斑几何生成失败",
            detail=detail,
            status=500,
        )
