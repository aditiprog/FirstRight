package com.example.nexaid

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface IncidentDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertIncident(incident: IncidentEntity)

    @Query("SELECT * FROM incidents ORDER BY createdAtMs DESC")
    fun observeAllIncidents(): Flow<List<IncidentEntity>>

    @Query("SELECT * FROM incidents WHERE incidentId = :incidentId LIMIT 1")
    suspend fun getIncidentById(incidentId: String): IncidentEntity?

    @Query("SELECT * FROM incidents WHERE syncStatus != 'SYNCED' ORDER BY createdAtMs ASC")
    suspend fun getPendingSyncIncidents(): List<IncidentEntity>

    @Query(
        "UPDATE incidents SET syncStatus = :status, syncedAtMs = :syncedAtMs WHERE incidentId = :incidentId"
    )
    suspend fun updateSyncStatus(
        incidentId: String,
        status: String,
        syncedAtMs: Long?
    )

    @Query(
        "UPDATE incidents SET decisionsJson = :decisionsJson, syncStatus = 'PENDING' WHERE incidentId = :incidentId"
    )
    suspend fun updateDecisions(
        incidentId: String,
        decisionsJson: String
    )
}