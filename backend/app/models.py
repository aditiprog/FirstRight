"""SHARED. Every table and status word. Tell the team before you change it."""
import uuid
from datetime import datetime
from enum import StrEnum

from sqlalchemy import BigInteger, DateTime, Enum, ForeignKey, Identity, Index, String, Text, func, text
from sqlalchemy.dialects.postgresql import JSONB
from sqlalchemy.orm import Mapped, mapped_column, relationship

from app.db import Base


# ---------- Status words and choices ----------

class Role(StrEnum):
    FAMILY = "FAMILY"
    DISPATCHER = "DISPATCHER"
    VENDOR = "VENDOR"
    CREW = "CREW"


class MainIssue(StrEnum):
    SEVERE_BLEEDING = "SEVERE_BLEEDING"
    UNRESPONSIVE = "UNRESPONSIVE"
    BREATHING_ISSUE = "BREATHING_ISSUE"
    MAJOR_TRAUMA = "MAJOR_TRAUMA"
    CHEST_PAIN = "CHEST_PAIN"
    SEIZURE = "SEIZURE"
    STROKE_SIGNS = "STROKE_SIGNS"
    BURNS = "BURNS"


class AgeGroup(StrEnum):
    CHILD = "CHILD"
    ADULT = "ADULT"
    ELDERLY = "ELDERLY"


class LocationSource(StrEnum):
    GPS = "GPS"
    HOME = "HOME"
    MAP = "MAP"


class IncidentStatus(StrEnum):
    """In the order that they happen."""
    NEW = "NEW"
    OFFER_SENT = "OFFER_SENT"
    AMBULANCE_ON_THE_WAY = "AMBULANCE_ON_THE_WAY"
    CREW_LEFT = "CREW_LEFT"
    ARRIVED = "ARRIVED"
    FINISHED = "FINISHED"


class ItemDecision(StrEnum):
    PENDING = "PENDING"
    ACCEPTED = "ACCEPTED"
    OVERRIDDEN = "OVERRIDDEN"


class OfferStatus(StrEnum):
    PENDING = "PENDING"
    ACCEPTED = "ACCEPTED"
    DECLINED = "DECLINED"
    TIMED_OUT = "TIMED_OUT"
    COMPLETED = "COMPLETED"


# ---------- Column helpers ----------

def word(enum_class: type[StrEnum]) -> Enum:
    """Saves a status word as plain text, so a new word needs no migration."""
    return Enum(enum_class, native_enum=False, length=40)


def uuid_key() -> Mapped[uuid.UUID]:
    return mapped_column(primary_key=True, default=uuid.uuid4)


def time_column(**options) -> Mapped[datetime]:
    return mapped_column(DateTime(timezone=True), **options)


# ---------- Tables ----------

class User(Base):
    __tablename__ = "users"

    id: Mapped[uuid.UUID] = uuid_key()
    role: Mapped[Role] = mapped_column(word(Role))
    name: Mapped[str] = mapped_column(String(100))
    password_hash: Mapped[str] = mapped_column(String(255))
    phone_enc: Mapped[str] = mapped_column(Text)
    phone_index: Mapped[str] = mapped_column(String(64), unique=True)
    # Staff accounts have no second phone or address.
    second_phone_enc: Mapped[str | None] = mapped_column(Text)
    address_enc: Mapped[str | None] = mapped_column(Text)
    # Only for CREW. users and ambulances point at each other, so migration 0002 adds this link.
    ambulance_id: Mapped[str | None] = mapped_column(
        ForeignKey("ambulances.id", name="fk_users_ambulance_id_ambulances", use_alter=True)
    )


class RefreshToken(Base):
    __tablename__ = "refresh_tokens"

    id: Mapped[uuid.UUID] = uuid_key()
    user_id: Mapped[uuid.UUID] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"), index=True)
    token_hash: Mapped[str] = mapped_column(String(64), unique=True)
    expires_at: Mapped[datetime] = time_column()
    revoked_at: Mapped[datetime | None] = time_column()


class AuditEvent(Base):
    """Append-only. A database trigger blocks UPDATE, DELETE and TRUNCATE.

    There are no foreign keys on purpose: the history stays after a report is deleted.
    """
    __tablename__ = "audit_events"

    id: Mapped[int] = mapped_column(BigInteger, Identity(always=True), primary_key=True)
    actor_id: Mapped[uuid.UUID | None]
    action: Mapped[str] = mapped_column(String(60))
    entity: Mapped[str] = mapped_column(String(60))
    entity_id: Mapped[str] = mapped_column(String(100))
    incident_id: Mapped[uuid.UUID | None] = mapped_column(index=True)
    old_value: Mapped[str | None] = mapped_column(Text)
    new_value: Mapped[str | None] = mapped_column(Text)
    request_id: Mapped[str | None] = mapped_column(String(36))
    created_at: Mapped[datetime] = time_column(server_default=func.clock_timestamp())


