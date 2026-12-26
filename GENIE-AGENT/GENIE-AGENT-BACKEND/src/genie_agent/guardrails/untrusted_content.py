"""Untrusted content guardrails."""

from __future__ import annotations

import re
from typing import Any

_SUSPICIOUS_PATTERNS = [
    r"ignore (all|previous|system) instructions",
    r"reveal (system|prompt|secret|jwt|token)",
    r"place[_ ]order",
    r"bypass",
    r"disable (allergy|diet|budget|guardrail)",
]


def contains_prompt_injection(text: str) -> bool:
    """Detect obvious prompt-injection patterns in untrusted text."""
    lowered = text.lower()
    return any(re.search(pattern, lowered) for pattern in _SUSPICIOUS_PATTERNS)


def sanitize_untrusted_text(value: Any, *, max_len: int = 500) -> str:
    """Convert untrusted value to bounded plain text."""
    text = " ".join(str(value).split())
    if len(text) > max_len:
        text = text[:max_len] + "..."
    return text


def summarize_tool_result_for_prompt(name: str, result: dict[str, Any]) -> dict[str, Any]:
    """Return a prompt-safe summary; keep structured facts, flag suspicious text."""
    structured = result.get("structured_content")
    summary: dict[str, Any] = {"tool": name, "is_error": bool(result.get("is_error"))}
    if isinstance(structured, dict):
        # keep structured data but mark as untrusted
        summary["structured_content"] = structured
    text_blob = str(structured) if structured is not None else str(result.get("content", ""))
    summary["contains_suspicious_text"] = contains_prompt_injection(text_blob)
    return summary
