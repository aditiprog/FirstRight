"""Part 1: login, access, history, private data and live updates, without the other parts."""
import uuid
from concurrent.futures import ThreadPoolExecutor
from datetime import UTC, datetime, timedelta

import jwt
import pytest
from alembic import command
from alembic.config import Config
from conftest import BACKEND_DIR, PASSWORD, new_phone
from fastapi import HTTPException
from sqlalchemy import func, select, text
from sqlalchemy.exc import DBAPIError
from starlette.websockets import WebSocketDisconnect

from app import websocket
from app.access import get_incident_for
from app.audit import log_event
from app.config import settings
from app.db import engine
from app.models import AuditEvent, IncidentStatus, RefreshToken, Role
from app.websocket import notify


def signup_body(**changes) -> dict:
    return {
        "name": "Asha", "phone": new_phone(), "second_phone": new_phone(),
        "address": "5 Lake Road, Bhopal", "password": PASSWORD,
    } | changes


def bearer(token: str) -> dict[str, str]:
    return {"Authorization": f"Bearer {token}"}


# ---------- Server and tables ----------

def test_health(client):
    answer = client.get("/health")
    assert answer.json() == {"status": "ok"}
    assert answer.headers["x-request-id"]


def test_migrations_match_models():
    command.check(Config(BACKEND_DIR / "alembic.ini"))


# ---------- Signup ----------

def test_signup_makes_family_only(client):
    answer = client.post("/auth/signup", json=signup_body(role="DISPATCHER"))
    assert answer.status_code == 201
    assert answer.json()["role"] == "FAMILY"
    me = client.get("/me", headers=bearer(answer.json()["access_token"])).json()
    assert me["role"] == "FAMILY"


def test_me_gives_readable_details(client):
    body = signup_body()
    token = client.post("/auth/signup", json=body).json()["access_token"]
    me = client.get("/me", headers=bearer(token)).json()
    assert {k: me[k] for k in ("name", "phone", "second_phone", "address")} == {
        k: body[k] for k in ("name", "phone", "second_phone", "address")
    }


def test_same_phone_twice_gives_409(client):
    body = signup_body()
    assert client.post("/auth/signup", json=body).status_code == 201
    assert client.post("/auth/signup", json=body).status_code == 409


@pytest.mark.parametrize(
    "changes",
    [
        {"phone": "9876543210"},
        {"phone": "+915876543210"},
        {"phone": "+9198765432100"},
        {"phone": "+91९८७६५४३२१०"},
        {"phone": "+919876543210", "second_phone": "+919876543210"},
        {"password": "abc-123"},
        {"name": "   "},
    ],
)
def test_bad_signup_is_refused_and_not_repeated(client, changes):
    body = signup_body(**changes)
    answer = client.post("/auth/signup", json=body)
    assert answer.status_code == 422
    assert body["password"] not in answer.text
    assert body["phone"] not in answer.text


def test_private_data_is_not_readable_in_the_database(client, db):
    body = signup_body()
    client.post("/auth/signup", json=body)
    row = str(db.execute(text("SELECT * FROM users")).one())
    for private in (body["phone"], body["second_phone"], body["address"], body["password"]):
        assert private not in row


def test_wrong_phone_gives_a_clear_message(client):
    answer = client.post("/auth/signup", json=signup_body(phone="9876543210"))
    assert [e["msg"] for e in answer.json()["detail"]] == ["Write the phone number as +91 and 10 digits"]


# ---------- Login ----------

@pytest.mark.parametrize("role", list(Role))
def test_every_role_can_log_in(client, make_user, role):
    user = make_user(role)
    answer = client.post("/auth/login", json={"phone": user.phone, "password": PASSWORD})
    assert answer.status_code == 200
    assert answer.json()["role"] == role


def test_wrong_phone_and_wrong_password_look_the_same(client, make_user):
    user = make_user()
    wrong_password = client.post("/auth/login", json={"phone": user.phone, "password": "wrong"})
    wrong_phone = client.post("/auth/login", json={"phone": new_phone(), "password": PASSWORD})
    assert wrong_password.status_code == wrong_phone.status_code == 401
    assert wrong_password.json() == wrong_phone.json()


def test_five_wrong_tries_give_429(client, make_user):
    user, other = make_user(), make_user()
    wrong = {"phone": user.phone, "password": "wrong"}
    assert [client.post("/auth/login", json=wrong).status_code for _ in range(6)] == [401] * 5 + [429]
    # Even the right password must wait now, but another user must not.
    assert client.post("/auth/login", json=wrong | {"password": PASSWORD}).status_code == 429
    assert client.post("/auth/login", json={"phone": other.phone, "password": PASSWORD}).status_code == 200


def test_good_logins_do_not_count_as_wrong_tries(client, make_user):
    user = make_user()
    right = {"phone": user.phone, "password": PASSWORD}
    assert [client.post("/auth/login", json=right).status_code for _ in range(7)] == [200] * 7


# ---------- Tokens ----------

