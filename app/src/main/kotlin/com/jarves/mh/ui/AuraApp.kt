package com.jarves.mh.ui

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AirplanemodeActive
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.UploadFile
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
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jarves.mh.BuildConfig
import com.jarves.mh.engine.ModelCatalog
import com.jarves.mh.model.AiPersonaChat
import com.jarves.mh.model.BackendPreference
import com.jarves.mh.model.ChatTurn
import com.jarves.mh.model.DeviceActionType
import com.jarves.mh.model.EnginePhase
import com.jarves.mh.model.PendingDeviceAction
import com.jarves.mh.model.RamFit
import com.jarves.mh.model.RuleCategory
import com.jarves.mh.training.QuickFeedbackAction
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AuraApp(viewModel: AuraViewModel) {
    val context = LocalContext.current
    val view = LocalView.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val state by viewModel.state.collectAsStateWithLifecycle()

    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val listState = rememberLazyListState()

    var input by rememberSaveable { mutableStateOf("") }
    var showModelHub by rememberSaveable { mutableStateOf(false) }
    var showBrainSheet by rememberSaveable { mutableStateOf(false) }
    var showNotesSheet by rememberSaveable { mutableStateOf(false) }
    var showNewChatDialog by rememberSaveable { mutableStateOf(false) }
    var showAttachSheet by rememberSaveable { mutableStateOf(false) }
    var trainingTurn by remember { mutableStateOf<ChatTurn?>(null) }
    var manageChat by remember { mutableStateOf<AiPersonaChat?>(null) }
    var pendingCameraPath by rememberSaveable { mutableStateOf<String?>(null) }

    val activeDownload = state.downloads.values.any { it.active }
    val keepAwake = state.isGenerating || activeDownload || state.engineStatus.phase == EnginePhase.LOADING

    DisposableEffect(keepAwake) {
        view.keepScreenOn = keepAwake
        onDispose { view.keepScreenOn = false }
    }

    BackHandler(enabled = drawerState.isOpen) {
        scope.launch { drawerState.close() }
    }

    LaunchedEffect(state.toastMessage) {
        val msg = state.toastMessage ?: return@LaunchedEffect
        delay(2_200L)
        if (state.toastMessage == msg) viewModel.consumeToast()
    }

    LaunchedEffect(state.messages.size, state.streamingReply.length) {
        val count = state.messages.size + if (state.isGenerating) 1 else 0
        if (count > 0) {
            listState.scrollToItem((count - 1).coerceAtLeast(0))
        }
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) viewModel.attachImageUri(uri)
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { saved ->
        val path = pendingCameraPath
        pendingCameraPath = null
        if (saved && path != null) viewModel.attachImageFilePath(path)
    }

    val importModelLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) viewModel.importLocalModel(uri)
    }

    fun launchCamera() {
        runCatching {
            val file = createCameraFile(context)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
            pendingCameraPath = file.absolutePath
            cameraLauncher.launch(uri)
        }
    }

    // --- Dialogs & Sheets ---

    if (showNewChatDialog) {
        NewTrainableChatDialog(
            onDismiss = { showNewChatDialog = false },
            onCreate = { title, purpose, global ->
                showNewChatDialog = false
                viewModel.createChat(title, purpose, global)
            },
        )
    }

    manageChat?.let { target ->
        ManageChatDialog(
            chat = target,
            onDismiss = { manageChat = null },
            onSave = { title, purpose ->
                viewModel.renameChat(target.id, title, purpose)
                manageChat = null
            },
            onDelete = {
                viewModel.deleteChat(target.id)
                manageChat = null
            },
        )
    }

    trainingTurn?.let { turn ->
        TrainReplyDialog(
            turn = turn,
            onDismiss = { trainingTurn = null },
            onSave = { ideal, global ->
                viewModel.trainIdealReply(turn, ideal, global)
                trainingTurn = null
            },
        )
    }

    if (showModelHub) {
        ModelHubSheet(
            state = state,
            onDownload = { viewModel.downloadModel(it) },
            onCancelDownload = { viewModel.cancelDownload(it) },
            onLoad = { viewModel.loadModel(it) },
            onUnload = { viewModel.unloadModel() },
            onDelete = { viewModel.deleteModel(it) },
            onImportLocal = { importModelLauncher.launch(arrayOf("*/*")) },
            onBackend = { viewModel.setBackendPreference(it) },
            onMaxContext = { viewModel.setMaxContextTokens(it) },
            onToggleVision = { viewModel.setVisionEnabled(it) },
            onToggleAirGap = { viewModel.setAirGapMode(it) },
            onDismiss = { showModelHub = false },
        )
    }

    if (showBrainSheet) {
        BrainStudioSheet(
            state = state,
            onAddRule = { content, cat, global -> viewModel.addManualRule(content, cat, global) },
            onTogglePin = { viewModel.togglePinRule(it) },
            onDeleteRule = { viewModel.deleteRule(it) },
            onAddExample = { p, r, g -> viewModel.addManualExample(p, r, g) },
            onDeleteExample = { viewModel.deleteExample(it) },
            onUpdateTone = { viewModel.updateCustomTone(it) },
            onResetBrain = { viewModel.resetBrain() },
            onDismiss = { showBrainSheet = false },
        )
    }

    if (showNotesSheet) {
        AuraNotesSheet(
            notes = state.notes,
            onAddNote = { title, body, isTask -> viewModel.addNote(title, body, isTask) },
            onToggleTask = { viewModel.toggleNoteCompleted(it) },
            onDeleteNote = { viewModel.deleteNote(it) },
            onDismiss = { showNotesSheet = false },
        )
    }

    if (showAttachSheet) {
        val visionReady = state.loadedModelSpec?.supportsVision == true && state.visionEnabled
        ModalBottomSheet(
            onDismissRequest = { showAttachSheet = false },
            containerColor = AuraPalette.Surface,
            contentColor = Color.White,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Add & Tools", fontSize = 21.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickTile(Icons.Default.Image, "Photo", visionReady, Modifier.weight(1f)) {
                        showAttachSheet = false
                        photoPicker.launch(arrayOf("image/*"))
                    }
                    QuickTile(Icons.Default.PhotoCamera, "Camera", visionReady, Modifier.weight(1f)) {
                        showAttachSheet = false
                        launchCamera()
                    }
                    QuickTile(Icons.Default.Checklist, "Notes", true, Modifier.weight(1f)) {
                        showAttachSheet = false
                        showNotesSheet = true
                    }
                    QuickTile(Icons.Default.Psychology, "Brain", true, Modifier.weight(1f)) {
                        showAttachSheet = false
                        showBrainSheet = true
                    }
                }
                if (!visionReady) {
                    Text(
                        "Photos & Camera unlock when Gemma 4 E2B (Vision) is loaded.",
                        fontSize = 11.5.sp,
                        color = AuraPalette.Muted,
                    )
                }
                AuraPillButton(
                    label = "Manage Local Models",
                    primary = false,
                    modifier = Modifier.fillMaxWidth(),
                    leading = { Icon(Icons.Default.Memory, null, tint = Color.White, modifier = Modifier.size(16.dp)) },
                ) {
                    showAttachSheet = false
                    showModelHub = true
                }
                Spacer(Modifier.height(14.dp))
            }
        }
    }

    // --- Main Pure OLED Shell ---

    ModalNavigationDrawer(
        drawerState = drawerState,
        scrimColor = Color(0xCC000000),
        drawerContent = {
            ModalDrawerSheet(
                modifier = Modifier.width(292.dp).fillMaxHeight(),
                drawerContainerColor = AuraPalette.Surface,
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
                            AuraLogoMark(size = 26.dp)
                            Text("Aura", fontSize = 19.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp, color = Color.White)
                        }
                        Text("v${BuildConfig.VERSION_NAME}", fontFamily = FontFamily.Monospace, fontSize = 10.sp, color = AuraPalette.Subtle)
                    }

                    AuraPillButton(
                        label = "New Trainable AI",
                        primary = true,
                        modifier = Modifier.fillMaxWidth(),
                        height = 42.dp,
                        leading = { Icon(Icons.Default.Add, null, tint = Color.Black, modifier = Modifier.size(17.dp)) },
                    ) {
                        scope.launch { drawerState.close() }
                        showNewChatDialog = true
                    }

                    Text("YOUR AI CHATS", fontFamily = FontFamily.Monospace, fontSize = 10.sp, color = AuraPalette.Subtle, modifier = Modifier.padding(start = 6.dp, top = 4.dp))

                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        items(state.chats, key = { it.id }) { chat ->
                            val selected = chat.id == state.activeChatId
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(13.dp))
                                    .background(if (selected) AuraPalette.SurfaceElevated else Color.Transparent)
                                    .clickable {
                                        viewModel.openChat(chat.id)
                                        scope.launch { drawerState.close() }
                                    }
                                    .padding(start = 12.dp, end = 4.dp, top = 9.dp, bottom = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        chat.title,
                                        fontSize = 14.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (selected) Color.White else AuraPalette.Muted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (chat.purpose.isNotBlank()) {
                                        Text(
                                            chat.purpose,
                                            fontSize = 11.sp,
                                            color = AuraPalette.Subtle,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { manageChat = chat },
                                    modifier = Modifier.size(28.dp),
                                ) {
                                    Icon(Icons.Default.MoreVert, "Chat options", tint = AuraPalette.Subtle, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = AuraPalette.Hairline)

                    DrawerActionRow(
                        label = "Notes & Tasks",
                        value = if (state.openTaskCount > 0) "${state.openTaskCount} open" else "${state.notes.size} saved",
                    ) {
                        scope.launch { drawerState.close() }
                        showNotesSheet = true
                    }
                    DrawerActionRow(
                        label = "Local Models",
                        value = state.loadedModelSpec?.name ?: "${state.installedModelIds.size} saved",
                    ) {
                        scope.launch { drawerState.close() }
                        showModelHub = true
                    }
                    DrawerActionRow(
                        label = "AI Brain",
                        value = "Lv.${state.evolution.level} · ${state.rules.size + state.examples.size} learned",
                    ) {
                        scope.launch { drawerState.close() }
                        showBrainSheet = true
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(AuraPalette.SurfaceElevated)
                            .border(0.7.dp, AuraPalette.Hairline, RoundedCornerShape(14.dp))
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.AirplanemodeActive, null, tint = Color.White, modifier = Modifier.size(16.dp))
                            Column {
                                Text("Air-Gap Mode", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                                Text(if (state.airGapMode) "Zero network allowed" else "Downloads allowed", fontSize = 10.5.sp, color = AuraPalette.Muted)
                            }
                        }
                        Switch(
                            checked = state.airGapMode,
                            onCheckedChange = { viewModel.setAirGapMode(it) },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.Black,
                                checkedTrackColor = Color.White,
                                uncheckedThumbColor = AuraPalette.Muted,
                                uncheckedTrackColor = Color.Black,
                            ),
                        )
                    }
                }
            }
        },
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(AuraPalette.Bg),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .imePadding(),
            ) {
                // Top Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = { scope.launch { drawerState.open() } }, modifier = Modifier.size(38.dp)) {
                        Icon(Icons.Default.Menu, "Chats", tint = Color.White, modifier = Modifier.size(21.dp))
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { showBrainSheet = true }
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                    ) {
                        Text(
                            state.activeChat?.title ?: "Aura",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val sub = buildString {
                            append("Lv.${state.evolution.level} ${state.evolution.title}")
                            val tps = if (state.isGenerating) state.liveTokensPerSec else state.engineStatus.lastTokensPerSec
                            if (tps > 0.5f) append(" · ${String.format(Locale.US, "%.1f", tps)} tok/s")
                        }
                        Text(sub, fontFamily = FontFamily.Monospace, fontSize = 10.sp, color = AuraPalette.Muted, maxLines = 1)
                    }

                    // Notes Pill (visible when tasks/notes exist)
                    if (state.notes.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .auraPress { showNotesSheet = true }
                                .clip(CircleShape)
                                .background(AuraPalette.SurfaceElevated)
                                .border(0.7.dp, AuraPalette.Hairline, CircleShape)
                                .padding(horizontal = 9.dp, vertical = 6.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Icon(Icons.Default.Checklist, "Notes", tint = Color.White, modifier = Modifier.size(13.dp))
                                Text(
                                    "${if (state.openTaskCount > 0) state.openTaskCount else state.notes.size}",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White,
                                )
                            }
                        }
                        Spacer(Modifier.width(5.dp))
                    }

                    // Brain Pill
                    Box(
                        modifier = Modifier
                            .auraPress { showBrainSheet = true }
                            .clip(CircleShape)
                            .background(AuraPalette.SurfaceElevated)
                            .border(0.7.dp, AuraPalette.Hairline, CircleShape)
                            .padding(horizontal = 9.dp, vertical = 6.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(Icons.Default.Psychology, "Brain", tint = Color.White, modifier = Modifier.size(14.dp))
                            Text(
                                "${state.rules.size + state.examples.size}",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                            )
                        }
                    }

                    Spacer(Modifier.width(5.dp))

                    // Model Pill
                    val modelReady = state.engineStatus.phase == EnginePhase.READY || state.engineStatus.phase == EnginePhase.GENERATING
                    Box(
                        modifier = Modifier
                            .auraPress { showModelHub = true }
                            .clip(CircleShape)
                            .background(if (modelReady) AuraPalette.SurfaceElevated else Color.White)
                            .border(0.7.dp, if (modelReady) AuraPalette.Hairline else Color.White, CircleShape)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            if (state.engineStatus.phase == EnginePhase.LOADING) {
                                CircularProgressIndicator(Modifier.size(11.dp), strokeWidth = 1.6.dp, color = Color.Black)
                            }
                            Text(
                                when {
                                    state.engineStatus.phase == EnginePhase.LOADING -> "Loading"
                                    modelReady -> (state.loadedModelSpec?.name ?: "Local").take(10)
                                    else -> "Get Model"
                                },
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (modelReady) Color.White else Color.Black,
                                maxLines = 1,
                            )
                        }
                    }
                }

                // Active download bar right inside main workspace
                val runningDownload = state.downloads.values.firstOrNull { it.active }
                AnimatedVisibility(visible = runningDownload != null) {
                    runningDownload?.let { dl ->
                        AuraCard(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                            cornerRadius = 16.dp,
                            padding = 12.dp,
                            highlighted = true,
                        ) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(
                                    "Downloading ${(dl.fraction * 100f).toInt()}%",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White,
                                )
                                Text(
                                    "${ModelCatalog.formatBytes(dl.bytesPerSecond)}/s",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    color = AuraPalette.Muted,
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            LinearProgressIndicator(
                                progress = { dl.fraction },
                                modifier = Modifier.fillMaxWidth().height(3.dp).clip(CircleShape),
                                color = Color.White,
                                trackColor = Color(0xFF2C2C2E),
                            )
                        }
                    }
                }

                // Shared Text Quick-Action Banner (from Android Share Sheet)
                AnimatedVisibility(visible = !state.sharedSnippet.isNullOrBlank()) {
                    val shared = state.sharedSnippet.orEmpty()
                    AuraCard(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                        cornerRadius = 18.dp,
                        padding = 12.dp,
                        highlighted = true,
                    ) {
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("Shared text", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.White, modifier = Modifier.weight(1f))
                            IconButton(onClick = { viewModel.clearSharedSnippet() }, modifier = Modifier.size(24.dp)) {
                                Icon(Icons.Default.Close, "Dismiss", tint = AuraPalette.Muted, modifier = Modifier.size(14.dp))
                            }
                        }
                        Text(shared, fontSize = 12.sp, color = AuraPalette.Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            AuraChip("Summarize", true) { viewModel.sendMessage("Summarize this concisely:\n\n$shared") }
                            AuraChip("Explain", false) { viewModel.sendMessage("Explain this clearly:\n\n$shared") }
                            AuraChip("Save Note", false) {
                                viewModel.addNote(shared.lineSequence().firstOrNull()?.take(60) ?: "Shared Note", shared, isTask = false)
                                viewModel.clearSharedSnippet()
                            }
                        }
                    }
                }

                // Conversation Canvas
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    if (state.messages.isEmpty() && !state.isGenerating) {
                        item {
                            EmptyLocalHero(
                                state = state,
                                onOpenModels = { showModelHub = true },
                                onOpenBrain = { showBrainSheet = true },
                                onQuickPrompt = { prompt ->
                                    viewModel.sendMessage(prompt)
                                },
                            )
                        }
                    }

                    items(state.messages, key = { it.id }) { turn ->
                        ChatTurnRow(
                            turn = turn,
                            showTrainingActions = !turn.fromUser && !state.isGenerating,
                            onApprove = { viewModel.approveReply(turn) },
                            onQuickFeedback = { action -> viewModel.applyQuickFeedback(turn, action) },
                            onTrainReply = { trainingTurn = turn },
                            onExecuteAction = { action -> viewModel.executeDeviceAction(turn.id, action) },
                        )
                    }

                    if (state.isGenerating) {
                        item(key = "streaming-reply") {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    CircularProgressIndicator(Modifier.size(13.dp), strokeWidth = 1.8.dp, color = Color.White)
                                    Text(
                                        if (state.liveTokensPerSec > 0.5f) {
                                            "Local · ${String.format(Locale.US, "%.1f", state.liveTokensPerSec)} tok/s"
                                        } else {
                                            "Thinking locally…"
                                        },
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 10.5.sp,
                                        color = AuraPalette.Muted,
                                    )
                                }
                                if (state.streamingReply.isNotEmpty()) {
                                    Text(
                                        state.streamingReply,
                                        fontSize = 15.sp,
                                        lineHeight = 22.sp,
                                        color = Color(0xFFF2F2F7),
                                    )
                                }
                            }
                        }
                    }
                }

                // Pure B&W iOS Composer + Above-Keyboard Tool Strip
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .clip(RoundedCornerShape(26.dp))
                        .background(AuraPalette.SurfaceElevated)
                        .border(
                            0.8.dp,
                            if (input.isNotBlank() || state.pendingImagePath != null) Color.White.copy(alpha = 0.28f) else AuraPalette.Hairline,
                            RoundedCornerShape(26.dp),
                        )
                        .padding(start = 10.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AnimatedVisibility(visible = state.pendingImagePath != null) {
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(AuraPalette.SurfacePill)
                                .padding(start = 10.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(Icons.Default.Image, null, tint = Color.White, modifier = Modifier.size(14.dp))
                            Text("Photo attached", fontSize = 11.5.sp, color = Color.White)
                            IconButton(onClick = { viewModel.clearPendingImage() }, modifier = Modifier.size(20.dp)) {
                                Icon(Icons.Default.Close, "Remove photo", tint = AuraPalette.Muted, modifier = Modifier.size(13.dp))
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .auraPress(pressedScale = 0.92f) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    showAttachSheet = true
                                }
                                .clip(CircleShape)
                                .background(AuraPalette.SurfacePill)
                                .border(0.6.dp, AuraPalette.Hairline, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Default.Add, "Add or tools", tint = Color.White, modifier = Modifier.size(19.dp))
                        }

                        BasicTextField(
                            value = input,
                            onValueChange = { input = it },
                            textStyle = TextStyle(color = Color.White, fontSize = 15.5.sp, lineHeight = 21.sp),
                            cursorBrush = SolidColor(Color.White),
                            maxLines = 6,
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Sentences,
                                imeAction = ImeAction.Default,
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 4.dp, vertical = 7.dp)
                                .heightIn(min = 22.dp, max = 140.dp),
                            decorationBox = { inner ->
                                if (input.isEmpty()) {
                                    Text(
                                        if (state.engineStatus.phase == EnginePhase.READY) "Talk, teach, or run an action…" else "Try '= 485*1.18' or 'set timer 25 min'…",
                                        fontSize = 15.5.sp,
                                        color = AuraPalette.Subtle,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                inner()
                            },
                        )

                        val canSend = input.isNotBlank() || state.pendingImagePath != null
                        AnimatedContent(
                            targetState = state.isGenerating,
                            transitionSpec = { fadeIn() togetherWith fadeOut() },
                            label = "send-stop",
                        ) { generating ->
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .auraPress(enabled = generating || canSend, pressedScale = 0.92f) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        if (generating) {
                                            viewModel.stopGenerating()
                                        } else {
                                            val text = input
                                            input = ""
                                            viewModel.sendMessage(text)
                                        }
                                    }
                                    .clip(CircleShape)
                                    .background(if (generating || canSend) Color.White else AuraPalette.SurfacePill),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    if (generating) Icons.Default.Stop else Icons.Default.ArrowUpward,
                                    contentDescription = if (generating) "Stop" else "Send",
                                    tint = if (generating || canSend) Color.Black else AuraPalette.Subtle,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }

                    // Above-Keyboard Accessory Strip
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        AuraChip(
                            label = if (state.toolsEnabled) "Tools ON" else "Tools OFF",
                            selected = state.toolsEnabled,
                        ) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            viewModel.setToolsEnabled(!state.toolsEnabled)
                        }
                        AuraChip("Notes", false) { showNotesSheet = true }
                        AuraChip("Brain", false) { showBrainSheet = true }
                        AuraChip("Models", false) { showModelHub = true }
                    }
                }
            }

            // Floating Toast Pill
            AnimatedVisibility(
                visible = !state.toastMessage.isNullOrBlank(),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 58.dp, start = 20.dp, end = 20.dp),
            ) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.White)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    Text(
                        state.toastMessage.orEmpty(),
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
private fun EmptyLocalHero(
    state: AuraUiState,
    onOpenModels: () -> Unit,
    onOpenBrain: () -> Unit,
    onQuickPrompt: (String) -> Unit,
) {
    val modelReady = state.engineStatus.phase == EnginePhase.READY
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 34.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        AuraLogoMark(size = 56.dp)
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(
                state.activeChat?.title ?: "Aura",
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.7).sp,
                color = Color.White,
            )
            Text(
                if (modelReady) {
                    "100% on-device · Lv.${state.evolution.level} ${state.evolution.title}"
                } else {
                    "Private local AI · ${state.deviceRamGb} GB RAM detected"
                },
                fontSize = 13.sp,
                color = AuraPalette.Muted,
            )
        }

        if (!modelReady) {
            AuraCard(modifier = Modifier.fillMaxWidth(), highlighted = true, padding = 16.dp) {
                Text("Download your local brain once", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Recommended for ${state.deviceRamGb} GB RAM: Qwen 3.5 0.8B (~490 MB) for instant offline replies, or Gemma 4 E2B for Vision.",
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                    color = AuraPalette.Muted,
                )
                Spacer(Modifier.height(12.dp))
                AuraPillButton(
                    label = "Open Model Hub",
                    primary = true,
                    modifier = Modifier.fillMaxWidth(),
                    leading = { Icon(Icons.Default.Download, null, tint = Color.Black, modifier = Modifier.size(16.dp)) },
                    onClick = onOpenModels,
                )
            }
        } else {
            AuraCard(modifier = Modifier.fillMaxWidth(), elevated = false, padding = 14.dp) {
                Text("Train or trigger local actions", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                Spacer(Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    QuickPromptRow("Set a 25 minute focus timer for study") { onQuickPrompt(it) }
                    QuickPromptRow("My morning routine is wake up at 6:30 AM and revise notes") { onQuickPrompt(it) }
                    QuickPromptRow("= (485 * 1.18) + 50") { onQuickPrompt(it) }
                    QuickPromptRow("Open AI Brain to view what I have learned") { onOpenBrain() }
                }
            }
        }
    }
}

