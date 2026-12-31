"""SHARED. Every request and response shape. Tell the team before you change it.

ApiModels.kt has the same class names. A field with "| None" can be empty.
"""
import re
import uuid
from datetime import datetime
from typing import Annotated, Literal

from pydantic import AfterValidator, BaseModel, ConfigDict, Field, StringConstraints, model_validator

from app.models import AgeGroup, IncidentStatus, ItemDecision, LocationSource, MainIssue, OfferStatus, Role


def check_phone(phone: str) -> str:
    # [0-9] and not \d, because \d also matches Hindi and other digits.
    if not re.fullmatch(r"\+91[6-9][0-9]{9}", phone):
        raise ValueError("Write the phone number as +91 and 10 digits")
    return phone


Phone = Annotated[str, StringConstraints(strip_whitespace=True), AfterValidator(check_phone)]
Lat = Annotated[float, Field(ge=-90, le=90, allow_inf_nan=False)]
Lon = Annotated[float, Field(ge=-180, le=180, allow_inf_nan=False)]
EtaSource = Literal["road", "estimate"]


def required_text(max_length: int):
    return Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=max_length)]


class Response(BaseModel):
    """Lets a response be made straight from a database row."""
    model_config = ConfigDict(from_attributes=True)


# ---------- Part 1 ----------

class SignupRequest(BaseModel):
    """No role field on purpose. Signup makes FAMILY accounts only."""
    name: required_text(100)
    phone: Phone
    second_phone: Phone
    address: required_text(500)
    password: str = Field(min_length=8, max_length=128)

    @model_validator(mode="after")
    def phones_differ(self):
        if self.phone == self.second_phone:
            raise ValueError("The second phone number must be different")
        return self


class LoginRequest(BaseModel):
    phone: str = Field(max_length=30)
    password: str = Field(max_length=128)


class RefreshRequest(BaseModel):
    refresh_token: str = Field(max_length=200)


class TokenResponse(Response):
    access_token: str
    refresh_token: str
    role: Role


class MeResponse(Response):
    id: uuid.UUID
    role: Role
    name: str
    phone: str
    second_phone: str | None
    address: str | None
    ambulance_id: str | None


class ContactResponse(Response):
    name: str
    phone: str
    second_phone: str | None
    address: str | None


class TimelineEvent(Response):
    actor: str  # a role such as DISPATCHER, or SYSTEM. Never a person's name
    action: str
    old_value: str | None
    new_value: str | None
    created_at: datetime


class LiveEvent(Response):
    type: str
    incident_id: uuid.UUID


# ---------- Part 2 ----------

class IncidentRequest(BaseModel):
    client_report_id: uuid.UUID
    main_issues: list[MainIssue] = Field(default_factory=list, max_length=len(MainIssue))
    age_group: AgeGroup | None = None
    patient_count: int | None = Field(default=None, ge=1, le=3)  # 3 means 3+
    talking: bool | None = None
    description: str = Field(default="", max_length=2000)
    lat: Lat
    lon: Lon
    location_source: LocationSource


class ChecklistItemResponse(Response):
    id: uuid.UUID
    item_key: str
    label_en: str
    label_hi: str
    reason: str
    decision: ItemDecision
    override_reason: str | None


class IncidentResponse(Response):
    id: uuid.UUID
    status: IncidentStatus
    main_issues: list[MainIssue]
    age_group: AgeGroup | None
    patient_count: int | None
    talking: bool | None
    description: str
    summary: str
    summary_source: str
    unknowns: list[str]
    red_flags: list[str]
    protocol_version: str
    lat: float
    lon: float
    location_source: LocationSource
    dispatcher_id: uuid.UUID | None
    ambulance_id: str | None
    created_at: datetime
    checklist: list[ChecklistItemResponse]


class DecisionRequest(BaseModel):
    decision: ItemDecision
    override_reason: str | None = Field(default=None, max_length=500)


# ---------- Part 3 ----------

class Place(BaseModel):
    lat: Lat
    lon: Lon


class Origin(BaseModel):
    id: str = Field(max_length=60)
    lat: Lat
    lon: Lon


class EtaRequest(BaseModel):
    origins: list[Origin] = Field(min_length=1, max_length=50)
    destination: Place


class EtaResponse(Response):
    id: str
    eta_minutes: float
    eta_source: EtaSource


class HospitalResponse(Response):
    id: str
    name: str
    lat: float
    lon: float
    distance_km: float
    eta_minutes: float
    eta_source: EtaSource
    verified: bool
    warning: str | None


# ---------- Part 4 ----------

class StatusRequest(BaseModel):
    status: IncidentStatus


# ---------- Part 5 ----------

class AmbulanceResponse(Response):
    id: str
    lat: float
    lon: float
    available: bool
    is_fresh: bool
    label: str | None


class MatchResponse(Response):
    ambulance_id: str
    lat: float
    lon: float
    eta_minutes: float
    eta_source: EtaSource
    label: str | None
    already_asked: bool


class OfferRequest(BaseModel):
    ambulance_id: str = Field(max_length=60)


class OfferReply(BaseModel):
    accept: bool


class OfferResponse(Response):
    id: uuid.UUID
    incident_id: uuid.UUID
    ambulance_id: str
    status: OfferStatus
    eta_minutes: float
    eta_source: EtaSource
    expires_at: datetime
    label: str | None


class AlertResponse(Response):
    id: uuid.UUID
    incident_id: uuid.UUID
    offer_id: uuid.UUID
    reason: str
    created_at: datetime
