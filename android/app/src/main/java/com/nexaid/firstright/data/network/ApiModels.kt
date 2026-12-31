// SHARED. Same class names and fields as backend/app/schemas.py. Tell the team before you change it.
// ApiService turns etaMinutes into eta_minutes, so nobody renames a field by hand.
// Ids and times are text. Read a time with Instant.parse(createdAt).
package com.nexaid.firstright.data.network

import kotlinx.serialization.Serializable

// ---------- Status words and choices ----------

enum class Role { FAMILY, DISPATCHER, VENDOR, CREW }

enum class MainIssue {
    SEVERE_BLEEDING, UNRESPONSIVE, BREATHING_ISSUE, MAJOR_TRAUMA, CHEST_PAIN, SEIZURE, STROKE_SIGNS, BURNS
}

enum class AgeGroup { CHILD, ADULT, ELDERLY }

enum class LocationSource { GPS, HOME, MAP }

/** In the order that they happen. */
enum class IncidentStatus { NEW, OFFER_SENT, AMBULANCE_ON_THE_WAY, CREW_LEFT, ARRIVED, FINISHED }

enum class ItemDecision { PENDING, ACCEPTED, OVERRIDDEN }

enum class OfferStatus { PENDING, ACCEPTED, DECLINED, TIMED_OUT, COMPLETED }

// ---------- Part 1 ----------

@Serializable
data class SignupRequest(
    val name: String,
    val phone: String,
    val secondPhone: String,
    val address: String,
    val password: String,
)

@Serializable
data class LoginRequest(val phone: String, val password: String)

@Serializable
data class RefreshRequest(val refreshToken: String)

@Serializable
data class TokenResponse(val accessToken: String, val refreshToken: String, val role: Role)

@Serializable
data class MeResponse(
    val id: String,
    val role: Role,
    val name: String,
    val phone: String,
    val secondPhone: String?,
    val address: String?,
    val ambulanceId: String?,
)

@Serializable
data class ContactResponse(
    val name: String,
    val phone: String,
    val secondPhone: String?,
    val address: String?,
)

/** actor is a role such as DISPATCHER, or SYSTEM. */
@Serializable
data class TimelineEvent(
    val actor: String,
    val action: String,
    val oldValue: String?,
    val newValue: String?,
    val createdAt: String,
)

/** incidentId is null only for LiveSocket.CONNECTED, which the app makes itself. */
@Serializable
data class LiveEvent(val type: String, val incidentId: String? = null)

// ---------- Part 2 ----------

/** Null means that the family did not choose an answer. patientCount 3 means 3+. */
@Serializable
data class IncidentRequest(
    val clientReportId: String,
    val mainIssues: List<MainIssue>,
    val ageGroup: AgeGroup?,
    val patientCount: Int?,
    val talking: Boolean?,
    val description: String,
    val lat: Double,
    val lon: Double,
    val locationSource: LocationSource,
)

@Serializable
data class IncidentResponse(
    val id: String,
    val status: IncidentStatus,
    val mainIssues: List<MainIssue>,
    val ageGroup: AgeGroup?,
    val patientCount: Int?,
    val talking: Boolean?,
    val description: String,
    val summary: String,
    val summarySource: String,
    val unknowns: List<String>,
    val redFlags: List<String>,
    val protocolVersion: String,
    val lat: Double,
    val lon: Double,
    val locationSource: LocationSource,
    val dispatcherId: String?,
    val ambulanceId: String?,
    val createdAt: String,
    val checklist: List<ChecklistItemResponse>,
)

@Serializable
data class ChecklistItemResponse(
    val id: String,
    val itemKey: String,
    val labelEn: String,
    val labelHi: String,
    val reason: String,
    val decision: ItemDecision,
    val overrideReason: String?,
)

@Serializable
data class DecisionRequest(val decision: ItemDecision, val overrideReason: String? = null)

// ---------- Part 3 ----------

@Serializable
data class Place(val lat: Double, val lon: Double)

@Serializable
data class Origin(val id: String, val lat: Double, val lon: Double)

@Serializable
data class EtaRequest(val origins: List<Origin>, val destination: Place)

/** etaSource is road or estimate. */
@Serializable
data class EtaResponse(val id: String, val etaMinutes: Double, val etaSource: String)

@Serializable
data class HospitalResponse(
    val id: String,
    val name: String,
    val lat: Double,
    val lon: Double,
    val distanceKm: Double,
    val etaMinutes: Double,
    val etaSource: String,
    val verified: Boolean,
    val warning: String?,
)

// ---------- Part 4 ----------

@Serializable
data class StatusRequest(val status: IncidentStatus)

// ---------- Part 5 ----------

@Serializable
data class AmbulanceResponse(
    val id: String,
    val lat: Double,
    val lon: Double,
    val available: Boolean,
    val isFresh: Boolean,
    val label: String?,
)

@Serializable
data class MatchResponse(
    val ambulanceId: String,
    val lat: Double,
    val lon: Double,
    val etaMinutes: Double,
    val etaSource: String,
    val label: String?,
    val alreadyAsked: Boolean,
)

@Serializable
data class OfferRequest(val ambulanceId: String)

@Serializable
data class OfferReply(val accept: Boolean)

@Serializable
data class OfferResponse(
    val id: String,
    val incidentId: String,
    val ambulanceId: String,
    val status: OfferStatus,
    val etaMinutes: Double,
    val etaSource: String,
    val expiresAt: String,
    val label: String?,
)

@Serializable
data class AlertResponse(
    val id: String,
    val incidentId: String,
    val offerId: String,
    val reason: String,
    val createdAt: String,
)
