package com.jarves.mh.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.graphics.vector.ImageVector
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
import com.jarves.mh.model.Project
import com.jarves.mh.model.ProviderKind
import com.jarves.mh.runtime.AntigravityAuthStatus
import com.jarves.mh.runtime.ForgeInstallPhase
import com.jarves.mh.runtime.ForgeProjectGit
import com.jarves.mh.runtime.ForgeQuickGitMeta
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
import com.jarves.mh.runtime.WorkspaceIntel
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class ForgeTab { HOME, PROJECTS, TERMINAL, SETTINGS }
private enum class ForgeEngineTab { AGY, FREE }

private data class ShellTermLine(val cmd: String, val out: String, val exit: Int)

/**
 * Pure OLED black & white iOS-style shell for Forge Studio with tightly integrated
 * Git/GitHub sync, shared workspaces across AGY / FreeLLMAPI / DSH, Shell, and Settings.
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

    var currentTab by rememberSaveable { mutableStateOf(ForgeTab.HOME) }
    var chatOpen by rememberSaveable { mutableStateOf(false) }
    var showNewProject by rememberSaveable { mutableStateOf(false) }
    var showImportClone by rememberSaveable { mutableStateOf(false) }
    var showModelSheet by rememberSaveable { mutableStateOf(false) }
    var showChatsSheet by rememberSaveable { mutableStateOf(false) }
    var gitSheetProject by remember { mutableStateOf<Project?>(null) }
    var toastText by remember { mutableStateOf<String?>(null) }
    var lastToastSeen by remember { mutableStateOf<String?>(null) }
    var liveAgyModels by remember { mutableStateOf<List<String>>(emptyList()) }
    var syncingModels by remember { mutableStateOf(false) }
    var intelByProject by remember { mutableStateOf<Map<String, WorkspaceIntel>>(emptyMap()) }
    var gitMetaByProject by remember { mutableStateOf<Map<String, ForgeQuickGitMeta>>(emptyMap()) }
    var gitRefreshTick by remember { mutableStateOf(0) }
    var wasImportingOrCloning by remember { mutableStateOf(false) }
    val termLines = remember { mutableStateListOf<ShellTermLine>() }

    val anyBusy = install.phase == ForgeInstallPhase.DOWNLOADING ||
        install.phase == ForgeInstallPhase.EXTRACTING ||
        gateway.phase == FreeLlmApiPhase.INSTALLING ||
        gateway.phase == FreeLlmApiPhase.STARTING ||
        state.gitCloneRunning ||
        state.projectImporting ||
        state.isRunning

    DisposableEffect(anyBusy) {
        view.keepScreenOn = anyBusy
        onDispose { view.keepScreenOn = false }
    }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            ForgeRuntimeManager.inspect(context)
            FreeLlmApiController.refresh(context)
            FreeLlmApiController.checkAndSyncHealth(context)
        }
    }

    LaunchedEffect(state.toastMessage) {
        val msg = state.toastMessage
        if (!msg.isNullOrBlank() && msg != lastToastSeen) {
            lastToastSeen = msg
            toastText = msg
            delay(2_600L)
            if (toastText == msg) toastText = null
        }
    }

    // Auto-open newly cloned/imported shared workspace when background job finishes.
    LaunchedEffect(state.gitCloneRunning, state.projectImporting, state.activeProject?.id) {
        val busyNow = state.gitCloneRunning || state.projectImporting
        if (wasImportingOrCloning && !busyNow && state.activeProject != null) {
            gitRefreshTick++
            chatOpen = true
        }
        wasImportingOrCloning = busyNow
    }

    LaunchedEffect(state.projects, gitRefreshTick) {
        if (state.projects.isEmpty()) return@LaunchedEffect
        val (intel, gitMeta) = withContext(Dispatchers.IO) {
            val scan = mutableMapOf<String, WorkspaceIntel>()
            val gMeta = mutableMapOf<String, ForgeQuickGitMeta>()
            state.projects.take(25).forEach { project ->
                val root = ForgeProjectGit.projectRoot(context.filesDir, project)
                scan[project.id] = ForgeWorkspaceIntel.inspectWorkspace(root, project.id)
                gMeta[project.id] = ForgeProjectGit.inspectQuick(root)
            }
            scan to gMeta
        }
        intelByProject = intel
        gitMetaByProject = gitMeta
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

    fun openProjectChat(project: Project) {
        viewModel.openProject(project)
        chatOpen = true
    }

    fun quickChatNow() {
        viewModel.createQuickProject()
        chatOpen = true
    }

    if (chatOpen && state.activeProject != null) {
        BackHandler { chatOpen = false }
    } else if (currentTab != ForgeTab.HOME) {
        BackHandler { currentTab = ForgeTab.HOME }
    }

    if (showNewProject) {
        NewProjectSheetDialog(
            onDismiss = { showNewProject = false },
            onCreate = { name, template ->
                showNewProject = false
                if (template != null) {
                    viewModel.createAndroidProject(name, template)
                } else {
                    viewModel.createProject(name)
                }
                chatOpen = true
            },
        )
    }

    if (showImportClone) {
        ForgeImportCloneSheet(
            state = state,
            onStartGitHubLogin = { viewModel.startGitHubLogin() },
            onNewGitHubCode = { viewModel.generateNewGitHubCode() },
            onRefreshRepos = { viewModel.refreshGitHubRepositories() },
            onDisconnectGitHub = { viewModel.disconnectGitHub() },
            onCloneGitHub = { repo -> viewModel.cloneGitHubRepository(repo) },
            onCloneUrl = { url -> viewModel.clonePublicGitRepository(url) },
            onImportZip = { uri -> viewModel.importZipProject(uri) },
            onToast = { toastText = it },
            onDismiss = { showImportClone = false },
        )
    }

    gitSheetProject?.let { targetProject ->
        ForgeGitSheet(
            project = targetProject,
            onToast = { toastText = it },
            onGitChanged = { gitRefreshTick++ },
            onDismiss = { gitSheetProject = null },
        )
    }

    if (showChatsSheet && state.activeProject != null) {
        ForgeProjectChatsSheet(
            projectName = state.activeProject!!.name,
            chats = state.projectChats,
            activeChatId = state.activeChatId,
            enabled = !state.isRunning,
            onCreate = { viewModel.createChat() },
            onSwitch = { viewModel.switchChat(it) },
            onDismiss = { showChatsSheet = false },
        )
    }

    if (showModelSheet) {
        ModelPickerSheet(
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
                showModelSheet = false
            },
            onDismiss = { showModelSheet = false },
        )
    }

    AmbientDepthBackground(intensity = 0.08f, showDots = false) {
        Box(modifier = Modifier.fillMaxSize()) {
            AnimatedContent(
                targetState = chatOpen && state.activeProject != null,
                transitionSpec = {
                    if (targetState) {
                        (slideInHorizontally(
                            animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = Spring.DampingRatioNoBouncy),
                        ) { it / 2 } + fadeIn()) togetherWith fadeOut()
                    } else {
                        fadeIn() togetherWith (slideOutHorizontally(
                            animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = Spring.DampingRatioNoBouncy),
                        ) { it / 2 } + fadeOut())
                    }
                },
                label = "forge-chat-nav",
            ) { inChat ->
                if (inChat && state.activeProject != null) {
                    val active = state.activeProject!!
                    ForgeChatScreen(
                        state = state,
                        project = active,
                        gitMeta = gitMetaByProject[active.id],
                        agyReady = runtime.agyReady,
                        onBack = { chatOpen = false },
                        onSend = { viewModel.sendPrompt(it) },
                        onStop = { viewModel.stopTask() },
                        onOpenModelSheet = { showModelSheet = true },
                        onOpenGit = { gitSheetProject = active },
                        onOpenChats = { showChatsSheet = true },
                        onUndo = { viewModel.undoLastChanges() },
                        onKeep = { viewModel.keepLastChanges() },
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding(),
                    ) {
                        AnimatedContent(
                            targetState = currentTab,
                            transitionSpec = { fadeIn() togetherWith fadeOut() },
                            modifier = Modifier.fillMaxSize(),
                            label = "forge-tab",
                        ) { tab ->
                            when (tab) {
                                ForgeTab.HOME -> ForgeHomeTab(
                                    state = state,
                                    viewModel = viewModel,
                                    agyReady = runtime.agyReady,
                                    agyUpdateNeeded = runtime.agyUpdateNeeded,
                                    agyVersion = runtime.agyVersion,
                                    claudeReady = runtime.claudeReady,
                                    dshReady = runtime.dshReady,
                                    freeBytes = runtime.freeStorageBytes,
                                    intelByProject = intelByProject,
                                    gitMetaByProject = gitMetaByProject,
                                    liveAgyModels = liveAgyModels.ifEmpty { state.antigravityModels },
                                    onNewProject = { showNewProject = true },
                                    onCloneImport = { showImportClone = true },
                                    onQuickChat = { quickChatNow() },
                                    onOpenTerminal = { currentTab = ForgeTab.TERMINAL },
                                    onOpenProjects = { currentTab = ForgeTab.PROJECTS },
                                    onOpenModels = { showModelSheet = true },
                                    onOpenProject = { openProjectChat(it) },
                                    onOpenProjectGit = { gitSheetProject = it },
                                    onSyncAgyModels = { syncAgyModelsNow() },
                                    onToast = { toastText = it },
                                )

                                ForgeTab.PROJECTS -> ForgeProjectsTab(
                                    state = state,
                                    intelByProject = intelByProject,
                                    gitMetaByProject = gitMetaByProject,
                                    onNew = { showNewProject = true },
                                    onCloneImport = { showImportClone = true },
                                    onQuick = { quickChatNow() },
                                    onOpen = { openProjectChat(it) },
                                    onOpenGit = { gitSheetProject = it },
                                    onRename = { id, newName -> viewModel.renameProject(id, newName) },
                                    onDelete = { id -> viewModel.deleteProject(id) },
                                )

                                ForgeTab.TERMINAL -> ForgeTerminalTab(
                                    lines = termLines,
                                    onClear = {
                                        termLines.clear()
                                        viewModel.clearTerminal()
                                    },
                                    onRun = { cmd ->
                                        scope.launch {
                                            val result = withContext(Dispatchers.IO) {
                                                runGuestShellCommand(context, cmd)
                                            }
                                            termLines.add(result)
                                        }
                                    },
                                )

                                ForgeTab.SETTINGS -> ForgeSettingsTab(
                                    state = state,
                                    viewModel = viewModel,
                                    agyReady = runtime.agyReady,
                                    agyVersion = runtime.agyVersion,
                                    agyUpdateNeeded = runtime.agyUpdateNeeded,
                                    claudeReady = runtime.claudeReady,
                                    dshReady = runtime.dshReady,
                                    coreReady = runtime.coreReady,
                                    freeBytes = runtime.freeStorageBytes,
                                    onOpenGitHub = { showImportClone = true },
                                    onOpenModels = { showModelSheet = true },
                                    onToast = { toastText = it },
                                )
                            }
                        }

                        FloatingIosDock(
                            active = currentTab,
                            onSelect = { currentTab = it },
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .navigationBarsPadding()
                                .padding(bottom = 14.dp, start = 20.dp, end = 20.dp),
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = !toastText.isNullOrBlank(),
                enter = slideInVertically { -it } + fadeIn(),
                exit = slideOutVertically { -it } + fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 12.dp, start = 20.dp, end = 20.dp),
            ) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.White)
                        .padding(horizontal = 18.dp, vertical = 10.dp),
                ) {
                    Text(
                        toastText.orEmpty(),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.Black,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun FloatingIosDock(
    active: ForgeTab,
    onSelect: (ForgeTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xEE1C1C1E), Color(0xF5111113)),
                ),
            )
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.05f)),
                ),
                shape = CircleShape,
            )
            .padding(horizontal = 8.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DockItem(Icons.Default.Home, "Home", active == ForgeTab.HOME) { onSelect(ForgeTab.HOME) }
        DockItem(Icons.Default.Folder, "Work", active == ForgeTab.PROJECTS) { onSelect(ForgeTab.PROJECTS) }
        DockItem(Icons.Default.Terminal, "Shell", active == ForgeTab.TERMINAL) { onSelect(ForgeTab.TERMINAL) }
        DockItem(Icons.Default.Settings, "More", active == ForgeTab.SETTINGS) { onSelect(ForgeTab.SETTINGS) }
    }
}

@Composable
private fun DockItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .iosSpringClick(pressedScale = 0.92f, onClick = onClick)
            .clip(CircleShape)
            .background(if (selected) Color.White else Color.Transparent)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(
                icon,
                contentDescription = label,
                tint = if (selected) Color.Black else Color(0xFF8E8E93),
                modifier = Modifier.size(19.dp),
            )
            if (selected) {
                Text(
                    label,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.Black,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun ForgeHomeTab(
    state: AppUiState,
    viewModel: MainViewModel,
    agyReady: Boolean,
    agyUpdateNeeded: Boolean,
    agyVersion: String,
    claudeReady: Boolean,
    dshReady: Boolean,
    freeBytes: Long,
    intelByProject: Map<String, WorkspaceIntel>,
    gitMetaByProject: Map<String, ForgeQuickGitMeta>,
    liveAgyModels: List<String>,
    onNewProject: () -> Unit,
    onCloneImport: () -> Unit,
    onQuickChat: () -> Unit,
    onOpenTerminal: () -> Unit,
    onOpenProjects: () -> Unit,
    onOpenModels: () -> Unit,
    onOpenProject: (Project) -> Unit,
    onOpenProjectGit: (Project) -> Unit,
    onSyncAgyModels: () -> Unit,
    onToast: (String) -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val install by ForgeRuntimeManager.installState.collectAsState()
    val gateway by FreeLlmApiController.snapshot.collectAsState()
    val autoLinkRevision by FreeLlmApiController.autoLinkRevision.collectAsState()

    var engineTab by rememberSaveable {
        mutableStateOf(if (state.agentKind == AgentKind.ANTIGRAVITY) ForgeEngineTab.AGY else ForgeEngineTab.FREE)
    }
    var oauthCode by rememberSaveable { mutableStateOf("") }
    var lastOpenedAuthUrl by rememberSaveable { mutableStateOf<String?>(null) }
    var keySynced by remember { mutableStateOf(false) }
    var probeResult by remember { mutableStateOf<GatewayProbeResult?>(null) }
    var probing by remember { mutableStateOf(false) }
    var showLogs by remember { mutableStateOf(false) }
    var selectedLog by rememberSaveable { mutableStateOf("install.log") }
    var logTail by remember { mutableStateOf("") }

    val auth = state.antigravityAuth
    val agySignedIn = auth.status == AntigravityAuthStatus.SIGNED_IN
    val agyInstalling = install.activeTarget == AgentKind.ANTIGRAVITY.stableId &&
        (install.phase == ForgeInstallPhase.DOWNLOADING || install.phase == ForgeInstallPhase.EXTRACTING)
    val claudeInstalling = install.activeTarget == AgentKind.CLAUDE_CODE.stableId &&
        (install.phase == ForgeInstallPhase.DOWNLOADING || install.phase == ForgeInstallPhase.EXTRACTING)
    val freeBusy = gateway.phase == FreeLlmApiPhase.INSTALLING || gateway.phase == FreeLlmApiPhase.STARTING
    val isLiveReady = when (state.agentKind) {
        AgentKind.ANTIGRAVITY -> agySignedIn && agyReady
        else -> state.apiPingStatus == ApiPingStatus.OK
    }

    LaunchedEffect(auth.authorizationUrl) {
        val url = auth.authorizationUrl ?: return@LaunchedEffect
        if (url != lastOpenedAuthUrl) {
            lastOpenedAuthUrl = url
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            }.onFailure {
                clipboard.setText(AnnotatedString(url))
                onToast("Sign-in URL copied")
            }
        }
    }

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
                is FreeLlmApiConnectResult.MissingKey -> onToast("Start FreeLLM first")
                is FreeLlmApiConnectResult.Failed -> onToast(result.reason.take(64))
            }
        }
    }

    fun installFreeLlmOneTap() {
        scope.launch {
            val status = withContext(Dispatchers.IO) { ForgeRuntimeManager.inspect(context) }
            if (!status.coreReady) {
                val core = ForgeRuntimeManager.setupCoreAndAgent(context, AgentKind.CLAUDE_CODE)
                if (core.isFailure) {
                    onToast("Core setup failed")
                    return@launch
                }
            }
            FreeLlmApiService.install(context, autoStart = true)
            selectedLog = "install.log"
            showLogs = true
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Forge",
                    fontSize = 38.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-1.1).sp,
                    color = Color.White,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .iosSpringClick {
                            if (state.agentKind != AgentKind.ANTIGRAVITY) viewModel.pingApi()
                            else onOpenModels()
                        }
                        .clip(CircleShape)
                        .background(if (isLiveReady) Color.White else Color(0xFF1C1C1E))
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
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
            }
        }

        // Direct Action Pills
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                IosPrimaryPill(
                    label = "New",
                    modifier = Modifier.weight(1f),
                    height = 56.dp,
                    leading = { Icon(Icons.Default.Add, null, tint = Color.Black, modifier = Modifier.size(20.dp)) },
                    onClick = onNewProject,
                )
                IosSecondaryPill(
                    label = "Clone",
                    modifier = Modifier.weight(1f),
                    height = 56.dp,
                    leading = { Icon(Icons.Default.Download, null, tint = Color.White, modifier = Modifier.size(18.dp)) },
                    onClick = onCloneImport,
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

        // Engine Hub Switcher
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
                    ShellSegment("AGY", engineTab == ForgeEngineTab.AGY, Modifier.weight(1f)) { engineTab = ForgeEngineTab.AGY }
                    ShellSegment("FreeLLM", engineTab == ForgeEngineTab.FREE, Modifier.weight(1f)) { engineTab = ForgeEngineTab.FREE }
                }

                if (engineTab == ForgeEngineTab.AGY) {
                    val installError = if (install.activeTarget == AgentKind.ANTIGRAVITY.stableId &&
                        install.phase == ForgeInstallPhase.ERROR
                    ) install.error else null

                    val headline = when {
                        agyInstalling -> "${(install.fraction * 100f).toInt()}%"
                        agyUpdateNeeded -> "Update"
                        !agyReady -> if (installError != null) "Failed" else "AGY"
                        agySignedIn && state.agentKind == AgentKind.ANTIGRAVITY -> "Active"
                        agySignedIn -> "Signed In"
                        auth.status == AntigravityAuthStatus.COMPLETING -> "Verifying"
                        !auth.authorizationUrl.isNullOrBlank() -> "Paste Code"
                        else -> "Sign In"
                    }
                    val sub = when {
                        agyInstalling -> "${ForgeWorkspaceIntel.formatBytes(install.downloadedBytes)} · ${ForgeWorkspaceIntel.formatBytes(install.bytesPerSecond)}/s"
                        agyUpdateNeeded -> "v${agyVersion.ifBlank { "old" }} → v1.5.20"
                        installError != null -> installError
                        agySignedIn -> state.antigravityModel.ifBlank { auth.accountEmail ?: "Google" }
                        !agyReady -> "Google CLI · 90 MB"
                        else -> auth.message ?: "Google OAuth"
                    }

                    DepthCard(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 26.dp,
                        elevated = true,
                        highlighted = agySignedIn && state.agentKind == AgentKind.ANTIGRAVITY && agyReady,
                        contentPadding = 22.dp,
                    ) {
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(headline, fontSize = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.7).sp, color = Color.White, maxLines = 1)
                                Text(sub, fontSize = 14.sp, color = Color(0xFF8E8E93), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            MonoStatusDot(active = agySignedIn && agyReady, pulse = agyInstalling, size = 10.dp)
                        }

                        if (agyInstalling) {
                            Spacer(Modifier.height(14.dp))
                            LinearProgressIndicator(
                                progress = { install.fraction.coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape),
                                color = Color.White,
                                trackColor = Color(0xFF262629),
                            )
                        }

                        if (agyReady && !agySignedIn && !auth.authorizationUrl.isNullOrBlank()) {
                            Spacer(Modifier.height(14.dp))
                            OutlinedTextField(
                                value = oauthCode,
                                onValueChange = { oauthCode = it },
                                singleLine = true,
                                placeholder = { Text("Authorization code") },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                            )
                            Spacer(Modifier.height(10.dp))
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                IosPrimaryPill(
                                    label = "Submit",
                                    modifier = Modifier.weight(1f),
                                    height = 50.dp,
                                    enabled = oauthCode.isNotBlank(),
                                    onClick = {
                                        viewModel.submitAntigravityCode(oauthCode.trim())
                                        oauthCode = ""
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
                                    agyUpdateNeeded -> "Upgrade"
                                    !agyReady -> if (installError != null) "Retry" else "Install"
                                    !agySignedIn -> "Sign In"
                                    state.agentKind != AgentKind.ANTIGRAVITY -> "Use"
                                    else -> "Chat"
                                },
                                modifier = Modifier.weight(1f),
                                height = 52.dp,
                                enabled = !agyInstalling,
                                onClick = {
                                    when {
                                        !agyReady || agyUpdateNeeded -> {
                                            scope.launch {
                                                ForgeRuntimeManager.installSingleAgent(context, AgentKind.ANTIGRAVITY)
                                                    .onSuccess {
                                                        viewModel.retryStartup()
                                                        viewModel.selectAgent(AgentKind.ANTIGRAVITY)
                                                        onToast("AGY 1.5.20 ready")
                                                    }
                                            }
                                        }
                                        !agySignedIn -> {
                                            viewModel.selectAgent(AgentKind.ANTIGRAVITY)
                                            viewModel.startAntigravityLogin()
                                        }
                                        state.agentKind != AgentKind.ANTIGRAVITY -> viewModel.selectAgent(AgentKind.ANTIGRAVITY)
                                        else -> onQuickChat()
                                    }
                                },
                            )
                            if (agySignedIn && liveAgyModels.isEmpty()) {
                                IosSecondaryPill(label = "Sync", height = 52.dp, onClick = onSyncAgyModels)
                            } else {
                                IosSecondaryPill(label = "Models", height = 52.dp, onClick = onOpenModels)
                            }
                        }
                    }
                } else {
                    val headline = when (gateway.phase) {
                        FreeLlmApiPhase.IDLE -> "FreeLLM"
                        FreeLlmApiPhase.INSTALLING -> "Installing"
                        FreeLlmApiPhase.INSTALLED -> "Ready"
                        FreeLlmApiPhase.STARTING -> "Starting"
                        FreeLlmApiPhase.RUNNING -> if (keySynced) "Synced" else "Live"
                        FreeLlmApiPhase.ERROR -> "Error"
                    }
                    val sub = when {
                        probeResult?.reachable == true -> "${probeResult!!.latencyMs} ms · ${probeResult!!.models.size} models"
                        gateway.phase == FreeLlmApiPhase.INSTALLING -> gateway.message
                        gateway.error != null -> gateway.error!!.take(90)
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
                                Text(headline, fontSize = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.7).sp, color = Color.White, maxLines = 1)
                                Text(sub, fontSize = 14.sp, color = Color(0xFF8E8E93), maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            MonoStatusDot(active = gateway.running, pulse = freeBusy || probing, size = 10.dp)
                        }

                        if (freeBusy || probing || claudeInstalling) {
                            Spacer(Modifier.height(14.dp))
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape),
                                color = Color.White,
                                trackColor = Color(0xFF262629),
                            )
                        }

                        if (!claudeReady && !dshReady) {
                            Spacer(Modifier.height(12.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color(0xFF1C1C1E))
                                    .iosSpringClick(enabled = !claudeInstalling) {
                                        scope.launch {
                                            ForgeRuntimeManager.installSingleAgent(context, AgentKind.CLAUDE_CODE)
                                                .onSuccess { viewModel.retryStartup() }
                                        }
                                    }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text("Claude Runner", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                                Text(if (claudeInstalling) "${(install.fraction * 100f).toInt()}%" else "Install", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.White)
                            }
                        }

                        probeResult?.models?.takeIf { it.isNotEmpty() }?.let { models ->
                            Spacer(Modifier.height(12.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                models.take(18).forEach { id ->
                                    val selected = state.provider.kind == ProviderKind.CUSTOM && state.provider.model == id
                                    Box(
                                        modifier = Modifier
                                            .iosSpringClick { syncFreeLlm(modelOverride = id) }
                                            .clip(CircleShape)
                                            .background(if (selected) Color.White else Color(0xFF1C1C1E))
                                            .padding(horizontal = 14.dp, vertical = 8.dp),
                                    ) {
                                        Text(id, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = if (selected) Color.Black else Color(0xFFD1D1D6))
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
                                enabled = !freeBusy,
                                onClick = {
                                    when {
                                        gateway.running -> FreeLlmApiService.stop(context)
                                        gateway.installed -> FreeLlmApiService.start(context)
                                        else -> installFreeLlmOneTap()
                                    }
                                },
                            )
                            IosSecondaryPill(
                                label = if (gateway.running) "Dash" else "Logs",
                                height = 52.dp,
                                onClick = {
                                    if (gateway.running) {
                                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(FreeLlmApiRuntimeConfig.API_URL))) }
                                    } else {
                                        selectedLog = if (gateway.installed) "server.log" else "install.log"
                                        showLogs = !showLogs
                                    }
                                },
                            )
                        }

                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                            TinyAction("Probe", enabled = !probing) {
                                probing = true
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
                            if (gateway.running) TinyAction("Sync") { syncFreeLlm() }
                            TinyAction(if (showLogs) "Hide" else "Logs") { showLogs = !showLogs }
                            if (gateway.installed && gateway.phase == FreeLlmApiPhase.ERROR) {
                                TinyAction("Reinstall", enabled = !freeBusy) { installFreeLlmOneTap() }
                            }
                        }

                        AnimatedVisibility(visible = showLogs) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Spacer(Modifier.height(10.dp))
                                HorizontalDivider(color = Color(0xFF242426))
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf("install.log", "server.log").forEach { name ->
                                        val active = selectedLog == name
                                        Box(
                                            modifier = Modifier
                                                .iosSpringClick { selectedLog = name }
                                                .clip(CircleShape)
                                                .background(if (active) Color.White else Color(0xFF1C1C1E))
                                                .padding(horizontal = 12.dp, vertical = 6.dp),
                                        ) {
                                            Text(
                                                if (name == "install.log") "Install" else "Server",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (active) Color.Black else Color(0xFF8E8E93),
                                            )
                                        }
                                    }
                                    Spacer(Modifier.weight(1f))
                                    IconButton(
                                        onClick = {
                                            scope.launch {
                                                logTail = withContext(Dispatchers.IO) {
                                                    ForgeWorkspaceIntel.readGatewayLogTail(context.filesDir, selectedLog)
                                                }
                                            }
                                        },
                                        modifier = Modifier.size(30.dp),
                                    ) { Icon(Icons.Default.Refresh, "Refresh", tint = Color.White, modifier = Modifier.size(16.dp)) }
                                    IconButton(
                                        onClick = {
                                            if (logTail.isNotBlank()) {
                                                clipboard.setText(AnnotatedString(logTail))
                                                onToast("Copied")
                                            }
                                        },
                                        modifier = Modifier.size(30.dp),
                                    ) { Icon(Icons.Default.ContentCopy, "Copy", tint = Color.White, modifier = Modifier.size(15.dp)) }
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
                                    ) { Icon(Icons.Default.DeleteSweep, "Clear", tint = Color(0xFF8E8E93), modifier = Modifier.size(16.dp)) }
                                }
                                val logScroll = rememberScrollState()
                                LaunchedEffect(logTail.length) { logScroll.scrollTo(logScroll.maxValue) }
                                SelectionContainer {
                                    Text(
                                        logTail.ifBlank { "No log output yet" },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 60.dp, max = 180.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(Color(0xFF060608))
                                            .verticalScroll(logScroll)
                                            .padding(12.dp),
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 10.5.sp,
                                        lineHeight = 14.sp,
                                        color = Color(0xFFD1D1D6),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Shared Projects Section with instant Git branch + action pill
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Projects", fontSize = 24.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp, color = Color.White)
                    Text(
                        "All",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFF8E8E93),
                        modifier = Modifier.iosSpringClick(onClick = onOpenProjects).padding(4.dp),
                    )
                }

                val recent = state.projects.sortedByDescending { it.updatedAtMillis }.take(4)
                if (recent.isEmpty()) {
                    DepthCard(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 24.dp,
                        elevated = true,
                        contentPadding = 26.dp,
                        onClick = onNewProject,
                    ) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Add, null, tint = Color.White, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Create Project", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                        }
                    }
                } else {
                    DepthCard(cornerRadius = 24.dp, elevated = true, contentPadding = 0.dp) {
                        recent.forEachIndexed { idx, p ->
                            ProjectRow(
                                project = p,
                                intel = intelByProject[p.id],
                                gitMeta = gitMetaByProject[p.id],
                                onOpenGit = { onOpenProjectGit(p) },
                                onClick = { onOpenProject(p) },
                            )
                            if (idx != recent.lastIndex) HorizontalDivider(Modifier.padding(start = 62.dp), color = Color(0xFF222225))
                        }
                    }
                }
            }
        }

        item {
            Text(
                "${ForgeWorkspaceIntel.formatBytes(freeBytes)} free · v${BuildConfig.VERSION_NAME}",
                fontSize = 12.sp,
                color = Color(0xFF636366),
                modifier = Modifier.padding(start = 4.dp),
            )
        }
    }
}

@Composable
private fun ForgeProjectsTab(
    state: AppUiState,
    intelByProject: Map<String, WorkspaceIntel>,
    gitMetaByProject: Map<String, ForgeQuickGitMeta>,
    onNew: () -> Unit,
    onCloneImport: () -> Unit,
    onQuick: () -> Unit,
    onOpen: (Project) -> Unit,
    onOpenGit: (Project) -> Unit,
    onRename: (String, String) -> Unit,
    onDelete: (String) -> Unit,
) {
    var manageProject by remember { mutableStateOf<Project?>(null) }
    var renameText by remember { mutableStateOf("") }

    manageProject?.let { target ->
        AlertDialog(
            onDismissRequest = { manageProject = null },
            containerColor = Color(0xFF141416),
            titleContentColor = Color.White,
            textContentColor = Color(0xFF8E8E93),
            shape = RoundedCornerShape(26.dp),
            title = { Text(target.name, fontSize = 20.sp, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    singleLine = true,
                    placeholder = { Text("Rename") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                )
            },
            confirmButton = {
                IosPrimaryPill(
                    label = "Save",
                    height = 42.dp,
                    enabled = renameText.isNotBlank(),
                    onClick = {
                        onRename(target.id, renameText.trim())
                        manageProject = null
                    },
                )
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        onDelete(target.id)
                        manageProject = null
                    },
                ) { Text("Delete", color = Color(0xFFFF6961)) }
            },
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Work", fontSize = 38.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1.1).sp, color = Color.White)
                    Text(
                        state.githubLogin?.let { "Shared · @$it" } ?: "Shared workspaces",
                        fontSize = 13.sp,
                        color = Color(0xFF8E8E93),
                    )
                }
                IosPrimaryPill(label = "New", height = 42.dp, onClick = onNew)
            }
        }
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                IosSecondaryPill(
                    label = "Clone / ZIP",
                    modifier = Modifier.weight(1f),
                    height = 50.dp,
                    leading = { Icon(Icons.Default.Download, null, tint = Color.White, modifier = Modifier.size(18.dp)) },
                    onClick = onCloneImport,
                )
                IosSecondaryPill(
                    label = "Quick Chat",
                    modifier = Modifier.weight(1f),
                    height = 50.dp,
                    onClick = onQuick,
                )
            }
        }

        if (state.gitCloneRunning || state.projectImporting) {
            item {
                DepthCard(cornerRadius = 18.dp, elevated = true, highlighted = true, contentPadding = 14.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                        Text(
                            state.gitCloneMessage ?: state.projectImportMessage ?: "Working…",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                        )
                    }
                }
            }
        }

        item {
            if (state.projects.isEmpty()) {
                DepthCard(cornerRadius = 24.dp, elevated = true, contentPadding = 32.dp, onClick = onCloneImport) {
                    Text("No projects yet", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF8E8E93))
                }
            } else {
                DepthCard(cornerRadius = 24.dp, elevated = true, contentPadding = 0.dp) {
                    state.projects.sortedByDescending { it.updatedAtMillis }.forEachIndexed { idx, p ->
                        val gMeta = gitMetaByProject[p.id]
                        val intel = intelByProject[p.id]
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .iosSpringClick(pressedScale = 0.985f) { onOpen(p) }
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(11.dp))
                                    .background(Color(0xFF1F1F22)),
                                contentAlignment = Alignment.Center,
                            ) { Icon(Icons.Default.Code, null, tint = Color.White, modifier = Modifier.size(18.dp)) }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(p.name, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val meta = listOfNotNull(
                                    gMeta?.branch?.let { "git:$it" },
                                    intel?.stackLabel?.takeIf { it != "EMPTY" },
                                    intel?.fileCount?.takeIf { it > 0 }?.let { "$it files" },
                                ).joinToString(" · ")
                                if (meta.isNotEmpty()) Text(meta, fontSize = 12.sp, color = Color(0xFF8E8E93), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            IconButton(
                                onClick = { onOpenGit(p) },
                                modifier = Modifier.size(34.dp),
                            ) {
                                Icon(
                                    Icons.Default.CloudUpload,
                                    "Git",
                                    tint = if (gMeta?.isRepo == true) Color.White else Color(0xFF636366),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            IconButton(
                                onClick = {
                                    renameText = p.name
                                    manageProject = p
                                },
                                modifier = Modifier.size(34.dp),
                            ) { Icon(Icons.Default.Tune, "Manage", tint = Color(0xFF8E8E93), modifier = Modifier.size(18.dp)) }
                        }
                        if (idx != state.projects.lastIndex) HorizontalDivider(Modifier.padding(start = 66.dp), color = Color(0xFF222225))
                    }
                }
            }
        }
    }
}

@Composable
private fun ForgeChatScreen(
    state: AppUiState,
    project: Project,
    gitMeta: ForgeQuickGitMeta?,
    agyReady: Boolean,
    onBack: () -> Unit,
    onSend: (String) -> Unit,
    onStop: () -> Unit,
    onOpenModelSheet: () -> Unit,
    onOpenGit: () -> Unit,
    onOpenChats: () -> Unit,
    onUndo: () -> Unit,
    onKeep: () -> Unit,
) {
    var input by rememberSaveable { mutableStateOf("") }
    var showActivity by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    val modelLabel = when (state.agentKind) {
        AgentKind.ANTIGRAVITY -> state.antigravityModel.ifBlank { "AGY" }
        AgentKind.CLAUDE_CODE -> state.provider.model.ifBlank { "FreeLLM" }
        AgentKind.DEEPSEEK_HARNESS -> state.provider.model.ifBlank { "DSH" }
    }

    LaunchedEffect(state.messages.size, state.isRunning) {
        if (state.messages.isNotEmpty()) {
            listState.animateScrollToItem(state.messages.lastIndex)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        // Top Header Bar with shared-project Git + Chats + Model controls
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .iosSpringClick(onClick = onBack)
                    .clip(CircleShape)
                    .background(Color(0xFF1C1C1E)),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White, modifier = Modifier.size(20.dp)) }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(project.name, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    buildString {
                        append(if (state.isRunning) "Working…" else state.agentKind.title)
                        gitMeta?.branch?.let {
                            append(" · ")
                            append(it)
                        }
                    },
                    fontSize = 11.5.sp,
                    color = Color(0xFF8E8E93),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onOpenGit, modifier = Modifier.size(36.dp)) {
                Icon(
                    Icons.Default.CloudUpload,
                    "Git",
                    tint = if (gitMeta?.isRepo == true) Color.White else Color(0xFF8E8E93),
                    modifier = Modifier.size(19.dp),
                )
            }
            IconButton(onClick = onOpenChats, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Default.History, "Chats", tint = Color.White, modifier = Modifier.size(19.dp))
            }
            Box(
                modifier = Modifier
                    .iosSpringClick(onClick = onOpenModelSheet)
                    .clip(CircleShape)
                    .background(Color(0xFF1C1C1E))
                    .padding(horizontal = 10.dp, vertical = 7.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(modelLabel.take(12), fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1)
                    Icon(Icons.Default.KeyboardArrowDown, null, tint = Color(0xFF8E8E93), modifier = Modifier.size(15.dp))
                }
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (state.messages.isEmpty() && !state.isRunning) {
                item {
                    Box(
                        modifier = Modifier.fillParentMaxSize().padding(bottom = 60.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            ForgeOrbEmblem(size = 82.dp, pulse = false)
                            Text(
                                if (state.agentKind == AgentKind.ANTIGRAVITY && !agyReady) "Install AGY" else "Ask anything",
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                            )
                        }
                    }
                }
            }
            items(state.messages, key = { it.id }) { msg ->
                ChatBubbleIos(msg)
            }
            if (state.isRunning) {
                item {
                    val latest = state.liveProcess.lastOrNull()
                    DepthCard(
                        cornerRadius = 18.dp,
                        elevated = true,
                        contentPadding = 14.dp,
                        onClick = { showActivity = !showActivity },
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                            Text(
                                latest?.let { "${it.title} · ${it.detail.take(40)}" } ?: "Thinking…",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        AnimatedVisibility(visible = showActivity && state.liveProcess.isNotEmpty()) {
                            Column(modifier = Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                state.liveProcess.takeLast(6).forEach { act ->
                                    Text("${act.title}: ${act.detail.take(80)}", fontSize = 11.5.sp, color = Color(0xFF8E8E93), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        }

        if (state.changes.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF1C1C1E))
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("${state.changes.size} changed", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    TinyAction("Diff") { onOpenGit() }
                    TinyAction("Undo") { onUndo() }
                    TinyAction("Keep") { onKeep() }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(Color(0xFF1C1C1E))
                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(28.dp))
                .padding(start = 18.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicTextField(
                value = input,
                onValueChange = { input = it },
                textStyle = TextStyle(color = Color.White, fontSize = 16.sp),
                cursorBrush = SolidColor(Color.White),
                maxLines = 4,
                modifier = Modifier.weight(1f).padding(vertical = 8.dp),
                decorationBox = { inner ->
                    if (input.isEmpty()) Text("Message…", fontSize = 16.sp, color = Color(0xFF636366))
                    inner()
                },
            )
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .iosSpringClick(enabled = state.isRunning || input.isNotBlank()) {
                        if (state.isRunning) {
                            onStop()
                        } else {
                            val text = input.trim()
                            if (text.isNotEmpty()) {
                                input = ""
                                onSend(text)
                            }
                        }
                    }
                    .clip(CircleShape)
                    .background(if (state.isRunning || input.isNotBlank()) Color.White else Color(0xFF2C2C2E)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (state.isRunning) Icons.Default.Stop else Icons.Default.ArrowUpward,
                    contentDescription = if (state.isRunning) "Stop" else "Send",
                    tint = if (state.isRunning || input.isNotBlank()) Color.Black else Color(0xFF636366),
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun ChatBubbleIos(msg: ChatMessage) {
    val isUser = msg.fromUser
    val displayText = msg.text.ifBlank {
        if (msg.workItems.isNotEmpty()) "${msg.workItems.size} steps" else ""
    }
    if (displayText.isEmpty()) return
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.86f)
                .clip(RoundedCornerShape(22.dp))
                .background(if (isUser) Color.White else Color(0xFF141416))
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            SelectionContainer {
                Text(
                    text = displayText,
                    fontSize = 15.5.sp,
                    lineHeight = 22.sp,
                    color = if (isUser) Color.Black else Color(0xFFF2F2F7),
                )
            }
        }
    }
}

@Composable
private fun ForgeTerminalTab(
    lines: List<ShellTermLine>,
    onClear: () -> Unit,
    onRun: (String) -> Unit,
) {
    var cmd by rememberSaveable { mutableStateOf("") }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 92.dp)
            .imePadding(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Shell", fontSize = 38.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1.1).sp, color = Color.White, modifier = Modifier.weight(1f))
            IconButton(onClick = onClear) { Icon(Icons.Default.Delete, "Clear", tint = Color(0xFF8E8E93)) }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(listOf("ls -la", "agy --version", "git status", "node -v", "df -h")) { quick ->
                Box(
                    modifier = Modifier
                        .iosSpringClick { onRun(quick) }
                        .clip(CircleShape)
                        .background(Color(0xFF1C1C1E))
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                ) { Text(quick, fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = Color.White) }
            }
        }
        DepthCard(modifier = Modifier.weight(1f).fillMaxWidth(), cornerRadius = 22.dp, elevated = true, contentPadding = 14.dp) {
            val scroll = rememberScrollState()
            LaunchedEffect(lines.size) { scroll.scrollTo(scroll.maxValue) }
            SelectionContainer {
                Column(modifier = Modifier.fillMaxSize().verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (lines.isEmpty()) {
                        Text("$ ready", fontFamily = FontFamily.Monospace, fontSize = 13.sp, color = Color(0xFF636366))
                    } else {
                        lines.forEach { entry ->
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("$ ${entry.cmd}", fontFamily = FontFamily.Monospace, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = Color.White)
                                if (entry.out.isNotBlank()) {
                                    Text(entry.out, fontFamily = FontFamily.Monospace, fontSize = 11.5.sp, lineHeight = 16.sp, color = Color(0xFFD1D1D6))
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
                .background(Color(0xFF1C1C1E))
                .padding(start = 16.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicTextField(
                value = cmd,
                onValueChange = { cmd = it },
                textStyle = TextStyle(color = Color.White, fontFamily = FontFamily.Monospace, fontSize = 14.sp),
                cursorBrush = SolidColor(Color.White),
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = {
                    val t = cmd.trim()
                    if (t.isNotEmpty()) {
                        cmd = ""
                        onRun(t)
                    }
                }),
                modifier = Modifier.weight(1f).padding(vertical = 8.dp),
                decorationBox = { inner ->
                    if (cmd.isEmpty()) Text("Command", fontFamily = FontFamily.Monospace, fontSize = 14.sp, color = Color(0xFF636366))
                    inner()
                },
            )
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .iosSpringClick(enabled = cmd.isNotBlank()) {
                        val t = cmd.trim()
                        if (t.isNotEmpty()) {
                            cmd = ""
                            onRun(t)
                        }
                    }
                    .clip(CircleShape)
                    .background(if (cmd.isNotBlank()) Color.White else Color(0xFF2C2C2E)),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Default.ArrowUpward, "Run", tint = if (cmd.isNotBlank()) Color.Black else Color(0xFF636366), modifier = Modifier.size(18.dp)) }
        }
    }
}

@Composable
private fun ForgeSettingsTab(
    state: AppUiState,
    viewModel: MainViewModel,
    agyReady: Boolean,
    agyVersion: String,
    agyUpdateNeeded: Boolean,
    claudeReady: Boolean,
    dshReady: Boolean,
    coreReady: Boolean,
    freeBytes: Long,
    onOpenGitHub: () -> Unit,
    onOpenModels: () -> Unit,
    onToast: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val gateway by FreeLlmApiController.snapshot.collectAsState()
    val auth = state.antigravityAuth
    val agySignedIn = auth.status == AntigravityAuthStatus.SIGNED_IN

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Text("More", fontSize = 38.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1.1).sp, color = Color.White)
        }

        // GitHub & Sync
        item {
            DepthCard(cornerRadius = 24.dp, elevated = true, contentPadding = 0.dp) {
                SettingsRow(
                    title = "GitHub",
                    value = state.githubLogin?.let { "@$it" } ?: "Connect",
                    onClick = onOpenGitHub,
                )
            }
        }

        // Antigravity Group
        item {
            DepthCard(cornerRadius = 24.dp, elevated = true, contentPadding = 0.dp) {
                SettingsRow(
                    title = "Antigravity",
                    value = if (agyUpdateNeeded) "Update" else if (agyReady) "v${agyVersion.ifBlank { "1.5.20" }}" else "Install",
                ) {
                    scope.launch {
                        ForgeRuntimeManager.installSingleAgent(context, AgentKind.ANTIGRAVITY)
                            .onSuccess {
                                viewModel.retryStartup()
                                onToast("AGY 1.5.20 ready")
                            }
                            .onFailure { onToast(it.message?.take(64) ?: "Failed") }
                    }
                }
                HorizontalDivider(Modifier.padding(start = 18.dp), color = Color(0xFF222225))
                SettingsRow(
                    title = "Google",
                    value = if (agySignedIn) auth.accountEmail ?: "Sign Out" else "Sign In",
                ) {
                    if (agySignedIn) viewModel.logoutAntigravity()
                    else viewModel.startAntigravityLogin()
                }
                HorizontalDivider(Modifier.padding(start = 18.dp), color = Color(0xFF222225))
                SettingsRow(title = "Models", value = state.antigravityModel.ifBlank { "Pick" }, onClick = onOpenModels)
                HorizontalDivider(Modifier.padding(start = 18.dp), color = Color(0xFF222225))
                SettingsRow(title = "Test", value = state.apiPingStatus.name) {
                    viewModel.testAntigravityConnection()
                }
            }
        }

        // Runtime Group
        item {
            DepthCard(cornerRadius = 24.dp, elevated = true, contentPadding = 0.dp) {
                SettingsRow("Core", if (coreReady) "OK" else "Missing") {}
                HorizontalDivider(Modifier.padding(start = 18.dp), color = Color(0xFF222225))
                SettingsRow("Claude", if (claudeReady) "OK" else "Get") {
                    if (!claudeReady) scope.launch { ForgeRuntimeManager.installSingleAgent(context, AgentKind.CLAUDE_CODE) }
                }
                HorizontalDivider(Modifier.padding(start = 18.dp), color = Color(0xFF222225))
                SettingsRow("FreeLLM", gateway.phase.name) {
                    when {
                        gateway.running -> FreeLlmApiService.stop(context)
                        gateway.installed -> FreeLlmApiService.start(context)
                        else -> FreeLlmApiService.install(context, autoStart = true)
                    }
                }
                HorizontalDivider(Modifier.padding(start = 18.dp), color = Color(0xFF222225))
                SettingsRow("DSH", if (dshReady) "OK" else "Get") {
                    if (!dshReady) scope.launch { ForgeRuntimeManager.installSingleAgent(context, AgentKind.DEEPSEEK_HARNESS) }
                }
                HorizontalDivider(Modifier.padding(start = 18.dp), color = Color(0xFF222225))
                SettingsRow("Storage", "${ForgeWorkspaceIntel.formatBytes(freeBytes)} free") {}
            }
        }

        item {
            DepthCard(cornerRadius = 24.dp, elevated = true, contentPadding = 0.dp) {
                SettingsRow("Android 15 Dev Options", "Open") {
                    runCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) }
                        .onFailure { context.startActivity(Intent(Settings.ACTION_SETTINGS)) }
                }
                HorizontalDivider(Modifier.padding(start = 18.dp), color = Color(0xFF222225))
                SettingsRow("Version", "v${BuildConfig.VERSION_NAME}") {
                    viewModel.checkForAppUpdate(force = true)
                }
            }
        }
    }
}

@Composable
private fun SettingsRow(title: String, value: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .iosSpringClick(pressedScale = 0.99f, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
        Text(
            value,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = Color(0xFF8E8E93),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun NewProjectSheetDialog(
    onDismiss: () -> Unit,
    onCreate: (String, AndroidTemplate?) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("") }
    var template by rememberSaveable { mutableStateOf<AndroidTemplate?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF141416),
        titleContentColor = Color.White,
        textContentColor = Color(0xFF8E8E93),
        shape = RoundedCornerShape(26.dp),
        title = { Text("New Project", fontSize = 24.sp, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    placeholder = { Text("Name") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChoiceChip("App", template == null) { template = null }
                    ChoiceChip("Compose", template == AndroidTemplate.COMPOSE) { template = AndroidTemplate.COMPOSE }
                    ChoiceChip("XML", template == AndroidTemplate.XML) { template = AndroidTemplate.XML }
                }
            }
        },
        confirmButton = {
            IosPrimaryPill(
                label = "Create",
                height = 44.dp,
                enabled = name.isNotBlank(),
                onClick = { onCreate(name.trim(), template) },
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = Color(0xFF8E8E93)) }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModelPickerSheet(
    state: AppUiState,
    agyModels: List<String>,
    syncing: Boolean,
    onSyncAgy: () -> Unit,
    onPickAgyModel: (String) -> Unit,
    onPickAgyEffort: (String) -> Unit,
    onSwitchAgent: (AgentKind) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF141416),
        contentColor = Color.White,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Engine", fontSize = 24.sp, fontWeight = FontWeight.Bold)
                TinyAction(if (syncing) "Syncing…" else "Sync", enabled = !syncing, onClick = onSyncAgy)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChoiceChip("AGY", state.agentKind == AgentKind.ANTIGRAVITY) { onSwitchAgent(AgentKind.ANTIGRAVITY) }
                ChoiceChip("Claude / Free", state.agentKind == AgentKind.CLAUDE_CODE) { onSwitchAgent(AgentKind.CLAUDE_CODE) }
                ChoiceChip("DSH", state.agentKind == AgentKind.DEEPSEEK_HARNESS) { onSwitchAgent(AgentKind.DEEPSEEK_HARNESS) }
            }
            if (state.agentKind == AgentKind.ANTIGRAVITY) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("low", "medium", "high").forEach { eff ->
                        ChoiceChip(eff.replaceFirstChar { it.uppercase() }, state.antigravityEffort == eff) {
                            onPickAgyEffort(eff)
                        }
                    }
                }
                if (agyModels.isNotEmpty()) {
                    LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 280.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(agyModels) { id ->
                            val selected = state.antigravityModel == id
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .iosSpringClick { onPickAgyModel(id) }
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(if (selected) Color.White else Color(0xFF1C1C1E))
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                            ) {
                                Text(id, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = if (selected) Color.Black else Color.White)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
        }
    }
}

@Composable
private fun ShellSegment(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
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
            color = if (selected) Color.Black else Color(0xFF8E8E93),
            maxLines = 1,
        )
    }
}

@Composable
private fun ChoiceChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .iosSpringClick(onClick = onClick)
            .clip(CircleShape)
            .background(if (selected) Color.White else Color(0xFF242426))
            .padding(horizontal = 14.dp, vertical = 9.dp),
    ) { Text(label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = if (selected) Color.Black else Color(0xFFD1D1D6)) }
}

@Composable
private fun ProjectRow(
    project: Project,
    intel: WorkspaceIntel?,
    gitMeta: ForgeQuickGitMeta?,
    onOpenGit: () -> Unit,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .iosSpringClick(pressedScale = 0.985f, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(Color(0xFF1F1F22)),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Default.Code, null, tint = Color.White, modifier = Modifier.size(18.dp)) }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(project.name, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val meta = listOfNotNull(
                gitMeta?.branch?.let { "git:$it" },
                intel?.stackLabel?.takeIf { it != "EMPTY" },
                intel?.fileCount?.takeIf { it > 0 }?.let { "$it files" },
            ).joinToString(" · ")
            if (meta.isNotEmpty()) Text(meta, fontSize = 12.sp, color = Color(0xFF8E8E93), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        IconButton(onClick = onOpenGit, modifier = Modifier.size(34.dp)) {
            Icon(
                Icons.Default.CloudUpload,
                "Git",
                tint = if (gitMeta?.isRepo == true) Color.White else Color(0xFF636366),
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun TinyAction(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    Text(
        label,
        modifier = Modifier.iosSpringClick(enabled = enabled, onClick = onClick).padding(vertical = 4.dp),
        fontSize = 13.5.sp,
        fontWeight = FontWeight.SemiBold,
        color = if (enabled) Color.White else Color(0xFF636366),
    )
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
