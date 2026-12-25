"""Helpers for validating backend API response envelopes."""

from __future__ import annotations

from typing import Any

from mcp_server.clients.errors import BackendResponseError


def unwrap_api_data(payload: object, *, context: str) -> Any:
    """Return the `data` field from a successful backend ApiResponse envelope."""

    if not isinstance(payload, dict):
        raise BackendResponseError(message=f"The backend returned an invalid {context} response.")

    success = payload.get("success")
    data = payload.get("data")
    if success is not True or "data" not in payload:
        message = payload.get("message")
        if isinstance(message, str) and message.strip():
            # This indicates a backend error shape on an unexpected path; keep it safe.
            raise BackendResponseError(
                message=f"The backend returned an unexpected {context} response."
            )
        raise BackendResponseError(message=f"The backend returned an invalid {context} response.")

    return data
