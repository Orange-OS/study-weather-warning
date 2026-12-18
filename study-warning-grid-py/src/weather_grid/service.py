from __future__ import annotations

import math
from typing import Any

import numpy as np

from .contour import build_band_geometries
from .errors import DataError, LimitError
from .geojson import build_feature_collection, clip_geometry, parse_clip
from .models import ComputationResult, GridLayout, Palette, PaletteBand, ScalarGrid
from .regrid import regrid, source_grid
from .schemas import (
    BilinearIn,
    FilledContoursRequest,
    GridSource,
    GridSpecIn,
    NearestIn,
    RbfIn,
    StationsSource,
)
from .settings import Settings
from .stations import interpolate_stations


def _cells(span: float, requested_step: float) -> int:
    raw = span / requested_step
    nearest = max(1, int(round(raw)))
    if math.isclose(raw, nearest, rel_tol=1e-12, abs_tol=1e-12):
        cells = nearest
    else:
        cells = max(1, int(math.ceil(raw)))
    actual = span / cells
    if actual > requested_step and not math.isclose(
        actual, requested_step, rel_tol=1e-12, abs_tol=0.0
    ):
        cells += 1
    return cells


def build_layout(spec: GridSpecIn, settings: Settings) -> GridLayout:
    west, south, east, north = (float(value) for value in spec.bbox)
    if not (-180 <= west < east <= 180 and -90 <= south < north <= 90):
        raise DataError(
            "invalid-grid-bounds",
            "bbox 必须满足 -180 <= west < east <= 180 和 -90 <= south < north <= 90；不支持跨日期变更线。",
        )
    if spec.size is not None:
        nx, ny = spec.size
        if nx * ny > settings.max_target_grid_nodes:
            raise LimitError(
                "target-grid-too-large",
                f"目标网格最多 {settings.max_target_grid_nodes} 个节点，请求为 {nx * ny} 个。",
            )
    else:
        assert spec.step is not None
        if isinstance(spec.step, tuple):
            requested_x, requested_y = (float(value) for value in spec.step)
        else:
            requested_x = requested_y = float(spec.step)
        nx = _cells(east - west, requested_x) + 1
        ny = _cells(north - south, requested_y) + 1
        if nx * ny > settings.max_target_grid_nodes:
            raise LimitError(
                "target-grid-too-large",
                f"目标网格最多 {settings.max_target_grid_nodes} 个节点，按当前步长需要 {nx * ny} 个。",
            )
    return GridLayout(
        west=west,
        south=south,
        east=east,
        north=north,
        lon=np.linspace(west, east, nx, dtype=float),
        lat=np.linspace(south, north, ny, dtype=float),
    )


def parse_palette(palette) -> Palette:
    return Palette(
        name=palette.name,
        unit=palette.unit,
        bands=tuple(
            PaletteBand(
                lower=None if item.min is None else float(item.min),
                upper=None if item.max is None else float(item.max),
                color=item.color,
                label=item.label,
            )
            for item in palette.bands
        ),
    )


def _effective_interpolation(model, source_type: str) -> dict[str, Any]:
    data = model.model_dump()
    if source_type == "stations":
        allow = bool(getattr(model, "extrapolate", False))
        data["coverage"] = "target-grid" if allow else "stations-convex-hull"
    else:
        data["coverage"] = "source-grid-extent"
    return data


def compute_field(request: FilledContoursRequest, settings: Settings) -> ComputationResult:
    source = request.source
    model = request.interpolation
    clip = parse_clip(request.clip)
    palette = parse_palette(request.palette)
    layout = build_layout(request.grid, settings)

    if isinstance(source, StationsSource):
        if isinstance(model, BilinearIn):
            raise DataError(
                "method-source-mismatch",
                "bilinear 只适用于 grid 来源；站点来源请选择 nearest、idw、linear、cubic 或 rbf。",
            )
        if len(source.points) > settings.max_stations:
            raise LimitError(
                "too-many-stations",
                f"一次请求最多接收 {settings.max_stations} 个站点，请求为 {len(source.points)} 个。",
            )
        if isinstance(model, RbfIn) and model.neighbors is not None and model.neighbors < 3:
            raise DataError("invalid-rbf-neighbors", "rbf 的 neighbors 至少为 3。")
        sample_lon = np.asarray([point.lon for point in source.points], dtype=float)
        sample_lat = np.asarray([point.lat for point in source.points], dtype=float)
        sample_values = np.asarray([point.value for point in source.points], dtype=float)
        values = interpolate_stations(
            sample_lon,
            sample_lat,
            sample_values,
            layout,
            model,
            max_rbf_global_stations=settings.max_rbf_global_stations,
        )
    elif isinstance(source, GridSource):
        if not isinstance(model, (NearestIn, BilinearIn)):
            raise DataError(
                "method-source-mismatch",
                "grid 来源只支持 nearest 和 bilinear。",
            )
        node_count = len(source.lon) * len(source.lat)
        if node_count > settings.max_input_grid_nodes:
            raise LimitError(
                "input-grid-too-large",
                f"输入网格最多 {settings.max_input_grid_nodes} 个节点，请求为 {node_count} 个。",
            )
        lon, lat, source_values = source_grid(source)
        values = regrid(lon, lat, source_values, layout, model)
    else:  # pragma: no cover
        raise TypeError("未知的数据源")

    grid = ScalarGrid(layout=layout, values=np.asarray(values, dtype=float))
    raw_geometries = build_band_geometries(layout.lon, layout.lat, grid.values, palette.bands)
    geometries = [clip_geometry(geometry, clip) for geometry in raw_geometries]
    metadata: dict[str, Any] = {
        "sourceType": source.type,
        "interpolation": _effective_interpolation(model, source.type),
        "grid": {
            "bbox": [layout.west, layout.south, layout.east, layout.north],
            "size": list(layout.size),
            "step": [layout.step_x, layout.step_y],
            "validNodes": grid.valid_nodes,
            "totalNodes": len(layout.lon) * len(layout.lat),
        },
        "palette": {"name": palette.name, "unit": palette.unit},
    }
    geojson = build_feature_collection(grid, palette, geometries, metadata=metadata)
    return ComputationResult(geojson=geojson)
