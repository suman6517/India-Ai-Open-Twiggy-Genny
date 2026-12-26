"""Application auth/session service. Spring Boot is auth authority."""

from __future__ import annotations

import base64
import json
from dataclasses import dataclass
from datetime import UTC, datetime, timedelta
from typing import Any

from genie_agent.services.session_store import SessionStoreProtocol
from genie_agent.services.spring_auth_client import SpringAuthClient, SpringAuthClientError


def _decode_jwt_exp(token: str) -> datetime | None:
    """Read exp claim without signature verification (metadata only, never authorization)."""
    try:
        parts = token.split(".")
        if len(parts) != 3:
            return None
        payload_b64 = parts[1] + "=" * (-len(parts[1]) % 4)
        payload = json.loads(base64.urlsafe_b64decode(payload_b64.encode("utf-8")).decode("utf-8"))
        exp = payload.get("exp")
        if isinstance(exp, (int, float)):
            return datetime.fromtimestamp(float(exp), tz=UTC)
    except Exception:
        return None
    return None


def _decode_jwt_subject(token: str) -> str | None:
    try:
        parts = token.split(".")
        if len(parts) != 3:
            return None
        payload_b64 = parts[1] + "=" * (-len(parts[1]) % 4)
        payload = json.loads(base64.urlsafe_b64decode(payload_b64.encode("utf-8")).decode("utf-8"))
        sub = payload.get("sub")
        return str(sub) if sub else None
    except Exception:
        return None


@dataclass(slots=True)
class AuthSessionView:
    session_id: str
    user_id: str | None
    session_type: str
    access_expires_at: datetime | None


def _as_dict(value: Any) -> dict[str, Any]:
    return value if isinstance(value, dict) else {}


