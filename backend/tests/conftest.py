"""Shared test helpers for all parts.

Tests use their own database, firstright_test. It is deleted and made again on each run,
so your own data in the firstright database is never touched.
"""
import os
import sys
import uuid
from collections.abc import Iterator
from itertools import count
from pathlib import Path

import pytest
from cryptography.fernet import Fernet
from dotenv import dotenv_values
from sqlalchemy import create_engine, make_url, text

BACKEND_DIR = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(BACKEND_DIR))

LOCAL_DB = "postgresql+psycopg://firstright:localdev@127.0.0.1:5432/firstright"
main_url = make_url(
    os.environ.get("DATABASE_URL") or dotenv_values(BACKEND_DIR / ".env").get("DATABASE_URL") or LOCAL_DB
)
test_url = main_url.set(database="firstright_test")

# Set before anything imports app. These win over .env, so tests never use real keys or paid services.
os.environ.update(
    DATABASE_URL=test_url.render_as_string(hide_password=False),
    JWT_SECRET="test-only-jwt-secret-that-is-long-enough",
    FIELD_KEY=Fernet.generate_key().decode(),
    PHONE_INDEX_KEY="test-only-phone-index-key-that-is-long",
    GROK_API_KEY="", GEMINI_API_KEY="", OLLAMA_MODEL="", ORS_API_KEY="",
    OFFER_TIMEOUT_SEC="60", MAX_LOCATION_AGE_SEC="120",
)

from alembic import command  # noqa: E402
from alembic.config import Config  # noqa: E402
from fastapi.testclient import TestClient  # noqa: E402
from sqlalchemy.orm import Session  # noqa: E402

from app.auth import login_limiter  # noqa: E402
from app.crypto import encrypt, hash_password, phone_index  # noqa: E402
from app.db import Base, SessionLocal, engine  # noqa: E402
from app.main import app  # noqa: E402
from app.models import Ambulance, Incident, LocationSource, Role, User  # noqa: E402

PASSWORD = "correct-horse-1"
PASSWORD_HASH = hash_password(PASSWORD)
_numbers = count(1)


def new_phone() -> str:
    return f"+9170{next(_numbers):08d}"


@pytest.fixture(scope="session", autouse=True)
def database() -> Iterator[None]:
    admin = create_engine(main_url.set(database="postgres"), isolation_level="AUTOCOMMIT")
    with admin.connect() as connection:
        connection.execute(text("DROP DATABASE IF EXISTS firstright_test WITH (FORCE)"))
        connection.execute(text("CREATE DATABASE firstright_test"))
    admin.dispose()
    command.upgrade(Config(BACKEND_DIR / "alembic.ini"), "head")
    yield
    engine.dispose()


@pytest.fixture(autouse=True)
def clean_tables(database) -> None:
    """Each test starts empty. audit_events stays, because its rows cannot be deleted."""
    names = ", ".join(t.name for t in Base.metadata.sorted_tables if t.name != "audit_events")
    with engine.begin() as connection:
        connection.execute(text(f"TRUNCATE {names}"))
    login_limiter.clear()


@pytest.fixture
def db(clean_tables) -> Iterator[Session]:
    with SessionLocal() as session:
        yield session


@pytest.fixture
def client(clean_tables) -> Iterator[TestClient]:
    with TestClient(app) as test_client:
        yield test_client


@pytest.fixture
def make_user(db):
    """make_user(Role.VENDOR) saves a user. user.phone holds the readable number."""

    def make(role: Role = Role.FAMILY, ambulance_id: str | None = None) -> User:
        phone = new_phone()
        user = User(
            role=role, name=f"Test {role.title()}", password_hash=PASSWORD_HASH,
            phone_enc=encrypt(phone), phone_index=phone_index(phone),
            second_phone_enc=encrypt(new_phone()), address_enc=encrypt("12 Test Road, Bhopal"),
            ambulance_id=ambulance_id,
        )
        db.add(user)
        db.commit()
        user.phone = phone
        return user

    return make


@pytest.fixture
def make_ambulance(db, make_user):
    """make_ambulance("AMB-1") saves an ambulance and, if needed, its vendor."""

    def make(ambulance_id: str, vendor: User | None = None, **fields) -> Ambulance:
        values = {"lat": 23.205, "lon": 77.085, "available": True, "verified": True} | fields
        vendor = vendor or make_user(Role.VENDOR)
        ambulance = Ambulance(id=ambulance_id, vendor_id=vendor.id, **values)
        db.add(ambulance)
        db.commit()
        return ambulance

    return make


@pytest.fixture
def make_incident(db):
    """make_incident(family) saves an incident directly, without Part 2."""

    def make(reporter: User, **fields) -> Incident:
        incident = Incident(
            client_report_id=uuid.uuid4(), reporter_id=reporter.id, lat=23.2, lon=77.08,
            location_source=LocationSource.GPS, **fields,
        )
        db.add(incident)
        db.commit()
        return incident

    return make


@pytest.fixture
def auth(client):
    """auth(user) signs in and gives the headers for a request."""

    def headers(user: User) -> dict[str, str]:
        answer = client.post("/auth/login", json={"phone": user.phone, "password": PASSWORD})
        assert answer.status_code == 200, answer.text
        return {"Authorization": f"Bearer {answer.json()['access_token']}"}

    return headers
