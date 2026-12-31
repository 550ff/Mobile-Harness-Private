package com.jarves.mh.ui

import android.content.Context
import android.net.Uri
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.jarves.mh.model.ChatAttachment
import com.jarves.mh.runtime.ForgeWorkspaceIntel
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val CHAT_ATTACH_MIMES = arrayOf("image/*", "text/*", "application/json", "application/xml")
private val PHOTO_ATTACH_MIMES = arrayOf("image/*")
private val WORKSPACE_UPLOAD_MIMES = arrayOf("*/*")

/**
 * Pure OLED black & white iOS-level chat composer:
 * - `+` sheet for Photos, Camera, Files, Upload to Workspace, and instant workspace actions.
 * - Inline pending attachment chips + queued follow-up cards with Steer / Remove.
 * - Scrollable above-keyboard tool strip (Google/FreeLLM toggle, effort, Attach, Files, GitHub, Shell).
 * - Haptic tactile buttons with smooth Send / Queue / Stop transitions.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ForgeComposerBar(
    input: String,
    onInputChange: (String) -> Unit,
    isRunning: Boolean,
    androidBuildRunning: Boolean,
    usingFreeLlm: Boolean,
    switchingMode: Boolean,
    agyEffort: String,
    hasActiveProject: Boolean,
    githubActive: Boolean,
    isAndroidProject: Boolean,
    hasWebPreview: Boolean,
    pendingAttachments: List<ChatAttachment>,
    queuedFollowUps: List<QueuedFollowUp>,
    onEnsureActiveProject: () -> Unit,
    onSend: (String) -> Unit,
    onStop: () -> Unit,
    onAddChatAttachments: (List<Uri>) -> Unit,
    onUploadToWorkspace: (List<Uri>) -> Unit,
    onRemoveAttachment: (String) -> Unit,
    onOpenAttachment: (ChatAttachment) -> Unit,
    onSteerFollowUp: (String) -> Unit,
    onRemoveFollowUp: (String) -> Unit,
    onToggleTokenMode: () -> Unit,
    onCycleEffort: () -> Unit,
    onOpenFiles: () -> Unit,
    onOpenGitHub: () -> Unit,
    onOpenShell: () -> Unit,
    onOpenChats: () -> Unit,
    onNewChat: () -> Unit,
    onOpenPreview: () -> Unit,
    onOpenBuild: () -> Unit,
    onToast: (String) -> Unit,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var showAttachSheet by rememberSaveable { mutableStateOf(false) }
    var pendingPhotoUri by rememberSaveable { mutableStateOf<String?>(null) }

    val filesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty()) onAddChatAttachments(uris)
    }

    val photosLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty()) onAddChatAttachments(uris)
    }

    val uploadLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty()) onUploadToWorkspace(uris)
    }

    val takePhotoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { saved ->
        val uri = pendingPhotoUri?.let(Uri::parse)
        pendingPhotoUri = null
        if (saved && uri != null) onAddChatAttachments(listOf(uri))
    }

    fun launchCamera() {
        onEnsureActiveProject()
        runCatching {
            val uri = createForgeCameraPhotoUri(context)
            pendingPhotoUri = uri.toString()
            takePhotoLauncher.launch(uri)
        }.onFailure {
            pendingPhotoUri = null
            onToast("No camera app available")
        }
    }

    val canAttachMore = pendingAttachments.size < 5
    val canSend = input.isNotBlank() || pendingAttachments.isNotEmpty()
    val busy = isRunning || androidBuildRunning

    if (showAttachSheet) {
        ModalBottomSheet(
            onDismissRequest = { showAttachSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = ForgeGlass.SheetBg,
            contentColor = Color.White,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Add & Tools", fontSize = 21.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    if (pendingAttachments.isNotEmpty()) {
                        Text(
                            "${pendingAttachments.size}/5 attached",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = ForgeGlass.Muted,
                        )
                    }
                }

                // Primary 3-tile iOS quick-attach grid
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    AttachGridTile(
                        icon = Icons.Default.Image,
                        label = "Photos",
                        enabled = canAttachMore,
                        modifier = Modifier.weight(1f),
                    ) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        showAttachSheet = false
                        onEnsureActiveProject()
                        photosLauncher.launch(PHOTO_ATTACH_MIMES)
                    }
                    AttachGridTile(
                        icon = Icons.Default.PhotoCamera,
                        label = "Camera",
                        enabled = canAttachMore,
                        modifier = Modifier.weight(1f),
                    ) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        showAttachSheet = false
                        launchCamera()
                    }
                    AttachGridTile(
                        icon = Icons.Default.AttachFile,
                        label = "Files",
                        enabled = canAttachMore,
                        modifier = Modifier.weight(1f),
                    ) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        showAttachSheet = false
                        onEnsureActiveProject()
                        filesLauncher.launch(CHAT_ATTACH_MIMES)
                    }
                }

                // Grouped workspace action rows
                GlassPanel(elevated = true, cornerRadius = 20.dp, contentPadding = 0.dp) {
                    AttachSheetRow(
                        icon = Icons.Default.Upload,
                        title = "Upload to Workspace",
                        subtitle = "Import any file straight into this project",
                    ) {
                        showAttachSheet = false
                        onEnsureActiveProject()
                        uploadLauncher.launch(WORKSPACE_UPLOAD_MIMES)
                    }
                    if (hasActiveProject) {
                        HorizontalDivider(color = ForgeGlass.Hairline)
                        AttachSheetRow(
                            icon = Icons.Default.Folder,
                            title = "Workspace Files",
                            subtitle = "Browse & inspect files in this project",
                        ) {
                            showAttachSheet = false
                            onOpenFiles()
                        }
                        HorizontalDivider(color = ForgeGlass.Hairline)
                        AttachSheetRow(
                            icon = Icons.Default.Chat,
                            title = "New Chat Thread",
                            subtitle = "Keep files, start a clean conversation",
                            enabled = !isRunning,
                        ) {
                            showAttachSheet = false
                            onNewChat()
                        }
                        HorizontalDivider(color = ForgeGlass.Hairline)
                        AttachSheetRow(
                            icon = Icons.Default.History,
                            title = "Project Chats",
                            subtitle = "Switch between saved conversations",
                        ) {
                            showAttachSheet = false
                            onOpenChats()
                        }
                    }
                    HorizontalDivider(color = ForgeGlass.Hairline)
                    AttachSheetRow(
                        icon = Icons.Default.Extension,
                        title = "GitHub MCP",
                        subtitle = if (githubActive) "Connected · remote repo edits live" else "Connect token for direct remote edits",
                    ) {
                        showAttachSheet = false
                        onOpenGitHub()
                    }
                    HorizontalDivider(color = ForgeGlass.Hairline)
                    AttachSheetRow(
                        icon = Icons.Default.Terminal,
                        title = "Shell Terminal",
                        subtitle = "Run bash commands in the guest sandbox",
                    ) {
                        showAttachSheet = false
                        onOpenShell()
                    }
                    if (hasWebPreview) {
                        HorizontalDivider(color = ForgeGlass.Hairline)
                        AttachSheetRow(
                            icon = Icons.Default.PlayArrow,
                            title = "Web Preview",
                            subtitle = "Open live embedded browser preview",
                        ) {
                            showAttachSheet = false
                            onOpenPreview()
                        }
                    }
                    if (isAndroidProject || androidBuildRunning) {
                        HorizontalDivider(color = ForgeGlass.Hairline)
                        AttachSheetRow(
                            icon = Icons.Default.Android,
                            title = "APK Builder",
                            subtitle = if (androidBuildRunning) "Gradle build running…" else "Build & install debug APK",
                        ) {
                            showAttachSheet = false
                            onOpenBuild()
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // Queued follow-up tray above composer while task or build runs
        AnimatedVisibility(visible = queuedFollowUps.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                queuedFollowUps.take(3).forEach { followUp ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(15.dp))
                            .background(ForgeGlass.GlassHigh)
                            .border(0.7.dp, ForgeGlass.Hairline, RoundedCornerShape(15.dp))
                            .padding(start = 12.dp, end = 6.dp, top = 7.dp, bottom = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                followUp.prompt,
                                fontSize = 12.5.sp,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                buildString {
                                    append("Queued")
                                    if (followUp.attachments.isNotEmpty()) {
                                        append(" · ${followUp.attachments.size} file")
                                        if (followUp.attachments.size > 1) append("s")
                                    }
                                },
                                fontSize = 10.5.sp,
                                color = ForgeGlass.Muted,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .glassPress {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSteerFollowUp(followUp.id)
                                }
                                .clip(CircleShape)
                                .background(Color.White)
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                        ) {
                            Text("Steer", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Color.Black)
                        }
                        IconButton(
                            onClick = { onRemoveFollowUp(followUp.id) },
                            modifier = Modifier.size(28.dp),
                        ) {
                            Icon(Icons.Default.Delete, "Remove queued", tint = ForgeGlass.Muted, modifier = Modifier.size(15.dp))
                        }
                    }
                }
            }
        }

        // Main Pure B&W Frosted Composer
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .clip(RoundedCornerShape(26.dp))
                .background(ForgeGlass.GlassHigh)
                .border(0.8.dp, if (canSend) Color.White.copy(alpha = 0.28f) else ForgeGlass.Hairline, RoundedCornerShape(26.dp))
                .padding(start = 10.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Inline Pending Attachments strip
            AnimatedVisibility(visible = pendingAttachments.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 2.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    pendingAttachments.forEach { attachment ->
                        ForgeAttachmentChip(
                            attachment = attachment,
                            onOpen = { onOpenAttachment(attachment) },
                            onRemove = { onRemoveAttachment(attachment.id) },
                        )
                    }
                }
            }

            // Input Row: + Attach | BasicTextField | Stop / Send
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .glassPress(pressedScale = 0.92f) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            showAttachSheet = true
                        }
                        .clip(CircleShape)
                        .background(Color(0xFF2C2C2E))
                        .border(0.6.dp, ForgeGlass.Hairline, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Default.Add,
                        contentDescription = "Add files or tools",
                        tint = Color.White,
                        modifier = Modifier.size(19.dp),
                    )
                }

                BasicTextField(
                    value = input,
                    onValueChange = onInputChange,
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
                                when {
                                    busy -> "Queue follow-up…"
                                    pendingAttachments.isNotEmpty() -> "Ask about attached files…"
                                    else -> "Build anything…"
                                },
                                fontSize = 15.5.sp,
                                color = ForgeGlass.Subtle,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        inner()
                    },
                )

                // Show Stop + Queue while running with text; otherwise smooth single button.
                if (isRunning && canSend) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .glassPress(pressedScale = 0.92f) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onStop()
                            }
                            .clip(CircleShape)
                            .background(Color(0xFF2C2C2E))
                            .border(0.7.dp, Color.White.copy(alpha = 0.35f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Default.Stop, "Stop", tint = Color.White, modifier = Modifier.size(16.dp))
                    }
                }

                AnimatedContent(
                    targetState = Pair(isRunning && !canSend, canSend),
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "composer-action",
                ) { (showStop, enabled) ->
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .glassPress(enabled = showStop || enabled, pressedScale = 0.92f) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                if (showStop) onStop() else onSend(input)
                            }
                            .clip(CircleShape)
                            .background(if (showStop || enabled) Color.White else Color(0xFF2C2C2E)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (showStop) Icons.Default.Stop else Icons.Default.ArrowUpward,
                            contentDescription = if (showStop) "Stop" else if (busy) "Queue" else "Send",
                            tint = if (showStop || enabled) Color.Black else ForgeGlass.Subtle,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            // Scrollable Above-Keyboard Accessory Strip (stays pinned over IME!)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                GlassChip(
                    label = if (switchingMode) "…" else if (usingFreeLlm) "FreeLLM" else "Google",
                    selected = usingFreeLlm,
                ) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onToggleTokenMode()
                }
                if (!usingFreeLlm) {
                    GlassChip(agyEffort.ifBlank { "med" }, false) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onCycleEffort()
                    }
                }
                GlassChip(
                    label = if (pendingAttachments.isNotEmpty()) "Files (${pendingAttachments.size})" else "Attach",
                    selected = pendingAttachments.isNotEmpty(),
                ) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onEnsureActiveProject()
                    filesLauncher.launch(CHAT_ATTACH_MIMES)
                }
                GlassChip("Camera", false) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    launchCamera()
                }
                if (hasActiveProject) {
                    GlassChip("Browse", false) { onOpenFiles() }
                }
                GlassChip("GitHub", githubActive) { onOpenGitHub() }
                GlassChip("Shell", false) { onOpenShell() }
            }
        }
    }
}

@Composable
internal fun ForgeAttachmentChip(
    attachment: ChatAttachment,
    onOpen: () -> Unit,
    onRemove: (() -> Unit)?,
) {
    val isImage = attachment.mimeType.startsWith("image/", ignoreCase = true)
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF1C1C1E))
            .border(0.6.dp, ForgeGlass.Hairline, RoundedCornerShape(12.dp))
            .clickable(onClick = onOpen)
            .padding(start = 8.dp, end = if (onRemove == null) 9.dp else 4.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            if (isImage) Icons.Default.Image else Icons.Default.Description,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(15.dp),
        )
        Column(modifier = Modifier.widthIn(max = 140.dp)) {
            Text(
                attachment.displayName,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                ForgeWorkspaceIntel.formatBytes(attachment.sizeBytes),
                fontFamily = FontFamily.Monospace,
                fontSize = 9.5.sp,
                color = ForgeGlass.Muted,
                maxLines = 1,
            )
        }
        if (onRemove != null) {
            IconButton(onClick = onRemove, modifier = Modifier.size(22.dp)) {
                Icon(Icons.Default.Close, "Remove", tint = ForgeGlass.Muted, modifier = Modifier.size(13.dp))
            }
        }
    }
}

@Composable
private fun AttachGridTile(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier = modifier
            .glassPress(enabled = enabled, pressedScale = 0.95f, onClick = onClick)
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF1C1C1E))
            .border(0.7.dp, ForgeGlass.Hairline, RoundedCornerShape(18.dp))
            .padding(vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Icon(icon, label, tint = if (enabled) Color.White else ForgeGlass.Subtle, modifier = Modifier.size(22.dp))
        Text(
            label,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (enabled) Color.White else ForgeGlass.Subtle,
            maxLines = 1,
        )
    }
}

@Composable
private fun AttachSheetRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 15.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icon, null, tint = if (enabled) Color.White else ForgeGlass.Subtle, modifier = Modifier.size(19.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                title,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = if (enabled) Color.White else ForgeGlass.Subtle,
                maxLines = 1,
            )
            Text(
                subtitle,
                fontSize = 11.5.sp,
                color = ForgeGlass.Muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Creates an ephemeral file inside cache/camera/ backed by FileProvider (`${applicationId}.files`). */
private fun createForgeCameraPhotoUri(context: Context): Uri {
    val folder = File(context.cacheDir, "camera").apply { mkdirs() }
    val staleBefore = System.currentTimeMillis() - 60L * 60L * 1000L
    folder.listFiles()?.filter { it.lastModified() < staleBefore }?.forEach { it.delete() }
    val file = File(folder, "photo-${SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())}.jpg")
    return FileProvider.getUriForFile(context, "${context.packageName}.files", file)
}
