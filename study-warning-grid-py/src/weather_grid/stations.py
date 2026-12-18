from __future__ import annotations

from typing import Any

import numpy as np
from pyproj import CRS, Transformer
from scipy.interpolate import (
    CloughTocher2DInterpolator,
    LinearNDInterpolator,
    RBFInterpolator,
)
from scipy.spatial import Delaunay, QhullError, cKDTree

from .errors import DataError
from .models import GridLayout
from .schemas import CubicIn, IdwIn, LinearIn, NearestIn, RbfIn

EXACT_DISTANCE_METERS = 1e-9


def _transform(
    transformer: Transformer, lon: np.ndarray, lat: np.ndarray
) -> tuple[np.ndarray, np.ndarray]:
    flat_lon = np.asarray(lon, dtype=float).ravel()
    flat_lat = np.asarray(lat, dtype=float).ravel()
    if len(flat_lon) == 1:
        x, y = transformer.transform(float(flat_lon[0]), float(flat_lat[0]))
        return np.asarray([x], dtype=float), np.asarray([y], dtype=float)
    x, y = transformer.transform(flat_lon, flat_lat)
    return np.asarray(x, dtype=float), np.asarray(y, dtype=float)


def _project(
    sample_lon: np.ndarray, sample_lat: np.ndarray, target: GridLayout
) -> tuple[np.ndarray, np.ndarray]:
    center_lon = float(np.mean(sample_lon))
    center_lat = float(np.mean(sample_lat))
    crs = CRS.from_proj4(
        f"+proj=aeqd +lat_0={center_lat:.12f} +lon_0={center_lon:.12f} "
        "+datum=WGS84 +units=m +no_defs"
    )
    transformer = Transformer.from_crs("EPSG:4326", crs, always_xy=True)
    sx, sy = _transform(transformer, sample_lon, sample_lat)
    grid_lon, grid_lat = np.meshgrid(target.lon, target.lat)
    tx, ty = _transform(transformer, grid_lon, grid_lat)
    source = np.column_stack((sx, sy))
    targets = np.column_stack((tx, ty))
    if not np.isfinite(source).all() or not np.isfinite(targets).all():
        raise DataError("projection-failed", "站点或目标网格的坐标投影后出现非有限值。")
    return source, targets


def _triangulate(points: np.ndarray, purpose: str) -> Delaunay:
    centered = points - points.mean(axis=0)
    if len(points) < 3 or np.linalg.matrix_rank(centered) < 2:
        raise DataError(
            "degenerate-stations",
            f"{purpose}需要至少三个不共线的站点。",
        )
    try:
        return Delaunay(points)
    except QhullError as exc:
        raise DataError(
            "degenerate-stations",
            f"{purpose}需要至少三个不共线的站点。",
        ) from exc


def _hull_mask(triangulation: Delaunay, targets: np.ndarray) -> np.ndarray:
    return triangulation.find_simplex(targets) >= 0


def _idw_row(distances: np.ndarray, values: np.ndarray, power: float) -> float:
    if distances.size == 0:
        return float("nan")
    exact = distances <= EXACT_DISTANCE_METERS
    if exact.any():
        return float(values[np.argmin(distances)])
    minimum = float(distances.min())
    weights = (minimum / distances) ** power
    total = float(weights.sum())
    if total == 0.0:
        return float(values[np.argmin(distances)])
    return float(np.dot(weights, values) / total)


def _idw_matrix(
    distances: np.ndarray, indices: np.ndarray, values: np.ndarray, power: float
) -> np.ndarray:
    rows, k = distances.shape
    safe_indices = np.where(np.isfinite(distances), indices, 0)
    sampled = values[safe_indices] if len(values) else np.full_like(distances, np.nan)
    result = np.full(rows, np.nan)
    finite = np.isfinite(distances)
    has_any = finite.any(axis=1)
    if not has_any.any():
        return result
    exact = finite & (distances <= EXACT_DISTANCE_METERS)
    has_exact = exact.any(axis=1)
    if has_exact.any():
        nearest = np.argmin(np.where(finite, distances, np.inf), axis=1)
        result[has_exact] = sampled[has_exact, nearest[has_exact]]
    calculate = has_any & ~has_exact
    if calculate.any():
        d = distances[calculate]
        v = sampled[calculate]
        minimum = np.min(np.where(np.isfinite(d), d, np.inf), axis=1)[:, None]
        with np.errstate(divide="ignore", invalid="ignore", over="ignore"):
            weights = np.where(np.isfinite(d) & (d > 0), (minimum / d) ** power, 0.0)
        totals = weights.sum(axis=1)
        weighted = (weights * np.nan_to_num(v, nan=0.0)).sum(axis=1)
        ok = totals > 0
        calc_result = result[calculate]
        calc_result[ok] = weighted[ok] / totals[ok]
        result[calculate] = calc_result
    return result


