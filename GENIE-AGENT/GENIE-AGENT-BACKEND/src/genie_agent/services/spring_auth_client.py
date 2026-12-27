"""HTTP client for Spring Boot auth endpoints (auth authority)."""

from __future__ import annotations

from typing import Any

import httpx


class SpringAuthClientError(RuntimeError):
    """Safe Spring auth client error."""

    def __init__(
        self,
        message: str,
        *,
        status_code: int | None = None,
        code: str = "auth_error",
        details: dict[str, str] | None = None,
    ) -> None:
        super().__init__(message)
        self.message = message
        self.status_code = status_code
        self.code = code
        self.details = details or {}


class SpringAuthClient:
    """Calls Spring Boot auth/eval endpoints only."""

    def __init__(self, base_url: str, timeout_seconds: int = 10) -> None:
        self._base_url = base_url.rstrip("/")
        self._timeout = timeout_seconds

    async def _request(
        self,
        method: str,
        path: str,
        *,
        json: dict[str, Any] | None = None,
        headers: dict[str, str] | None = None,
        expected: set[int] | None = None,
    ) -> dict[str, Any]:
        url = f"{self._base_url}{path}"
        try:
            async with httpx.AsyncClient(timeout=self._timeout) as client:
                resp = await client.request(method, url, json=json, headers=headers)
        except httpx.TimeoutException as exc:
            raise SpringAuthClientError(
                "Authentication service timed out.", code="auth_timeout"
            ) from exc
        except httpx.HTTPError as exc:
            raise SpringAuthClientError(
                "Authentication service unavailable.", code="auth_unavailable"
            ) from exc

        ok = expected or {200, 201}
        body: dict[str, Any]
        try:
            payload = resp.json()
            body = payload if isinstance(payload, dict) else {"data": payload}
        except Exception:
            body = {"message": resp.text[:200]}

        if resp.status_code not in ok:
            raw_msg = body.get("message")
            msg = (
                raw_msg
                if isinstance(raw_msg, str) and raw_msg.strip()
                else "Authentication request failed."
            )
            details: dict[str, str] = {}
            raw_errors = body.get("errors")
            if isinstance(raw_errors, dict):
                for k, v in raw_errors.items():
                    if isinstance(k, str) and isinstance(v, str) and k.strip() and v.strip():
                        details[k.strip()] = v.strip()
            # Preserve safe field-level validation details; avoid useless generic-only message.
            if details and msg.strip().lower() in {
                "validation failed",
                "request validation failed",
            }:
                # keep message compact and safe
                parts = list(details.values())
                msg = parts[0] if len(parts) == 1 else "Validation failed: " + "; ".join(parts[:3])
            code = "auth_unauthorized" if resp.status_code in {401, 403} else "auth_rejected"
            raise SpringAuthClientError(
                msg, status_code=resp.status_code, code=code, details=details or None
            )
        return body

    async def register(self, payload: dict[str, Any]) -> dict[str, Any]:
        return await self._request("POST", "/api/v1/auth/register", json=payload, expected={201})

    async def login(self, payload: dict[str, Any]) -> dict[str, Any]:
        return await self._request("POST", "/api/v1/auth/login", json=payload, expected={200})

    async def refresh(self, refresh_token: str) -> dict[str, Any]:
        return await self._request(
            "POST",
            "/api/v1/auth/refresh",
            json={"refreshToken": refresh_token},
            expected={200},
        )

    async def logout(self, *, access_token: str, refresh_token: str) -> dict[str, Any]:
        return await self._request(
            "POST",
            "/api/v1/auth/logout",
            json={"refreshToken": refresh_token},
            headers={"Authorization": f"Bearer {access_token}"},
            expected={200},
        )

    async def eval_token(self, payload: dict[str, Any]) -> dict[str, Any]:
        return await self._request("POST", "/api/eval/token", json=payload, expected={200, 201})

    async def eval_session(self, payload: dict[str, Any]) -> dict[str, Any]:
        # New endpoint when available; caller handles 404/fallback.
        return await self._request("POST", "/api/eval/session", json=payload, expected={200, 201})

    async def get_current_user(self, *, access_token: str) -> dict[str, Any]:
        return await self._request(
            "GET",
            "/api/v1/users/me",
            headers={"Authorization": f"Bearer {access_token}"},
            expected={200},
        )
