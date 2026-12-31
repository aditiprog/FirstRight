package com.example.nexaid

import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch
import java.util.UUID

private data class ActiveIncident(
    val incidentId: String,
    val createdAtMs: Long,
    val report: EmergencyReport,
    val checklistData: ChecklistScreenData
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = CrimsonRed,
                    background = CreamyBackground,
                    surface = CardWhite,
                    onBackground = TextPrimary,
                    onSurface = TextPrimary
                )
            ) {
                val appContext = LocalContext.current.applicationContext
                val scope = rememberCoroutineScope()
                var activeIncident by remember { mutableStateOf<ActiveIncident?>(null) }

                val currentIncident = activeIncident
                if (currentIncident == null) {
                    ReportEmergencyScreen(
                        onSubmitReport = { report ->
                            val checklist = ProtocolEngine.evaluate(appContext, report)
                            activeIncident = ActiveIncident(
                                incidentId = UUID.randomUUID().toString(),
                                createdAtMs = System.currentTimeMillis(),
                                report = report,
                                checklistData = checklist
                            )
                        }
                    )
                } else {
                    IncidentChecklistScreen(
                        checklistData = currentIncident.checklistData,
                        onBack = { activeIncident = null },
                        onConfirmDispatch = { decidedItems ->
                            scope.launch {
                                try {
                                    IncidentRepository.saveIncident(
                                        context = appContext,
                                        incidentId = currentIncident.incidentId,
                                        createdAtMs = currentIncident.createdAtMs,
                                        report = currentIncident.report,
                                        checklistData = currentIncident.checklistData,
                                        decidedItems = decidedItems
                                    )
                                    Log.d(
                                        "NexAid",
                                        "Incident saved locally & queued: ${currentIncident.incidentId}"
                                    )
                                    Toast.makeText(
                                        appContext,
                                        "Saved offline · Sync queued",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                } catch (e: Exception) {
                                    Log.e("NexAid", "Failed to save incident", e)
                                    Toast.makeText(
                                        appContext,
                                        "Save failed: ${e.message ?: "Unknown error"}",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            }
                        }
                    )
                }
            }
        }
    }
}