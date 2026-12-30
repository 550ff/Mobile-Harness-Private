package com.jarves.mh.ui

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModelProvider
import com.jarves.mh.BuildConfig
import com.jarves.mh.model.AgentKind
import com.jarves.mh.model.AndroidTemplate
import com.jarves.mh.model.Project
import com.jarves.mh.model.ProviderKind
import com.jarves.mh.runtime.AntigravityAuthStatus
import com.jarves.mh.runtime.ForgeInstallPhase
import com.jarves.mh.runtime.ForgeRuntimeManager
import com.jarves.mh.runtime.ForgeWorkspaceIntel
import com.jarves.mh.runtime.FreeLlmApiConnectResult
import com.jarves.mh.runtime.FreeLlmApiController
import com.jarves.mh.runtime.FreeLlmApiPhase
import com.jarves.mh.runtime.FreeLlmApiRuntimeConfig
import com.jarves.mh.runtime.FreeLlmApiService
import com.jarves.mh.runtime.GatewayProbeResult
import com.jarves.mh.runtime.PromptMacro
import com.jarves.mh.runtime.WorkspaceIntel
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class HomeAgentHub { AGY, FREE }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudioDashboardScreen(
    state: AppUiState,
    onOpenProject: (Project) -> Unit,
    onCreateProject: (String) -> Unit,
    onCreateQuickProject: () -> Unit,
    onOpenProjects: () -> Unit,
    onOpenAgents: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenTerminal: () -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val clipboard = LocalClipboardManager.current
    val activity = remember(context) { context.findComponentActivity() }
    val liveViewModel = remember(activity) {
        activity?.let { ViewModelProvider(it)[MainViewModel::class.java] }
    }
    val runtime by ForgeRuntimeManager.runtimeState.collectAsState()
    val install by ForgeRuntimeManager.installState.collectAsState()
    val gateway by FreeLlmApiController.snapshot.collectAsState()

    var showCreateProject by rememberSaveable { mutableStateOf(false) }
    var projectName by rememberSaveable { mutableStateOf("") }
    var selectedTemplate by rememberSaveable { mutableStateOf<AndroidTemplate?>(null) }
    var activeMacro by remember { mutableStateOf<PromptMacro?>(null) }
    var macroCopied by remember { mutableStateOf(false) }
    var intelByProject by remember { mutableStateOf<Map<String, WorkspaceIntel>>(emptyMap()) }
    var selectedHub by rememberSaveable {
        mutableStateOf(if (state.agentKind == AgentKind.ANTIGRAVITY) HomeAgentHub.AGY else HomeAgentHub.FREE)
    }

    val anyInstallActive = install.phase == ForgeInstallPhase.DOWNLOADING ||
        install.phase == ForgeInstallPhase.EXTRACTING ||
        gateway.phase == FreeLlmApiPhase.INSTALLING ||
        gateway.phase == FreeLlmApiPhase.STARTING

    DisposableEffect(anyInstallActive) {
        view.keepScreenOn = anyInstallActive
        onDispose { view.keepScreenOn = false }
    }

    val recentProjects = remember(state.projects) {
        state.projects.sortedByDescending { it.updatedAtMillis }.take(5)
    }
    val agySignedIn = state.antigravityAuth.status == AntigravityAuthStatus.SIGNED_IN
    val isLiveReady = when (state.agentKind) {
        AgentKind.ANTIGRAVITY -> agySignedIn && runtime.agyReady
        else -> state.apiPingStatus == ApiPingStatus.OK
    }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { ForgeRuntimeManager.inspect(context) }
    }

    LaunchedEffect(recentProjects) {
        if (recentProjects.isEmpty()) return@LaunchedEffect
        val scanned = withContext(Dispatchers.IO) {
            recentProjects.associate { project ->
                val root = ForgeWorkspaceIntel.resolveProjectRoot(context.filesDir, project.id, project.rootPath)
                project.id to ForgeWorkspaceIntel.inspectWorkspace(root, project.id)
            }
        }
        intelByProject = scanned
    }

    if (showCreateProject) {
        AlertDialog(
            onDismissRequest = { showCreateProject = false },
            containerColor = Color(0xFF141416),
            titleContentColor = Color.White,
            textContentColor = Color(0xFF8E8E93),
            shape = RoundedCornerShape(26.dp),
            title = { Text("New Project", fontSize = 22.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = projectName,
                        onValueChange = { projectName = it },
                        singleLine = true,
                        placeholder = { Text("Name") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TemplateChip("App", selectedTemplate == null) { selectedTemplate = null }
                        TemplateChip("Compose", selectedTemplate == AndroidTemplate.COMPOSE) {
                            selectedTemplate = AndroidTemplate.COMPOSE
                        }
                        TemplateChip("XML", selectedTemplate == AndroidTemplate.XML) {
                            selectedTemplate = AndroidTemplate.XML
                        }
                    }
                }
            },
            confirmButton = {
                IosPrimaryPill(
                    label = "Create",
                    height = 44.dp,
                    enabled = projectName.isNotBlank(),
                    onClick = {
                        val name = projectName.trim()
                        val tmpl = selectedTemplate
                        showCreateProject = false
                        projectName = ""
                        selectedTemplate = null
                        if (tmpl != null && liveViewModel != null) {
                            liveViewModel.createAndroidProject(name, tmpl)
                        } else {
                            onCreateProject(name)
                        }
                    },
                )
            },
            dismissButton = {
                TextButton(onClick = { showCreateProject = false }) {
                    Text("Cancel", fontSize = 15.sp, color = Color(0xFF8E8E93))
                }
            },
        )
    }

    activeMacro?.let { macro ->
        ModalBottomSheet(
            onDismissRequest = {
                activeMacro = null
                macroCopied = false
            },
            containerColor = Color(0xFF141416),
            contentColor = Color.White,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(macro.title, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color.White)
                DepthCard(cornerRadius = 18.dp, contentPadding = 16.dp) {
                    SelectionContainer {
                        Text(
                            macro.prompt,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            color = Color(0xFFD1D1D6),
                        )
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    IosPrimaryPill(
                        label = if (macroCopied) "Copied" else "Copy",
                        modifier = Modifier.weight(1f),
                        height = 52.dp,
                        onClick = {
                            clipboard.setText(AnnotatedString(macro.prompt))
                            macroCopied = true
                        },
                    )
                    IosSecondaryPill(
                        label = "Open",
                        modifier = Modifier.weight(1f),
                        height = 52.dp,
                        onClick = {
                            clipboard.setText(AnnotatedString(macro.prompt))
                            activeMacro = null
                            macroCopied = false
                            val target = recentProjects.firstOrNull()
                            if (target != null) onOpenProject(target) else onCreateQuickProject()
                        },
                    )
                }
                Spacer(Modifier.height(22.dp))
            }
        }
    }

    AmbientDepthBackground(intensity = 0.08f, showDots = false) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 30.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            // 1. iOS Large Title Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Forge",
                        fontSize = 36.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-1.0).sp,
                        color = Color.White,
                        modifier = Modifier.weight(1f),
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .iosSpringClick {
                                    if (state.agentKind != AgentKind.ANTIGRAVITY && liveViewModel != null) {
                                        liveViewModel.pingApi()
                                    } else {
                                        onOpenAgents()
                                    }
                                }
                                .clip(CircleShape)
                                .background(if (isLiveReady) Color.White else Color(0xFF1C1C1E))
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(if (isLiveReady) Color.Black else Color(0xFF8E8E93)),
                                )
                                Text(
                                    if (isLiveReady) "Ready" else "Setup",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isLiveReady) Color.Black else Color.White,
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .iosSpringClick(onClick = onOpenSettings)
                                .clip(CircleShape)
                                .background(Color(0xFF1C1C1E)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Default.Settings, "Settings", tint = Color.White, modifier = Modifier.size(19.dp))
                        }
                    }
                }
            }

            // 2. Big Tactile Action Pills
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IosPrimaryPill(
                        label = "New",
                        modifier = Modifier.weight(1f),
                        height = 56.dp,
                        leading = {
                            Icon(Icons.Default.Add, null, tint = Color.Black, modifier = Modifier.size(20.dp))
                        },
                        onClick = { showCreateProject = true },
                    )
                    IosSecondaryPill(
                        label = "Chat",
                        modifier = Modifier.weight(1f),
                        height = 56.dp,
                        onClick = onCreateQuickProject,
                    )
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .iosSpringClick(onClick = onOpenTerminal)
                            .clip(CircleShape)
                            .background(Color(0xFF1C1C1E))
                            .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Default.Terminal, "Terminal", tint = Color.White, modifier = Modifier.size(22.dp))
                    }
                }
            }

            // 3. iOS Segmented Engine Switcher + Big Control Card
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(CircleShape)
                            .background(Color(0xFF141416))
                            .border(1.dp, Color(0xFF242426), CircleShape)
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        IosSegmentPill("AGY", selectedHub == HomeAgentHub.AGY, Modifier.weight(1f)) {
                            selectedHub = HomeAgentHub.AGY
                        }
                        IosSegmentPill("FreeLLM", selectedHub == HomeAgentHub.FREE, Modifier.weight(1f)) {
                            selectedHub = HomeAgentHub.FREE
                        }
                    }

                    when (selectedHub) {
                        HomeAgentHub.AGY -> AntigravityIosCard(
                            state = state,
                            agyReady = runtime.agyReady,
                            liveViewModel = liveViewModel,
                            onOpenAgents = onOpenAgents,
                        )
                        HomeAgentHub.FREE -> FreeLlmIosCard(
                            state = state,
                            claudeReady = runtime.claudeReady,
                            dshReady = runtime.dshReady,
                            liveViewModel = liveViewModel,
                            onOpenAgents = onOpenAgents,
                            onOpenSettings = onOpenSettings,
                        )
                    }
                }
            }

            // 4. Big Usage Numbers (shown only when real usage exists)
            val usage = state.activeTaskUsage.takeIf { state.isRunning && it.hasUsage } ?: state.lastTaskUsage
            if (usage != null) {
                item {
                    val totalInput = usage.inputTokens + usage.cachedInputTokens + usage.cacheWriteInputTokens
                    val cachePct = if (totalInput > 0L) ((usage.cachedInputTokens * 100L) / totalInput).toInt() else 0
                    DepthCard(cornerRadius = 24.dp, elevated = true, contentPadding = 20.dp) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            BigStat(if (state.isRunning) "Live" else "Tokens", usage.totalTokens.toString())
                            BigStat("Cache", if (usage.cacheReadReported) "$cachePct%" else "—")
                            BigStat("Cost", usage.costUsd?.let { String.format(Locale.US, "$%.4f", it) } ?: "—")
                        }
                    }
                }
            }

            // 5. Big Clean Prompt Pills
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(ForgeWorkspaceIntel.codingMacros, key = { it.id }) { macro ->
                        Box(
                            modifier = Modifier
                                .iosSpringClick {
                                    macroCopied = false
                                    activeMacro = macro
                                }
                                .clip(CircleShape)
                                .background(Color(0xFF141416))
                                .border(1.dp, Color(0xFF262629), CircleShape)
                                .padding(horizontal = 18.dp, vertical = 11.dp),
                        ) {
                            Text(
                                macro.title,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            // 6. Big Workspaces List
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            "Projects",
                            fontSize = 23.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.4).sp,
                            color = Color.White,
                        )
                        Text(
                            "All",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFF8E8E93),
                            modifier = Modifier
                                .iosSpringClick(onClick = onOpenProjects)
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                        )
                    }

                    if (recentProjects.isEmpty()) {
                        DepthCard(
                            modifier = Modifier.fillMaxWidth(),
                            cornerRadius = 24.dp,
                            elevated = true,
                            contentPadding = 26.dp,
                            onClick = { showCreateProject = true },
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                Icon(Icons.Default.Add, null, tint = Color.White, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("New Project", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                            }
                        }
                    } else {
                        DepthCard(cornerRadius = 24.dp, elevated = true, contentPadding = 0.dp) {
                            recentProjects.forEachIndexed { index, project ->
                                ProjectIosRow(
                                    project = project,
                                    intel = intelByProject[project.id],
                                    onClick = { onOpenProject(project) },
                                )
                                if (index != recentProjects.lastIndex) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(start = 62.dp),
                                        color = Color(0xFF222225),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 7. Quiet Footer Pill
            item {
                val updateLabel = when (state.appUpdateStatus) {
                    AppUpdateStatus.CHECKING -> "Checking"
                    AppUpdateStatus.AVAILABLE -> "Update"
                    AppUpdateStatus.UP_TO_DATE -> "Latest"
                    else -> "v${BuildConfig.VERSION_NAME}"
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FooterDot("Core", runtime.coreReady)
                        FooterDot("AGY", runtime.agyReady)
                        Text(
                            ForgeWorkspaceIntel.formatBytes(runtime.freeStorageBytes),
                            fontSize = 12.sp,
                            color = Color(0xFF636366),
                        )
                    }
                    Text(
                        updateLabel,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFF8E8E93),
                        modifier = Modifier
                            .iosSpringClick { liveViewModel?.checkForAppUpdate(force = true) }
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun IosSegmentPill(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .iosSpringClick(pressedScale = 0.98f, onClick = onClick)
            .clip(CircleShape)
            .background(if (selected) Color.White else Color.Transparent)
            .padding(vertical = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.2).sp,
            color = if (selected) Color.Black else Color(0xFF8E8E93),
            maxLines = 1,
        )
    }
}

@Composable
private fun TemplateChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .iosSpringClick(onClick = onClick)
            .clip(CircleShape)
            .background(if (selected) Color.White else Color(0xFF242426))
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Text(
            label,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) Color.Black else Color(0xFFD1D1D6),
        )
    }
}

