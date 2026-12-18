from __future__ import annotations

import copy
import json
import threading

import pytest
from fastapi.testclient import TestClient
from shapely.geometry import shape

import weather_grid.api as api_module
from weather_grid.api import create_app
from weather_grid.settings import Settings


def post(client: TestClient, payload: dict):
    return client.post("/api/v1/filled-contours", json=payload)


def test_station_request_returns_valid_geojson_and_is_repeatable(client, payload) -> None:
    first = post(client, payload)
    assert first.status_code == 200
    assert first.headers["content-type"].startswith("application/geo+json")
    body = first.json()
    assert body["type"] == "FeatureCollection"
    assert len(body["features"]) == 2
    assert body["metadata"]["schemaVersion"] == 1
    assert body["metadata"]["sourceType"] == "stations"
    assert body["metadata"]["grid"]["size"] == [3, 4]
    assert body["metadata"]["interpolation"]["case"] == "linear"
    assert body["metadata"]["interpolation"]["coverage"] == "stations-convex-hull"
    for feature in body["features"]:
        geometry = shape(feature["geometry"])
        assert geometry.is_valid and geometry.area > 0
        assert geometry.geom_type in {"Polygon", "MultiPolygon"}
        assert feature["properties"]["color"].startswith("#")
        assert "label" in feature["properties"]
    areas = [shape(feature["geometry"]).area for feature in body["features"]]
    assert sum(areas) == pytest.approx(0.48)
    assert post(client, payload).content == first.content


def test_response_is_gzipped_when_accepted(client, payload) -> None:
    response = post(client, payload)
    assert response.headers.get("content-encoding") == "gzip"


def test_all_station_methods_are_selectable(client, payload) -> None:
    for method in ("nearest", "idw", "linear", "cubic", "rbf"):
        request = copy.deepcopy(payload)
        request["interpolation"] = {"case": method}
        if method == "rbf":
            request["interpolation"].update(extrapolate=True)
        response = post(client, request)
        assert response.status_code == 200, (method, response.text)
        assert response.json()["metadata"]["interpolation"]["case"] == method


def test_rbf_metadata_keeps_defaults_and_neighbor_mode(client, payload) -> None:
    request = copy.deepcopy(payload)
    request["interpolation"] = {
        "case": "rbf",
        "kernel": "gaussian",
        "epsilon": 1e-5,
        "neighbors": 3,
        "extrapolate": True,
    }
    response = post(client, request)
    assert response.status_code == 200, response.text
    effective = response.json()["metadata"]["interpolation"]
    assert effective["neighbors"] == 3
    assert effective["coverage"] == "target-grid"
    assert effective["smoothing"] == 0.0


def test_grid_source_bilinear(client, payload) -> None:
    request = copy.deepcopy(payload)
    request["source"] = {
        "type": "grid",
        "lon": [113.5, 114.5],
        "lat": [38.0, 39.0],
        "values": [[0.0, 1.0], [1.0, 2.0]],
    }
    request["interpolation"] = {"case": "bilinear"}
    response = post(client, request)
    assert response.status_code == 200, response.text
    data = response.json()
    assert data["metadata"]["sourceType"] == "grid"
    assert data["metadata"]["interpolation"]["coverage"] == "source-grid-extent"
    assert sum(
        shape(feature["geometry"]).area for feature in data["features"]
    ) == pytest.approx(0.48)


def test_empty_result_is_a_valid_feature_collection(client, payload) -> None:
    request = copy.deepcopy(payload)
    request["palette"]["bands"] = [
        {"min": 100, "max": 200, "color": "#000000"},
    ]
    response = post(client, request)
    assert response.status_code == 200
    body = response.json()
    assert body["type"] == "FeatureCollection" and body["features"] == []
    assert body["metadata"]["bands"] == [{"bandIndex": 0, "hasGeometry": False}]


