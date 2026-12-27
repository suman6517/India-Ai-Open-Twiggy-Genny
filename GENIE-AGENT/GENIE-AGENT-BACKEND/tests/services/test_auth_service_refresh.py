import asyncio
from datetime import UTC, datetime, timedelta
from unittest.mock import AsyncMock

import pytest

from genie_agent.services.auth_service import AuthService


class FakeRec:
    def __init__(self, session_id="s1", user_id="u1", session_type="customer", access_expires_at=None):
        self.session_id = session_id
        self.user_id = user_id
        self.session_type = session_type
        self.access_expires_at = access_expires_at
        self.refresh_expires_at = None


class FakeStore:
    def __init__(self):
        self.access = "old-access"
        self.refresh = "refresh-1"
        self.rec = FakeRec(access_expires_at=datetime.now(UTC) - timedelta(seconds=10))
        self.rotate_calls = 0

    async def create(self, **kwargs):
        return "sess-1"

    async def get(self, session_id):
        return self.rec

    async def get_tokens(self, session_id):
        return (self.access, self.refresh)

    async def rotate_tokens(self, session_id, *, access_token, refresh_token, access_expires_at=None, refresh_expires_at=None):
        self.rotate_calls += 1
        self.access = access_token
        self.refresh = refresh_token
        self.rec.access_expires_at = access_expires_at
        return True

    async def delete(self, session_id):
        return None


@pytest.mark.asyncio
async def test_concurrent_refresh_uses_single_spring_refresh_call():
    spring = AsyncMock()
    async def _refresh(rt):
        await asyncio.sleep(0.05)
        return {"data": {"accessToken": "new-access", "refreshToken": "refresh-2", "expiresIn": 900, "tokenType": "Bearer"}}
    spring.refresh = AsyncMock(side_effect=_refresh)
    store = FakeStore()
    svc = AuthService(spring_client=spring, session_store=store)

    t1, t2 = await asyncio.gather(svc.get_access_token("s1"), svc.get_access_token("s1"))

    assert t1 == "new-access"
    assert t2 == "new-access"
    assert spring.refresh.await_count == 1
    assert store.rotate_calls == 1
