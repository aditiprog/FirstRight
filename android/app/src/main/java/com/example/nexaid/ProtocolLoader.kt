package com.example.nexaid

import android.content.Context
import android.util.Log

data class ProtocolEquipment(
    val name: String,
    val ruleTag: String
)

data class ProtocolRule(
    val id: String,
    val code: String,
    val triggerIssues: List<String>,
    val redFlag: String,
    val verifyPrompt: String,
    val equipment: List<ProtocolEquipment>
)

data class ProtocolConfig(
    val version: String,
    val disclaimer: String,
    val rules: List<ProtocolRule>
)

data class ProtocolEvaluation(
    val protocolVersion: String,
    val disclaimer: String,
    val matchedRuleIds: List<String>,
    val redFlagTag: String,
    val verifyTag: String,
    val equipment: List<ProtocolEquipment>,
    val usedFallback: Boolean
)

object ProtocolLoader {

    private const val TAG = "ProtocolLoader"
    private const val ASSET_FILE_NAME = "protocol_v1.yaml"
    private const val FALLBACK_RULE_ID = "RULE-GENERAL-01"

    @Volatile
    private var cachedConfig: ProtocolConfig? = null

    fun load(context: Context): ProtocolConfig {
        cachedConfig?.let { return it }

        return synchronized(this) {
            cachedConfig ?: run {
                val parsed = try {
                    val yamlText = context.applicationContext.assets
                        .open(ASSET_FILE_NAME)
                        .bufferedReader(Charsets.UTF_8)
                        .use { it.readText() }
                    parseYaml(yamlText).also {
                        if (it.rules.isEmpty()) {
                            Log.w(TAG, "$ASSET_FILE_NAME parsed with 0 rules; using fallback.")
                        }
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to load $ASSET_FILE_NAME from assets; using fallback.", e)
                    fallbackConfig()
                }

                val finalConfig = if (parsed.rules.isNotEmpty()) parsed else fallbackConfig()
                cachedConfig = finalConfig
                finalConfig
            }
        }
    }

    fun evaluate(context: Context, selectedIssues: Set<String>): ProtocolEvaluation {
        val config = load(context)
        return evaluate(config, selectedIssues)
    }

    fun evaluate(config: ProtocolConfig, selectedIssues: Set<String>): ProtocolEvaluation {
        val matched = config.rules.filter { rule ->
            rule.triggerIssues.any { trigger ->
                selectedIssues.any { issue -> issue.equals(trigger, ignoreCase = true) }
            }
        }

        val usedFallback = matched.isEmpty()
        val activeRules = if (usedFallback) {
            listOfNotNull(
                config.rules.firstOrNull { it.id == FALLBACK_RULE_ID }
                    ?: config.rules.lastOrNull()
            )
        } else {
            matched
        }

        val redFlagTag = activeRules
            .map { it.redFlag.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .joinToString(" · ")

        val verifyTag = if (activeRules.size == 1) {
            activeRules.first().verifyPrompt
        } else {
            val prompts = activeRules
                .map { it.verifyPrompt.removePrefix("Verify:").trim() }
                .filter { it.isNotEmpty() }
                .distinct()
            if (prompts.isEmpty()) "" else "Verify: ${prompts.joinToString(" · ")}"
        }

        // Duplicate equipment (jaise PPE Kit) ko ek entry mein merge karke dono rule tags rakhna
        val equipmentByName = linkedMapOf<String, ProtocolEquipment>()
        for (rule in activeRules) {
            for (item in rule.equipment) {
                val key = item.name.trim().lowercase()
                val existing = equipmentByName[key]
                if (existing == null) {
                    equipmentByName[key] = item
                } else {
                    val mergedTag = (existing.ruleTag.split(" · ") + item.ruleTag.split(" · "))
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                        .distinct()
                        .joinToString(" · ")
                    equipmentByName[key] = existing.copy(ruleTag = mergedTag)
                }
            }
        }

        return ProtocolEvaluation(
            protocolVersion = config.version,
            disclaimer = config.disclaimer,
            matchedRuleIds = activeRules.map { it.id },
            redFlagTag = redFlagTag,
            verifyTag = verifyTag,
            equipment = equipmentByName.values.toList(),
            usedFallback = usedFallback
        )
    }

    fun clearCache() {
        cachedConfig = null
    }

    private class MutableEquipment(
        var name: String = "",
        var ruleTag: String = ""
    ) {
        fun toImmutable(): ProtocolEquipment? {
            return if (name.isNotBlank()) ProtocolEquipment(name, ruleTag) else null
        }
    }

    private class MutableRule(
        var id: String = "",
        var code: String = "",
        var triggerIssues: List<String> = emptyList(),
        var redFlag: String = "",
        var verifyPrompt: String = "",
        val equipment: MutableList<ProtocolEquipment> = mutableListOf()
    ) {
        fun toImmutable(): ProtocolRule? {
            return if (id.isNotBlank()) {
                ProtocolRule(
                    id = id,
                    code = code,
                    triggerIssues = triggerIssues,
                    redFlag = redFlag,
                    verifyPrompt = verifyPrompt,
                    equipment = equipment.toList()
                )
            } else {
                null
            }
        }
    }

    private fun parseYaml(yamlText: String): ProtocolConfig {
        var version = "1.0"
        var disclaimer = ""
        val rules = mutableListOf<ProtocolRule>()

        var inRules = false
        var inEquipment = false
        var ruleItemIndent = -1
        var equipmentItemIndent = -1
        var currentRule: MutableRule? = null
        var currentEquipment: MutableEquipment? = null

        fun commitEquipment() {
            currentEquipment?.toImmutable()?.let { currentRule?.equipment?.add(it) }
            currentEquipment = null
        }

        fun commitRule() {
            commitEquipment()
            currentRule?.toImmutable()?.let { rules.add(it) }
            currentRule = null
        }

        for (rawLine in yamlText.lineSequence()) {
            val cleanLine = rawLine.trimEnd('\r')
            val trimmed = cleanLine.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#")) continue

            val indent = cleanLine.indexOfFirst { !it.isWhitespace() }

            if (!inRules) {
                if (trimmed == "rules:") {
                    inRules = true
                    continue
                }
                val kv = parseKeyValue(trimmed) ?: continue
                when (kv.first) {
                    "version" -> version = unquote(kv.second)
                    "disclaimer" -> disclaimer = unquote(kv.second)
                }
                continue
            }

            if (trimmed.startsWith("- ")) {
                val afterDash = trimmed.removePrefix("- ").trim()
                val isNewRule = currentRule == null ||
                        (ruleItemIndent != -1 && indent <= ruleItemIndent) ||
                        afterDash.startsWith("id:")

                if (isNewRule) {
                    commitRule()
                    if (ruleItemIndent == -1) ruleItemIndent = indent
                    inEquipment = false
                    equipmentItemIndent = -1
                    currentRule = MutableRule()

                    val kv = parseKeyValue(afterDash)
                    if (kv != null && kv.first == "id") {
                        currentRule?.id = unquote(kv.second)
                    }
                } else if (inEquipment) {
                    commitEquipment()
                    if (equipmentItemIndent == -1) equipmentItemIndent = indent
                    currentEquipment = MutableEquipment()

                    val kv = parseKeyValue(afterDash)
                    if (kv != null) {
                        when (kv.first) {
                            "name" -> currentEquipment?.name = unquote(kv.second)
                            "rule_tag" -> currentEquipment?.ruleTag = unquote(kv.second)
                        }
                    }
                }
                continue
            }

            if (trimmed == "equipment:") {
                inEquipment = true
                equipmentItemIndent = -1
                continue
            }

            val kv = parseKeyValue(trimmed) ?: continue
            if (inEquipment && currentEquipment != null &&
                (equipmentItemIndent == -1 || indent >= equipmentItemIndent)
            ) {
                when (kv.first) {
                    "name" -> currentEquipment?.name = unquote(kv.second)
                    "rule_tag" -> currentEquipment?.ruleTag = unquote(kv.second)
                }
            } else {
                inEquipment = false
                when (kv.first) {
                    "id" -> currentRule?.id = unquote(kv.second)
                    "code" -> currentRule?.code = unquote(kv.second)
                    "trigger_issues" -> currentRule?.triggerIssues = parseInlineList(kv.second)
                    "red_flag" -> currentRule?.redFlag = unquote(kv.second)
                    "verify_prompt" -> currentRule?.verifyPrompt = unquote(kv.second)
                }
            }
        }

        commitRule()
        return ProtocolConfig(version = version, disclaimer = disclaimer, rules = rules)
    }

    private fun parseKeyValue(line: String): Pair<String, String>? {
        val colonIdx = line.indexOf(':')
        if (colonIdx <= 0) return null
        val key = line.substring(0, colonIdx).trim()
        val value = line.substring(colonIdx + 1).trim()
        return key to value
    }

    private fun unquote(raw: String): String {
        val s = raw.trim()
        return if (
            s.length >= 2 &&
            ((s.startsWith("\"") && s.endsWith("\"")) ||
                    (s.startsWith("'") && s.endsWith("'")))
        ) {
            s.substring(1, s.length - 1)
        } else {
            s
        }
    }

    private fun parseInlineList(raw: String): List<String> {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("[") || !trimmed.endsWith("]")) return emptyList()
        val inner = trimmed.substring(1, trimmed.length - 1).trim()
        if (inner.isEmpty()) return emptyList()

        val items = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var quoteChar = '\u0000'

        for (ch in inner) {
            when {
                (ch == '"' || ch == '\'') && !inQuotes -> {
                    inQuotes = true
                    quoteChar = ch
                    current.append(ch)
                }
                ch == quoteChar && inQuotes -> {
                    inQuotes = false
                    current.append(ch)
                }
                ch == ',' && !inQuotes -> {
                    val value = unquote(current.toString())
                    if (value.isNotEmpty()) items.add(value)
                    current.clear()
                }
                else -> current.append(ch)
            }
        }

        val last = unquote(current.toString())
        if (last.isNotEmpty()) items.add(last)
        return items
    }

    private fun fallbackConfig(): ProtocolConfig {
        return ProtocolConfig(
            version = "1.0",
            disclaimer = "Prototype — Not an operational emergency service",
            rules = listOf(
                ProtocolRule(
                    id = "RULE-GENERAL-01",
                    code = "AIS-100",
                    triggerIssues = listOf("Breathing Issue", "Seizure", "Stroke Signs", "Burns"),
                    redFlag = "Urgent Triage Required",
                    verifyPrompt = "Verify: Vitals, onset time",
                    equipment = listOf(
                        ProtocolEquipment("First-Aid & Vitals Kit", "RULE-GENERAL-01 · AIS-100"),
                        ProtocolEquipment("PPE Kit", "RULE-GENERAL-01")
                    )
                )
            )
        )
    }
}