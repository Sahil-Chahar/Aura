package com.example.aura.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.aura.data.DownloadStatus
import com.example.aura.data.DownloadTaskEntity
import com.example.aura.data.InstalledModelEntity
import com.example.aura.hub.CuratedRecommendedModel
import com.example.aura.hub.HubRepoSummary
import com.example.aura.hub.RamFitBadge
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldGlow
import com.example.ui.theme.IridescentViolet
import com.example.ui.theme.PrismaticCoral
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelHubScreen(viewModel: AuraViewModel) {
    val context = LocalContext.current
    val prefs by viewModel.preferences.collectAsState()
    val installedModels by viewModel.installedModels.collectAsState()
    val downloadTasks by viewModel.downloadTasks.collectAsState()
    val actionRepos by viewModel.hubActionRepos.collectAsState()
    val chatRepos by viewModel.hubChatRepos.collectAsState()
    val selectedRepoId by viewModel.selectedRepoId.collectAsState()
    val selectedRepoFiles by viewModel.selectedRepoFiles.collectAsState()
    val gatedRepoPrompt by viewModel.gatedRepoIdPrompt.collectAsState()
    val hubBanner by viewModel.hubStatusBanner.collectAsState()

    var selectedTab by remember { mutableIntStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }
    var repoUrlInput by remember { mutableStateOf("") }
    var showAuthDialog by remember { mutableStateOf(false) }
    var tokenInput by remember { mutableStateOf("") }
    var oauthClientIdInput by remember { mutableStateOf("") }

    val safLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importLocalModelUri(uri)
        }
    }

    val memProfile = viewModel.memoryProfile

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        // Top Header + Hugging Face Account + SAF Import
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("Hugging Face Model Hub", style = MaterialTheme.typography.headlineMedium)
                Text(
                    text = String.format(
                        Locale.US,
                        "Device RAM: %.1f GB total (%.1f GB free)",
                        memProfile.totalRamGb,
                        memProfile.availableRamGb
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = ElectricCyan
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { safLauncher.launch(arrayOf("*/*")) },
                    modifier = Modifier.testTag("hub_import_saf_button")
                ) {
                    Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Import")
                }
                Button(
                    onClick = { showAuthDialog = true },
                    modifier = Modifier.testTag("hub_auth_button")
                ) {
                    Icon(Icons.Default.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(if (prefs.hasHfToken) (prefs.hfUsername ?: "Signed In") else "HF Sign In")
                }
            }
        }

        if (!hubBanner.isNullOrBlank()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF1A2538)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = hubBanner!!,
                        style = MaterialTheme.typography.bodyMedium,
                        color = ElectricCyan,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { viewModel.clearHubBanner() }) {
                        Text("Dismiss")
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Search & Paste Repo URL bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = {
                    searchQuery = it
                    viewModel.refreshHubCatalog(it)
                },
                placeholder = { Text("Search Hub or paste org/repo URL…") },
                singleLine = true,
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("hub_search_input")
            )
            OutlinedButton(
                onClick = {
                    if (searchQuery.contains("/")) {
                        viewModel.inspectRepoFiles(searchQuery)
                    } else {
                        viewModel.refreshHubCatalog(searchQuery)
                    }
                },
                modifier = Modifier.testTag("hub_open_repo_button")
            ) {
                Icon(Icons.Default.Link, contentDescription = "Inspect Repo")
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        val tabs = listOf(
            "Recommended",
            "Action & Speech (.cact)",
            "Chat Models (GGUF)",
            "Library & Downloads (${installedModels.size})"
        )

        ScrollableTabRow(selectedTabIndex = selectedTab, edgePadding = 0.dp) {
            tabs.forEachIndexed { idx, title ->
                Tab(
                    selected = selectedTab == idx,
                    onClick = { selectedTab = idx },
                    text = { Text(title) },
                    modifier = Modifier.testTag("hub_tab_$idx")
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Active Downloads section at top if any are queued/downloading/paused/failed
            val activeTasks = downloadTasks.filter { it.status != DownloadStatus.COMPLETED.name }
            if (activeTasks.isNotEmpty()) {
                item {
                    Text(
                        text = "Active Downloads",
                        style = MaterialTheme.typography.titleMedium,
                        color = ElectricCyan
                    )
                }
                items(activeTasks, key = { it.id }) { task ->
                    DownloadTaskCard(
                        task = task,
                        onPause = { viewModel.pauseDownload(task.id) },
                        onResume = { viewModel.resumeDownload(task.id) },
                        onCancel = { viewModel.cancelDownload(task.id) },
                        onAcceptLicense = {
                            viewModel.authManager.openRepoLicensePage(context, task.repoId)
                        }
                    )
                }
            }

            when (selectedTab) {
                0 -> {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = Color(0xFF172234)),
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "One-Tap Starter Pack (~46 MB)",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = ElectricCyan
                                    )
                                    Text(
                                        text = "Needle 3 (29 MB Action) + Whistle (17 MB Speech) — ungated, instant voice + 17 tools.",
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                }
                                Button(
                                    onClick = { viewModel.downloadStarterPack() },
                                    modifier = Modifier.testTag("hub_starter_pack_button")
                                ) {
                                    Text("Install Both")
                                }
                            }
                        }
                    }

                    items(viewModel.recommendedModels, key = { "${it.repoId}:${it.recommendedFileName}" }) { rec ->
                        RecommendedModelCard(
                            model = rec,
                            onDownload = { viewModel.downloadRecommendedModel(rec) },
                            onBrowseFiles = { viewModel.inspectRepoFiles(rec.repoId) }
                        )
                    }
                }

                1 -> {
                    items(actionRepos, key = { it.repoId }) { repo ->
                        HubRepoCard(
                            repo = repo,
                            onInspectFiles = { viewModel.inspectRepoFiles(repo.repoId) }
                        )
                    }
                }

                2 -> {
                    items(chatRepos, key = { it.repoId }) { repo ->
                        HubRepoCard(
                            repo = repo,
                            onInspectFiles = { viewModel.inspectRepoFiles(repo.repoId) }
                        )
                    }
                }

                3 -> {
                    if (installedModels.isEmpty()) {
                        item {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                                )
                            ) {
                                Column(modifier = Modifier.padding(20.dp)) {
                                    Text("No models installed yet", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "Tap 'Install Both' on the Starter Pack in Recommended, or import a local .gguf / .cact file.",
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                }
                            }
                        }
                    } else {
                        items(installedModels, key = { it.id }) { model ->
                            InstalledModelCard(
                                model = model,
                                onSetDefault = { viewModel.setDefaultModel(model) },
                                onDelete = { viewModel.deleteInstalledModel(model) }
                            )
                        }
                    }
                }
            }
        }
    }

    // Repo File Browser Bottom Sheet
    if (selectedRepoId != null) {
        ModalBottomSheet(onDismissRequest = { viewModel.closeRepoDetailSheet() }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp)
            ) {
                Text(
                    text = selectedRepoId!!,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(8.dp))

                if (gatedRepoPrompt != null) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF2B192E)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Lock, contentDescription = null, tint = PrismaticCoral)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Gated Repository (401/403)",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Color.White
                                )
                            }
                            Text(
                                text = "Accept the model license on Hugging Face and sign in with your account token, then retry.",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = {
                                        viewModel.authManager.openRepoLicensePage(context, gatedRepoPrompt!!)
                                    }
                                ) {
                                    Text("Accept License on Hugging Face")
                                }
                                OutlinedButton(onClick = { viewModel.inspectRepoFiles(gatedRepoPrompt!!) }) {
                                    Text("Retry")
                                }
                            }
                        }
                    }
                } else if (selectedRepoFiles.isEmpty()) {
                    Text(
                        text = "Loading .gguf / .cact files from repository…",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(vertical = 16.dp)
                    )
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(selectedRepoFiles, key = { it.fileName }) { file ->
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = file.fileName,
                                            style = MaterialTheme.typography.titleMedium
                                        )
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "${formatBytes(file.sizeBytes)} • ${file.quantization}",
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                            RamFitChip(badge = file.ramFit)
                                        }
                                    }
                                    Button(
                                        onClick = {
                                            viewModel.downloadHubFile(file)
                                            viewModel.closeRepoDetailSheet()
                                        }
                                    ) {
                                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Get")
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    // Hugging Face Sign-In Dialog (OAuth 2.0 + PKCE + Access Token fallback)
    if (showAuthDialog) {
        AlertDialog(
            onDismissRequest = { showAuthDialog = false },
            title = { Text("Hugging Face Account") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Sign in to download gated models (like Llama or Gemma) using OAuth 2.0 + PKCE or a Personal Access Token (stored encrypted in Android Keystore).",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    OutlinedTextField(
                        value = tokenInput,
                        onValueChange = { tokenInput = it },
                        label = { Text("Access Token (hf_…)") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("hf_token_input")
                    )
                    OutlinedButton(
                        onClick = { viewModel.authManager.openTokenSettingsPage(context) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Open huggingface.co/settings/tokens")
                    }
                    OutlinedTextField(
                        value = oauthClientIdInput,
                        onValueChange = { oauthClientIdInput = it },
                        label = { Text("Optional OAuth App Client ID (PKCE)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (oauthClientIdInput.isNotBlank()) {
                        OutlinedButton(
                            onClick = {
                                viewModel.launchOAuthPkce(context, oauthClientIdInput)
                                showAuthDialog = false
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Sign In via OAuth 2.0 + PKCE Custom Tab")
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.signInWithPersonalAccessToken(tokenInput)
                        showAuthDialog = false
                    },
                    modifier = Modifier.testTag("hf_save_token_button")
                ) {
                    Text("Save Token")
                }
            },
            dismissButton = {
                Row {
                    if (prefs.hasHfToken) {
                        TextButton(
                            onClick = {
                                viewModel.signOutHuggingFace()
                                showAuthDialog = false
                            }
                        ) {
                            Text("Sign Out")
                        }
                    }
                    TextButton(onClick = { showAuthDialog = false }) {
                        Text("Close")
                    }
                }
            }
        )
    }
}

@Composable
private fun RecommendedModelCard(
    model: CuratedRecommendedModel,
    onDownload: () -> Unit,
    onBrowseFiles: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = model.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${model.repoId} • ${formatBytes(model.estimatedSizeBytes)} • ${model.quantization}",
                        style = MaterialTheme.typography.labelSmall,
                        color = ElectricCyan
                    )
                }
                RamFitChip(badge = model.ramFit)
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(text = model.summary, style = MaterialTheme.typography.bodyMedium)
            Spacer(modifier = Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onDownload) {
                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Download ${model.slot.name}")
                }
                OutlinedButton(onClick = onBrowseFiles) {
                    Text("All Quants")
                }
            }
        }
    }
}

