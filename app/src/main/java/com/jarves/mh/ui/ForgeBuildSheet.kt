package com.jarves.mh.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.Launch
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.jarves.mh.model.DevStack
import com.jarves.mh.runtime.AndroidAction
import com.jarves.mh.runtime.AndroidBuildPhase
import com.jarves.mh.runtime.AndroidBuildStage
import com.jarves.mh.runtime.ForgeWorkspaceIntel

/** Pure OLED black & white iOS one-tap Android APK Build & Install sheet. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ForgeBuildSheet(
    state: AppUiState,
    viewModel: MainViewModel,
    projectDetected: Boolean,
    onToast: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var showLog by remember { mutableStateOf(state.androidBuildPhase == AndroidBuildPhase.FAILED) }
    var canInstallApps by remember { mutableStateOf(context.packageManager.canRequestPackageInstalls()) }
    var pendingActionAfterPermission by remember { mutableStateOf<AndroidAction?>(null) }

    val installPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) {
        val allowed = context.packageManager.canRequestPackageInstalls()
        canInstallApps = allowed
        if (allowed) {
            pendingActionAfterPermission?.let { action -> viewModel.performAndroidAction(action) }
        } else {
            onToast("Allow app installs to install APKs")
        }
        pendingActionAfterPermission = null
    }

    val saveApkLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/vnd.android.package-archive"),
    ) { uri ->
        if (uri != null) viewModel.saveAndroidApk(uri)
    }

    LaunchedEffect(Unit) {
        canInstallApps = context.packageManager.canRequestPackageInstalls()
        viewModel.refreshAndroidDashboard()
    }

    LaunchedEffect(state.androidBuildPhase) {
        if (state.androidBuildPhase == AndroidBuildPhase.FAILED) showLog = true
    }

    fun trigger(action: AndroidAction) {
        val needsPerm = action == AndroidAction.BUILD_AND_RUN ||
            action == AndroidAction.INSTALL ||
            action == AndroidAction.RUN
        if (needsPerm && !context.packageManager.canRequestPackageInstalls()) {
            pendingActionAfterPermission = action
            installPermLauncher.launch(
                Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}"),
                ),
            )
        } else {
            viewModel.performAndroidAction(action)
        }
    }

    val toolsInstalled = DevStack.ANDROID in state.installedDevStacks
    val toolsInstalling = state.devStackInstalling == DevStack.ANDROID
    val building = state.androidBuildRunning
    val apk = state.androidApkInfo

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
                .heightIn(max = 650.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(ForgeGlass.GlassHigh)
                        .border(0.8.dp, ForgeGlass.Hairline, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Default.Android, null, tint = Color.White, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Android APK", fontSize = 21.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    Text(
                        state.androidBuildMessage ?: if (toolsInstalled) "Ready to build" else "Setup required",
                        fontSize = 12.sp,
                        color = ForgeGlass.Muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (building) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = Color.White)
                } else {
                    IconButton(onClick = { viewModel.refreshAndroidDashboard() }, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Default.Refresh, "Refresh", tint = ForgeGlass.Muted, modifier = Modifier.size(18.dp))
                    }
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Default.Close, "Close", tint = ForgeGlass.Muted, modifier = Modifier.size(18.dp))
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ReadinessBadge("SDK", toolsInstalled, Modifier.weight(1f))
                ReadinessBadge("Source", projectDetected, Modifier.weight(1f))
                ReadinessBadge("Perm", canInstallApps, Modifier.weight(1f))
            }

            if (!toolsInstalled) {
                GlassPanel(elevated = true, contentPadding = 15.dp) {
                    Text(
                        if (toolsInstalling) "Installing SDK…" else "Install Android Tools",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        state.devStackMessage ?: "JDK 17 · SDK 36 · Gradle 8.14.3",
                        fontSize = 12.sp,
                        color = ForgeGlass.Muted,
                    )
                    Spacer(Modifier.height(10.dp))
                    if (toolsInstalling) {
                        LinearProgressIndicator(
                            progress = { state.devStackProgress.coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape),
                            color = Color.White,
                            trackColor = Color(0xFF2C2C2E),
                        )
                    } else {
                        GlassActionPill(
                            label = "Install · 570 MB",
                            primary = true,
                            modifier = Modifier.fillMaxWidth(),
                            enabled = state.devStackInstalling == null,
                            leading = { Icon(Icons.Default.Download, null, tint = Color.Black, modifier = Modifier.size(16.dp)) },
                            onClick = { viewModel.installDevStack(DevStack.ANDROID) },
                        )
                    }
                }
            }

            if (!canInstallApps) {
                GlassPanel(elevated = false, contentPadding = 12.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Default.Warning, null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Allow app installs", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                            Text("Opens Android installer directly.", fontSize = 11.5.sp, color = ForgeGlass.Muted)
                        }
                        GlassActionPill(
                            label = "Allow",
                            primary = false,
                            height = 36.dp,
                            onClick = {
                                installPermLauncher.launch(
                                    Intent(
                                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                        Uri.parse("package:${context.packageName}"),
                                    ),
                                )
                            },
                        )
                    }
                }
            }

            GlassPanel(elevated = true, contentPadding = 15.dp) {
                if (building) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text(stageTitle(state.androidBuildStage), fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                        Text("Gradle", fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = ForgeGlass.Muted)
                    }
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().height(3.dp).clip(CircleShape),
                        color = Color.White,
                        trackColor = Color(0xFF2C2C2E),
                    )
                    Spacer(Modifier.height(10.dp))
                    GlassActionPill(
                        label = "Cancel",
                        primary = false,
                        modifier = Modifier.fillMaxWidth(),
                        leading = { Icon(Icons.Default.Stop, null, tint = Color.White, modifier = Modifier.size(16.dp)) },
                        onClick = { viewModel.cancelAndroidBuild() },
                    )
                } else {
                    GlassActionPill(
                        label = if (state.androidBuildPhase == AndroidBuildPhase.FAILED) "Retry Build" else "Build & Install",
                        primary = true,
                        modifier = Modifier.fillMaxWidth(),
                        height = 48.dp,
                        enabled = toolsInstalled && projectDetected && !state.isRunning,
                        leading = { Icon(Icons.Default.Launch, null, tint = Color.Black, modifier = Modifier.size(17.dp)) },
                        onClick = { trigger(AndroidAction.BUILD_AND_RUN) },
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlassActionPill(
                            label = "Build",
                            primary = false,
                            modifier = Modifier.weight(1f),
                            enabled = toolsInstalled && projectDetected && !state.isRunning,
                            leading = { Icon(Icons.Default.Build, null, tint = Color.White, modifier = Modifier.size(15.dp)) },
                            onClick = { trigger(AndroidAction.FORCE_BUILD) },
                        )
                        GlassActionPill(
                            label = "Install",
                            primary = false,
                            modifier = Modifier.weight(1f),
                            enabled = apk != null,
                            leading = { Icon(Icons.Default.InstallMobile, null, tint = Color.White, modifier = Modifier.size(15.dp)) },
                            onClick = { trigger(AndroidAction.INSTALL) },
                        )
                        GlassActionPill(
                            label = "Clean",
                            primary = false,
                            enabled = toolsInstalled && projectDetected && !state.isRunning,
                            onClick = { viewModel.cleanAndroidProject() },
                        )
                    }
                }
            }

            apk?.let { info ->
                GlassPanel(elevated = false, contentPadding = 14.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(info.fileName, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${ForgeWorkspaceIntel.formatBytes(info.sizeBytes)} · ${info.packageName ?: "unknown"}",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                color = ForgeGlass.Muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (info.installedMatches) {
                            Text("Installed", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlassChip("Launch", selected = false) { trigger(AndroidAction.RUN) }
                        GlassChip("Share", selected = false) { viewModel.shareAndroidApk() }
                        GlassChip("Save", selected = false) { saveApkLauncher.launch(info.fileName) }
                        if (info.installed) {
                            GlassChip("Info", selected = false) { viewModel.openInstalledAndroidAppDetails() }
                            GlassChip("Uninstall", selected = false) { viewModel.uninstallAndroidApp() }
                        }
                    }
                }
            }

            if (state.androidBuildIssues.isNotEmpty()) {
                Text("Issues", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = ForgeGlass.Muted)
                state.androidBuildIssues.take(6).forEach { issue ->
                    GlassPanel(elevated = false, contentPadding = 12.dp) {
                        Text(issue.detail, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = Color.White)
                        issue.filePath?.let { path ->
                            Spacer(Modifier.height(2.dp))
                            Text(path + (issue.line?.let { ":$it" }.orEmpty()), fontFamily = FontFamily.Monospace, fontSize = 10.sp, color = ForgeGlass.Muted)
                        }
                    }
                }
            }

            if (state.androidBuildLog.isNotBlank()) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        if (showLog) "Hide log" else "Show log",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White,
                        modifier = Modifier.clickable { showLog = !showLog }.padding(vertical = 4.dp),
                    )
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                clipboard.setText(AnnotatedString(state.androidBuildLog))
                                onToast("Build log copied")
                            }
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(Icons.Default.ContentCopy, null, tint = ForgeGlass.Muted, modifier = Modifier.size(13.dp))
                        Text("Copy", fontSize = 11.5.sp, color = ForgeGlass.Muted)
                    }
                }
                AnimatedVisibility(visible = showLog) {
                    val scroll = rememberScrollState()
                    LaunchedEffect(state.androidBuildLog.length) { scroll.scrollTo(scroll.maxValue) }
                    SelectionContainer {
                        Text(
                            state.androidBuildLog,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 90.dp, max = 220.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.Black)
                                .border(0.7.dp, ForgeGlass.Hairline, RoundedCornerShape(12.dp))
                                .verticalScroll(scroll)
                                .padding(10.dp),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            lineHeight = 14.sp,
                            color = Color(0xFFD1D1D6),
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
        }
    }
}

/** Shared pure B&W Dev Stacks manager (Android, Python, PHP, C/C++). */
@Composable
internal fun ForgeDevStacksPanel(
    state: AppUiState,
    onInstall: (DevStack) -> Unit,
    onRemove: (DevStack) -> Unit,
) {
    GlassPanel(elevated = true, contentPadding = 0.dp) {
        val optionalStacks = remember {
            listOf(DevStack.ANDROID, DevStack.PYTHON, DevStack.PHP, DevStack.CPP)
        }
        optionalStacks.forEachIndexed { idx, stack ->
            val installed = stack in state.installedDevStacks
            val busy = state.devStackInstalling == stack
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stack.label, fontSize = 14.5.sp, fontWeight = FontWeight.Medium, color = Color.White)
                        Text(
                            stack.installsSummary,
                            fontSize = 11.5.sp,
                            color = ForgeGlass.Muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    when {
                        busy -> Text(
                            "${(state.devStackProgress * 100f).toInt().coerceIn(0, 100)}%",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                        )
                        installed -> GlassChip("Remove", selected = false, dotColor = Color.White) {
                            if (state.devStackInstalling == null) onRemove(stack)
                        }
                        else -> GlassChip("Install", selected = true) {
                            if (state.devStackInstalling == null) onInstall(stack)
                        }
                    }
                }
                if (busy) {
                    LinearProgressIndicator(
                        progress = { state.devStackProgress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(3.dp).clip(CircleShape),
                        color = Color.White,
                        trackColor = Color(0xFF2C2C2E),
                    )
                }
            }
            if (idx != optionalStacks.lastIndex) HorizontalDivider(color = ForgeGlass.Hairline)
        }
    }
}

