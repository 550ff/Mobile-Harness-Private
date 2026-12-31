package com.jarves.mh.ui

import android.content.Intent
import android.net.Uri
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
 * Live Account & Token Usage Center for Antigravity:
 * - Shows live Antigravity Google Account health, plan, quota check, and session tokens.
 * - Shows embedded FreeLLMAPI live latency, provider keys, models, and logs.
 * - Provides true ONE-CLICK switching between Google Account and FreeLLMAPI Tokens.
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
    var checking by remember { mutableStateOf(false) }
    var showLogs by remember { mutableStateOf(false) }
    var selectedLog by rememberSaveable { mutableStateOf("install.log") }
    var logTail by remember { mutableStateOf("") }

    val auth = state.antigravityAuth
    val agySignedIn = auth.status == AntigravityAuthStatus.SIGNED_IN
    val usingFreeLlm = state.agentKind != AgentKind.ANTIGRAVITY
    val agyInstalling = install.activeTarget == AgentKind.ANTIGRAVITY.stableId &&
        (install.phase == ForgeInstallPhase.DOWNLOADING || install.phase == ForgeInstallPhase.EXTRACTING)
    val freeBusy = gateway.phase == FreeLlmApiPhase.INSTALLING || gateway.phase == FreeLlmApiPhase.STARTING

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
        contentColor = ForgeGlass.Ink,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 660.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Header
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Account & Tokens", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = ForgeGlass.Ink)
                    Text(
                        if (usingFreeLlm) "Routing via FreeLLMAPI Tokens" else "Routing via Google Antigravity",
                        fontSize = 12.sp,
                        color = ForgeGlass.Muted,
                    )
                }
                IconButton(
                    onClick = {
                        if (!checking) {
                            checking = true
                            scope.launch {
                                onRefreshQuota()
                                checking = false
                            }
                        }
                    },
                    modifier = Modifier.size(34.dp),
                ) {
                    if (checking) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 1.8.dp, color = ForgeGlass.Ink)
                    else Icon(Icons.Default.Refresh, "Refresh", tint = ForgeGlass.Ink, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Default.Close, "Close", tint = ForgeGlass.Muted, modifier = Modifier.size(18.dp))
                }
            }

            // One-Click Active Token Source Toggle
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0x660A0B0F))
                    .border(0.8.dp, ForgeGlass.Hairline, RoundedCornerShape(14.dp))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                GlassChip(
                    label = "Google Account",
                    selected = !usingFreeLlm,
                    modifier = Modifier.weight(1f),
                    dotColor = if (agySignedIn && agyReport.health != AgyQuotaHealth.EXHAUSTED) ForgeGlass.Green else ForgeGlass.Amber,
                ) { if (usingFreeLlm && !switchingMode) onSwitchToGoogle() }
                GlassChip(
                    label = if (switchingMode && !usingFreeLlm) "Switching…" else "FreeLLM Tokens",
                    selected = usingFreeLlm,
                    modifier = Modifier.weight(1f),
                    dotColor = if (gateway.running) ForgeGlass.Green else ForgeGlass.Subtle,
                ) { if (!usingFreeLlm && !switchingMode) onSwitchToFreeLlm(null) }
            }

            // Session Token Telemetry Card
            val latestUsage = state.activeTaskUsage.takeIf { state.isRunning && it.hasUsage } ?: state.lastTaskUsage
            GlassPanel(elevated = false, contentPadding = 13.dp) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    UsageStatCol("Session Tokens", ForgeUsageMonitor.formatTokenCount(sessionTokensUsed))
                    UsageStatCol("Turns", sessionTurns.toString())
                    val lastTok = latestUsage?.totalTokens ?: 0L
                    val cachePct = if (latestUsage != null && latestUsage.inputTokens + latestUsage.cachedInputTokens > 0L) {
                        ((latestUsage.cachedInputTokens * 100L) / (latestUsage.inputTokens + latestUsage.cachedInputTokens)).toInt()
                    } else {
                        0
                    }
                    UsageStatCol(if (state.isRunning) "Live Task" else "Last Task", ForgeUsageMonitor.formatTokenCount(lastTok))
                    UsageStatCol("Cache", if (cachePct > 0) "$cachePct%" else "—")
                }
            }

            // Card 1: Google Antigravity Account & Live Quota
            val agyAccent = when {
                agyReport.health == AgyQuotaHealth.EXHAUSTED -> ForgeGlass.Red
                agyReport.health == AgyQuotaHealth.LOW -> ForgeGlass.Amber
                !usingFreeLlm && agySignedIn -> ForgeGlass.Green
                else -> null
            }
            GlassPanel(elevated = true, accentRim = agyAccent, contentPadding = 14.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Antigravity · Google", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = ForgeGlass.Ink)
                            Text(
                                when {
                                    agyInstalling -> "Installing v1.5.20 (${(install.fraction * 100f).toInt()}%)"
                                    runtime.agyUpdateNeeded -> "Update required → v1.5.20"
                                    !runtime.agyReady -> "Antigravity engine not installed"
                                    agySignedIn -> auth.accountEmail ?: agyReport.accountEmail ?: "Signed in with Google"
                                    else -> auth.message ?: "Sign in with Google to use free/Pro quota"
                                },
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.5.sp,
                                color = ForgeGlass.Muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        val healthLabel = when (agyReport.health) {
                            AgyQuotaHealth.ACTIVE -> "Active"
                            AgyQuotaHealth.LOW -> "Low"
                            AgyQuotaHealth.EXHAUSTED -> "Limit Hit"
                            AgyQuotaHealth.SIGNED_OUT -> if (agySignedIn) "Ready" else "Signed Out"
                            AgyQuotaHealth.UNKNOWN -> if (agySignedIn) "Ready" else "Offline"
                        }
                        val healthColor = when (agyReport.health) {
                            AgyQuotaHealth.ACTIVE -> ForgeGlass.Green
                            AgyQuotaHealth.LOW -> ForgeGlass.Amber
                            AgyQuotaHealth.EXHAUSTED -> ForgeGlass.Red
                            else -> ForgeGlass.Muted
                        }
                        Text(healthLabel, fontFamily = FontFamily.Monospace, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = healthColor)
                    }

                    if (agyReport.planLabel != null || agyReport.quotaSummary != null || agyReport.modelsAvailable > 0) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0x8006070A))
                                .border(0.6.dp, ForgeGlass.Hairline, RoundedCornerShape(10.dp))
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            agyReport.planLabel?.let {
                                Text(it, fontFamily = FontFamily.Monospace, fontSize = 10.5.sp, color = ForgeGlass.Ink)
                            }
                            agyReport.quotaSummary?.let {
                                Text(it, fontFamily = FontFamily.Monospace, fontSize = 10.5.sp, color = if (agyReport.health == AgyQuotaHealth.EXHAUSTED) ForgeGlass.Red else ForgeGlass.Green)
                            }
                            if (agyReport.modelsAvailable > 0) {
                                Text("${agyReport.modelsAvailable} live models available · v${runtime.agyVersion.ifBlank { "1.5.20" }}", fontFamily = FontFamily.Monospace, fontSize = 10.sp, color = ForgeGlass.Muted)
                            }
                        }
                    }

                    if (agyInstalling) {
                        LinearProgressIndicator(
                            progress = { install.fraction.coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(3.dp).clip(CircleShape),
                            color = ForgeGlass.Pearl,
                            trackColor = Color(0xFF222634),
                        )
                    }

                    if (runtime.agyReady && !agySignedIn && !auth.authorizationUrl.isNullOrBlank()) {
                        OutlinedTextField(
                            value = oauthCode,
                            onValueChange = { oauthCode = it },
                            singleLine = true,
                            placeholder = { Text("Paste Google authorization code") },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            GlassActionPill("Verify Code", true, Modifier.weight(1f), oauthCode.isNotBlank()) {
                                viewModel.submitAntigravityCode(oauthCode.trim())
                                oauthCode = ""
                            }
                            GlassActionPill("Open Browser", false) {
                                auth.authorizationUrl?.let { url ->
                                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                                }
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlassActionPill(
                            label = when {
                                runtime.agyUpdateNeeded -> "Upgrade v1.5.20"
                                !runtime.agyReady -> "Install Antigravity"
                                !agySignedIn -> "Sign In with Google"
                                usingFreeLlm -> "Use Google Account"
                                else -> "Check Live Quota"
                            },
                            primary = !usingFreeLlm || !agySignedIn,
                            modifier = Modifier.weight(1f),
                            enabled = !agyInstalling && !checking,
                        ) {
                            when {
                                !runtime.agyReady || runtime.agyUpdateNeeded -> scope.launch {
                                    ForgeRuntimeManager.installSingleAgent(context, AgentKind.ANTIGRAVITY)
                                        .onSuccess {
                                            viewModel.retryStartup()
                                            viewModel.selectAgent(AgentKind.ANTIGRAVITY)
                                            ForgeMcpPluginManager.syncToRuntimes(context)
                                            onToast("Antigravity 1.5.20 ready")
                                        }
                                }
                                !agySignedIn -> {
                                    viewModel.selectAgent(AgentKind.ANTIGRAVITY)
                                    viewModel.startAntigravityLogin()
                                }
                                usingFreeLlm -> onSwitchToGoogle()
                                else -> {
                                    checking = true
                                    scope.launch {
                                        onRefreshQuota()
                                        checking = false
                                    }
                                }
                            }
                        }
                        if (agySignedIn) {
                            GlassActionPill("Sign Out", false) { viewModel.logoutAntigravity() }
                        }
                    }
                }
            }

            // Card 2: FreeLLMAPI Local Token Pool (One-Click Switch)
            GlassPanel(
                elevated = true,
                accentRim = if (usingFreeLlm && gateway.running) ForgeGlass.Green else if (gateway.phase == FreeLlmApiPhase.ERROR) ForgeGlass.Red else null,
                contentPadding = 14.dp,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("FreeLLMAPI · Free Tokens", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = ForgeGlass.Ink)
                            Text(
                                when {
                                    freeReport.online -> "${freeReport.latencyMs}ms · ${freeReport.modelCount} models · ${freeReport.configuredProviderKeys} keys · ${freeReport.requests24h} reqs"
                                    gateway.phase == FreeLlmApiPhase.INSTALLING -> gateway.message
                                    gateway.error != null -> gateway.error!!.take(90)
                                    gateway.installed -> "Installed · tap Switch to auto-boot & route"
                                    else -> "Zero-subscription local token router (127.0.0.1:3001)"
                                },
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                color = ForgeGlass.Muted,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Box(
                            modifier = Modifier.size(8.dp).clip(CircleShape).background(
                                when (gateway.phase) {
                                    FreeLlmApiPhase.RUNNING -> ForgeGlass.Green
                                    FreeLlmApiPhase.ERROR -> ForgeGlass.Red
                                    else -> ForgeGlass.Subtle
                                },
                            ),
                        )
                    }

                    if (freeBusy || switchingMode) {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth().height(3.dp).clip(CircleShape),
                            color = ForgeGlass.Pearl,
                            trackColor = Color(0xFF222634),
                        )
                    }

                    if (freeReport.models.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            freeReport.models.take(18).forEach { modelId ->
                                val active = usingFreeLlm && state.provider.kind == ProviderKind.CUSTOM && state.provider.model == modelId
                                GlassChip(modelId, active) { onSwitchToFreeLlm(modelId) }
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlassActionPill(
                            label = when {
                                switchingMode -> "Switching…"
                                !gateway.installed -> "Install FreeLLMAPI"
                                !usingFreeLlm -> "Switch to FreeLLM"
                                !gateway.running -> "Start Gateway"
                                else -> "Active · Stop"
                            },
                            primary = usingFreeLlm || agyReport.health == AgyQuotaHealth.EXHAUSTED,
                            modifier = Modifier.weight(1f),
                            enabled = !freeBusy && !switchingMode,
                            leading = { Icon(Icons.Default.Bolt, null, tint = if (usingFreeLlm || agyReport.health == AgyQuotaHealth.EXHAUSTED) ForgeGlass.PearlInk else ForgeGlass.Ink, modifier = Modifier.size(16.dp)) },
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
                                leading = { Icon(Icons.AutoMirrored.Filled.OpenInNew, null, tint = ForgeGlass.Ink, modifier = Modifier.size(14.dp)) },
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
                            Text(if (showLogs) "Hide Logs" else "Logs", fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = ForgeGlass.Muted, modifier = Modifier.clickable { showLogs = !showLogs })
                            Text("Stop Server", fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = ForgeGlass.Muted, modifier = Modifier.clickable { FreeLlmApiService.stop(context) })
                        } else if (gateway.installed && gateway.phase == FreeLlmApiPhase.ERROR) {
                            Text("Reinstall", fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = ForgeGlass.Ink, modifier = Modifier.clickable(enabled = !freeBusy) { FreeLlmApiService.install(context, autoStart = true) })
                        }
                    }

                    AnimatedVisibility(visible = showLogs) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            HorizontalDivider(color = ForgeGlass.Hairline)
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf("install.log", "server.log").forEach { name ->
                                    GlassChip(name, selectedLog == name) { selectedLog = name }
                                }
                                Spacer(Modifier.weight(1f))
                                IconButton(onClick = {
                                    scope.launch { logTail = withContext(Dispatchers.IO) { ForgeWorkspaceIntel.readGatewayLogTail(context.filesDir, selectedLog) } }
                                }, modifier = Modifier.size(28.dp)) { Icon(Icons.Default.Refresh, "Refresh", tint = ForgeGlass.Ink, modifier = Modifier.size(15.dp)) }
                                IconButton(onClick = {
                                    if (logTail.isNotBlank()) {
                                        clipboard.setText(AnnotatedString(logTail))
                                        onToast("Copied")
                                    }
                                }, modifier = Modifier.size(28.dp)) { Icon(Icons.Default.ContentCopy, "Copy", tint = ForgeGlass.Ink, modifier = Modifier.size(14.dp)) }
                                IconButton(onClick = {
                                    scope.launch {
                                        withContext(Dispatchers.IO) { ForgeWorkspaceIntel.clearGatewayLog(context.filesDir, selectedLog) }
                                        logTail = ""
                                    }
                                }, modifier = Modifier.size(28.dp)) { Icon(Icons.Default.DeleteSweep, "Clear", tint = ForgeGlass.Muted, modifier = Modifier.size(15.dp)) }
                            }
                            val logScroll = rememberScrollState()
                            LaunchedEffect(logTail.length) { logScroll.scrollTo(logScroll.maxValue) }
                            SelectionContainer {
                                Text(
                                    logTail.ifBlank { "No log output yet" },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 60.dp, max = 180.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color(0xCC06070A))
                                        .verticalScroll(logScroll)
                                        .padding(10.dp),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp,
                                    lineHeight = 14.sp,
                                    color = ForgeGlass.Ink,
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
private fun UsageStatCol(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, fontSize = 10.5.sp, color = ForgeGlass.Muted)
        Text(value, fontFamily = FontFamily.Monospace, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = ForgeGlass.Ink)
    }
}
