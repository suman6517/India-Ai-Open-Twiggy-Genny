"""Logging utilities."""

import logging

_CONFIGURED = False


def configure_logging(level: str = "INFO") -> None:
    """Configure application logging once."""
    global _CONFIGURED
    resolved_level = getattr(logging, level.upper(), logging.INFO)
    if not _CONFIGURED:
        logging.basicConfig(
            level=resolved_level,
            format="%(asctime)s %(levelname)s [%(name)s] %(message)s",
        )
        _CONFIGURED = True
    logging.getLogger().setLevel(resolved_level)
    logging.getLogger("genie_agent").setLevel(resolved_level)
