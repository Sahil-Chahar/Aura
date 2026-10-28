package com.example.aura.engine

/**
 * Cactus Compute Confidence Router:
 * Evaluates Needle 3's calibrated confidence score, suppressed_calls, grounding validation,
 * and tool risk level to decide whether to ACT immediately, ask the user to CONFIRM,
 * or FALLBACK_TO_CHAT.
 */
enum class RouteDecisionType {
    ACT,
    CONFIRM,
    FALLBACK_TO_CHAT
}

data class RouteEvaluation(
    val decision: RouteDecisionType,
    val primaryCall: NeedleFunctionCall? = null,
    val allCalls: List<NeedleFunctionCall> = emptyList(),
    val confidence: Float = 0f,
    val reason: String
)

object ConfidenceRouter {

    fun evaluate(
        response: NeedleCompletionResponse,
        highConfidenceThreshold: Float = 0.75f,
        confirmConfidenceThreshold: Float = 0.35f,
        isHighRiskTool: (String) -> Boolean
    ): RouteEvaluation {
        // 1. If the engine flagged ungrounded fields, never auto-execute; require confirmation or fallback
        if (response.ungroundedFields.isNotEmpty()) {
            val candidate = response.functionCalls.firstOrNull() ?: response.suppressedCalls.firstOrNull()
            return if (candidate != null) {
                RouteEvaluation(
                    decision = RouteDecisionType.CONFIRM,
                    primaryCall = candidate,
                    allCalls = response.functionCalls.ifEmpty { response.suppressedCalls },
                    confidence = response.confidence ?: 0f,
                    reason = "Ungrounded field(s) flagged: ${response.ungroundedFields.joinToString()}"
                )
            } else {
                RouteEvaluation(
                    decision = RouteDecisionType.FALLBACK_TO_CHAT,
                    reason = "Ungrounded fields with no valid tool calls"
                )
            }
        }

        // 2. If function_calls is empty, check if Needle withheld a call in suppressed_calls
        if (response.functionCalls.isEmpty()) {
            val suppressed = response.suppressedCalls.firstOrNull()
            if (suppressed != null) {
                return RouteEvaluation(
                    decision = RouteDecisionType.CONFIRM,
                    primaryCall = suppressed,
                    allCalls = response.suppressedCalls,
                    confidence = response.confidence ?: 0.1f,
                    reason = "Call withheld in suppressed_calls; requires user confirmation"
                )
            }
            return RouteEvaluation(
                decision = RouteDecisionType.FALLBACK_TO_CHAT,
                confidence = response.confidence ?: 0f,
                reason = "Empty tool list (request outside tool surface)"
            )
        }

        val primary = response.functionCalls.first()
        // Per Cactus docs: local LoRA builds without a calibration head report confidence = null;
        // treat null confidence on an explicit grammar-constrained call as medium-high (0.80f),
        // while still gating high-risk tools behind confirmation.
        val score = response.confidence ?: 0.80f
        val anyRisky = response.functionCalls.any { isHighRiskTool(it.name) }

        return when {
            score < confirmConfidenceThreshold -> {
                RouteEvaluation(
                    decision = RouteDecisionType.FALLBACK_TO_CHAT,
                    primaryCall = null,
                    allCalls = emptyList(),
                    confidence = score,
                    reason = "Confidence (${formatScore(score)}) below minimum threshold (${formatScore(confirmConfidenceThreshold)})"
                )
            }
            anyRisky -> {
                RouteEvaluation(
                    decision = RouteDecisionType.CONFIRM,
                    primaryCall = primary,
                    allCalls = response.functionCalls,
                    confidence = score,
                    reason = "High-risk action (${primary.name}) requires explicit confirmation"
                )
            }
            score >= highConfidenceThreshold -> {
                RouteEvaluation(
                    decision = RouteDecisionType.ACT,
                    primaryCall = primary,
                    allCalls = response.functionCalls,
                    confidence = score,
                    reason = "High confidence (${formatScore(score)} >= ${formatScore(highConfidenceThreshold)}) & low-risk tool"
                )
            }
            else -> {
                RouteEvaluation(
                    decision = RouteDecisionType.CONFIRM,
                    primaryCall = primary,
                    allCalls = response.functionCalls,
                    confidence = score,
                    reason = "Medium confidence (${formatScore(score)}); confirm before executing"
                )
            }
        }
    }

    private fun formatScore(score: Float): String = String.format( java.util.Locale.US, "%.2f", score)
}