@Composable
private fun QuickPromptRow(text: String, onClick: (String) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .auraPress(pressedScale = 0.985f) { onClick(text) }
            .clip(RoundedCornerShape(12.dp))
            .background(AuraPalette.SurfaceElevated)
            .border(0.6.dp, AuraPalette.Hairline, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(Icons.Default.AutoAwesome, null, tint = AuraPalette.Muted, modifier = Modifier.size(14.dp))
        Text(text, fontSize = 12.5.sp, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ChatTurnRow(
    turn: ChatTurn,
    showTrainingActions: Boolean,
    onApprove: () -> Unit,
    onQuickFeedback: (QuickFeedbackAction) -> Unit,
    onTrainReply: () -> Unit,
    onExecuteAction: (PendingDeviceAction) -> Unit,
) {
    if (turn.fromUser) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.86f)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color.White)
                    .padding(horizontal = 15.dp, vertical = 11.dp),
            ) {
                SelectionContainer {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (turn.imagePath != null) {
                            Text("[Photo attached]", fontFamily = FontFamily.Monospace, fontSize = 10.5.sp, color = Color(0xFF48484A))
                        }
                        Text(turn.text, fontSize = 14.5.sp, lineHeight = 20.sp, color = Color.Black)
                    }
                }
            }
            turn.learnedNote?.let { note ->
                Text(
                    "✦ $note",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    color = AuraPalette.Muted,
                    modifier = Modifier.padding(end = 6.dp),
                )
            }
        }
    } else {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SelectionContainer {
                Text(
                    turn.text,
                    fontSize = 15.sp,
                    lineHeight = 22.sp,
                    color = Color(0xFFF2F2F7),
                )
            }

            // 1-Tap Confirmed Device Action Cards (Alarms, Timers, Calendar, Drafts)
            if (turn.actions.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    turn.actions.forEach { action ->
                        DeviceActionCard(action = action, onExecute = { onExecuteAction(action) })
                    }
                }
            }

            if (turn.tokensPerSec > 0.5f || turn.learnedNote != null) {
                val meta = buildList {
                    if (turn.tokensPerSec > 0.5f) add("${String.format(Locale.US, "%.1f", turn.tokensPerSec)} tok/s")
                    if (turn.ttftMillis > 0L) add("${turn.ttftMillis}ms")
                    turn.learnedNote?.let { add(it) }
                }.joinToString(" · ")
                Text(meta, fontFamily = FontFamily.Monospace, fontSize = 10.sp, color = AuraPalette.Subtle)
            }
            if (showTrainingActions) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MiniTrainPill(
                        label = if (turn.feedback > 0) "Trained ✓" else "Spot on",
                        selected = turn.feedback > 0,
                        icon = Icons.Default.ThumbUp,
                        onClick = onApprove,
                    )
                    MiniTrainPill(label = "Rewrite / Train", selected = false, icon = Icons.Default.Edit, onClick = onTrainReply)
                    MiniTrainPill(label = "Shorter", selected = false, icon = null) { onQuickFeedback(QuickFeedbackAction.SHORTER) }
                    MiniTrainPill(label = "Direct", selected = false, icon = null) { onQuickFeedback(QuickFeedbackAction.DIRECT) }
                    MiniTrainPill(label = "Steps", selected = false, icon = null) { onQuickFeedback(QuickFeedbackAction.STEPS) }
                    MiniTrainPill(label = "Casual", selected = false, icon = null) { onQuickFeedback(QuickFeedbackAction.CASUAL) }
                }
            }
        }
    }
}