@Composable
private fun HubRepoCard(
    repo: HubRepoSummary,
    onInspectFiles: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = repo.repoId,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (repo.gated) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            Icons.Default.Lock,
                            contentDescription = "Gated repo",
                            tint = AmberWarning,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
                if (repo.description.isNotBlank()) {
                    Text(
                        text = repo.description,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
                Text(
                    text = "${repo.primarySlot.name} • ${repo.downloads} downloads • ★ ${repo.likes}",
                    style = MaterialTheme.typography.labelSmall,
                    color = ElectricCyan,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            OutlinedButton(onClick = onInspectFiles) {
                Text("Files")
            }
        }
    }
}

@Composable
private fun DownloadTaskCard(
    task: DownloadTaskEntity,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onAcceptLicense: () -> Unit
) {
    val progress = if (task.totalBytes > 0L) {
        (task.downloadedBytes.toFloat() / task.totalBytes.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFF182234)),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = task.fileName, style = MaterialTheme.typography.titleMedium, color = Color.White)
                    Text(
                        text = "${task.status} • ${formatBytes(task.downloadedBytes)} / ${formatBytes(task.totalBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = ElectricCyan
                    )
                }
                Row {
                    if (task.status == DownloadStatus.DOWNLOADING.name || task.status == DownloadStatus.QUEUED.name) {
                        IconButton(onClick = onPause) {
                            Icon(Icons.Default.Pause, contentDescription = "Pause download", tint = Color.White)
                        }
                    } else if (task.status == DownloadStatus.PAUSED.name || task.status == DownloadStatus.FAILED.name) {
                        IconButton(onClick = onResume) {
                            Icon(Icons.Default.PlayArrow, contentDescription = "Resume download", tint = EmeraldGlow)
                        }
                    }
                    IconButton(onClick = onCancel) {
                        Icon(Icons.Default.Cancel, contentDescription = "Cancel download", tint = PrismaticCoral)
                    }
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth()
            )
            if (!task.errorMessage.isNullOrBlank()) {
                Text(
                    text = task.errorMessage,
                    style = MaterialTheme.typography.labelSmall,
                    color = PrismaticCoral,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
            if (task.status == DownloadStatus.GATED_AUTH_REQUIRED.name) {
                Spacer(modifier = Modifier.height(8.dp))
                Button(
                    onClick = onAcceptLicense,
                    colors = ButtonDefaults.buttonColors(containerColor = PrismaticCoral)
                ) {
                    Text("Accept License on Hugging Face")
                }
            }
        }
    }
}

