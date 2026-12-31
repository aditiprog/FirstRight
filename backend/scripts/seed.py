"""Creates demo staff and three demo ambulances. Safe to run again.

Each run sets the demo passwords to SEED_PASSWORD from .env. If that is empty, it picks one and prints it.
"""
import secrets
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))

from sqlalchemy import select  # noqa: E402

from app.config import settings  # noqa: E402
from app.crypto import encrypt, hash_password, phone_index  # noqa: E402
from app.db import SessionLocal  # noqa: E402
from app.models import Ambulance, Role, User  # noqa: E402

DISPATCHER = "+919000000001"
VENDOR_1, VENDOR_2 = "+919000000011", "+919000000012"
CREW_1, CREW_2 = "+919000000021", "+919000000022"

# phone, role, name, ambulance. These people are not real.
STAFF = [
    (DISPATCHER, Role.DISPATCHER, "Demo Dispatcher", None),
    (VENDOR_1, Role.VENDOR, "Demo Vendor 1", None),
    (VENDOR_2, Role.VENDOR, "Demo Vendor 2", None),
    (CREW_1, Role.CREW, "Demo Crew 1", "AMB-1"),
    (CREW_2, Role.CREW, "Demo Crew 2", "AMB-2"),
]
# id, vendor, lat, lon, available. AMB-3 is not available on purpose, to test the filter in Part 5.
AMBULANCES = [
    ("AMB-1", VENDOR_1, 23.205, 77.085, True),
    ("AMB-2", VENDOR_2, 23.235, 77.120, True),
    ("AMB-3", VENDOR_2, 23.210, 77.090, False),
]


def seed(password: str) -> None:
    with SessionLocal() as db:
        users: dict[str, User] = {}
        for phone, role, name, _ in STAFF:
            user = db.scalar(select(User).where(User.phone_index == phone_index(phone)))
            if user is None:
                user = User(phone_enc=encrypt(phone), phone_index=phone_index(phone))
                db.add(user)
            elif user.role != role:
                sys.exit(f"{phone} already belongs to a {user.role} account, so nothing was changed.")
            user.role, user.name, user.password_hash = role, name, hash_password(password)
            users[phone] = user
        db.flush()

        for ambulance_id, vendor_phone, lat, lon, available in AMBULANCES:
            if db.get(Ambulance, ambulance_id) is None:
                db.add(
                    Ambulance(
                        id=ambulance_id, vendor_id=users[vendor_phone].id, lat=lat, lon=lon,
                        available=available, verified=True, is_demo=True,
                    )
                )
        db.flush()

        for phone, _, _, ambulance_id in STAFF:
            users[phone].ambulance_id = ambulance_id
        db.commit()


if __name__ == "__main__":
    demo_password = settings.seed_password or secrets.token_urlsafe(9)
    seed(demo_password)
    print("Demo accounts:")
    for staff_phone, staff_role, _, staff_ambulance in STAFF:
        print(f"  {staff_role:<11} {staff_phone}  {staff_ambulance or ''}")
    print(f"Password for all of them: {demo_password}")
