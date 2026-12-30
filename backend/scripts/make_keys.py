"""Makes the secrets for .env.

python scripts/make_keys.py           prints them, so you can paste them into .env
python scripts/make_keys.py --write   makes .env from .env.example with the secrets filled in
"""
import secrets
import sys
from pathlib import Path

from cryptography.fernet import Fernet

BACKEND_DIR = Path(__file__).resolve().parent.parent


def make_keys() -> dict[str, str]:
    return {
        "JWT_SECRET": secrets.token_urlsafe(48),
        "FIELD_KEY": Fernet.generate_key().decode(),
        "PHONE_INDEX_KEY": secrets.token_urlsafe(48),
    }


def write_env() -> None:
    env_file = BACKEND_DIR / ".env"
    keys = make_keys() | {"SEED_PASSWORD": secrets.token_urlsafe(9)}
    lines = (BACKEND_DIR / ".env.example").read_text(encoding="utf-8").splitlines()
    filled = [f"{line}{keys[line[:-1]]}" if line[:-1] in keys else line for line in lines]
    try:
        # "x" refuses to replace a file. A new FIELD_KEY would make saved phones unreadable.
        with env_file.open("x", encoding="utf-8") as file:
            file.write("\n".join(filled) + "\n")
    except FileExistsError:
        sys.exit(f"{env_file} already exists, so nothing was changed.")
    print(f"Made {env_file}. Do not share or commit it.")


if __name__ == "__main__":
    if sys.argv[1:] == ["--write"]:
        write_env()
    elif not sys.argv[1:]:
        for name, value in make_keys().items():
            print(f"{name}={value}")
    else:
        sys.exit(__doc__)
