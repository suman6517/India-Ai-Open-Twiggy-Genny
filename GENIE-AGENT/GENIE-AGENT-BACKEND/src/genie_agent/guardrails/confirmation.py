"""Order confirmation state machine."""

from __future__ import annotations

from dataclasses import dataclass
from datetime import UTC, datetime
from typing import Any

from genie_agent.agent.state import ConfirmationStatus, PendingConfirmation


@dataclass(slots=True)
class ConfirmationDecision:
    ok: bool
    status: ConfirmationStatus
    reason: str | None = None


def _parse_expiry(value: str | None) -> datetime | None:
    if not value:
        return None
    try:
        dt = datetime.fromisoformat(value.replace("Z", "+00:00"))
        if dt.tzinfo is None:
            dt = dt.replace(tzinfo=UTC)
        return dt
    except ValueError:
        return None


def is_expired(pending: PendingConfirmation, *, now: datetime | None = None) -> bool:
    expiry = _parse_expiry(pending.expires_at)
    if expiry is None:
        return False
    current = now or datetime.now(UTC)
    return current >= expiry


def invalidate(pending: PendingConfirmation | None, reason: str) -> PendingConfirmation:
    base = pending or PendingConfirmation()
    return base.model_copy(
        update={"status": ConfirmationStatus.INVALIDATED, "preview_summary": reason}
    )


def mark_previewed(preview: dict[str, Any], *, address_id: str) -> PendingConfirmation:
    """Build pending confirmation from preview_order structured result."""
    return PendingConfirmation(
        status=ConfirmationStatus.AWAITING_USER_CONFIRMATION,
        confirmation_id=str(preview.get("confirmationId") or "") or None,
        address_id=address_id,
        cart_id=str(preview.get("cartId") or "") or None,
        cart_version=preview.get("cartVersion")
        if isinstance(preview.get("cartVersion"), int)
        else None,
        item_total=_as_float(preview.get("itemTotal")),
        grand_total=_as_float(preview.get("grandTotal")),
        currency=str(preview.get("currency") or "") or None,
        confirmation_required=preview.get("confirmationRequired")
        if isinstance(preview.get("confirmationRequired"), bool)
        else None,
        expires_at=str(preview.get("confirmationExpiresAt") or "") or None,
        preview_summary="Preview captured; explicit confirmation required before place_order.",
    )


def can_place_order(
    pending: PendingConfirmation | None,
    *,
    user_confirmed: bool,
    confirmation_id: str | None,
    address_id: str | None,
) -> ConfirmationDecision:
    if pending is None or pending.status == ConfirmationStatus.NONE:
        return ConfirmationDecision(
            False, ConfirmationStatus.NONE, "Order preview is required before placing an order."
        )
    if pending.status in {
        ConfirmationStatus.INVALIDATED,
        ConfirmationStatus.EXPIRED,
        ConfirmationStatus.REJECTED,
    }:
        return ConfirmationDecision(
            False,
            pending.status,
            "Previous confirmation is no longer valid. Please preview the order again.",
        )
    if is_expired(pending):
        return ConfirmationDecision(
            False,
            ConfirmationStatus.EXPIRED,
            "Confirmation has expired. Please preview the order again.",
        )
    if not pending.confirmation_id:
        return ConfirmationDecision(
            False, ConfirmationStatus.INVALIDATED, "Missing confirmation ID from preview."
        )
    if confirmation_id and confirmation_id != pending.confirmation_id:
        return ConfirmationDecision(
            False,
            ConfirmationStatus.INVALIDATED,
            "Confirmation ID does not match the latest preview.",
        )
    if not pending.address_id or (address_id and address_id != pending.address_id):
        return ConfirmationDecision(
            False,
            ConfirmationStatus.INVALIDATED,
            "Address changed or missing. Please preview again.",
        )
    if not user_confirmed:
        return ConfirmationDecision(
            False,
            ConfirmationStatus.AWAITING_USER_CONFIRMATION,
            "Explicit confirmation is required before placing the order.",
        )
    return ConfirmationDecision(True, ConfirmationStatus.CONFIRMED, None)


def _as_float(value: Any) -> float | None:
    if isinstance(value, (int, float)):
        return float(value)
    if isinstance(value, str):
        try:
            return float(value)
        except ValueError:
            return None
    return None