@Composable
private fun InstalledModelCard(
    model: InstalledModelEntity,
    onSetDefault: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = model.fileName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        if (model.isDefault) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                color = EmeraldGlow.copy(alpha = 0.2f),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = "DEFAULT ${model.slot}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = EmeraldGlow,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = "Slot: ${model.slot} • ${formatBytes(model.sizeBytes)} • Arch: ${model.architecture} • Quant: ${model.quantization} • Ctx: ${model.contextLength}",
                        style = MaterialTheme.typography.labelSmall,
                        color = ElectricCyan,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                    if (model.sha256.isNotBlank()) {
                        Text(
                            text = "SHA-256: ${model.sha256.take(16)}…",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (!model.isDefault) {
                    IconButton(onClick = onSetDefault) {
                        Icon(Icons.Default.Star, contentDescription = "Set default for slot")
                    }
                } else {
                    Icon(
                        Icons.Default.CheckCircle,
                        contentDescription = "Active default",
                        tint = EmeraldGlow,
                        modifier = Modifier.padding(8.dp)
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, contentDescription = "Delete model", tint = PrismaticCoral)
                }
            }
        }
    }
}

@Composable
private fun RamFitChip(badge: RamFitBadge) {
    val color = when (badge) {
        RamFitBadge.FITS -> EmeraldGlow
        RamFitBadge.TIGHT -> AmberWarning
        RamFitBadge.TOO_BIG -> PrismaticCoral
    }
    Surface(
        color = color.copy(alpha = 0.18f),
        shape = RoundedCornerShape(8.dp)
    ) {
        Text(
            text = badge.label,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 MB"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1024.0) {
        String.format(Locale.US, "%.2f GB", mb / 1024.0)
    } else {
        String.format(Locale.US, "%.1f MB", mb)
    }
}
