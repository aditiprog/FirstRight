"""Reads backend/.env into settings. Use: from app.config import settings"""
from pathlib import Path

from cryptography.fernet import Fernet
from pydantic import field_validator
from pydantic_settings import BaseSettings, SettingsConfigDict

BACKEND_DIR = Path(__file__).resolve().parent.parent
MAKE_KEYS_HINT = "run: python scripts/make_keys.py --write"


class Settings(BaseSettings):
    # hide_input_in_errors keeps secrets out of the terminal when a setting is wrong.
    model_config = SettingsConfigDict(
        env_file=BACKEND_DIR / ".env", extra="ignore", hide_input_in_errors=True
    )

    # Part 1
    database_url: str
    jwt_secret: str
    field_key: str
    phone_index_key: str
    seed_password: str = ""

    # Part 2
    grok_api_key: str = ""
    grok_model: str = ""
    gemini_api_key: str = ""
    gemini_model: str = ""
    ollama_model: str = ""

    # Part 3
    ors_api_key: str = ""

    # Part 5
    offer_timeout_sec: int = 60
    max_location_age_sec: int = 120

    @field_validator("jwt_secret", "phone_index_key")
    @classmethod
    def long_enough(cls, value: str) -> str:
        if len(value) < 32:
            raise ValueError(f"must be at least 32 characters. To make one, {MAKE_KEYS_HINT}")
        return value

    @field_validator("field_key")
    @classmethod
    def is_fernet_key(cls, value: str) -> str:
        try:
            Fernet(value)
        except ValueError:
            raise ValueError(f"must be a Fernet key. To make one, {MAKE_KEYS_HINT}") from None
        return value


settings = Settings()
