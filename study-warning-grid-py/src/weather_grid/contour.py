from __future__ import annotations

from collections.abc import Sequence

import numpy as np
from shapely import is_valid_reason, union_all
from shapely.geometry import GeometryCollection, MultiPolygon, Polygon
from shapely.geometry.polygon import orient

from .errors import GeometryGenerationError
from .models import PaletteBand

Vertex = tuple[float, float, float]
_MIN_AREA = 1e-18


def _intersection(first: Vertex, second: Vertex, threshold: float) -> Vertex:
    scalar_delta = second[2] - first[2]
    if scalar_delta == 0:
        return first
    ratio = (threshold - first[2]) / scalar_delta
    return (
        first[0] + ratio * (second[0] - first[0]),
        first[1] + ratio * (second[1] - first[1]),
        threshold,
    )


def _clean(vertices: list[Vertex]) -> list[Vertex]:
    cleaned: list[Vertex] = []
    for vertex in vertices:
        if cleaned:
            previous = cleaned[-1]
            if abs(vertex[0] - previous[0]) <= 1e-12 and abs(vertex[1] - previous[1]) <= 1e-12:
                continue
        cleaned.append(vertex)
    while len(cleaned) > 1:
        first, last = cleaned[0], cleaned[-1]
        if abs(first[0] - last[0]) <= 1e-12 and abs(first[1] - last[1]) <= 1e-12:
            cleaned.pop()
        else:
            break
    return cleaned


def _clip_side(
    vertices: list[Vertex], threshold: float, *, keep_above: bool
) -> list[Vertex]:
    if not vertices:
        return []

    def inside(vertex: Vertex) -> bool:
        if keep_above:
            return vertex[2] >= threshold
        return vertex[2] <= threshold

    output: list[Vertex] = []
    previous = vertices[-1]
    previous_inside = inside(previous)
    for current in vertices:
        current_inside = inside(current)
        if current_inside:
            if not previous_inside:
                output.append(_intersection(previous, current, threshold))
            output.append(current)
        elif previous_inside:
            output.append(_intersection(previous, current, threshold))
        previous = current
        previous_inside = current_inside
    return _clean(output)


def _area(vertices: Sequence[Vertex]) -> float:
    total = 0.0
    for index, vertex in enumerate(vertices):
        following = vertices[(index + 1) % len(vertices)]
        total += vertex[0] * following[1] - following[0] * vertex[1]
    return abs(total) * 0.5


def _clip_triangle_to_band(
    triangle: list[Vertex], band: PaletteBand
) -> Polygon | None:
    values = [vertex[2] for vertex in triangle]
    minimum = min(values)
    maximum = max(values)
    if band.lower is not None and maximum < band.lower:
        return None
    if band.upper is not None and minimum >= band.upper:
        return None

    clipped = triangle
    if band.lower is not None:
        clipped = _clip_side(clipped, band.lower, keep_above=True)
    if band.upper is not None:
        clipped = _clip_side(clipped, band.upper, keep_above=False)
    clipped = _clean(clipped)
    if len(clipped) < 3 or _area(clipped) <= _MIN_AREA:
        return None
    return Polygon([(vertex[0], vertex[1]) for vertex in clipped])


def build_band_geometries(
    lon: np.ndarray,
    lat: np.ndarray,
    values: np.ndarray,
    bands: Sequence[PaletteBand],
) -> list[Polygon | MultiPolygon | None]:
    """按线性三角单元切出色带，返回与 bands 等长的几何列表。"""

    fragments: list[list[Polygon]] = [[] for _ in bands]
    for row in range(len(lat) - 1):
        y0 = float(lat[row])
        y1 = float(lat[row + 1])
        for column in range(len(lon) - 1):
            v00 = float(values[row, column])
            v10 = float(values[row, column + 1])
            v01 = float(values[row + 1, column])
            v11 = float(values[row + 1, column + 1])
            if not (
                np.isfinite(v00) and np.isfinite(v10) and np.isfinite(v01) and np.isfinite(v11)
            ):
                continue
            x0 = float(lon[column])
            x1 = float(lon[column + 1])
            bottom_left = (x0, y0, v00)
            bottom_right = (x1, y0, v10)
            top_left = (x0, y1, v01)
            top_right = (x1, y1, v11)
            if (row + column) % 2 == 0:
                triangles = (
                    (bottom_left, bottom_right, top_right),
                    (bottom_left, top_right, top_left),
                )
            else:
                triangles = (
                    (bottom_left, bottom_right, top_left),
                    (bottom_right, top_right, top_left),
                )
            for corners in triangles:
                triangle = [(x, y, value) for x, y, value in corners]
                for index, band in enumerate(bands):
                    polygon = _clip_triangle_to_band(triangle, band)
                    if polygon is not None:
                        fragments[index].append(polygon)

    results: list[Polygon | MultiPolygon | None] = []
    for index, pieces in enumerate(fragments):
        if not pieces:
            results.append(None)
            continue
        merged = union_all(pieces)
        geometry = _polygonal(merged)
        if geometry is None:
            results.append(None)
            continue
        geometry = _normalize(geometry)
        if not geometry.is_valid:
            raise GeometryGenerationError(
                f"第 {index} 个色带生成的面无效：{is_valid_reason(geometry)}"
            )
        results.append(geometry)
    return results


def _polygonal(geometry) -> Polygon | MultiPolygon | None:
    if geometry is None or geometry.is_empty:
        return None
    if isinstance(geometry, Polygon):
        return geometry if geometry.area > _MIN_AREA else None
    if isinstance(geometry, MultiPolygon):
        parts = [part for part in geometry.geoms if part.area > _MIN_AREA]
        if not parts:
            return None
        return parts[0] if len(parts) == 1 else MultiPolygon(parts)
    if isinstance(geometry, GeometryCollection):
        parts: list[Polygon] = []
        for child in geometry.geoms:
            extracted = _polygonal(child)
            if extracted is None:
                continue
            if isinstance(extracted, Polygon):
                parts.append(extracted)
            else:
                parts.extend(extracted.geoms)
        if not parts:
            return None
        return parts[0] if len(parts) == 1 else MultiPolygon(parts)
    return None


def _normalize(geometry: Polygon | MultiPolygon) -> Polygon | MultiPolygon:
    if isinstance(geometry, Polygon):
        return orient(geometry, sign=1.0)
    return MultiPolygon([orient(part, sign=1.0) for part in geometry.geoms])
