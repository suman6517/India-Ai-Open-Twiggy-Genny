"""Request-scoped authentication context for propagated bearer tokens.

The bearer token is extracted from the incoming MCP HTTP request and stored in a
ContextVar for the lifetime of a single request/tool invocation. It must never be
stored in shared mutable global state, logged, or exposed to tool inputs/outputs.
"""

from __future__ import annotations

from collections.abc import Mapping
from contextvars import ContextVar, Token

from fastmcp.exceptions import ToolError

_BEARER_TOKEN: ContextVar[str | None] = ContextVar("twiggy_mcp_bearer_token", default=None)

_AUTH_REQUIRED_MESSAGE = (
    "Authentication required. Provide a valid Bearer token in the Authorization header."
)
_AUTH_INVALID_MESSAGE = "Invalid Authorization header. Expected a Bearer token."


def get_current_bearer_token() -> str | None:
    """Return the current request's bearer token, if set."""

    return _BEARER_TOKEN.get()


def set_current_bearer_token(token: str) -> Token[str | None]:
    """Set the current request's bearer token and return a reset token."""

    return _BEARER_TOKEN.set(token)


def reset_current_bearer_token(token: Token[str | None]) -> None:
    """Reset the bearer token ContextVar to its previous state."""

    _BEARER_TOKEN.reset(token)


def require_current_bearer_token() -> str:
    """Return the current bearer token or raise a safe auth error."""

    token = get_current_bearer_token()
    if token is None:
        raise ToolError(_AUTH_REQUIRED_MESSAGE)
    return token


def extract_bearer_token(headers: Mapping[str, str]) -> str:
    """Extract and validate a bearer token from HTTP headers.

    The header lookup is case-insensitive. Only a single Bearer token is accepted.
    """

    authorization = None
    for key, value in headers.items():
        if key.lower() == "authorization":
            authorization = value
            break

    if authorization is None:
        raise ToolError(_AUTH_REQUIRED_MESSAGE)

    if not isinstance(authorization, str):
        raise ToolError(_AUTH_INVALID_MESSAGE)

    value = authorization.strip()
    if not value:
        raise ToolError(_AUTH_REQUIRED_MESSAGE)

    parts = value.split()
    if len(parts) != 2 or parts[0].lower() != "bearer":
        raise ToolError(_AUTH_INVALID_MESSAGE)

    token = parts[1].strip()
    if not token:
        raise ToolError(_AUTH_INVALID_MESSAGE)

    # Reject obviously malformed tokens containing whitespace/control chars.
    if any(ch.isspace() for ch in token):
        raise ToolError(_AUTH_INVALID_MESSAGE)

    return token
