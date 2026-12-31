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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Link
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarves.mh.runtime.ForgeCustomMcpServer
import com.jarves.mh.runtime.ForgeMcpPluginManager
import com.jarves.mh.runtime.ForgeMcpProbeResult
import com.jarves.mh.runtime.GITHUB_TOOLSET_OPTIONS
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Direct Remote MCP Plugins Hub (glassmorphism sheet).
 * Built-in GitHub MCP Server connects straight to api.githubcopilot.com/mcp/ with zero
 * local repository cloning, plus custom remote Streamable HTTP MCP servers.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ForgePluginsSheet(
    onToast: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snap by ForgeMcpPluginManager.snapshot.collectAsState()

    var patInput by remember { mutableStateOf("") }
    var readonly by remember(snap.github.readonly) { mutableStateOf(snap.github.readonly) }
    var toolsets by remember(snap.github.toolsets) { mutableStateOf(snap.github.toolsets) }
    var enableAgy by remember(snap.github.enableAgy) { mutableStateOf(snap.github.enableAgy) }
    var enableClaude by remember(snap.github.enableClaude) { mutableStateOf(snap.github.enableClaude) }
    var testingGh by remember { mutableStateOf(false) }
    var ghProbe by remember { mutableStateOf<ForgeMcpProbeResult?>(null) }

    var showAddCustom by remember { mutableStateOf(false) }
    var customName by remember { mutableStateOf("") }
    var customUrl by remember { mutableStateOf("") }
    var customToken by remember { mutableStateOf("") }
    var customError by remember { mutableStateOf<String?>(null) }
    var customProbes by remember { mutableStateOf<Map<String, ForgeMcpProbeResult>>(emptyMap()) }
    var testingCustom by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { ForgeMcpPluginManager.refresh(context) }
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
                .heightIn(max = 650.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text("Plugins & MCP", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = ForgeGlass.Ink)
                    Text("Direct remote tools — no local cloning", fontSize = 12.sp, color = ForgeGlass.Muted)
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Default.Close, "Close", tint = ForgeGlass.Muted, modifier = Modifier.size(18.dp))
                }
            }

            // Built-in GitHub MCP Plugin Card
            GlassPanel(
                elevated = true,
                accentRim = if (snap.github.enabled) ForgeGlass.Green else null,
                contentPadding = 14.dp,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(Color(0x99202636))
                                .border(0.8.dp, ForgeGlass.RimTop, RoundedCornerShape(11.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Default.Extension, null, tint = ForgeGlass.Ink, modifier = Modifier.size(17.dp))
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("GitHub", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = ForgeGlass.Ink)
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(if (snap.github.enabled) ForgeGlass.Green else ForgeGlass.Subtle),
                                )
                            }
                            val sub = when {
                                snap.github.enabled -> buildString {
                                    append(snap.github.login?.let { "@$it" } ?: "Connected")
                                    if (snap.github.lastToolCount > 0) append(" · ${snap.github.lastToolCount} tools")
                                    if (snap.github.readonly) append(" · read-only")
                                }
                                snap.github.hasToken -> "Paused · token saved"
                                else -> "api.githubcopilot.com/mcp/"
                            }
                            Text(sub, fontFamily = FontFamily.Monospace, fontSize = 10.5.sp, color = ForgeGlass.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Switch(
                            checked = snap.github.enabled,
                            onCheckedChange = { checked ->
                                if (checked && !snap.github.hasToken && patInput.isBlank()) {
                                    onToast("Paste a GitHub token first")
                                } else {
                                    scope.launch {
                                        val res = withContext(Dispatchers.IO) {
                                            ForgeMcpPluginManager.saveGitHubPlugin(
                                                context = context,
                                                tokenInput = patInput.ifBlank { null },
                                                enabled = checked,
                                                readonly = readonly,
                                                toolsets = toolsets,
                                                enableAgy = enableAgy,
                                                enableClaude = enableClaude,
                                            )
                                        }
                                        res.onSuccess {
                                            patInput = ""
                                            onToast(if (checked) "GitHub MCP enabled" else "GitHub MCP paused")
                                        }.onFailure { onToast(it.message?.take(60) ?: "Failed") }
                                    }
                                }
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = ForgeGlass.PearlInk,
                                checkedTrackColor = ForgeGlass.Pearl,
                                uncheckedThumbColor = ForgeGlass.Muted,
                                uncheckedTrackColor = Color(0x660A0B0F),
                            ),
                        )
                    }

                    OutlinedTextField(
                        value = patInput,
                        onValueChange = { patInput = it },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        placeholder = {
                            Text(
                                if (snap.github.hasToken) "Token saved (paste to replace)" else "github_pat_... or ghp_...",
                                fontSize = 12.5.sp,
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                    )

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlassChip("Read + Write", !readonly, Modifier.weight(1f)) { readonly = false }
                        GlassChip("Read-Only", readonly, Modifier.weight(1f)) { readonly = true }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Agents:", fontSize = 11.5.sp, color = ForgeGlass.Muted)
                        GlassChip("AGY", enableAgy) { enableAgy = !enableAgy }
                        GlassChip("Claude", enableClaude) { enableClaude = !enableClaude }
                        Spacer(Modifier.weight(1f))
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    runCatching {
                                        context.startActivity(
                                            Intent(
                                                Intent.ACTION_VIEW,
                                                Uri.parse("https://github.com/settings/personal-access-tokens/new"),
                                            ),
                                        )
                                    }
                                }
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text("Create token", fontSize = 11.sp, fontWeight = FontWeight.Medium, color = ForgeGlass.Ink)
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, null, tint = ForgeGlass.Muted, modifier = Modifier.size(12.dp))
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        GITHUB_TOOLSET_OPTIONS.forEach { set ->
                            val active = set in toolsets
                            GlassChip(set, active) {
                                toolsets = if (active && toolsets.size > 1) toolsets - set else toolsets + set
                            }
                        }
                    }

                    if (testingGh) {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth().height(2.dp).clip(CircleShape),
                            color = ForgeGlass.Pearl,
                            trackColor = Color(0xFF222634),
                        )
                    }

                    ghProbe?.let { result ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0x9906070A))
                                .border(0.8.dp, ForgeGlass.Hairline, RoundedCornerShape(10.dp))
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                if (result.ok) {
                                    "Connected${result.login?.let { " · @$it" }.orEmpty()} · ${result.tools.size} tools · ${result.latencyMs}ms"
                                } else {
                                    result.error ?: "Connection failed"
                                },
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.5.sp,
                                color = if (result.ok) ForgeGlass.Green else ForgeGlass.Red,
                            )
                            if (result.tools.isNotEmpty()) {
                                val extra = if (result.tools.size > 14) " +${result.tools.size - 14} more" else ""
                                Text(
                                    result.tools.take(14).joinToString(", ") + extra,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp,
                                    color = ForgeGlass.Muted,
                                    lineHeight = 14.sp,
                                )
                            }
                        }
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlassActionPill(
                            label = if (testingGh) "Testing…" else "Connect & Test",
                            primary = true,
                            modifier = Modifier.weight(1f),
                            enabled = !testingGh,
                        ) {
                            testingGh = true
                            ghProbe = null
                            scope.launch {
                                val candidateToken = patInput.trim().ifEmpty { null }
                                val probe = ForgeMcpPluginManager.testGitHubPlugin(
                                    context = context,
                                    tokenOverride = candidateToken,
                                    readonly = readonly,
                                    toolsets = toolsets,
                                )
                                ghProbe = probe
                                if (probe.ok) {
                                    withContext(Dispatchers.IO) {
                                        ForgeMcpPluginManager.saveGitHubPlugin(
                                            context = context,
                                            tokenInput = candidateToken,
                                            enabled = true,
                                            readonly = readonly,
                                            toolsets = toolsets,
                                            enableAgy = enableAgy,
                                            enableClaude = enableClaude,
                                            login = probe.login,
                                            lastToolCount = probe.tools.size,
                                        )
                                    }
                                    patInput = ""
                                    onToast("GitHub MCP live (${probe.tools.size} tools)")
                                }
                                testingGh = false
                            }
                        }
                        if (snap.github.hasToken) {
                            GlassActionPill(label = "Remove", primary = false) {
                                scope.launch {
                                    withContext(Dispatchers.IO) { ForgeMcpPluginManager.disconnectGitHub(context) }
                                    ghProbe = null
                                    patInput = ""
                                    onToast("GitHub disconnected")
                                }
                            }
                        }
                    }
                }
            }

            // Custom Remote HTTP MCP Servers
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("Custom MCP Servers", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = ForgeGlass.Muted)
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            showAddCustom = !showAddCustom
                            customError = null
                        }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(Icons.Default.Add, null, tint = ForgeGlass.Ink, modifier = Modifier.size(15.dp))
                    Text("Add HTTP", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = ForgeGlass.Ink)
                }
            }

            AnimatedVisibility(visible = showAddCustom) {
                GlassPanel(elevated = true, contentPadding = 12.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = customName,
                            onValueChange = { customName = it },
                            singleLine = true,
                            placeholder = { Text("Server id (e.g. context7, linear)") },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                        )
                        OutlinedTextField(
                            value = customUrl,
                            onValueChange = { customUrl = it },
                            singleLine = true,
                            placeholder = { Text("https://example.com/mcp") },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                        )
                        OutlinedTextField(
                            value = customToken,
                            onValueChange = { customToken = it },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            placeholder = { Text("Bearer token (optional)") },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                        )
                        customError?.let { Text(it, fontSize = 11.5.sp, color = ForgeGlass.Red) }
                        GlassActionPill(
                            label = "Save Plugin",
                            primary = true,
                            modifier = Modifier.fillMaxWidth(),
                            height = 40.dp,
                        ) {
                            customError = null
                            scope.launch {
                                val res = withContext(Dispatchers.IO) {
                                    ForgeMcpPluginManager.addOrUpdateCustomServer(
                                        context,
                                        ForgeCustomMcpServer(
                                            name = customName,
                                            url = customUrl,
                                            bearerToken = customToken,
                                        ),
                                    )
                                }
                                res.onSuccess {
                                    customName = ""
                                    customUrl = ""
                                    customToken = ""
                                    showAddCustom = false
                                    onToast("MCP server added")
                                }.onFailure { err ->
                                    customError = err.message ?: "Invalid server"
                                }
                            }
                        }
                    }
                }
            }

            if (snap.customServers.isEmpty()) {
                Text(
                    "Connect remote HTTP MCP endpoints (Context7, Linear, Supabase, etc.) directly — no local binaries needed.",
                    fontSize = 12.sp,
                    color = ForgeGlass.Muted,
                    modifier = Modifier.padding(horizontal = 2.dp),
                )
            } else {
                snap.customServers.forEach { srv ->
                    val probe = customProbes[srv.name]
                    val isTesting = testingCustom == srv.name
                    GlassPanel(elevated = false, contentPadding = 12.dp) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Link, null, tint = ForgeGlass.Muted, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(srv.name, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = ForgeGlass.Ink)
                                    Text(srv.url, fontFamily = FontFamily.Monospace, fontSize = 10.sp, color = ForgeGlass.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                IconButton(
                                    onClick = {
                                        if (!isTesting) {
                                            testingCustom = srv.name
                                            scope.launch {
                                                val res = ForgeMcpPluginManager.testCustomServer(srv)
                                                customProbes = customProbes + (srv.name to res)
                                                testingCustom = null
                                            }
                                        }
                                    },
                                    modifier = Modifier.size(30.dp),
                                ) {
                                    if (isTesting) CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 1.8.dp, color = ForgeGlass.Ink)
                                    else Icon(Icons.Default.Check, "Test", tint = ForgeGlass.Ink, modifier = Modifier.size(16.dp))
                                }
                                IconButton(
                                    onClick = {
                                        scope.launch {
                                            withContext(Dispatchers.IO) {
                                                ForgeMcpPluginManager.removeCustomServer(context, srv.name)
                                            }
                                        }
                                    },
                                    modifier = Modifier.size(30.dp),
                                ) {
                                    Icon(Icons.Default.Delete, "Remove", tint = ForgeGlass.Muted, modifier = Modifier.size(15.dp))
                                }
                            }
                            probe?.let {
                                Text(
                                    if (it.ok) "${it.tools.size} tools · ${it.latencyMs}ms" else (it.error ?: "Failed"),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp,
                                    color = if (it.ok) ForgeGlass.Green else ForgeGlass.Red,
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = ForgeGlass.Hairline)
            Text(
                "Synced: AGY (${if (snap.syncedAgy) "ok" else "pending"}) · Claude (${if (snap.syncedClaude) "ok" else "pending"}). Start a new prompt to apply changes.",
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                color = ForgeGlass.Muted,
            )
            Spacer(Modifier.height(14.dp))
        }
    }
}
