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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jarves.mh.BuildConfig
import com.jarves.mh.model.ActivityItem
import com.jarves.mh.model.AgentKind
import com.jarves.mh.model.AndroidTemplate
import com.jarves.mh.model.ChatAttachment
import com.jarves.mh.model.ChatMessage
import com.jarves.mh.model.DevStack
import com.jarves.mh.model.Project
import com.jarves.mh.model.ProjectChat
import com.jarves.mh.runtime.AgyLiveUsageReport
import com.jarves.mh.runtime.AgyQuotaHealth
import com.jarves.mh.runtime.AntigravityAuthStatus
import com.jarves.mh.runtime.ForgeAutoEnvironment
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
private data class PendingEnvPrompt(
    val prompt: String,
    val stack: DevStack,
    val label: String,
    val failedMessage: String? = null,
)

/**
 * Pure OLED black & white iOS Antigravity Studio shell (120Hz optimized):
 * - Seamless in-place FreeLLMAPI install/boot/auto-link (keeps current workspace & chat intact).
 * - Multi-chat switcher per project workspace (`ForgeChatsSheet`).
 * - iOS-level `ForgeComposerBar` with Photos, Camera, Files, Workspace Upload, & Follow-up Queue.
 * - Real live Antigravity `/usage` quota bars & automatic environment provisioning.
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
    var showChatsSheet by rememberSaveable { mutableStateOf(false) }
    var showSystemSheet by rememberSaveable { mutableStateOf(false) }
    var showShellSheet by rememberSaveable { mutableStateOf(false) }
    var showModelSheet by rememberSaveable { mutableStateOf(false) }
    var showWebPreview by rememberSaveable { mutableStateOf(false) }
    var showNewSessionDialog by rememberSaveable { mutableStateOf(false) }
    var newSessionName by rememberSaveable { mutableStateOf("") }
    var newSessionTemplate by rememberSaveable { mutableStateOf<AndroidTemplate?>(null) }
    var manageProject by remember { mutableStateOf<Project?>(null) }
    var renameText by remember { mutableStateOf("") }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var input by rememberSaveable { mutableStateOf("") }
    var toastText by remember { mutableStateOf<String?>(null) }
    var lastToastSeen by remember { mutableStateOf<String?>(null) }
    var liveAgyModels by remember { mutableStateOf<List<String>>(emptyList()) }
    var syncingModels by remember { mutableStateOf(false) }
    var switchingTokenMode by remember { mutableStateOf(false) }
    var pendingSwitchToFreeLlm by rememberSaveable { mutableStateOf(false) }
    var pendingFreeLlmModel by rememberSaveable { mutableStateOf<String?>(null) }
    var freeSwitchStage by remember { mutableStateOf<String?>(null) }
    var refreshingQuota by remember { mutableStateOf(false) }
    var localAndroidDetected by remember { mutableStateOf(false) }
    var webPreviewRoot by remember { mutableStateOf<File?>(null) }

    var agyUsageReport by remember { mutableStateOf(AgyLiveUsageReport()) }
    var freeUsageReport by remember { mutableStateOf(FreeLlmLiveUsageReport()) }
    var sessionTokensUsed by rememberSaveable { mutableLongStateOf(0L) }
    var sessionTurns by rememberSaveable { mutableIntStateOf(0) }
    var lastRecordedUsageTotal by remember { mutableLongStateOf(0L) }
    var quotaBannerVisible by remember { mutableStateOf(false) }
    var lastOpenedAuthUrl by rememberSaveable { mutableStateOf<String?>(null) }

    var pendingEnvPrompt by remember { mutableStateOf<PendingEnvPrompt?>(null) }
    var sawEnvInstalling by remember { mutableStateOf(false) }

    val termLines = remember { mutableStateListOf<ShellTermLine>() }
    val listState = rememberLazyListState()

    val anyBusy = install.phase == ForgeInstallPhase.DOWNLOADING ||
        install.phase == ForgeInstallPhase.EXTRACTING ||
        gateway.phase == FreeLlmApiPhase.INSTALLING ||
        gateway.phase == FreeLlmApiPhase.STARTING ||
        state.devStackInstalling != null ||
        state.androidBuildRunning ||
        switchingTokenMode ||
        pendingSwitchToFreeLlm ||
        state.isRunning

    val usingFreeLlm = state.agentKind != AgentKind.ANTIGRAVITY
    val agySignedIn = state.antigravityAuth.status == AntigravityAuthStatus.SIGNED_IN
    val ghActive = plugins.github.enabled
    val isAndroidProject = state.androidProjectDetected || localAndroidDetected
    val androidToolsReady = DevStack.ANDROID in state.installedDevStacks
    val activeChat = remember(state.projectChats, state.activeChatId) {
        state.projectChats.firstOrNull { it.id == state.activeChatId }
    }

    BackHandler(enabled = drawerState.isOpen) {
        scope.launch { drawerState.close() }
    }

    DisposableEffect(anyBusy) {
        view.keepScreenOn = anyBusy
        onDispose { view.keepScreenOn = false }
    }

    // Silent background inspect, health probe, and auto-link when FreeLLM is already selected
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            ForgeRuntimeManager.inspect(context)
            FreeLlmApiController.refresh(context)
            val healthy = FreeLlmApiController.checkAndSyncHealth(context)
            ForgeMcpPluginManager.syncToRuntimes(context)
            if (healthy && !FreeLlmApiController.isAutoConnected(context) &&
                state.agentKind != AgentKind.ANTIGRAVITY
            ) {
                FreeLlmApiController.autoConnectAgent(context)
            }
        }
        freeUsageReport = ForgeUsageMonitor.probeFreeLlmUsage(context)
    }

    LaunchedEffect(state.antigravityAuth.authorizationUrl) {
        val url = state.antigravityAuth.authorizationUrl ?: return@LaunchedEffect
        if (url != lastOpenedAuthUrl) {
            lastOpenedAuthUrl = url
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        }
    }

    LaunchedEffect(state.projects.size, state.activeProject?.id) {
        if (state.activeProject == null && state.projects.isNotEmpty()) {
            viewModel.openProject(state.projects.maxByOrNull { it.updatedAtMillis } ?: state.projects.first())
        }
    }

    // Zero-subprocess Android & Web/PWA workspace detection
    LaunchedEffect(state.activeProject?.id, state.activeProject?.rootPath, state.changes.size, state.isRunning) {
        val project = state.activeProject
        if (project == null) {
            localAndroidDetected = false
            webPreviewRoot = null
        } else {
            val (android, webRoot) = withContext(Dispatchers.IO) {
                val root = ForgeWorkspaceIntel.resolveProjectRoot(context.filesDir, project.id, project.rootPath)
                (findAndroidProjectRoot(root) != null) to ForgeAutoEnvironment.findWebPreviewRoot(root)
            }
            localAndroidDetected = android
            webPreviewRoot = webRoot
        }
    }

    // Track real token usage & detect quota limits
    LaunchedEffect(state.lastTaskUsage, state.isRunning) {
        val last = state.lastTaskUsage
        if (!state.isRunning && last != null && last.totalTokens > 0L && last.totalTokens != lastRecordedUsageTotal) {
            lastRecordedUsageTotal = last.totalTokens
            sessionTokensUsed += last.totalTokens
            sessionTurns += 1
        }
    }

    // Watch auto-provisioned DevStack install and auto-dispatch queued prompt once ready
    LaunchedEffect(state.devStackInstalling, state.installedDevStacks, state.devStackMessage) {
        val pending = pendingEnvPrompt ?: return@LaunchedEffect
        if (state.devStackInstalling == pending.stack) {
            sawEnvInstalling = true
        } else if (sawEnvInstalling && state.devStackInstalling == null) {
            sawEnvInstalling = false
            if (pending.stack in state.installedDevStacks) {
                val toSend = pending.prompt
                pendingEnvPrompt = null
                toastText = "${pending.label} ready"
                viewModel.sendPrompt(toSend)
            } else {
                pendingEnvPrompt = pending.copy(
                    failedMessage = state.devStackMessage?.take(90) ?: "${pending.label} install failed",
                )
            }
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
            delay(2_200L)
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
        if (refreshingQuota) return
        refreshingQuota = true
        scope.launch {
            try {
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
            } finally {
                refreshingQuota = false
            }
        }
    }

    LaunchedEffect(state.antigravityAuth.status, runtime.agyReady) {
        if (runtime.agyReady && agySignedIn) {
            if (liveAgyModels.isEmpty()) syncAgyModelsNow()
            if (agyUsageReport.checkedAtMillis == 0L) refreshLiveUsageNow()
        }
    }

    suspend fun completeFreeLlmLinkAndSwitch(modelOverride: String?) {
        freeSwitchStage = "Linking unified key…"
        val liveFree = ForgeUsageMonitor.probeFreeLlmUsage(context)
        freeUsageReport = liveFree
        val chosenModel = modelOverride?.trim()?.takeIf(String::isNotEmpty)
            ?: FreeLlmApiRuntimeConfig.preferredModelAlias(liveFree.models)

        val (connectRes, rawKey) = withContext(Dispatchers.IO) {
            FreeLlmApiController.awaitUnifiedApiKey(context, attempts = 12, delayMs = 250L)
            val res = FreeLlmApiController.autoConnectAgent(context, modelOverride = chosenModel)
            val key = FreeLlmApiController.readUnifiedApiKey(context)
            ForgeMcpPluginManager.syncToRuntimes(context)
            res to key
        }
        when (connectRes) {
            is FreeLlmApiConnectResult.Connected -> {
                viewModel.selectAgent(AgentKind.CLAUDE_CODE)
                if (!rawKey.isNullOrBlank()) viewModel.finishOnboarding(connectRes.profile, rawKey)
                toastText = "FreeLLM · ${connectRes.profile.model}"
            }
            is FreeLlmApiConnectResult.MissingKey -> {
                showUsageSheet = true
                toastText = "Open FreeLLM Keys once"
            }
            is FreeLlmApiConnectResult.Failed -> {
                toastText = connectRes.reason.take(64)
            }
        }
        pendingSwitchToFreeLlm = false
        pendingFreeLlmModel = null
        freeSwitchStage = null
    }

    // Automatically finish switching into FreeLLM the instant install+boot hits RUNNING
    LaunchedEffect(gateway.phase, pendingSwitchToFreeLlm) {
        if (pendingSwitchToFreeLlm && gateway.phase == FreeLlmApiPhase.RUNNING && !switchingTokenMode) {
            switchingTokenMode = true
            try {
                completeFreeLlmLinkAndSwitch(pendingFreeLlmModel)
            } finally {
                switchingTokenMode = false
            }
        }
    }

    fun switchToGoogleMode() {
        if (state.isRunning) {
            toastText = "Stop task first"
            return
        }
        pendingSwitchToFreeLlm = false
        pendingFreeLlmModel = null
        freeSwitchStage = null
        quotaBannerVisible = false
        viewModel.selectAgent(AgentKind.ANTIGRAVITY)
        scope.launch { withContext(Dispatchers.IO) { ForgeMcpPluginManager.syncToRuntimes(context) } }
        if (!runtime.agyReady || !agySignedIn) {
            showUsageSheet = true
        } else {
            toastText = "Google active"
        }
    }

    // Seamless in-place switch: installs runner + gateway + boots + links without leaving the chat
    fun switchToFreeLlmMode(modelOverride: String? = null) {
        if (switchingTokenMode) return
        if (state.isRunning) {
            toastText = "Stop task first"
            return
        }
        switchingTokenMode = true
        quotaBannerVisible = false
        pendingFreeLlmModel = modelOverride
        pendingSwitchToFreeLlm = true
        freeSwitchStage = "Preparing FreeLLM…"
        scope.launch {
            try {
                val rtStatus = withContext(Dispatchers.IO) { ForgeRuntimeManager.inspect(context) }
                if (!rtStatus.claudeReady) {
                    freeSwitchStage = "Installing FreeLLM runner…"
                    val installRes = ForgeRuntimeManager.installSingleAgent(context, AgentKind.CLAUDE_CODE)
                    if (installRes.isFailure) {
                        pendingSwitchToFreeLlm = false
                        freeSwitchStage = null
                        toastText = installRes.exceptionOrNull()?.message?.take(64) ?: "Runner setup failed"
                        return@launch
                    }
                    viewModel.retryStartup()
                }
                if (!FreeLlmApiController.isInstalled(context)) {
                    freeSwitchStage = "Installing FreeLLMAPI…"
                    FreeLlmApiService.install(context, autoStart = true)
                    // Keep pendingSwitchToFreeLlm = true so LaunchedEffect auto-links once RUNNING!
                    return@launch
                }
                if (!withContext(Dispatchers.IO) { FreeLlmApiController.checkAndSyncHealth(context) }) {
                    freeSwitchStage = "Starting FreeLLMAPI…"
                    FreeLlmApiService.start(context)
                    return@launch
                }
                completeFreeLlmLinkAndSwitch(modelOverride)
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

    LaunchedEffect(state.messages.size, state.messages.lastOrNull()?.text?.length) {
        if (state.messages.isNotEmpty() && shouldAutoScroll) {
            listState.scrollToItem(state.messages.lastIndex)
        }
    }

    fun ensureActiveProject() {
        if (state.activeProject == null) {
            viewModel.createQuickProject()
        }
    }

    fun sendNow(raw: String) {
        val text = raw.trim()
        if (text.isEmpty() && state.pendingAttachments.isEmpty()) return
        input = ""
        ensureActiveProject()
        if (state.isRunning || state.androidBuildRunning) {
            viewModel.sendPrompt(text)
            return
        }
        val project = state.activeProject
        val rootDir = project?.let {
            ForgeWorkspaceIntel.resolveProjectRoot(context.filesDir, it.id, it.rootPath)
        }
        if (text.isNotEmpty()) {
            val envPlan = ForgeAutoEnvironment.detectPromptRequirements(text, rootDir)
            val missingStack = envPlan.requiredStack?.takeIf { it !in state.installedDevStacks }
            if (missingStack != null && state.devStackInstalling == null) {
                pendingEnvPrompt = PendingEnvPrompt(
                    prompt = text,
                    stack = missingStack,
                    label = envPlan.label ?: missingStack.label,
                )
                sawEnvInstalling = false
                viewModel.installDevStack(missingStack)
                return
            }
        }
        viewModel.sendPrompt(text)
    }

    val activeModelLabel = if (usingFreeLlm) {
        state.provider.model.ifBlank { "FreeLLM" }
    } else {
        state.antigravityModel.ifBlank { "AGY" }
    }

    val quotaChipLabel = when {
        usingFreeLlm -> "Free"
        agyUsageReport.buckets.isNotEmpty() -> "${agyUsageReport.buckets.minOf { it.remainingPercent }}%"
        agyUsageReport.health == AgyQuotaHealth.EXHAUSTED -> "Limit"
        else -> "Quota"
    }

    if (showNewSessionDialog) {
        AlertDialog(
            onDismissRequest = { showNewSessionDialog = false },
            containerColor = ForgeGlass.SheetBg,
            titleContentColor = Color.White,
            textContentColor = ForgeGlass.Muted,
            shape = RoundedCornerShape(24.dp),
            title = { Text("New Project", fontSize = 19.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = newSessionName,
                        onValueChange = { newSessionName = it },
                        singleLine = true,
                        placeholder = { Text("Name") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlassChip("Android", newSessionTemplate == AndroidTemplate.COMPOSE) { newSessionTemplate = AndroidTemplate.COMPOSE }
                        GlassChip("XML", newSessionTemplate == AndroidTemplate.XML) { newSessionTemplate = AndroidTemplate.XML }
                        GlassChip("Empty", newSessionTemplate == null) { newSessionTemplate = null }
                    }
                }
            },
            confirmButton = {
                GlassActionPill(
                    label = "Create",
                    primary = true,
                    height = 40.dp,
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
            containerColor = ForgeGlass.SheetBg,
            titleContentColor = Color.White,
            textContentColor = ForgeGlass.Muted,
            shape = RoundedCornerShape(24.dp),
            title = { Text("Workspace", fontSize = 19.sp, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                )
            },
            confirmButton = {
                GlassActionPill("Save", true, height = 40.dp, enabled = renameText.isNotBlank()) {
                    viewModel.renameProject(target.id, renameText.trim())
                    manageProject = null
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    viewModel.deleteProject(target.id)
                    manageProject = null
                }) { Text("Delete", color = ForgeGlass.Muted) }
            },
        )
    }

    if (showChatsSheet && state.activeProject != null) {
        ForgeChatsSheet(
            projectName = state.activeProject!!.name,
            chats = state.projectChats,
            activeChatId = state.activeChatId,
            switchingEnabled = !state.isRunning,
            onCreateChat = {
                viewModel.createChat()
                showChatsSheet = false
            },
            onSwitchChat = { chatId ->
                viewModel.switchChat(chatId)
                showChatsSheet = false
            },
            onDismiss = { showChatsSheet = false },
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
            switchingMode = switchingTokenMode || pendingSwitchToFreeLlm,
            refreshingQuota = refreshingQuota,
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

    if (showWebPreview && webPreviewRoot != null) {
        ForgeWebPreviewSheet(
            title = state.activeProject?.name ?: "Preview",
            rootDir = webPreviewRoot!!,
            onDismiss = { showWebPreview = false },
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
                    val out = withContext(Dispatchers.IO) { runGuestShell(context, cmd) }
                    termLines.add(out)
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
            switchingMode = switchingTokenMode || pendingSwitchToFreeLlm,
            onSync = { if (usingFreeLlm) refreshLiveUsageNow() else syncAgyModelsNow() },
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
        scrimColor = Color(0xBB000000),
        drawerContent = {
            ModalDrawerSheet(
                modifier = Modifier.width(292.dp).fillMaxHeight(),
                drawerContainerColor = ForgeGlass.DrawerBg,
                drawerContentColor = Color.White,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            AntigravityLogoMark(size = 26.dp)
                            Text("Antigravity", fontSize = 18.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp, color = Color.White)
                        }
                        Text("v${BuildConfig.VERSION_NAME}", fontFamily = FontFamily.Monospace, fontSize = 10.sp, color = ForgeGlass.Subtle)
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlassActionPill(
                            label = "New chat",
                            primary = true,
                            modifier = Modifier.weight(1f),
                            height = 40.dp,
                            leading = { Icon(Icons.Default.Add, null, tint = Color.Black, modifier = Modifier.size(16.dp)) },
                            onClick = {
                                scope.launch { drawerState.close() }
                                if (state.activeProject != null && !state.isRunning) viewModel.createChat()
                                else viewModel.createQuickProject()
                            },
                        )
                        GlassActionPill(
                            label = "App",
                            primary = false,
                            height = 40.dp,
                            leading = { Icon(Icons.Default.Android, null, tint = Color.White, modifier = Modifier.size(15.dp)) },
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
                            .clip(CircleShape)
                            .background(ForgeGlass.GlassHigh)
                            .border(0.6.dp, ForgeGlass.Hairline, CircleShape)
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Default.Search, null, tint = ForgeGlass.Subtle, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(8.dp))
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            singleLine = true,
                            textStyle = TextStyle(color = Color.White, fontSize = 13.sp),
                            cursorBrush = SolidColor(Color.White),
                            modifier = Modifier.weight(1f),
                            decorationBox = { inner ->
                                if (searchQuery.isEmpty()) Text("Search", fontSize = 13.sp, color = ForgeGlass.Subtle)
                                inner()
                            },
                        )
                    }

                    val filteredSessions = remember(state.projects, searchQuery) {
                        val q = searchQuery.trim()
                        state.projects
                            .sortedByDescending { it.updatedAtMillis }
                            .filter { q.isEmpty() || it.name.contains(q, ignoreCase = true) }
                    }

                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        if (filteredSessions.isEmpty()) {
                            item {
                                Text(
                                    "No workspaces",
                                    fontSize = 12.5.sp,
                                    color = ForgeGlass.Subtle,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp),
                                )
                            }
                        } else {
                            items(filteredSessions, key = { it.id }, contentType = { "session" }) { p ->
                                val active = state.activeProject?.id == p.id
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (active) ForgeGlass.GlassHigh else Color.Transparent)
                                        .clickable {
                                            viewModel.openProject(p)
                                            scope.launch { drawerState.close() }
                                        }
                                        .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        p.name,
                                        fontSize = 14.sp,
                                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (active) Color.White else ForgeGlass.Muted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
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

                    if (state.activeProject != null) {
                        SidebarRow("Project Chats", "${state.projectChats.size}") {
                            scope.launch { drawerState.close() }
                            showChatsSheet = true
                        }
                    }
                    SidebarRow("Account & Quota", quotaChipLabel) {
                        scope.launch { drawerState.close() }
                        showUsageSheet = true
                    }
                    SidebarRow("GitHub MCP", if (ghActive) plugins.github.login?.let { "@$it" } ?: "Live" else "Connect") {
                        scope.launch { drawerState.close() }
                        showPluginsSheet = true
                    }
                    SidebarRow("APK Builder", if (androidToolsReady) "Ready" else "Setup") {
                        scope.launch { drawerState.close() }
                        showBuildSheet = true
                    }
                    SidebarRow(
                        "FreeLLMAPI",
                        when {
                            gateway.phase == FreeLlmApiPhase.INSTALLING && gateway.progress in 0f..1f ->
                                "${(gateway.progress * 100f).toInt()}%"
                            gateway.running -> "Live"
                            gateway.installed -> "Ready"
                            else -> "Install"
                        },
                    ) {
                        scope.launch { drawerState.close() }
                        showUsageSheet = true
                    }

                    HorizontalDivider(color = ForgeGlass.Hairline)

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlassActionPill(
                            label = "Shell",
                            primary = false,
                            modifier = Modifier.weight(1f),
                            height = 38.dp,
                            leading = { Icon(Icons.Default.Terminal, null, tint = Color.White, modifier = Modifier.size(14.dp)) },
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
                            leading = { Icon(Icons.Default.Settings, null, tint = Color.White, modifier = Modifier.size(14.dp)) },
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
                // Minimal Pure B&W Top Bar (tap title to switch/create project chats)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = { scope.launch { drawerState.open() } }, modifier = Modifier.size(38.dp)) {
                        Icon(Icons.Default.Menu, "Menu", tint = Color.White, modifier = Modifier.size(21.dp))
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(enabled = state.activeProject != null) { showChatsSheet = true }
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                state.activeProject?.name ?: "Antigravity",
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = (-0.2).sp,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (state.activeProject != null) {
                                Icon(Icons.Default.KeyboardArrowDown, "Chats", tint = ForgeGlass.Muted, modifier = Modifier.size(15.dp))
                            }
                        }
                        if (state.activeProject != null && activeChat != null) {
                            Text(
                                if (state.projectChats.size > 1) "${activeChat.title} · ${state.projectChats.size} chats" else activeChat.title,
                                fontSize = 10.5.sp,
                                color = ForgeGlass.Muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    // Live Quota Pill
                    val quotaExhausted = agyUsageReport.health == AgyQuotaHealth.EXHAUSTED && !usingFreeLlm
                    Box(
                        modifier = Modifier
                            .glassPress { showUsageSheet = true }
                            .clip(CircleShape)
                            .background(if (quotaExhausted) Color.White else ForgeGlass.GlassHigh)
                            .border(0.7.dp, ForgeGlass.Hairline, CircleShape)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(
                                Icons.Default.Bolt,
                                null,
                                tint = if (quotaExhausted) Color.Black else Color.White,
                                modifier = Modifier.size(12.dp),
                            )
                            Text(
                                quotaChipLabel,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (quotaExhausted) Color.Black else Color.White,
                            )
                        }
                    }

                    if (webPreviewRoot != null) {
                        Spacer(Modifier.width(5.dp))
                        Box(
                            modifier = Modifier
                                .glassPress { showWebPreview = true }
                                .clip(CircleShape)
                                .background(Color.White)
                                .padding(horizontal = 9.dp, vertical = 6.dp),
                        ) {
                            Icon(Icons.Default.PlayArrow, "Preview", tint = Color.Black, modifier = Modifier.size(13.dp))
                        }
                    } else if (isAndroidProject || state.androidBuildRunning) {
                        Spacer(Modifier.width(5.dp))
                        Box(
                            modifier = Modifier
                                .glassPress { showBuildSheet = true }
                                .clip(CircleShape)
                                .background(if (state.androidBuildRunning) Color.White else ForgeGlass.GlassHigh)
                                .border(0.7.dp, ForgeGlass.Hairline, CircleShape)
                                .padding(horizontal = 9.dp, vertical = 6.dp),
                        ) {
                            if (state.androidBuildRunning) {
                                CircularProgressIndicator(Modifier.size(12.dp), strokeWidth = 1.6.dp, color = Color.Black)
                            } else {
                                Text("APK", fontFamily = FontFamily.Monospace, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                            }
                        }
                    }

                    Spacer(Modifier.width(5.dp))
                    Row(
                        modifier = Modifier
                            .glassPress { showModelSheet = true }
                            .clip(CircleShape)
                            .background(ForgeGlass.GlassHigh)
                            .border(0.7.dp, ForgeGlass.Hairline, CircleShape)
                            .padding(horizontal = 9.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            activeModelLabel.take(9),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color.White,
                            maxLines = 1,
                        )
                        Icon(Icons.Default.KeyboardArrowDown, null, tint = ForgeGlass.Muted, modifier = Modifier.size(14.dp))
                    }
                }

                // Conversation Canvas
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (state.messages.isEmpty() && !state.isRunning) {
                        item {
                            Column(
                                modifier = Modifier
                                    .fillParentMaxWidth()
                                    .padding(top = 72.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(18.dp),
                            ) {
                                AntigravityLogoMark(size = 56.dp)
                                Text(
                                    "Antigravity",
                                    fontSize = 28.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = (-0.7).sp,
                                    color = Color.White,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    GlassChip(if (usingFreeLlm) "Google" else "FreeLLM", false) {
                                        if (usingFreeLlm) switchToGoogleMode() else switchToFreeLlmMode(null)
                                    }
                                    GlassChip("New App", false) {
                                        newSessionTemplate = AndroidTemplate.COMPOSE
                                        showNewSessionDialog = true
                                    }
                                    GlassChip("GitHub", ghActive) { showPluginsSheet = true }
                                }
                            }
                        }
                    }

                    items(state.messages, key = { it.id }) { msg ->
                        MinimalMessageRow(msg) { attachment ->
                            viewModel.openChatAttachment(attachment)
                        }
                    }

                    if (state.isRunning) {
                        item {
                            MinimalActivityCard(state.liveProcess)
                        }
                    }
                }

                // Inline In-Place FreeLLMAPI Setup / Auto-Link Banner (never kicks user out of chat!)
                val showFreeLlmBanner = pendingSwitchToFreeLlm ||
                    gateway.phase == FreeLlmApiPhase.INSTALLING ||
                    gateway.phase == FreeLlmApiPhase.STARTING
                AnimatedVisibility(visible = showFreeLlmBanner) {
                    val isErr = gateway.phase == FreeLlmApiPhase.ERROR
                    val pct = gateway.progress
                    GlassPanel(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                        cornerRadius = 18.dp,
                        elevated = true,
                        accentRim = Color.White,
                        contentPadding = 12.dp,
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    when {
                                        isErr -> "FreeLLM setup failed"
                                        gateway.phase == FreeLlmApiPhase.INSTALLING -> gateway.message
                                        gateway.phase == FreeLlmApiPhase.STARTING -> "Starting FreeLLMAPI…"
                                        else -> freeSwitchStage ?: "Preparing FreeLLM…"
                                    },
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                if (!isErr && pct in 0f..1f) {
                                    Text(
                                        "${(pct * 100f).toInt()}%",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color.White,
                                    )
                                }
                                Text(
                                    "Logs",
                                    fontSize = 11.5.sp,
                                    color = ForgeGlass.Muted,
                                    modifier = Modifier.clickable { showUsageSheet = true },
                                )
                                if (isErr) {
                                    GlassChip("Retry", true) { switchToFreeLlmMode(pendingFreeLlmModel) }
                                } else {
                                    Text(
                                        "Cancel",
                                        fontSize = 11.5.sp,
                                        color = ForgeGlass.Muted,
                                        modifier = Modifier.clickable {
                                            pendingSwitchToFreeLlm = false
                                            pendingFreeLlmModel = null
                                            freeSwitchStage = null
                                            FreeLlmApiService.stop(context)
                                        },
                                    )
                                }
                            }
                            if (!isErr) {
                                if (pct in 0f..1f) {
                                    LinearProgressIndicator(
                                        progress = { pct.coerceIn(0f, 1f) },
                                        modifier = Modifier.fillMaxWidth().height(3.dp).clip(CircleShape),
                                        color = Color.White,
                                        trackColor = Color(0xFF2C2C2E),
                                    )
                                } else {
                                    LinearProgressIndicator(
                                        modifier = Modifier.fillMaxWidth().height(3.dp).clip(CircleShape),
                                        color = Color.White,
                                        trackColor = Color(0xFF2C2C2E),
                                    )
                                }
                            }
                        }
                    }
                }

                // Automatic Environment Setup Banner
                AnimatedVisibility(visible = pendingEnvPrompt != null) {
                    val pending = pendingEnvPrompt
                    if (pending != null) {
                        GlassPanel(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                            cornerRadius = 18.dp,
                            elevated = true,
                            accentRim = Color.White,
                            contentPadding = 12.dp,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        if (pending.failedMessage != null) "${pending.label} failed" else "Installing ${pending.label}",
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color.White,
                                    )
                                    if (pending.failedMessage != null) {
                                        Text(pending.failedMessage, fontSize = 11.sp, color = ForgeGlass.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    } else {
                                        LinearProgressIndicator(
                                            progress = { state.devStackProgress.coerceIn(0f, 1f) },
                                            modifier = Modifier.fillMaxWidth().height(3.dp).clip(CircleShape),
                                            color = Color.White,
                                            trackColor = Color(0xFF2C2C2E),
                                        )
                                    }
                                }
                                if (pending.failedMessage != null) {
                                    GlassChip("Send", false) {
                                        val txt = pending.prompt
                                        pendingEnvPrompt = null
                                        viewModel.sendPrompt(txt)
                                    }
                                    GlassChip("Retry", true) {
                                        pendingEnvPrompt = pending.copy(failedMessage = null)
                                        sawEnvInstalling = false
                                        viewModel.installDevStack(pending.stack)
                                    }
                                } else {
                                    Text(
                                        "${(state.devStackProgress * 100f).toInt()}%",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color.White,
                                    )
                                }
                            }
                        }
                    }
                }

                // Instant Quota Failover Banner
                AnimatedVisibility(visible = quotaBannerVisible && !usingFreeLlm && !pendingSwitchToFreeLlm) {
                    GlassPanel(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                        cornerRadius = 18.dp,
                        elevated = true,
                        accentRim = Color.White,
                        contentPadding = 12.dp,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Google limit reached", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = Color.White, modifier = Modifier.weight(1f))
                            GlassActionPill(
                                label = if (switchingTokenMode) "…" else "Use FreeLLM",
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
                            .clip(CircleShape)
                            .background(ForgeGlass.GlassHigh)
                            .border(0.7.dp, ForgeGlass.Hairline, CircleShape)
                            .padding(horizontal = 14.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("${state.changes.size} edited", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Color.White)
                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            Text("Files", fontSize = 12.sp, color = Color.White, modifier = Modifier.clickable { showFilesSheet = true })
                            Text("Undo", fontSize = 12.sp, color = ForgeGlass.Muted, modifier = Modifier.clickable { viewModel.undoLastChanges() })
                            Text("Keep", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.White, modifier = Modifier.clickable { viewModel.keepLastChanges() })
                        }
                    }
                }

                // iOS-level Frosted Composer with Attach Sheet, Pending Files, Follow-up Queue & Accessory Bar
                ForgeComposerBar(
                    input = input,
                    onInputChange = { input = it },
                    isRunning = state.isRunning,
                    androidBuildRunning = state.androidBuildRunning,
                    usingFreeLlm = usingFreeLlm,
                    switchingMode = switchingTokenMode || pendingSwitchToFreeLlm,
                    agyEffort = state.antigravityEffort,
                    hasActiveProject = state.activeProject != null,
                    githubActive = ghActive,
                    isAndroidProject = isAndroidProject,
                    hasWebPreview = webPreviewRoot != null,
                    pendingAttachments = state.pendingAttachments,
                    queuedFollowUps = state.queuedFollowUps,
                    onEnsureActiveProject = { ensureActiveProject() },
                    onSend = { sendNow(it) },
                    onStop = { viewModel.stopTask() },
                    onAddChatAttachments = { uris ->
                        ensureActiveProject()
                        viewModel.addChatAttachments(uris)
                    },
                    onUploadToWorkspace = { uris ->
                        ensureActiveProject()
                        viewModel.uploadToWorkspace("", uris)
                    },
                    onRemoveAttachment = { viewModel.removePendingAttachment(it) },
                    onOpenAttachment = { viewModel.openChatAttachment(it) },
                    onSteerFollowUp = { viewModel.steerQueuedFollowUp(it) },
                    onRemoveFollowUp = { viewModel.removeQueuedFollowUp(it) },
                    onToggleTokenMode = {
                        if (usingFreeLlm) switchToGoogleMode() else switchToFreeLlmMode(null)
                    },
                    onCycleEffort = {
                        val nextEffort = when (state.antigravityEffort) {
                            "low" -> "medium"
                            "medium" -> "high"
                            else -> "low"
                        }
                        viewModel.setAntigravityEffort(nextEffort)
                    },
                    onOpenFiles = { showFilesSheet = true },
                    onOpenGitHub = { showPluginsSheet = true },
                    onOpenShell = { showShellSheet = true },
                    onOpenChats = { showChatsSheet = true },
                    onNewChat = { viewModel.createChat() },
                    onOpenPreview = { showWebPreview = true },
                    onOpenBuild = { showBuildSheet = true },
                    onToast = { toastText = it },
                )
            }

            AnimatedVisibility(
                visible = !toastText.isNullOrBlank(),
                modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 60.dp, start = 20.dp, end = 20.dp),
            ) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.White)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    Text(
                        toastText.orEmpty(),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.Black,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun MinimalMessageRow(
    msg: ChatMessage,
    onOpenAttachment: (ChatAttachment) -> Unit,
) {
    val text = msg.text.trim()
    if (text.isEmpty() && msg.attachments.isEmpty()) return
    if (msg.fromUser) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            if (text.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.86f)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color.White)
                        .padding(horizontal = 15.dp, vertical = 11.dp),
                ) {
                    SelectionContainer {
                        Text(text = text, fontSize = 14.5.sp, lineHeight = 20.sp, color = Color.Black)
                    }
                }
            }
            if (msg.attachments.isNotEmpty()) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    msg.attachments.forEach { attachment ->
                        ForgeAttachmentChip(
                            attachment = attachment,
                            onOpen = { onOpenAttachment(attachment) },
                            onRemove = null,
                        )
                    }
                }
            }
        }
    } else {
        SelectionContainer {
            Text(
                text = text,
                fontSize = 14.5.sp,
                lineHeight = 21.5.sp,
                color = Color(0xFFF2F2F7),
                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ForgeChatsSheet(
    projectName: String,
    chats: List<ProjectChat>,
    activeChatId: String?,
    switchingEnabled: Boolean,
    onCreateChat: () -> Unit,
    onSwitchChat: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = ForgeGlass.SheetBg,
        contentColor = Color.White,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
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
                Column(modifier = Modifier.weight(1f)) {
                    Text("Chats", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    Text(projectName, fontSize = 12.sp, color = ForgeGlass.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Default.Close, "Close", tint = ForgeGlass.Muted, modifier = Modifier.size(18.dp))
                }
            }
            GlassActionPill(
                label = "New Chat",
                primary = true,
                modifier = Modifier.fillMaxWidth(),
                height = 44.dp,
                enabled = switchingEnabled,
                leading = { Icon(Icons.Default.Add, null, tint = Color.Black, modifier = Modifier.size(17.dp)) },
                onClick = onCreateChat,
            )
            if (!switchingEnabled) {
                Text("Stop the running task before switching threads.", fontSize = 11.5.sp, color = ForgeGlass.Muted)
            }
            LazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(chats.sortedByDescending { it.updatedAtMillis }, key = { it.id }) { chat ->
                    val active = chat.id == activeChatId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .glassPress(enabled = switchingEnabled || active, pressedScale = 0.985f) {
                                if (!active) onSwitchChat(chat.id) else onDismiss()
                            }
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (active) Color.White else ForgeGlass.GlassHigh)
                            .border(0.7.dp, if (active) Color.White else ForgeGlass.Hairline, RoundedCornerShape(14.dp))
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            chat.title,
                            fontSize = 14.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (active) Color.Black else Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (active) {
                            Icon(Icons.Default.Check, null, tint = Color.Black, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
        }
    }
}

@Composable
private fun MinimalActivityCard(items: List<ActivityItem>) {
    var expanded by remember { mutableStateOf(false) }
    val latest = items.lastOrNull()
    GlassPanel(
        elevated = false,
        cornerRadius = 16.dp,
        contentPadding = 12.dp,
        onClick = { expanded = !expanded },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 1.8.dp, color = Color.White)
            Text(
                latest?.let { "${it.title} · ${it.detail.take(44)}" } ?: "Thinking…",
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Icon(
                if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                null,
                tint = ForgeGlass.Muted,
                modifier = Modifier.size(16.dp),
            )
        }
        AnimatedVisibility(visible = expanded && items.isNotEmpty()) {
            Column(modifier = Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                items.takeLast(6).forEach { act ->
                    Text(
                        "${act.title}: ${act.detail.take(70)}",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        color = ForgeGlass.Muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun SidebarRow(label: String, status: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Color.White)
        Text(status, fontSize = 11.5.sp, color = ForgeGlass.Muted)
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
        contentColor = Color.White,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 640.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("System", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color.White)
                IconButton(onClick = onDismiss, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Default.Close, "Close", tint = ForgeGlass.Muted, modifier = Modifier.size(18.dp))
                }
            }

            ForgeDevStacksPanel(
                state = state,
                onInstall = { stack -> viewModel.installDevStack(stack) },
                onRemove = { stack -> viewModel.removeDevStack(stack) },
            )

            GlassPanel(elevated = true, contentPadding = 0.dp) {
                SysRow("Linux Core", if (coreReady) "Ready" else "Missing") {}
                HorizontalDivider(color = ForgeGlass.Hairline)
                SysRow("Antigravity CLI", if (agyReady) "v${agyVersion.ifBlank { "1.5.20" }}" else "Missing") {}
                HorizontalDivider(color = ForgeGlass.Hairline)
                SysRow("Storage", "${ForgeWorkspaceIntel.formatBytes(freeBytes)} free") {}
                HorizontalDivider(color = ForgeGlass.Hairline)
                SysRow("Developer Options", "Open") {
                    runCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) }
                        .onFailure { context.startActivity(Intent(Settings.ACTION_SETTINGS)) }
                }
                HorizontalDivider(color = ForgeGlass.Hairline)
                SysRow("Version", "v${BuildConfig.VERSION_NAME}") {
                    viewModel.checkForAppUpdate(force = true)
                }
            }
            Spacer(Modifier.height(14.dp))
        }
    }
}

@Composable
private fun SysRow(label: String, value: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, fontSize = 14.5.sp, fontWeight = FontWeight.Medium, color = Color.White)
        Text(value, fontSize = 13.sp, color = ForgeGlass.Muted)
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
        contentColor = Color.White,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Models", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Text(
                    if (syncing) "Syncing…" else "Refresh",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White,
                    modifier = Modifier.clickable(enabled = !syncing, onClick = onSync),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                GlassChip("Google", !usingFreeLlm, Modifier.weight(1f)) {
                    if (usingFreeLlm && !switchingMode) onSwitchToGoogle()
                }
                GlassChip("FreeLLM", usingFreeLlm, Modifier.weight(1f)) {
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
                        ModelRow(id, state.antigravityModel == id) { onPickAgyModel(id) }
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
                        ModelRow(id, state.provider.model == id) { onPickFreeModel(id) }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
        }
    }
}

@Composable
private fun ModelRow(id: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .glassPress(pressedScale = 0.98f, onClick = onClick)
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) Color.White else ForgeGlass.GlassHigh)
            .border(0.7.dp, if (selected) Color.White else ForgeGlass.Hairline, RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(id, fontFamily = FontFamily.Monospace, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = if (selected) Color.Black else Color.White)
        if (selected) Icon(Icons.Default.Check, null, tint = Color.Black, modifier = Modifier.size(16.dp))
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
        contentColor = Color.White,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(480.dp)
                .padding(horizontal = 18.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Shell", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
                IconButton(onClick = onClear, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Default.Delete, "Clear", tint = ForgeGlass.Muted, modifier = Modifier.size(18.dp))
                }
            }
            val scroll = rememberScrollState()
            LaunchedEffect(lines.size) { scroll.scrollTo(scroll.maxValue) }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.Black)
                    .border(0.7.dp, ForgeGlass.Hairline, RoundedCornerShape(16.dp)),
            ) {
                SelectionContainer {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(scroll)
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (lines.isEmpty()) {
                            Text("$ ready", fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = ForgeGlass.Subtle)
                        } else {
                            lines.forEach { entry ->
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text("$ ${entry.cmd}", fontFamily = FontFamily.Monospace, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                                    if (entry.out.isNotBlank()) {
                                        Text(entry.out, fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 15.sp, color = Color(0xFFD1D1D6))
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(CircleShape)
                    .background(ForgeGlass.GlassHigh)
                    .border(0.7.dp, ForgeGlass.Hairline, CircleShape)
                    .padding(start = 16.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicTextField(
                    value = cmd,
                    onValueChange = { cmd = it },
                    singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontFamily = FontFamily.Monospace, fontSize = 13.5.sp),
                    cursorBrush = SolidColor(Color.White),
                    modifier = Modifier.weight(1f).padding(vertical = 8.dp),
                    decorationBox = { inner ->
                        if (cmd.isEmpty()) Text("Command", fontFamily = FontFamily.Monospace, fontSize = 13.5.sp, color = ForgeGlass.Subtle)
                        inner()
                    },
                )
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .glassPress(enabled = cmd.isNotBlank()) {
                            val t = cmd.trim()
                            if (t.isNotEmpty()) {
                                cmd = ""
                                onRun(t)
                            }
                        }
                        .clip(CircleShape)
                        .background(if (cmd.isNotBlank()) Color.White else Color(0xFF2C2C2E)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Default.ArrowUpward, "Run", tint = if (cmd.isNotBlank()) Color.Black else ForgeGlass.Subtle, modifier = Modifier.size(17.dp))
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

private fun runGuestShell(context: android.content.Context, command: String): ShellTermLine = runCatching {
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
}.getOrElse { err -> ShellTermLine(command, err.message ?: "Error", 1) }