def _interpolate_idw(
    points: np.ndarray,
    values: np.ndarray,
    targets: np.ndarray,
    active: np.ndarray,
    model: IdwIn,
) -> np.ndarray:
    result = np.full(len(targets), np.nan)
    if not len(active):
        return result
    selected = targets[active]
    count = len(points)
    radius_m = None if model.searchRadiusKm is None else model.searchRadiusKm * 1000.0

    if model.neighbors is not None:
        tree = cKDTree(points)
        k = min(model.neighbors, count)
        distances, indices = tree.query(
            selected,
            k=k,
            distance_upper_bound=np.inf if radius_m is None else radius_m,
            workers=-1,
        )
        distances = np.asarray(distances, dtype=float).reshape(len(selected), k)
        indices = np.asarray(indices).reshape(len(selected), k)
        if radius_m is not None:
            distances = np.where((distances <= radius_m) & np.isfinite(distances), distances, np.inf)
        result[active] = _idw_matrix(distances, indices, values, model.power)
        return result

    if radius_m is not None:
        tree = cKDTree(points)
        neighborhoods = tree.query_ball_point(selected, radius_m, workers=-1)
        computed = np.full(len(selected), np.nan)
        for row, neighbors in enumerate(neighborhoods):
            if not neighbors:
                continue
            idx = np.asarray(neighbors, dtype=int)
            distances = np.hypot(
                selected[row, 0] - points[idx, 0], selected[row, 1] - points[idx, 1]
            )
            computed[row] = _idw_row(distances, values[idx], model.power)
        result[active] = computed
        return result

    max_elements = 2_000_000
    chunk = max(1, min(len(selected), max_elements // max(1, count)))
    computed = np.full(len(selected), np.nan)
    for start in range(0, len(selected), chunk):
        stop = min(start + chunk, len(selected))
        delta_x = selected[start:stop, None, 0] - points[None, :, 0]
        delta_y = selected[start:stop, None, 1] - points[None, :, 1]
        distances = np.hypot(delta_x, delta_y)
        indices = np.broadcast_to(np.arange(count), distances.shape)
        computed[start:stop] = _idw_matrix(distances, indices, values, model.power)
    result[active] = computed
    return result


def _nearest(
    points: np.ndarray,
    values: np.ndarray,
    targets: np.ndarray,
    active: np.ndarray,
    model: NearestIn,
) -> np.ndarray:
    result = np.full(len(targets), np.nan)
    if not len(active):
        return result
    tree = cKDTree(points)
    radius_m = None if model.searchRadiusKm is None else model.searchRadiusKm * 1000.0
    distances, indices = tree.query(targets[active], k=1, workers=-1)
    computed = values[np.asarray(indices, dtype=int)]
    if radius_m is not None:
        computed = np.where(np.asarray(distances) <= radius_m, computed, np.nan)
    result[active] = computed
    return result


def _rbf(
    points: np.ndarray,
    values: np.ndarray,
    targets: np.ndarray,
    active: np.ndarray,
    model: RbfIn,
    global_limit: int,
) -> np.ndarray:
    result = np.full(len(targets), np.nan)
    count = len(points)
    neighbors = None if model.neighbors is None else min(model.neighbors, count)
    if model.neighbors is not None and model.neighbors < 3:
        raise DataError("invalid-rbf-neighbors", "rbf 的 neighbors 至少为 3。")
    is_global = neighbors is None or neighbors >= count
    if is_global and count > global_limit:
        raise DataError(
            "rbf-too-many-stations",
            f"全量 rbf 最多接收 {global_limit} 个站点；请提供 neighbors 使用局部模式。",
        )
    if not len(active):
        return result
    kwargs: dict[str, Any] = {
        "kernel": model.kernel,
        "smoothing": float(model.smoothing),
    }
    if model.epsilon is not None:
        kwargs["epsilon"] = float(model.epsilon)
    if not is_global:
        kwargs["neighbors"] = neighbors
    try:
        interpolator = RBFInterpolator(points, values, **kwargs)
        computed = np.asarray(interpolator(targets[active]), dtype=float)
    except (ValueError, np.linalg.LinAlgError) as exc:
        raise DataError(
            "rbf-solve-failed",
            "rbf 方程组求解失败，请调整 kernel、smoothing、epsilon 或 neighbors。",
        ) from exc
    if np.isinf(computed).any() or np.isnan(computed).any():
        raise DataError(
            "rbf-non-finite",
            "rbf 在部分目标节点产生了非有限值，请检查站点取值范围和插值参数。",
        )
    result[active] = computed
    return result


def interpolate_stations(
    sample_lon: np.ndarray,
    sample_lat: np.ndarray,
    sample_values: np.ndarray,
    target: GridLayout,
    model: NearestIn | IdwIn | LinearIn | CubicIn | RbfIn,
    *,
    max_rbf_global_stations: int = 2_000,
) -> np.ndarray:
    """把离散站点插值到目标网格，返回形状为 (lat, lon) 的数组。"""

    sample_lon = np.asarray(sample_lon, dtype=float)
    sample_lat = np.asarray(sample_lat, dtype=float)
    sample_values = np.asarray(sample_values, dtype=float)
    count = len(sample_values)
    if count < 1:
        raise DataError("no-stations", "至少需要一个有效站点。")
    coordinates = set(zip(sample_lon.tolist(), sample_lat.tolist(), strict=True))
    if len(coordinates) != count:
        raise DataError("duplicate-stations", "站点经纬度不能重复。")

    points, targets = _project(sample_lon, sample_lat, target)
    extrapolate = bool(getattr(model, "extrapolate", False))

    needs_triangulation = isinstance(model, (LinearIn, CubicIn, RbfIn)) or not extrapolate
    triangulation = None
    if needs_triangulation:
        purpose = (
            "线性或三次插值"
            if isinstance(model, (LinearIn, CubicIn))
            else "该插值模式"
        )
        if isinstance(model, RbfIn):
            purpose = "rbf 插值"
        geodetic = np.column_stack((sample_lon, sample_lat))
        geodetic = geodetic - geodetic.mean(axis=0)
        if count < 3 or np.linalg.matrix_rank(geodetic) < 2:
            raise DataError(
                "degenerate-stations",
                f"{purpose}需要至少三个不共线的站点。",
            )
        triangulation = _triangulate(points, purpose)

    allowed = np.ones(len(targets), dtype=bool)
    if not extrapolate and triangulation is not None:
        allowed = _hull_mask(triangulation, targets)
    active = np.flatnonzero(allowed)
    flat = np.full(len(targets), np.nan)

    if isinstance(model, NearestIn):
        flat = _nearest(points, sample_values, targets, active, model)
    elif isinstance(model, IdwIn):
        flat = _interpolate_idw(points, sample_values, targets, active, model)
    elif isinstance(model, (LinearIn, CubicIn)):
        assert triangulation is not None
        if not len(active):
            raise DataError(
                "empty-coverage",
                "目标网格与站点凸包没有交集，请扩大站点范围或检查 bbox。",
            )
        try:
            if isinstance(model, LinearIn):
                interpolator = LinearNDInterpolator(triangulation, sample_values, fill_value=np.nan)
            else:
                interpolator = CloughTocher2DInterpolator(
                    triangulation,
                    sample_values,
                    fill_value=np.nan,
                    tol=1e-10,
                    maxiter=1000,
                    rescale=False,
                )
            computed = np.asarray(interpolator(targets[active]), dtype=float)
        except (QhullError, ValueError, np.linalg.LinAlgError) as exc:
            raise DataError(
                "triangulation-interpolation-failed",
                "三角网的插值计算失败，请检查站点分布和观测值。",
            ) from exc
        if not np.isfinite(computed).all():
            raise DataError(
                "triangulation-non-finite",
                "三角网内有目标节点没有得到有限值，请检查站点分布。",
            )
        flat[active] = computed
    elif isinstance(model, RbfIn):
        flat = _rbf(
            points,
            sample_values,
            targets,
            active,
            model,
            max_rbf_global_stations,
        )
    else:  # pragma: no cover - 类型联合在调用前已经收窄
        raise TypeError("未知的站点插值方法")

    return flat.reshape(len(target.lat), len(target.lon))