class Incident(Base):
    __tablename__ = "incidents"

    id: Mapped[uuid.UUID] = uuid_key()
    client_report_id: Mapped[uuid.UUID] = mapped_column(unique=True)
    reporter_id: Mapped[uuid.UUID] = mapped_column(ForeignKey("users.id"), index=True)
    dispatcher_id: Mapped[uuid.UUID | None] = mapped_column(ForeignKey("users.id"))
    ambulance_id: Mapped[str | None] = mapped_column(ForeignKey("ambulances.id"), index=True)
    status: Mapped[IncidentStatus] = mapped_column(
        word(IncidentStatus), default=IncidentStatus.NEW, index=True
    )
    main_issues: Mapped[list[str]] = mapped_column(JSONB, default=list)
    # Empty means that the family did not choose an answer.
    age_group: Mapped[AgeGroup | None] = mapped_column(word(AgeGroup))
    patient_count: Mapped[int | None]
    talking: Mapped[bool | None]
    description: Mapped[str] = mapped_column(Text, default="")
    lat: Mapped[float]
    lon: Mapped[float]
    location_source: Mapped[LocationSource] = mapped_column(word(LocationSource))
    summary: Mapped[str] = mapped_column(Text, default="")
    summary_source: Mapped[str] = mapped_column(String(40), default="rules")
    unknowns: Mapped[list[str]] = mapped_column(JSONB, default=list)
    red_flags: Mapped[list[str]] = mapped_column(JSONB, default=list)
    protocol_version: Mapped[str] = mapped_column(String(40), default="")
    created_at: Mapped[datetime] = time_column(server_default=func.now())

    checklist: Mapped[list["ChecklistItem"]] = relationship(
        order_by="ChecklistItem.position", cascade="all, delete-orphan", passive_deletes=True
    )


class ChecklistItem(Base):
    __tablename__ = "checklist_items"

    id: Mapped[uuid.UUID] = uuid_key()
    incident_id: Mapped[uuid.UUID] = mapped_column(
        ForeignKey("incidents.id", ondelete="CASCADE"), index=True
    )
    position: Mapped[int]
    item_key: Mapped[str] = mapped_column(String(60))
    label_en: Mapped[str] = mapped_column(Text)
    label_hi: Mapped[str] = mapped_column(Text)
    reason: Mapped[str] = mapped_column(Text)
    decision: Mapped[ItemDecision] = mapped_column(word(ItemDecision), default=ItemDecision.PENDING)
    override_reason: Mapped[str | None] = mapped_column(Text)


class Hospital(Base):
    __tablename__ = "hospitals"

    id: Mapped[str] = mapped_column(String(60), primary_key=True)  # the map id, such as node/123456
    name: Mapped[str] = mapped_column(Text)
    lat: Mapped[float]
    lon: Mapped[float]
    verified: Mapped[bool] = mapped_column(default=False)


class Ambulance(Base):
    __tablename__ = "ambulances"

    id: Mapped[str] = mapped_column(String(60), primary_key=True)  # such as AMB-1
    vendor_id: Mapped[uuid.UUID] = mapped_column(ForeignKey("users.id"), index=True)
    lat: Mapped[float]
    lon: Mapped[float]
    available: Mapped[bool] = mapped_column(default=False)
    verified: Mapped[bool] = mapped_column(default=False)
    is_demo: Mapped[bool] = mapped_column(default=False)
    updated_at: Mapped[datetime] = time_column(server_default=func.now())


ACTIVE_OFFER = text("status IN ('PENDING', 'ACCEPTED')")


class Offer(Base):
    __tablename__ = "offers"
    # One active offer for each incident and for each ambulance. The database decides,
    # so two dispatchers who tap at the same moment cannot both win.
    __table_args__ = (
        Index("uq_offers_active_incident", "incident_id", unique=True, postgresql_where=ACTIVE_OFFER),
        Index("uq_offers_active_ambulance", "ambulance_id", unique=True, postgresql_where=ACTIVE_OFFER),
    )

    id: Mapped[uuid.UUID] = uuid_key()
    incident_id: Mapped[uuid.UUID] = mapped_column(
        ForeignKey("incidents.id", ondelete="CASCADE"), index=True
    )
    ambulance_id: Mapped[str] = mapped_column(ForeignKey("ambulances.id"))
    vendor_id: Mapped[uuid.UUID] = mapped_column(ForeignKey("users.id"), index=True)
    status: Mapped[OfferStatus] = mapped_column(word(OfferStatus), default=OfferStatus.PENDING)
    eta_minutes: Mapped[float]
    eta_source: Mapped[str] = mapped_column(String(20))  # road or estimate
    expires_at: Mapped[datetime] = time_column()
    created_at: Mapped[datetime] = time_column(server_default=func.now())


class DispatcherAlert(Base):
    __tablename__ = "dispatcher_alerts"

    id: Mapped[uuid.UUID] = uuid_key()
    incident_id: Mapped[uuid.UUID] = mapped_column(
        ForeignKey("incidents.id", ondelete="CASCADE"), index=True
    )
    offer_id: Mapped[uuid.UUID] = mapped_column(ForeignKey("offers.id", ondelete="CASCADE"))
    reason: Mapped[str] = mapped_column(String(60))
    created_at: Mapped[datetime] = time_column(server_default=func.now())
