from __future__ import annotations

import numpy as np
import pytest

from weather_grid.errors import DataError
from weather_grid.models import GridLayout
from weather_grid.regrid import regrid, source_grid
from weather_grid.schemas import (
    BilinearIn,
    CubicIn,
    GridSource,
    IdwIn,
    LinearIn,
    NearestIn,
    RbfIn,
)
from weather_grid.stations import _project, interpolate_stations


def make_layout(lon: np.ndarray, lat: np.ndarray) -> GridLayout:
    return GridLayout(
        west=float(lon[0]),
        south=float(lat[0]),
        east=float(lon[-1]),
        north=float(lat[-1]),
        lon=np.asarray(lon, dtype=float),
        lat=np.asarray(lat, dtype=float),
    )


FOUR = (
    np.array([113.2, 114.8, 113.2, 114.8]),
    np.array([37.7, 37.7, 38.4, 38.4]),
)
TARGET = make_layout(np.linspace(113.3, 114.7, 7), np.linspace(37.8, 38.3, 5))


@pytest.mark.parametrize("model", [LinearIn(case="linear"), CubicIn(case="cubic")])
def test_triangulation_methods_reproduce_affine_field(model) -> None:
    points, targets = _project(FOUR[0], FOUR[1], TARGET)
    values = 0.002 * points[:, 0] + 0.003 * points[:, 1] + 5.0
    grid = interpolate_stations(
        *FOUR, values, TARGET, model, max_rbf_global_stations=100
    )
    expected = (0.002 * targets[:, 0] + 0.003 * targets[:, 1] + 5.0).reshape(grid.shape)
    np.testing.assert_allclose(grid, expected, atol=1e-5)


def test_linear_masks_outside_hull() -> None:
    layout = make_layout(np.array([112.0, 113.0, 114.0]), np.array([37.0, 38.0, 39.0]))
    grid = interpolate_stations(
        *FOUR,
        np.array([1.0, 2.0, 3.0, 4.0]),
        layout,
        LinearIn(case="linear"),
        max_rbf_global_stations=100,
    )
    assert np.isnan(grid[0, 0])
    assert np.isnan(grid[-1, 0])


def test_nearest_takes_value_and_honors_radius() -> None:
    lon = np.array([114.0, 114.0, 114.0])
    lat = np.array([38.0, 38.5, 40.0])
    source = make_layout(np.linspace(113.5, 115.0, 2), np.linspace(37.5, 40.5, 2))
    grid = interpolate_stations(
        np.array([114.0]),
        np.array([38.0]),
        np.array([7.5]),
        source,
        NearestIn(case="nearest", extrapolate=True),
        max_rbf_global_stations=100,
    )
    assert np.isfinite(grid).all()
    assert set(np.unique(grid)) == {7.5}

    nearby = make_layout(np.array([114.0, 114.01]), np.array([38.0, 38.01]))
    limited = interpolate_stations(
        np.array([114.0]),
        np.array([38.0]),
        np.array([7.5]),
        nearby,
        NearestIn(case="nearest", searchRadiusKm=0.5, extrapolate=True),
        max_rbf_global_stations=100,
    )
    assert limited[0, 0] == 7.5
    assert np.isnan(limited[-1, -1])


def test_idw_keeps_exact_station_value_and_radius() -> None:
    target = make_layout(np.array([114.0, 115.0]), np.array([38.0, 39.0]))
    grid = interpolate_stations(
        np.array([114.0]),
        np.array([38.0]),
        np.array([21.0]),
        target,
        IdwIn(case="idw", power=2, extrapolate=True),
        max_rbf_global_stations=100,
    )
    assert grid[0, 0] == 21.0
    assert grid[1, 1] == 21.0

    restricted = interpolate_stations(
        np.array([114.0]),
        np.array([38.0]),
        np.array([21.0]),
        target,
        IdwIn(case="idw", power=2, searchRadiusKm=1, extrapolate=True),
        max_rbf_global_stations=100,
    )
    assert restricted[0, 0] == 21.0
    assert np.isnan(restricted[1, 1])


def test_idw_neighbors_and_radius_share_candidate_set() -> None:
    target = make_layout(np.array([114.05]), np.array([38.05]))
    lon = np.array([114.0, 114.1, 114.2])
    lat = np.array([38.0, 38.0, 38.0])
    grid = interpolate_stations(
        lon,
        lat,
        np.array([1.0, 2.0, 99.0]),
        target,
        IdwIn(
            case="idw",
            power=2,
            neighbors=1,
            searchRadiusKm=30,
            extrapolate=True,
        ),
        max_rbf_global_stations=100,
    )
    assert grid.size == 1
    assert np.isfinite(grid[0, 0])


def test_idw_masks_outside_hull_by_default() -> None:
    layout = make_layout(np.array([113.0, 115.0]), np.array([37.5, 38.5]))
    values = np.array([1.0, 2.0, 3.0, 4.0])
    masked = interpolate_stations(*FOUR, values, layout, IdwIn(case="idw"))
    assert np.isnan(masked[0, 0])
    allowed = interpolate_stations(
        *FOUR, values, layout, IdwIn(case="idw", extrapolate=True)
    )
    assert np.isfinite(allowed).all()


