package com.jarves.mh.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarves.mh.model.AgentKind
import com.jarves.mh.model.ProviderKind
import com.jarves.mh.runtime.AgyLiveUsageReport
import com.jarves.mh.runtime.AgyQuotaBucket
import com.jarves.mh.runtime.AgyQuotaHealth
import com.jarves.mh.runtime.AntigravityAuthStatus
import com.jarves.mh.runtime.ForgeInstallPhase
import com.jarves.mh.runtime.ForgeMcpPluginManager
import com.jarves.mh.runtime.ForgeRuntimeManager
import com.jarves.mh.runtime.ForgeUsageMonitor
import com.jarves.mh.runtime.ForgeWorkspaceIntel
import com.jarves.mh.runtime.FreeLlmApiController
import com.jarves.mh.runtime.FreeLlmApiPhase
import com.jarves.mh.runtime.FreeLlmApiRuntimeConfig
import com.jarves.mh.runtime.FreeLlmApiService
import com.jarves.mh.runtime.FreeLlmLiveUsageReport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Pure OLED black & white iOS Account & Live Quota sheet.
 * Displays real Antigravity `/usage` quota bars + reset countdowns (never model lists)
 * and live determinate FreeLLMAPI installation/gateway telemetry.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ForgeUsageSheet(
    state: AppUiState,
    viewModel: MainViewModel,
    agyReport: AgyLiveUsageReport,
    freeReport: FreeLlmLiveUsageReport,
    sessionTokensUsed: Long,
    sessionTurns: Int,
    switchingMode: Boolean,
    refreshingQuota: Boolean = false,
    onRefreshQuota: () -> Unit,
    onSwitchToGoogle: () -> Unit,
    onSwitchToFreeLlm: (String?) -> Unit,
    onToast: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val runtime by ForgeRuntimeManager.runtimeState.collectAsState()
    val install by ForgeRuntimeManager.installState.collectAsState()
    val gateway by FreeLlmApiController.snapshot.collectAsState()

    var oauthCode by rememberSaveable { mutableStateOf("") }
    var showLogs by remember { mutableStateOf(false) }
    var selectedLog by rememberSaveable { mutableStateOf("install.log") }
    var logTail by remember { mutableStateOf("") }

    val auth = state.antigravityAuth
    val agySignedIn = auth.status == AntigravityAuthStatus.SIGNED_IN
    val usingFreeLlm = state.agentKind != AgentKind.ANTIGRAVITY
    val agyInstalling = install.activeTarget == AgentKind.ANTIGRAVITY.stableId &&
        (install.phase == ForgeInstallPhase.DOWNLOADING || install.phase == ForgeInstallPhase.EXTRACTING)
    val freeBusy = gateway.phase == FreeLlmApiPhase.INSTALLING || gateway.phase == FreeLlmApiPhase.STARTING

    LaunchedEffect(Unit) {
        if (runtime.agyReady && agySignedIn && !refreshingQuota) {
            val ageMs = System.currentTimeMillis() - agyReport.checkedAtMillis
            if (agyReport.checkedAtMillis == 0L || ageMs > 30_000L) {
                onRefreshQuota()
            }
        }
    }

    LaunchedEffect(showLogs, selectedLog, gateway.phase) {
        if (showLogs) {
            logTail = withContext(Dispatchers.IO) {
                ForgeWorkspaceIntel.readGatewayLogTail(context.filesDir, selectedLog)
            }
        }
    }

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
                .heightIn(max = 660.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Header
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Account", fontSize = 24.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp, color = Color.White)
                    Text(
                        if (usingFreeLlm) "FreeLLM active" else "Google Antigravity active",
                        fontSize = 13.sp,
                        color = ForgeGlass.Muted,
                    )
                }
                IconButton(
                    onClick = { if (!refreshingQuota) onRefreshQuota() },
                    modifier = Modifier.size(36.dp),
                ) {
                    if (refreshingQuota) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 1.8.dp, color = Color.White)
                    } else {
                        Icon(Icons.Default.Refresh, "Refresh quota", tint = Color.White, modifier = Modifier.size(19.dp))
                    }
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Default.Close, "Close", tint = ForgeGlass.Muted, modifier = Modifier.size(19.dp))
                }
            }

            // Segmented Switcher
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(CircleShape)
                    .background(Color(0xFF0A0A0C))
                    .border(0.7.dp, ForgeGlass.Hairline, CircleShape)
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                GlassChip(
                    label = "Google",
                    selected = !usingFreeLlm,
                    modifier = Modifier.weight(1f),
                ) { if (usingFreeLlm && !switchingMode) onSwitchToGoogle() }
                GlassChip(
                    label = if (switchingMode && !usingFreeLlm) "Switching…" else "FreeLLM",
                    selected = usingFreeLlm,
                    modifier = Modifier.weight(1f),
                ) { if (!usingFreeLlm && !switchingMode) onSwitchToFreeLlm(null) }
            }

            // Live Quota Card (Google Antigravity)
            GlassPanel(elevated = true, cornerRadius = 22.dp, contentPadding = 16.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Live Quota", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                            Text(
                                when {
                                    agyInstalling -> "Installing ${(install.fraction * 100f).toInt()}%"
                                    runtime.agyUpdateNeeded -> "Update to v1.5.20"
                                    !runtime.agyReady -> "CLI not installed"
                                    agySignedIn -> auth.accountEmail ?: agyReport.accountEmail ?: "Connected"
                                    else -> "Sign in with Google"
                                },
                                fontSize = 12.sp,
                                color = ForgeGlass.Muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        val statusTag = when {
                            refreshingQuota -> "Syncing"
                            agyReport.health == AgyQuotaHealth.EXHAUSTED -> "Limit"
                            agyReport.health == AgyQuotaHealth.LOW -> "Low"
                            agyReport.buckets.isNotEmpty() -> agyReport.planLabel?.take(14) ?: "Live"
                            agySignedIn -> "Ready"
                            else -> "Offline"
                        }
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (agyReport.health == AgyQuotaHealth.EXHAUSTED || agyReport.buckets.isNotEmpty()) Color.White else Color(0xFF2C2C2E))
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            Text(
                                statusTag,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (agyReport.health == AgyQuotaHealth.EXHAUSTED || agyReport.buckets.isNotEmpty()) Color.Black else Color.White,
                            )
                        }
                    }

                    val quotaSummaryText = agyReport.quotaSummary?.takeIf { it.isNotBlank() }
                    if (agyReport.buckets.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            agyReport.buckets.forEach { bucket ->
                                QuotaProgressRow(bucket)
                            }
                        }
                    } else if (quotaSummaryText != null) {
                        Text(
                            quotaSummaryText,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color.White,
                        )
                    } else if (agySignedIn && !refreshingQuota) {
                        Text(
                            agyReport.diagnostic ?: "Tap refresh to check /usage quota",
                            fontSize = 12.5.sp,
                            color = ForgeGlass.Muted,
                        )
                    }

                    if (agyInstalling) {
                        LinearProgressIndicator(
                            progress = { install.fraction.coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape),
                            color = Color.White,
                            trackColor = Color(0xFF2C2C2E),
                        )
                    }

                    if (runtime.agyReady && !agySignedIn && !auth.authorizationUrl.isNullOrBlank()) {
                        OutlinedTextField(
                            value = oauthCode,
                            onValueChange = { oauthCode = it },
                            singleLine = true,
                            placeholder = { Text("Paste Google code") },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            GlassActionPill("Verify", true, Modifier.weight(1f), oauthCode.isNotBlank()) {
                                viewModel.submitAntigravityCode(oauthCode.trim())
                                oauthCode = ""
                            }
                            GlassActionPill("Browser", false) {
                                auth.authorizationUrl?.let { url ->
                                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                                }
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlassActionPill(
                            label = when {
                                runtime.agyUpdateNeeded -> "Upgrade"
                                !runtime.agyReady -> "Install"
                                !agySignedIn -> "Sign In"
                                usingFreeLlm -> "Use Google"
                                else -> "Refresh Quota"
                            },
                            primary = !usingFreeLlm || !agySignedIn,
                            modifier = Modifier.weight(1f),
                            enabled = !agyInstalling && !refreshingQuota,
                        ) {
                            when {
                                !runtime.agyReady || runtime.agyUpdateNeeded -> scope.launch {
                                    ForgeRuntimeManager.installSingleAgent(context, AgentKind.ANTIGRAVITY)
                                        .onSuccess {
                                            viewModel.retryStartup()
                                            viewModel.selectAgent(AgentKind.ANTIGRAVITY)
                                            ForgeMcpPluginManager.syncToRuntimes(context)
                                            onToast("Antigravity ready")
                                        }
                                }
                                !agySignedIn -> {
                                    viewModel.selectAgent(AgentKind.ANTIGRAVITY)
                                    viewModel.startAntigravityLogin()
                                }
                                usingFreeLlm -> onSwitchToGoogle()
                                else -> onRefreshQuota()
                            }
                        }
                        if (agySignedIn) {
                            GlassActionPill("Sign Out", false) { viewModel.logoutAntigravity() }
                        }
                    }
                }
            }

            // Session Usage Strip
            val latestUsage = state.activeTaskUsage.takeIf { state.isRunning && it.hasUsage } ?: state.lastTaskUsage
            GlassPanel(elevated = false, cornerRadius = 18.dp, contentPadding = 14.dp) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    UsageStatCol("Session", ForgeUsageMonitor.formatTokenCount(sessionTokensUsed))
                    UsageStatCol("Turns", sessionTurns.toString())
                    UsageStatCol("Last", ForgeUsageMonitor.formatTokenCount(latestUsage?.totalTokens ?: 0L))
                    val cachePct = if (latestUsage != null && latestUsage.inputTokens + latestUsage.cachedInputTokens > 0L) {
                        ((latestUsage.cachedInputTokens * 100L) / (latestUsage.inputTokens + latestUsage.cachedInputTokens)).toInt()
                    } else 0
                    UsageStatCol("Cache", if (cachePct > 0) "$cachePct%" else "—")
                }
            }

            // FreeLLMAPI Card
            val gatewayError = gateway.error
            GlassPanel(elevated = true, cornerRadius = 22.dp, contentPadding = 16.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("FreeLLMAPI", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                            Text(
                                when {
                                    gateway.phase == FreeLlmApiPhase.INSTALLING -> {
                                        if (gateway.progress in 0f..1f) "${(gateway.progress * 100f).toInt()}% · ${gateway.message}"
                                        else gateway.message
                                    }
                                    freeReport.online -> "${freeReport.latencyMs}ms · ${freeReport.configuredProviderKeys} keys · ${freeReport.requests24h} reqs"
                                    gatewayError != null -> gatewayError.take(80)
                                    gateway.installed -> "Ready · 127.0.0.1:3001"
                                    else -> "Local backup router"
                                },
                                fontSize = 12.sp,
                                color = ForgeGlass.Muted,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (gateway.running) Color.White else ForgeGlass.Subtle),
                        )
                    }

                    if (freeBusy || switchingMode) {
                        if (gateway.phase == FreeLlmApiPhase.INSTALLING && gateway.progress in 0f..1f) {
                            LinearProgressIndicator(
                                progress = { gateway.progress.coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth().height(3.5.dp).clip(CircleShape),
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

                    if (freeReport.models.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            freeReport.models.take(16).forEach { modelId ->
                                val active = usingFreeLlm && state.provider.kind == ProviderKind.CUSTOM && state.provider.model == modelId
                                GlassChip(modelId, active) { onSwitchToFreeLlm(modelId) }
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlassActionPill(
                            label = when {
                                switchingMode -> "Switching…"
                                !gateway.installed -> "Install"
                                !usingFreeLlm -> "Switch"
                                !gateway.running -> "Start"
                                else -> "Stop"
                            },
                            primary = usingFreeLlm || agyReport.health == AgyQuotaHealth.EXHAUSTED,
                            modifier = Modifier.weight(1f),
                            enabled = !freeBusy && !switchingMode,
                            leading = {
                                Icon(
                                    Icons.Default.Bolt,
                                    null,
                                    tint = if (usingFreeLlm || agyReport.health == AgyQuotaHealth.EXHAUSTED) Color.Black else Color.White,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                        ) {
                            when {
                                !gateway.installed -> {
                                    FreeLlmApiService.install(context, autoStart = true)
                                    selectedLog = "install.log"
                                    showLogs = true
                                }
                                !usingFreeLlm -> onSwitchToFreeLlm(null)
                                !gateway.running -> FreeLlmApiService.start(context)
                                else -> FreeLlmApiService.stop(context)
                            }
                        }
                        if (gateway.running) {
                            GlassActionPill(
                                label = "Keys",
                                primary = false,
                                leading = { Icon(Icons.AutoMirrored.Filled.OpenInNew, null, tint = Color.White, modifier = Modifier.size(14.dp)) },
                            ) {
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(FreeLlmApiRuntimeConfig.API_URL)))
                                }
                            }
                        } else {
                            GlassActionPill("Logs", false) {
                                selectedLog = if (gateway.installed) "server.log" else "install.log"
                                showLogs = !showLogs
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        if (gateway.running) {
                            Text(if (showLogs) "Hide logs" else "Logs", fontSize = 12.sp, color = ForgeGlass.Muted, modifier = Modifier.clickable { showLogs = !showLogs })
                            Text("Stop server", fontSize = 12.sp, color = ForgeGlass.Muted, modifier = Modifier.clickable { FreeLlmApiService.stop(context) })
                        } else if (gateway.installed && gateway.phase == FreeLlmApiPhase.ERROR) {
                            Text("Reinstall", fontSize = 12.sp, color = Color.White, modifier = Modifier.clickable(enabled = !freeBusy) { FreeLlmApiService.install(context, autoStart = true) })
                        }
                    }

                    AnimatedVisibility(visible = showLogs) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            HorizontalDivider(color = ForgeGlass.Hairline)
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf("install.log", "server.log").forEach { name ->
                                    GlassChip(if (name == "install.log") "Install" else "Server", selectedLog == name) { selectedLog = name }
                                }
                                Spacer(Modifier.weight(1f))
                                IconButton(
                                    onClick = {
                                        scope.launch { logTail = withContext(Dispatchers.IO) { ForgeWorkspaceIntel.readGatewayLogTail(context.filesDir, selectedLog) } }
                                    },
                                    modifier = Modifier.size(28.dp),
                                ) { Icon(Icons.Default.Refresh, "Refresh", tint = Color.White, modifier = Modifier.size(15.dp)) }
                                IconButton(
                                    onClick = {
                                        if (logTail.isNotBlank()) {
                                            clipboard.setText(AnnotatedString(logTail))
                                            onToast("Copied")
                                        }
                                    },
                                    modifier = Modifier.size(28.dp),
                                ) { Icon(Icons.Default.ContentCopy, "Copy", tint = Color.White, modifier = Modifier.size(14.dp)) }
                                IconButton(
                                    onClick = {
                                        scope.launch {
                                            withContext(Dispatchers.IO) { ForgeWorkspaceIntel.clearGatewayLog(context.filesDir, selectedLog) }
                                            logTail = ""
                                        }
                                    },
                                    modifier = Modifier.size(28.dp),
                                ) { Icon(Icons.Default.DeleteSweep, "Clear", tint = ForgeGlass.Muted, modifier = Modifier.size(15.dp)) }
                            }
                            val logScroll = rememberScrollState()
                            LaunchedEffect(logTail.length) { logScroll.scrollTo(logScroll.maxValue) }
                            SelectionContainer {
                                Text(
                                    logTail.ifBlank { "No log output" },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 60.dp, max = 180.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Color.Black)
                                        .border(0.6.dp, ForgeGlass.Hairline, RoundedCornerShape(12.dp))
                                        .verticalScroll(logScroll)
                                        .padding(10.dp),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp,
                                    lineHeight = 14.sp,
                                    color = Color(0xFFD1D1D6),
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
        }
    }
}

@Composable
private fun QuotaProgressRow(bucket: AgyQuotaBucket) {
    val targetFraction = (bucket.remainingPercent / 100f).coerceIn(0f, 1f)
    val animated by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "quota-bar",
    )
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                "${bucket.label} · ${bucket.windowLabel}",
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = Color.White,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                bucket.resetInLabel?.let {
                    Text("↻ $it", fontSize = 11.sp, color = ForgeGlass.Muted)
                }
                Text(
                    "${bucket.remainingPercent}%",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (bucket.remainingPercent <= 15) ForgeGlass.Muted else Color.White,
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(CircleShape)
                .background(Color(0xFF2C2C2E)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(animated)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(if (bucket.remainingPercent <= 15) Color(0xFFAEAEB2) else Color.White),
            )
        }
    }
}

@Composable
private fun UsageStatCol(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, fontSize = 11.sp, color = ForgeGlass.Muted)
        Text(value, fontFamily = FontFamily.Monospace, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
    }
}
