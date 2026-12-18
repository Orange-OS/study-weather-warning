from __future__ import annotations

import numpy as np

from .errors import DataError
from .models import GridLayout
from .schemas import BilinearIn, GridSource, NearestIn


def source_grid(source: GridSource) -> tuple[np.ndarray, np.ndarray, np.ndarray]:
    lon = np.asarray(source.lon, dtype=float)
    lat = np.asarray(source.lat, dtype=float)
    values: list[list[float | None]] = source.values
    if len(values) != len(lat):
        raise DataError(
            "grid-row-count",
            "values 的行数必须等于 lat 的节点数。",
        )
    for index, row in enumerate(values):
        if len(row) != len(lon):
            raise DataError(
                "grid-column-count",
                f"values 第 {index} 行有 {len(row)} 列，应等于 lon 的 {len(lon)} 个节点。",
            )
    array = np.array(
        [[np.nan if item is None else item for item in row] for row in values],
        dtype=float,
    )

    def ascending(axis: np.ndarray, name: str) -> tuple[np.ndarray, bool]:
        differences = np.diff(axis)
        if np.all(differences > 0):
            return axis, False
        if np.all(differences < 0):
            return axis[::-1].copy(), True
        raise DataError(
            f"grid-{name}-axis",
            f"{name} 必须严格递增或严格递减，不能重复。",
        )

    lon, reversed_lon = ascending(lon, "lon")
    lat, reversed_lat = ascending(lat, "lat")
    if reversed_lat:
        array = array[::-1, :]
    if reversed_lon:
        array = array[:, ::-1]
    return lon.copy(), lat.copy(), np.ascontiguousarray(array)


def regrid(
    lon: np.ndarray,
    lat: np.ndarray,
    values: np.ndarray,
    target: GridLayout,
    model: NearestIn | BilinearIn,
) -> np.ndarray:
    if isinstance(model, NearestIn) and (
        model.searchRadiusKm is not None or model.extrapolate
    ):
        raise DataError(
            "grid-nearest-options",
            "网格来源的 nearest 只按源节点取最近值，不接受 searchRadiusKm 或 extrapolate。",
        )
    target_lon, target_lat = np.meshgrid(target.lon, target.lat)
    inside = (
        (target_lon >= lon[0])
        & (target_lon <= lon[-1])
        & (target_lat >= lat[0])
        & (target_lat <= lat[-1])
    )
    if isinstance(model, NearestIn):
        position_lon = np.searchsorted(lon, target_lon, side="left")
        high_lon = np.clip(position_lon, 0, len(lon) - 1)
        low_lon = np.clip(position_lon - 1, 0, len(lon) - 1)
        choose_low_lon = np.abs(target_lon - lon[low_lon]) <= np.abs(
            lon[high_lon] - target_lon
        )
        index_lon = np.where(choose_low_lon, low_lon, high_lon)

        position_lat = np.searchsorted(lat, target_lat, side="left")
        high_lat = np.clip(position_lat, 0, len(lat) - 1)
        low_lat = np.clip(position_lat - 1, 0, len(lat) - 1)
        choose_low_lat = np.abs(target_lat - lat[low_lat]) <= np.abs(
            lat[high_lat] - target_lat
        )
        index_lat = np.where(choose_low_lat, low_lat, high_lat)
        computed = values[index_lat, index_lon].astype(float, copy=True)
        computed[~inside] = np.nan
        return computed

    if len(lon) < 2 or len(lat) < 2:
        raise DataError(
            "bilinear-source-size",
            "双线性插值要求 lon 和 lat 都至少有两个节点。",
        )
    index_lon = np.clip(
        np.searchsorted(lon, target_lon, side="right") - 1, 0, len(lon) - 2
    )
    index_lat = np.clip(
        np.searchsorted(lat, target_lat, side="right") - 1, 0, len(lat) - 2
    )
    fraction_lon = (target_lon - lon[index_lon]) / (lon[index_lon + 1] - lon[index_lon])
    fraction_lat = (target_lat - lat[index_lat]) / (lat[index_lat + 1] - lat[index_lat])

    corners = (
        (values[index_lat, index_lon], (1.0 - fraction_lon) * (1.0 - fraction_lat)),
        (values[index_lat, index_lon + 1], fraction_lon * (1.0 - fraction_lat)),
        (values[index_lat + 1, index_lon], (1.0 - fraction_lon) * fraction_lat),
        (values[index_lat + 1, index_lon + 1], fraction_lon * fraction_lat),
    )
    computed = np.zeros(target_lon.shape, dtype=float)
    missing = np.zeros(target_lon.shape, dtype=bool)
    for corner_values, weights in corners:
        used = weights > 0.0
        missing |= used & ~np.isfinite(corner_values)
        computed += np.where(used & np.isfinite(corner_values), weights * corner_values, 0.0)
    computed[missing | ~inside] = np.nan
    return computed