@Composable
private fun AntigravityIosCard(
    state: AppUiState,
    agyReady: Boolean,
    liveViewModel: MainViewModel?,
    onOpenAgents: () -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val install by ForgeRuntimeManager.installState.collectAsState()
    val auth = state.antigravityAuth

    val isInstalling = install.activeTarget == AgentKind.ANTIGRAVITY.stableId &&
        (install.phase == ForgeInstallPhase.DOWNLOADING || install.phase == ForgeInstallPhase.EXTRACTING)
    val installError = if (install.activeTarget == AgentKind.ANTIGRAVITY.stableId &&
        install.phase == ForgeInstallPhase.ERROR
    ) install.error else null

    val isSignedIn = auth.status == AntigravityAuthStatus.SIGNED_IN
    val isActive = state.agentKind == AgentKind.ANTIGRAVITY

    var oauthCode by rememberSaveable { mutableStateOf("") }
    var lastOpenedAuthUrl by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(auth.authorizationUrl) {
        val url = auth.authorizationUrl ?: return@LaunchedEffect
        if (url != lastOpenedAuthUrl) {
            lastOpenedAuthUrl = url
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            }.onFailure {
                clipboard.setText(AnnotatedString(url))
            }
        }
    }

    val bigHeadline = when {
        isInstalling -> "${(install.fraction * 100f).toInt()}%"
        !agyReady -> if (installError != null) "Failed" else "Antigravity"
        isSignedIn && isActive -> "Active"
        isSignedIn -> "Connected"
        auth.status == AntigravityAuthStatus.COMPLETING -> "Verifying"
        !auth.authorizationUrl.isNullOrBlank() -> "Paste Code"
        auth.status == AntigravityAuthStatus.ERROR -> "Retry"
        else -> "Sign In"
    }

    val shortSub = when {
        isInstalling -> buildString {
            append(ForgeWorkspaceIntel.formatBytes(install.downloadedBytes))
            if (install.bytesPerSecond > 0L) {
                append(" · ")
                append(ForgeWorkspaceIntel.formatBytes(install.bytesPerSecond))
                append("/s")
            }
        }
        installError != null -> installError
        isSignedIn -> auth.accountEmail ?: "Google"
        !agyReady -> "Google CLI · 40 MB"
        !auth.message.isNullOrBlank() -> auth.message
        else -> "Google OAuth"
    }

    DepthCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 26.dp,
        elevated = true,
        highlighted = isSignedIn && isActive,
        contentPadding = 22.dp,
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    bigHeadline,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.7).sp,
                    color = Color.White,
                    maxLines = 1,
                )
                Text(
                    shortSub,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (installError != null) Color.White else Color(0xFF8E8E93),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            MonoStatusDot(active = isSignedIn && isActive, pulse = isInstalling, size = 10.dp)
        }

        if (isInstalling) {
            Spacer(Modifier.height(16.dp))
            LinearProgressIndicator(
                progress = { install.fraction.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape),
                color = Color.White,
                trackColor = Color(0xFF262629),
            )
        }

        if (agyReady && !isSignedIn && !auth.authorizationUrl.isNullOrBlank()) {
            Spacer(Modifier.height(16.dp))
            OutlinedTextField(
                value = oauthCode,
                onValueChange = { oauthCode = it },
                singleLine = true,
                placeholder = { Text("Code") },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
            )
            Spacer(Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                IosPrimaryPill(
                    label = "Submit",
                    modifier = Modifier.weight(1f),
                    height = 50.dp,
                    enabled = oauthCode.isNotBlank() && liveViewModel != null,
                    onClick = {
                        val code = oauthCode.trim()
                        if (code.isNotEmpty() && liveViewModel != null) {
                            liveViewModel.submitAntigravityCode(code)
                            oauthCode = ""
                        }
                    },
                )
                IosSecondaryPill(
                    label = "Open",
                    height = 50.dp,
                    onClick = {
                        auth.authorizationUrl?.let { url ->
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                        }
                    },
                )
            }
        }

        Spacer(Modifier.height(18.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            IosPrimaryPill(
                label = when {
                    !agyReady -> if (installError != null) "Retry" else "Install"
                    !isSignedIn -> "Sign In"
                    !isActive -> "Use"
                    else -> "Models"
                },
                modifier = Modifier.weight(1f),
                height = 52.dp,
                enabled = !isInstalling,
                onClick = {
                    when {
                        !agyReady -> {
                            scope.launch {
                                ForgeRuntimeManager.installSingleAgent(context, AgentKind.ANTIGRAVITY)
                                    .onSuccess {
                                        liveViewModel?.retryStartup()
                                        liveViewModel?.selectAgent(AgentKind.ANTIGRAVITY)
                                    }
                            }
                        }
                        !isSignedIn -> {
                            liveViewModel?.selectAgent(AgentKind.ANTIGRAVITY)
                            liveViewModel?.startAntigravityLogin()
                        }
                        !isActive -> liveViewModel?.selectAgent(AgentKind.ANTIGRAVITY)
                        else -> onOpenAgents()
                    }
                },
            )
            if (!isSignedIn || !isActive) {
                IosSecondaryPill(
                    label = "Models",
                    height = 52.dp,
                    onClick = onOpenAgents,
                )
            }
        }
    }
}