class AuthService:
    """Owns Genie customer-facing sessions."""

    def __init__(
        self, *, spring_client: SpringAuthClient, session_store: SessionStoreProtocol
    ) -> None:
        self._spring = spring_client
        self._store = session_store

    async def register(self, payload: dict[str, Any]) -> dict[str, Any]:
        body = await self._spring.register(payload)
        return _as_dict(body.get("data"))

    async def login(self, payload: dict[str, Any]) -> dict[str, Any]:
        body = await self._spring.login(payload)
        data = _as_dict(body.get("data"))
        access = str(data.get("accessToken") or "")
        refresh = str(data.get("refreshToken") or "")
        if not access or not refresh:
            raise SpringAuthClientError(
                "Login response missing tokens.", code="auth_invalid_response"
            )
        expires_in = int(data.get("expiresIn") or 0)
        access_exp = (
            datetime.now(UTC) + timedelta(seconds=expires_in)
            if expires_in > 0
            else _decode_jwt_exp(access)
        )
        # refresh token opaque; no expiry exposed. keep unknown.
        user_raw = data.get("user")
        user: dict[str, Any] | None = _as_dict(user_raw) if isinstance(user_raw, dict) else None
        user_id = str(user.get("id")) if user and user.get("id") else _decode_jwt_subject(access)
        session_id = await self._store.create(
            access_token=access,
            refresh_token=refresh,
            user_id=user_id,
            session_type="customer",
            access_expires_at=access_exp,
            refresh_expires_at=None,
        )
        return {
            "session_token": session_id,
            "token_type": data.get("tokenType", "Bearer"),
            "expires_in": expires_in,
            "user": user,
        }

    async def create_eval_session(self, payload: dict[str, Any]) -> dict[str, Any]:
        # Prefer new /api/eval/session if available.
        data: dict[str, Any] | None = None
        try:
            body = await self._spring.eval_session(payload)
            raw = body.get("data") if isinstance(body.get("data"), dict) else body
            data = raw if isinstance(raw, dict) else None
        except SpringAuthClientError as exc:
            # Fallback only when eval/session endpoint does not exist.
            if exc.status_code != 404:
                raise
        if data is None:
            # Fallback to legacy eval token contract
            body = await self._spring.eval_token(payload)
            raw = body.get("data") if isinstance(body.get("data"), dict) else body
            data = _as_dict(raw)

        access = str(data.get("accessToken") or data.get("token") or "")
        refresh = data.get("refreshToken")
        refresh_token = str(refresh) if isinstance(refresh, str) and refresh else None
        if not access:
            raise SpringAuthClientError(
                "Evaluation auth response missing token.", code="auth_invalid_response"
            )
        expires_in = data.get("expiresIn")
        expires_in_int = int(expires_in) if isinstance(expires_in, (int, float)) else None
        access_exp = (
            datetime.now(UTC) + timedelta(seconds=expires_in_int)
            if expires_in_int
            else _decode_jwt_exp(access)
        )
        user_id = _decode_jwt_subject(access)
        session_id = await self._store.create(
            access_token=access,
            refresh_token=refresh_token,
            user_id=user_id,
            session_type="evaluation",
            access_expires_at=access_exp,
            refresh_expires_at=None,
        )
        return {
            "session_token": session_id,
            "token_type": data.get("tokenType", "Bearer"),
            "expires_in": expires_in_int,
            "session_type": "evaluation",
        }

    async def get_session(self, session_id: str) -> AuthSessionView | None:
        rec = await self._store.get(session_id)
        if rec is None:
            return None
        return AuthSessionView(
            session_id=rec.session_id,
            user_id=rec.user_id,
            session_type=rec.session_type,
            access_expires_at=rec.access_expires_at,
        )

    async def get_access_token(self, session_id: str) -> str | None:
        """Return valid access token, refreshing when possible."""
        rec = await self._store.get(session_id)
        if rec is None:
            return None
        tokens = await self._store.get_tokens(session_id)
        if tokens is None:
            return None
        access, refresh = tokens
        # proactive refresh when expiring soon
        if (
            rec.session_type == "customer"
            and refresh
            and rec.access_expires_at
            and rec.access_expires_at <= datetime.now(UTC) + timedelta(seconds=30)
        ):
            refreshed = await self._refresh_session(session_id, refresh)
            return refreshed if refreshed else None
        return access

    async def _refresh_session(self, session_id: str, refresh_token: str) -> str | None:
        try:
            body = await self._spring.refresh(refresh_token)
        except SpringAuthClientError:
            await self._store.delete(session_id)
            return None
        data = _as_dict(body.get("data"))
        access = str(data.get("accessToken") or "")
        new_refresh = str(data.get("refreshToken") or "")
        if not access or not new_refresh:
            await self._store.delete(session_id)
            return None
        expires_in = int(data.get("expiresIn") or 0)
        access_exp = (
            datetime.now(UTC) + timedelta(seconds=expires_in)
            if expires_in > 0
            else _decode_jwt_exp(access)
        )
        ok = await self._store.rotate_tokens(
            session_id,
            access_token=access,
            refresh_token=new_refresh,
            access_expires_at=access_exp,
            refresh_expires_at=None,
        )
        if not ok:
            return None
        return access

    async def handle_mcp_auth_failure(self, session_id: str) -> str | None:
        """Retry path: refresh once after confirmed auth failure. Never for eval-only no-refresh."""
        rec = await self._store.get(session_id)
        if rec is None:
            return None
        tokens = await self._store.get_tokens(session_id)
        if tokens is None:
            return None
        _, refresh = tokens
        if not refresh:
            # Evaluation token cannot be refreshed unless refresh family exists.
            return None
        return await self._refresh_session(session_id, refresh)

    async def logout(self, session_id: str) -> None:
        rec = await self._store.get(session_id)
        if rec is None:
            return
        tokens = await self._store.get_tokens(session_id)
        await self._store.delete(session_id)
        if tokens is None:
            return
        access, refresh = tokens
        if not refresh:
            # No refresh token family (eval legacy) - nothing to revoke server-side.
            return
        try:
            await self._spring.logout(access_token=access, refresh_token=refresh)
        except SpringAuthClientError as exc:
            # If access token expired, we cannot call logout endpoint as designed (needs auth).
            # Do not pretend refresh family revoked; local session is already cleared.
            # Surface as logged out locally.
            if exc.status_code in {401, 403}:
                return
            # For other failures, local session is still cleared.
            return