@pytest.mark.parametrize(
    ("change", "status"),
    [
        (lambda p: p["interpolation"].update({"case": "bilinear"}), 422),
        (lambda p: p.update({"unexpected": 1}), 422),
        (lambda p: p["grid"].update({"bbox": [114.5, 38, 113.5, 39]}), 422),
        (
            lambda p: (
                p["grid"].update(
                    {"bbox": [113.5, 37.0, 114.5, 39.0], "size": [1000, 1000]}
                ),
                p["grid"].pop("step"),
            ),
            413,
        ),
        (
            lambda p: p.update(
                {"clip": {"type": "Point", "coordinates": [114, 38]}}
            ),
            422,
        ),
        (
            lambda p: p["palette"].update(
                {
                    "bands": [
                        {"min": 0, "max": 2, "color": "#000000"},
                        {"min": 1, "max": 3, "color": "#ffffff"},
                    ]
                }
            ),
            422,
        ),
    ],
)
def test_invalid_requests_return_problem_json(client, payload, change, status) -> None:
    request = copy.deepcopy(payload)
    change(request)
    response = post(client, request)
    assert response.status_code == status, response.text
    assert response.headers["content-type"].startswith("application/problem+json")
    body = response.json()
    assert body["status"] == status and body["type"].startswith("urn:weather-grid:")
    assert body["title"] and body["detail"]


def test_validation_errors_include_field_paths(client, payload) -> None:
    request = copy.deepcopy(payload)
    request["interpolation"] = {"case": "idw", "power": 0}
    response = post(client, request)
    assert response.status_code == 422
    errors = response.json()["errors"]
    assert any("power" in error["path"] for error in errors)
    assert all({"path", "type", "message"} <= set(error) for error in errors)


def test_problem_for_method_parameter_and_source_mismatch(client, payload) -> None:
    request = copy.deepcopy(payload)
    request["interpolation"] = {"case": "idw", "neighbors": 0}
    assert post(client, request).status_code == 422
    request = copy.deepcopy(payload)
    request["interpolation"] = {"case": "cubic"}
    response = post(client, request)
    assert response.status_code == 200
    request["interpolation"] = {"case": "cubic", "extrapolate": True}
    assert post(client, request).status_code == 422


def test_duplicate_station_and_busy_errors(client, payload) -> None:
    request = copy.deepcopy(payload)
    request["source"]["points"][1] = copy.deepcopy(request["source"]["points"][0])
    response = post(client, request)
    assert response.status_code == 422
    assert response.json()["type"].endswith("duplicate-stations")


def test_request_size_limit_returns_413(payload) -> None:
    small = Settings(max_request_bytes=200)
    with TestClient(create_app(small), raise_server_exceptions=False) as client:
        response = post(client, payload)
    assert response.status_code == 413
    assert response.json()["type"].endswith("request-too-large")


def test_concurrency_limit_returns_429(payload, monkeypatch) -> None:
    entered = threading.Event()
    release = threading.Event()
    original = api_module.compute_field

    def controlled(request, settings):
        entered.set()
        assert release.wait(timeout=5)
        return original(request, settings)

    monkeypatch.setattr(api_module, "compute_field", controlled)
    app = create_app(Settings(max_concurrency=1))
    with TestClient(app, raise_server_exceptions=False) as client:
        result: dict = {}

        def send_first() -> None:
            result["response"] = post(client, payload)

        thread = threading.Thread(target=send_first)
        thread.start()
        assert entered.wait(timeout=5)
        busy = post(client, payload)
        release.set()
        thread.join(timeout=10)
    assert busy.status_code == 429
    assert busy.headers["retry-after"] == "1"
    assert result["response"].status_code == 200


def test_unexpected_failure_hides_internal_detail(monkeypatch, payload) -> None:
    def broken(request, settings):
        raise RuntimeError("very secret internal detail")

    monkeypatch.setattr(api_module, "compute_field", broken)
    with TestClient(create_app(), raise_server_exceptions=False) as client:
        response = post(client, payload)
    assert response.status_code == 500
    assert "very secret internal detail" not in response.text
    assert response.json()["type"].endswith("internal-error")


def test_health_and_openapi(client) -> None:
    health = client.get("/healthz")
    assert health.status_code == 200 and health.json()["status"] == "ok"
    missing = client.get("/does-not-exist")
    assert missing.status_code == 404
    assert missing.headers["content-type"].startswith("application/problem+json")
    assert missing.json()["type"].endswith("http-404")
    schema = client.get("/openapi.json")
    assert schema.status_code == 200
    paths = schema.json()["paths"]
    assert "/api/v1/filled-contours" in paths
    content = json.dumps(schema.json())
    for method in ("nearest", "idw", "linear", "cubic", "rbf", "bilinear"):
        assert method in content
