from __future__ import annotations

import os
from dataclasses import dataclass


def _positive_int(name: str, default: int) -> int:
    raw = os.environ.get(name)
    if raw is None or not raw.strip():
        return default
    try:
        value = int(raw)
    except ValueError as exc:
        raise RuntimeError(f"环境变量 {name} 必须是正整数") from exc
    if value <= 0:
        raise RuntimeError(f"环境变量 {name} 必须是正整数")
    return value


@dataclass(frozen=True)
class Settings:
    max_request_bytes: int = 5_000_000
    max_stations: int = 50_000
    max_input_grid_nodes: int = 500_000
    max_target_grid_nodes: int = 250_000
    max_concurrency: int = max(1, os.cpu_count() or 1)
    max_rbf_global_stations: int = 2_000
    gzip_min_size: int = 1_000
    cors_origins: tuple[str, ...] = ()
    host: str = "0.0.0.0"
    port: int = 8000
    grib_root: str = ""
    max_grib_nodes: int = 20_000
    grib_cache_size: int = 16

    @classmethod
    def from_env(cls) -> "Settings":
        origins = tuple(
            item.strip()
            for item in os.environ.get("WEATHER_GRID_CORS_ORIGINS", "").split(",")
            if item.strip()
        )
        port = _positive_int("WEATHER_GRID_PORT", 8000)
        if port > 65535:
            raise RuntimeError("环境变量 WEATHER_GRID_PORT 超出端口范围")
        return cls(
            max_request_bytes=_positive_int("WEATHER_GRID_MAX_REQUEST_BYTES", 5_000_000),
            max_stations=_positive_int("WEATHER_GRID_MAX_STATIONS", 50_000),
            max_input_grid_nodes=_positive_int("WEATHER_GRID_MAX_INPUT_GRID_NODES", 500_000),
            max_target_grid_nodes=_positive_int("WEATHER_GRID_MAX_TARGET_GRID_NODES", 250_000),
            max_concurrency=_positive_int(
                "WEATHER_GRID_MAX_CONCURRENCY", max(1, os.cpu_count() or 1)
            ),
            max_rbf_global_stations=_positive_int(
                "WEATHER_GRID_MAX_RBF_GLOBAL_STATIONS", 2_000
            ),
            gzip_min_size=_positive_int("WEATHER_GRID_GZIP_MIN_SIZE", 1_000),
            cors_origins=origins,
            host=os.environ.get("WEATHER_GRID_HOST", "0.0.0.0"),
            port=port,
            grib_root=os.environ.get("WEATHER_GRID_GRIB_ROOT", "").strip(),
            max_grib_nodes=_positive_int("WEATHER_GRID_MAX_GRIB_NODES", 20_000),
            grib_cache_size=_positive_int("WEATHER_GRID_GRIB_CACHE_SIZE", 16),
        )
