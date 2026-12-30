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
import androidx.compose.ui.graphics.Color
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
    val clipboard = LocalClipboardManager.current
    val activity = remember(context) { context.findComponentActivity() }
    val liveViewModel = remember(activity) {
        activity?.let { ViewModelProvider(it)[MainViewModel::class.java] }
    }
    val runtime by ForgeRuntimeManager.runtimeState.collectAsState()

    var showCreateProject by rememberSaveable { mutableStateOf(false) }
    var projectName by rememberSaveable { mutableStateOf("") }
    var activeMacro by remember { mutableStateOf<PromptMacro?>(null) }
    var macroCopied by remember { mutableStateOf(false) }
    var intelByProject by remember { mutableStateOf<Map<String, WorkspaceIntel>>(emptyMap()) }
    var selectedHub by rememberSaveable {
        mutableStateOf(if (state.agentKind == AgentKind.ANTIGRAVITY) HomeAgentHub.AGY else HomeAgentHub.FREE)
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
            containerColor = Color(0xFF0E0E0E),
            titleContentColor = Color.White,
            textContentColor = Color(0xFF999999),
            shape = RoundedCornerShape(16.dp),
            title = { Text("New project", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = projectName,
                    onValueChange = { projectName = it },
                    singleLine = true,
                    label = { Text("Name") },
                    placeholder = { Text("app") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                )
            },
            confirmButton = {
                Button(
                    enabled = projectName.isNotBlank(),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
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
                    Text("Cancel", color = Color(0xFF888888))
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
            containerColor = Color(0xFF0E0E0E),
            contentColor = Color.White,
            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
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
                        letterSpacing = 1.4.sp,
                        color = Color(0xFF888888),
                    )
                    Text(macro.title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
                DepthCard(cornerRadius = 12.dp, contentPadding = 12.dp) {
                    SelectionContainer {
                        Text(
                            macro.prompt,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            color = Color(0xFFE5E5E5),
                        )
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            clipboard.setText(AnnotatedString(macro.prompt))
                            macroCopied = true
                        },
                        modifier = Modifier.weight(1f).height(44.dp),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
                    ) {
                        Icon(Icons.Default.ContentCopy, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (macroCopied) "COPIED" else "COPY", fontFamily = FontFamily.Monospace, fontSize = 12.sp)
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
                        border = BorderStroke(1.dp, Color(0xFF333333)),
                    ) {
                        Text("OPEN", fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = Color.White)
                    }
                }
                Spacer(Modifier.height(18.dp))
            }
        }
    }

    AmbientDepthBackground(intensity = 0.09f, showDots = true) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Minimal Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(Color.White),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "F",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Black,
                            fontSize = 16.sp,
                            color = Color.Black,
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "FORGE",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 3.2.sp,
                        color = Color.White,
                        modifier = Modifier.weight(1f),
                    )
                    Surface(
                        modifier = Modifier.clickable {
                            if (state.agentKind != AgentKind.ANTIGRAVITY && liveViewModel != null) {
                                liveViewModel.pingApi()
                            } else {
                                onOpenAgents()
                            }
                        },
                        shape = RoundedCornerShape(20.dp),
                        color = if (isLiveReady) Color.White else Color(0xFF141414),
                        border = BorderStroke(1.dp, if (isLiveReady) Color.White else Color(0xFF2B2B2B)),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(5.dp)
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(if (isLiveReady) Color.Black else Color(0xFF707070)),
                            )
                            Text(
                                if (isLiveReady) "READY" else "OFFLINE",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp,
                                color = if (isLiveReady) Color.Black else Color(0xFF9E9E9E),
                            )
                        }
                    }
                }
            }

            // Direct Action Row
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White)
                            .clickable { showCreateProject = true },
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Default.Add, null, tint = Color.Black, modifier = Modifier.size(17.dp))
                            Text("PROJECT", fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp, color = Color.Black)
                        }
                    }
                    DepthCard(
                        modifier = Modifier.weight(1f).height(46.dp),
                        cornerRadius = 12.dp,
                        elevated = true,
                        contentPadding = 0.dp,
                        onClick = onCreateQuickProject,
                    ) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("CHAT", fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp, color = Color.White)
                        }
                    }
                    DepthCard(
                        modifier = Modifier.size(46.dp),
                        cornerRadius = 12.dp,
                        elevated = true,
                        contentPadding = 0.dp,
                        onClick = onOpenTerminal,
                    ) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Terminal, "Terminal", tint = Color.White, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            // Primary Engine Hub
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF0E0E0E))
                            .border(1.dp, Color(0xFF222222), RoundedCornerShape(10.dp))
                            .padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        HubSegment("ANTIGRAVITY", selectedHub == HomeAgentHub.AGY, Modifier.weight(1f)) {
                            selectedHub = HomeAgentHub.AGY
                        }
                        HubSegment("FREELLMAPI", selectedHub == HomeAgentHub.FREE, Modifier.weight(1f)) {
                            selectedHub = HomeAgentHub.FREE
                        }
                    }

                    when (selectedHub) {
                        HomeAgentHub.AGY -> AntigravityDepthCard(
                            state = state,
                            agyReady = runtime.agyReady,
                            liveViewModel = liveViewModel,
                            onOpenAgents = onOpenAgents,
                        )
                        HomeAgentHub.FREE -> FreeLlmDepthCard(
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

            // Minimal Usage Strip (only when data exists)
            val usage = state.activeTaskUsage.takeIf { state.isRunning && it.hasUsage } ?: state.lastTaskUsage
            if (usage != null) {
                item {
                    val totalInput = usage.inputTokens + usage.cachedInputTokens + usage.cacheWriteInputTokens
                    val cachePct = if (totalInput > 0L) ((usage.cachedInputTokens * 100L) / totalInput).toInt() else 0
                    DepthCard(cornerRadius = 14.dp, contentPadding = 14.dp) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            DashMetric(if (state.isRunning) "LIVE" else "TOKENS", usage.totalTokens.toString())
                            DashMetric("CACHE", if (usage.cacheReadReported) "$cachePct%" else "—")
                            DashMetric("COST", usage.costUsd?.let { String.format(Locale.US, "$%.4f", it) } ?: "—")
                        }
                    }
                }
            }

            // Prompt Macro Chips
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(ForgeWorkspaceIntel.codingMacros, key = { it.id }) { macro ->
                        DepthCard(
                            cornerRadius = 10.dp,
                            contentPadding = 0.dp,
                            onClick = {
                                macroCopied = false
                                activeMacro = macro
                            },
                        ) {
                            Text(
                                macro.tag,
                                modifier = Modifier.padding(horizontal = 13.dp, vertical = 9.dp),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.2.sp,
                                color = Color(0xFFD8D8D8),
                            )
                        }
                    }
                }
            }

            // Recent Work
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            "WORKSPACES  ·  ${state.projects.size}",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.4.sp,
                            color = Color(0xFF707070),
                        )
                        Text(
                            "ALL",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.2.sp,
                            color = Color.White,
                            modifier = Modifier.clickable(onClick = onOpenProjects).padding(vertical = 2.dp),
                        )
                    }

                    if (recentProjects.isEmpty()) {
                        DepthCard(
                            modifier = Modifier.fillMaxWidth(),
                            cornerRadius = 14.dp,
                            contentPadding = 22.dp,
                            onClick = { showCreateProject = true },
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                Icon(Icons.Default.FolderOpen, null, tint = Color(0xFF777777), modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("CREATE FIRST PROJECT", fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = Color(0xFFB5B5B5), letterSpacing = 1.sp)
                            }
                        }
                    } else {
                        DepthCard(cornerRadius = 14.dp, contentPadding = 0.dp) {
                            recentProjects.forEachIndexed { index, project ->
                                ProjectCompactRow(
                                    project = project,
                                    intel = intelByProject[project.id],
                                    onClick = { onOpenProject(project) },
                                )
                                if (index != recentProjects.lastIndex) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(start = 48.dp),
                                        color = Color(0xFF1A1A1A),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Ultra-Compact Footer Rail
            item {
                val updateText = when (state.appUpdateStatus) {
                    AppUpdateStatus.CHECKING -> "…"
                    AppUpdateStatus.AVAILABLE -> "UPDATE"
                    AppUpdateStatus.UP_TO_DATE -> "CURRENT"
                    else -> "v${BuildConfig.VERSION_NAME}"
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        StatusChip("CORE", runtime.coreReady)
                        StatusChip("AGY", runtime.agyReady)
                        Text(
                            ForgeWorkspaceIntel.formatBytes(runtime.freeStorageBytes),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 9.5.sp,
                            color = Color(0xFF666666),
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            updateText,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF999999),
                            modifier = Modifier.clickable { liveViewModel?.checkForAppUpdate(force = true) },
                        )
                        Text(
                            "SET",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            modifier = Modifier.clickable(onClick = onOpenSettings),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HubSegment(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(7.dp))
            .background(if (selected) Color.White else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            fontFamily = FontFamily.Monospace,
            fontSize = 10.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = 1.2.sp,
            color = if (selected) Color.Black else Color(0xFF7D7D7D),
            maxLines = 1,
        )
    }
}

@Composable
private fun AntigravityDepthCard(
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

    val statusText = when {
        isInstalling -> install.stageLabel.ifBlank { "INSTALLING" }
        !agyReady -> if (installError != null) "FAILED" else "40 MB"
        isSignedIn && isActive -> "ACTIVE"
        isSignedIn -> "SIGNED IN"
        auth.status == AntigravityAuthStatus.COMPLETING -> "VERIFYING"
        !auth.authorizationUrl.isNullOrBlank() -> "PASTE CODE"
        auth.status == AntigravityAuthStatus.ERROR -> "ERROR"
        else -> "READY"
    }

    val detailLine = when {
        isInstalling -> buildString {
            append(ForgeWorkspaceIntel.formatBytes(install.downloadedBytes))
            if (install.totalBytes > 0L) {
                append(" / ")
                append(ForgeWorkspaceIntel.formatBytes(install.totalBytes))
            }
            if (install.bytesPerSecond > 0L) {
                append(" · ")
                append(ForgeWorkspaceIntel.formatBytes(install.bytesPerSecond))
                append("/s")
            }
        }
        installError != null -> installError
        isSignedIn -> auth.accountEmail ?: "Google connected"
        !auth.message.isNullOrBlank() -> auth.message
        !agyReady -> "Google CLI · No API key"
        else -> "Sign in with Google"
    }

    DepthCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 16.dp,
        elevated = true,
        highlighted = isSignedIn && isActive,
        contentPadding = 16.dp,
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    statusText,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.sp,
                    color = Color.White,
                )
                Text(
                    detailLine,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.5.sp,
                    color = if (installError != null) Color.White else Color(0xFF8C8C8C),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            MonoStatusDot(active = isSignedIn && isActive, pulse = isInstalling, size = 8.dp)
        }

        if (isInstalling) {
            Spacer(Modifier.height(12.dp))
            LinearProgressIndicator(
                progress = { install.fraction.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)),
                color = Color.White,
                trackColor = Color(0xFF222222),
            )
        }

        if (agyReady && !isSignedIn && !auth.authorizationUrl.isNullOrBlank()) {
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = oauthCode,
                onValueChange = { oauthCode = it },
                singleLine = true,
                placeholder = { Text("Authorization code") },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
            )
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        val code = oauthCode.trim()
                        if (code.isNotEmpty() && liveViewModel != null) {
                            liveViewModel.submitAntigravityCode(code)
                            oauthCode = ""
                        }
                    },
                    enabled = oauthCode.isNotBlank() && liveViewModel != null,
                    modifier = Modifier.weight(1f).height(42.dp),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
                ) { Text("SUBMIT", fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Black) }
                OutlinedButton(
                    onClick = {
                        auth.authorizationUrl?.let { url ->
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                        }
                    },
                    modifier = Modifier.height(42.dp),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, Color(0xFF333333)),
                ) { Text("URL", fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = Color.White) }
            }
        }

        Spacer(Modifier.height(14.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    when {
                        !agyReady -> {
                            scope.launch {
                                ForgeRuntimeManager.installSingleAgent(context, AgentKind.ANTIGRAVITY)
                                    .onSuccess { liveViewModel?.selectAgent(AgentKind.ANTIGRAVITY) }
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
                enabled = !isInstalling,
                modifier = Modifier.weight(1f).height(42.dp),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
            ) {
                Text(
                    when {
                        !agyReady -> if (installError != null) "RETRY" else "INSTALL"
                        !isSignedIn -> "SIGN IN"
                        !isActive -> "USE AGY"
                        else -> "MANAGE"
                    },
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.sp,
                )
            }
            OutlinedButton(
                onClick = onOpenAgents,
                modifier = Modifier.height(42.dp),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, Color(0xFF2D2D2D)),
                contentPadding = PaddingValues(horizontal = 14.dp),
            ) {
                Text("MODELS", fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = Color.White)
            }
        }
    }
}

