package com.jarves.mh.ui

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModelProvider
import com.jarves.mh.BuildConfig
import com.jarves.mh.model.AgentKind
import com.jarves.mh.model.Project
import com.jarves.mh.model.ProviderKind
import com.jarves.mh.model.ProviderProfile
import com.jarves.mh.runtime.AntigravityAuthStatus
import com.jarves.mh.runtime.ForgeWorkspaceIntel
import com.jarves.mh.runtime.FreeLlmApiConnectResult
import com.jarves.mh.runtime.FreeLlmApiController
import com.jarves.mh.runtime.FreeLlmApiPhase
import com.jarves.mh.runtime.FreeLlmApiRuntimeConfig
import com.jarves.mh.runtime.FreeLlmApiService
import com.jarves.mh.runtime.GatewayProbeResult
import com.jarves.mh.runtime.PromptMacro
import com.jarves.mh.runtime.SystemReadiness
import com.jarves.mh.runtime.WorkspaceIntel
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class HomeAgentHub { ANTIGRAVITY, FREELLMAPI }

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
    val clipboard = LocalClipboardManager.current
    val colors = MaterialTheme.colorScheme
    val activity = remember(context) { context.findComponentActivity() }
    val liveViewModel = remember(activity) {
        activity?.let { ViewModelProvider(it)[MainViewModel::class.java] }
    }

    var showCreateProject by rememberSaveable { mutableStateOf(false) }
    var projectName by rememberSaveable { mutableStateOf("") }
    var activeMacro by remember { mutableStateOf<PromptMacro?>(null) }
    var macroCopied by remember { mutableStateOf(false) }
    var intelByProject by remember { mutableStateOf<Map<String, WorkspaceIntel>>(emptyMap()) }
    var readiness by remember { mutableStateOf<SystemReadiness?>(null) }
    var selectedHub by rememberSaveable {
        mutableStateOf(
            if (state.agentKind == AgentKind.ANTIGRAVITY) HomeAgentHub.ANTIGRAVITY else HomeAgentHub.FREELLMAPI,
        )
    }

    val recentProjects = remember(state.projects) {
        state.projects.sortedByDescending { it.updatedAtMillis }.take(5)
    }
    val agySignedIn = state.antigravityAuth.status == AntigravityAuthStatus.SIGNED_IN
    val isReadyBadge = when (state.agentKind) {
        AgentKind.ANTIGRAVITY -> agySignedIn && AgentKind.ANTIGRAVITY in state.installedAgentVersions
        else -> state.apiPingStatus == ApiPingStatus.OK
    }
    val statusBadgeText = when {
        state.agentKind == AgentKind.ANTIGRAVITY && agySignedIn -> "AGY READY"
        state.apiPingStatus == ApiPingStatus.PINGING -> "PINGING"
        state.apiPingStatus == ApiPingStatus.OK -> "READY"
        else -> "SETUP"
    }

    LaunchedEffect(Unit) {
        readiness = withContext(Dispatchers.IO) { ForgeWorkspaceIntel.inspectReadiness(context.filesDir) }
    }

    LaunchedEffect(state.installedAgentVersions) {
        readiness = withContext(Dispatchers.IO) { ForgeWorkspaceIntel.inspectReadiness(context.filesDir) }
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
            containerColor = colors.surface,
            titleContentColor = colors.onSurface,
            textContentColor = colors.onSurfaceVariant,
            shape = RoundedCornerShape(14.dp),
            title = { Text("New project", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = projectName,
                    onValueChange = { projectName = it },
                    singleLine = true,
                    label = { Text("Project name") },
                    placeholder = { Text("e.g. api-service") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                )
            },
            confirmButton = {
                Button(
                    enabled = projectName.isNotBlank(),
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.primary,
                        contentColor = colors.onPrimary,
                    ),
                    onClick = {
                        val name = projectName.trim()
                        showCreateProject = false
                        projectName = ""
                        onCreateProject(name)
                    },
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateProject = false }) {
                    Text("Cancel", color = colors.onSurfaceVariant)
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
            containerColor = colors.surface,
            contentColor = colors.onSurface,
            shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        macro.tag,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2.sp,
                        color = colors.onSurfaceVariant,
                    )
                    Text(macro.title, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
                Text(macro.subtitle, fontSize = 12.sp, color = colors.onSurfaceVariant)
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = colors.background,
                    border = BorderStroke(1.dp, colors.outlineVariant),
                ) {
                    SelectionContainer {
                        Text(
                            macro.prompt,
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            color = colors.onBackground,
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = {
                            clipboard.setText(AnnotatedString(macro.prompt))
                            macroCopied = true
                        },
                        modifier = Modifier.weight(1f).height(44.dp),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.primary,
                            contentColor = colors.onPrimary,
                        ),
                    ) {
                        Icon(Icons.Default.ContentCopy, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (macroCopied) "Copied" else "Copy prompt")
                    }
                    OutlinedButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(macro.prompt))
                            activeMacro = null
                            macroCopied = false
                            val target = recentProjects.firstOrNull()
                            if (target != null) onOpenProject(target) else onCreateQuickProject()
                        },
                        modifier = Modifier.weight(1f).height(44.dp),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, colors.outline),
                    ) {
                        Text("Copy & open", maxLines = 1, color = colors.onSurface)
                    }
                }
                Spacer(Modifier.height(20.dp))
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(colors.background),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // 1. Minimal Monochrome Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "F_",
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Black,
                        fontSize = 14.sp,
                        color = colors.onPrimary,
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "FORGE",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 2.6.sp,
                        color = colors.onBackground,
                    )
                    Text(
                        "STUDIO · v${BuildConfig.VERSION_NAME}",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 9.5.sp,
                        letterSpacing = 1.sp,
                        color = colors.onSurfaceVariant,
                    )
                }
                Surface(
                    modifier = Modifier.clickable {
                        if (state.agentKind != AgentKind.ANTIGRAVITY && liveViewModel != null) {
                            liveViewModel.pingApi()
                        } else {
                            onOpenAgents()
                        }
                    },
                    shape = RoundedCornerShape(6.dp),
                    color = if (isReadyBadge) colors.primary else colors.surfaceContainer,
                    border = BorderStroke(1.dp, if (isReadyBadge) colors.primary else colors.outlineVariant),
                ) {
                    Row(
                        Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(if (isReadyBadge) colors.onPrimary else colors.onSurfaceVariant),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            statusBadgeText,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp,
                            color = if (isReadyBadge) colors.onPrimary else colors.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        // 2. Direct Action Strip
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    onClick = { showCreateProject = true },
                    modifier = Modifier.weight(1f).height(44.dp),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.primary,
                        contentColor = colors.onPrimary,
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                ) {
                    Icon(Icons.Default.Add, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("New project", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
                OutlinedButton(
                    onClick = onCreateQuickProject,
                    modifier = Modifier.weight(1f).height(44.dp),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, colors.outline),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.onSurface),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                ) {
                    Text("Quick chat", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
                Surface(
                    modifier = Modifier
                        .size(44.dp)
                        .clickable(onClick = onOpenTerminal),
                    shape = RoundedCornerShape(10.dp),
                    color = colors.surfaceContainer,
                    border = BorderStroke(1.dp, colors.outlineVariant),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Default.Terminal,
                            contentDescription = "Open terminal",
                            tint = colors.onSurface,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }

        // 3. Compact System Readiness Strip
        readiness?.let { sys ->
            item {
                MonoReadinessRail(
                    readiness = sys,
                    state = state,
                    onCheckUpdates = { liveViewModel?.checkForAppUpdate(force = true) },
                )
            }
        }

        // 4. Unified Agent & Gateway Hub (Antigravity CLI + FreeLLMAPI with Live Sync)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.surfaceContainer)
                        .border(1.dp, colors.outlineVariant, RoundedCornerShape(8.dp))
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    HubTabButton(
                        label = "ANTIGRAVITY CLI",
                        selected = selectedHub == HomeAgentHub.ANTIGRAVITY,
                        modifier = Modifier.weight(1f),
                        onClick = { selectedHub = HomeAgentHub.ANTIGRAVITY },
                    )
                    HubTabButton(
                        label = "FREELLMAPI",
                        selected = selectedHub == HomeAgentHub.FREELLMAPI,
                        modifier = Modifier.weight(1f),
                        onClick = { selectedHub = HomeAgentHub.FREELLMAPI },
                    )
                }

                when (selectedHub) {
                    HomeAgentHub.ANTIGRAVITY -> MonoAntigravityModule(
                        state = state,
                        liveViewModel = liveViewModel,
                        onOpenAgents = onOpenAgents,
                    )
                    HomeAgentHub.FREELLMAPI -> MonoGatewayModule(
                        state = state,
                        liveViewModel = liveViewModel,
                        onOpenAgents = onOpenAgents,
                        onOpenSettings = onOpenSettings,
                    )
                }
            }
        }

        // 5. Compact Engine & Token Telemetry Strip
        item {
            MonoEngineTelemetryStrip(
                state = state,
                isVerified = isReadyBadge,
                onManage = onOpenAgents,
                onSettings = onOpenSettings,
            )
        }

        // 6. One-Tap Engineering Prompt Macros
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "PROMPT MACROS",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.4.sp,
                    color = colors.onSurfaceVariant,
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(ForgeWorkspaceIntel.codingMacros, key = { it.id }) { macro ->
                        Surface(
                            modifier = Modifier.clickable {
                                macroCopied = false
                                activeMacro = macro
                            },
                            shape = RoundedCornerShape(8.dp),
                            color = colors.surface,
                            border = BorderStroke(1.dp, colors.outlineVariant),
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Text(
                                    macro.tag,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 9.sp,
                                    letterSpacing = 1.sp,
                                    color = colors.onSurfaceVariant,
                                )
                                Text(
                                    macro.title,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.onSurface,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }

        // 7. Recent Work with Real Workspace / Git Intelligence
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "RECENT WORK  ·  ${state.projects.size}",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.4.sp,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        "ALL ->",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                        color = colors.onBackground,
                        modifier = Modifier
                            .clickable(onClick = onOpenProjects)
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                    )
                }

                if (recentProjects.isEmpty()) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showCreateProject = true },
                        shape = RoundedCornerShape(12.dp),
                        color = colors.surface,
                        border = BorderStroke(1.dp, colors.outlineVariant),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(Icons.Default.FolderOpen, null, tint = colors.onSurfaceVariant, modifier = Modifier.size(22.dp))
                            Text("No projects yet", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = colors.onSurface)
                            Text("Tap to initialize your first workspace.", fontSize = 11.5.sp, color = colors.onSurfaceVariant)
                        }
                    }
                } else {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = colors.surface,
                        border = BorderStroke(1.dp, colors.outlineVariant),
                    ) {
                        Column {
                            recentProjects.forEachIndexed { index, project ->
                                ProjectIntelRow(
                                    project = project,
                                    intel = intelByProject[project.id],
                                    onClick = { onOpenProject(project) },
                                )
                                if (index != recentProjects.lastIndex) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(start = 52.dp),
                                        color = colors.outlineVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HubTabButton(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(6.dp),
        color = if (selected) colors.primary else colors.surfaceContainer,
    ) {
        Box(
            modifier = Modifier.padding(vertical = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                label,
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
                color = if (selected) colors.onPrimary else colors.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun MonoReadinessRail(
    readiness: SystemReadiness,
    state: AppUiState,
    onCheckUpdates: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val freeText = ForgeWorkspaceIntel.formatBytes(readiness.freeStorageBytes)
    val updateBadge = when (state.appUpdateStatus) {
        AppUpdateStatus.CHECKING -> "CHECKING…"
        AppUpdateStatus.AVAILABLE -> "UPDATE ${state.appUpdate?.versionName.orEmpty()}"
        AppUpdateStatus.UP_TO_DATE -> "UP TO DATE"
        else -> "CHECK UPDATE"
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                "CORE:${if (readiness.coreInstalled) "OK" else "--"}",
                fontFamily = FontFamily.Monospace,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Bold,
                color = if (readiness.coreInstalled) colors.onSurface else colors.onSurfaceVariant,
            )
            Text(
                "AGY:${if (AgentKind.ANTIGRAVITY in state.installedAgentVersions) "OK" else "--"}",
                fontFamily = FontFamily.Monospace,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Bold,
                color = if (AgentKind.ANTIGRAVITY in state.installedAgentVersions) colors.onSurface else colors.onSurfaceVariant,
            )
            Text(
                "FREE:$freeText",
                fontFamily = FontFamily.Monospace,
                fontSize = 9.5.sp,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                updateBadge,
                fontFamily = FontFamily.Monospace,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                color = colors.onSurface,
                modifier = Modifier.clickable(onClick = onCheckUpdates),
            )
        }
    }
}

@Composable
private fun MonoAntigravityModule(
    state: AppUiState,
    liveViewModel: MainViewModel?,
    onOpenAgents: () -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val colors = MaterialTheme.colorScheme
    val auth = state.antigravityAuth
    val isInstalled = AgentKind.ANTIGRAVITY in state.installedAgentVersions
    val isInstalling = state.agentInstalling == AgentKind.ANTIGRAVITY
    val isSignedIn = auth.status == AntigravityAuthStatus.SIGNED_IN
    val isActive = state.agentKind == AgentKind.ANTIGRAVITY
    var oauthCode by rememberSaveable { mutableStateOf("") }
    var lastOpenedAuthUrl by rememberSaveable { mutableStateOf<String?>(null) }
    var feedback by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(auth.authorizationUrl) {
        val url = auth.authorizationUrl ?: return@LaunchedEffect
        if (url != lastOpenedAuthUrl) {
            lastOpenedAuthUrl = url
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            }.onFailure {
                clipboard.setText(AnnotatedString(url))
                feedback = "OAuth URL copied — open it in your browser."
            }
        }
    }

    val badgeLabel = when {
        isInstalling -> "INSTALLING"
        !isInstalled -> "NOT INSTALLED"
        isSignedIn && isActive -> "ACTIVE"
        isSignedIn -> "SIGNED IN"
        auth.status == AntigravityAuthStatus.COMPLETING -> "VERIFYING"
        auth.status == AntigravityAuthStatus.ERROR -> "ERROR"
        !auth.authorizationUrl.isNullOrBlank() -> "AWAITING CODE"
        else -> "SIGN IN"
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, if (isSignedIn && isActive) colors.outline else colors.outlineVariant),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        "ANTIGRAVITY  /  OFFICIAL CLI",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2.sp,
                        color = colors.onSurface,
                    )
                    Text(
                        when {
                            isInstalling -> state.agentMessage ?: "Downloading Antigravity CLI…"
                            !isInstalled -> "PC-level Google coding agent (39.9 MB download, no API key)"
                            isSignedIn -> auth.accountEmail?.let { "Google connected · $it" } ?: "Google connected · ready to code"
                            !auth.message.isNullOrBlank() -> auth.message
                            else -> "Installed · sign in with Google once to connect"
                        },
                        fontSize = 11.5.sp,
                        color = colors.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = if (isSignedIn && isActive) colors.primary else colors.surfaceContainerHigh,
                ) {
                    Text(
                        badgeLabel,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                        color = if (isSignedIn && isActive) colors.onPrimary else colors.onSurface,
                    )
                }
            }

            if (isInstalling) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    LinearProgressIndicator(
                        progress = { state.agentProgress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(2.dp),
                        color = colors.primary,
                        trackColor = colors.outlineVariant,
                    )
                    val dl = state.agentDownloadedBytes
                    val total = state.agentTotalBytes
                    val spd = state.agentBytesPerSecond
                    if (dl != null || total != null) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                buildString {
                                    append(ForgeWorkspaceIntel.formatBytes(dl ?: 0L))
                                    if (total != null && total > 0L) {
                                        append(" / ")
                                        append(ForgeWorkspaceIntel.formatBytes(total))
                                    }
                                },
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                color = colors.onSurfaceVariant,
                            )
                            Text(
                                if (spd != null && spd > 0L) {
                                    "${ForgeWorkspaceIntel.formatBytes(spd)}/s"
                                } else {
                                    "${(state.agentProgress * 100f).toInt()}%"
                                },
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                color = colors.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            if (isInstalled && !isSignedIn && !auth.authorizationUrl.isNullOrBlank()) {
                OutlinedTextField(
                    value = oauthCode,
                    onValueChange = { oauthCode = it },
                    singleLine = true,
                    label = { Text("Paste Google one-time code") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            val code = oauthCode.trim()
                            if (code.isNotEmpty() && liveViewModel != null) {
                                liveViewModel.submitAntigravityCode(code)
                                oauthCode = ""
                                feedback = "Verifying Google login…"
                            }
                        },
                        enabled = oauthCode.isNotBlank() && liveViewModel != null,
                        modifier = Modifier.weight(1f).height(40.dp),
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.primary,
                            contentColor = colors.onPrimary,
                        ),
                    ) {
                        Text("Submit code", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                    OutlinedButton(
                        onClick = {
                            auth.authorizationUrl?.let { url ->
                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                            }
                        },
                        modifier = Modifier.height(40.dp),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, colors.outline),
                    ) {
                        Text("Open URL", fontSize = 12.sp, color = colors.onSurface)
                    }
                }
            }

            feedback?.let { msg ->
                Text(msg, fontFamily = FontFamily.Monospace, fontSize = 10.5.sp, color = colors.onSurface)
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        feedback = null
                        val vm = liveViewModel ?: run {
                            onOpenAgents()
                            return@Button
                        }
                        when {
                            !isInstalled -> vm.installAgent(AgentKind.ANTIGRAVITY)
                            !isSignedIn -> {
                                vm.selectAgent(AgentKind.ANTIGRAVITY)
                                vm.startAntigravityLogin()
                            }
                            !isActive -> {
                                vm.selectAgent(AgentKind.ANTIGRAVITY)
                                feedback = "Switched active engine to Antigravity CLI."
                            }
                            else -> onOpenAgents()
                        }
                    },
                    enabled = !isInstalling,
                    modifier = Modifier.weight(1f).height(40.dp),
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.primary,
                        contentColor = colors.onPrimary,
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp),
                ) {
                    Text(
                        when {
                            !isInstalled -> "Install Antigravity"
                            !isSignedIn -> "Sign in with Google"
                            !isActive -> "Use Antigravity"
                            else -> "Manage engine"
                        },
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }
                OutlinedButton(
                    onClick = onOpenAgents,
                    modifier = Modifier.height(40.dp),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, colors.outline),
                    contentPadding = PaddingValues(horizontal = 14.dp),
                ) {
                    Text("Models", fontSize = 12.5.sp, color = colors.onSurface, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun MonoGatewayModule(
    state: AppUiState,
    liveViewModel: MainViewModel?,
    onOpenAgents: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    val gateway by FreeLlmApiController.snapshot.collectAsState()
    val autoLinkRevision by FreeLlmApiController.autoLinkRevision.collectAsState()

    var keySynced by remember { mutableStateOf(false) }
    var keyDetected by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var probeResult by remember { mutableStateOf<GatewayProbeResult?>(null) }
    var probing by remember { mutableStateOf(false) }
    var showModels by remember { mutableStateOf(false) }
    var showLogs by remember { mutableStateOf(false) }
    var selectedLog by rememberSaveable { mutableStateOf("server.log") }
    var logTail by remember { mutableStateOf("") }

    val claudeInstalled = AgentKind.CLAUDE_CODE in state.installedAgentVersions
    val dshInstalled = AgentKind.DEEPSEEK_HARNESS in state.installedAgentVersions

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
                    keyDetected = true
                    if (liveViewModel != null && !rawKey.isNullOrBlank()) {
                        // Switch off Antigravity automatically so FreeLLMAPI connects straight to a compatible agent.
                        if (liveViewModel.state.value.agentKind == AgentKind.ANTIGRAVITY) {
                            val target = if (!claudeInstalled && dshInstalled) {
                                AgentKind.DEEPSEEK_HARNESS
                            } else {
                                AgentKind.CLAUDE_CODE
                            }
                            liveViewModel.selectAgent(target)
                        }
                        liveViewModel.finishOnboarding(result.profile, rawKey)
                        feedback = "Live linked (${result.keyMasked}) · ${result.profile.model}"
                    } else {
                        feedback = "Linked (${result.keyMasked}) · open Agents to activate."
                    }
                }
                is FreeLlmApiConnectResult.MissingKey -> feedback = result.reason
                is FreeLlmApiConnectResult.Failed -> feedback = result.reason
            }
        }
    }

    fun refreshLog() {
        scope.launch {
            logTail = withContext(Dispatchers.IO) {
                ForgeWorkspaceIntel.readGatewayLogTail(context.filesDir, selectedLog)
            }
        }
    }

    fun runProbe() {
        if (probing) return
        probing = true
        feedback = null
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                val key = FreeLlmApiController.readUnifiedApiKey(context)
                FreeLlmApiController.checkAndSyncHealth(context)
                ForgeWorkspaceIntel.probeFreeLlmApi(key)
            }
            probeResult = result
            probing = false
            if (result.reachable) showModels = result.models.isNotEmpty()
        }
    }

    LaunchedEffect(Unit) {
        FreeLlmApiController.refresh(context)
        withContext(Dispatchers.IO) {
            FreeLlmApiController.checkAndSyncHealth(context)
            keyDetected = FreeLlmApiController.readUnifiedApiKey(context) != null
            keySynced = FreeLlmApiController.isAutoConnected(context)
        }
    }

    LaunchedEffect(gateway.phase, autoLinkRevision) {
        if (gateway.phase == FreeLlmApiPhase.RUNNING) {
            val (detected, synced, rawKey) = withContext(Dispatchers.IO) {
                val k = FreeLlmApiController.readUnifiedApiKey(context)
                Triple(k != null, FreeLlmApiController.isAutoConnected(context), k)
            }
            keyDetected = detected
            keySynced = synced
            // If the service auto-linked on boot while the user watched Home, push it straight into MainViewModel.
            if (autoLinkRevision > 0L && synced && !rawKey.isNullOrBlank() && liveViewModel != null) {
                if (liveViewModel.state.value.provider.kind != ProviderKind.CUSTOM ||
                    !liveViewModel.state.value.provider.baseUrl.contains("127.0.0.1:3001")
                ) {
                    syncLiveAgent()
                }
            }
        }
    }

    LaunchedEffect(showLogs, selectedLog) {
        if (showLogs) refreshLog()
    }

    val busy = gateway.phase == FreeLlmApiPhase.INSTALLING || gateway.phase == FreeLlmApiPhase.STARTING
    val badgeLabel = when (gateway.phase) {
        FreeLlmApiPhase.IDLE -> "NOT INSTALLED"
        FreeLlmApiPhase.INSTALLING -> "INSTALLING"
        FreeLlmApiPhase.INSTALLED -> "READY"
        FreeLlmApiPhase.STARTING -> "STARTING"
        FreeLlmApiPhase.RUNNING -> if (keySynced) "SYNCED" else "RUNNING"
        FreeLlmApiPhase.ERROR -> "ERROR"
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = colors.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (gateway.phase == FreeLlmApiPhase.RUNNING || gateway.phase == FreeLlmApiPhase.ERROR) {
                colors.outline
            } else {
                colors.outlineVariant
            },
        ),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        "FREELLMAPI  /  LOCAL GATEWAY",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2.sp,
                        color = colors.onSurface,
                    )
                    Text(
                        when (gateway.phase) {
                            FreeLlmApiPhase.IDLE -> "127.0.0.1:3001 · install once (auto-starts & links)"
                            FreeLlmApiPhase.INSTALLING -> gateway.message
                            FreeLlmApiPhase.INSTALLED -> "127.0.0.1:3001 · ready to boot"
                            FreeLlmApiPhase.STARTING -> "Booting local Node gateway…"
                            FreeLlmApiPhase.RUNNING -> if (keySynced) {
                                "127.0.0.1:3001 · live unified key synced"
                            } else {
                                "127.0.0.1:3001 · add free keys in Dashboard & sync"
                            }
                            FreeLlmApiPhase.ERROR -> gateway.message
                        },
                        fontSize = 11.5.sp,
                        color = colors.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = if (gateway.phase == FreeLlmApiPhase.RUNNING) colors.primary else colors.surfaceContainerHigh,
                ) {
                    Text(
                        badgeLabel,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                        color = if (gateway.phase == FreeLlmApiPhase.RUNNING) colors.onPrimary else colors.onSurface,
                    )
                }
            }

            if (busy || probing) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().height(2.dp),
                    color = colors.primary,
                    trackColor = colors.outlineVariant,
                )
            }

            if (!claudeInstalled && !dshInstalled && liveViewModel != null) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                    color = colors.background,
                    border = BorderStroke(1.dp, colors.outlineVariant),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "Needs Claude Code runner to chat via FreeLLMAPI.",
                            fontSize = 11.sp,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        MonoLinkAction("INSTALL") {
                            liveViewModel.installAgent(AgentKind.CLAUDE_CODE)
                        }
                    }
                }
            }

            gateway.error?.let { detail ->
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = colors.background,
                    border = BorderStroke(1.dp, colors.outline),
                ) {
                    SelectionContainer {
                        Text(
                            detail,
                            modifier = Modifier.fillMaxWidth().padding(10.dp),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.5.sp,
                            lineHeight = 14.sp,
                            color = colors.onBackground,
                            maxLines = 6,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            probeResult?.let { probe ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                    color = colors.background,
                    border = BorderStroke(1.dp, colors.outlineVariant),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                if (probe.reachable) {
                                    "HTTP ${probe.pingCode} · ${probe.latencyMs} ms · ${probe.models.size} models (tap to apply)"
                                } else {
                                    "UNREACHABLE · ${probe.errorDetail ?: "offline"}"
                                },
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                color = colors.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (probe.models.isNotEmpty()) {
                                Icon(
                                    imageVector = if (showModels) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                    contentDescription = "Toggle models",
                                    tint = colors.onSurfaceVariant,
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clickable { showModels = !showModels },
                                )
                            }
                        }
                        AnimatedVisibility(visible = showModels && probe.models.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                probe.models.take(24).forEach { modelId ->
                                    val isCurrent = state.provider.kind == ProviderKind.CUSTOM &&
                                        state.provider.model == modelId
                                    Text(
                                        modelId,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(if (isCurrent) colors.primary else colors.surface)
                                            .border(1.dp, if (isCurrent) colors.primary else colors.outlineVariant, RoundedCornerShape(4.dp))
                                            .clickable {
                                                clipboard.setText(AnnotatedString(modelId))
                                                syncLiveAgent(modelOverride = modelId)
                                            }
                                            .padding(horizontal = 7.dp, vertical = 4.dp),
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 10.sp,
                                        color = if (isCurrent) colors.onPrimary else colors.onSurface,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            feedback?.let { message ->
                Text(
                    message,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.5.sp,
                    color = colors.onSurface,
                    lineHeight = 14.sp,
                )
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        feedback = null
                        when {
                            gateway.running -> FreeLlmApiService.stop(context)
                            gateway.installed -> FreeLlmApiService.start(context)
                            else -> FreeLlmApiService.install(context, autoStart = true)
                        }
                    },
                    enabled = !busy,
                    modifier = Modifier.weight(1f).height(40.dp),
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.primary,
                        contentColor = colors.onPrimary,
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp),
                ) {
                    Text(
                        when {
                            gateway.running -> "Stop"
                            gateway.installed -> if (gateway.phase == FreeLlmApiPhase.ERROR) "Retry" else "Start"
                            else -> "Install & start"
                        },
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }

                if (gateway.running) {
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(FreeLlmApiRuntimeConfig.API_URL)))
                            }
                        },
                        modifier = Modifier.weight(1f).height(40.dp),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, colors.outline),
                        contentPadding = PaddingValues(horizontal = 10.dp),
                    ) {
                        Text("Dashboard", fontSize = 12.5.sp, color = colors.onSurface, maxLines = 1)
                    }
                } else {
                    OutlinedButton(
                        onClick = onOpenSettings,
                        modifier = Modifier.weight(1f).height(40.dp),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, colors.outline),
                        contentPadding = PaddingValues(horizontal = 10.dp),
                    ) {
                        Text("Settings", fontSize = 12.5.sp, color = colors.onSurface, maxLines = 1)
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MonoLinkAction("PROBE", enabled = !probing) { runProbe() }
                if (gateway.running || keyDetected) {
                    MonoLinkAction(if (keySynced) "SYNC NOW" else "AUTO-LINK") {
                        syncLiveAgent()
                    }
                }
                MonoLinkAction(if (showLogs) "HIDE LOGS" else "LOGS") {
                    showLogs = !showLogs
                }
                Spacer(Modifier.weight(1f))
                if (gateway.installed && gateway.phase == FreeLlmApiPhase.ERROR) {
                    MonoLinkAction("REINSTALL", enabled = !busy) {
                        FreeLlmApiService.install(context, autoStart = true)
                    }
                } else {
                    MonoLinkAction("AGENTS", onClick = onOpenAgents)
                }
            }

            AnimatedVisibility(visible = showLogs) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    HorizontalDivider(color = colors.outlineVariant)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf("server.log", "install.log").forEach { name ->
                            val selected = selectedLog == name
                            Surface(
                                modifier = Modifier.clickable { selectedLog = name },
                                shape = RoundedCornerShape(4.dp),
                                color = if (selected) colors.primary else colors.surfaceContainer,
                                border = BorderStroke(1.dp, if (selected) colors.primary else colors.outlineVariant),
                            ) {
                                Text(
                                    name,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp,
                                    color = if (selected) colors.onPrimary else colors.onSurfaceVariant,
                                )
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        IconButton(onClick = { refreshLog() }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Default.Refresh, "Refresh log", tint = colors.onSurface, modifier = Modifier.size(16.dp))
                        }
                        IconButton(
                            onClick = {
                                if (logTail.isNotBlank()) {
                                    clipboard.setText(AnnotatedString(logTail))
                                    feedback = "Copied $selectedLog"
                                }
                            },
                            modifier = Modifier.size(28.dp),
                        ) {
                            Icon(Icons.Default.ContentCopy, "Copy log", tint = colors.onSurface, modifier = Modifier.size(15.dp))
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
                            modifier = Modifier.size(28.dp),
                        ) {
                            Icon(Icons.Default.DeleteSweep, "Clear log", tint = colors.onSurfaceVariant, modifier = Modifier.size(16.dp))
                        }
                    }
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                        color = colors.background,
                        border = BorderStroke(1.dp, colors.outlineVariant),
                    ) {
                        val scroll = rememberScrollState()
                        LaunchedEffect(logTail.length) { scroll.scrollTo(scroll.maxValue) }
                        SelectionContainer {
                            Text(
                                logTail.ifBlank { "No log output recorded for $selectedLog yet." },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 68.dp, max = 210.dp)
                                    .verticalScroll(scroll)
                                    .padding(10.dp),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                lineHeight = 14.sp,
                                color = colors.onBackground,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MonoEngineTelemetryStrip(
    state: AppUiState,
    isVerified: Boolean,
    onManage: () -> Unit,
    onSettings: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val usage = state.activeTaskUsage.takeIf { state.isRunning && it.hasUsage } ?: state.lastTaskUsage

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        "ENGINE  ·  ${state.agentKind.title.uppercase()}",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.1.sp,
                        color = colors.onSurfaceVariant,
                    )
                    Text(
                        if (state.agentKind == AgentKind.ANTIGRAVITY) {
                            state.antigravityAuth.accountEmail ?: "Official Google OAuth"
                        } else {
                            "${state.provider.kind.title} · ${state.provider.model}"
                        },
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                MonoLinkAction("MANAGE", onClick = onManage)
            }

            if (usage != null) {
                val totalInput = usage.inputTokens + usage.cachedInputTokens + usage.cacheWriteInputTokens
                val cacheFraction = if (totalInput > 0L) {
                    (usage.cachedInputTokens.toFloat() / totalInput.toFloat()).coerceIn(0f, 1f)
                } else {
                    0f
                }
                val cachePct = (cacheFraction * 100f).toInt()
                HorizontalDivider(color = colors.outlineVariant)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    MonoMetric(if (state.isRunning) "LIVE" else "TOKENS", usage.totalTokens.toString())
                    MonoMetric("CACHE", if (usage.cacheReadReported) "$cachePct%" else "—")
                    MonoMetric(
                        "COST",
                        usage.costUsd?.let { String.format(Locale.US, "$%.4f", it) } ?: "—",
                    )
                }
                if (usage.cacheReadReported) {
                    LinearProgressIndicator(
                        progress = { cacheFraction },
                        modifier = Modifier.fillMaxWidth().height(2.dp),
                        color = colors.primary,
                        trackColor = colors.outlineVariant,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    "${state.installedDevStacks.size} toolchains · ${if (isVerified) "verified" else "unverified"}",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    color = colors.onSurfaceVariant,
                )
                MonoLinkAction("SETTINGS", onClick = onSettings)
            }
        }
    }
}

