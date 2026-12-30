"""Append-only history log."""
import uuid
from contextvars import ContextVar

from sqlalchemy.orm import Session

from app.models import AuditEvent, User

# main.py sets this for each request, so all rows of one request can be found together.
current_request_id: ContextVar[str | None] = ContextVar("current_request_id", default=None)


def log_event(
    db: Session,
    actor: User | None,
    action: str,
    entity: str,
    entity_id: object,
    incident_id: uuid.UUID | None = None,
    old_value: str | None = None,
    new_value: str | None = None,
) -> None:
    """Call this before db.commit(), so the change and its log row are saved together.

    actor is None when the system did it. Never put a name, phone or address in a value:
    log rows cannot be deleted, and everyone in the incident can read them.
    """
    db.add(
        AuditEvent(
            actor_id=actor.id if actor else None,
            action=action,
            entity=entity,
            entity_id=str(entity_id),
            incident_id=incident_id,
            old_value=old_value,
            new_value=new_value,
            request_id=current_request_id.get(),
        )
    )
