package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.example.aura.assistant.AssistantOverlayActivity
import com.example.aura.engine.AuraInferenceCoordinator
import com.example.aura.ui.ActionPlaygroundScreen
import com.example.aura.ui.AuraViewModel
import com.example.aura.ui.ChatScreen
import com.example.aura.ui.ModelHubScreen
import com.example.aura.ui.SettingsScreen
import com.example.ui.theme.AuraTheme
import com.example.ui.theme.AuraThemeMode
import com.example.ui.theme.AuraThemePalette
import kotlinx.coroutines.launch

enum class AuraDestination(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    CHAT("Chat", Icons.Filled.ChatBubble, Icons.Outlined.ChatBubbleOutline, "nav_tab_chat"),
    HUB("Models", Icons.Filled.CloudDownload, Icons.Outlined.CloudDownload, "nav_tab_hub"),
    PLAYGROUND("Benchmark", Icons.Filled.Science, Icons.Outlined.Science, "nav_tab_playground"),
    SETTINGS("Settings", Icons.Filled.Settings, Icons.Outlined.Settings, "nav_tab_settings")
}

class MainActivity : ComponentActivity() {

    private val viewModel: AuraViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)

        setContent {
            val prefs by viewModel.preferences.collectAsState()
            val palette = AuraThemePalette.fromId(prefs.themePaletteId)
            val themeMode = AuraThemeMode.fromId(prefs.themeModeId)

            AuraTheme(
                palette = palette,
                themeMode = themeMode
            ) {
                AuraMainAppShell(
                    viewModel = viewModel,
                    initialTabOrdinal = extractInitialTabOrdinal(intent)
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshAssistantRoleState()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        lifecycleScope.launch {
            AuraInferenceCoordinator.getInstance(applicationContext).onTrimMemory(level)
        }
    }

    private fun handleIncomingIntent(incoming: Intent?) {
        if (incoming == null) return
        val data = incoming.data
        if (data != null && data.scheme == "com.aura.assistant" && data.host == "oauth") {
            viewModel.handleOAuthCallbackUri(data)
        }
        val convId = incoming.getLongExtra(AssistantOverlayActivity.EXTRA_OPEN_CONVERSATION_ID, -1L)
        if (convId > 0L) {
            viewModel.selectConversation(convId)
        }
    }

    private fun extractInitialTabOrdinal(incoming: Intent?): Int {
        if (incoming?.getBooleanExtra(AssistantOverlayActivity.EXTRA_OPEN_HUB_TAB, false) == true) {
            return AuraDestination.HUB.ordinal
        }
        return AuraDestination.CHAT.ordinal
    }
}

@Composable
fun AuraMainAppShell(
    viewModel: AuraViewModel,
    initialTabOrdinal: Int = 0
) {
    val context = LocalContext.current
    var currentTabOrdinal by rememberSaveable { mutableIntStateOf(initialTabOrdinal) }
    val currentTab = AuraDestination.entries.getOrElse(currentTabOrdinal) { AuraDestination.CHAT }

    // Request notification permission on Android 13+ so download foreground service & alarms show cleanly
    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* handled gracefully */ }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    if (currentTab != AuraDestination.CHAT) {
        BackHandler {
            currentTabOrdinal = AuraDestination.CHAT.ordinal
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets.safeDrawing,
        bottomBar = {
            NavigationBar {
                AuraDestination.entries.forEach { destination ->
                    val selected = destination == currentTab
                    NavigationBarItem(
                        selected = selected,
                        onClick = { currentTabOrdinal = destination.ordinal },
                        icon = {
                            Icon(
                                imageVector = if (selected) destination.selectedIcon else destination.unselectedIcon,
                                contentDescription = destination.label
                            )
                        },
                        label = { Text(destination.label) },
                        modifier = Modifier.testTag(destination.testTag)
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            AnimatedContent(
                targetState = currentTab,
                transitionSpec = {
                    val direction = if (targetState.ordinal >= initialState.ordinal) 1 else -1
                    (fadeIn(tween(260, easing = FastOutSlowInEasing)) +
                        slideInHorizontally(
                            animationSpec = tween(260, easing = FastOutSlowInEasing),
                            initialOffsetX = { fullWidth -> (fullWidth * 0.08f * direction).toInt() }
                        )).togetherWith(
                        fadeOut(tween(180, easing = FastOutSlowInEasing)) +
                            slideOutHorizontally(
                                animationSpec = tween(180, easing = FastOutSlowInEasing),
                                targetOffsetX = { fullWidth -> (-fullWidth * 0.06f * direction).toInt() }
                            )
                    )
                },
                label = "mainTabTransition"
            ) { destination ->
                when (destination) {
                    AuraDestination.CHAT -> ChatScreen(
                        viewModel = viewModel,
                        onNavigateToHub = { currentTabOrdinal = AuraDestination.HUB.ordinal }
                    )

                    AuraDestination.HUB -> ModelHubScreen(
                        viewModel = viewModel
                    )

                    AuraDestination.PLAYGROUND -> ActionPlaygroundScreen(
                        viewModel = viewModel
                    )

                    AuraDestination.SETTINGS -> SettingsScreen(
                        viewModel = viewModel
                    )
                }
            }
        }
    }
}