@Composable
private fun ReadinessBadge(label: String, ok: Boolean, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(if (ok) Color.White else ForgeGlass.GlassHigh)
            .border(0.7.dp, if (ok) Color.White else ForgeGlass.Hairline, CircleShape)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(
            if (ok) Icons.Default.Check else Icons.Default.Info,
            contentDescription = null,
            tint = if (ok) Color.Black else ForgeGlass.Muted,
            modifier = Modifier.size(13.dp),
        )
        Spacer(Modifier.width(4.dp))
        Text(
            label,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (ok) Color.Black else ForgeGlass.Muted,
            maxLines = 1,
        )
    }
}

private fun stageTitle(stage: AndroidBuildStage): String = when (stage) {
    AndroidBuildStage.IDLE -> "Ready"
    AndroidBuildStage.PREPARING -> "Preparing…"
    AndroidBuildStage.RESOLVING -> "Resolving…"
    AndroidBuildStage.COMPILING -> "Compiling…"
    AndroidBuildStage.RESOURCES -> "Resources…"
    AndroidBuildStage.PACKAGING -> "Packaging…"
    AndroidBuildStage.FINDING_APK -> "Locating APK…"
    AndroidBuildStage.INSTALLING -> "Installing…"
    AndroidBuildStage.LAUNCHING -> "Launching…"
    AndroidBuildStage.COMPLETE -> "Done"
    AndroidBuildStage.FAILED -> "Failed"
    AndroidBuildStage.CANCELLING -> "Cancelling…"
    AndroidBuildStage.CANCELLED -> "Cancelled"
}
