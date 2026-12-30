"""Signup, login, tokens and the role check."""
import hashlib
import secrets
import threading
import time
import uuid
from collections.abc import Callable
from datetime import UTC, datetime, timedelta

import jwt
from fastapi import APIRouter, Depends, HTTPException, Request
from fastapi.security import HTTPAuthorizationCredentials, HTTPBearer
from sqlalchemy import select, update
from sqlalchemy.exc import IntegrityError
from sqlalchemy.orm import Session

from app.audit import log_event
from app.config import settings
from app.crypto import decrypt, encrypt, hash_password, phone_index, verify_password
from app.db import get_db
from app.models import RefreshToken, Role, User
from app.schemas import LoginRequest, MeResponse, RefreshRequest, SignupRequest, TokenResponse

ACCESS_TOKEN_LIFE = timedelta(minutes=15)
REFRESH_TOKEN_LIFE = timedelta(days=30)
JWT_ALGORITHM = "HS256"

router = APIRouter(tags=["Part 1: auth"])
_bearer = HTTPBearer(auto_error=False, description="Paste the access_token from /auth/login")


# ---------- Login limit ----------

class LoginLimiter:
    """Counts wrong logins. Kept in memory, so run only one server process."""
    WINDOW_SEC = 15 * 60
    PER_PHONE = 5  # from one address
    PER_ADDRESS = 50  # any phone. Higher, because a whole team can share one Wi-Fi

    def __init__(self) -> None:
        self._tries: dict[tuple[str, ...], list[float]] = {}
        self._lock = threading.Lock()

    def start(self, address: str, index: str) -> None:
        """Counts the try before the password check, so many tries at once cannot slip through."""
        now = time.monotonic()
        limits = {(address, index): self.PER_PHONE, (address,): self.PER_ADDRESS}
        with self._lock:
            self._tries = {
                key: recent
                for key, times in self._tries.items()
                if (recent := [t for t in times if now - t < self.WINDOW_SEC])
            }
            if any(len(self._tries.get(key, [])) >= limit for key, limit in limits.items()):
                raise HTTPException(429, "Too many wrong tries. Wait 15 minutes")
            for key in limits:
                self._tries.setdefault(key, []).append(now)

    def succeeded(self, address: str, index: str) -> None:
        with self._lock:
            self._tries.pop((address, index), None)
            if self._tries.get((address,)):
                self._tries[(address,)].pop()

    def clear(self) -> None:
        with self._lock:
            self._tries.clear()


login_limiter = LoginLimiter()

# Checked when the phone is unknown, so both kinds of wrong login take the same time.
_NO_USER_HASH = hash_password(secrets.token_urlsafe(16))


# ---------- Tokens ----------

def _hash_token(token: str) -> str:
    return hashlib.sha256(token.encode()).hexdigest()


def _make_tokens(db: Session, user: User) -> TokenResponse:
    """The caller commits."""
    now = datetime.now(UTC)
    access_token = jwt.encode(
        {"sub": str(user.id), "iat": now, "exp": now + ACCESS_TOKEN_LIFE},
        settings.jwt_secret,
        algorithm=JWT_ALGORITHM,
    )
    refresh_token = secrets.token_urlsafe(48)
    db.add(
        RefreshToken(
            user_id=user.id, token_hash=_hash_token(refresh_token), expires_at=now + REFRESH_TOKEN_LIFE
        )
    )
    return TokenResponse(access_token=access_token, refresh_token=refresh_token, role=user.role)


def _revoke_all_tokens(db: Session, user_id: uuid.UUID) -> None:
    db.execute(
        update(RefreshToken)
        .where(RefreshToken.user_id == user_id, RefreshToken.revoked_at.is_(None))
        .values(revoked_at=datetime.now(UTC))
    )


def read_token(token: str) -> tuple[uuid.UUID, datetime] | None:
    """The user id and the end time of an access token, or None if it is not valid."""
    try:
        claims = jwt.decode(
            token, settings.jwt_secret, algorithms=[JWT_ALGORITHM], options={"require": ["sub", "exp"]}
        )
        return uuid.UUID(claims["sub"]), datetime.fromtimestamp(claims["exp"], UTC)
    except (jwt.InvalidTokenError, ValueError):
        return None


def user_from_token(db: Session, token: str) -> User | None:
    """The user as the database knows them now, or None. The token holds no role."""
    claims = read_token(token)
    return db.get(User, claims[0]) if claims else None


