package com.jarves.mh.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarves.mh.model.Project
import com.jarves.mh.runtime.FreeLlmApiConnectResult
import com.jarves.mh.runtime.FreeLlmApiController
import com.jarves.mh.runtime.FreeLlmApiPhase
import com.jarves.mh.runtime.FreeLlmApiRuntimeConfig
import com.jarves.mh.runtime.FreeLlmApiService
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun StudioDashboardScreen(
    state: AppUiState,
    onOpenProject: (Project) -> Unit,
    onCreateProject: (String) -> Unit,
    onCreateQuickProject: () -> Unit,
    onOpenProjects: () -> Unit,
    onOpenAgents: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenTerminal: () -> Unit,
) {
    var showCreateProject by rememberSaveable { mutableStateOf(false) }\n    var projectName by rememberSaveable { mutableStateOf("") }
    val colors = MaterialTheme.colorScheme
    val recentProjects = state.projects.sortedByDescending { it.updatedAtMillis }.take(4)
    val isConnected = state.apiPingStatus == ApiPingStatus.OK

    if (showCreateProject) {
        AlertDialog(
            onDismissRequest = { showCreateProject = false },
            title = { Text("Create a project") },
            text = {
                OutlinedTextField(
                    value = projectName,
                    onValueChange = { projectName = it },
                    singleLine = true,
                    label = { Text("Project name") },
                    placeholder = { Text("e.g. Personal website") },
                )
            },
            confirmButton = {
                TextButton(
                    enabled = projectName.isNotBlank(),
                    onClick = {
                        val name = projectName.trim()
                        showCreateProject = false
                        projectName = ""
                        onCreateProject(name)
                    },
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateProject = false }) { Text("Cancel") }
            },
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(colors.background),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(colors.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Default.Code, contentDescription = null, tint = colors.onPrimary)
                }
                Spacer(Modifier.width(11.dp))
                Column(Modifier.weight(1f)) {
                    Text("FORGE", fontSize = 17.sp, fontWeight = FontWeight.Black, letterSpacing = 2.2.sp)
                    Text("MOBILE STUDIO", fontSize = 9.sp, color = colors.onSurfaceVariant, letterSpacing = 1.8.sp)
                }
                Surface(
                    shape = CircleShape,
                    color = if (isConnected) Color(0xFF173C37) else colors.surfaceVariant,
                ) {
                    Row(Modifier.padding(horizontal = 10.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(6.dp).clip(CircleShape).background(if (isConnected) Color(0xFF65D6B5) else colors.onSurfaceVariant))
                        Spacer(Modifier.width(7.dp))
                        Text(if (isConnected) "Connected" else "Not tested", fontSize = 11.sp, color = if (isConnected) Color(0xFF8BE4CB) else colors.onSurfaceVariant)
                    }
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text("Your next idea starts here.", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, lineHeight = 33.sp)
                Text(
                    "A complete development workspace, built for your phone.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
            }
        }
        item {
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = colors.primaryContainer),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            ) {
                Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(shape = RoundedCornerShape(10.dp), color = colors.primary.copy(alpha = 0.16f)) {
                            Icon(Icons.Default.Bolt, null, Modifier.padding(9.dp).size(19.dp), tint = colors.primary)
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("WORKSPACE READY", fontSize = 10.sp, letterSpacing = 1.4.sp, fontWeight = FontWeight.Bold, color = colors.primary)
                            Text("${state.projects.size} projects · ${state.installedDevStacks.size} toolchains", fontSize = 12.sp, color = colors.onSurfaceVariant)
                        }
                    }
                    Text("Build. Run. Ship.", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = colors.onPrimaryContainer)
                    Text("Go from a prompt to a working project with coding agents, a Linux terminal and on-device Android builds.", fontSize = 13.sp, lineHeight = 19.sp, color = colors.onPrimaryContainer.copy(alpha = 0.82f))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { showCreateProject = true },
                            colors = ButtonDefaults.buttonColors(containerColor = colors.primary, contentColor = colors.onPrimary),
                        ) {
                            Icon(Icons.Default.Add, null, Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("New project")
                        }
                        OutlinedButton(onClick = onCreateQuickProject) {
                            Text("Quick start")
                        }
                    }
                }
            }
        }
        item {
            FreeLlmApiQuickCard(
                onOpenAgents = onOpenAgents,
                onOpenSettings = onOpenSettings,
            )
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                QuickAction(
                    modifier = Modifier.weight(1f),
                    icon = Icons.Default.FolderOpen,
                    title = "Projects",
                    detail = "Browse work",
                    onClick = onOpenProjects,
                )
                QuickAction(
                    modifier = Modifier.weight(1f),
                    icon = Icons.Default.Terminal,
                    title = "Terminal",
                    detail = "Run commands",
                    onClick = onOpenTerminal,
                )
                QuickAction(
                    modifier = Modifier.weight(1f),
                    icon = Icons.Default.Tune,
                    title = "AI setup",
                    detail = "Models & keys",
                    onClick = onOpenAgents,
                )
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Recent work", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text("Pick up where you left off", fontSize = 12.sp, color = colors.onSurfaceVariant)
                }
                TextButton(onClick = onOpenProjects) {
                    Text("All projects")
                    Icon(Icons.Default.ArrowForward, null, Modifier.padding(start = 4.dp).size(15.dp))
                }
            }
        }
        if (recentProjects.isEmpty()) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth().clickable { showCreateProject = true },
                    color = colors.surface,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, colors.outlineVariant),
                ) {
                    Column(Modifier.fillMaxWidth().padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.FolderOpen, null, tint = colors.primary, modifier = Modifier.size(28.dp))
                        Text("No projects yet", fontWeight = FontWeight.SemiBold)
                        Text("Create your first workspace to get started.", color = colors.onSurfaceVariant, fontSize = 12.sp)
                    }
                }
            }
        } else {
            items(recentProjects, key = { it.id }) { project ->
                ProjectPreviewCard(project = project, onClick = { onOpenProject(project) })
            }
        }
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = colors.surface),
                shape = RoundedCornerShape(18.dp),
                elevation = CardDefaults.cardElevation(0.dp),
            ) {
                Column(Modifier.fillMaxWidth().padding(17.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("AI engine", fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        TextButton(onClick = onOpenAgents) { Text("Manage") }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(colors.secondaryContainer), contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Bolt, null, tint = colors.secondary)
                        }
                        Spacer(Modifier.width(11.dp))
                        Column(Modifier.weight(1f)) {
                            Text(state.agentKind.title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text(state.provider.kind.title + " · " + state.provider.model, fontSize = 11.sp, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    val usage = state.activeTaskUsage.takeIf { state.isRunning && it.hasUsage } ?: state.lastTaskUsage
                    usage?.let {
                        val totalInput = it.inputTokens + it.cachedInputTokens + it.cacheWriteInputTokens
                        val cachePercent = if (totalInput > 0) (it.cachedInputTokens * 100 / totalInput).toInt() else 0
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            UsageMetric(if (state.isRunning) "LIVE TASK" else "LAST TASK", "${it.totalTokens} tokens")
                            UsageMetric("CACHE READ", if (it.cacheReadReported) "$cachePercent%" else "Not reported")
                            UsageMetric("COST", it.costUsd?.let { value -> String.format(Locale.US, "$%.4f", value) } ?: "Not reported")
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (isConnected) "Provider connection verified" else "Provider connection not verified", fontSize = 11.sp, color = colors.onSurfaceVariant, modifier = Modifier.weight(1f))
                        TextButton(onClick = onOpenSettings) { Text("Settings") }
                    }
                }
            }
        }
        item {
            Text("Designed for serious work. Runs locally on your device; your model provider handles AI inference.", fontSize = 11.sp, color = colors.onSurfaceVariant, lineHeight = 16.sp)
        }
    }
}