@Composable
private fun FreeLlmIosCard(
    state: AppUiState,
    claudeReady: Boolean,
    dshReady: Boolean,
    liveViewModel: MainViewModel?,
    onOpenAgents: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val gateway by FreeLlmApiController.snapshot.collectAsState()
    val autoLinkRevision by FreeLlmApiController.autoLinkRevision.collectAsState()
    val install by ForgeRuntimeManager.installState.collectAsState()

    var keySynced by remember { mutableStateOf(false) }
    var probeResult by remember { mutableStateOf<GatewayProbeResult?>(null) }
    var probing by remember { mutableStateOf(false) }
    var showLogs by remember { mutableStateOf(false) }
    var selectedLog by rememberSaveable { mutableStateOf("server.log") }
    var logTail by remember { mutableStateOf("") }
    var feedback by remember { mutableStateOf<String?>(null) }

    val claudeInstalling = install.activeTarget == AgentKind.CLAUDE_CODE.stableId &&
        (install.phase == ForgeInstallPhase.DOWNLOADING || install.phase == ForgeInstallPhase.EXTRACTING)

    fun syncLiveAgent(modelOverride: String? = null) {
        scope.launch {
            val (result, rawKey) = withContext(Dispatchers.IO) {
                val res = FreeLlmApiController.autoConnectAgent(context, modelOverride = modelOverride)
                val key = FreeLlmApiController.readUnifiedApiKey(context)
                res to key
            }
            when (result) {
                is FreeLlmApiConnectResult.Connected -> {
                    keySynced = true
                    if (liveViewModel != null && !rawKey.isNullOrBlank()) {
                        if (liveViewModel.state.value.agentKind == AgentKind.ANTIGRAVITY) {
                            liveViewModel.selectAgent(if (!claudeReady && dshReady) AgentKind.DEEPSEEK_HARNESS else AgentKind.CLAUDE_CODE)
                        }
                        liveViewModel.finishOnboarding(result.profile, rawKey)
                    }
                    feedback = result.profile.model
                }
                is FreeLlmApiConnectResult.MissingKey -> feedback = "Start first"
                is FreeLlmApiConnectResult.Failed -> feedback = result.reason.take(48)
            }
        }
    }

    fun runProbe() {
        if (probing) return
        probing = true
        feedback = null
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                val key = FreeLlmApiController.readUnifiedApiKey(context)
                FreeLlmApiController.checkAndSyncHealth(context)
                ForgeWorkspaceIntel.probeFreeLlmApi(key)
            }
            probeResult = res
            probing = false
        }
    }

    fun refreshLog() {
        scope.launch {
            logTail = withContext(Dispatchers.IO) {
                ForgeWorkspaceIntel.readGatewayLogTail(context.filesDir, selectedLog)
            }
        }
    }

    LaunchedEffect(Unit) {
        FreeLlmApiController.refresh(context)
        withContext(Dispatchers.IO) {
            FreeLlmApiController.checkAndSyncHealth(context)
            keySynced = FreeLlmApiController.isAutoConnected(context)
        }
    }

    LaunchedEffect(gateway.phase, autoLinkRevision) {
        if (gateway.phase == FreeLlmApiPhase.RUNNING) {
            keySynced = withContext(Dispatchers.IO) { FreeLlmApiController.isAutoConnected(context) }
        }
    }

    LaunchedEffect(showLogs, selectedLog) {
        if (showLogs) refreshLog()
    }

    val busy = gateway.phase == FreeLlmApiPhase.INSTALLING || gateway.phase == FreeLlmApiPhase.STARTING
    val bigHeadline = when (gateway.phase) {
        FreeLlmApiPhase.IDLE -> "FreeLLM"
        FreeLlmApiPhase.INSTALLING -> "Building"
        FreeLlmApiPhase.INSTALLED -> "Ready"
        FreeLlmApiPhase.STARTING -> "Starting"
        FreeLlmApiPhase.RUNNING -> if (keySynced) "Synced" else "Live"
        FreeLlmApiPhase.ERROR -> "Error"
    }
    val shortSub = when {
        feedback != null -> feedback.orEmpty()
        probeResult?.reachable == true -> "${probeResult!!.latencyMs} ms · ${probeResult!!.models.size} models"
        gateway.error != null -> gateway.error!!.take(60)
        else -> "127.0.0.1:3001"
    }

    DepthCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 26.dp,
        elevated = true,
        highlighted = gateway.running,
        contentPadding = 22.dp,
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    bigHeadline,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.7).sp,
                    color = Color.White,
                    maxLines = 1,
                )
                Text(
                    shortSub,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color(0xFF8E8E93),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            MonoStatusDot(active = gateway.running, pulse = busy || probing, size = 10.dp)
        }

        if (busy || probing || claudeInstalling) {
            Spacer(Modifier.height(16.dp))
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape),
                color = Color.White,
                trackColor = Color(0xFF262629),
            )
        }

        if (!claudeReady && !dshReady) {
            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF1C1C1E))
                    .iosSpringClick(enabled = !claudeInstalling) {
                        scope.launch {
                            ForgeRuntimeManager.installSingleAgent(context, AgentKind.CLAUDE_CODE)
                                .onSuccess { liveViewModel?.retryStartup() }
                        }
                    }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("Runner Required", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                Text(
                    if (claudeInstalling) "${(install.fraction * 100f).toInt()}%" else "Install",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                )
            }
        }

        probeResult?.models?.takeIf { it.isNotEmpty() }?.let { models ->
            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                models.take(20).forEach { id ->
                    val current = state.provider.kind == ProviderKind.CUSTOM && state.provider.model == id
                    Box(
                        modifier = Modifier
                            .iosSpringClick { syncLiveAgent(modelOverride = id) }
                            .clip(CircleShape)
                            .background(if (current) Color.White else Color(0xFF1C1C1E))
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    ) {
                        Text(
                            id,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (current) Color.Black else Color(0xFFD1D1D6),
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(18.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            IosPrimaryPill(
                label = when {
                    gateway.running -> "Stop"
                    gateway.installed -> if (gateway.phase == FreeLlmApiPhase.ERROR) "Retry" else "Start"
                    else -> "Install"
                },
                modifier = Modifier.weight(1f),
                height = 52.dp,
                enabled = !busy,
                onClick = {
                    feedback = null
                    when {
                        gateway.running -> FreeLlmApiService.stop(context)
                        gateway.installed -> FreeLlmApiService.start(context)
                        else -> FreeLlmApiService.install(context, autoStart = true)
                    }
                },
            )
            IosSecondaryPill(
                label = if (gateway.running) "Dash" else "Info",
                height = 52.dp,
                onClick = {
                    if (gateway.running) {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(FreeLlmApiRuntimeConfig.API_URL)))
                        }
                    } else {
                        onOpenSettings()
                    }
                },
            )
        }

        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                SubAction("Probe", enabled = !probing) { runProbe() }
                if (gateway.running) SubAction("Sync") { syncLiveAgent() }
                SubAction(if (showLogs) "Hide" else "Logs") { showLogs = !showLogs }
            }
            SubAction("Agents", onClick = onOpenAgents)
        }

        AnimatedVisibility(visible = showLogs) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = Color(0xFF242426))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf("server.log", "install.log").forEach { name ->
                        val active = selectedLog == name
                        Box(
                            modifier = Modifier
                                .iosSpringClick { selectedLog = name }
                                .clip(CircleShape)
                                .background(if (active) Color.White else Color(0xFF1C1C1E))
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Text(
                                if (name == "server.log") "Server" else "Install",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (active) Color.Black else Color(0xFF8E8E93),
                            )
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = { refreshLog() }, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Default.Refresh, "Refresh", tint = Color.White, modifier = Modifier.size(17.dp))
                    }
                    IconButton(
                        onClick = { if (logTail.isNotBlank()) clipboard.setText(AnnotatedString(logTail)) },
                        modifier = Modifier.size(30.dp),
                    ) {
                        Icon(Icons.Default.ContentCopy, "Copy", tint = Color.White, modifier = Modifier.size(16.dp))
                    }
                    IconButton(
                        onClick = {
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    ForgeWorkspaceIntel.clearGatewayLog(context.filesDir, selectedLog)
                                }
                                logTail = ""
                            }
                        },
                        modifier = Modifier.size(30.dp),
                    ) {
                        Icon(Icons.Default.DeleteSweep, "Clear", tint = Color(0xFF8E8E93), modifier = Modifier.size(17.dp))
                    }
                }
                val scroll = rememberScrollState()
                LaunchedEffect(logTail.length) { scroll.scrollTo(scroll.maxValue) }
                SelectionContainer {
                    Text(
                        logTail.ifBlank { "No logs yet" },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 64.dp, max = 180.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF060608))
                            .verticalScroll(scroll)
                            .padding(12.dp),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        color = Color(0xFFD1D1D6),
                    )
                }
            }
        }
    }
}

