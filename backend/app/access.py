"""Who may open which incident."""
import uuid

from fastapi import HTTPException
from sqlalchemy import select
from sqlalchemy.orm import Session

from app.models import Incident, IncidentStatus, Role, User


def _may_see(user: User, incident: Incident) -> bool:
    match user.role:
        case Role.DISPATCHER:
            return True
        case Role.FAMILY:
            return incident.reporter_id == user.id
        case Role.CREW:
            return user.ambulance_id is not None and incident.ambulance_id == user.ambulance_id
        case _:  # vendors never can
            return False


def get_incident_for(db: Session, user: User, incident_id: uuid.UUID, lock: bool = False) -> Incident:
    """Gives the incident, or 404 if this user may not see it.

    Use lock=True before you change it. The row then stays locked until commit or rollback.
    """
    query = select(Incident).where(Incident.id == incident_id)
    if lock:
        query = query.with_for_update().execution_options(populate_existing=True)
    incident = db.scalar(query)
    if incident is None or not _may_see(user, incident):
        raise HTTPException(404, "Incident not found")
    return incident


def is_active_dispatcher(user: User, incident: Incident) -> bool:
    """The dispatcher who claimed this incident, until it is FINISHED."""
    return (
        user.role == Role.DISPATCHER
        and incident.dispatcher_id == user.id
        and incident.status != IncidentStatus.FINISHED
    )


def is_active_crew(user: User, incident: Incident) -> bool:
    """The crew of the ambulance on this incident, until it is FINISHED."""
    return (
        user.role == Role.CREW
        and user.ambulance_id is not None
        and incident.ambulance_id == user.ambulance_id
        and incident.status != IncidentStatus.FINISHED
    )
