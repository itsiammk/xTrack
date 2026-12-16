package com.example.ai

import com.example.data.prefs.AiModelTier
import com.google.firebase.ai.type.ThinkingLevel

enum class AiTaskKind {
    COMMAND_PARSE,
    RECEIPT_VISION,
    COUPON_EXTRACT,
    QA_OR_BRIEF
}

data class ModelAttemptSpec(
    val modelName: String,
    val timeoutMs: Long,
    val thinkingLevel: ThinkingLevel?,
    val restThinkingLevel: String?
)

/**
 * Centralizes Gemini model selection, latency-tuned timeouts, and model-safe thinking levels.
 *
 * CRITICAL API INVARIANT:
 * - `gemini-3.5-flash-lite` supports MINIMAL, LOW, MEDIUM, HIGH (use MINIMAL for lowest latency).
 * - `gemini-3.8-flash` and `gemini-4-hydrogen` / `gemini-4-argon` ONLY support LOW, MEDIUM, HIGH
 *   and REJECT `MINIMAL` with HTTP 400. Never return MINIMAL for non-flash-lite models.
 */
object AiModelRouter {

    const val MODEL_FLASH_LITE = "gemini-3.5-flash-lite"
    const val MODEL_FLASH_38 = "gemini-3.8-flash"
    const val MODEL_HYDROGEN_4 = "gemini-4-hydrogen"

    fun thinkingLevelForModel(modelName: String, preferMinimalIfSupported: Boolean = true): ThinkingLevel? {
        val lower = modelName.trim().lowercase()
        return when {
            "flash-lite" in lower -> if (preferMinimalIfSupported) ThinkingLevel.MINIMAL else ThinkingLevel.LOW
            "2.0" in lower || "1.5" in lower -> null
            else -> ThinkingLevel.LOW
        }
    }

    fun restThinkingLevelForModel(modelName: String, preferMinimalIfSupported: Boolean = true): String? {
        return when (thinkingLevelForModel(modelName, preferMinimalIfSupported)) {
            ThinkingLevel.MINIMAL -> "MINIMAL"
            ThinkingLevel.LOW -> "LOW"
            else -> null
        }
    }

    /**
     * Returns an ordered primary + fallback list of models for the chosen [tier] and [task].
     * Defaults to `gemini-3.5-flash-lite` first for `AUTO_FAST` and `FLASH_LITE`.
     */
    fun buildAttemptChain(
        tier: AiModelTier,
        customModelId: String,
        task: AiTaskKind
    ): List<ModelAttemptSpec> {
        val liteTimeout = when (task) {
            AiTaskKind.COMMAND_PARSE, AiTaskKind.COUPON_EXTRACT -> 10_000L
            AiTaskKind.RECEIPT_VISION -> 14_000L
            AiTaskKind.QA_OR_BRIEF -> 14_000L
        }
        val flash38Timeout = when (task) {
            AiTaskKind.COMMAND_PARSE, AiTaskKind.COUPON_EXTRACT -> 14_000L
            AiTaskKind.RECEIPT_VISION -> 18_000L
            AiTaskKind.QA_OR_BRIEF -> 18_000L
        }
        val deepTimeout = when (task) {
            AiTaskKind.COMMAND_PARSE, AiTaskKind.COUPON_EXTRACT -> 18_000L
            AiTaskKind.RECEIPT_VISION, AiTaskKind.QA_OR_BRIEF -> 22_000L
        }

        val preferMinimalOnLite = task != AiTaskKind.QA_OR_BRIEF

        fun spec(model: String, timeout: Long): ModelAttemptSpec = ModelAttemptSpec(
            modelName = model,
            timeoutMs = timeout,
            thinkingLevel = thinkingLevelForModel(model, preferMinimalIfSupported = preferMinimalOnLite),
            restThinkingLevel = restThinkingLevelForModel(model, preferMinimalIfSupported = preferMinimalOnLite)
        )

        return when (tier) {
            AiModelTier.AUTO_FAST,
            AiModelTier.FLASH_LITE -> listOf(
                spec(MODEL_FLASH_LITE, liteTimeout),
                spec(MODEL_FLASH_38, flash38Timeout),
                spec(MODEL_HYDROGEN_4, deepTimeout)
            )
            AiModelTier.FLASH_38 -> listOf(
                spec(MODEL_FLASH_38, flash38Timeout),
                spec(MODEL_FLASH_LITE, liteTimeout + 4_000L),
                spec(MODEL_HYDROGEN_4, deepTimeout)
            )
            AiModelTier.HYDROGEN_4 -> listOf(
                spec(MODEL_HYDROGEN_4, deepTimeout),
                spec(MODEL_FLASH_38, flash38Timeout + 4_000L),
                spec(MODEL_FLASH_LITE, liteTimeout + 4_000L)
            )
            AiModelTier.CUSTOM -> {
                val cleanCustom = customModelId.trim()
                if (cleanCustom.isNotEmpty()) {
                    listOf(
                        spec(cleanCustom, deepTimeout),
                        spec(MODEL_FLASH_LITE, liteTimeout + 4_000L),
                        spec(MODEL_FLASH_38, flash38Timeout + 4_000L)
                    )
                } else {
                    listOf(
                        spec(MODEL_FLASH_LITE, liteTimeout),
                        spec(MODEL_FLASH_38, flash38Timeout),
                        spec(MODEL_HYDROGEN_4, deepTimeout)
                    )
                }
            }
        }.distinctBy { it.modelName }
    }

    /**
     * In AUTO_FAST mode, if flash-lite returned an `unknown` or low-confidence command on a non-trivial
     * sentence, escalate once to `gemini-3.8-flash` / `gemini-4-hydrogen` for deeper reasoning.
     */
    fun shouldUpgradeAutoFastResult(
        tier: AiModelTier,
        usedModelName: String,
        commands: List<ProposedCommand>
    ): Boolean {
        if (tier != AiModelTier.AUTO_FAST) return false
        if (!usedModelName.equals(MODEL_FLASH_LITE, ignoreCase = true)) return false
        if (commands.isEmpty()) return true
        return commands.any { cmd ->
            cmd.type == CommandType.UNKNOWN || cmd.confidence < 0.65
        }
    }
}
