"""Structured logging configuration with secret redaction."""

from __future__ import annotations

import json
import logging
import re
from collections.abc import Mapping
from datetime import UTC, datetime
from typing import Any

REDACTED = "[REDACTED]"

_SENSITIVE_KEY_PARTS = (
    "authorization",
    "cookie",
    "token",
    "secret",
    "password",
    "credential",
    "api_key",
    "apikey",
)

_AUTHORIZATION_HEADER_RE = re.compile(
    r"(?P<prefix>authorization\s*[:=]\s*)(?P<value>[^\s,;]+(?:\s+[^\s,;]+)?)",
    re.IGNORECASE,
)
_BEARER_RE = re.compile(r"\bBearer\s+[A-Za-z0-9\-._~+/]+=*\b", re.IGNORECASE)
_JWT_RE = re.compile(r"\beyJ[A-Za-z0-9_-]+\.[A-Za-z0-9._-]+\.[A-Za-z0-9._-]+\b")
_KEY_VALUE_SECRET_RE = re.compile(
    r"(?P<prefix>\b(?:access_token|refresh_token|id_token|token|password|secret|api_key|apikey)"
    r"\b\s*[:=]\s*)(?P<value>[^\s,;]+)",
    re.IGNORECASE,
)


def _is_sensitive_key(key: str) -> bool:
    normalized = key.strip().lower()
    return any(part in normalized for part in _SENSITIVE_KEY_PARTS)


def redact_sensitive_text(value: str) -> str:
    """Redact credentials and token-like values from text."""

    redacted = _AUTHORIZATION_HEADER_RE.sub(rf"\g<prefix>{REDACTED}", value)
    redacted = _BEARER_RE.sub(f"Bearer {REDACTED}", redacted)
    redacted = _JWT_RE.sub(REDACTED, redacted)
    redacted = _KEY_VALUE_SECRET_RE.sub(rf"\g<prefix>{REDACTED}", redacted)
    return redacted


def redact_sensitive_value(value: object) -> object:
    """Redact sensitive values recursively."""

    if isinstance(value, str):
        return redact_sensitive_text(value)
    if isinstance(value, Mapping):
        return {
            str(key): REDACTED if _is_sensitive_key(str(key)) else redact_sensitive_value(item)
            for key, item in value.items()
        }
    if isinstance(value, list):
        return [redact_sensitive_value(item) for item in value]
    if isinstance(value, tuple):
        return [redact_sensitive_value(item) for item in value]
    if isinstance(value, set):
        return [redact_sensitive_value(item) for item in sorted(value, key=repr)]
    return value


class RedactionFilter(logging.Filter):
    """Logging filter that redacts sensitive data from log records."""

    def filter(self, record: logging.LogRecord) -> bool:
        record.msg = redact_sensitive_value(record.msg)
        if record.args:
            record.args = _redact_args(record.args)
        return True


def _redact_args(args: object) -> tuple[object, ...] | Mapping[str, object]:
    if isinstance(args, Mapping):
        redacted = redact_sensitive_value(args)
        if isinstance(redacted, Mapping):
            return {str(key): value for key, value in redacted.items()}
        return {"args": redacted}
    if isinstance(args, tuple):
        redacted = redact_sensitive_value(args)
        if isinstance(redacted, list):
            return tuple(redacted)
        return (redacted,)
    redacted = redact_sensitive_value(args)
    if isinstance(redacted, tuple):
        return redacted
    return (redacted,)


class JsonFormatter(logging.Formatter):
    """Format log records as JSON objects."""

    _RESERVED = {
        "name",
        "msg",
        "args",
        "levelname",
        "levelno",
        "pathname",
        "filename",
        "module",
        "exc_info",
        "exc_text",
        "stack_info",
        "lineno",
        "funcName",
        "created",
        "msecs",
        "relativeCreated",
        "thread",
        "threadName",
        "processName",
        "process",
        "taskName",
    }

    def format(self, record: logging.LogRecord) -> str:
        payload: dict[str, Any] = {
            "timestamp": datetime.fromtimestamp(record.created, tz=UTC).isoformat(),
            "level": record.levelname,
            "logger": record.name,
            "message": record.getMessage(),
        }
        for key, value in record.__dict__.items():
            if key in self._RESERVED or key.startswith("_"):
                continue
            if _is_sensitive_key(key):
                payload[key] = REDACTED
            else:
                payload[key] = redact_sensitive_value(value)

        if record.exc_info:
            payload["exception"] = redact_sensitive_text(self.formatException(record.exc_info))
        if record.stack_info:
            payload["stack"] = redact_sensitive_text(self.formatStack(record.stack_info))
        return json.dumps(payload, separators=(",", ":"), default=str)


def configure_logging(level: str = "INFO") -> None:
    """Configure root logging with structured JSON output and redaction."""

    root = logging.getLogger()
    root.setLevel(level.upper())
    root.handlers.clear()

    handler = logging.StreamHandler()
    handler.setLevel(level.upper())
    handler.setFormatter(JsonFormatter())
    handler.addFilter(RedactionFilter())

    root.addHandler(handler)

    for logger_name in ("uvicorn", "uvicorn.error", "uvicorn.access"):
        logger = logging.getLogger(logger_name)
        logger.handlers.clear()
        logger.propagate = True