def require_role(*allowed: Role) -> Callable[..., User]:
    """Use: user: User = Depends(require_role(Role.DISPATCHER)). No roles = any signed-in user."""

    def signed_in_user(
        credentials: HTTPAuthorizationCredentials | None = Depends(_bearer),
        db: Session = Depends(get_db),
    ) -> User:
        user = user_from_token(db, credentials.credentials) if credentials else None
        if user is None:
            raise HTTPException(401, "Please sign in", headers={"WWW-Authenticate": "Bearer"})
        if allowed and user.role not in allowed:
            raise HTTPException(403, "Your account cannot do this")
        return user

    return signed_in_user


# ---------- Routes ----------

@router.post("/auth/signup", status_code=201)
def signup(body: SignupRequest, db: Session = Depends(get_db)) -> TokenResponse:
    user = User(
        role=Role.FAMILY,
        name=body.name,
        password_hash=hash_password(body.password),
        phone_enc=encrypt(body.phone),
        phone_index=phone_index(body.phone),
        second_phone_enc=encrypt(body.second_phone),
        address_enc=encrypt(body.address),
    )
    db.add(user)
    try:
        db.flush()
    except IntegrityError:  # phone_index is unique
        db.rollback()
        raise HTTPException(409, "This phone number already has an account") from None
    log_event(db, user, "SIGNED_UP", "user", user.id)
    tokens = _make_tokens(db, user)
    db.commit()
    return tokens


@router.post("/auth/login")
def login(body: LoginRequest, request: Request, db: Session = Depends(get_db)) -> TokenResponse:
    address = request.client.host if request.client else "unknown"
    index = phone_index(body.phone.strip())
    login_limiter.start(address, index)

    user = db.scalar(select(User).where(User.phone_index == index))
    password_ok = verify_password(user.password_hash if user else _NO_USER_HASH, body.password)
    if user is None or not password_ok:
        raise HTTPException(401, "Wrong phone number or password")

    login_limiter.succeeded(address, index)
    log_event(db, user, "LOGGED_IN", "user", user.id)
    tokens = _make_tokens(db, user)
    db.commit()
    return tokens


@router.post("/auth/refresh")
def refresh(body: RefreshRequest, db: Session = Depends(get_db)) -> TokenResponse:
    refused = HTTPException(401, "Please sign in again")
    by_hash = select(RefreshToken).where(RefreshToken.token_hash == _hash_token(body.refresh_token))
    token = db.scalar(by_hash)
    if token is None:
        raise refused

    # One refresh at a time for each user. Then read the token again, because it may have changed.
    user = db.scalar(select(User).where(User.id == token.user_id).with_for_update())
    token = db.scalar(by_hash.execution_options(populate_existing=True))
    if user is None or token is None:
        raise refused

    if token.revoked_at is not None:
        # An old token came back, so someone may have copied it. Sign this user out everywhere.
        _revoke_all_tokens(db, user.id)
        log_event(db, user, "OLD_TOKEN_REUSED", "user", user.id)
        db.commit()
        raise refused
    if token.expires_at <= datetime.now(UTC):
        raise refused

    token.revoked_at = datetime.now(UTC)
    tokens = _make_tokens(db, user)
    db.commit()
    return tokens


@router.post("/auth/logout", status_code=204)
def logout(
    body: RefreshRequest | None = None,
    user: User = Depends(require_role()),
    db: Session = Depends(get_db),
) -> None:
    """With a refresh_token, signs out that phone. With no body, signs the user out everywhere."""
    if body is None:
        _revoke_all_tokens(db, user.id)
    else:
        db.execute(
            update(RefreshToken)
            .where(
                RefreshToken.user_id == user.id,
                RefreshToken.token_hash == _hash_token(body.refresh_token),
                RefreshToken.revoked_at.is_(None),
            )
            .values(revoked_at=datetime.now(UTC))
        )
    log_event(db, user, "LOGGED_OUT", "user", user.id)
    db.commit()


@router.get("/me")
def me(user: User = Depends(require_role())) -> MeResponse:
    return MeResponse(
        id=user.id,
        role=user.role,
        name=user.name,
        phone=decrypt(user.phone_enc),
        second_phone=decrypt(user.second_phone_enc) if user.second_phone_enc else None,
        address=decrypt(user.address_enc) if user.address_enc else None,
        ambulance_id=user.ambulance_id,
    )