@Composable
private fun FreeLlmDepthCard(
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
                    feedback = "SYNCED · ${result.profile.model}"
                }
                is FreeLlmApiConnectResult.MissingKey -> feedback = "NO KEY YET"
                is FreeLlmApiConnectResult.Failed -> feedback = result.reason.take(60)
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
    val statusText = when (gateway.phase) {
        FreeLlmApiPhase.IDLE -> "INSTALL"
        FreeLlmApiPhase.INSTALLING -> "BUILDING"
        FreeLlmApiPhase.INSTALLED -> "READY"
        FreeLlmApiPhase.STARTING -> "BOOTING"
        FreeLlmApiPhase.RUNNING -> if (keySynced) "SYNCED" else "RUNNING"
        FreeLlmApiPhase.ERROR -> "ERROR"
    }
    val detailLine = when {
        feedback != null -> feedback.orEmpty()
        probeResult?.reachable == true -> "${probeResult!!.latencyMs} ms · ${probeResult!!.models.size} models"
        gateway.error != null -> gateway.error!!.take(90)
        else -> "127.0.0.1:3001"
    }

    DepthCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 16.dp,
        elevated = true,
        highlighted = gateway.running,
        contentPadding = 16.dp,
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    statusText,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.sp,
                    color = Color.White,
                )
                Text(
                    detailLine,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.5.sp,
                    color = Color(0xFF8C8C8C),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            MonoStatusDot(active = gateway.running, pulse = busy || probing, size = 8.dp)
        }

        if (busy || probing || claudeInstalling) {
            Spacer(Modifier.height(12.dp))
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)),
                color = Color.White,
                trackColor = Color(0xFF222222),
            )
        }

        if (!claudeReady && !dshReady) {
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF141414))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("CLAUDE RUNNER", fontFamily = FontFamily.Monospace, fontSize = 10.sp, color = Color(0xFF999999))
                Text(
                    if (claudeInstalling) "…" else "GET",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Black,
                    color = Color.White,
                    modifier = Modifier.clickable(enabled = !claudeInstalling) {
                        scope.launch {
                            ForgeRuntimeManager.installSingleAgent(context, AgentKind.CLAUDE_CODE)
                        }
                    },
                )
            }
        }

        probeResult?.models?.takeIf { it.isNotEmpty() }?.let { models ->
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                models.take(20).forEach { id ->
                    val current = state.provider.kind == ProviderKind.CUSTOM && state.provider.model == id
                    Text(
                        id,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (current) Color.White else Color(0xFF151515))
                            .clickable { syncLiveAgent(modelOverride = id) }
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 9.5.sp,
                        color = if (current) Color.Black else Color(0xFFD0D0D0),
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))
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
                modifier = Modifier.weight(1f).height(42.dp),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
            ) {
                Text(
                    when {
                        gateway.running -> "STOP"
                        gateway.installed -> if (gateway.phase == FreeLlmApiPhase.ERROR) "RETRY" else "START"
                        else -> "INSTALL"
                    },
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.sp,
                )
            }
            OutlinedButton(
                onClick = {
                    if (gateway.running) {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(FreeLlmApiRuntimeConfig.API_URL)))
                        }
                    } else {
                        onOpenSettings()
                    }
                },
                modifier = Modifier.height(42.dp),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, Color(0xFF2D2D2D)),
                contentPadding = PaddingValues(horizontal = 14.dp),
            ) {
                Text(
                    if (gateway.running) "DASH" else "INFO",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    color = Color.White,
                )
            }
        }

        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MiniCmd("PROBE", enabled = !probing) { runProbe() }
            if (gateway.running) MiniCmd("SYNC") { syncLiveAgent() }
            MiniCmd(if (showLogs) "HIDE" else "LOG") { showLogs = !showLogs }
            Spacer(Modifier.weight(1f))
            MiniCmd("AGENTS", onClick = onOpenAgents)
        }

        AnimatedVisibility(visible = showLogs) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = Color(0xFF1F1F1F))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf("server.log", "install.log").forEach { name ->
                        val active = selectedLog == name
                        Text(
                            name,
                            modifier = Modifier
                                .clip(RoundedCornerShape(5.dp))
                                .background(if (active) Color.White else Color(0xFF151515))
                                .clickable { selectedLog = name }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 9.5.sp,
                            color = if (active) Color.Black else Color(0xFF888888),
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = { refreshLog() }, modifier = Modifier.size(26.dp)) {
                        Icon(Icons.Default.Refresh, "Refresh", tint = Color.White, modifier = Modifier.size(15.dp))
                    }
                    IconButton(
                        onClick = { if (logTail.isNotBlank()) clipboard.setText(AnnotatedString(logTail)) },
                        modifier = Modifier.size(26.dp),
                    ) {
                        Icon(Icons.Default.ContentCopy, "Copy", tint = Color.White, modifier = Modifier.size(14.dp))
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
                        modifier = Modifier.size(26.dp),
                    ) {
                        Icon(Icons.Default.DeleteSweep, "Clear", tint = Color(0xFF777777), modifier = Modifier.size(15.dp))
                    }
                }
                val scroll = rememberScrollState()
                LaunchedEffect(logTail.length) { scroll.scrollTo(scroll.maxValue) }
                SelectionContainer {
                    Text(
                        logTail.ifBlank { "Empty" },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp, max = 180.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF050505))
                            .verticalScroll(scroll)
                            .padding(10.dp),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 9.5.sp,
                        lineHeight = 13.5.sp,
                        color = Color(0xFFCCCCCC),
                    )
                }
            }
        }
    }
}

