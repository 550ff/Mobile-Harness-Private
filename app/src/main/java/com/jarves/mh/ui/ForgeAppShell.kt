package com.jarves.mh.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jarves.mh.BuildConfig
import com.jarves.mh.model.AgentKind
import com.jarves.mh.model.AndroidTemplate
import com.jarves.mh.model.ChatMessage
import com.jarves.mh.model.DevStack
import com.jarves.mh.model.Project
import com.jarves.mh.model.ProviderKind
import com.jarves.mh.runtime.AntigravityAuthStatus
import com.jarves.mh.runtime.ForgeInstallPhase
import com.jarves.mh.runtime.ForgeMcpPluginManager
import com.jarves.mh.runtime.ForgeRuntimeManager
import com.jarves.mh.runtime.ForgeWorkspaceIntel
import com.jarves.mh.runtime.FreeLlmApiConnectResult
import com.jarves.mh.runtime.FreeLlmApiController
import com.jarves.mh.runtime.FreeLlmApiPhase
import com.jarves.mh.runtime.FreeLlmApiRuntimeConfig
import com.jarves.mh.runtime.FreeLlmApiService
import com.jarves.mh.runtime.GatewayProbeResult
import com.jarves.mh.runtime.NativeSpawnProcess
import com.jarves.mh.runtime.RuntimeInstaller
import com.jarves.mh.runtime.findAndroidProjectRoot
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class ShellTermLine(val cmd: String, val out: String, val exit: Int)
private enum class EngineSheetTab { AGY, FREE, SYSTEM }

