from __future__ import annotations

import math
import threading
from collections import OrderedDict
from pathlib import Path
from typing import Any

import numpy as np

from .errors import DataError, LimitError, ProblemError
from .schemas import GribFieldRequest
from .settings import Settings

_CACHE: "OrderedDict[tuple[Any, ...], dict[str, Any]]" = OrderedDict()
_CACHE_LOCK = threading.Lock()

_STEP_UNIT_HOURS = {
    "s": 1.0 / 3600.0,
    "m": 1.0 / 60.0,
    "h": 1.0,
    "hour": 1.0,
    "hours": 1.0,
    "d": 24.0,
    "day": 24.0,
    "days": 24.0,
    "3h": 3.0,
    "6h": 6.0,
    "12h": 12.0,
}

_STEP_UNIT_CODES = {
    0: 1.0 / 60.0,
    1: 1.0,
    2: 24.0,
    10: 3.0,
    11: 6.0,
    12: 12.0,
}


def _resolve_path(root: str, relative: str) -> Path:
    if not root:
        raise ProblemError(
            code="grib-not-configured",
            title="GRIB 数据目录尚未配置",
            detail="请设置 WEATHER_GRID_GRIB_ROOT 后再读取网格文件。",
            status=503,
        )
    base = Path(root).resolve()
    raw = relative.replace("\\", "/")
    candidate = (base / raw).resolve()
    try:
        candidate.relative_to(base)
    except ValueError as exc:
        raise DataError("grib-path-invalid", "网格文件路径超出数据目录。") from exc
    if not candidate.is_file():
        raise _not_found("网格文件不存在或已清理。")
    return candidate


def _not_found(detail: str) -> ProblemError:
    return ProblemError(
        code="grib-field-not-found",
        title="网格场不存在",
        detail=detail,
        status=404,
    )


def _get_flag(handle: Any, key: str) -> int:
    import eccodes

    try:
        return int(eccodes.codes_get_long(handle, key))
    except Exception:
        return 0


def _step_hours(handle: Any) -> float | None:
    import eccodes

    raw = float(eccodes.codes_get_double(handle, "step"))
    try:
        unit = str(eccodes.codes_get_string(handle, "stepUnits")).strip().lower()
    except Exception:
        unit = "h"
    factor = _STEP_UNIT_HOURS.get(unit)
    if factor is None:
        try:
            code = int(eccodes.codes_get_long(handle, "indicatorOfUnitOfTimeRange"))
            factor = _STEP_UNIT_CODES.get(code)
        except Exception:
            factor = None
    if factor is None:
        return None
    return raw * factor


def _grid_increment(handle: Any, key: str, first: float, last: float, count: int) -> float:
    import eccodes

    try:
        value = float(eccodes.codes_get_double(handle, key))
        if math.isfinite(value) and abs(value) > 1e-12:
            return abs(value)
    except Exception:
        pass
    if count > 1:
        return abs(last - first) / (count - 1)
    raise DataError("grib-grid-invalid", "无法确定规则经纬网的格距。")


def _normalize_lon(value: np.ndarray) -> np.ndarray:
    return ((value + 180.0) % 360.0) - 180.0


def clip_regular_grid(
    values: np.ndarray,
    nx: int,
    ny: int,
    lat1: float,
    lon1: float,
    dlat: float,
    dlon: float,
    bbox: list[float],
    max_nodes: int,
) -> dict[str, Any]:
    """把行优先的规则经纬网裁剪为南起、西起且经纬度升序的子网格。"""
    if values.size != nx * ny:
        raise DataError("grib-grid-invalid", "GRIB 场数据量与网格尺寸不一致。")
    west, south, east, north = bbox
    lats = lat1 + np.arange(ny, dtype=np.float64) * dlat
    lons = _normalize_lon(lon1 + np.arange(nx, dtype=np.float64) * dlon)

    row_idx = np.where((lats >= south - 1e-9) & (lats <= north + 1e-9))[0]
    col_candidates = np.where((lons >= west - 1e-9) & (lons <= east + 1e-9))[0]
    if row_idx.size == 0 or col_candidates.size == 0:
        raise _not_found("查询范围内没有落在网格节点上的数据。")

    row_idx = row_idx[np.argsort(lats[row_idx], kind="stable")]
    col_candidates = col_candidates[np.argsort(lons[col_candidates], kind="stable")]
    col_idx: list[int] = []
    seen_lon: list[float] = []
    for index in col_candidates:
        lon = float(lons[index])
        if seen_lon and abs(lon - seen_lon[-1]) < 1e-6:
            continue
        seen_lon.append(lon)
        col_idx.append(int(index))
    if not col_idx:
        raise _not_found("查询范围内没有可用的网格列。")

    out_lats = lats[row_idx]
    out_lons = lons[np.asarray(col_idx)]
    if out_lats.size > 1:
        diffs = np.diff(out_lats)
        if float(np.max(np.abs(diffs - diffs.mean()))) > 1e-3:
            raise DataError("grib-grid-unsupported", "GRIB 纬度序列不是等距规则网格。")
        out_dlat = float(diffs.mean())
    else:
        out_dlat = abs(dlat)
    if out_lons.size > 1:
        diffs = np.diff(out_lons)
        if float(np.max(np.abs(diffs - diffs.mean()))) > 1e-3:
            raise DataError("grib-grid-unsupported", "GRIB 经度序列不是等距规则网格。")
        out_dlon = float(diffs.mean())
    else:
        out_dlon = abs(dlon)

    node_count = int(out_lats.size * out_lons.size)
    if node_count > max_nodes:
        raise LimitError(
            "grib-query-too-dense",
            f"查询范围包含 {node_count} 个网格节点，超过上限 {max_nodes}。",
        )

    matrix = values.reshape(ny, nx)[np.ix_(row_idx, np.asarray(col_idx))]
    flat: list[float | None] = []
    valid = matrix[np.isfinite(matrix)]
    for value in matrix.reshape(-1):
        number = float(value)
        flat.append(None if not math.isfinite(number) else round(number, 5))
    return {
        "nx": int(out_lons.size),
        "ny": int(out_lats.size),
        "west": round(float(out_lons[0]), 6),
        "south": round(float(out_lats[0]), 6),
        "east": round(float(out_lons[-1]), 6),
        "north": round(float(out_lats[-1]), 6),
        "dlon": round(out_dlon, 6),
        "dlat": round(out_dlat, 6),
        "values": flat,
        "min": float(valid.min()) if valid.size else None,
        "max": float(valid.max()) if valid.size else None,
        "validCount": int(valid.size),
    }


