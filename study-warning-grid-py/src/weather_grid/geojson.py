from __future__ import annotations

from typing import Any

from shapely import is_valid_reason
from shapely.geometry import MultiPolygon, Polygon, shape
from shapely.geometry import mapping

from .contour import _normalize, _polygonal
from .errors import DataError, GeometryGenerationError
from .models import Palette, ScalarGrid


def parse_clip(raw: dict[str, Any] | None) -> Polygon | MultiPolygon | None:
    if raw is None:
        return None
    if not isinstance(raw, dict):
        raise DataError("invalid-clip", "clip 必须是 GeoJSON Polygon、MultiPolygon 或其 Feature。")
    kind = raw.get("type")
    geometry_value: Any = raw
    if kind == "Feature":
        geometry_value = raw.get("geometry")
        if not isinstance(geometry_value, dict):
            raise DataError("invalid-clip", "clip Feature 没有有效的 geometry。")
        kind = geometry_value.get("type")
    if kind not in {"Polygon", "MultiPolygon"}:
        raise DataError("invalid-clip", "clip 只接受 Polygon、MultiPolygon 或面要素 Feature。")
    try:
        geometry = shape(geometry_value)
    except Exception as exc:
        raise DataError("invalid-clip", "clip 的坐标结构不符合 GeoJSON。") from exc
    if not isinstance(geometry, (Polygon, MultiPolygon)):
        raise DataError("invalid-clip", "clip 只接受面几何。")
    if geometry.is_empty:
        raise DataError("invalid-clip", "clip 的面几何为空。")
    if not geometry.is_valid:
        raise DataError("invalid-clip", f"clip 不是合法面几何：{is_valid_reason(geometry)}")
    minimum_x, minimum_y, maximum_x, maximum_y = geometry.bounds
    if not (
        -180 <= minimum_x <= maximum_x <= 180
        and -90 <= minimum_y <= maximum_y <= 90
    ):
        raise DataError("invalid-clip", "clip 的坐标必须位于 WGS84 经纬度范围内。")
    return geometry


def clip_geometry(
    geometry: Polygon | MultiPolygon | None, clip: Polygon | MultiPolygon | None
) -> Polygon | MultiPolygon | None:
    if geometry is None:
        return None
    candidate = geometry if clip is None else geometry.intersection(clip)
    polygonal = _polygonal(candidate)
    if polygonal is None:
        return None
    normalized = _normalize(polygonal)
    if not normalized.is_valid:
        raise GeometryGenerationError(
            f"裁剪后的色带面无效：{is_valid_reason(normalized)}"
        )
    return normalized


def _lists(value: Any) -> Any:
    if isinstance(value, (tuple, list)):
        return [_lists(item) for item in value]
    if isinstance(value, dict):
        return {key: _lists(item) for key, item in value.items()}
    return value


def build_feature_collection(
    grid: ScalarGrid,
    palette: Palette,
    geometries: list[Polygon | MultiPolygon | None],
    *,
    metadata: dict[str, Any],
) -> dict[str, Any]:
    features: list[dict[str, Any]] = []
    band_summaries: list[dict[str, Any]] = []
    for index, (band, geometry) in enumerate(zip(palette.bands, geometries, strict=True)):
        properties = {
            "bandIndex": index,
            "lower": band.lower,
            "upper": band.upper,
            "color": band.color,
            "label": band.display_label,
        }
        has_geometry = geometry is not None and not geometry.is_empty
        band_summaries.append({"bandIndex": index, "hasGeometry": has_geometry})
        if not has_geometry:
            continue
        features.append(
            {
                "type": "Feature",
                "id": f"band-{index}",
                "properties": properties,
                "geometry": _lists(mapping(geometry)),
            }
        )

    full_metadata: dict[str, Any] = {
        "schemaVersion": 1,
        **metadata,
        "bands": band_summaries,
    }
    return {
        "type": "FeatureCollection",
        "features": features,
        "metadata": full_metadata,
    }
