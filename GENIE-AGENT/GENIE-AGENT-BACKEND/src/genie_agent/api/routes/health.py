"""Health route (minimal scaffold)."""

from fastapi import APIRouter

from genie_agent.schemas.common import HealthResponse

router = APIRouter(tags=["health"])


@router.get("/health", response_model=HealthResponse)
async def health() -> HealthResponse:
    """Liveness/health placeholder endpoint."""
    return HealthResponse(status="ok", service="genie-agent-backend")
