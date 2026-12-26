"""Auth service tests."""

from __future__ import annotations

from datetime import UTC, datetime, timedelta
from typing import Any

import pytest

from genie_agent.services.auth_service import AuthService
from genie_agent.services.session_crypto import SessionCrypto
from genie_agent.services.session_store import AuthSessionStore
from genie_agent.services.spring_auth_client import SpringAuthClientError


class FakeSpringAuthClient:
    def __init__(self) -> None:
        self.refresh_calls = 0
        self.logout_calls = 0
        self.fail_refresh = False

    async def register(self, payload: dict[str, Any]) -> dict[str, Any]:
        return {"data": payload}

    async def login(self, payload: dict[str, Any]) -> dict[str, Any]:
        return {
            "data": {
                "accessToken": "acc1",
                "refreshToken": "ref1",
                "tokenType": "Bearer",
                "expiresIn": 1800,
                "user": {"id": "u1", "email": payload["email"]},
            }
        }

    async def refresh(self, refresh_token: str) -> dict[str, Any]:
        self.refresh_calls += 1
        if self.fail_refresh:
            raise SpringAuthClientError("bad refresh", status_code=401)
        return {
            "data": {
                "accessToken": "acc2",
                "refreshToken": "ref2",
                "tokenType": "Bearer",
                "expiresIn": 1800,
            }
        }

    async def logout(self, *, access_token: str, refresh_token: str) -> dict[str, Any]:
        self.logout_calls += 1
        return {"data": "ok"}

    async def eval_token(self, payload: dict[str, Any]) -> dict[str, Any]:
        return {"data": {"token": "evaltok"}}

    async def eval_session(self, payload: dict[str, Any]) -> dict[str, Any]:
        raise SpringAuthClientError("not found", status_code=404)


@pytest.mark.asyncio
async def test_refresh_rotation_and_auth_failure_recovery() -> None:
    fake = FakeSpringAuthClient()
    store = AuthSessionStore(SessionCrypto("k" * 32), ttl_seconds=3600)
    svc = AuthService(spring_client=fake, session_store=store)  # type: ignore[arg-type]
    login = await svc.login({"email": "a@b.com", "password": "Password1!"})
    sid = login["session_token"]

    # simulate auth failure -> refresh once
    new_access = await svc.handle_mcp_auth_failure(sid)
    assert new_access == "acc2"
    assert fake.refresh_calls == 1
    tokens = await store.get_tokens(sid)
    assert tokens is not None
    assert tokens[0] == "acc2"
    assert tokens[1] == "ref2"


@pytest.mark.asyncio
async def test_refresh_failure_invalidates_session() -> None:
    fake = FakeSpringAuthClient()
    fake.fail_refresh = True
    store = AuthSessionStore(SessionCrypto("k" * 32), ttl_seconds=3600)
    svc = AuthService(spring_client=fake, session_store=store)  # type: ignore[arg-type]
    login = await svc.login({"email": "a@b.com", "password": "Password1!"})
    sid = login["session_token"]

    new_access = await svc.handle_mcp_auth_failure(sid)
    assert new_access is None
    assert await store.get(sid) is None


@pytest.mark.asyncio
async def test_proactive_refresh_when_expiring() -> None:
    fake = FakeSpringAuthClient()
    store = AuthSessionStore(SessionCrypto("k" * 32), ttl_seconds=3600)
    svc = AuthService(spring_client=fake, session_store=store)  # type: ignore[arg-type]
    login = await svc.login({"email": "a@b.com", "password": "Password1!"})
    sid = login["session_token"]
    # force near-expiry
    rec = await store.get(sid)
    assert rec is not None
    rec.access_expires_at = datetime.now(UTC) + timedelta(seconds=5)
    token = await svc.get_access_token(sid)
    assert token == "acc2"
    assert fake.refresh_calls == 1


@pytest.mark.asyncio
async def test_eval_session_cannot_refresh_without_family() -> None:
    fake = FakeSpringAuthClient()
    store = AuthSessionStore(SessionCrypto("k" * 32), ttl_seconds=3600)
    svc = AuthService(spring_client=fake, session_store=store)  # type: ignore[arg-type]
    # create eval session (no refresh token)
    res = await svc.create_eval_session(
        {"diet": "VEG", "allergens": [], "city": "Bangalore", "budget": 300}
    )
    sid = res["session_token"]
    assert await svc.handle_mcp_auth_failure(sid) is None
    assert fake.refresh_calls == 0
