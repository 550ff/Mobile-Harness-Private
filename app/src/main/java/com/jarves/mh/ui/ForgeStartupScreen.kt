package com.jarves.mh.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarves.mh.data.AppPreferences
import com.jarves.mh.model.AgentKind
import com.jarves.mh.model.DevStack
import com.jarves.mh.runtime.ForgeInstallPhase
import com.jarves.mh.runtime.ForgeMcpPluginManager
import com.jarves.mh.runtime.ForgeRuntimeManager
import com.jarves.mh.runtime.ForgeWorkspaceIntel
import com.jarves.mh.runtime.RuntimeInstaller
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Pure OLED black & white iOS first-launch setup:
 * - Installs Core + Antigravity CLI.
 * - Includes Android APK Tools (JDK 17, SDK 36, Gradle, offline Maven) right in first setup
 *   so users can compile native APKs immediately without PWA fallbacks.
 */
@Composable
internal fun ForgeStartupScreen(
    viewModel: MainViewModel,
    onReady: () -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val install by ForgeRuntimeManager.installState.collectAsState()
    val runtime by ForgeRuntimeManager.runtimeState.collectAsState()

    var inspected by remember { mutableStateOf(false) }
    var includeAndroid by rememberSaveable { mutableStateOf(true) }
    var includePython by rememberSaveable { mutableStateOf(false) }
    var chainingStacks by remember { mutableStateOf(false) }
    var stackStageLabel by remember { mutableStateOf("") }
    var stackProgress by remember { mutableFloatStateOf(0f) }
    var stackDownloaded by remember { mutableLongStateOf(0L) }
    var stackTotal by remember { mutableLongStateOf(0L) }
    var localError by remember { mutableStateOf<String?>(null) }

    val isWorking = chainingStacks ||
        install.phase == ForgeInstallPhase.DOWNLOADING ||
        install.phase == ForgeInstallPhase.EXTRACTING ||
        install.phase == ForgeInstallPhase.DONE

    DisposableEffect(isWorking) {
        view.keepScreenOn = isWorking
        onDispose { view.keepScreenOn = false }
    }

    LaunchedEffect(Unit) {
        val status = withContext(Dispatchers.IO) { ForgeRuntimeManager.inspect(context) }
        if (status.freeStorageBytes in 1L..1_800_000_000L) {
            includeAndroid = false
        }
        inspected = true
        if (status.coreReady) {
            delay(260L)
            AppPreferences(context).apply {
                initialLanguageSelected = true
                backgroundSetupComplete = true
                runtimeSetupComplete = true
                onboardingComplete = true
            }
            onReady()
        }
    }

    fun startSetup() {
        localError = null
        ForgeRuntimeManager.clearError()
        val wantAndroid = includeAndroid
        val wantPython = includePython
        scope.launch {
            val result = ForgeRuntimeManager.setupCoreAndAgent(context, AgentKind.ANTIGRAVITY)
            if (result.isFailure) {
                localError = result.exceptionOrNull()?.message?.take(120) ?: "Setup failed"
                return@launch
            }

            val prefs = AppPreferences(context)
            prefs.apply {
                initialLanguageSelected = true
                backgroundSetupComplete = true
                runtimeSetupComplete = true
                onboardingComplete = true
            }

            // Chain selected toolchains directly during first setup.
            val stacks = buildList<DevStack> {
                if (wantAndroid) add(DevStack.ANDROID)
                if (wantPython) add(DevStack.PYTHON)
            }
            if (stacks.isNotEmpty()) {
                chainingStacks = true
                val installer = RuntimeInstaller(context)
                for (stack in stacks) {
                    stackStageLabel = if (stack == DevStack.ANDROID) "ANDROID" else "PYTHON"
                    stackProgress = 0.05f
                    stackDownloaded = 0L
                    stackTotal = 0L
                    val stackRes = withContext(Dispatchers.IO) {
                        runCatching {
                            installer.ensureStackInstalled(stack) { p ->
                                stackProgress = p.fraction.coerceIn(0f, 1f)
                                stackDownloaded = p.downloadedBytes ?: stackDownloaded
                                stackTotal = p.totalBytes ?: stackTotal
                            }
                        }
                    }
                    if (stackRes.isFailure) {
                        // Core + AGY succeeded; continue into app and let auto-env retry on demand.
                        localError = null
                    }
                }
                chainingStacks = false
            }

            withContext(Dispatchers.IO) { ForgeMcpPluginManager.syncToRuntimes(context) }
            viewModel.retryStartup()
            viewModel.selectAgent(AgentKind.ANTIGRAVITY)
            viewModel.skipOnboarding()
            delay(180L)
            onReady()
        }
    }

    ForgeGlassBackdrop {
        AnimatedContent(
            targetState = when {
                !inspected || runtime.coreReady -> "SPLASH"
                isWorking -> "PROGRESS"
                else -> "SETUP"
            },
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "bw-startup",
        ) { mode ->
            when (mode) {
                "SPLASH" -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(18.dp),
                        ) {
                            AntigravityLogoMark(size = 76.dp)
                            Text(
                                "Antigravity",
                                fontSize = 34.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.9).sp,
                                color = Color.White,
                            )
                        }
                    }
                }

                "PROGRESS" -> {
                    val activeFraction = if (chainingStacks) stackProgress else install.fraction
                    val activeLabel = if (chainingStacks) stackStageLabel else install.stageLabel.ifBlank { "SYNC" }
                    val activeDown = if (chainingStacks) stackDownloaded else install.downloadedBytes
                    val activeTotal = if (chainingStacks) stackTotal else install.totalBytes
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .navigationBarsPadding()
                            .padding(horizontal = 24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(32.dp),
                        ) {
                            RadialProgressOrb(
                                progress = activeFraction,
                                stageLabel = activeLabel,
                                indeterminate = !chainingStacks && install.phase == ForgeInstallPhase.EXTRACTING,
                                size = 216.dp,
                            )
                            GlassPanel(
                                modifier = Modifier.fillMaxWidth(),
                                cornerRadius = 22.dp,
                                elevated = true,
                                contentPadding = 18.dp,
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    StartupStat(
                                        label = "SIZE",
                                        value = if (activeTotal > 0L) {
                                            "${ForgeWorkspaceIntel.formatBytes(activeDown)} / ${ForgeWorkspaceIntel.formatBytes(activeTotal)}"
                                        } else if (activeDown > 0L) {
                                            ForgeWorkspaceIntel.formatBytes(activeDown)
                                        } else {
                                            "…"
                                        },
                                    )
                                    StartupStat(
                                        label = if (chainingStacks) "STAGE" else "SPEED",
                                        value = when {
                                            chainingStacks -> activeLabel
                                            install.bytesPerSecond > 0L -> "${ForgeWorkspaceIntel.formatBytes(install.bytesPerSecond)}/s"
                                            install.phase == ForgeInstallPhase.EXTRACTING -> "Unpack"
                                            else -> "…"
                                        },
                                    )
                                }
                            }
                        }
                    }
                }

                else -> {
                    val estMb = 159 + (if (includeAndroid) 570 else 0) + (if (includePython) 55 else 0)
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .navigationBarsPadding()
                            .padding(horizontal = 24.dp, vertical = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Spacer(Modifier.weight(0.55f))
                        AntigravityLogoMark(size = 78.dp)
                        Spacer(Modifier.height(20.dp))
                        Text(
                            "Antigravity",
                            fontSize = 42.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-1.2).sp,
                            color = Color.White,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "On-device studio",
                            fontSize = 15.sp,
                            color = ForgeGlass.Muted,
                        )

                        Spacer(Modifier.weight(0.65f))

                        GlassPanel(
                            modifier = Modifier.fillMaxWidth(),
                            cornerRadius = 22.dp,
                            elevated = true,
                            contentPadding = 0.dp,
                        ) {
                            SetupRow(
                                title = "Core + CLI",
                                meta = "159 MB · Required",
                                checked = true,
                                enabled = false,
                                onCheckedChange = {},
                            )
                            HorizontalDivider(Modifier.padding(start = 16.dp), color = ForgeGlass.Hairline)
                            SetupRow(
                                title = "Android APK Tools",
                                meta = "570 MB · JDK 17, SDK 36, Gradle",
                                checked = includeAndroid,
                                enabled = true,
                                onCheckedChange = { includeAndroid = it },
                            )
                            HorizontalDivider(Modifier.padding(start = 16.dp), color = ForgeGlass.Hairline)
                            SetupRow(
                                title = "Python",
                                meta = "55 MB · pip & venv",
                                checked = includePython,
                                enabled = true,
                                onCheckedChange = { includePython = it },
                            )
                        }

                        Spacer(Modifier.height(14.dp))

                        val errorText = localError ?: install.error
                        if (!errorText.isNullOrBlank()) {
                            GlassPanel(
                                modifier = Modifier.fillMaxWidth(),
                                cornerRadius = 16.dp,
                                accentRim = Color.White,
                                contentPadding = 12.dp,
                            ) {
                                Text(
                                    errorText,
                                    fontSize = 12.5.sp,
                                    color = Color.White,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            Spacer(Modifier.height(12.dp))
                        }

                        GlassActionPill(
                            label = if (errorText != null) "Try Again" else "Set Up · $estMb MB",
                            primary = true,
                            modifier = Modifier.fillMaxWidth(),
                            height = 56.dp,
                            cornerRadius = 28.dp,
                            onClick = { startSetup() },
                        )

                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = "${ForgeWorkspaceIntel.formatBytes(runtime.freeStorageBytes)} free",
                            fontSize = 12.sp,
                            color = ForgeGlass.Subtle,
                        )
                        Spacer(Modifier.height(4.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun SetupRow(
    title: String,
    meta: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
            Text(meta, fontSize = 12.sp, color = ForgeGlass.Muted)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.Black,
                checkedTrackColor = Color.White,
                uncheckedThumbColor = ForgeGlass.Muted,
                uncheckedTrackColor = Color(0xFF2C2C2E),
                disabledCheckedThumbColor = Color.Black,
                disabledCheckedTrackColor = Color.White.copy(alpha = 0.7f),
            ),
        )
    }
}

@Composable
internal fun AntigravityLogoMark(size: Dp = 48.dp) {
    val radius = (size.value * 0.28f).dp
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(radius))
            .background(Color.White)
            .border(0.8.dp, Color.White, RoundedCornerShape(radius)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "A",
            fontSize = (size.value * 0.50f).sp,
            fontWeight = FontWeight.Black,
            color = Color.Black,
        )
    }
}

@Composable
private fun StartupStat(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            label,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.sp,
            color = ForgeGlass.Subtle,
        )
        Text(
            value,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
        )
    }
}
