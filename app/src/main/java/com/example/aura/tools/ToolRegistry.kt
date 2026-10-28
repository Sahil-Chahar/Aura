package com.example.aura.tools

import android.content.Context
import com.example.aura.data.NoteDao
import org.json.JSONArray

class ToolRegistry(
    context: Context,
    noteDao: NoteDao
) {
    private val appContext = context.applicationContext

    val allTools: List<DeviceTool> = listOf(
        SetAlarmTool(appContext),
        SetTimerTool(appContext),
        CreateCalendarEventTool(appContext),
        OpenAppTool(appContext),
        CallContactTool(appContext),
        SendSmsTool(appContext),
        FlashlightTool(appContext),
        VolumeTool(appContext),
        DoNotDisturbTool(appContext),
        OpenWifiSettingsTool(appContext),
        OpenBluetoothSettingsTool(appContext),
        NavigateToTool(appContext),
        WebSearchTool(appContext),
        MediaControlTool(appContext),
        TakeNoteTool(noteDao),
        BatteryStatusTool(appContext),
        CurrentTimeTool()
    )

    private val toolMap: Map<String, DeviceTool> = allTools.associateBy { it.name }

    fun getTool(name: String): DeviceTool? = toolMap[name]

    fun isHighRisk(name: String): Boolean = toolMap[name]?.isHighRisk == true

    fun getEnabledTools(disabledToolNames: Set<String>): List<DeviceTool> {
        return allTools.filter { it.name !in disabledToolNames }
    }

    /**
     * Generates the compact JSON array string passed to needle_init(..., tools_json, ...).
     * Declares > 5 tools by default (17 tools) so Needle's tool handling operates over the full catalog.
     */
    fun buildToolsJson(disabledToolNames: Set<String> = emptySet()): String {
        val arr = JSONArray()
        for (tool in getEnabledTools(disabledToolNames)) {
            arr.put(tool.toNeedleToolSchemaJson())
        }
        return arr.toString()
    }

    suspend fun executeTool(name: String, arguments: Map<String, Any?>): ToolExecutionResult {
        val tool = toolMap[name]
            ?: return ToolExecutionResult(
                toolName = name,
                success = false,
                spokenConfirmation = "Tool $name is not registered.",
                displaySummary = "Unknown tool: $name"
            )
        return runCatching {
            tool.execute(arguments)
        }.getOrElse { e ->
            ToolExecutionResult(
                toolName = name,
                success = false,
                spokenConfirmation = "Couldn't run ${tool.title}.",
                displaySummary = "Failed ${tool.title}: ${e.message}"
            )
        }
    }
}