@Composable
private fun DeviceActionCard(
    action: PendingDeviceAction,
    onExecute: () -> Unit,
) {
    val icon = when (action.type) {
        DeviceActionType.SET_ALARM -> Icons.Default.Alarm
        DeviceActionType.SET_TIMER -> Icons.Default.Timer
        DeviceActionType.ADD_CALENDAR_EVENT -> Icons.Default.CalendarMonth
        DeviceActionType.DRAFT_MESSAGE -> Icons.AutoMirrored.Filled.Send
    }
    AuraCard(
        elevated = true,
        cornerRadius = 18.dp,
        padding = 12.dp,
        highlighted = !action.executed,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(AuraPalette.SurfacePill),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, action.type.buttonLabel, tint = Color.White, modifier = Modifier.size(18.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(action.title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (action.subtitle.isNotBlank()) {
                    Text(action.subtitle, fontSize = 11.5.sp, color = AuraPalette.Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            AuraPillButton(
                label = if (action.executed) "Done ✓" else action.type.buttonLabel,
                primary = !action.executed,
                height = 36.dp,
                onClick = onExecute,
            )
        }
    }
}

@Composable
private fun MiniTrainPill(
    label: String,
    selected: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector?,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .auraPress(pressedScale = 0.94f, onClick = onClick)
            .clip(CircleShape)
            .background(if (selected) Color.White else AuraPalette.Surface)
            .border(0.6.dp, if (selected) Color.White else AuraPalette.Hairline, CircleShape)
            .padding(horizontal = 9.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        icon?.let {
            Icon(it, null, tint = if (selected) Color.Black else AuraPalette.Muted, modifier = Modifier.size(11.dp))
        }
        Text(
            label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = if (selected) Color.Black else AuraPalette.Muted,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModelHubSheet(
    state: AuraUiState,
    onDownload: (com.jarves.mh.model.LocalModelSpec) -> Unit,
    onCancelDownload: (String) -> Unit,
    onLoad: (com.jarves.mh.model.LocalModelSpec) -> Unit,
    onUnload: () -> Unit,
    onDelete: (com.jarves.mh.model.LocalModelSpec) -> Unit,
    onImportLocal: () -> Unit,
    onBackend: (BackendPreference) -> Unit,
    onMaxContext: (Int) -> Unit,
    onToggleVision: (Boolean) -> Unit,
    onToggleAirGap: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = AuraPalette.Surface,
        contentColor = Color.White,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 680.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Local Models", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    Text(
                        "${state.deviceRamGb} GB RAM · ${ModelCatalog.formatBytes(state.freeStorageBytes)} free · 100% on-device",
                        fontSize = 12.sp,
                        color = AuraPalette.Muted,
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Default.Close, "Close", tint = AuraPalette.Muted, modifier = Modifier.size(18.dp))
                }
            }

            AuraCard(elevated = false, padding = 14.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Hardware", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            BackendPreference.entries.forEach { pref ->
                                AuraChip(pref.label, state.backendPreference == pref) { onBackend(pref) }
                            }
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Context", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(2048 to "2K Fast", 4096 to "4K").forEach { (tokens, label) ->
                                AuraChip(label, state.maxContextTokens == tokens) { onMaxContext(tokens) }
                            }
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Vision Executor", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                            Text("Disable on 6 GB RAM to save memory for text", fontSize = 11.sp, color = AuraPalette.Muted)
                        }
                        Switch(
                            checked = state.visionEnabled,
                            onCheckedChange = onToggleVision,
                            colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = Color.White),
                        )
                    }
                }
            }

            if (state.engineStatus.phase == EnginePhase.READY) {
                AuraPillButton(
                    label = "Unload Active Model (Free RAM)",
                    primary = false,
                    modifier = Modifier.fillMaxWidth(),
                    height = 40.dp,
                    onClick = onUnload,
                )
            }

            state.models.forEach { spec ->
                val installed = spec.id in state.installedModelIds
                val loaded = state.engineStatus.loadedModelId == spec.id && state.engineStatus.phase == EnginePhase.READY
                val loading = state.engineStatus.loadedModelId == spec.id && state.engineStatus.phase == EnginePhase.LOADING
                val dl = state.downloads[spec.id]
                val fit = ModelCatalog.evaluateRamFit(spec, state.deviceRamGb)

                AuraCard(highlighted = loaded, padding = 15.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(spec.name, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White)
                                Text(spec.subtitle, fontSize = 12.sp, color = AuraPalette.Muted)
                            }
                            Text(
                                ModelCatalog.formatBytes(spec.expectedSizeBytes),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = AuraPalette.Muted,
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            TagBadge(spec.tier.badge, inverted = loaded)
                            TagBadge(
                                when (fit) {
                                    RamFit.OPTIMAL -> "Fits ${state.deviceRamGb}GB"
                                    RamFit.TIGHT -> "Close other apps"
                                    RamFit.HEAVY -> "Needs ${spec.minRamGb}GB+"
                                },
                                inverted = false,
                            )
                        }

                        if (dl != null && dl.active) {
                            LinearProgressIndicator(
                                progress = { dl.fraction },
                                modifier = Modifier.fillMaxWidth().height(3.5.dp).clip(CircleShape),
                                color = Color.White,
                                trackColor = Color(0xFF2C2C2E),
                            )
                            Text(
                                "${(dl.fraction * 100f).toInt()}% · ${ModelCatalog.formatBytes(dl.downloadedBytes)} / ${ModelCatalog.formatBytes(dl.totalBytes)} · ${ModelCatalog.formatBytes(dl.bytesPerSecond)}/s",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.5.sp,
                                color = AuraPalette.Muted,
                            )
                        } else if (dl?.error != null) {
                            Text(dl.error, fontSize = 11.5.sp, color = Color.White)
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            when {
                                dl?.active == true -> {
                                    AuraPillButton("Cancel Download", false, Modifier.weight(1f), height = 40.dp) {
                                        onCancelDownload(spec.id)
                                    }
                                }
                                installed -> {
                                    AuraPillButton(
                                        label = when {
                                            loading -> "Loading…"
                                            loaded -> "Active (${state.engineStatus.activeBackend})"
                                            else -> "Load Model"
                                        },
                                        primary = !loaded,
                                        modifier = Modifier.weight(1f),
                                        height = 40.dp,
                                        enabled = !loading && !loaded && !state.isGenerating,
                                    ) { onLoad(spec) }
                                    AuraPillButton("Delete", false, height = 40.dp, enabled = !loading && !state.isGenerating) {
                                        onDelete(spec)
                                    }
                                }
                                else -> {
                                    AuraPillButton(
                                        label = if (state.airGapMode) "Air-Gap ON" else "Download",
                                        primary = !state.airGapMode,
                                        modifier = Modifier.weight(1f),
                                        height = 40.dp,
                                        enabled = !state.airGapMode,
                                        leading = {
                                            Icon(
                                                Icons.Default.Download,
                                                null,
                                                tint = if (!state.airGapMode) Color.Black else Color.White,
                                                modifier = Modifier.size(15.dp),
                                            )
                                        },
                                    ) { onDownload(spec) }
                                }
                            }
                        }
                    }
                }
            }

            AuraPillButton(
                label = "Import Local .litertlm File",
                primary = false,
                modifier = Modifier.fillMaxWidth(),
                leading = { Icon(Icons.Default.UploadFile, null, tint = Color.White, modifier = Modifier.size(16.dp)) },
                onClick = onImportLocal,
            )

            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("Air-Gap Mode (Block All Network)", fontSize = 13.sp, color = AuraPalette.Muted)
                Switch(
                    checked = state.airGapMode,
                    onCheckedChange = onToggleAirGap,
                    colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = Color.White),
                )
            }

            Spacer(Modifier.height(14.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BrainStudioSheet(
    state: AuraUiState,
    onAddRule: (String, RuleCategory, Boolean) -> Unit,
    onTogglePin: (com.jarves.mh.model.LearnedRule) -> Unit,
    onDeleteRule: (String) -> Unit,
    onAddExample: (String, String, Boolean) -> Unit,
    onDeleteExample: (String) -> Unit,
    onUpdateTone: (String) -> Unit,
    onResetBrain: () -> Unit,
    onDismiss: () -> Unit,
) {
    var tab by rememberSaveable { mutableStateOf("RULES") }
    var ruleInput by rememberSaveable { mutableStateOf("") }
    var ruleCategory by rememberSaveable { mutableStateOf(RuleCategory.PROCEDURE) }
    var ruleGlobal by rememberSaveable { mutableStateOf(false) }
    var exPrompt by rememberSaveable { mutableStateOf("") }
    var exIdeal by rememberSaveable { mutableStateOf("") }
    var toneInput by remember(state.styleProfile.customToneTag) { mutableStateOf(state.styleProfile.customToneTag) }
    var confirmReset by remember { mutableStateOf(false) }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            containerColor = AuraPalette.Surface,
            titleContentColor = Color.White,
            textContentColor = AuraPalette.Muted,
            title = { Text("Reset AI Brain?", fontWeight = FontWeight.Bold) },
            text = { Text("Clears all learned routines, style DNA, and training examples back to Blank Slate.") },
            confirmButton = {
                AuraPillButton("Reset", true, height = 38.dp) {
                    confirmReset = false
                    onResetBrain()
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmReset = false }) { Text("Cancel", color = AuraPalette.Muted) }
            },
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = AuraPalette.Surface,
        contentColor = Color.White,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 680.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("AI Brain", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    Text("Lv.${state.evolution.level} ${state.evolution.title} · ${state.evolution.xp} XP", fontSize = 12.5.sp, color = AuraPalette.Muted)
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Default.Close, "Close", tint = AuraPalette.Muted, modifier = Modifier.size(18.dp))
                }
            }

            AuraCard(highlighted = true, padding = 14.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Self-Training Progress", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                        Text("${state.evolution.xp}/${state.evolution.nextLevelXp} XP", fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = AuraPalette.Muted)
                    }
                    LinearProgressIndicator(
                        progress = { state.evolution.progress },
                        modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape),
                        color = Color.White,
                        trackColor = Color(0xFF2C2C2E),
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        DnaMetric("Brevity", "${(state.styleProfile.conciseScore * 100).toInt()}%")
                        DnaMetric("Casual", "${(state.styleProfile.casualScore * 100).toInt()}%")
                        DnaMetric("Steps", "${(state.styleProfile.structuredScore * 100).toInt()}%")
                        DnaMetric("Hinglish", "${(state.styleProfile.hinglishScore * 100).toInt()}%")
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(CircleShape)
                    .background(Color.Black)
                    .border(0.7.dp, AuraPalette.Hairline, CircleShape)
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                AuraChip("Rules (${state.rules.size})", tab == "RULES", Modifier.weight(1f)) { tab = "RULES" }
                AuraChip("Examples (${state.examples.size})", tab == "EXAMPLES", Modifier.weight(1f)) { tab = "EXAMPLES" }
                AuraChip("Tone", tab == "TONE", Modifier.weight(0.8f)) { tab = "TONE" }
            }

            when (tab) {
                "RULES" -> {
                    AuraCard(elevated = false, padding = 14.dp) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Teach a Procedure or Rule", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                            OutlinedTextField(
                                value = ruleInput,
                                onValueChange = { ruleInput = it },
                                placeholder = { Text("e.g. My study timer is always 45 minutes") },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                maxLines = 3,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                RuleCategory.entries.forEach { cat ->
                                    AuraChip(cat.label, ruleCategory == cat) { ruleCategory = cat }
                                }
                            }
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                AuraChip(if (ruleGlobal) "All Chats" else "This Chat", ruleGlobal) { ruleGlobal = !ruleGlobal }
                                AuraPillButton("Save Rule", true, height = 38.dp, enabled = ruleInput.isNotBlank()) {
                                    onAddRule(ruleInput, ruleCategory, ruleGlobal)
                                    ruleInput = ""
                                }
                            }
                        }
                    }

                    if (state.rules.isEmpty()) {
                        Text("Blank slate — talk normally or add a rule above to start training.", fontSize = 12.5.sp, color = AuraPalette.Muted)
                    } else {
                        state.rules.forEach { rule ->
                            AuraCard(elevated = true, cornerRadius = 16.dp, padding = 12.dp) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Text(
                                            "${rule.category.label} · ${if (rule.chatId == null) "Global" else "Chat"} · ${rule.source}",
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 10.sp,
                                            color = AuraPalette.Muted,
                                        )
                                        Text(rule.content, fontSize = 13.sp, color = Color.White)
                                    }
                                    IconButton(onClick = { onTogglePin(rule) }, modifier = Modifier.size(30.dp)) {
                                        Icon(
                                            Icons.Default.PushPin,
                                            "Pin",
                                            tint = if (rule.pinned) Color.White else AuraPalette.Subtle,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                    IconButton(onClick = { onDeleteRule(rule.id) }, modifier = Modifier.size(30.dp)) {
                                        Icon(Icons.Default.Delete, "Delete", tint = AuraPalette.Subtle, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                }

                "EXAMPLES" -> {
                    AuraCard(elevated = false, padding = 14.dp) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Teach Ideal Response Pair", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                            OutlinedTextField(
                                value = exPrompt,
                                onValueChange = { exPrompt = it },
                                placeholder = { Text("When I ask…") },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                maxLines = 2,
                            )
                            OutlinedTextField(
                                value = exIdeal,
                                onValueChange = { exIdeal = it },
                                placeholder = { Text("Reply exactly like this…") },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                maxLines = 4,
                            )
                            AuraPillButton(
                                label = "Add Training Example",
                                primary = true,
                                modifier = Modifier.fillMaxWidth(),
                                height = 40.dp,
                                enabled = exPrompt.isNotBlank() && exIdeal.isNotBlank(),
                            ) {
                                onAddExample(exPrompt, exIdeal, false)
                                exPrompt = ""
                                exIdeal = ""
                            }
                        }
                    }

                    if (state.examples.isEmpty()) {
                        Text("Tap 'Rewrite / Train' or 'Spot on' under any AI reply to teach by example.", fontSize = 12.5.sp, color = AuraPalette.Muted)
                    } else {
                        state.examples.forEach { ex ->
                            AuraCard(elevated = true, cornerRadius = 16.dp, padding = 12.dp) {
                                Row(verticalAlignment = Alignment.Top) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text("Q: ${ex.userPrompt}", fontSize = 12.sp, color = AuraPalette.Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        Text("A: ${ex.idealResponse}", fontSize = 13.sp, color = Color.White, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                    }
                                    IconButton(onClick = { onDeleteExample(ex.id) }, modifier = Modifier.size(30.dp)) {
                                        Icon(Icons.Default.Delete, "Delete", tint = AuraPalette.Subtle, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                }

                else -> {
                    AuraCard(elevated = false, padding = 14.dp) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Custom Tone Directive", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                            OutlinedTextField(
                                value = toneInput,
                                onValueChange = { toneInput = it },
                                placeholder = { Text("e.g. Sharp, friendly bro vibe, Hinglish OK") },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                singleLine = true,
                            )
                            AuraPillButton("Save Tone", true, Modifier.fillMaxWidth(), height = 40.dp) {
                                onUpdateTone(toneInput)
                            }
                        }
                    }
                    AuraPillButton("Reset Entire Brain to Blank Slate", false, Modifier.fillMaxWidth(), height = 40.dp) {
                        confirmReset = true
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
        }
    }
}

@Composable
private fun NewTrainableChatDialog(
    onDismiss: () -> Unit,
    onCreate: (String, String, Boolean) -> Unit,
) {
    var title by rememberSaveable { mutableStateOf("") }
    var purpose by rememberSaveable { mutableStateOf("") }
    var useGlobal by rememberSaveable { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AuraPalette.Surface,
        titleContentColor = Color.White,
        textContentColor = AuraPalette.Muted,
        shape = RoundedCornerShape(24.dp),
        title = { Text("New Trainable AI", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    singleLine = true,
                    placeholder = { Text("Name (e.g. Daily Routine, Study)") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                )
                OutlinedTextField(
                    value = purpose,
                    onValueChange = { purpose = it },
                    placeholder = { Text("What are you training it for? (optional)") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    maxLines = 2,
                )
                AuraChip(if (useGlobal) "Share global memory: ON" else "Isolated brain: ON", useGlobal) {
                    useGlobal = !useGlobal
                }
            }
        },
        confirmButton = {
            AuraPillButton("Create", true, height = 40.dp, enabled = title.isNotBlank()) {
                onCreate(title, purpose, useGlobal)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = AuraPalette.Muted) }
        },
    )
}

@Composable
private fun ManageChatDialog(
    chat: AiPersonaChat,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit,
    onDelete: () -> Unit,
) {
    var title by remember(chat.id) { mutableStateOf(chat.title) }
    var purpose by remember(chat.id) { mutableStateOf(chat.purpose) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AuraPalette.Surface,
        titleContentColor = Color.White,
        textContentColor = AuraPalette.Muted,
        shape = RoundedCornerShape(24.dp),
        title = { Text("Edit AI Chat", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(value = title, onValueChange = { title = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp))
                OutlinedTextField(value = purpose, onValueChange = { purpose = it }, maxLines = 2, placeholder = { Text("Purpose") }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp))
            }
        },
        confirmButton = {
            AuraPillButton("Save", true, height = 40.dp, enabled = title.isNotBlank()) { onSave(title, purpose) }
        },
        dismissButton = {
            TextButton(onClick = onDelete) { Text("Delete", color = AuraPalette.Muted) }
        },
    )
}

@Composable
private fun TrainReplyDialog(
    turn: ChatTurn,
    onDismiss: () -> Unit,
    onSave: (String, Boolean) -> Unit,
) {
    var edited by remember(turn.id) { mutableStateOf(turn.text) }
    var global by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AuraPalette.Surface,
        titleContentColor = Color.White,
        textContentColor = AuraPalette.Muted,
        shape = RoundedCornerShape(24.dp),
        title = { Text("Teach Ideal Reply", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Edit this into exactly how Aura should answer next time:", fontSize = 12.sp, color = AuraPalette.Muted)
                OutlinedTextField(
                    value = edited,
                    onValueChange = { edited = it },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 100.dp, max = 220.dp),
                    shape = RoundedCornerShape(14.dp),
                )
                AuraChip(if (global) "Apply across all chats" else "Apply to this chat", global) { global = !global }
            }
        },
        confirmButton = {
            AuraPillButton("Train", true, height = 40.dp, enabled = edited.isNotBlank()) {
                onSave(edited, global)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = AuraPalette.Muted) }
        },
    )
}

