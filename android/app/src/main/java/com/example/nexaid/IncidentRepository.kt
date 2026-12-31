package com.example.nexaid

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

object IncidentRepository {

    suspend fun saveIncident(
        context: Context,
        incidentId: String,
        createdAtMs: Long,
        report: EmergencyReport,
        checklistData: ChecklistScreenData,
        decidedItems: List<ChecklistItemState>
    ) = withContext(Dispatchers.IO) {
        val issuesJson = JSONArray().apply {
            report.selectedIssues.forEach { put(it) }
        }.toString()

        val decisionsJson = JSONArray().apply {
            decidedItems.forEach { item ->
                put(
                    JSONObject().apply {
                        put("id", item.id)
                        put("title", item.title)
                        put("subtitle", item.subtitle)
                        put("decision", item.decision.name)
                        put("overrideReason", item.overrideReason ?: JSONObject.NULL)
                    }
                )
            }
        }.toString()

        val entity = IncidentEntity(
            incidentId = incidentId,
            createdAtMs = createdAtMs,
            selectedIssuesJson = issuesJson,
            ageGroup = report.ageGroup,
            patientCount = report.patientCount,
            talking = report.talking,
            details = report.details,
            aiSummary = checklistData.aiSummary,
            redFlagTag = checklistData.redFlagTag,
            verifyTag = checklistData.verifyTag,
            decisionsJson = decisionsJson,
            protocolVersion = checklistData.protocolVersion,
            syncStatus = IncidentEntity.SYNC_PENDING,
            syncedAtMs = null
        )

        NexAidDatabase.getInstance(context).incidentDao().insertIncident(entity)
        SyncIncidentWorker.enqueue(context)
    }

    fun observeAll(context: Context): Flow<List<IncidentEntity>> {
        return NexAidDatabase.getInstance(context).incidentDao().observeAllIncidents()
    }
}