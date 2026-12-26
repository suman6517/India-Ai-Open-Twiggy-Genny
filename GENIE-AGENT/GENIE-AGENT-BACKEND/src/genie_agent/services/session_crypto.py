"""Encryption helpers for server-side session secrets."""

from __future__ import annotations

import base64
import hashlib

from cryptography.fernet import Fernet, InvalidToken


class SessionCrypto:
    """Encrypt/decrypt sensitive session values at rest."""

    def __init__(self, key_material: str) -> None:
        if not key_material.strip():
            raise ValueError("auth_session_encryption_key must be configured")
        digest = hashlib.sha256(key_material.encode("utf-8")).digest()
        key = base64.urlsafe_b64encode(digest)
        self._fernet = Fernet(key)

    def encrypt(self, value: str) -> str:
        return self._fernet.encrypt(value.encode("utf-8")).decode("utf-8")

    def decrypt(self, value: str) -> str:
        try:
            return self._fernet.decrypt(value.encode("utf-8")).decode("utf-8")
        except InvalidToken as exc:
            raise ValueError("Invalid encrypted session value") from exc
