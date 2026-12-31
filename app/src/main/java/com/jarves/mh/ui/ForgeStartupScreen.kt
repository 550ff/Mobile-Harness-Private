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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarves.mh.data.AppPreferences
import com.jarves.mh.model.AgentKind
import com.jarves.mh.runtime.ForgeInstallPhase
import com.jarves.mh.runtime.ForgeMcpPluginManager
import com.jarves.mh.runtime.ForgeRuntimeManager
import com.jarves.mh.runtime.ForgeWorkspaceIntel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Unified single-agent Antigravity first-launch & splash experience.
 * Installs Core + official Antigravity CLI 1.5.20 in parallel with a glassy frosted aesthetic.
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
    var localError by remember { mutableStateOf<String?>(null) }

    val isWorking = install.phase == ForgeInstallPhase.DOWNLOADING ||
        install.phase == ForgeInstallPhase.EXTRACTING ||
        install.phase == ForgeInstallPhase.DONE

    DisposableEffect(isWorking) {
        view.keepScreenOn = isWorking
        onDispose { view.keepScreenOn = false }
    }

    LaunchedEffect(Unit) {
        val status = withContext(Dispatchers.IO) { ForgeRuntimeManager.inspect(context) }
        inspected = true
        if (status.coreReady) {
            delay(280L)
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
        scope.launch {
            val result = ForgeRuntimeManager.setupCoreAndAgent(context, AgentKind.ANTIGRAVITY)
            result.onSuccess {
                AppPreferences(context).apply {
                    initialLanguageSelected = true
                    backgroundSetupComplete = true
                    runtimeSetupComplete = true
                    onboardingComplete = true
                }
                withContext(Dispatchers.IO) { ForgeMcpPluginManager.syncToRuntimes(context) }
                viewModel.retryStartup()
                viewModel.selectAgent(AgentKind.ANTIGRAVITY)
                viewModel.skipOnboarding()
                delay(200L)
                onReady()
            }.onFailure { err ->
                localError = err.message?.take(120) ?: "Setup failed"
            }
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
            label = "antigravity-startup",
        ) { mode ->
            when (mode) {
                "SPLASH" -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(20.dp),
                        ) {
                            AntigravityLogoMark(size = 72.dp)
                            Text(
                                "Antigravity",
                                fontSize = 34.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = (-0.8).sp,
                                color = ForgeGlass.Ink,
                            )
                        }
                    }
                }

                "PROGRESS" -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .navigationBarsPadding()
                            .padding(horizontal = 24.dp, vertical = 28.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(32.dp),
                        ) {
                            RadialProgressOrb(
                                progress = install.fraction,
                                stageLabel = install.stageLabel.ifBlank { "SYNC" },
                                indeterminate = install.phase == ForgeInstallPhase.EXTRACTING,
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
                                        value = if (install.totalBytes > 0L) {
                                            "${ForgeWorkspaceIntel.formatBytes(install.downloadedBytes)} / ${ForgeWorkspaceIntel.formatBytes(install.totalBytes)}"
                                        } else {
                                            ForgeWorkspaceIntel.formatBytes(install.downloadedBytes)
                                        },
                                    )
                                    StartupStat(
                                        label = "SPEED",
                                        value = if (install.bytesPerSecond > 0L) {
                                            "${ForgeWorkspaceIntel.formatBytes(install.bytesPerSecond)}/s"
                                        } else if (install.phase == ForgeInstallPhase.EXTRACTING) {
                                            "Unpack"
                                        } else {
                                            "···"
                                        },
                                    )
                                }
                            }
                        }
                    }
                }

                else -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .navigationBarsPadding()
                            .padding(horizontal = 24.dp, vertical = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Spacer(Modifier.weight(0.6f))
                        AntigravityLogoMark(size = 76.dp)
                        Spacer(Modifier.height(22.dp))
                        Text(
                            "Antigravity",
                            fontSize = 40.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = (-1.1).sp,
                            color = ForgeGlass.Ink,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Native Android AI Studio",
                            fontSize = 15.sp,
                            color = ForgeGlass.Muted,
                        )

                        Spacer(Modifier.weight(0.65f))

                        GlassPanel(
                            modifier = Modifier.fillMaxWidth(),
                            cornerRadius = 20.dp,
                            elevated = true,
                            contentPadding = 16.dp,
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Antigravity CLI v1.5.20", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = ForgeGlass.Ink)
                                    Text("159 MB", fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = ForgeGlass.Muted)
                                }
                                Text(
                                    "Google OAuth · FreeLLMAPI one-click switch · Remote GitHub MCP · On-device APK builder",
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp,
                                    color = ForgeGlass.Muted,
                                )
                            }
                        }

                        Spacer(Modifier.height(14.dp))

                        val errorText = localError ?: install.error
                        if (!errorText.isNullOrBlank()) {
                            GlassPanel(
                                modifier = Modifier.fillMaxWidth(),
                                cornerRadius = 16.dp,
                                accentRim = ForgeGlass.Red,
                                contentPadding = 12.dp,
                            ) {
                                Text(
                                    errorText,
                                    fontSize = 12.5.sp,
                                    color = ForgeGlass.Ink,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            Spacer(Modifier.height(12.dp))
                        }

                        GlassActionPill(
                            label = if (errorText != null) "Try Again" else "Get Started",
                            primary = true,
                            modifier = Modifier.fillMaxWidth(),
                            height = 54.dp,
                            cornerRadius = 16.dp,
                            onClick = { startSetup() },
                        )

                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = "${ForgeWorkspaceIntel.formatBytes(runtime.freeStorageBytes)} free",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.5.sp,
                            color = ForgeGlass.Subtle,
                        )
                        Spacer(Modifier.height(6.dp))
                    }
                }
            }
        }
    }
}

@Composable
internal fun AntigravityLogoMark(size: androidx.compose.ui.unit.Dp = 48.dp) {
    val radius = (size.value * 0.28f).dp
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(radius))
            .background(Brush.verticalGradient(listOf(ForgeGlass.Pearl, ForgeGlass.PearlBottom)))
            .border(1.dp, Color.White.copy(alpha = 0.85f), RoundedCornerShape(radius)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "A",
            fontSize = (size.value * 0.50f).sp,
            fontWeight = FontWeight.Black,
            color = ForgeGlass.PearlInk,
        )
    }
}

@Composable
private fun StartupStat(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            label,
            fontFamily = FontFamily.Monospace,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.sp,
            color = ForgeGlass.Subtle,
        )
        Text(
            value,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = ForgeGlass.Ink,
        )
    }
}