def _decode(path: Path, request: GribFieldRequest, settings: Settings) -> dict[str, Any]:
    import eccodes

    wanted_step = float(request.step)
    with path.open("rb") as handle_file:
        matched_offset: int | None = None
        while True:
            offset = handle_file.tell()
            handle = eccodes.codes_grib_new_from_file(handle_file, headers_only=True)
            if handle is None:
                raise _not_found(f"文件中没有找到 {request.shortName} 在 +{request.step}h 的场。")
            try:
                short_name = str(eccodes.codes_get_string(handle, "shortName"))
                if short_name == request.shortName:
                    step_hours = _step_hours(handle)
                    if step_hours is not None and abs(step_hours - wanted_step) <= 1e-6:
                        matched_offset = offset
                        break
            finally:
                eccodes.codes_release(handle)

        # 头扫描只跳过数据不取值，命中后再从该消息起点完整解码一个场
        handle_file.seek(matched_offset)
        handle = eccodes.codes_grib_new_from_file(handle_file)
        if handle is None:
            raise _not_found(f"文件中没有找到 {request.shortName} 在 +{request.step}h 的场。")
        try:
            short_name = str(eccodes.codes_get_string(handle, "shortName"))
            step_hours = _step_hours(handle)
            if short_name != request.shortName or step_hours is None or abs(step_hours - wanted_step) > 1e-6:
                raise DataError("grib-multi-field-unsupported", "暂不支持一个 GRIB 消息内包含多个场。")
            grid_type = str(eccodes.codes_get_string(handle, "gridType"))
            if grid_type not in {"regular_ll", "regular_ll_sfc_grib2"}:
                raise DataError("grib-grid-unsupported", f"暂不支持 {grid_type} 网格。")
            if _get_flag(handle, "jPointsAreConsecutive") or _get_flag(
                handle, "alternativeRowScanning"
            ):
                raise DataError("grib-grid-unsupported", "暂不支持按列存储或交替行扫描的 GRIB 网格。")

            nx = int(eccodes.codes_get_long(handle, "Nx"))
            ny = int(eccodes.codes_get_long(handle, "Ny"))
            lat1 = float(eccodes.codes_get_double(handle, "latitudeOfFirstGridPointInDegrees"))
            lon1 = float(eccodes.codes_get_double(handle, "longitudeOfFirstGridPointInDegrees"))
            lat2 = float(eccodes.codes_get_double(handle, "latitudeOfLastGridPointInDegrees"))
            lon2 = float(eccodes.codes_get_double(handle, "longitudeOfLastGridPointInDegrees"))
            dlon_mag = _grid_increment(handle, "iDirectionIncrementInDegrees", lon1, lon2, nx)
            dlat_mag = _grid_increment(handle, "jDirectionIncrementInDegrees", lat1, lat2, ny)
            dlon = -dlon_mag if _get_flag(handle, "iScansNegatively") else dlon_mag
            dlat = dlat_mag if _get_flag(handle, "jScansPositively") else -dlat_mag

            try:
                eccodes.codes_set_double(handle, "missingValue", float("nan"))
            except Exception:
                pass
            raw = np.asarray(eccodes.codes_get_values(handle), dtype=np.float64)
            try:
                missing = float(eccodes.codes_get_double(handle, "missingValue"))
            except Exception:
                missing = None
            if missing is not None and math.isfinite(missing):
                raw[np.isclose(raw, missing, rtol=0.0, atol=0.0)] = np.nan
            raw[np.abs(raw) > 1e30] = np.nan
            return clip_regular_grid(
                raw,
                nx,
                ny,
                lat1,
                lon1,
                dlat,
                dlon,
                request.bbox,
                settings.max_grib_nodes,
            )
        finally:
            eccodes.codes_release(handle)


def read_grib_field(request: GribFieldRequest, settings: Settings) -> dict[str, Any]:
    path = _resolve_path(settings.grib_root, request.path)
    stat = path.stat()
    key = (
        str(path),
        stat.st_mtime_ns,
        stat.st_size,
        request.shortName,
        request.step,
        tuple(request.bbox),
    )
    with _CACHE_LOCK:
        cached = _CACHE.get(key)
        if cached is not None:
            _CACHE.move_to_end(key)
            return cached
    try:
        result = _decode(path, request, settings)
    except ProblemError:
        raise
    except Exception as exc:  # noqa: BLE001 - ecCodes 抛出的底层错误类型较多
        raise ProblemError(
            code="grib-decode-failed",
            title="GRIB 文件解码失败",
            detail="网格文件损坏或格式不受支持，请查看服务日志。",
            status=500,
        ) from exc
    with _CACHE_LOCK:
        _CACHE[key] = result
        while len(_CACHE) > settings.grib_cache_size:
            _CACHE.popitem(last=False)
    return result
