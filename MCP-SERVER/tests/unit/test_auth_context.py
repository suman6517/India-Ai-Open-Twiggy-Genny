from __future__ import annotations

import pytest
from fastmcp.exceptions import ToolError

from mcp_server.services.auth_context import (
    extract_bearer_token,
    get_current_bearer_token,
    require_current_bearer_token,
    reset_current_bearer_token,
    set_current_bearer_token,
)


def test_extract_bearer_token_accepts_valid_header() -> None:
    token = extract_bearer_token({"authorization": "Bearer abc.def.ghi"})
    assert token == "abc.def.ghi"


def test_extract_bearer_token_is_case_insensitive_for_scheme_and_header() -> None:
    token = extract_bearer_token({"Authorization": "bearer token-value"})
    assert token == "token-value"


def test_extract_bearer_token_rejects_missing_header() -> None:
    with pytest.raises(ToolError, match="Authentication required"):
        extract_bearer_token({})


@pytest.mark.parametrize(
    "header",
    [
        "",
        "   ",
        "Bearer",
        "Bearer    ",
        "Basic abc",
        "Bearer token extra",
        "Bearertoken",
    ],
)
def test_extract_bearer_token_rejects_malformed_header(header: str) -> None:
    with pytest.raises(ToolError, match="(Authentication required|Invalid Authorization header)"):
        extract_bearer_token({"authorization": header})


def test_contextvar_cleanup_after_success() -> None:
    assert get_current_bearer_token() is None
    token_state = set_current_bearer_token("token-a")
    try:
        assert require_current_bearer_token() == "token-a"
    finally:
        reset_current_bearer_token(token_state)
    assert get_current_bearer_token() is None


def test_contextvar_cleanup_after_failure() -> None:
    assert get_current_bearer_token() is None
    token_state = set_current_bearer_token("token-a")
    try:
        raise RuntimeError("boom")
    except RuntimeError:
        pass
    finally:
        reset_current_bearer_token(token_state)
    assert get_current_bearer_token() is None
