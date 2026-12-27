"""Auth API schemas."""

from __future__ import annotations

from pydantic import BaseModel, ConfigDict, Field


class RegisterRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    email: str
    password: str = Field(min_length=8, max_length=72)
    displayName: str = Field(min_length=1, max_length=100)
    phone: str | None = None


class RegisterResponse(BaseModel):
    model_config = ConfigDict(extra="ignore")

    id: str | None = None
    email: str | None = None
    displayName: str | None = None
    role: str | None = None
    status: str | None = None


class LoginRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    email: str
    password: str = Field(min_length=1, max_length=72)


class LoginResponse(BaseModel):
    model_config = ConfigDict(extra="forbid")

    session_token: str
    token_type: str = "Bearer"  # noqa: S105
    expires_in: int
    user: dict[str, object] | None = None


class LogoutRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    session_token: str | None = None


class SessionInfoResponse(BaseModel):
    model_config = ConfigDict(extra="forbid")

    authenticated: bool
    session_id: str | None = None
    user_id: str | None = None
    session_type: str | None = None
    user: dict[str, object] | None = None


class EvalTokenRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    diet: str
    allergens: list[str]
    city: str
    budget: float


class EvalSessionResponse(BaseModel):
    model_config = ConfigDict(extra="forbid")

    token: str
    token_type: str = "Bearer"  # noqa: S105
    expires_in: int | None = None
    session_type: str = "evaluation"
