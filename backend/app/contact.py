"""Contact details and timeline of one incident."""
import uuid

from fastapi import APIRouter, Depends, HTTPException
from sqlalchemy import select
from sqlalchemy.orm import Session

from app.access import get_incident_for, is_active_crew, is_active_dispatcher
from app.audit import log_event
from app.auth import require_role
from app.crypto import decrypt
from app.db import get_db
from app.models import AuditEvent, User
from app.schemas import ContactResponse, TimelineEvent

router = APIRouter(tags=["Part 1: contact"])


@router.get("/incidents/{incident_id}/contact")
def get_contact(
    incident_id: uuid.UUID,
    user: User = Depends(require_role()),
    db: Session = Depends(get_db),
) -> ContactResponse:
    incident = get_incident_for(db, user, incident_id)
    if not (is_active_dispatcher(user, incident) or is_active_crew(user, incident)):
        raise HTTPException(403, "Only the dispatcher or crew working on this incident can see this")

    # Save the log row first. If that fails, nobody sees the details.
    log_event(db, user, "CONTACT_VIEWED", "incident", incident.id, incident.id)
    db.commit()

    reporter = db.get_one(User, incident.reporter_id)
    return ContactResponse(
        name=reporter.name,
        phone=decrypt(reporter.phone_enc),
        second_phone=decrypt(reporter.second_phone_enc) if reporter.second_phone_enc else None,
        address=decrypt(reporter.address_enc) if reporter.address_enc else None,
    )


@router.get("/incidents/{incident_id}/timeline")
def get_timeline(
    incident_id: uuid.UUID,
    user: User = Depends(require_role()),
    db: Session = Depends(get_db),
) -> list[TimelineEvent]:
    """Oldest first. Shows the role of each person and not their name."""
    incident = get_incident_for(db, user, incident_id)
    rows = db.execute(
        select(AuditEvent, User.role)
        .outerjoin(User, User.id == AuditEvent.actor_id)
        .where(AuditEvent.incident_id == incident.id)
        .order_by(AuditEvent.id)
    )
    return [
        TimelineEvent(
            actor=role or "SYSTEM",
            action=event.action,
            old_value=event.old_value,
            new_value=event.new_value,
            created_at=event.created_at,
        )
        for event, role in rows
    ]
