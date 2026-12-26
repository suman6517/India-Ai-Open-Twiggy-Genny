"""API error handlers."""

import logging

from fastapi import FastAPI, HTTPException, Request
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse

logger = logging.getLogger(__name__)


def _error_payload(message: str, code: str, details: object | None = None) -> dict[str, object]:
    err: dict[str, object] = {"code": code, "message": message}
    if details:
        err["details"] = details
    return {"error": err}


async def http_exception_handler(request: Request, exc: Exception) -> JSONResponse:
    """Return consistent JSON for HTTP exceptions."""
    _ = request
    if not isinstance(exc, HTTPException):
        return await unhandled_exception_handler(request, exc)
    details = None
    if isinstance(exc.detail, str):
        detail = exc.detail
    elif isinstance(exc.detail, dict):
        msg = exc.detail.get("message")
        detail = msg if isinstance(msg, str) and msg else "Request failed"
        raw_details = exc.detail.get("details")
        if isinstance(raw_details, dict):
            # keep only safe string:string field errors
            safe = {
                str(k): str(v)
                for k, v in raw_details.items()
                if isinstance(k, str) and isinstance(v, str)
            }
            details = safe or None
    else:
        detail = "Request failed"
    code = "http_error"
    if exc.status_code == 401:
        code = "unauthorized"
    elif exc.status_code == 403:
        code = "forbidden"
    elif exc.status_code == 404:
        code = "not_found"
    return JSONResponse(
        status_code=exc.status_code,
        content=_error_payload(detail, code, details),
        headers=exc.headers,
    )


async def validation_exception_handler(request: Request, exc: Exception) -> JSONResponse:
    """Return validation errors without leaking internal details."""
    _ = request
    if not isinstance(exc, RequestValidationError):
        return await unhandled_exception_handler(request, exc)
    return JSONResponse(
        status_code=422,
        content={
            "error": {
                "code": "validation_error",
                "message": "Request validation failed",
                "details": exc.errors(),
            }
        },
    )


async def unhandled_exception_handler(request: Request, exc: Exception) -> JSONResponse:
    """Handle unexpected errors safely."""
    _ = (request, exc)
    logger.exception("unhandled_error")
    return JSONResponse(
        status_code=500,
        content=_error_payload("Internal server error", "internal_error"),
    )


def register_exception_handlers(app: FastAPI) -> None:
    """Register API exception handlers."""
    app.add_exception_handler(HTTPException, http_exception_handler)
    app.add_exception_handler(RequestValidationError, validation_exception_handler)
    app.add_exception_handler(Exception, unhandled_exception_handler)
