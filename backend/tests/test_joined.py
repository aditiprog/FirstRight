"""Contact, timeline and live updates through the real report flow. Needs Part 2."""
import importlib.util
import uuid

import pytest

from app.models import Role

pytestmark = pytest.mark.skipif(
    importlib.util.find_spec("app.incidents") is None, reason="Part 2 is not merged yet"
)

REPORT = {
    "main_issues": ["SEVERE_BLEEDING"], "age_group": "ADULT", "patient_count": 1, "talking": True,
    "description": "Near the lake gate", "lat": 23.2, "lon": 77.08, "location_source": "GPS",
}


def test_report_claim_contact_timeline_and_live_updates(client, auth, make_user):
    family, dispatcher, other = make_user(), make_user(Role.DISPATCHER), make_user(Role.DISPATCHER)
    family_headers, dispatcher_headers, other_headers = auth(family), auth(dispatcher), auth(other)

    with client.websocket_connect("/ws", headers=dispatcher_headers) as socket:
        report = REPORT | {"client_report_id": str(uuid.uuid4())}
        made = client.post("/incidents", json=report, headers=family_headers)
        assert made.is_success, made.text
        incident_id = made.json()["id"]
        message = socket.receive_json()
        assert set(message) == {"type", "incident_id"}
        assert message["incident_id"] == incident_id

    contact = f"/incidents/{incident_id}/contact"
    assert client.get(contact, headers=dispatcher_headers).status_code == 403
    claimed = client.post(f"/incidents/{incident_id}/claim", headers=dispatcher_headers)
    assert claimed.is_success, claimed.text

    assert client.get(contact, headers=dispatcher_headers).json()["phone"] == family.phone
    assert client.get(contact, headers=other_headers).status_code == 403

    timeline = client.get(f"/incidents/{incident_id}/timeline", headers=family_headers).json()
    assert [event["action"] for event in timeline].count("CONTACT_VIEWED") == 1
    assert timeline[0]["actor"] == "FAMILY"
    assert len(timeline) >= 3  # the report, the claim and the contact view