/**
 * Classic, glassy, 120Hz-smooth mobile IDE shell inspired by Claude Code & Antigravity Desktop.
 * - Cached atmospheric obsidian backdrop with translucent frosted panels & hairline specular rims.
 * - Direct remote GitHub MCP plugin (zero local cloning).
 * - One-tap Android APK build & install sheet (no manual terminal commands needed).
 * - Optional Dev Stacks (Android, Python, PHP, C/C++) wired right into System.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ForgeAppShell(viewModel: MainViewModel) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val runtime by ForgeRuntimeManager.runtimeState.collectAsState()
    val install by ForgeRuntimeManager.installState.collectAsState()
    val gateway by FreeLlmApiController.snapshot.collectAsState()
    val plugins by ForgeMcpPluginManager.snapshot.collectAsState()
    val drawerState = rememberDrawerState(DrawerValue.Closed)

    var showPluginsSheet by rememberSaveable { mutableStateOf(false) }
    var showBuildSheet by rememberSaveable { mutableStateOf(false) }
    var showEnginesSheet by rememberSaveable { mutableStateOf(false) }
    var engineSheetTab by rememberSaveable { mutableStateOf(EngineSheetTab.AGY) }
    var showShellSheet by rememberSaveable { mutableStateOf(false) }
    var showModelSheet by rememberSaveable { mutableStateOf(false) }
    var showNewSessionDialog by rememberSaveable { mutableStateOf(false) }
    var newSessionName by rememberSaveable { mutableStateOf("") }
    var newSessionTemplate by rememberSaveable { mutableStateOf<AndroidTemplate?>(null) }
    var manageProject by remember { mutableStateOf<Project?>(null) }
    var renameText by remember { mutableStateOf("") }
    var sidebarSearch by rememberSaveable { mutableStateOf("") }

    var input by rememberSaveable { mutableStateOf("") }
    var showActivityTrace by remember { mutableStateOf(false) }
    var toastText by remember { mutableStateOf<String?>(null) }
    var lastToastSeen by remember { mutableStateOf<String?>(null) }
    var liveAgyModels by remember { mutableStateOf<List<String>>(emptyList()) }
    var syncingModels by remember { mutableStateOf(false) }
    var localAndroidDetected by remember { mutableStateOf(false) }
    val termLines = remember { mutableStateListOf<ShellTermLine>() }
    val listState = rememberLazyListState()

    val anyBusy = install.phase == ForgeInstallPhase.DOWNLOADING ||
        install.phase == ForgeInstallPhase.EXTRACTING ||
        gateway.phase == FreeLlmApiPhase.INSTALLING ||
        gateway.phase == FreeLlmApiPhase.STARTING ||
        state.devStackInstalling != null ||
        state.androidBuildRunning ||
        state.isRunning

    BackHandler(enabled = drawerState.isOpen) {
        scope.launch { drawerState.close() }
    }

    DisposableEffect(anyBusy) {
        view.keepScreenOn = anyBusy
        onDispose { view.keepScreenOn = false }
    }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            ForgeRuntimeManager.inspect(context)
            FreeLlmApiController.refresh(context)
            FreeLlmApiController.checkAndSyncHealth(context)
            ForgeMcpPluginManager.syncToRuntimes(context)
        }
    }

    LaunchedEffect(state.projects.size, state.activeProject?.id) {
        if (state.activeProject == null && state.projects.isNotEmpty()) {
            val latest = state.projects.maxByOrNull { it.updatedAtMillis }
            if (latest != null) viewModel.openProject(latest)
        }
    }

    // Fast zero-subprocess Android project detection for both new & older projects
    LaunchedEffect(state.activeProject?.id, state.activeProject?.rootPath, state.changes.size) {
        val project = state.activeProject
        localAndroidDetected = if (project == null) {
            false
        } else {
            withContext(Dispatchers.IO) {
                val root = ForgeWorkspaceIntel.resolveProjectRoot(context.filesDir, project.id, project.rootPath)
                findAndroidProjectRoot(root) != null
            }
        }
    }

    LaunchedEffect(state.toastMessage) {
        val msg = state.toastMessage
        if (!msg.isNullOrBlank() && msg != lastToastSeen) {
            lastToastSeen = msg
            toastText = msg
            delay(2_400L)
            if (toastText == msg) toastText = null
        }
    }

    fun syncAgyModelsNow() {
        if (syncingModels) return
        syncingModels = true
        scope.launch {
            val res = ForgeRuntimeManager.fetchLiveAgyModels(context)
            syncingModels = false
            res.onSuccess { list ->
                liveAgyModels = list
                if (state.antigravityModel.isBlank() || state.antigravityModel !in list) {
                    viewModel.setAntigravityModel(list.first())
                }
                toastText = "${list.size} models synced"
            }.onFailure { err ->
                toastText = err.message?.take(64) ?: "Model sync failed"
            }
        }
    }

    LaunchedEffect(state.antigravityAuth.status, runtime.agyReady) {
        if (runtime.agyReady &&
            state.antigravityAuth.status == AntigravityAuthStatus.SIGNED_IN &&
            liveAgyModels.isEmpty()
        ) {
            syncAgyModelsNow()
        }
    }

    // Auto-scroll only when the user is already near the bottom (butter-smooth reading)
    val shouldAutoScroll by remember {
        derivedStateOf {
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            lastVisible >= (listState.layoutInfo.totalItemsCount - 3).coerceAtLeast(0)
        }
    }
    LaunchedEffect(state.messages.size, state.isRunning) {
        if (state.messages.isNotEmpty() && shouldAutoScroll) {
            listState.animateScrollToItem(state.messages.lastIndex)
        }
    }

    fun sendNow(raw: String) {
        val text = raw.trim()
        if (text.isEmpty() || state.isRunning) return
        if (state.activeProject == null) {
            viewModel.createQuickProject()
        }
        input = ""
        viewModel.sendPrompt(text)
    }

    val activeModelLabel = when (state.agentKind) {
        AgentKind.ANTIGRAVITY -> state.antigravityModel.ifBlank { "AGY 1.5.20" }
        AgentKind.CLAUDE_CODE -> state.provider.model.ifBlank { "FreeLLM" }
        AgentKind.DEEPSEEK_HARNESS -> state.provider.model.ifBlank { "DSH" }
    }
    val ghActive = plugins.github.enabled
    val agySignedIn = state.antigravityAuth.status == AntigravityAuthStatus.SIGNED_IN
    val isAndroidProject = state.androidProjectDetected || localAndroidDetected
    val androidToolsReady = DevStack.ANDROID in state.installedDevStacks

    // New Project / Android App Dialog
    if (showNewSessionDialog) {
        AlertDialog(
            onDismissRequest = { showNewSessionDialog = false },
            containerColor = Color(0xF5141720),
            titleContentColor = ForgeGlass.Ink,
            textContentColor = ForgeGlass.Muted,
            shape = RoundedCornerShape(24.dp),
            title = { Text("New Workspace", fontSize = 19.sp, fontWeight = FontWeight.SemiBold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = newSessionName,
                        onValueChange = { newSessionName = it },
                        singleLine = true,
                        placeholder = { Text("App or project name") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        GlassChip("General", newSessionTemplate == null) { newSessionTemplate = null }
                        GlassChip("Compose", newSessionTemplate == AndroidTemplate.COMPOSE) { newSessionTemplate = AndroidTemplate.COMPOSE }
                        GlassChip("XML", newSessionTemplate == AndroidTemplate.XML) { newSessionTemplate = AndroidTemplate.XML }
                    }
                    if (newSessionTemplate != null) {
                        Text(
                            "Includes Gradle setup so one-tap Build & Install APK works out of the box.",
                            fontSize = 11.sp,
                            color = ForgeGlass.Muted,
                        )
                    }
                }
            },
            confirmButton = {
                GlassActionPill(
                    label = "Create",
                    primary = true,
                    height = 38.dp,
                    enabled = newSessionName.isNotBlank(),
                    onClick = {
                        val title = newSessionName.trim()
                        val tmpl = newSessionTemplate
                        showNewSessionDialog = false
                        newSessionName = ""
                        newSessionTemplate = null
                        if (tmpl != null) {
                            viewModel.createAndroidProject(title, tmpl)
                        } else {
                            viewModel.createProject(title)
                        }
                    },
                )
            },
            dismissButton = {
                TextButton(onClick = { showNewSessionDialog = false }) {
                    Text("Cancel", color = ForgeGlass.Muted)
                }
            },
        )
    }

    manageProject?.let { target ->
        AlertDialog(
            onDismissRequest = { manageProject = null },
            containerColor = Color(0xF5141720),
            titleContentColor = ForgeGlass.Ink,
            textContentColor = ForgeGlass.Muted,
            shape = RoundedCornerShape(22.dp),
            title = { Text("Session", fontSize = 18.sp, fontWeight = FontWeight.SemiBold) },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    singleLine = true,
                    placeholder = { Text("Title") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                )
            },
            confirmButton = {
                TextButton(
                    enabled = renameText.isNotBlank(),
                    onClick = {
                        viewModel.renameProject(target.id, renameText.trim())
                        manageProject = null
                    },
                ) { Text("Save", color = ForgeGlass.Ink, fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteProject(target.id)
                        manageProject = null
                    },
                ) { Text("Delete", color = ForgeGlass.Red) }
            },
        )
    }

    if (showPluginsSheet) {
        ForgePluginsSheet(
            onToast = { toastText = it },
            onDismiss = { showPluginsSheet = false },
        )
    }

    if (showBuildSheet) {
        ForgeBuildSheet(
            state = state,
            viewModel = viewModel,
            projectDetected = isAndroidProject,
            onToast = { toastText = it },
            onDismiss = { showBuildSheet = false },
        )
    }

    if (showEnginesSheet) {
        ForgeEnginesSheet(
            initialTab = engineSheetTab,
            state = state,
            viewModel = viewModel,
            agyReady = runtime.agyReady,
            agyVersion = runtime.agyVersion,
            agyUpdateNeeded = runtime.agyUpdateNeeded,
            claudeReady = runtime.claudeReady,
            dshReady = runtime.dshReady,
            coreReady = runtime.coreReady,
            freeBytes = runtime.freeStorageBytes,
            onSyncAgyModels = { syncAgyModelsNow() },
            onToast = { toastText = it },
            onDismiss = { showEnginesSheet = false },
        )
    }

    if (showShellSheet) {
        ForgeShellSheet(
            lines = termLines,
            onClear = {
                termLines.clear()
                viewModel.clearTerminal()
            },
            onRun = { cmd ->
                scope.launch {
                    val res = withContext(Dispatchers.IO) { runGuestShellCommand(context, cmd) }
                    termLines.add(res)
                }
            },
            onDismiss = { showShellSheet = false },
        )
    }

    if (showModelSheet) {
        ForgeModelSheet(
            state = state,
            agyModels = liveAgyModels.ifEmpty { state.antigravityModels },
            syncing = syncingModels,
            onSyncAgy = { syncAgyModelsNow() },
            onPickAgyModel = {
                viewModel.setAntigravityModel(it)
                showModelSheet = false
            },
            onPickAgyEffort = { viewModel.setAntigravityEffort(it) },
            onSwitchAgent = { kind ->
                viewModel.selectAgent(kind)
                if (kind == AgentKind.ANTIGRAVITY && !agySignedIn) {
                    engineSheetTab = EngineSheetTab.AGY
                    showEnginesSheet = true
                }
                showModelSheet = false
            },
            onOpenEngines = {
                showModelSheet = false
                engineSheetTab = if (state.agentKind == AgentKind.ANTIGRAVITY) EngineSheetTab.AGY else EngineSheetTab.FREE
                showEnginesSheet = true
            },
            onDismiss = { showModelSheet = false },
        )
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        scrimColor = Color.Black.copy(alpha = 0.58f),
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = ForgeGlass.DrawerBg,
                drawerContentColor = ForgeGlass.Ink,
                modifier = Modifier
                    .width(292.dp)
                    .fillMaxHeight()
                    .border(0.8.dp, ForgeGlass.Hairline),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // Brand
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Brush.verticalGradient(listOf(ForgeGlass.Pearl, ForgeGlass.PearlBottom))),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("F", fontWeight = FontWeight.Black, fontSize = 14.sp, color = ForgeGlass.PearlInk)
                            }
                            Text("Forge", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp, color = ForgeGlass.Ink)
                        }
                        Text(
                            "v${BuildConfig.VERSION_NAME}",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            color = ForgeGlass.Subtle,
                        )
                    }

                    // Action row: Quick Session + New Android App
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlassActionPill(
                            label = "New chat",
                            primary = true,
                            modifier = Modifier.weight(1f),
                            height = 40.dp,
                            leading = { Icon(Icons.Default.Add, null, tint = ForgeGlass.PearlInk, modifier = Modifier.size(16.dp)) },
                            onClick = {
                                viewModel.createQuickProject()
                                scope.launch { drawerState.close() }
                            },
                        )
                        GlassActionPill(
                            label = "App",
                            primary = false,
                            height = 40.dp,
                            leading = { Icon(Icons.Default.Android, null, tint = ForgeGlass.Ink, modifier = Modifier.size(15.dp)) },
                            onClick = {
                                scope.launch { drawerState.close() }
                                newSessionTemplate = AndroidTemplate.COMPOSE
                                showNewSessionDialog = true
                            },
                        )
                    }

                    // Filter box
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0x660A0B0F))
                            .border(0.8.dp, ForgeGlass.Hairline, RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Default.Search, null, tint = ForgeGlass.Subtle, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(8.dp))
                        BasicTextField(
                            value = sidebarSearch,
                            onValueChange = { sidebarSearch = it },
                            singleLine = true,
                            textStyle = TextStyle(color = ForgeGlass.Ink, fontSize = 12.5.sp),
                            cursorBrush = SolidColor(ForgeGlass.Pearl),
                            modifier = Modifier.weight(1f),
                            decorationBox = { inner ->
                                if (sidebarSearch.isEmpty()) Text("Search sessions…", fontSize = 12.5.sp, color = ForgeGlass.Subtle)
                                inner()
                            },
                        )
                    }

                    Text("Workspaces", fontSize = 11.sp, fontWeight = FontWeight.Medium, color = ForgeGlass.Subtle, modifier = Modifier.padding(start = 4.dp, top = 2.dp))

                    val filteredSessions = remember(state.projects, sidebarSearch) {
                        val q = sidebarSearch.trim()
                        val sorted = state.projects.sortedByDescending { it.updatedAtMillis }
                        if (q.isEmpty()) sorted else sorted.filter { it.name.contains(q, ignoreCase = true) }
                    }
                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        if (filteredSessions.isEmpty()) {
                            item {
                                Text(
                                    "No sessions yet",
                                    fontSize = 12.5.sp,
                                    color = ForgeGlass.Subtle,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                                )
                            }
                        } else {
                            items(
                                items = filteredSessions,
                                key = { it.id },
                                contentType = { "session" },
                            ) { p ->
                                val active = state.activeProject?.id == p.id
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (active) Color(0x28FFFFFF) else Color.Transparent)
                                        .then(
                                            if (active) Modifier.border(0.6.dp, ForgeGlass.RimTop, RoundedCornerShape(10.dp))
                                            else Modifier,
                                        )
                                        .clickable {
                                            viewModel.openProject(p)
                                            scope.launch { drawerState.close() }
                                        }
                                        .padding(start = 10.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        p.name,
                                        fontSize = 13.5.sp,
                                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (active) ForgeGlass.Ink else ForgeGlass.Muted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f).padding(vertical = 5.dp),
                                    )
                                    IconButton(
                                        onClick = {
                                            renameText = p.name
                                            manageProject = p
                                        },
                                        modifier = Modifier.size(28.dp),
                                    ) {
                                        Icon(Icons.Default.MoreVert, "Options", tint = ForgeGlass.Subtle, modifier = Modifier.size(15.dp))
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = ForgeGlass.Hairline)

                    Text("Tools & Plugins", fontSize = 11.sp, fontWeight = FontWeight.Medium, color = ForgeGlass.Subtle, modifier = Modifier.padding(start = 4.dp))
                    SidebarStatusRow(
                        label = "GitHub MCP",
                        status = when {
                            ghActive -> plugins.github.login?.let { "@$it" } ?: "Live"
                            plugins.github.hasToken -> "Paused"
                            else -> "Connect"
                        },
                        dotColor = if (ghActive) ForgeGlass.Green else ForgeGlass.Subtle,
                        onClick = {
                            scope.launch { drawerState.close() }
                            showPluginsSheet = true
                        },
                    )
                    SidebarStatusRow(
                        label = "APK Builder",
                        status = when {
                            state.androidBuildRunning -> "Building"
                            androidToolsReady -> "Ready"
                            else -> "Setup"
                        },
                        dotColor = if (androidToolsReady) ForgeGlass.Green else ForgeGlass.Amber,
                        onClick = {
                            scope.launch { drawerState.close() }
                            showBuildSheet = true
                        },
                    )

                    Text("Engines", fontSize = 11.sp, fontWeight = FontWeight.Medium, color = ForgeGlass.Subtle, modifier = Modifier.padding(start = 4.dp, top = 2.dp))
                    SidebarStatusRow(
                        label = "Antigravity",
                        status = when {
                            agyUpdateNeeded -> "Update"
                            !runtime.agyReady -> "Install"
                            agySignedIn -> "v${runtime.agyVersion.ifBlank { "1.5.20" }}"
                            else -> "Sign in"
                        },
                        dotColor = if (runtime.agyReady && agySignedIn) ForgeGlass.Green else ForgeGlass.Subtle,
                        onClick = {
                            scope.launch { drawerState.close() }
                            engineSheetTab = EngineSheetTab.AGY
                            showEnginesSheet = true
                        },
                    )
                    SidebarStatusRow(
                        label = "FreeLLMAPI",
                        status = when (gateway.phase) {
                            FreeLlmApiPhase.RUNNING -> "Live"
                            FreeLlmApiPhase.INSTALLED -> "Ready"
                            FreeLlmApiPhase.INSTALLING -> "Installing"
                            FreeLlmApiPhase.STARTING -> "Booting"
                            FreeLlmApiPhase.ERROR -> "Error"
                            FreeLlmApiPhase.IDLE -> "Install"
                        },
                        dotColor = when (gateway.phase) {
                            FreeLlmApiPhase.RUNNING -> ForgeGlass.Green
                            FreeLlmApiPhase.ERROR -> ForgeGlass.Red
                            else -> ForgeGlass.Subtle
                        },
                        onClick = {
                            scope.launch { drawerState.close() }
                            engineSheetTab = EngineSheetTab.FREE
                            showEnginesSheet = true
                        },
                    )

                    HorizontalDivider(color = ForgeGlass.Hairline)

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlassActionPill(
                            label = "Shell",
                            primary = false,
                            modifier = Modifier.weight(1f),
                            height = 38.dp,
                            leading = { Icon(Icons.Default.Terminal, null, tint = ForgeGlass.Ink, modifier = Modifier.size(14.dp)) },
                            onClick = {
                                scope.launch { drawerState.close() }
                                showShellSheet = true
                            },
                        )
                        GlassActionPill(
                            label = "System",
                            primary = false,
                            modifier = Modifier.weight(1f),
                            height = 38.dp,
                            leading = { Icon(Icons.Default.Settings, null, tint = ForgeGlass.Ink, modifier = Modifier.size(14.dp)) },
                            onClick = {
                                scope.launch { drawerState.close() }
                                engineSheetTab = EngineSheetTab.SYSTEM
                                showEnginesSheet = true
                            },
                        )
                    }
                }
            }
        },
    ) {
        ForgeGlassBackdrop {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .imePadding(),
            ) {
                // Translucent Frosted Top Header Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(ForgeGlass.GlassLow)
                        .border(
                            0.8.dp,
                            Brush.verticalGradient(listOf(ForgeGlass.RimTop, ForgeGlass.RimBottom)),
                            RoundedCornerShape(16.dp),
                        )
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = { scope.launch { drawerState.open() } }, modifier = Modifier.size(38.dp)) {
                        Icon(Icons.Default.Menu, "Menu", tint = ForgeGlass.Ink, modifier = Modifier.size(20.dp))
                    }
                    Column(modifier = Modifier.weight(1f).padding(end = 6.dp)) {
                        Text(
                            state.activeProject?.name ?: "New session",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = (-0.2).sp,
                            color = ForgeGlass.Ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val subtitle = buildList<String> {
                            if (ghActive) add("GitHub MCP")
                            if (isAndroidProject) add(if (androidToolsReady) "APK Ready" else "APK Tools Needed")
                        }.joinToString(" · ")
                        if (subtitle.isNotEmpty()) {
                            Text(
                                subtitle,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 9.5.sp,
                                color = if (ghActive || androidToolsReady) ForgeGlass.Green else ForgeGlass.Amber,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (isAndroidProject || state.androidBuildRunning) {
                        Box(
                            modifier = Modifier
                                .glassPress { showBuildSheet = true }
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (state.androidBuildRunning) Color(0x3334D399) else Color(0x22FFFFFF))
                                .border(
                                    0.7.dp,
                                    if (state.androidBuildRunning) ForgeGlass.Green else ForgeGlass.RimTop,
                                    RoundedCornerShape(10.dp),
                                )
                                .padding(horizontal = 9.dp, vertical = 6.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (state.androidBuildRunning) {
                                    CircularProgressIndicator(Modifier.size(11.dp), strokeWidth = 1.6.dp, color = ForgeGlass.Green)
                                } else {
                                    Icon(Icons.Default.Android, null, tint = ForgeGlass.Ink, modifier = Modifier.size(13.dp))
                                }
                                Text(
                                    if (state.androidBuildRunning) "Building" else "APK",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = ForgeGlass.Ink,
                                )
                            }
                        }
                        Spacer(Modifier.width(5.dp))
                    }
                    // Model Selector Pill
                    Row(
                        modifier = Modifier
                            .glassPress { showModelSheet = true }
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0x1EFFFFFF))
                            .border(0.7.dp, ForgeGlass.RimTop, RoundedCornerShape(10.dp))
                            .padding(horizontal = 9.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(
                            activeModelLabel.take(12),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = ForgeGlass.Ink,
                            maxLines = 1,
                        )
                        Icon(Icons.Default.KeyboardArrowDown, null, tint = ForgeGlass.Muted, modifier = Modifier.size(13.dp))
                    }
                }

                // Agent Conversation Canvas
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    if (state.messages.isEmpty() && !state.isRunning) {
                        item(key = "welcome", contentType = "welcome") {
                            Column(
                                modifier = Modifier
                                    .fillParentMaxWidth()
                                    .padding(top = 44.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(20.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(54.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(Brush.verticalGradient(listOf(ForgeGlass.Pearl, ForgeGlass.PearlBottom)))
                                        .border(1.dp, Color.White.copy(alpha = 0.8f), RoundedCornerShape(16.dp)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text("F", fontSize = 26.sp, fontWeight = FontWeight.Black, color = ForgeGlass.PearlInk)
                                }
                                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        "What should we build?",
                                        fontSize = 25.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        letterSpacing = (-0.6).sp,
                                        color = ForgeGlass.Ink,
                                    )
                                    Text(
                                        if (ghActive) "Direct GitHub MCP & local APK builds ready"
                                        else "Clean workspace · remote GitHub MCP · one-tap APKs",
                                        fontSize = 12.5.sp,
                                        color = ForgeGlass.Muted,
                                    )
                                }

                                Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(9.dp), modifier = Modifier.fillMaxWidth()) {
                                        StarterGlassCard(
                                            title = "GitHub repos",
                                            subtitle = if (ghActive) "Direct MCP" else "Connect plugin",
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            if (ghActive) sendNow("Use the GitHub MCP tools to list my repositories and latest open PRs.")
                                            else showPluginsSheet = true
                                        }
                                        StarterGlassCard(
                                            title = "Build / Install APK",
                                            subtitle = if (androidToolsReady) "One-tap Gradle" else "Install tools",
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            showBuildSheet = true
                                        }
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(9.dp), modifier = Modifier.fillMaxWidth()) {
                                        StarterGlassCard(
                                            title = "New Android app",
                                            subtitle = "Compose template",
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            newSessionTemplate = AndroidTemplate.COMPOSE
                                            showNewSessionDialog = true
                                        }
                                        StarterGlassCard(
                                            title = "FreeLLMAPI",
                                            subtitle = if (gateway.running) "127.0.0.1:3001 live" else "Install / Start",
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            engineSheetTab = EngineSheetTab.FREE
                                            showEnginesSheet = true
                                        }
                                    }
                                }
                            }
                        }
                    }

                    items(
                        items = state.messages,
                        key = { it.id },
                        contentType = { if (it.fromUser) "user" else "assistant" },
                    ) { msg ->
                        DesktopMessageRow(msg)
                    }

                    if (state.isRunning) {
                        item(key = "live-thinking", contentType = "status") {
                            val latest = state.liveProcess.lastOrNull()
                            GlassPanel(
                                cornerRadius = 14.dp,
                                contentPadding = 12.dp,
                                onClick = { showActivityTrace = !showActivityTrace },
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                                    CircularProgressIndicator(Modifier.size(13.dp), strokeWidth = 1.8.dp, color = ForgeGlass.Ink)
                                    Text(
                                        latest?.let { "${it.title} · ${it.detail.take(44)}" } ?: "Thinking…",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.5.sp,
                                        color = ForgeGlass.Muted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (state.liveProcess.isNotEmpty()) {
                                        Icon(
                                            if (showActivityTrace) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                            null,
                                            tint = ForgeGlass.Muted,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                                AnimatedVisibility(visible = showActivityTrace && state.liveProcess.isNotEmpty()) {
                                    Column(
                                        modifier = Modifier
                                            .padding(start = 6.dp, top = 8.dp)
                                            .border(width = 0.8.dp, color = ForgeGlass.Hairline)
                                            .padding(start = 10.dp, top = 6.dp, bottom = 6.dp, end = 6.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        state.liveProcess.takeLast(8).forEach { act ->
                                            Text(
                                                "${act.title}: ${act.detail.take(100)}",
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 10.5.sp,
                                                color = ForgeGlass.Muted,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Inline Pending Changes Bar
                if (state.changes.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(ForgeGlass.GlassMid)
                            .border(0.8.dp, ForgeGlass.RimTop, RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("${state.changes.size} local file edits", fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = ForgeGlass.Ink)
                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            Text("Undo", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = ForgeGlass.Muted, modifier = Modifier.clickable { viewModel.undoLastChanges() })
                            Text("Keep", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = ForgeGlass.Ink, modifier = Modifier.clickable { viewModel.keepLastChanges() })
                        }
                    }
                }

                // Floating Frosted Glass Composer
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(Brush.verticalGradient(listOf(Color(0xB8212635), Color(0x9E141822))))
                        .border(
                            0.9.dp,
                            Brush.verticalGradient(listOf(ForgeGlass.RimTop, ForgeGlass.RimBottom)),
                            RoundedCornerShape(22.dp),
                        )
                        .padding(start = 15.dp, end = 10.dp, top = 11.dp, bottom = 9.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    BasicTextField(
                        value = input,
                        onValueChange = { input = it },
                        textStyle = TextStyle(color = ForgeGlass.Ink, fontSize = 15.sp, lineHeight = 21.sp),
                        cursorBrush = SolidColor(ForgeGlass.Pearl),
                        maxLines = 5,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 24.dp),
                        decorationBox = { inner ->
                            if (input.isEmpty()) {
                                Text(
                                    when {
                                        ghActive -> "Ask anything or edit owner/repo directly…"
                                        isAndroidProject -> "Describe a feature or fix, then tap APK…"
                                        else -> "Message Forge…"
                                    },
                                    fontSize = 15.sp,
                                    color = ForgeGlass.Subtle,
                                )
                            }
                            inner()
                        },
                    )

                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        GlassChip(
                            label = "GitHub",
                            selected = false,
                            dotColor = if (ghActive) ForgeGlass.Green else ForgeGlass.Subtle,
                        ) { showPluginsSheet = true }
                        Spacer(Modifier.width(6.dp))
                        if (isAndroidProject || state.androidBuildRunning) {
                            GlassChip(
                                label = if (state.androidBuildRunning) "Building" else "APK",
                                selected = false,
                                dotColor = if (androidToolsReady) ForgeGlass.Green else ForgeGlass.Amber,
                            ) { showBuildSheet = true }
                            Spacer(Modifier.width(6.dp))
                        } else if (state.agentKind == AgentKind.ANTIGRAVITY) {
                            val nextEffort = when (state.antigravityEffort) {
                                "low" -> "medium"
                                "medium" -> "high"
                                else -> "low"
                            }
                            GlassChip(label = state.antigravityEffort.ifBlank { "med" }, selected = false) {
                                viewModel.setAntigravityEffort(nextEffort)
                            }
                            Spacer(Modifier.width(6.dp))
                        }
                        IconButton(onClick = { showShellSheet = true }, modifier = Modifier.size(30.dp)) {
                            Icon(Icons.Default.Terminal, "Shell", tint = ForgeGlass.Muted, modifier = Modifier.size(16.dp))
                        }
                        Spacer(Modifier.weight(1f))
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .glassPress(enabled = state.isRunning || input.isNotBlank()) {
                                    if (state.isRunning) viewModel.stopTask()
                                    else sendNow(input)
                                }
                                .clip(CircleShape)
                                .background(
                                    if (state.isRunning || input.isNotBlank()) {
                                        Brush.verticalGradient(listOf(ForgeGlass.Pearl, ForgeGlass.PearlBottom))
                                    } else {
                                        Brush.verticalGradient(listOf(Color(0x33FFFFFF), Color(0x18FFFFFF)))
                                    },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                if (state.isRunning) Icons.Default.Stop else Icons.Default.ArrowUpward,
                                contentDescription = if (state.isRunning) "Stop" else "Send",
                                tint = if (state.isRunning || input.isNotBlank()) ForgeGlass.PearlInk else ForgeGlass.Muted,
                                modifier = Modifier.size(17.dp),
                            )
                        }
                    }
                }
            }

            // Frosted Toast Notification
            AnimatedVisibility(
                visible = !toastText.isNullOrBlank(),
                modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 66.dp, start = 20.dp, end = 20.dp),
            ) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Brush.verticalGradient(listOf(ForgeGlass.Pearl, ForgeGlass.PearlBottom)))
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    Text(
                        toastText.orEmpty(),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = ForgeGlass.PearlInk,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun DesktopMessageRow(msg: ChatMessage) {
    val text = msg.text.ifBlank {
        if (msg.workItems.isNotEmpty()) "${msg.workItems.size} tool steps completed" else ""
    }
    if (text.isEmpty()) return

    if (msg.fromUser) {
        GlassPanel(
            cornerRadius = 16.dp,
            elevated = true,
            contentPadding = 13.dp,
        ) {
            SelectionContainer {
                Text(
                    text = text,
                    fontSize = 14.5.sp,
                    lineHeight = 20.5.sp,
                    color = ForgeGlass.Ink,
                )
            }
        }
    } else {
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (msg.workItems.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Default.Extension, null, tint = ForgeGlass.Subtle, modifier = Modifier.size(12.dp))
                    Text("${msg.workItems.size} steps", fontFamily = FontFamily.Monospace, fontSize = 10.5.sp, color = ForgeGlass.Subtle)
                }
            }
            SelectionContainer {
                MarkdownText(markdown = text, modifier = Modifier.fillMaxWidth(), color = ForgeGlass.Ink)
            }
        }
    }
}

@Composable
private fun StarterGlassCard(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    GlassPanel(
        modifier = modifier,
        cornerRadius = 15.dp,
        elevated = false,
        contentPadding = 13.dp,
        onClick = onClick,
    ) {
        Text(title, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = ForgeGlass.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(2.dp))
        Text(subtitle, fontFamily = FontFamily.Monospace, fontSize = 10.sp, color = ForgeGlass.Muted, maxLines = 1)
    }
}

@Composable
private fun SidebarStatusRow(
    label: String,
    status: String,
    dotColor: Color,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .glassPress(pressedScale = 0.98f, onClick = onClick)
            .clip(RoundedCornerShape(10.dp))
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(dotColor))
        Spacer(Modifier.width(10.dp))
        Text(label, fontSize = 13.5.sp, fontWeight = FontWeight.Medium, color = ForgeGlass.Ink, modifier = Modifier.weight(1f))
        Text(status, fontFamily = FontFamily.Monospace, fontSize = 10.5.sp, color = ForgeGlass.Muted, maxLines = 1)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ForgeEnginesSheet(
    initialTab: EngineSheetTab,
    state: AppUiState,
    viewModel: MainViewModel,
    agyReady: Boolean,
    agyVersion: String,
    agyUpdateNeeded: Boolean,
    claudeReady: Boolean,
    dshReady: Boolean,
    coreReady: Boolean,
    freeBytes: Long,
    onSyncAgyModels: () -> Unit,
    onToast: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val install by ForgeRuntimeManager.installState.collectAsState()
    val gateway by FreeLlmApiController.snapshot.collectAsState()
    val autoLinkRevision by FreeLlmApiController.autoLinkRevision.collectAsState()

    var tab by remember(initialTab) { mutableStateOf(initialTab) }
    var oauthCode by rememberSaveable { mutableStateOf("") }
    var probeResult by remember { mutableStateOf<GatewayProbeResult?>(null) }
    var probing by remember { mutableStateOf(false) }
    var showLogs by remember { mutableStateOf(false) }
    var selectedLog by rememberSaveable { mutableStateOf("install.log") }
    var logTail by remember { mutableStateOf("") }
    var keySynced by remember { mutableStateOf(false) }

    val auth = state.antigravityAuth
    val agySignedIn = auth.status == AntigravityAuthStatus.SIGNED_IN
    val agyInstalling = install.activeTarget == AgentKind.ANTIGRAVITY.stableId &&
        (install.phase == ForgeInstallPhase.DOWNLOADING || install.phase == ForgeInstallPhase.EXTRACTING)
    val freeBusy = gateway.phase == FreeLlmApiPhase.INSTALLING || gateway.phase == FreeLlmApiPhase.STARTING

    LaunchedEffect(gateway.phase, autoLinkRevision) {
        if (gateway.phase == FreeLlmApiPhase.RUNNING) {
            keySynced = withContext(Dispatchers.IO) { FreeLlmApiController.isAutoConnected(context) }
        }
    }

    LaunchedEffect(showLogs, selectedLog, gateway.phase) {
        if (showLogs) {
            logTail = withContext(Dispatchers.IO) {
                ForgeWorkspaceIntel.readGatewayLogTail(context.filesDir, selectedLog)
            }
        }
    }

    fun syncFreeLlm(modelOverride: String? = null) {
        scope.launch {
            val (result, rawKey) = withContext(Dispatchers.IO) {
                val res = FreeLlmApiController.autoConnectAgent(context, modelOverride = modelOverride)
                val key = FreeLlmApiController.readUnifiedApiKey(context)
                res to key
            }
            when (result) {
                is FreeLlmApiConnectResult.Connected -> {
                    keySynced = true
                    if (!rawKey.isNullOrBlank()) {
                        if (viewModel.state.value.agentKind == AgentKind.ANTIGRAVITY) {
                            viewModel.selectAgent(if (!claudeReady && dshReady) AgentKind.DEEPSEEK_HARNESS else AgentKind.CLAUDE_CODE)
                        }
                        viewModel.finishOnboarding(result.profile, rawKey)
                    }
                    onToast("Synced · ${result.profile.model}")
                }
                is FreeLlmApiConnectResult.MissingKey -> onToast("Start FreeLLMAPI first")
                is FreeLlmApiConnectResult.Failed -> onToast(result.reason.take(64))
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = ForgeGlass.SheetBg,
        contentColor = ForgeGlass.Ink,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 650.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Engines & System", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = ForgeGlass.Ink)
                IconButton(onClick = onDismiss, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Default.Close, "Close", tint = ForgeGlass.Muted, modifier = Modifier.size(18.dp))
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0x660A0B0F))
                    .border(0.8.dp, ForgeGlass.Hairline, RoundedCornerShape(12.dp))
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                GlassChip("Antigravity", tab == EngineSheetTab.AGY, Modifier.weight(1f)) { tab = EngineSheetTab.AGY }
                GlassChip("FreeLLMAPI", tab == EngineSheetTab.FREE, Modifier.weight(1f)) { tab = EngineSheetTab.FREE }
                GlassChip("System", tab == EngineSheetTab.SYSTEM, Modifier.weight(1f)) { tab = EngineSheetTab.SYSTEM }
            }

            when (tab) {
                EngineSheetTab.AGY -> {
                    GlassPanel(elevated = true, contentPadding = 14.dp) {
                        Text(
                            when {
                                agyInstalling -> "Installing ${(install.fraction * 100f).toInt()}%"
                                agyUpdateNeeded -> "Update available → v1.5.20"
                                !agyReady -> "Antigravity CLI not installed"
                                agySignedIn -> auth.accountEmail ?: "Signed in"
                                else -> "Ready to sign in"
                            },
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = ForgeGlass.Ink,
                        )
                        Spacer(Modifier.height(8.dp))
                        if (agyInstalling) {
                            LinearProgressIndicator(progress = { install.fraction.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth(), color = ForgeGlass.Pearl, trackColor = Color(0xFF222634))
                            Spacer(Modifier.height(10.dp))
                        }
                        if (agyReady && !agySignedIn && !auth.authorizationUrl.isNullOrBlank()) {
                            OutlinedTextField(
                                value = oauthCode,
                                onValueChange = { oauthCode = it },
                                singleLine = true,
                                placeholder = { Text("Paste OAuth code") },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                GlassActionPill("Submit", true, Modifier.weight(1f), oauthCode.isNotBlank()) {
                                    viewModel.submitAntigravityCode(oauthCode.trim())
                                    oauthCode = ""
                                }
                                GlassActionPill("Open URL", false) {
                                    auth.authorizationUrl?.let { url ->
                                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                                    }
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            GlassActionPill(
                                label = when {
                                    agyUpdateNeeded -> "Upgrade v1.5.20"
                                    !agyReady -> "Install v1.5.20"
                                    !agySignedIn -> "Sign In"
                                    else -> "Sync Models"
                                },
                                primary = true,
                                modifier = Modifier.weight(1f),
                                enabled = !agyInstalling,
                            ) {
                                when {
                                    !agyReady || agyUpdateNeeded -> scope.launch {
                                        ForgeRuntimeManager.installSingleAgent(context, AgentKind.ANTIGRAVITY)
                                            .onSuccess {
                                                viewModel.retryStartup()
                                                viewModel.selectAgent(AgentKind.ANTIGRAVITY)
                                                ForgeMcpPluginManager.syncToRuntimes(context)
                                                onToast("AGY 1.5.20 ready")
                                            }
                                    }
                                    !agySignedIn -> {
                                        viewModel.selectAgent(AgentKind.ANTIGRAVITY)
                                        viewModel.startAntigravityLogin()
                                    }
                                    else -> onSyncAgyModels()
                                }
                            }
                            if (agySignedIn) {
                                GlassActionPill("Sign Out", false) { viewModel.logoutAntigravity() }
                            }
                        }
                    }
                }

                EngineSheetTab.FREE -> {
                    GlassPanel(elevated = true, accentRim = if (gateway.running) ForgeGlass.Green else null, contentPadding = 14.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    when (gateway.phase) {
                                        FreeLlmApiPhase.RUNNING -> if (keySynced) "Running & synced" else "Running"
                                        FreeLlmApiPhase.INSTALLING -> "Installing (fast mode)"
                                        FreeLlmApiPhase.STARTING -> "Booting…"
                                        FreeLlmApiPhase.INSTALLED -> "Installed · stopped"
                                        FreeLlmApiPhase.ERROR -> "Needs attention"
                                        FreeLlmApiPhase.IDLE -> "Not installed"
                                    },
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = ForgeGlass.Ink,
                                )
                                Text(
                                    probeResult?.takeIf { it.reachable }?.let { "${it.latencyMs}ms · ${it.models.size} models" }
                                        ?: gateway.error?.take(90)
                                        ?: gateway.message,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.5.sp,
                                    color = ForgeGlass.Muted,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Box(
                                modifier = Modifier.size(8.dp).clip(CircleShape).background(
                                    when (gateway.phase) {
                                        FreeLlmApiPhase.RUNNING -> ForgeGlass.Green
                                        FreeLlmApiPhase.ERROR -> ForgeGlass.Red
                                        else -> ForgeGlass.Subtle
                                    },
                                ),
                            )
                        }
                        if (freeBusy || probing) {
                            Spacer(Modifier.height(8.dp))
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(2.dp), color = ForgeGlass.Pearl, trackColor = Color(0xFF222634))
                        }
                        probeResult?.models?.takeIf { it.isNotEmpty() }?.let { models ->
                            Spacer(Modifier.height(10.dp))
                            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                models.take(18).forEach { id ->
                                    val selected = state.provider.kind == ProviderKind.CUSTOM && state.provider.model == id
                                    GlassChip(id, selected) { syncFreeLlm(modelOverride = id) }
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            GlassActionPill(
                                label = when {
                                    gateway.running -> "Stop"
                                    gateway.installed -> "Start"
                                    else -> "Fast Install"
                                },
                                primary = true,
                                modifier = Modifier.weight(1f),
                                enabled = !freeBusy,
                            ) {
                                when {
                                    gateway.running -> FreeLlmApiService.stop(context)
                                    gateway.installed -> FreeLlmApiService.start(context)
                                    else -> scope.launch {
                                        val st = withContext(Dispatchers.IO) { ForgeRuntimeManager.inspect(context) }
                                        if (!st.coreReady) ForgeRuntimeManager.setupCoreAndAgent(context, AgentKind.CLAUDE_CODE)
                                        FreeLlmApiService.install(context, autoStart = true)
                                        selectedLog = "install.log"
                                        showLogs = true
                                    }
                                }
                            }
                            GlassActionPill(if (gateway.running) "Dashboard" else "Logs", false) {
                                if (gateway.running) {
                                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(FreeLlmApiRuntimeConfig.API_URL))) }
                                } else {
                                    selectedLog = if (gateway.installed) "server.log" else "install.log"
                                    showLogs = !showLogs
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Text(
                                "Probe",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = ForgeGlass.Ink,
                                modifier = Modifier.clickable(enabled = !probing) {
                                    probing = true
                                    scope.launch {
                                        probeResult = withContext(Dispatchers.IO) {
                                            val key = FreeLlmApiController.readUnifiedApiKey(context)
                                            FreeLlmApiController.checkAndSyncHealth(context)
                                            ForgeWorkspaceIntel.probeFreeLlmApi(key)
                                        }
                                        probing = false
                                    }
                                },
                            )
                            if (gateway.running) {
                                Text("Sync Key", fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = ForgeGlass.Ink, modifier = Modifier.clickable { syncFreeLlm() })
                            }
                            Text(if (showLogs) "Hide Logs" else "Logs", fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = ForgeGlass.Muted, modifier = Modifier.clickable { showLogs = !showLogs })
                        }
                        AnimatedVisibility(visible = showLogs) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf("install.log", "server.log").forEach { name ->
                                        GlassChip(name, selectedLog == name) { selectedLog = name }
                                    }
                                    Spacer(Modifier.weight(1f))
                                    IconButton(onClick = {
                                        scope.launch { logTail = withContext(Dispatchers.IO) { ForgeWorkspaceIntel.readGatewayLogTail(context.filesDir, selectedLog) } }
                                    }, modifier = Modifier.size(28.dp)) { Icon(Icons.Default.Refresh, "Refresh", tint = ForgeGlass.Ink, modifier = Modifier.size(15.dp)) }
                                    IconButton(onClick = {
                                        if (logTail.isNotBlank()) {
                                            clipboard.setText(AnnotatedString(logTail))
                                            onToast("Copied")
                                        }
                                    }, modifier = Modifier.size(28.dp)) { Icon(Icons.Default.ContentCopy, "Copy", tint = ForgeGlass.Ink, modifier = Modifier.size(14.dp)) }
                                    IconButton(onClick = {
                                        scope.launch {
                                            withContext(Dispatchers.IO) { ForgeWorkspaceIntel.clearGatewayLog(context.filesDir, selectedLog) }
                                            logTail = ""
                                        }
                                    }, modifier = Modifier.size(28.dp)) { Icon(Icons.Default.DeleteSweep, "Clear", tint = ForgeGlass.Muted, modifier = Modifier.size(15.dp)) }
                                }
                                val logScroll = rememberScrollState()
                                LaunchedEffect(logTail.length) { logScroll.scrollTo(logScroll.maxValue) }
                                SelectionContainer {
                                    Text(
                                        logTail.ifBlank { "No log output yet" },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 60.dp, max = 180.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(Color(0xCC06070A))
                                            .verticalScroll(logScroll)
                                            .padding(10.dp),
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 10.sp,
                                        lineHeight = 14.sp,
                                        color = ForgeGlass.Ink,
                                    )
                                }
                            }
                        }
                    }
                }

                EngineSheetTab.SYSTEM -> {
                    Text("Development Stacks", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = ForgeGlass.Muted)
                    ForgeDevStacksPanel(
                        state = state,
                        onInstall = { stack -> viewModel.installDevStack(stack) },
                        onRemove = { stack -> viewModel.removeDevStack(stack) },
                    )

                    Text("Runtime & Device", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = ForgeGlass.Muted)
                    GlassPanel(elevated = true, contentPadding = 0.dp) {
                        SystemInfoRow("Core Runtime", if (coreReady) "Ready" else "Missing") {}
                        HorizontalDivider(color = ForgeGlass.Hairline)
                        SystemInfoRow("Claude Runner", if (claudeReady) "Installed" else "Install") {
                            if (!claudeReady) scope.launch {
                                ForgeRuntimeManager.installSingleAgent(context, AgentKind.CLAUDE_CODE)
                                    .onSuccess { ForgeMcpPluginManager.syncToRuntimes(context) }
                            }
                        }
                        HorizontalDivider(color = ForgeGlass.Hairline)
                        SystemInfoRow("DSH Runner", if (dshReady) "Installed" else "Install") {
                            if (!dshReady) scope.launch { ForgeRuntimeManager.installSingleAgent(context, AgentKind.DEEPSEEK_HARNESS) }
                        }
                        HorizontalDivider(color = ForgeGlass.Hairline)
                        SystemInfoRow("Free Storage", ForgeWorkspaceIntel.formatBytes(freeBytes)) {}
                        HorizontalDivider(color = ForgeGlass.Hairline)
                        SystemInfoRow("Android 15 Dev Options", "Open") {
                            runCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) }
                                .onFailure { context.startActivity(Intent(Settings.ACTION_SETTINGS)) }
                        }
                        HorizontalDivider(color = ForgeGlass.Hairline)
                        SystemInfoRow("App Update", "v${BuildConfig.VERSION_NAME}") {
                            viewModel.checkForAppUpdate(force = true)
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ForgeModelSheet(
    state: AppUiState,
    agyModels: List<String>,
    syncing: Boolean,
    onSyncAgy: () -> Unit,
    onPickAgyModel: (String) -> Unit,
    onPickAgyEffort: (String) -> Unit,
    onSwitchAgent: (AgentKind) -> Unit,
    onOpenEngines: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = ForgeGlass.SheetBg,
        contentColor = ForgeGlass.Ink,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Engine & Model", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = ForgeGlass.Ink)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(if (syncing) "Syncing…" else "Sync", fontFamily = FontFamily.Monospace, fontSize = 11.5.sp, color = ForgeGlass.Ink, modifier = Modifier.clickable(enabled = !syncing, onClick = onSyncAgy))
                    Text("Manage", fontFamily = FontFamily.Monospace, fontSize = 11.5.sp, color = ForgeGlass.Muted, modifier = Modifier.clickable(onClick = onOpenEngines))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                GlassChip("AGY", state.agentKind == AgentKind.ANTIGRAVITY, Modifier.weight(1f)) { onSwitchAgent(AgentKind.ANTIGRAVITY) }
                GlassChip("FreeLLM / Claude", state.agentKind == AgentKind.CLAUDE_CODE, Modifier.weight(1.3f)) { onSwitchAgent(AgentKind.CLAUDE_CODE) }
                GlassChip("DSH", state.agentKind == AgentKind.DEEPSEEK_HARNESS, Modifier.weight(0.7f)) { onSwitchAgent(AgentKind.DEEPSEEK_HARNESS) }
            }
            if (state.agentKind == AgentKind.ANTIGRAVITY) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("low", "medium", "high").forEach { eff ->
                        GlassChip(eff.replaceFirstChar { it.uppercase() }, state.antigravityEffort == eff) { onPickAgyEffort(eff) }
                    }
                }
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(agyModels, key = { it }) { id ->
                        val selected = state.antigravityModel == id
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .glassPress(pressedScale = 0.98f) { onPickAgyModel(id) }
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (selected) ForgeGlass.Pearl else ForgeGlass.GlassMid)
                                .border(0.8.dp, if (selected) Color.White else ForgeGlass.Hairline, RoundedCornerShape(12.dp))
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(id, fontFamily = FontFamily.Monospace, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = if (selected) ForgeGlass.PearlInk else ForgeGlass.Ink)
                            if (selected) Icon(Icons.Default.Check, null, tint = ForgeGlass.PearlInk, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ForgeShellSheet(
    lines: List<ShellTermLine>,
    onClear: () -> Unit,
    onRun: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var cmd by rememberSaveable { mutableStateOf("") }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = ForgeGlass.SheetBg,
        contentColor = ForgeGlass.Ink,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().heightIn(min = 420.dp, max = 620.dp).padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Shell", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = ForgeGlass.Ink, modifier = Modifier.weight(1f))
                IconButton(onClick = onClear, modifier = Modifier.size(32.dp)) { Icon(Icons.Default.Delete, "Clear", tint = ForgeGlass.Muted, modifier = Modifier.size(17.dp)) }
                IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) { Icon(Icons.Default.Close, "Close", tint = ForgeGlass.Muted, modifier = Modifier.size(18.dp)) }
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(listOf("agy --version", "node -v", "ls -la", "df -h")) { quick ->
                    GlassChip(quick, selected = false) { onRun(quick) }
                }
            }
            val scroll = rememberScrollState()
            LaunchedEffect(lines.size) { scroll.scrollTo(scroll.maxValue) }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xCC06070A))
                    .border(0.8.dp, ForgeGlass.Hairline, RoundedCornerShape(14.dp)),
            ) {
                SelectionContainer {
                    Column(
                        modifier = Modifier.fillMaxSize().verticalScroll(scroll).padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (lines.isEmpty()) {
                            Text("$ ready", fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = ForgeGlass.Subtle)
                        } else {
                            lines.forEach { entry ->
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text("$ ${entry.cmd}", fontFamily = FontFamily.Monospace, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = ForgeGlass.Ink)
                                    if (entry.out.isNotBlank()) Text(entry.out, fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 15.sp, color = ForgeGlass.Muted)
                                }
                            }
                        }
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xCC0A0B0F))
                    .border(0.8.dp, ForgeGlass.Hairline, RoundedCornerShape(14.dp))
                    .padding(start = 12.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicTextField(
                    value = cmd,
                    onValueChange = { cmd = it },
                    textStyle = TextStyle(color = ForgeGlass.Ink, fontFamily = FontFamily.Monospace, fontSize = 13.sp),
                    cursorBrush = SolidColor(ForgeGlass.Pearl),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = {
                        val t = cmd.trim()
                        if (t.isNotEmpty()) {
                            cmd = ""
                            onRun(t)
                        }
                    }),
                    modifier = Modifier.weight(1f).padding(vertical = 6.dp),
                    decorationBox = { inner ->
                        if (cmd.isEmpty()) Text("Command…", fontFamily = FontFamily.Monospace, fontSize = 13.sp, color = ForgeGlass.Subtle)
                        inner()
                    },
                )
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(if (cmd.isNotBlank()) ForgeGlass.Pearl else Color(0x28FFFFFF))
                        .clickable(enabled = cmd.isNotBlank()) {
                            val t = cmd.trim()
                            if (t.isNotEmpty()) {
                                cmd = ""
                                onRun(t)
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Default.ArrowUpward, "Run", tint = if (cmd.isNotBlank()) ForgeGlass.PearlInk else ForgeGlass.Muted, modifier = Modifier.size(16.dp)) }
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun SystemInfoRow(title: String, value: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .glassPress(pressedScale = 0.99f, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(title, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = ForgeGlass.Ink)
        Text(value, fontFamily = FontFamily.Monospace, fontSize = 11.5.sp, color = ForgeGlass.Muted)
    }
}

private fun runGuestShellCommand(context: android.content.Context, command: String): ShellTermLine {
    return runCatching {
        val installer = RuntimeInstaller(context)
        val runtime = installer.installedRuntime()
        val workspace = File(context.filesDir, "workspaces/terminal").apply { mkdirs() }
        val log = File(context.cacheDir, "forge-shell-${System.nanoTime()}.log")
        val process = installer.process(
            runtime.proot,
            runtime.rootfs,
            workspace,
            mapOf("AGY_CLI_DISABLE_AUTO_UPDATE" to "true"),
            listOf("/usr/bin/env", "bash", "-lc", command),
            guestWorkspacePath = "/workspace/terminal",
            emulateHardLinks = false,
            outputFile = log,
        )
        runCatching { process.outputStream.close() }
        val exit = process.waitFor()
        val out = (process as? NativeSpawnProcess)?.outputFile?.takeIf(File::isFile)?.readText(Charsets.UTF_8)
            ?.trim()?.takeLast(6_000).orEmpty()
        log.delete()
        ShellTermLine(command, out, exit)
    }.getOrElse { err ->
        ShellTermLine(command, err.message ?: "Error", 1)
    }
}