@Composable
private fun ProjectIntelRow(
    project: Project,
    intel: WorkspaceIntel?,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(colors.surfaceContainerHigh)
                .border(1.dp, colors.outlineVariant, RoundedCornerShape(6.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Default.Code, null, tint = colors.onSurface, modifier = Modifier.size(15.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    project.name,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                intel?.stackLabel?.takeIf { it != "EMPTY" }?.let { tag ->
                    Text(
                        tag,
                        modifier = Modifier
                            .border(1.dp, colors.outlineVariant, RoundedCornerShape(3.dp))
                            .padding(horizontal = 4.dp, vertical = 1.dp),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 8.5.sp,
                        letterSpacing = 0.6.sp,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
            val meta = buildString {
                intel?.gitBranch?.let {
                    append("git:")
                    append(it)
                    append(" · ")
                }
                if (intel != null && intel.fileCount > 0) {
                    append(intel.fileCount)
                    if (intel.truncated) append("+")
                    append(" files · ")
                    append(ForgeWorkspaceIntel.formatBytes(intel.totalBytes))
                } else {
                    append(project.description.ifBlank { project.language })
                }
            }
            Text(
                meta,
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Icon(Icons.Default.ArrowForward, null, tint = colors.onSurfaceVariant, modifier = Modifier.size(15.dp))
    }
}

@Composable
private fun MonoMetric(label: String, value: String) {
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            label,
            fontFamily = FontFamily.Monospace,
            fontSize = 9.sp,
            letterSpacing = 0.9.sp,
            color = colors.onSurfaceVariant,
        )
        Text(
            value,
            fontFamily = FontFamily.Monospace,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = colors.onSurface,
        )
    }
}

@Composable
private fun MonoLinkAction(
    label: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Text(
        label,
        modifier = Modifier
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 2.dp),
        fontFamily = FontFamily.Monospace,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.9.sp,
        color = if (enabled) colors.onSurface else colors.onSurfaceVariant,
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
