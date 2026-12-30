"""Encryption and password hashing."""
import hashlib
import hmac

from argon2 import PasswordHasher
from argon2.exceptions import InvalidHashError, VerificationError
from cryptography.fernet import Fernet

from app.config import settings

_fernet = Fernet(settings.field_key)
_hasher = PasswordHasher()


def encrypt(value: str) -> str:
    return _fernet.encrypt(value.encode()).decode()


def decrypt(value: str) -> str:
    return _fernet.decrypt(value.encode()).decode()


def phone_index(phone: str) -> str:
    """Keyed hash of a phone number. Login finds a user by it, without a readable number."""
    return hmac.new(settings.phone_index_key.encode(), phone.encode(), hashlib.sha256).hexdigest()


def hash_password(password: str) -> str:
    return _hasher.hash(password)


def verify_password(password_hash: str, password: str) -> bool:
    try:
        return _hasher.verify(password_hash, password)
    except (VerificationError, InvalidHashError):
        return False
