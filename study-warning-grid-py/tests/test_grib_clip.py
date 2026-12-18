from __future__ import annotations

import numpy as np
import pytest

from weather_grid.errors import DataError, LimitError, ProblemError
from weather_grid.grib import clip_regular_grid


def test_clip_reorders_north_first_source_to_south_up():
    # 3 行（北→南）×4 列（西→东），行 0 是最北
    values = np.arange(12, dtype=float).reshape(3, 4)
    result = clip_regular_grid(
        values, 4, 3, lat1=90.0, lon1=100.0, dlat=-0.25, dlon=0.25,
        bbox=[100.1, 40.1, 102.9, 89.9], max_nodes=100,
    )
    assert (result["nx"], result["ny"]) == (3, 2)
    assert (result["south"], result["north"]) == (89.5, 89.75)
    assert result["west"] == 100.25
    # 最南一行在最前，列从西到东
    assert result["values"] == [9.0, 10.0, 11.0, 5.0, 6.0, 7.0]
    assert result["validCount"] == 6


def test_clip_keeps_missing_values_as_null():
    values = np.array([1.0, np.nan, 3.0, 4.0]).reshape(2, 2)
    result = clip_regular_grid(
        values, 2, 2, lat1=38.5, lon1=113.0, dlat=-0.25, dlon=0.25,
        bbox=[112.9, 37.9, 113.4, 38.6], max_nodes=100,
    )
    assert result["values"][0] == 3.0
    assert result["values"][1] == 4.0
    assert result["values"][2] == 1.0
    assert result["values"][3] is None
    assert result["validCount"] == 3


def test_clip_handles_longitude_wrap_around_180():
    lon1 = 178.0
    lons = np.arange(16, dtype=float)
    # 经度 178..181.75，归一化后 -180..-178.25 与 178..179.75
    values = lons.reshape(1, 16)
    result = clip_regular_grid(
        values, 16, 1, lat1=38.0, lon1=lon1, dlat=0.25, dlon=0.25,
        bbox=[178.1, 37.9, 179.6, 38.1], max_nodes=100,
    )
    assert result["west"] == 178.25
    assert [v for v in result["values"]] == [1.0, 2.0, 3.0, 4.0, 5.0, 6.0]


def test_clip_rejects_too_many_nodes():
    values = np.zeros((20, 20))
    with pytest.raises(LimitError):
        clip_regular_grid(
            values, 20, 20, lat1=39.0, lon1=113.0, dlat=-0.25, dlon=0.25,
            bbox=[112.0, 34.0, 118.0, 40.0], max_nodes=50,
        )


def test_clip_returns_404_problem_when_bbox_has_no_nodes():
    values = np.zeros((2, 2))
    with pytest.raises(ProblemError) as info:
        clip_regular_grid(
            values, 2, 2, lat1=39.0, lon1=113.0, dlat=-0.25, dlon=0.25,
            bbox=[120.0, 30.0, 121.0, 31.0], max_nodes=100,
        )
    assert info.value.status == 404
    assert isinstance(info.value, ProblemError)


def test_clip_rejects_value_count_mismatch():
    with pytest.raises(DataError):
        clip_regular_grid(
            np.zeros(5), 2, 3, lat1=39.0, lon1=113.0, dlat=-0.25, dlon=0.25,
            bbox=[112.0, 38.0, 114.0, 40.0], max_nodes=100,
        )