@pytest.mark.parametrize("headers", [{}, bearer("nonsense")])
def test_me_needs_a_token(client, headers):
    assert client.get("/me", headers=headers).status_code == 401


def test_expired_or_forged_token_is_refused(client, make_user):
    user = make_user()
    past, future = (datetime.now(UTC) + timedelta(minutes=m) for m in (-1, 5))
    expired = jwt.encode({"sub": str(user.id), "exp": past}, settings.jwt_secret, "HS256")
    forged = jwt.encode({"sub": str(user.id), "exp": future}, "x" * 40, "HS256")
    for token in (expired, forged):
        assert client.get("/me", headers=bearer(token)).status_code == 401


def test_reused_refresh_token_signs_out_everywhere(client, db):
    first = client.post("/auth/signup", json=signup_body()).json()
    second = client.post("/auth/refresh", json={"refresh_token": first["refresh_token"]})
    assert second.status_code == 200
    assert client.post("/auth/refresh", json={"refresh_token": first["refresh_token"]}).status_code == 401
    newest = second.json()["refresh_token"]
    assert client.post("/auth/refresh", json={"refresh_token": newest}).status_code == 401
    assert db.scalar(select(func.count()).where(RefreshToken.revoked_at.is_(None))) == 0


def test_same_refresh_token_at_the_same_moment_works_once(client):
    token = client.post("/auth/signup", json=signup_body()).json()["refresh_token"]
    with ThreadPoolExecutor(4) as pool:
        answers = pool.map(
            lambda _: client.post("/auth/refresh", json={"refresh_token": token}).status_code, range(4)
        )
        assert sorted(answers) == [200, 401, 401, 401]


def test_expired_refresh_token_is_refused(client, db):
    token = client.post("/auth/signup", json=signup_body()).json()["refresh_token"]
    db.scalars(select(RefreshToken)).one().expires_at = datetime.now(UTC) - timedelta(seconds=1)
    db.commit()
    assert client.post("/auth/refresh", json={"refresh_token": token}).status_code == 401


def test_logout_ends_one_phone_or_all(client):
    body = signup_body()
    login = {"phone": body["phone"], "password": PASSWORD}
    client.post("/auth/signup", json=body)
    phones = [client.post("/auth/login", json=login).json() for _ in range(3)]
    headers = bearer(phones[0]["access_token"])

    def can_refresh(phone):
        token = {"refresh_token": phone["refresh_token"]}
        answer = client.post("/auth/refresh", json=token)
        return answer.status_code == 200

    one = {"refresh_token": phones[0]["refresh_token"]}
    assert client.post("/auth/logout", json=one, headers=headers).status_code == 204
    assert can_refresh(phones[1])
    assert client.post("/auth/logout", headers=headers).status_code == 204
    assert not can_refresh(phones[2])
    assert client.post("/auth/logout").status_code == 401


# ---------- Access ----------

@pytest.fixture
def scene(make_user, make_ambulance, make_incident):
    """One incident that is on the way, and everyone who may or may not see it."""
    make_ambulance("AMB-1")
    make_ambulance("AMB-2")
    people = {
        "family": make_user(),
        "other_family": make_user(),
        "dispatcher": make_user(Role.DISPATCHER),
        "other_dispatcher": make_user(Role.DISPATCHER),
        "crew": make_user(Role.CREW, "AMB-1"),
        "other_crew": make_user(Role.CREW, "AMB-2"),
        "idle_crew": make_user(Role.CREW),
        "vendor": make_user(Role.VENDOR),
    }
    incident = make_incident(
        people["family"], dispatcher_id=people["dispatcher"].id, ambulance_id="AMB-1",
        status=IncidentStatus.AMBULANCE_ON_THE_WAY,
    )
    return people, incident


@pytest.mark.parametrize(
    ("who", "contact", "timeline"),
    [
        ("dispatcher", 200, 200),
        ("crew", 200, 200),
        ("other_dispatcher", 403, 200),
        ("family", 403, 200),
        ("other_family", 404, 404),
        ("other_crew", 404, 404),
        ("idle_crew", 404, 404),
        ("vendor", 404, 404),
    ],
)
def test_who_can_open_an_incident(client, auth, scene, who, contact, timeline):
    people, incident = scene
    headers = auth(people[who])
    assert client.get(f"/incidents/{incident.id}/contact", headers=headers).status_code == contact
    assert client.get(f"/incidents/{incident.id}/timeline", headers=headers).status_code == timeline


def test_crew_without_ambulance_cannot_open_an_unassigned_incident(db, make_user, make_incident):
    incident = make_incident(make_user())
    with pytest.raises(HTTPException) as error:
        get_incident_for(db, make_user(Role.CREW), incident.id)
    assert error.value.status_code == 404


@pytest.mark.parametrize("who", ["dispatcher", "crew"])
def test_contact_closes_when_finished(client, auth, db, scene, who):
    people, incident = scene
    incident.status = IncidentStatus.FINISHED
    db.commit()
    assert client.get(f"/incidents/{incident.id}/contact", headers=auth(people[who])).status_code == 403


