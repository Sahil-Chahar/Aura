package com.example.aura.tools

import org.json.JSONObject

data class ToolExecutionResult(
    val toolName: String,
    val success: Boolean,
    val spokenConfirmation: String,
    val displaySummary: String,
    val canUndo: Boolean = false,
    val requiredPermission: String? = null,
    val undoAction: (suspend () -> String)? = null
)

/**
 * Each tool = one Kotlin class + compact JSON schema following Cactus Compute's tool-design guide.
 */
interface DeviceTool {
    val name: String
    val title: String
    val description: String
    val isHighRisk: Boolean
        get() = false
    val requiredRuntimePermission: String?
        get() = null

    /**
     * Compact JSON Schema object for the `parameters` field of this tool.
     */
    fun parametersSchema(): JSONObject

    /**
     * Executes the device action and returns a structured result with voice + card confirmation.
     */
    suspend fun execute(arguments: Map<String, Any?>): ToolExecutionResult

    fun toNeedleToolSchemaJson(): JSONObject {
        return JSONObject()
            .put("name", name)
            .put("description", description)
            .put("parameters", parametersSchema())
    }
}