def test_rbf_interpolates_without_smoothing_and_smooths_when_asked() -> None:
    unit = make_layout(
        np.array([113.2, 114.8]),
        np.array([37.7, 38.4]),
    )
    values = np.array([1.0, 2.5, -1.0, 4.0])
    exact = interpolate_stations(
        *FOUR, values, unit, RbfIn(case="rbf", extrapolate=True)
    )
    np.testing.assert_allclose(exact, np.array([[1.0, 2.5], [-1.0, 4.0]]), atol=1e-8)
    smoothed = interpolate_stations(
        *FOUR,
        values,
        unit,
        RbfIn(case="rbf", smoothing=1e10, extrapolate=True),
    )
    assert not np.allclose(smoothed, exact)
    local = interpolate_stations(
        *FOUR,
        values,
        unit,
        RbfIn(case="rbf", neighbors=3, extrapolate=True),
    )
    assert np.isfinite(local).all()


def test_rbf_global_limit_and_epsilon_kernel() -> None:
    layout = make_layout(np.array([114.0]), np.array([38.0]))
    with pytest.raises(DataError, match="rbf"):
        interpolate_stations(
            *FOUR,
            np.arange(4.0),
            layout,
            RbfIn(case="rbf", extrapolate=True),
            max_rbf_global_stations=2,
        )
    grid = interpolate_stations(
        *FOUR,
        np.arange(4.0),
        layout,
        RbfIn(
            case="rbf",
            kernel="gaussian",
            epsilon=1e-5,
            neighbors=3,
            extrapolate=True,
        ),
    )
    assert grid.shape == (1, 1) and np.isfinite(grid[0, 0])


def test_bad_station_inputs_are_reported() -> None:
    layout = make_layout(np.array([114.0]), np.array([38.0]))
    with pytest.raises(DataError, match="重复"):
        interpolate_stations(
            np.array([114.0, 114.0]),
            np.array([38.0, 38.0]),
            np.array([1.0, 2.0]),
            layout,
            NearestIn(case="nearest", extrapolate=True),
        )
    with pytest.raises(DataError, match="共线"):
        interpolate_stations(
            np.array([113.0, 114.0, 115.0]),
            np.array([38.0, 38.0, 38.0]),
            np.array([1.0, 2.0, 3.0]),
            layout,
            LinearIn(case="linear"),
        )
    with pytest.raises(DataError):
        interpolate_stations(
            np.array([114.0]),
            np.array([38.0]),
            np.array([1.0]),
            layout,
            IdwIn(case="idw"),
        )


def test_bilinear_reproduces_affine_field_and_handles_nan() -> None:
    lon = np.array([113.0, 113.5, 114.0])
    lat = np.array([38.0, 38.5, 39.0])
    lon_mesh, lat_mesh = np.meshgrid(lon, lat)
    values = 2.0 * lon_mesh + 3.0 * lat_mesh + 1.0
    target = make_layout(
        np.linspace(113.1, 113.9, 5), np.linspace(38.1, 38.9, 4)
    )
    result = regrid(lon, lat, values, target, BilinearIn(case="bilinear"))
    expected_lon, expected_lat = np.meshgrid(target.lon, target.lat)
    np.testing.assert_allclose(result, 2.0 * expected_lon + 3.0 * expected_lat + 1.0)

    with_nan = values.copy()
    with_nan[1, 1] = np.nan
    nan_target = make_layout(
        np.array([113.0, 113.2, 113.9]),
        np.array([38.0, 38.25, 39.0]),
    )
    result_nan = regrid(lon, lat, with_nan, nan_target, BilinearIn(case="bilinear"))
    assert np.isnan(result_nan).any()
    assert result_nan[0, 0] == pytest.approx(values[0, 0])
    assert np.isnan(result_nan[1, 1])


@pytest.mark.parametrize("method", ["nearest", "bilinear"])
def test_descending_source_axes_and_out_of_bounds(method: str) -> None:
    lon = np.array([114.0, 113.5, 113.0])
    lat = np.array([39.0, 38.5, 38.0])
    values = np.array([[2.0, 1.0, 0.0], [2.0, 1.0, 0.0], [2.0, 1.0, 0.0]])
    source = GridSource(
        type="grid",
        lon=lon.tolist(),
        lat=lat.tolist(),
        values=values.tolist(),
    )
    normalized_lon, normalized_lat, normalized_values = source_grid(source)
    assert normalized_lon[0] == 113.0 and normalized_lat[0] == 38.0
    assert normalized_values[0, -1] == 2.0
    target = make_layout(np.array([112.9, 113.5, 114.1]), np.array([38.0, 38.5]))
    model = BilinearIn(case="bilinear") if method == "bilinear" else NearestIn(case="nearest")
    result = regrid(normalized_lon, normalized_lat, normalized_values, target, model)
    assert np.isnan(result[:, 0]).all()


def test_grid_source_validation_and_method_parameters() -> None:
    source = GridSource(
        type="grid",
        lon=[113.0, 114.0],
        lat=[38.0, 39.0],
        values=[[1.0, None], [3.0, 4.0]],
    )
    lon, lat, values = source_grid(source)
    target = make_layout(np.array([113.0, 113.9, 114.0]), np.array([38.0, 39.0]))
    nearest = regrid(lon, lat, values, target, NearestIn(case="nearest"))
    assert nearest[0, 0] == 1.0 and np.isnan(nearest[0, 1])
    with pytest.raises(DataError, match="nearest"):
        regrid(
            lon,
            lat,
            values,
            target,
            NearestIn(case="nearest", searchRadiusKm=1),
        )
    broken = GridSource(
        type="grid",
        lon=[113.0, 114.0],
        lat=[38.0, 39.0],
        values=[[1.0, 2.0], [2.0]],
    )
    with pytest.raises(DataError, match="列"):
        source_grid(broken)
