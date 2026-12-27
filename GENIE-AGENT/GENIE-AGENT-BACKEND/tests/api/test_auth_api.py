"""Auth/session API tests."""

from __future__ import annotations

from typing import Any

import pytest
from fastapi.testclient import TestClient

from genie_agent.api import dependencies
from genie_agent.main import create_app
from genie_agent.services.auth_service import AuthService
from genie_agent.services.session_crypto import SessionCrypto
from genie_agent.services.session_store import AuthSessionStore


class FakeSpringAuthClient:
    def __init__(self) -> None:
        self.refresh_calls = 0
        self.logout_calls = 0
        self.raise_eval_session_404 = True

    async def register(self, payload: dict[str, Any]) -> dict[str, Any]:
        return {
            "data": {
                "id": "u1",
                "email": payload["email"],
                "displayName": payload["displayName"],
                "role": "USER",
                "status": "ACTIVE",
            }
        }

    async def login(self, payload: dict[str, Any]) -> dict[str, Any]:
        return {
            "data": {
                "accessToken": "acc.eyJzdWIiOiJ1MSIsImV4cCI6OTk5OTk5OTk5OX0.sig",
                "refreshToken": "ref-1",
                "tokenType": "Bearer",
                "expiresIn": 1800,
                "user": {"id": "u1", "email": payload["email"]},
            }
        }

    async def refresh(self, refresh_token: str) -> dict[str, Any]:
        self.refresh_calls += 1
        if refresh_token == "bad-refresh":
            from genie_agent.services.spring_auth_client import SpringAuthClientError

            raise SpringAuthClientError("invalid", status_code=401, code="auth_unauthorized")
        return {
            "data": {
                "accessToken": "acc2.eyJzdWIiOiJ1MSIsImV4cCI6OTk5OTk5OTk5OX0.sig",
                "refreshToken": "ref-2",
                "tokenType": "Bearer",
                "expiresIn": 1800,
            }
        }

    async def logout(self, *, access_token: str, refresh_token: str) -> dict[str, Any]:
        self.logout_calls += 1
        return {"data": "Logged out successfully"}

    async def eval_token(self, payload: dict[str, Any]) -> dict[str, Any]:
        return {"data": {"token": "eval.eyJzdWIiOiJldjEiLCJleHAiOjk5OTk5OTk5OTl9.sig"}}

    async def eval_session(self, payload: dict[str, Any]) -> dict[str, Any]:
        if self.raise_eval_session_404:
            from genie_agent.services.spring_auth_client import SpringAuthClientError

            raise SpringAuthClientError("not found", status_code=404)
        return {
            "data": {
                "accessToken": "evalacc.eyJzdWIiOiJldjEiLCJleHAiOjk5OTk5OTk5OTl9.sig",
                "refreshToken": "eval-ref",
                "tokenType": "Bearer",
                "expiresIn": 900,
            }
        }

    async def get_current_user(self, *, access_token: str) -> dict[str, Any]:
        return {"data": {"id": "u1", "email": "a@b.com", "displayName": "A"}}


@pytest.fixture()
def client(monkeypatch: pytest.MonkeyPatch) -> tuple[TestClient, FakeSpringAuthClient, AuthService]:
    fake = FakeSpringAuthClient()
    store = AuthSessionStore(SessionCrypto("test-key-1234567890"), ttl_seconds=3600)
    svc = AuthService(spring_client=fake, session_store=store)  # type: ignore[arg-type]
    monkeypatch.setattr(dependencies, "get_auth_service", lambda request=None: svc)
    monkeypatch.setattr(dependencies, "get_session_store", lambda: store)
    app = create_app()
    return TestClient(app), fake, svc


def test_register_login_logout_session(
    client: tuple[TestClient, FakeSpringAuthClient, AuthService],
) -> None:
    tc, fake, _ = client
    r = tc.post(
        "/api/v1/auth/register",
        json={"email": "a@b.com", "password": "Password1!", "displayName": "A"},
    )
    assert r.status_code == 201
    assert r.json()["email"] == "a@b.com"

    login = tc.post("/api/v1/auth/login", json={"email": "a@b.com", "password": "Password1!"})
    assert login.status_code == 200
    body = login.json()
    assert "session_token" in body
    assert "refreshToken" not in body
    assert "accessToken" not in body
    assert body.get("user") is not None
    assert body["user"]["id"] == "u1"
    assert body["user"]["email"] == "a@b.com"

    me = tc.get(
        "/api/v1/auth/session", headers={"Authorization": f"Bearer {body['session_token']}"}
    )
    assert me.status_code == 200
    me_body = me.json()
    assert me_body["authenticated"] is True
    assert me_body["session_type"] == "customer"
    assert me_body["user"]["id"] == "u1"

    out = tc.post(
        "/api/v1/auth/logout", headers={"Authorization": f"Bearer {body['session_token']}"}
    )
    assert out.status_code == 200
    assert fake.logout_calls == 1

    me2 = tc.get(
        "/api/v1/auth/session", headers={"Authorization": f"Bearer {body['session_token']}"}
    )
    assert me2.status_code == 401


def test_eval_token_fallback_compat(
    client: tuple[TestClient, FakeSpringAuthClient, AuthService],
) -> None:
    tc, _, _ = client
    r = tc.post(
        "/api/eval/token",
        json={"diet": "VEG", "allergens": ["PEANUT"], "city": "Bangalore", "budget": 300},
    )
    assert r.status_code == 200
    body = r.json()
    assert body["session_type"] == "evaluation"
    assert "token" in body
    assert body["token"]


def test_eval_session_prefers_new_endpoint(monkeypatch: pytest.MonkeyPatch) -> None:
    fake = FakeSpringAuthClient()
    fake.raise_eval_session_404 = False
    store = AuthSessionStore(SessionCrypto("test-key-1234567890"), ttl_seconds=3600)
    svc = AuthService(spring_client=fake, session_store=store)  # type: ignore[arg-type]
    monkeypatch.setattr(dependencies, "get_auth_service", lambda request=None: svc)
    tc = TestClient(create_app())
    r = tc.post(
        "/api/eval/session",
        json={"diet": "VEG", "allergens": [], "city": "Bangalore", "budget": 300},
    )
    assert r.status_code == 200
    assert r.json()["session_type"] == "evaluation"
