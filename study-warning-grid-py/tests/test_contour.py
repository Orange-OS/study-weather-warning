from __future__ import annotations

import numpy as np
import pytest
from shapely.geometry import Polygon

from weather_grid.contour import build_band_geometries
from weather_grid.errors import DataError
from weather_grid.geojson import clip_geometry, parse_clip
from weather_grid.models import Palette, PaletteBand
from weather_grid.service import parse_palette
from weather_grid.schemas import PaletteIn


def band(lower, upper, color="#000000"):
    return PaletteBand(lower=lower, upper=upper, color=color)


def total_area(geometries) -> float:
    return sum(geometry.area for geometry in geometries if geometry is not None)


def test_plane_partition_area_and_no_overlap() -> None:
    lon = np.array([0.0, 1.0])
    lat = np.array([0.0, 1.0])
    values = np.array([[0.0, 1.0], [0.0, 1.0]])
    bands = [band(None, 0.25), band(0.25, 0.75), band(0.75, None)]
    geometries = build_band_geometries(lon, lat, values, bands)
    assert all(geometry is not None for geometry in geometries)
    assert total_area(geometries) == pytest.approx(1.0)
    for first in range(len(geometries)):
        for second in range(first + 1, len(geometries)):
            assert geometries[first].intersection(geometries[second]).area == pytest.approx(0.0)
    assert geometries[0].area == pytest.approx(0.25)
    assert geometries[1].area == pytest.approx(0.5)
    assert geometries[2].area == pytest.approx(0.25)


def test_constant_value_at_threshold_belongs_only_to_upper_band() -> None:
    lon = np.array([0.0, 1.0])
    lat = np.array([0.0, 1.0])
    geometries = build_band_geometries(
        lon,
        lat,
        np.ones((2, 2)),
        [band(0.0, 1.0), band(1.0, 2.0)],
    )
    assert geometries[0] is None
    assert isinstance(geometries[1], Polygon)
    assert geometries[1].area == pytest.approx(1.0)


def test_gap_in_palette_remains_unfilled() -> None:
    lon = np.array([0.0, 1.0])
    lat = np.array([0.0, 1.0])
    values = np.array([[0.0, 1.0], [0.0, 1.0]])
    geometries = build_band_geometries(
        lon, lat, values, [band(0.0, 0.4), band(0.6, 1.0)]
    )
    assert total_area(geometries) == pytest.approx(0.8)
    assert total_area(geometries) < 1.0


def test_isolated_peak_creates_a_hole() -> None:
    lon = np.array([0.0, 1.0, 2.0])
    lat = np.array([0.0, 1.0, 2.0])
    values = np.array(
        [
            [0.0, 0.0, 0.0],
            [0.0, 2.0, 0.0],
            [0.0, 0.0, 0.0],
        ]
    )
    low, high = build_band_geometries(lon, lat, values, [band(None, 1.0), band(1.0, None)])
    assert low is not None and high is not None
    low_parts = list(low.geoms) if low.geom_type == "MultiPolygon" else [low]
    assert any(len(part.interiors) > 0 for part in low_parts)
    assert high.area > 0
    assert low.area + high.area == pytest.approx(4.0)


def test_missing_corner_skips_whole_cells() -> None:
    lon = np.array([0.0, 1.0, 2.0, 3.0])
    lat = np.array([0.0, 1.0, 2.0])
    values = np.ones((3, 4))
    values[0, 0] = np.nan
    geometries = build_band_geometries(lon, lat, values, [band(None, None)])
    assert geometries[0] is not None
    assert geometries[0].area == pytest.approx(5.0)


def test_orientation_and_clip_shapes() -> None:
    lon = np.array([0.0, 1.0, 2.0])
    lat = np.array([0.0, 1.0, 2.0])
    values = np.array([[0.0, 0.0, 0.0], [0.0, 2.0, 0.0], [0.0, 0.0, 0.0]])
    low, high = build_band_geometries(lon, lat, values, [band(None, 1.0), band(1.0, None)])
    for geometry in (low, high):
        parts = list(geometry.geoms) if geometry.geom_type == "MultiPolygon" else [geometry]
        for part in parts:
            assert part.exterior.is_ccw
            assert all(not ring.is_ccw for ring in part.interiors)

    clip = parse_clip(
        {
            "type": "Feature",
            "properties": {},
            "geometry": {
                "type": "Polygon",
                "coordinates": [[[0, 0], [1, 0], [1, 2], [0, 2], [0, 0]]],
            },
        }
    )
    clipped_low = clip_geometry(low, clip)
    clipped_high = clip_geometry(high, clip)
    assert clipped_low is not None and clipped_high is not None
    assert clipped_low.area + clipped_high.area == pytest.approx(2.0)
    with pytest.raises(DataError):
        parse_clip({"type": "Point", "coordinates": [0, 0]})
    with pytest.raises(DataError):
        parse_clip(
            {
                "type": "Polygon",
                "coordinates": [[[0, 0], [2, 2], [2, 0], [0, 2], [0, 0]]],
            }
        )


def test_multi_polygon_clip_and_empty_result() -> None:
    clip = parse_clip(
        {
            "type": "MultiPolygon",
            "coordinates": [
                [[[0, 0], [0.4, 0], [0.4, 1], [0, 1], [0, 0]]],
                [[[0.6, 0], [1, 0], [1, 1], [0.6, 1], [0.6, 0]]],
            ],
        }
    )
    plane = Polygon([(0, 0), (1, 0), (1, 1), (0, 1)])
    clipped = clip_geometry(plane, clip)
    assert clipped is not None
    assert clipped.area == pytest.approx(0.8)
    far = parse_clip(
        {
            "type": "Polygon",
            "coordinates": [[[10, 10], [11, 10], [11, 11], [10, 11], [10, 10]]],
        }
    )
    assert clip_geometry(plane, far) is None


def test_palette_open_bounds_are_checked() -> None:
    with pytest.raises(ValueError):
        PaletteIn(
            name="bad",
            bands=[
                {"min": None, "max": 1, "color": "#000000"},
                {"min": None, "max": 2, "color": "#ffffff"},
            ],
        )
    with pytest.raises(ValueError):
        PaletteIn(
            name="overlap",
            bands=[
                {"min": 0, "max": 2, "color": "#000000"},
                {"min": 1, "max": 3, "color": "#ffffff"},
            ],
        )
    parsed = parse_palette(
        PaletteIn(
            name="gap",
            bands=[
                {"min": 0, "max": 1, "color": "#000000"},
                {"min": 2, "max": 3, "color": "#ffffff"},
            ],
        )
    )
    assert isinstance(parsed, Palette)
    assert parsed.bands[1].display_label == "[2, 3)"
