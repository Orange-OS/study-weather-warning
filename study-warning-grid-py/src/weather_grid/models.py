from __future__ import annotations

from dataclasses import dataclass
from typing import Any

import numpy as np


@dataclass(frozen=True)
class GridLayout:
    west: float
    south: float
    east: float
    north: float
    lon: np.ndarray
    lat: np.ndarray

    @property
    def size(self) -> tuple[int, int]:
        return len(self.lon), len(self.lat)

    @property
    def step_x(self) -> float:
        return float(self.lon[1] - self.lon[0]) if len(self.lon) > 1 else 0.0

    @property
    def step_y(self) -> float:
        return float(self.lat[1] - self.lat[0]) if len(self.lat) > 1 else 0.0


@dataclass(frozen=True)
class ScalarGrid:
    layout: GridLayout
    values: np.ndarray

    def __post_init__(self) -> None:
        expected = (len(self.layout.lat), len(self.layout.lon))
        if self.values.shape != expected:
            raise ValueError("标量场形状与网格不一致")
        if np.isinf(self.values).any():
            raise ValueError("标量场含无穷值")

    @property
    def valid_nodes(self) -> int:
        return int(np.isfinite(self.values).sum())


@dataclass(frozen=True)
class PaletteBand:
    lower: float | None
    upper: float | None
    color: str
    label: str | None = None

    @property
    def display_label(self) -> str:
        if self.label:
            return self.label
        if self.lower is None and self.upper is None:
            return "全部"
        if self.lower is None:
            return f"< {self.upper:g}"
        if self.upper is None:
            return f">= {self.lower:g}"
        return f"[{self.lower:g}, {self.upper:g})"


@dataclass(frozen=True)
class Palette:
    name: str
    unit: str | None
    bands: tuple[PaletteBand, ...]


@dataclass(frozen=True)
class ComputationResult:
    geojson: dict[str, Any]
