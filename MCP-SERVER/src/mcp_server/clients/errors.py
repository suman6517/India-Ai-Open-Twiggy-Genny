"""Typed backend client errors and safe MCP error translation."""

from __future__ import annotations

from dataclasses import dataclass, field
from typing import Any

from fastmcp.exceptions import ToolError


@dataclass(slots=True)
class BackendError(Exception):
    """Base error for backend API failures."""

    message: str
    status_code: int | None = None
    error_code: str | None = None
    details: dict[str, Any] = field(default_factory=dict)

    def __str__(self) -> str:
        return self.message


class BackendBadRequestError(BackendError):
    """400 invalid request."""


class BackendAuthenticationError(BackendError):
    """401 authentication failure."""


class BackendAuthorizationError(BackendError):
    """403 authorization failure."""


class BackendNotFoundError(BackendError):
    """404 resource not found."""


class BackendConflictError(BackendError):
    """409 business conflict."""


class BackendValidationError(BackendError):
    """422 validation failure."""


class BackendRateLimitError(BackendError):
    """429 rate limit."""


class BackendUnavailableError(BackendError):
    """5xx backend unavailable or failed."""


class BackendTimeoutError(BackendError):
    """Backend request timed out."""


class BackendConnectionError(BackendError):
    """Backend connection failed."""


class BackendResponseError(BackendError):
    """Backend response was malformed or unexpected."""


_STATUS_ERROR_MAP: dict[int, type[BackendError]] = {
    400: BackendBadRequestError,
    401: BackendAuthenticationError,
    403: BackendAuthorizationError,
    404: BackendNotFoundError,
    409: BackendConflictError,
    422: BackendValidationError,
    429: BackendRateLimitError,
}

_DEFAULT_MESSAGES: dict[int, str] = {
    400: "The backend rejected the request as invalid.",
    401: "Authentication failed or expired. Provide a valid bearer token.",
    403: "Access denied for the requested backend resource.",
    404: "The requested backend resource was not found.",
    409: "The backend reported a conflict for this request.",
    422: "The backend could not process the request due to validation failure.",
    429: "The backend rate limit was exceeded. Please try again later.",
    500: "The backend service is currently unavailable.",
}

_SENSITIVE_DETAIL_KEYS = {
    "authorization",
    "cookie",
    "token",
    "access_token",
    "refresh_token",
    "password",
    "secret",
    "api_key",
    "apikey",
    "stacktrace",
    "trace",
}


def _sanitize_details(details: object) -> dict[str, Any]:
    if not isinstance(details, dict):
        return {}
    sanitized: dict[str, Any] = {}
    for key, value in details.items():
        key_text = str(key)
        lowered = key_text.lower()
        if lowered in _SENSITIVE_DETAIL_KEYS or "token" in lowered or "secret" in lowered:
            continue
        if isinstance(value, (str, int, float, bool)) or value is None:
            sanitized[key_text] = value
        elif isinstance(value, list):
            sanitized[key_text] = [
                item for item in value if isinstance(item, (str, int, float, bool)) or item is None
            ][:20]
        elif isinstance(value, dict):
            nested = _sanitize_details(value)
            if nested:
                sanitized[key_text] = nested
    return sanitized


def backend_error_from_response(
    *,
    status_code: int,
    payload: object,
    fallback_message: str | None = None,
) -> BackendError:
    """Create a typed backend error from an HTTP error response."""

    message = fallback_message or _DEFAULT_MESSAGES.get(status_code)
    error_code: str | None = None
    details: dict[str, Any] = {}

    if isinstance(payload, dict):
        raw_message = payload.get("message") or payload.get("error") or payload.get("detail")
        if isinstance(raw_message, str) and raw_message.strip():
            message = raw_message.strip()
        raw_code = payload.get("code") or payload.get("errorCode")
        if isinstance(raw_code, str) and raw_code.strip():
            error_code = raw_code.strip()
        raw_details = payload.get("details")
        details = _sanitize_details(raw_details)

    if status_code >= 500:
        message = _DEFAULT_MESSAGES.get(500, "The backend service is currently unavailable.")
        # Never expose internal backend 5xx body details/messages.
        return BackendUnavailableError(
            message=message or "The backend service is currently unavailable.",
            status_code=status_code,
            error_code=error_code,
            details={},
        )

    if not message:
        message = f"Backend request failed with status {status_code}."

    error_type = _STATUS_ERROR_MAP.get(status_code)
    if error_type is not None:
        return error_type(
            message=message,
            status_code=status_code,
            error_code=error_code,
            details=details,
        )

    return BackendError(
        message="The backend request failed.",
        status_code=status_code,
        error_code=error_code,
        details={},
    )


def to_tool_error(error: BackendError) -> ToolError:
    """Convert a backend error to a safe MCP ToolError."""

    # Do not include details that might contain sensitive/internal info; message is already safe.
    return ToolError(str(error))
