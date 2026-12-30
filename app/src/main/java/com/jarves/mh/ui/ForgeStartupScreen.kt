package com.jarves.mh.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarves.mh.data.AppPreferences
import com.jarves.mh.model.AgentKind
import com.jarves.mh.runtime.ForgeInstallPhase
import com.jarves.mh.runtime.ForgeRuntimeManager
import com.jarves.mh.runtime.ForgeWorkspaceIntel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * iOS-inspired minimal startup & parallel setup screen:
 * Big letters, ultra-few words, tactile depth cards, keep-screen-on safety,
 * and automatic MainViewModel synchronization once installed.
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
    var selectedAgent by rememberSaveable { mutableStateOf(AgentKind.ANTIGRAVITY) }
    var localError by remember { mutableStateOf<String?>(null) }

    val isWorking = install.phase == ForgeInstallPhase.DOWNLOADING ||
        install.phase == ForgeInstallPhase.EXTRACTING ||
        install.phase == ForgeInstallPhase.DONE

    // Keep screen awake during setup download/extract so Android doesn't throttle I/O.
    DisposableEffect(isWorking) {
        view.keepScreenOn = isWorking
        onDispose { view.keepScreenOn = false }
    }

    LaunchedEffect(Unit) {
        val status = withContext(Dispatchers.IO) { ForgeRuntimeManager.inspect(context) }
        inspected = true
        if (status.coreReady) {
            delay(360L)
            AppPreferences(context).apply {
                initialLanguageSelected = true
                backgroundSetupComplete = true
                runtimeSetupComplete = true
                onboardingComplete = true
            }
            viewModel.skipOnboarding()
            onReady()
        }
    }

    fun startSetup() {
        localError = null
        ForgeRuntimeManager.clearError()
        val target = selectedAgent
        scope.launch {
            val result = ForgeRuntimeManager.setupCoreAndAgent(context, target)
            result.onSuccess {
                AppPreferences(context).apply {
                    initialLanguageSelected = true
                    backgroundSetupComplete = true
                    runtimeSetupComplete = true
                    onboardingComplete = true
                }
                // Sync MainViewModel with newly extracted runtime & agent markers.
                viewModel.retryStartup()
                viewModel.selectAgent(target)
                viewModel.skipOnboarding()
                delay(240L)
                onReady()
            }.onFailure { err ->
                localError = err.message?.take(120) ?: "Setup failed"
            }
        }
    }

    AmbientDepthBackground(intensity = 0.11f, showDots = false) {
        AnimatedContent(
            targetState = when {
                !inspected || runtime.coreReady -> "SPLASH"
                isWorking -> "PROGRESS"
                else -> "CHOOSE"
            },
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "forge-startup",
        ) { mode ->
            when (mode) {
                "SPLASH" -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(22.dp),
                        ) {
                            ForgeOrbEmblem(size = 124.dp, pulse = true)
                            Text(
                                "Forge",
                                fontSize = 36.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.8).sp,
                                color = Color.White,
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
                                size = 220.dp,
                            )
                            DepthCard(
                                modifier = Modifier.fillMaxWidth(),
                                cornerRadius = 22.dp,
                                elevated = true,
                                contentPadding = 20.dp,
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    BigProgressStat(
                                        label = "SIZE",
                                        value = if (install.totalBytes > 0L) {
                                            "${ForgeWorkspaceIntel.formatBytes(install.downloadedBytes)} / ${ForgeWorkspaceIntel.formatBytes(install.totalBytes)}"
                                        } else {
                                            ForgeWorkspaceIntel.formatBytes(install.downloadedBytes)
                                        },
                                    )
                                    BigProgressStat(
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
                        Spacer(Modifier.weight(0.55f))
                        ForgeOrbEmblem(size = 108.dp, pulse = true)
                        Spacer(Modifier.height(22.dp))
                        Text(
                            "Forge",
                            fontSize = 44.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-1.2).sp,
                            color = Color.White,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Local AI Studio",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color(0xFF8E8E93),
                        )

                        Spacer(Modifier.weight(0.70f))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            BigEngineCard(
                                title = "AGY",
                                tag = "Google",
                                size = "114 MB",
                                selected = selectedAgent == AgentKind.ANTIGRAVITY,
                                modifier = Modifier.weight(1f),
                                onClick = { selectedAgent = AgentKind.ANTIGRAVITY },
                            )
                            BigEngineCard(
                                title = "Free",
                                tag = "Local",
                                size = "189 MB",
                                selected = selectedAgent == AgentKind.CLAUDE_CODE,
                                modifier = Modifier.weight(1f),
                                onClick = { selectedAgent = AgentKind.CLAUDE_CODE },
                            )
                        }

                        Spacer(Modifier.height(16.dp))

                        val errorText = localError ?: install.error
                        if (!errorText.isNullOrBlank()) {
                            DepthCard(
                                modifier = Modifier.fillMaxWidth(),
                                cornerRadius = 16.dp,
                                contentPadding = 14.dp,
                                highlighted = true,
                            ) {
                                Text(
                                    errorText,
                                    fontSize = 13.sp,
                                    color = Color.White,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            Spacer(Modifier.height(14.dp))
                        }

                        IosPrimaryPill(
                            label = if (errorText != null) "Try Again" else "Start",
                            modifier = Modifier.fillMaxWidth(),
                            height = 58.dp,
                            onClick = { startSetup() },
                        )

                        Spacer(Modifier.height(14.dp))

                        Text(
                            text = "${ForgeWorkspaceIntel.formatBytes(runtime.freeStorageBytes)} free",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color(0xFF636366),
                        )
                        Spacer(Modifier.height(6.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun BigEngineCard(
    title: String,
    tag: String,
    size: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    DepthCard(
        modifier = modifier.height(142.dp),
        cornerRadius = 24.dp,
        elevated = true,
        highlighted = selected,
        contentPadding = 18.dp,
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            MonoStatusDot(active = selected, size = 9.dp)
            Text(
                size,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (selected) Color.White else Color(0xFF636366),
            )
        }
        Spacer(Modifier.weight(1f))
        Text(
            title,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.6).sp,
            color = if (selected) Color.White else Color(0xFFAEAEB2),
            maxLines = 1,
        )
        Text(
            tag,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = Color(0xFF8E8E93),
            maxLines = 1,
        )
    }
}

@Composable
private fun BigProgressStat(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            label,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.sp,
            color = Color(0xFF636366),
        )
        Text(
            value,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.2).sp,
            color = Color.White,
        )
    }
}
