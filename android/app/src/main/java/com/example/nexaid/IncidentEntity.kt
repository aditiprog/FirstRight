package com.example.nexaid

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "incidents")
data class IncidentEntity(
    @PrimaryKey
    val incidentId: String,
    val createdAtMs: Long,
    val selectedIssuesJson: String,
    val ageGroup: String,
    val patientCount: String,
    val talking: String,
    val details: String,
    val aiSummary: String,
    val redFlagTag: String,
    val verifyTag: String,
    val decisionsJson: String,
    val protocolVersion: String = "1.0",
    val syncStatus: String = SYNC_PENDING,
    val syncedAtMs: Long? = null
) {
    companion object {
        const val SYNC_PENDING = "PENDING"
        const val SYNC_SYNCED = "SYNCED"
        const val SYNC_FAILED = "FAILED"
    }
}