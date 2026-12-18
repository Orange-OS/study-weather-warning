from __future__ import annotations

import pytest

from weather_grid.errors import DataError, LimitError
from weather_grid.schemas import GridSpecIn
from weather_grid.service import build_layout
from weather_grid.settings import Settings


def test_exact_step_multiples_do_not_add_an_extra_node() -> None:
    layout = build_layout(
        GridSpecIn(bbox=(113.95, 37.75, 115.05, 38.6), step=0.05),
        Settings(),
    )
    assert layout.size == (23, 18)
    assert layout.lon[0] == pytest.approx(113.95)
    assert layout.lon[-1] == pytest.approx(115.05)
    assert layout.lat[0] == pytest.approx(37.75)
    assert layout.lat[-1] == pytest.approx(38.6)
    assert layout.step_y == pytest.approx(0.05, abs=1e-12)


def test_non_divisible_step_rounds_up_and_stays_within_requested_spacing() -> None:
    layout = build_layout(
        GridSpecIn(bbox=(0.0, 0.0, 1.0, 0.5), step=(0.3, 0.2)),
        Settings(),
    )
    assert layout.size == (5, 4)
    assert layout.step_x <= 0.3
    assert layout.step_y <= 0.2
    assert layout.lon[-1] == 1.0 and layout.lat[-1] == 0.5


def test_explicit_size_and_limits() -> None:
    layout = build_layout(
        GridSpecIn(bbox=(113.0, 38.0, 114.0, 39.0), size=(4, 5)),
        Settings(),
    )
    assert layout.size == (4, 5)
    with pytest.raises(LimitError):
        build_layout(
            GridSpecIn(bbox=(113.0, 38.0, 114.0, 39.0), size=(100, 100)),
            Settings(max_target_grid_nodes=100),
        )
    with pytest.raises(DataError):
        build_layout(
            GridSpecIn(bbox=(114.0, 38.0, 113.0, 39.0), size=(2, 2)),
            Settings(),
        )