@Composable
private fun AuraLogoMark(size: androidx.compose.ui.unit.Dp) {
    val radius = (size.value * 0.28f).dp
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(radius))
            .background(Color.White),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "A",
            fontSize = (size.value * 0.52f).sp,
            fontWeight = FontWeight.Black,
            color = Color.Black,
        )
    }
}

@Composable
private fun DrawerActionRow(label: String, value: String, onClick: () -> Unit) {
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
        Text(value, fontSize = 11.5.sp, color = AuraPalette.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun QuickTile(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    enabled: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier = modifier
            .auraPress(enabled = enabled, pressedScale = 0.95f, onClick = onClick)
            .clip(RoundedCornerShape(18.dp))
            .background(AuraPalette.SurfaceElevated)
            .border(0.7.dp, AuraPalette.Hairline, RoundedCornerShape(18.dp))
            .padding(vertical = 15.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(icon, label, tint = if (enabled) Color.White else AuraPalette.Subtle, modifier = Modifier.size(21.dp))
        Text(label, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = if (enabled) Color.White else AuraPalette.Subtle, maxLines = 1)
    }
}

@Composable
private fun TagBadge(text: String, inverted: Boolean) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (inverted) Color.White else AuraPalette.SurfacePill)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(
            text,
            fontFamily = FontFamily.Monospace,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (inverted) Color.Black else AuraPalette.Muted,
        )
    }
}

@Composable
private fun DnaMetric(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontFamily = FontFamily.Monospace, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.White)
        Text(label, fontSize = 10.5.sp, color = AuraPalette.Muted)
    }
}

private fun createCameraFile(context: Context): File {
    val folder = File(context.cacheDir, "camera").apply { mkdirs() }
    val staleBefore = System.currentTimeMillis() - 60L * 60L * 1000L
    folder.listFiles()?.filter { it.lastModified() < staleBefore }?.forEach { it.delete() }
    return File(folder, "aura-${SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())}.jpg")
}
