from __future__ import annotations

from fastapi.testclient import TestClient

from genie_agent.config.settings import Settings
from genie_agent.main import create_app


FRONTEND = "https://genie-agent-frontend-r9kv.onrender.com"


def _make_app(cors_origins: str | None = None) -> TestClient:
    settings = Settings(
        _env_file=None,
        cors_allow_origins=cors_origins if cors_origins is not None else FRONTEND,
        auth_session_encryption_key="test-key",
    )
    return TestClient(create_app(settings))


def test_preflight_options_allows_configured_origin() -> None:
    client = _make_app()
    resp = client.options(
        "/api/v1/chat",
        headers={
            "Origin": FRONTEND,
            "Access-Control-Request-Method": "POST",
            "Access-Control-Request-Headers": "Authorization,Content-Type",
        },
    )
    assert resp.status_code == 200
    assert resp.headers.get("access-control-allow-origin") == FRONTEND
    assert "POST" in (resp.headers.get("access-control-allow-methods") or "")
    allow_headers = (resp.headers.get("access-control-allow-headers") or "").lower()
    assert "authorization" in allow_headers
    assert "content-type" in allow_headers


def test_actual_request_returns_cors_header_for_allowed_origin() -> None:
    client = _make_app()
    resp = client.get("/health", headers={"Origin": FRONTEND})
    assert resp.status_code == 200
    assert resp.headers.get("access-control-allow-origin") == FRONTEND
    assert resp.json()["status"] == "ok"


def test_unapproved_origin_does_not_get_allow_origin_header() -> None:
    client = _make_app()
    resp = client.get("/health", headers={"Origin": "https://evil.example.com"})
    assert resp.status_code == 200
    assert resp.headers.get("access-control-allow-origin") is None


def test_empty_cors_config_does_not_crash_startup() -> None:
    client = _make_app(cors_origins="")
    resp = client.get("/health")
    assert resp.status_code == 200
    assert resp.json()["status"] == "ok"


def test_cors_config_parses_multiple_origins() -> None:
    client = _make_app(cors_origins=f" {FRONTEND} , http://localhost:3000 ,, ")
    resp = client.options(
        "/api/v1/chat",
        headers={
            "Origin": "http://localhost:3000",
            "Access-Control-Request-Method": "POST",
            "Access-Control-Request-Headers": "Authorization,Content-Type",
        },
    )
    assert resp.status_code == 200
    assert resp.headers.get("access-control-allow-origin") == "http://localhost:3000"