@Composable
private fun ProjectCompactRow(
    project: Project,
    intel: WorkspaceIntel?,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Default.Code, null, tint = Color(0xFFB8B8B8), modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    project.name,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                intel?.stackLabel?.takeIf { it != "EMPTY" }?.let { tag ->
                    Text(
                        tag,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 8.5.sp,
                        color = Color(0xFF7D7D7D),
                    )
                }
            }
            val meta = buildString {
                intel?.gitBranch?.let {
                    append("git:")
                    append(it)
                }
                if (intel != null && intel.fileCount > 0) {
                    if (isNotEmpty()) append(" · ")
                    append(intel.fileCount)
                    append("f")
                }
            }
            if (meta.isNotEmpty()) {
                Text(
                    meta,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 9.5.sp,
                    color = Color(0xFF6B6B6B),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Icon(Icons.Default.ArrowForward, null, tint = Color(0xFF555555), modifier = Modifier.size(14.dp))
    }
}

@Composable
private fun DashMetric(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, fontFamily = FontFamily.Monospace, fontSize = 9.sp, letterSpacing = 1.sp, color = Color(0xFF6D6D6D))
        Text(value, fontFamily = FontFamily.Monospace, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.White)
    }
}

@Composable
private fun StatusChip(label: String, ready: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        MonoStatusDot(active = ready, size = 5.dp)
        Text(
            label,
            fontFamily = FontFamily.Monospace,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Bold,
            color = if (ready) Color.White else Color(0xFF5E5E5E),
        )
    }
}

@Composable
private fun MiniCmd(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    Text(
        label,
        modifier = Modifier.clickable(enabled = enabled, onClick = onClick).padding(vertical = 2.dp),
        fontFamily = FontFamily.Monospace,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.sp,
        color = if (enabled) Color.White else Color(0xFF555555),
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
