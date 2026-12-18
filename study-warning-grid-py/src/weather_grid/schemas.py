from __future__ import annotations

import re
from typing import Annotated, Any, Literal

from pydantic import BaseModel, ConfigDict, Field, field_validator, model_validator

FiniteFloat = Annotated[float, Field(allow_inf_nan=False)]
PositiveFloat = Annotated[float, Field(gt=0, allow_inf_nan=False)]
NonNegativeFloat = Annotated[float, Field(ge=0, allow_inf_nan=False)]
Longitude = Annotated[float, Field(ge=-180, le=180, allow_inf_nan=False)]
Latitude = Annotated[float, Field(ge=-90, le=90, allow_inf_nan=False)]


class RequestModel(BaseModel):
    model_config = ConfigDict(extra="forbid")


class StationIn(RequestModel):
    id: str | None = None
    lon: Longitude
    lat: Latitude
    value: FiniteFloat


class StationsSource(RequestModel):
    type: Literal["stations"]
    points: list[StationIn] = Field(min_length=1)


class GridSource(RequestModel):
    type: Literal["grid"]
    lon: list[Longitude] = Field(min_length=1)
    lat: list[Latitude] = Field(min_length=1)
    values: list[list[FiniteFloat | None]]


class GridSpecIn(RequestModel):
    bbox: tuple[FiniteFloat, FiniteFloat, FiniteFloat, FiniteFloat]
    step: PositiveFloat | tuple[PositiveFloat, PositiveFloat] | None = None
    size: tuple[int, int] | None = None

    @model_validator(mode="after")
    def exactly_one_density(self) -> "GridSpecIn":
        if (self.step is None) == (self.size is None):
            raise ValueError("step 与 size 必须且只能给出一个")
        if self.size is not None and min(self.size) < 2:
            raise ValueError("size 的两个节点数都至少为 2")
        return self


class NearestIn(RequestModel):
    case: Literal["nearest"]
    searchRadiusKm: PositiveFloat | None = None
    extrapolate: bool = False


class IdwIn(RequestModel):
    case: Literal["idw"]
    power: PositiveFloat = 2.0
    searchRadiusKm: PositiveFloat | None = None
    neighbors: Annotated[int, Field(ge=1)] | None = None
    extrapolate: bool = False


class LinearIn(RequestModel):
    case: Literal["linear"]


class CubicIn(RequestModel):
    case: Literal["cubic"]


RbfKernel = Literal[
    "thin_plate_spline",
    "linear",
    "cubic",
    "quintic",
    "multiquadric",
    "inverse_multiquadric",
    "inverse_quadratic",
    "gaussian",
]

EPSILON_KERNELS = frozenset(
    {"multiquadric", "inverse_multiquadric", "inverse_quadratic", "gaussian"}
)


class RbfIn(RequestModel):
    case: Literal["rbf"]
    kernel: RbfKernel = "thin_plate_spline"
    smoothing: NonNegativeFloat = 0.0
    epsilon: PositiveFloat | None = None
    neighbors: Annotated[int, Field(ge=1)] | None = None
    extrapolate: bool = False

    @model_validator(mode="after")
    def epsilon_matches_kernel(self) -> "RbfIn":
        if self.epsilon is not None and self.kernel not in EPSILON_KERNELS:
            raise ValueError(f"epsilon 只适用于核函数 {', '.join(sorted(EPSILON_KERNELS))}")
        return self


class BilinearIn(RequestModel):
    case: Literal["bilinear"]


InterpolationIn = Annotated[
    NearestIn | IdwIn | LinearIn | CubicIn | RbfIn | BilinearIn,
    Field(discriminator="case"),
]


HEX_COLOR = re.compile(r"^#[0-9a-fA-F]{6}$")


class BandIn(RequestModel):
    min: FiniteFloat | None = None
    max: FiniteFloat | None = None
    color: str
    label: str | None = None

    @field_validator("color")
    @classmethod
    def valid_color(cls, value: str) -> str:
        if not HEX_COLOR.fullmatch(value):
            raise ValueError("color 必须是 #rrggbb")
        return value


class PaletteIn(RequestModel):
    name: str = Field(min_length=1)
    unit: str | None = None
    bands: list[BandIn] = Field(min_length=1)

    @model_validator(mode="after")
    def ordered_disjoint_bands(self) -> "PaletteIn":
        previous_upper: float | None = None
        for index, band in enumerate(self.bands):
            if band.min is None and index != 0:
                raise ValueError("只有首带的下界可以为 null")
            if band.max is None and index != len(self.bands) - 1:
                raise ValueError("只有末带的上界可以为 null")
            if band.min is not None and band.max is not None and band.min >= band.max:
                raise ValueError(f"第 {index} 带的下界必须小于上界")
            if band.min is None and band.max is None and len(self.bands) != 1:
                raise ValueError("同时开放的色带只能单独存在")
            if index > 0:
                assert band.min is not None and previous_upper is not None
                if band.min < previous_upper:
                    raise ValueError(f"第 {index} 带与前一带重叠")
            previous_upper = band.max
        return self


class FilledContoursRequest(RequestModel):
    source: StationsSource | GridSource = Field(discriminator="type")
    grid: GridSpecIn
    interpolation: InterpolationIn
    palette: PaletteIn
    clip: dict[str, Any] | None = None


class GribFieldRequest(RequestModel):
    """读取合并 GRIB2 文件中的一个场，返回查询范围内的规则子网格。"""

    path: str = Field(min_length=1, max_length=600)
    shortName: str = Field(min_length=1, max_length=40, pattern=r"^[A-Za-z0-9_]+$")
    step: int = Field(ge=0, le=24 * 60)
    bbox: list[FiniteFloat] = Field(min_length=4, max_length=4)

    @field_validator("bbox")
    @classmethod
    def _check_bbox(cls, value: list[float]) -> list[float]:
        west, south, east, north = value
        if not (-180 <= west < east <= 180):
            raise ValueError("bbox 经度需满足 -180 <= west < east <= 180")
        if not (-90 <= south < north <= 90):
            raise ValueError("bbox 纬度需满足 -90 <= south < north <= 90")
        return value
