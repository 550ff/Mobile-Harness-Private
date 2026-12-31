package com.jarves.mh.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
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
import com.jarves.mh.runtime.AgyLiveUsageReport
import com.jarves.mh.runtime.AgyQuotaHealth
import com.jarves.mh.runtime.AntigravityAuthStatus
import com.jarves.mh.runtime.ForgeInstallPhase
import com.jarves.mh.runtime.ForgeMcpPluginManager
import com.jarves.mh.runtime.ForgeRuntimeManager
import com.jarves.mh.runtime.ForgeUsageMonitor
import com.jarves.mh.runtime.ForgeWorkspaceIntel
import com.jarves.mh.runtime.FreeLlmApiConnectResult
import com.jarves.mh.runtime.FreeLlmApiController
import com.jarves.mh.runtime.FreeLlmApiPhase
import com.jarves.mh.runtime.FreeLlmApiRuntimeConfig
import com.jarves.mh.runtime.FreeLlmApiService
import com.jarves.mh.runtime.FreeLlmLiveUsageReport
import com.jarves.mh.runtime.NativeSpawnProcess
import com.jarves.mh.runtime.RuntimeInstaller
import com.jarves.mh.runtime.findAndroidProjectRoot
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class ShellTermLine(val cmd: String, val out: String, val exit: Int)

