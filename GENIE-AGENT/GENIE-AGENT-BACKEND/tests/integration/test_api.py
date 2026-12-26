"""API integration tests."""

from fastapi.testclient import TestClient

from genie_agent.config.settings import Settings
from genie_agent.main import create_app


def test_health_endpoint(client: TestClient) -> None:
    response = client.get("/health")
    assert response.status_code == 200
    assert response.json() == {"status": "ok", "service": "genie-agent-backend"}


def test_app_startup_sets_settings() -> None:
    settings = Settings(app_name="startup-test", _env_file=None)
    app = create_app(settings)
    with TestClient(app) as client:
        response = client.get("/health")
        assert response.status_code == 200
        assert client.app.state.settings.app_name == "startup-test"  # type: ignore[attr-defined]


def test_validation_error_handler() -> None:
    app = create_app(Settings(_env_file=None))

    @app.get("/_validate")
    async def validate(limit: int) -> dict[str, int]:
        return {"limit": limit}

    client = TestClient(app)
    response = client.get("/_validate", params={"limit": "not-an-int"})

    assert response.status_code == 422
    body = response.json()
    assert body["error"]["code"] == "validation_error"
    assert body["error"]["message"] == "Request validation failed"


def test_http_exception_handler() -> None:
    app = create_app(Settings(_env_file=None))

    @app.get("/_boom")
    async def boom() -> None:
        from fastapi import HTTPException

        raise HTTPException(status_code=404, detail="Nope")

    client = TestClient(app, raise_server_exceptions=False)
    response = client.get("/_boom")

    assert response.status_code == 404
    assert response.json() == {"error": {"code": "not_found", "message": "Nope"}}


def test_unhandled_exception_handler() -> None:
    app = create_app(Settings(_env_file=None))

    @app.get("/_crash")
    async def crash() -> None:
        raise RuntimeError("boom")

    client = TestClient(app, raise_server_exceptions=False)
    response = client.get("/_crash")

    assert response.status_code == 500
    assert response.json() == {
        "error": {"code": "internal_error", "message": "Internal server error"}
    }
