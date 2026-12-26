"""API error handlers."""

import logging

from fastapi import FastAPI, HTTPException, Request
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse

logger = logging.getLogger(__name__)


def _error_payload(message: str, code: str) -> dict[str, object]:
    return {"error": {"code": code, "message": message}}


async def http_exception_handler(request: Request, exc: Exception) -> JSONResponse:
    """Return consistent JSON for HTTP exceptions."""
    _ = request
    if not isinstance(exc, HTTPException):
        return await unhandled_exception_handler(request, exc)
    detail = exc.detail if isinstance(exc.detail, str) else "Request failed"
    code = "http_error"
    if exc.status_code == 401:
        code = "unauthorized"
    elif exc.status_code == 403:
        code = "forbidden"
    elif exc.status_code == 404:
        code = "not_found"
    return JSONResponse(
        status_code=exc.status_code,
        content=_error_payload(detail, code),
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
