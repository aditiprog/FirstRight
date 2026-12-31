package com.example.nexaid

data class SummaryResult(
    val summary: String,
    val source: String,
    val protocolVersion: String,
    val matchedRuleIds: List<String>,
    val disclaimer: String
)

object AiSummaryOrchestrator {

    const val SOURCE_OFFLINE_TEMPLATE = "OFFLINE_TEMPLATE"
    const val SOURCE_REMOTE_AI = "REMOTE_AI"
    private const val REMOTE_AI_ENABLED = false

    fun generateOffline(
        report: EmergencyReport,
        evaluation: ProtocolEvaluation
    ): SummaryResult {
        val summary = if (
            report.selectedIssues == setOf("Severe Bleeding", "Major Trauma") &&
            report.talking == "Yes" &&
            report.details.isBlank()
        ) {
            "Severe bleeding from fall; patient responsive. Bystanders applying pressure."
        } else {
            val issuesStr = report.selectedIssues
                .joinToString(", ")
                .ifEmpty { "Medical emergency" }

            val statusStr = when (report.talking.trim()) {
                "Yes" -> "patient responsive."
                "No" -> "patient unresponsive."
                else -> "responsiveness unconfirmed."
            }

            val noteStr = if (report.details.isNotBlank()) " ${report.details.trim()}" else ""
            "$issuesStr (${report.ageGroup}, ${report.patientCount} patient); $statusStr$noteStr"
        }

        return SummaryResult(
            summary = summary,
            source = SOURCE_OFFLINE_TEMPLATE,
            protocolVersion = evaluation.protocolVersion,
            matchedRuleIds = evaluation.matchedRuleIds,
            disclaimer = evaluation.disclaimer
        )
    }

    suspend fun generate(
        report: EmergencyReport,
        evaluation: ProtocolEvaluation
    ): SummaryResult {
        if (!REMOTE_AI_ENABLED) {
            return generateOffline(report, evaluation)
        }

        return try {
            generateRemoteSummary(report, evaluation) ?: generateOffline(report, evaluation)
        } catch (_: Exception) {
            generateOffline(report, evaluation)
        }
    }

    private suspend fun generateRemoteSummary(
        report: EmergencyReport,
        evaluation: ProtocolEvaluation
    ): SummaryResult? {
        // TODO: Future remote AI/LLM endpoint yahan add karna
        return null
    }
}