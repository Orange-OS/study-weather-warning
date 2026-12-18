from __future__ import annotations

import argparse
from collections.abc import Sequence

import uvicorn

from .settings import Settings


def main(argv: Sequence[str] | None = None) -> None:
    settings = Settings.from_env()
    parser = argparse.ArgumentParser(
        prog="weather-grid", description="启动网格插值与色斑 GeoJSON HTTP 服务"
    )
    parser.add_argument("--host", default=settings.host, help="监听地址")
    parser.add_argument("--port", type=int, default=settings.port, help="监听端口")
    parser.add_argument("--workers", type=int, default=1, help="Uvicorn 进程数")
    parser.add_argument("--reload", action="store_true", help="开发时监听代码变化")
    args = parser.parse_args(argv)
    if not 1 <= args.port <= 65535:
        parser.error("--port 必须在 1 到 65535 之间")
    if args.workers < 1:
        parser.error("--workers 必须是正整数")
    uvicorn.run(
        "weather_grid.api:app",
        host=args.host,
        port=args.port,
        workers=args.workers,
        reload=args.reload,
    )