/**
 * Unified Antigravity Mobile Studio (120Hz Glassmorphism Shell).
 * - One clean agent identity: Antigravity (zero legacy Claude/DSH UI clutter).
 * - One-click live switch between Google Account and FreeLLMAPI Tokens.
 * - Live account/quota monitoring + automatic FreeLLM switch banner on quota limits.
 * - Direct Remote GitHub MCP plugin (no local repo cloning).
 * - One-tap native Android APK builder + Workspace File Viewer + Shell + Dev Stacks.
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

    var showUsageSheet by rememberSaveable { mutableStateOf(false) }
    var showPluginsSheet by rememberSaveable { mutableStateOf(false) }
    var showBuildSheet by rememberSaveable { mutableStateOf(false) }
    var showFilesSheet by rememberSaveable { mutableStateOf(false) }
    var showSystemSheet by rememberSaveable { mutableStateOf(false) }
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
    var switchingTokenMode by remember { mutableStateOf(false) }
    var localAndroidDetected by remember { mutableStateOf(false) }

    var agyUsageReport by remember { mutableStateOf(AgyLiveUsageReport()) }
    var freeUsageReport by remember { mutableStateOf(FreeLlmLiveUsageReport()) }
    var sessionTokensUsed by rememberSaveable { mutableLongStateOf(0L) }
    var sessionTurns by rememberSaveable { mutableIntStateOf(0) }
    var lastRecordedUsageTotal by remember { mutableLongStateOf(0L) }
    var quotaBannerVisible by remember { mutableStateOf(false) }
    var lastOpenedAuthUrl by rememberSaveable { mutableStateOf<String?>(null) }

    val termLines = remember { mutableStateListOf<ShellTermLine>() }
    val listState = rememberLazyListState()

    val anyBusy = install.phase == ForgeInstallPhase.DOWNLOADING ||
        install.phase == ForgeInstallPhase.EXTRACTING ||
        gateway.phase == FreeLlmApiPhase.INSTALLING ||
        gateway.phase == FreeLlmApiPhase.STARTING ||
        state.devStackInstalling != null ||
        state.androidBuildRunning ||
        switchingTokenMode ||
        state.isRunning

    val usingFreeLlm = state.agentKind != AgentKind.ANTIGRAVITY
    val agySignedIn = state.antigravityAuth.status == AntigravityAuthStatus.SIGNED_IN
    val ghActive = plugins.github.enabled
    val isAndroidProject = state.androidProjectDetected || localAndroidDetected
    val androidToolsReady = DevStack.ANDROID in state.installedDevStacks

    BackHandler(enabled = drawerState.isOpen) {
        scope.launch { drawerState.close() }
    }

    DisposableEffect(anyBusy) {
        view.keepScreenOn = anyBusy
        onDispose { view.keepScreenOn = false }
    }

    // Initial fast inspection + MCP sync
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            ForgeRuntimeManager.inspect(context)
            FreeLlmApiController.refresh(context)
            FreeLlmApiController.checkAndSyncHealth(context)
            ForgeMcpPluginManager.syncToRuntimes(context)
        }
        freeUsageReport = ForgeUsageMonitor.probeFreeLlmUsage(context)
    }

    // Auto-open browser when Google OAuth URL arrives
    LaunchedEffect(state.antigravityAuth.authorizationUrl) {
        val url = state.antigravityAuth.authorizationUrl ?: return@LaunchedEffect
        if (url != lastOpenedAuthUrl) {
            lastOpenedAuthUrl = url
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        }
    }

    LaunchedEffect(state.projects.size, state.activeProject?.id) {
        if (state.activeProject == null && state.projects.isNotEmpty()) {
            val latest = state.projects.maxByOrNull { it.updatedAtMillis }
            if (latest != null) viewModel.openProject(latest)
        }
    }

    // Zero-subprocess Android Gradle project detection for current & older projects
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

    // Track real token usage per completed task & detect Google quota limits automatically
    LaunchedEffect(state.lastTaskUsage, state.isRunning) {
        val last = state.lastTaskUsage
        if (!state.isRunning && last != null && last.totalTokens > 0L && last.totalTokens != lastRecordedUsageTotal) {
            lastRecordedUsageTotal = last.totalTokens
            sessionTokensUsed += last.totalTokens
            sessionTurns += 1
        }
    }

    LaunchedEffect(state.toastMessage, state.messages.size) {
        val msg = state.toastMessage
        if (!msg.isNullOrBlank() && msg != lastToastSeen) {
            lastToastSeen = msg
            toastText = msg
            if (!usingFreeLlm && ForgeUsageMonitor.isQuotaOrCreditFailure(msg)) {
                agyUsageReport = agyUsageReport.copy(health = AgyQuotaHealth.EXHAUSTED, quotaSummary = msg.take(90))
                quotaBannerVisible = true
            }
            delay(2_400L)
            if (toastText == msg) toastText = null
        }
        val latestReply = state.messages.lastOrNull()?.takeIf { !it.fromUser }?.text
        if (!usingFreeLlm && ForgeUsageMonitor.isQuotaOrCreditFailure(latestReply)) {
            agyUsageReport = agyUsageReport.copy(health = AgyQuotaHealth.EXHAUSTED)
            quotaBannerVisible = true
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
                agyUsageReport = agyUsageReport.copy(
                    health = if (agyUsageReport.health == AgyQuotaHealth.UNKNOWN) AgyQuotaHealth.ACTIVE else agyUsageReport.health,
                    modelsAvailable = list.size,
                    accountEmail = state.antigravityAuth.accountEmail ?: agyUsageReport.accountEmail,
                )
                if (state.antigravityModel.isBlank() || state.antigravityModel !in list) {
                    viewModel.setAntigravityModel(list.first())
                }
            }.onFailure { err ->
                if (ForgeUsageMonitor.isQuotaOrCreditFailure(err.message)) {
                    agyUsageReport = agyUsageReport.copy(health = AgyQuotaHealth.EXHAUSTED, quotaSummary = err.message?.take(90))
                    quotaBannerVisible = true
                }
                toastText = err.message?.take(64) ?: "Model sync failed"
            }
        }
    }

    fun refreshLiveUsageNow() {
        scope.launch {
            freeUsageReport = ForgeUsageMonitor.probeFreeLlmUsage(context)
            if (runtime.agyReady && agySignedIn) {
                agyUsageReport = ForgeUsageMonitor.probeAntigravityQuota(
                    context = context,
                    fallbackEmail = state.antigravityAuth.accountEmail,
                )
                if (agyUsageReport.health == AgyQuotaHealth.EXHAUSTED && !usingFreeLlm) {
                    quotaBannerVisible = true
                }
            }
        }
    }

    LaunchedEffect(state.antigravityAuth.status, runtime.agyReady) {
        if (runtime.agyReady && agySignedIn && liveAgyModels.isEmpty()) {
            syncAgyModelsNow()
        }
    }

    // One-click switch to Google Antigravity account
    fun switchToGoogleMode() {
        if (state.isRunning) {
            toastText = "Stop the running task first"
            return
        }
        quotaBannerVisible = false
        viewModel.selectAgent(AgentKind.ANTIGRAVITY)
        scope.launch {
            withContext(Dispatchers.IO) { ForgeMcpPluginManager.syncToRuntimes(context) }
        }
        if (!runtime.agyReady) {
            showUsageSheet = true
            toastText = "Install Antigravity to use Google mode"
        } else if (!agySignedIn) {
            showUsageSheet = true
            toastText = "Sign in with Google"
        } else {
            toastText = "Switched to Google Account"
        }
    }

    // One-click seamless switch to FreeLLMAPI Tokens (installs runner/boots gateway/links key automatically)
    fun switchToFreeLlmMode(modelOverride: String? = null) {
        if (switchingTokenMode) return
        if (state.isRunning) {
            toastText = "Stop the running task first"
            return
        }
        switchingTokenMode = true
        quotaBannerVisible = false
        scope.launch {
            try {
                // 1. Ensure FreeLLM local runtime bridge exists (silently, no user-facing jargon)
                val rtStatus = withContext(Dispatchers.IO) { ForgeRuntimeManager.inspect(context) }
                if (!rtStatus.claudeReady) {
                    toastText = "Preparing FreeLLM runtime…"
                    val installRes = ForgeRuntimeManager.installSingleAgent(context, AgentKind.CLAUDE_CODE)
                    if (installRes.isFailure) {
                        toastText = installRes.exceptionOrNull()?.message?.take(64) ?: "FreeLLM runtime setup failed"
                        return@launch
                    }
                    viewModel.retryStartup()
                }
                // 2. Ensure FreeLLMAPI gateway is installed & running
                if (!FreeLlmApiController.isInstalled(context)) {
                    FreeLlmApiService.install(context, autoStart = true)
                    showUsageSheet = true
                    toastText = "Installing FreeLLMAPI gateway…"
                    return@launch
                }
                if (!withContext(Dispatchers.IO) { FreeLlmApiController.checkAndSyncHealth(context) }) {
                    toastText = "Starting FreeLLMAPI…"
                    runCatching { FreeLlmApiService.ensureRunning(context) }.onFailure { err ->
                        showUsageSheet = true
                        toastText = err.message?.take(64) ?: "Could not start FreeLLMAPI"
                        return@launch
                    }
                }
                // 3. Probe models & link unified key directly into active session
                val liveFree = ForgeUsageMonitor.probeFreeLlmUsage(context)
                freeUsageReport = liveFree
                val chosenModel = modelOverride?.trim()?.takeIf(String::isNotEmpty)
                    ?: FreeLlmApiRuntimeConfig.preferredModelAlias(liveFree.models)

                val (connectRes, rawKey) = withContext(Dispatchers.IO) {
                    FreeLlmApiController.awaitUnifiedApiKey(context)
                    val res = FreeLlmApiController.autoConnectAgent(context, modelOverride = chosenModel)
                    val key = FreeLlmApiController.readUnifiedApiKey(context)
                    ForgeMcpPluginManager.syncToRuntimes(context)
                    res to key
                }
                when (connectRes) {
                    is FreeLlmApiConnectResult.Connected -> {
                        viewModel.selectAgent(AgentKind.CLAUDE_CODE)
                        if (!rawKey.isNullOrBlank()) {
                            viewModel.finishOnboarding(connectRes.profile, rawKey)
                        }
                        toastText = "FreeLLM active · ${connectRes.profile.model}"
                    }
                    is FreeLlmApiConnectResult.MissingKey -> {
                        showUsageSheet = true
                        toastText = "Open FreeLLM Keys dashboard once to initialize"
                    }
                    is FreeLlmApiConnectResult.Failed -> {
                        toastText = connectRes.reason.take(64)
                    }
                }
            } finally {
                switchingTokenMode = false
            }
        }
    }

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

    val activeModelLabel = if (usingFreeLlm) {
        state.provider.model.ifBlank { "FreeLLM" }
    } else {
        state.antigravityModel.ifBlank { "Antigravity" }
    }

    // New Workspace / Android App Dialog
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
                        placeholder = { Text("App or workspace name") },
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
                            "Pre-configured for one-tap on-device APK builds — no terminal commands needed.",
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
                        if (tmpl != null) viewModel.createAndroidProject(title, tmpl)
                        else viewModel.createProject(title)
                    },
                )
            },
            dismissButton = {
                TextButton(onClick = { showNewSessionDialog = false }) { Text("Cancel", color = ForgeGlass.Muted) }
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
            title = { Text("Workspace", fontSize = 18.sp, fontWeight = FontWeight.SemiBold) },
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

    if (showUsageSheet) {
        ForgeUsageSheet(
            state = state,
            viewModel = viewModel,
            agyReport = agyUsageReport,
            freeReport = freeUsageReport,
            sessionTokensUsed = sessionTokensUsed,
            sessionTurns = sessionTurns,
            switchingMode = switchingTokenMode,
            onRefreshQuota = { refreshLiveUsageNow() },
            onSwitchToGoogle = { switchToGoogleMode() },
            onSwitchToFreeLlm = { model -> switchToFreeLlmMode(model) },
            onToast = { toastText = it },
            onDismiss = { showUsageSheet = false },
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

    if (showFilesSheet && state.activeProject != null) {
        ForgeWorkspaceFilesSheet(
            project = state.activeProject!!,
            onToast = { toastText = it },
            onDismiss = { showFilesSheet = false },
        )
    }

    if (showSystemSheet) {
        ForgeSystemSheet(
            state = state,
            viewModel = viewModel,
            coreReady = runtime.coreReady,
            agyReady = runtime.agyReady,
            agyVersion = runtime.agyVersion,
            freeBytes = runtime.freeStorageBytes,
            onDismiss = { showSystemSheet = false },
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
            usingFreeLlm = usingFreeLlm,
            agyModels = liveAgyModels.ifEmpty { state.antigravityModels },
            freeModels = freeUsageReport.models,
            syncing = syncingModels,
            switchingMode = switchingTokenMode,
            onSync = {
                if (usingFreeLlm) refreshLiveUsageNow() else syncAgyModelsNow()
            },
            onPickAgyModel = {
                viewModel.setAntigravityModel(it)
                showModelSheet = false
            },
            onPickFreeModel = {
                switchToFreeLlmMode(it)
                showModelSheet = false
            },
            onPickAgyEffort = { viewModel.setAntigravityEffort(it) },
            onSwitchToGoogle = {
                switchToGoogleMode()
                showModelSheet = false
            },
            onSwitchToFreeLlm = {
                switchToFreeLlmMode(null)
                showModelSheet = false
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
                            AntigravityLogoMark(size = 26.dp)
                            Text("Antigravity", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp, color = ForgeGlass.Ink)
                        }
                        Text("v${BuildConfig.VERSION_NAME}", fontFamily = FontFamily.Monospace, fontSize = 10.sp, color = ForgeGlass.Subtle)
                    }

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
                            items(filteredSessions, key = { it.id }, contentType = { "session" }) { p ->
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
                                    ) { Icon(Icons.Default.MoreVert, "Options", tint = ForgeGlass.Subtle, modifier = Modifier.size(15.dp)) }
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = ForgeGlass.Hairline)

                    Text("Account & Tools", fontSize = 11.sp, fontWeight = FontWeight.Medium, color = ForgeGlass.Subtle, modifier = Modifier.padding(start = 4.dp))
                    SidebarStatusRow(
                        label = "Google & Quota",
                        status = when {
                            runtime.agyUpdateNeeded -> "Update"
                            !runtime.agyReady -> "Install"
                            agyUsageReport.health == AgyQuotaHealth.EXHAUSTED -> "Limit Hit"
                            agySignedIn -> if (!usingFreeLlm) "Active" else "Ready"
                            else -> "Sign in"
                        },
                        dotColor = when {
                            agyUsageReport.health == AgyQuotaHealth.EXHAUSTED -> ForgeGlass.Red
                            runtime.agyReady && agySignedIn -> ForgeGlass.Green
                            else -> ForgeGlass.Subtle
                        },
                        onClick = {
                            scope.launch { drawerState.close() }
                            showUsageSheet = true
                        },
                    )
                    SidebarStatusRow(
                        label = "FreeLLM Tokens",
                        status = when {
                            usingFreeLlm && gateway.running -> "Active"
                            gateway.running -> "1-Tap"
                            gateway.phase == FreeLlmApiPhase.INSTALLING -> "Installing"
                            gateway.installed -> "Ready"
                            else -> "Install"
                        },
                        dotColor = when {
                            gateway.running -> ForgeGlass.Green
                            gateway.phase == FreeLlmApiPhase.ERROR -> ForgeGlass.Red
                            else -> ForgeGlass.Subtle
                        },
                        onClick = {
                            scope.launch { drawerState.close() }
                            showUsageSheet = true
                        },
                    )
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
                                showSystemSheet = true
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
                // Translucent Frosted Top Bar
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
                            state.activeProject?.name ?: "Antigravity",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = (-0.2).sp,
                            color = ForgeGlass.Ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val sub = buildList<String> {
                            add(if (usingFreeLlm) "FreeLLM" else "Google")
                            if (sessionTokensUsed > 0L) add(ForgeUsageMonitor.formatTokenCount(sessionTokensUsed))
                            if (ghActive) add("GitHub")
                        }.joinToString(" · ")
                        Text(
                            sub,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 9.5.sp,
                            color = if (agyUsageReport.health == AgyQuotaHealth.EXHAUSTED && !usingFreeLlm) ForgeGlass.Red else ForgeGlass.Green,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    // Live Usage & One-Click Token Pill
                    Box(
                        modifier = Modifier
                            .glassPress { showUsageSheet = true }
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0x22FFFFFF))
                            .border(
                                0.7.dp,
                                if (agyUsageReport.health == AgyQuotaHealth.EXHAUSTED && !usingFreeLlm) ForgeGlass.Red else ForgeGlass.RimTop,
                                RoundedCornerShape(10.dp),
                            )
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(
                                Icons.Default.Bolt,
                                null,
                                tint = if (usingFreeLlm) ForgeGlass.Green else ForgeGlass.Ink,
                                modifier = Modifier.size(12.dp),
                            )
                            Text(
                                if (usingFreeLlm) "Free" else "Usage",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = ForgeGlass.Ink,
                            )
                        }
                    }

                    if (isAndroidProject || state.androidBuildRunning) {
                        Spacer(Modifier.width(5.dp))
                        Box(
                            modifier = Modifier
                                .glassPress { showBuildSheet = true }
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (state.androidBuildRunning) Color(0x3334D399) else Color(0x22FFFFFF))
                                .border(0.7.dp, if (state.androidBuildRunning) ForgeGlass.Green else ForgeGlass.RimTop, RoundedCornerShape(10.dp))
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (state.androidBuildRunning) {
                                    CircularProgressIndicator(Modifier.size(11.dp), strokeWidth = 1.6.dp, color = ForgeGlass.Green)
                                } else {
                                    Icon(Icons.Default.Android, null, tint = ForgeGlass.Ink, modifier = Modifier.size(13.dp))
                                }
                                Text("APK", fontFamily = FontFamily.Monospace, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = ForgeGlass.Ink)
                            }
                        }
                    }

                    Spacer(Modifier.width(5.dp))
                    // Model Selector Pill
                    Row(
                        modifier = Modifier
                            .glassPress { showModelSheet = true }
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0x1EFFFFFF))
                            .border(0.7.dp, ForgeGlass.RimTop, RoundedCornerShape(10.dp))
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            activeModelLabel.take(10),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            color = ForgeGlass.Ink,
                            maxLines = 1,
                        )
                        Icon(Icons.Default.KeyboardArrowDown, null, tint = ForgeGlass.Muted, modifier = Modifier.size(13.dp))
                    }
                }

                // Conversation Canvas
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
                                    .padding(top = 42.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(20.dp),
                            ) {
                                AntigravityLogoMark(size = 54.dp)
                                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        "Antigravity Studio",
                                        fontSize = 25.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        letterSpacing = (-0.6).sp,
                                        color = ForgeGlass.Ink,
                                    )
                                    Text(
                                        when {
                                            usingFreeLlm -> "Running on FreeLLMAPI tokens · tap pill to switch back"
                                            agySignedIn -> "Google account connected · one-click FreeLLM backup ready"
                                            else -> "Sign in with Google or switch to FreeLLM tokens"
                                        },
                                        fontSize = 12.5.sp,
                                        color = ForgeGlass.Muted,
                                    )
                                }

                                Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(9.dp), modifier = Modifier.fillMaxWidth()) {
                                        StarterGlassCard(
                                            title = if (usingFreeLlm) "Switch to Google" else "Use FreeLLM Tokens",
                                            subtitle = if (usingFreeLlm) "Antigravity OAuth" else "One-click switch",
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            if (usingFreeLlm) switchToGoogleMode()
                                            else switchToFreeLlmMode(null)
                                        }
                                        StarterGlassCard(
                                            title = "GitHub MCP",
                                            subtitle = if (ghActive) "Direct remote edit" else "Connect plugin",
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            if (ghActive) sendNow("Use the GitHub MCP tools to list my repositories and latest open PRs.")
                                            else showPluginsSheet = true
                                        }
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(9.dp), modifier = Modifier.fillMaxWidth()) {
                                        StarterGlassCard(
                                            title = "New Android app",
                                            subtitle = "Compose · 1-tap APK",
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            newSessionTemplate = AndroidTemplate.COMPOSE
                                            showNewSessionDialog = true
                                        }
                                        StarterGlassCard(
                                            title = "Build / Install APK",
                                            subtitle = if (androidToolsReady) "Native Gradle" else "Install SDK tools",
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            showBuildSheet = true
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

                // Instant One-Tap Quota Failover Banner
                AnimatedVisibility(visible = quotaBannerVisible && !usingFreeLlm) {
                    GlassPanel(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                        cornerRadius = 14.dp,
                        elevated = true,
                        accentRim = ForgeGlass.Amber,
                        contentPadding = 11.dp,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Google quota reached", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = ForgeGlass.Ink)
                                Text("Keep coding instantly with FreeLLMAPI tokens.", fontSize = 11.sp, color = ForgeGlass.Muted)
                            }
                            GlassActionPill(
                                label = if (switchingTokenMode) "…" else "Switch",
                                primary = true,
                                height = 34.dp,
                                enabled = !switchingTokenMode,
                                onClick = { switchToFreeLlmMode(null) },
                            )
                        }
                    }
                }

                // Inline Pending File Edits Bar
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
                        Text("${state.changes.size} local edits", fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = ForgeGlass.Ink)
                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            Text("Files", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = ForgeGlass.Ink, modifier = Modifier.clickable { showFilesSheet = true })
                            Text("Undo", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = ForgeGlass.Muted, modifier = Modifier.clickable { viewModel.undoLastChanges() })
                            Text("Keep", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = ForgeGlass.Ink, modifier = Modifier.clickable { viewModel.keepLastChanges() })
                        }
                    }
                }

                // Floating Frosted Glass Composer with One-Click Google ⇄ FreeLLM Toggle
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
                                        ghActive -> "Ask Antigravity or edit owner/repo via GitHub MCP…"
                                        isAndroidProject -> "Ask Antigravity to edit this Android app…"
                                        else -> "Ask Antigravity…"
                                    },
                                    fontSize = 15.sp,
                                    color = ForgeGlass.Subtle,
                                )
                            }
                            inner()
                        },
                    )

                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        // One-click Token Switch pill right inside the composer
                        GlassChip(
                            label = if (switchingTokenMode) "…" else if (usingFreeLlm) "FreeLLM" else "Google",
                            selected = usingFreeLlm,
                            dotColor = if (usingFreeLlm) ForgeGlass.Green else if (agySignedIn) ForgeGlass.Green else ForgeGlass.Amber,
                        ) {
                            if (usingFreeLlm) switchToGoogleMode()
                            else switchToFreeLlmMode(null)
                        }
                        Spacer(Modifier.width(6.dp))
                        GlassChip(
                            label = "GitHub",
                            selected = false,
                            dotColor = if (ghActive) ForgeGlass.Green else ForgeGlass.Subtle,
                        ) { showPluginsSheet = true }
                        Spacer(Modifier.width(6.dp))
                        if (!usingFreeLlm) {
                            val nextEffort = when (state.antigravityEffort) {
                                "low" -> "medium"
                                "medium" -> "high"
                                else -> "low"
                            }
                            GlassChip(label = state.antigravityEffort.ifBlank { "med" }, selected = false) {
                                viewModel.setAntigravityEffort(nextEffort)
                            }
                            Spacer(Modifier.width(4.dp))
                        }
                        if (state.activeProject != null) {
                            IconButton(onClick = { showFilesSheet = true }, modifier = Modifier.size(30.dp)) {
                                Icon(Icons.Default.Folder, "Files", tint = ForgeGlass.Muted, modifier = Modifier.size(16.dp))
                            }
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
        GlassPanel(cornerRadius = 16.dp, elevated = true, contentPadding = 13.dp) {
            SelectionContainer {
                Text(text = text, fontSize = 14.5.sp, lineHeight = 20.5.sp, color = ForgeGlass.Ink)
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
private fun ForgeSystemSheet(
    state: AppUiState,
    viewModel: MainViewModel,
    coreReady: Boolean,
    agyReady: Boolean,
    agyVersion: String,
    freeBytes: Long,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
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
                .heightIn(max = 640.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("System & Toolchains", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = ForgeGlass.Ink)
                IconButton(onClick = onDismiss, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Default.Close, "Close", tint = ForgeGlass.Muted, modifier = Modifier.size(18.dp))
                }
            }

            Text("Development Stacks", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = ForgeGlass.Muted)
            ForgeDevStacksPanel(
                state = state,
                onInstall = { stack -> viewModel.installDevStack(stack) },
                onRemove = { stack -> viewModel.removeDevStack(stack) },
            )

            Text("Runtime & Device", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = ForgeGlass.Muted)
            GlassPanel(elevated = true, contentPadding = 0.dp) {
                SystemInfoRow("Linux Core", if (coreReady) "Ready" else "Missing") {}
                HorizontalDivider(color = ForgeGlass.Hairline)
                SystemInfoRow("Antigravity CLI", if (agyReady) "v${agyVersion.ifBlank { "1.5.20" }}" else "Not installed") {}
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
            Spacer(Modifier.height(14.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ForgeModelSheet(
    state: AppUiState,
    usingFreeLlm: Boolean,
    agyModels: List<String>,
    freeModels: List<String>,
    syncing: Boolean,
    switchingMode: Boolean,
    onSync: () -> Unit,
    onPickAgyModel: (String) -> Unit,
    onPickFreeModel: (String) -> Unit,
    onPickAgyEffort: (String) -> Unit,
    onSwitchToGoogle: () -> Unit,
    onSwitchToFreeLlm: () -> Unit,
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
                Text("Models & Tokens", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = ForgeGlass.Ink)
                Text(
                    if (syncing) "Syncing…" else "Refresh",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.5.sp,
                    color = ForgeGlass.Ink,
                    modifier = Modifier.clickable(enabled = !syncing, onClick = onSync),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                GlassChip("Google Account", !usingFreeLlm, Modifier.weight(1f)) {
                    if (usingFreeLlm && !switchingMode) onSwitchToGoogle()
                }
                GlassChip("FreeLLM Tokens", usingFreeLlm, Modifier.weight(1f)) {
                    if (!usingFreeLlm && !switchingMode) onSwitchToFreeLlm()
                }
            }
            if (!usingFreeLlm) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("low", "medium", "high").forEach { eff ->
                        GlassChip(eff.replaceFirstChar { it.uppercase() }, state.antigravityEffort == eff) {
                            onPickAgyEffort(eff)
                        }
                    }
                }
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(agyModels, key = { it }) { id ->
                        val selected = state.antigravityModel == id
                        ModelOptionRow(id, selected) { onPickAgyModel(id) }
                    }
                }
            } else {
                val list = freeModels.ifEmpty {
                    listOf(
                        FreeLlmApiRuntimeConfig.DEFAULT_MODEL_ALIAS,
                        FreeLlmApiRuntimeConfig.DEFAULT_BACKGROUND_MODEL_ALIAS,
                    )
                }
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(list, key = { it }) { id ->
                        val selected = state.provider.model == id
                        ModelOptionRow(id, selected) { onPickFreeModel(id) }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun ModelOptionRow(id: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .glassPress(pressedScale = 0.98f, onClick = onClick)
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
