from __future__ import annotations

import json
import logging

from mcp_server.utils.logging import (
    configure_logging,
    redact_sensitive_text,
    redact_sensitive_value,
)


def test_redact_sensitive_text_redacts_authorization_and_bearer() -> None:
    message = "Authorization: Bearer abc.def.ghi token=secret-value"

    redacted = redact_sensitive_text(message)

    assert "abc.def.ghi" not in redacted
    assert "secret-value" not in redacted
    assert "[REDACTED]" in redacted


def test_redact_sensitive_value_redacts_sensitive_keys() -> None:
    payload = {
        "authorization": "Bearer topsecret",
        "nested": {"access_token": "abc123", "safe": "ok"},
        "headers": ["Authorization: Bearer xyz"],
    }

    redacted = redact_sensitive_value(payload)

    assert redacted == {
        "authorization": "[REDACTED]",
        "nested": {"access_token": "[REDACTED]", "safe": "ok"},
        "headers": ["Authorization: [REDACTED]"],
    }


def test_configure_logging_emits_redacted_json(capfd) -> None:
    configure_logging("INFO")
    logger = logging.getLogger("test.logging")

    logger.info(
        "request complete",
        extra={
            "authorization": "Bearer secret-token",
            "endpoint": "/mcp",
        },
    )

    output = capfd.readouterr().err.strip()
    payload = json.loads(output)

    assert payload["message"] == "request complete"
    assert payload["endpoint"] == "/mcp"
    assert payload["authorization"] == "[REDACTED]"
    assert "secret-token" not in output
