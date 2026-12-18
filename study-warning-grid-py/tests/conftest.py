from __future__ import annotations

from copy import deepcopy

import pytest
from fastapi.testclient import TestClient

from weather_grid.api import create_app
from weather_grid.settings import Settings


def station_payload(method: str = "linear") -> dict:
    interpolation: dict = {"case": method}
    if method == "idw":
        interpolation.update(power=2, searchRadiusKm=500)
    return {
        "source": {
            "type": "stations",
            "points": [
                {"id": "sw", "lon": 113.5, "lat": 38.0, "value": 0.0},
                {"id": "se", "lon": 114.5, "lat": 38.0, "value": 1.0},
                {"id": "nw", "lon": 113.5, "lat": 39.0, "value": 1.0},
                {"id": "ne", "lon": 114.5, "lat": 39.0, "value": 2.0},
            ],
        },
        "grid": {"bbox": [113.7, 38.1, 114.3, 38.9], "step": 0.3},
        "interpolation": interpolation,
        "palette": {
            "name": "linear-test",
            "unit": "u",
            "bands": [
                {"min": None, "max": 1.0, "color": "#4575b4"},
                {"min": 1.0, "max": None, "color": "#d73027"},
            ],
        },
    }


@pytest.fixture
def payload() -> dict:
    return deepcopy(station_payload())


@pytest.fixture
def client():
    settings = Settings(max_concurrency=4, gzip_min_size=1)
    with TestClient(create_app(settings), raise_server_exceptions=False) as test_client:
        yield test_client