@Composable
private fun FreeLlmApiQuickCard(
    onOpenAgents: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    val gateway by FreeLlmApiController.snapshot.collectAsState()
    var keySynced by remember { mutableStateOf(false) }
    var keyDetected by remember { mutableStateOf(false) }
    var connectFeedback by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        FreeLlmApiController.refresh(context)
        withContext(Dispatchers.IO) {
            FreeLlmApiController.checkAndSyncHealth(context)
            keyDetected = FreeLlmApiController.readUnifiedApiKey(context) != null
            keySynced = FreeLlmApiController.isAutoConnected(context)
        }
    }

    LaunchedEffect(gateway.phase) {
        if (gateway.phase == FreeLlmApiPhase.RUNNING) {
            withContext(Dispatchers.IO) {
                keyDetected = FreeLlmApiController.readUnifiedApiKey(context) != null
                keySynced = FreeLlmApiController.isAutoConnected(context)
            }
        }
    }

    val busy = gateway.phase == FreeLlmApiPhase.INSTALLING || gateway.phase == FreeLlmApiPhase.STARTING
    val statusLabel = when (gateway.phase) {
        FreeLlmApiPhase.IDLE -> "Not installed"
        FreeLlmApiPhase.INSTALLING -> "Installing"
        FreeLlmApiPhase.INSTALLED -> "Ready"
        FreeLlmApiPhase.STARTING -> "Starting"
        FreeLlmApiPhase.RUNNING -> if (keySynced) "Connected" else "Running"
        FreeLlmApiPhase.ERROR -> "Needs attention"
    }
    val statusDotColor = when (gateway.phase) {
        FreeLlmApiPhase.RUNNING -> Color(0xFF65D6B5)
        FreeLlmApiPhase.ERROR -> colors.error
        FreeLlmApiPhase.INSTALLING, FreeLlmApiPhase.STARTING -> colors.primary
        else -> colors.onSurfaceVariant
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = colors.surface,
        border = BorderStroke(
            1.dp,
            when (gateway.phase) {
                FreeLlmApiPhase.RUNNING -> Color(0xFF65D6B5).copy(alpha = 0.45f)
                FreeLlmApiPhase.ERROR -> colors.error.copy(alpha = 0.55f)
                else -> colors.outlineVariant
            },
        ),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("FreeLLMAPI Gateway", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Text(
                        when (gateway.phase) {
                            FreeLlmApiPhase.IDLE -> "One-tap free local router — no paid subscription needed."
                            FreeLlmApiPhase.INSTALLING -> gateway.message
                            FreeLlmApiPhase.INSTALLED -> "Installed locally · tap Start to bring 127.0.0.1:3001 online."
                            FreeLlmApiPhase.STARTING -> "Booting local server (first run can take up to 2 min)…"
                            FreeLlmApiPhase.RUNNING -> if (keySynced) {
                                "Running · key synced to Custom API (127.0.0.1:3001)."
                            } else {
                                "Running · open dashboard to add free keys, then tap Connect."
                            }
                            FreeLlmApiPhase.ERROR -> gateway.message
                        },
                        fontSize = 11.sp,
                        color = colors.onSurfaceVariant,
                    )
                }
                Surface(shape = CircleShape, color = colors.surfaceVariant) {
                    Row(Modifier.padding(horizontal = 9.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(6.dp).clip(CircleShape).background(statusDotColor))
                        Spacer(Modifier.width(6.dp))
                        Text(statusLabel, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            if (busy) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = colors.primary)
            }

            gateway.error?.let { detail ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colors.errorContainer,
                ) {
                    Text(
                        detail,
                        color = colors.onErrorContainer,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        modifier = Modifier.fillMaxWidth().padding(10.dp),
                        maxLines = 6,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            connectFeedback?.let { feedback ->
                Text(feedback, fontSize = 11.sp, color = colors.primary, lineHeight = 15.sp)
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        connectFeedback = null
                        when {
                            gateway.running -> FreeLlmApiService.stop(context)
                            gateway.installed -> FreeLlmApiService.start(context)
                            else -> FreeLlmApiService.install(context)
                        }
                    },
                    enabled = !busy,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        when {
                            gateway.running -> "Stop"
                            gateway.installed -> if (gateway.phase == FreeLlmApiPhase.ERROR) "Retry start" else "Start gateway"
                            else -> "Install gateway"
                        },
                        maxLines = 1,
                    )
                }

                if (gateway.running) {
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(FreeLlmApiRuntimeConfig.API_URL)))
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Dashboard", maxLines = 1)
                    }
                } else {
                    OutlinedButton(onClick = onOpenSettings, modifier = Modifier.weight(1f)) {
                        Text("Details", maxLines = 1)
                    }
                }
            }

            if (gateway.running || keyDetected) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                val result = withContext(Dispatchers.IO) {
                                    FreeLlmApiController.autoConnectAgent(context)
                                }
                                connectFeedback = when (result) {
                                    is FreeLlmApiConnectResult.Connected -> {
                                        keySynced = true
                                        keyDetected = true
                                        "Connected (${result.keyMasked}). Restart app once or open Agents → Save to activate."
                                    }
                                    is FreeLlmApiConnectResult.MissingKey -> result.reason
                                    is FreeLlmApiConnectResult.Failed -> result.reason
                                }
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(if (keySynced) "Re-sync key" else "Auto-connect", maxLines = 1)
                    }
                    TextButton(onClick = onOpenAgents) {
                        Text("Agents")
                    }
                }
            } else if (gateway.installed && gateway.phase == FreeLlmApiPhase.ERROR) {
                TextButton(
                    onClick = { FreeLlmApiService.install(context) },
                    enabled = !busy,
                ) {
                    Text("Repair / reinstall FreeLLMAPI")
                }
            }
        }
    }
}

@Composable
private fun QuickAction(
    modifier: Modifier,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    detail: String,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(modifier = modifier.clickable(onClick = onClick), color = colors.surface, shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, colors.outlineVariant)) {
        Column(Modifier.padding(vertical = 13.dp, horizontal = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(icon, null, tint = colors.primary, modifier = Modifier.size(19.dp))
            Text(title, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(detail, fontSize = 10.sp, color = colors.onSurfaceVariant, maxLines = 1)
        }
    }
}

@Composable
private fun ProjectPreviewCard(project: Project, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        color = colors.surface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Row(Modifier.padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(colors.surfaceVariant), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Code, null, tint = colors.primary)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(project.name, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(project.description.ifBlank { project.language }, fontSize = 11.sp, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(project.formattedUpdatedAt, fontSize = 10.sp, color = colors.onSurfaceVariant)
            }
            Icon(Icons.Default.ArrowForward, null, tint = colors.onSurfaceVariant, modifier = Modifier.size(17.dp))
        }
    }
}

@Composable
private fun UsageMetric(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(label, fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, letterSpacing = 0.8.sp, fontWeight = FontWeight.Bold)
        Text(value, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}