@Composable
private fun ProjectIosRow(
    project: Project,
    intel: WorkspaceIntel?,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .iosSpringClick(pressedScale = 0.985f, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(Color(0xFF1F1F22)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Default.Code, null, tint = Color.White, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                project.name,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.2).sp,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val meta = buildString {
                intel?.stackLabel?.takeIf { it != "EMPTY" }?.let { append(it) }
                intel?.gitBranch?.let {
                    if (isNotEmpty()) append(" · ")
                    append(it)
                }
                if (intel != null && intel.fileCount > 0) {
                    if (isNotEmpty()) append(" · ")
                    append("${intel.fileCount} files")
                }
            }
            if (meta.isNotEmpty()) {
                Text(
                    meta,
                    fontSize = 12.sp,
                    color = Color(0xFF8E8E93),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Icon(Icons.Default.ArrowForward, null, tint = Color(0xFF48484A), modifier = Modifier.size(16.dp))
    }
}

@Composable
private fun BigStat(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(label, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Color(0xFF8E8E93))
        Text(value, fontSize = 22.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp, color = Color.White)
    }
}

@Composable
private fun FooterDot(label: String, ready: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        MonoStatusDot(active = ready, size = 6.dp)
        Text(
            label,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (ready) Color.White else Color(0xFF636366),
        )
    }
}

@Composable
private fun SubAction(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    Text(
        label,
        modifier = Modifier
            .iosSpringClick(enabled = enabled, onClick = onClick)
            .padding(vertical = 4.dp),
        fontSize = 13.5.sp,
        fontWeight = FontWeight.SemiBold,
        color = if (enabled) Color.White else Color(0xFF636366),
    )
}

private fun Context.findComponentActivity(): ComponentActivity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is ComponentActivity) return current
        current = current.baseContext
    }
    return null
}
