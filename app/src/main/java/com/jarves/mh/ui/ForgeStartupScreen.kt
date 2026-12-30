package com.jarves.mh.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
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
 * Replaces the verbose 4-screen legacy onboarding with a fast, visual-depth,
 * low-text monochrome launch & parallel setup system.
 */
@Composable
internal fun ForgeStartupScreen(
    viewModel: MainViewModel,
    onReady: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val install by ForgeRuntimeManager.installState.collectAsState()
    val runtime by ForgeRuntimeManager.runtimeState.collectAsState()

    var inspected by remember { mutableStateOf(false) }
    var selectedAgent by rememberSaveable { mutableStateOf(AgentKind.ANTIGRAVITY) }
    var localError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        val status = withContext(Dispatchers.IO) { ForgeRuntimeManager.inspect(context) }
        inspected = true
        if (status.coreReady) {
            // Returning user: crisp 420 ms ambient splash then straight into the app.
            delay(420L)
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
                viewModel.selectAgent(target)
                viewModel.skipOnboarding()
                delay(280L)
                onReady()
            }.onFailure { err ->
                localError = err.message?.take(140) ?: "Setup failed"
            }
        }
    }

    val isWorking = install.phase == ForgeInstallPhase.DOWNLOADING ||
        install.phase == ForgeInstallPhase.EXTRACTING ||
        install.phase == ForgeInstallPhase.DONE

    AmbientDepthBackground(intensity = 0.12f, showDots = true) {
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
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(18.dp),
                        ) {
                            ForgeOrbEmblem(size = 116.dp, pulse = true)
                            Text(
                                "FORGE",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Black,
                                letterSpacing = 6.sp,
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
                            .padding(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(26.dp),
                        ) {
                            RadialProgressOrb(
                                progress = install.fraction,
                                stageLabel = install.stageLabel.ifBlank { "SYNC" },
                                indeterminate = install.phase == ForgeInstallPhase.EXTRACTING,
                                size = 188.dp,
                            )
                            DepthCard(
                                modifier = Modifier.fillMaxWidth(),
                                cornerRadius = 14.dp,
                                contentPadding = 14.dp,
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    TinyStat(
                                        label = "DATA",
                                        value = if (install.totalBytes > 0L) {
                                            "${ForgeWorkspaceIntel.formatBytes(install.downloadedBytes)} / ${ForgeWorkspaceIntel.formatBytes(install.totalBytes)}"
                                        } else {
                                            ForgeWorkspaceIntel.formatBytes(install.downloadedBytes)
                                        },
                                    )
                                    TinyStat(
                                        label = "SPEED",
                                        value = if (install.bytesPerSecond > 0L) {
                                            "${ForgeWorkspaceIntel.formatBytes(install.bytesPerSecond)}/s"
                                        } else {
                                            if (install.phase == ForgeInstallPhase.EXTRACTING) "UNPACK" else "…"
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
                            .padding(horizontal = 22.dp, vertical = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Spacer(Modifier.weight(0.55f))
                        ForgeOrbEmblem(size = 98.dp, pulse = true)
                        Spacer(Modifier.height(18.dp))
                        Text(
                            "FORGE",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 7.sp,
                            color = Color.White,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "ARM64  ·  LOCAL",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            letterSpacing = 2.2.sp,
                            color = Color(0xFF7A7A7A),
                        )

                        Spacer(Modifier.weight(0.65f))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            EngineDepthOption(
                                title = "AGY",
                                subtitle = "Google",
                                sizeTag = "109 MB",
                                selected = selectedAgent == AgentKind.ANTIGRAVITY,
                                modifier = Modifier.weight(1f),
                                onClick = { selectedAgent = AgentKind.ANTIGRAVITY },
                            )
                            EngineDepthOption(
                                title = "FREE API",
                                subtitle = "Local",
                                sizeTag = "180 MB",
                                selected = selectedAgent == AgentKind.CLAUDE_CODE,
                                modifier = Modifier.weight(1f),
                                onClick = { selectedAgent = AgentKind.CLAUDE_CODE },
                            )
                        }

                        Spacer(Modifier.height(14.dp))

                        val errorText = localError ?: install.error
                        if (!errorText.isNullOrBlank()) {
                            DepthCard(
                                modifier = Modifier.fillMaxWidth(),
                                cornerRadius = 10.dp,
                                contentPadding = 10.dp,
                                highlighted = true,
                            ) {
                                Text(
                                    errorText,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.5.sp,
                                    color = Color.White,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            Spacer(Modifier.height(12.dp))
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.White)
                                .clickable { startSetup() },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = if (errorText != null) "RETRY" else "SET UP",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Black,
                                letterSpacing = 2.2.sp,
                                color = Color.Black,
                            )
                        }

                        Spacer(Modifier.height(14.dp))

                        Text(
                            text = ForgeWorkspaceIntel.formatBytes(runtime.freeStorageBytes) + " FREE",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            letterSpacing = 1.4.sp,
                            color = Color(0xFF666666),
                        )
                        Spacer(Modifier.height(6.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun EngineDepthOption(
    title: String,
    subtitle: String,
    sizeTag: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    DepthCard(
        modifier = modifier,
        cornerRadius = 16.dp,
        elevated = true,
        highlighted = selected,
        contentPadding = 16.dp,
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            MonoStatusDot(active = selected, size = 7.dp)
            Text(
                sizeTag,
                fontFamily = FontFamily.Monospace,
                fontSize = 9.5.sp,
                color = if (selected) Color.White else Color(0xFF707070),
            )
        }
        Spacer(Modifier.height(18.dp))
        Text(
            title,
            fontFamily = FontFamily.Monospace,
            fontSize = 15.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = 1.2.sp,
            color = if (selected) Color.White else Color(0xFFB5B5B5),
            maxLines = 1,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            subtitle,
            fontFamily = FontFamily.Monospace,
            fontSize = 10.sp,
            letterSpacing = 0.6.sp,
            color = Color(0xFF737373),
            maxLines = 1,
        )
    }
}

@Composable
private fun TinyStat(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            label,
            fontFamily = FontFamily.Monospace,
            fontSize = 9.sp,
            letterSpacing = 1.2.sp,
            color = Color(0xFF6B6B6B),
        )
        Text(
            value,
            fontFamily = FontFamily.Monospace,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
        )
    }
}