def test_role_comes_from_the_database_and_not_the_token(client, auth, db, scene):
    people, incident = scene
    headers = auth(people["dispatcher"])
    people["dispatcher"].role = Role.VENDOR
    db.commit()
    assert client.get(f"/incidents/{incident.id}/contact", headers=headers).status_code == 404


def test_lock_makes_the_next_change_wait(db, make_user, make_incident):
    family = make_user()
    incident = make_incident(family)
    get_incident_for(db, family, incident.id, lock=True)
    with engine.connect() as other, pytest.raises(DBAPIError, match="could not obtain lock"):
        other.execute(text("SELECT 1 FROM incidents FOR UPDATE NOWAIT"))
    db.rollback()


# ---------- History log ----------

@pytest.mark.parametrize(
    "change",
    ["UPDATE audit_events SET action = 'X'", "DELETE FROM audit_events", "TRUNCATE audit_events"],
)
def test_log_rows_cannot_be_changed(db, change):
    log_event(db, None, "TEST", "test", "1")
    db.commit()
    with pytest.raises(DBAPIError, match="append-only"):
        db.execute(text(change))


def test_each_contact_view_adds_one_log_row(client, auth, db, scene):
    people, incident = scene
    headers = auth(people["dispatcher"])
    for _ in range(2):
        answer = client.get(f"/incidents/{incident.id}/contact", headers=headers)
        assert answer.json()["phone"] == people["family"].phone
    rows = db.scalars(select(AuditEvent).where(AuditEvent.incident_id == incident.id)).all()
    assert [row.action for row in rows] == ["CONTACT_VIEWED"] * 2
    assert {row.actor_id for row in rows} == {people["dispatcher"].id}
    assert rows[1].request_id == answer.headers["x-request-id"]


def test_timeline_shows_roles_and_no_names(client, auth, db, scene):
    people, incident = scene
    log_event(db, people["dispatcher"], "INCIDENT_CLAIMED", "incident", incident.id, incident.id)
    log_event(db, None, "STATUS_CHANGED", "incident", incident.id, incident.id, "OFFER_SENT", "NEW")
    db.commit()
    answer = client.get(f"/incidents/{incident.id}/timeline", headers=auth(people["family"]))
    events = answer.json()
    assert [(e["actor"], e["old_value"], e["new_value"]) for e in events] == [
        ("DISPATCHER", None, None), ("SYSTEM", "OFFER_SENT", "NEW"),
    ]
    assert events[0]["created_at"].endswith("Z")
    assert people["dispatcher"].name not in answer.text


# ---------- Live updates ----------

@pytest.mark.parametrize("who", ["dispatcher", "other_dispatcher", "family", "crew", "vendor"])
def test_live_message_holds_only_type_and_incident_id(client, auth, db, scene, who):
    people, incident = scene
    with client.websocket_connect("/ws", headers=auth(people[who])) as socket:
        notify(db, "STATUS_CHANGED", incident, vendor_id=people["vendor"].id)
        assert socket.receive_json() == {"type": "STATUS_CHANGED", "incident_id": str(incident.id)}


@pytest.mark.parametrize("who", ["other_family", "other_crew", "idle_crew", "vendor"])
def test_live_message_skips_everyone_else(client, auth, db, scene, make_incident, who):
    people, incident = scene
    # The second message is for them. If the first one also came, it would arrive before it.
    own = make_incident(people["other_family"], ambulance_id="AMB-2")
    people["idle_crew"].ambulance_id = "AMB-2"
    db.commit()
    with client.websocket_connect("/ws", headers=auth(people[who])) as socket:
        notify(db, "FIRST", incident)
        notify(db, "SECOND", own, vendor_id=people["vendor"].id)
        assert socket.receive_json()["type"] == "SECOND"


@pytest.mark.parametrize("headers", [{}, bearer("nonsense")])
def test_live_updates_need_a_token(client, headers):
    with pytest.raises(WebSocketDisconnect), client.websocket_connect("/ws", headers=headers):
        pass


def test_live_updates_stop_when_the_token_ends(client, make_user):
    user = make_user()
    soon = datetime.now(UTC) + timedelta(seconds=2)
    token = jwt.encode({"sub": str(user.id), "exp": soon}, settings.jwt_secret, "HS256")
    with client.websocket_connect("/ws", headers=bearer(token)) as socket:
        with pytest.raises(WebSocketDisconnect) as closed:
            socket.receive_json()
    assert closed.value.code == websocket.TOKEN_ENDED
    assert websocket.connections.user_ids() == []


def test_a_failed_live_update_does_not_raise(client, auth, db, scene, monkeypatch):
    people, incident = scene
    with client.websocket_connect("/ws", headers=auth(people["family"])):
        monkeypatch.setattr(websocket.connections, "send", lambda *_: 1 / 0)
        notify(db, "STATUS_CHANGED", incident)


def test_unknown_incident_gives_404(client, auth, make_user):
    headers = auth(make_user(Role.DISPATCHER))
    assert client.get(f"/incidents/{uuid.uuid4()}/timeline", headers=headers).status_code == 404


