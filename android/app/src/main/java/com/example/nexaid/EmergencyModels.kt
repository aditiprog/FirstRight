package com.example.nexaid

import android.content.Context
import androidx.compose.ui.graphics.Color

// Finalized Uber-Style Warm Creamy & Crimson Palette
val CreamyBackground = Color(0xFFF8F6F2)
val CardWhite = Color(0xFFFFFFFF)
val CrimsonRed = Color(0xFF8E0D14)
val EmeraldGreen = Color(0xFF1B8A5A)
val SegmentTrackGrey = Color(0xFFE5E3DF)
val InputFillGrey = Color(0xFFE3E1DD)
val HairlineBorder = Color(0xFFE2DDD5)
val TextPrimary = Color(0xFF1A1918)
val TextMuted = Color(0xFF6E6A63)
val GpsPillBg = Color(0xFFDDF3E4)
val GpsPillText = Color(0xFF1E7E3E)
val RedFlagBg = Color(0xFFFADBD8)
val RedFlagText = Color(0xFF921B21)
val VerifyBg = Color(0xFFE6DEC8)
val VerifyText = Color(0xFF5C533E)

data class EmergencyReport(
    val reporterName: String = "Rahul S.",
    val reporterPhone: String = "+91 98765 43210",
    val locationMode: String = "Live GPS",
    val selectedIssues: Set<String> = setOf("Severe Bleeding", "Major Trauma"),
    val ageGroup: String = "Adult",
    val patientCount: String = "1",
    val talking: String = "Yes",
    val details: String = ""
)

enum class ItemDecision {
    PENDING,
    ACCEPTED,
    OVERRIDDEN
}

data class ChecklistItemState(
    val id: String,
    val title: String,
    val subtitle: String,
    val decision: ItemDecision = ItemDecision.PENDING,
    val overrideReason: String? = null
)

data class ChecklistScreenData(
    val aiSummary: String,
    val redFlagTag: String,
    val verifyTag: String,
    val items: List<ChecklistItemState>,
    val protocolVersion: String = "1.0",
    val matchedRuleIds: List<String> = emptyList(),
    val disclaimer: String = "Prototype — Not an operational emergency service"
)

// Local protocol_v1 evaluator (loads assets/protocol_v1.yaml when Context is provided)
object ProtocolEngine {

    fun evaluate(context: Context, report: EmergencyReport): ChecklistScreenData {
        val evaluation = ProtocolLoader.evaluate(context, report.selectedIssues)
        val summaryResult = AiSummaryOrchestrator.generateOffline(report, evaluation)

        val cleanRedFlag = evaluation.redFlagTag
            .removePrefix("Red Flag:")
            .trim()
            .ifEmpty { "Urgent Triage" }

        val checklistItems = evaluation.equipment.mapIndexed { index, eq ->
            ChecklistItemState(
                id = (index + 1).toString(),
                title = eq.name,
                subtitle = eq.ruleTag
            )
        }

        return ChecklistScreenData(
            aiSummary = summaryResult.summary,
            redFlagTag = "Red Flag: $cleanRedFlag",
            verifyTag = evaluation.verifyTag.ifBlank { "Verify: Vitals, onset time" },
            items = checklistItems,
            protocolVersion = evaluation.protocolVersion,
            matchedRuleIds = evaluation.matchedRuleIds,
            disclaimer = evaluation.disclaimer.ifBlank {
                "Prototype — Not an operational emergency service"
            }
        )
    }

    // Legacy overload kept so previews / unmigrated callers keep compiling
    fun evaluate(report: EmergencyReport): ChecklistScreenData {
        val hasBleedingOrTrauma = report.selectedIssues.any {
            it == "Severe Bleeding" || it == "Major Trauma"
        }
        val hasCardiac = report.selectedIssues.any {
            it == "Chest Pain" || it == "Unresponsive"
        }

        val summary = if (
            report.selectedIssues == setOf("Severe Bleeding", "Major Trauma") &&
            report.talking == "Yes" &&
            report.details.isBlank()
        ) {
            "Severe bleeding from fall; patient responsive. Bystanders applying pressure."
        } else {
            val issuesStr = report.selectedIssues.joinToString(", ").ifEmpty { "Medical emergency" }
            val statusStr = if (report.talking == "Yes") "patient responsive." else "patient unresponsive."
            val noteStr = if (report.details.isNotBlank()) " ${report.details.trim()}" else ""
            "$issuesStr (${report.ageGroup}, ${report.patientCount} patient); $statusStr$noteStr"
        }

        return when {
            hasBleedingOrTrauma -> ChecklistScreenData(
                aiSummary = summary,
                redFlagTag = "Red Flag: Severe Bleeding",
                verifyTag = "Verify: Allergies, age",
                items = listOf(
                    ChecklistItemState("1", "Trauma Kit", "RULE-TRAUMA-02 · AIS-125"),
                    ChecklistItemState("2", "Bleeding-Control Supplies", "RULE-TRAUMA-02 · AIS-125"),
                    ChecklistItemState("3", "PPE Kit", "RULE-TRAUMA-02")
                ),
                matchedRuleIds = listOf("RULE-TRAUMA-02")
            )
            hasCardiac -> ChecklistScreenData(
                aiSummary = summary,
                redFlagTag = "Red Flag: Cardiac Risk",
                verifyTag = "Verify: Pulse, breathing",
                items = listOf(
                    ChecklistItemState("1", "AED / Defibrillator", "RULE-CARDIAC-01 · AIS-210"),
                    ChecklistItemState("2", "Oxygen & Airway Kit", "RULE-CARDIAC-01"),
                    ChecklistItemState("3", "PPE Kit", "RULE-CARDIAC-01")
                ),
                matchedRuleIds = listOf("RULE-CARDIAC-01")
            )
            else -> ChecklistScreenData(
                aiSummary = summary,
                redFlagTag = "Red Flag: Urgent Triage",
                verifyTag = "Verify: Vitals, onset time",
                items = listOf(
                    ChecklistItemState("1", "First-Aid & Vitals Kit", "RULE-GENERAL-01 · AIS-100"),
                    ChecklistItemState("2", "PPE Kit", "RULE-GENERAL-01")
                ),
                matchedRuleIds = listOf("RULE-GENERAL-01")
            )
        }
    }
}
fun formatAgeBreakdown(
    adultCount: Int,
    childCount: Int,
    elderlyCount: Int
): String {
    return buildList {
        if (adultCount > 0) {
            add("$adultCount ${if (adultCount == 1) "Adult" else "Adults"}")
        }
        if (childCount > 0) {
            add("$childCount ${if (childCount == 1) "Child" else "Children"}")
        }
        if (elderlyCount > 0) {
            add("$elderlyCount Elderly")
        }
    }.joinToString(", ")
}