import pytest
from unittest.mock import AsyncMock

from genie_agent.services.auth_service import AuthService


class FakeStore:
    def __init__(self):
        self.created = None
    async def create(self, **kwargs):
        self.created = kwargs
        return "sess-1"
    async def get(self, session_id):
        return None
    async def get_tokens(self, session_id):
        return None
    async def rotate_tokens(self, *args, **kwargs):
        return False
    async def delete(self, session_id):
        return None


@pytest.mark.asyncio
async def test_login_returns_user_from_spring_me_when_login_payload_has_no_user():
    spring = AsyncMock()
    spring.login = AsyncMock(return_value={"data": {"accessToken": "a.b.c", "refreshToken": "r", "expiresIn": 900, "tokenType": "Bearer"}})
    spring.get_current_user = AsyncMock(return_value={"data": {"id": "11111111-1111-1111-1111-111111111111", "email": "user@example.com", "displayName": "User"}})
    store = FakeStore()
    svc = AuthService(spring_client=spring, session_store=store)

    out = await svc.login({"email": "user@example.com", "password": "pw"})

    assert out["session_token"] == "sess-1"
    assert out["user"]["id"] == "11111111-1111-1111-1111-111111111111"
    assert out["user"]["email"] == "user@example.com"
    assert store.created["user_id"] == "11111111-1111-1111-1111-111111111111"
    spring.get_current_user.assert_awaited_once()
