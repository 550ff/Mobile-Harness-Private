package com.jarves.mh.capture

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarves.mh.MainActivity
import com.jarves.mh.data.AuraDatabase
import com.jarves.mh.engine.LocalAiEngineHost
import com.jarves.mh.engine.ModelCatalog
import com.jarves.mh.model.BackendPreference
import com.jarves.mh.model.LocalNoteItem
import com.jarves.mh.tools.AuraDeviceToolSet
import com.jarves.mh.ui.AuraCard
import com.jarves.mh.ui.AuraChip
import com.jarves.mh.ui.AuraPalette
import com.jarves.mh.ui.AuraPillButton
import com.jarves.mh.ui.AuraTheme
import com.jarves.mh.ui.auraPress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * System-wide translucent OLED bottom-sheet triggered when the user highlights text
 * in any Android app and taps "Ask Aura" (`ACTION_PROCESS_TEXT`).
 * Runs 100% offline using the shared [LocalAiEngineHost] singleton.
 */
class ProcessTextActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val selectedText = intent?.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()?.trim().orEmpty()
        val readOnly = intent?.getBooleanExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true) ?: true

        if (selectedText.isEmpty()) {
            finish()
            return
        }

        setContent {
            AuraTheme {
                ProcessTextOverlaySheet(
                    selectedText = selectedText,
                    readOnly = readOnly,
                    onCopy = { text ->
                        getSystemService(ClipboardManager::class.java)
                            ?.setPrimaryClip(ClipData.newPlainText("Aura", text))
                        Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show()
                    },
                    onReplace = { replacement ->
                        val resultIntent = Intent().putExtra(Intent.EXTRA_PROCESS_TEXT, replacement)
                        setResult(Activity.RESULT_OK, resultIntent)
                        finish()
                    },
                    onContinueInAura = { prompt, reply ->
                        val launch = Intent(this, MainActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                            putExtra(MainActivity.EXTRA_CONTINUE_PROMPT, prompt)
                            putExtra(MainActivity.EXTRA_CONTINUE_REPLY, reply)
                        }
                        startActivity(launch)
                        finish()
                    },
                    onSaveNote = { title, body ->
                        AuraDatabase(applicationContext).upsertNote(
                            LocalNoteItem(title = title.take(100), body = body.take(1500), isTask = false),
                        )
                        Toast.makeText(this, "Saved to Aura Notes", Toast.LENGTH_SHORT).show()
                    },
                    onDismiss = {
                        LocalAiEngineHost.cancelGeneration()
                        finish()
                    },
                )
            }
        }
    }

    @Composable
    private fun ProcessTextOverlaySheet(
        selectedText: String,
        readOnly: Boolean,
        onCopy: (String) -> Unit,
        onReplace: (String) -> Unit,
        onContinueInAura: (String, String) -> Unit,
        onSaveNote: (String, String) -> Unit,
        onDismiss: () -> Unit,
    ) {
        val scope = rememberCoroutineScope()
        var customInstruction by remember { mutableStateOf("") }
        var activePrompt by remember { mutableStateOf("") }
        var reply by remember { mutableStateOf("") }
        var statusLine by remember { mutableStateOf("100% offline · Tap an action") }
        var busy by remember { mutableStateOf(false) }
        var snippetExpanded by remember { mutableStateOf(false) }

        suspend fun ensureModelLoaded(): Boolean {
            if (LocalAiEngineHost.isReady()) return true
            statusLine = "Loading local model…"
            val models = withContext(Dispatchers.IO) { ModelCatalog.discoverAllModels(applicationContext) }
            val prefs = applicationContext.getSharedPreferences("aura_prefs", Context.MODE_PRIVATE)
            val lastId = prefs.getString("last_model_id", null)
            val spec = models.firstOrNull { it.id == lastId && ModelCatalog.isInstalled(applicationContext, it) }
                ?: models.firstOrNull { ModelCatalog.isInstalled(applicationContext, it) }
                ?: run {
                    statusLine = "No local model downloaded yet. Open Aura to download one."
                    return false
                }
            val backend = runCatching {
                BackendPreference.valueOf(prefs.getString("backend", BackendPreference.AUTO.name).orEmpty())
            }.getOrDefault(BackendPreference.AUTO)
            val maxCtx = prefs.getInt("max_ctx", 2048)
            val res = LocalAiEngineHost.loadModel(
                context = applicationContext,
                spec = spec,
                backendPreference = backend,
                maxContextTokens = minOf(maxCtx, spec.defaultContextTokens.coerceAtLeast(2048)),
                enableVision = false,
            )
            return res.isSuccess.also { ok ->
                if (!ok) statusLine = res.exceptionOrNull()?.message?.take(90) ?: "Could not load model"
            }
        }

        fun runAction(instruction: String) {
            if (busy) return
            val fullPrompt = "$instruction:\n\n\"$selectedText\""
            activePrompt = fullPrompt
            reply = ""

            // Instant exact math fast-path
            AuraDeviceToolSet.tryInstantMath(selectedText)?.let { solved ->
                reply = solved
                statusLine = "Instant exact math"
                return
            }

            busy = true
            scope.launch {
                val ready = ensureModelLoaded()
                if (!ready) {
                    busy = false
                    return@launch
                }
                statusLine = "Thinking locally…"
                val res = LocalAiEngineHost.generateOneShot(
                    systemPrompt = "You are Aura, a concise 100% offline Android assistant. Give direct, crisp answers with zero filler.",
                    userText = fullPrompt,
                    onTokenChunk = { partial -> reply = partial },
                )
                busy = false
                res.onSuccess { finalText ->
                    reply = finalText.ifBlank { "(Stopped)" }
                    statusLine = "Done · 100% local"
                }.onFailure { err ->
                    statusLine = err.message?.take(90) ?: "Failed"
                }
            }
        }

        LaunchedEffect(Unit) {
            AuraDeviceToolSet.tryInstantMath(selectedText)?.let { solved ->
                reply = solved
                activePrompt = selectedText
                statusLine = "Instant exact math"
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    )
                    .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                    .background(AuraPalette.Surface)
                    .border(0.8.dp, AuraPalette.Hairline, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Ask Aura", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        Text(statusLine, fontFamily = FontFamily.Monospace, fontSize = 10.5.sp, color = AuraPalette.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Default.Close, "Close", tint = AuraPalette.Muted, modifier = Modifier.size(18.dp))
                    }
                }

                // Selected text preview (collapsible)
                AuraCard(
                    elevated = false,
                    cornerRadius = 14.dp,
                    padding = 11.dp,
                    onClick = { snippetExpanded = !snippetExpanded },
                ) {
                    Text(
                        selectedText,
                        fontSize = 12.5.sp,
                        lineHeight = 17.sp,
                        color = AuraPalette.Muted,
                        maxLines = if (snippetExpanded) 10 else 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                // 1-tap Action Chips
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    AuraChip("Explain", false, enabled = !busy) { runAction("Explain this clearly and concisely") }
                    AuraChip("Summarize", false, enabled = !busy) { runAction("Summarize this into crisp bullet points") }
                    AuraChip("Draft Reply", false, enabled = !busy) { runAction("Draft a short, natural reply to this") }
                    AuraChip("Save Note", false) {
                        val title = selectedText.lineSequence().firstOrNull()?.trim()?.take(60) ?: "Captured Note"
                        scope.launch(Dispatchers.IO) {
                            onSaveNote(title, selectedText)
                        }
                    }
                }

                // Streamed Answer Box
                if (busy || reply.isNotBlank()) {
                    AuraCard(elevated = true, cornerRadius = 16.dp, padding = 13.dp) {
                        if (busy && reply.isBlank()) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 1.8.dp, color = Color.White)
                                Text("Generating locally…", fontSize = 13.sp, color = AuraPalette.Muted)
                            }
                        } else {
                            val scroll = rememberScrollState()
                            LaunchedEffect(reply.length) { scroll.scrollTo(scroll.maxValue) }
                            SelectionContainer {
                                Text(
                                    reply,
                                    modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp).verticalScroll(scroll),
                                    fontSize = 14.sp,
                                    lineHeight = 20.sp,
                                    color = Color.White,
                                )
                            }
                        }
                    }
                }

                // Post-reply action bar
                if (!busy && reply.isNotBlank()) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AuraPillButton(
                            label = "Copy",
                            primary = readOnly,
                            modifier = Modifier.weight(1f),
                            height = 40.dp,
                            leading = {
                                Icon(
                                    Icons.Default.ContentCopy,
                                    null,
                                    tint = if (readOnly) Color.Black else Color.White,
                                    modifier = Modifier.size(14.dp),
                                )
                            },
                        ) { onCopy(reply) }

                        if (!readOnly) {
                            AuraPillButton("Replace", true, Modifier.weight(1f), height = 40.dp) {
                                onReplace(reply)
                            }
                        }

                        AuraPillButton("Open Aura", false, Modifier.weight(1f), height = 40.dp) {
                            onContinueInAura(activePrompt.ifBlank { selectedText }, reply)
                        }
                    }
                }

                // Custom instruction composer
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(CircleShape)
                        .background(AuraPalette.SurfaceElevated)
                        .border(0.7.dp, AuraPalette.Hairline, CircleShape)
                        .padding(start = 15.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    BasicTextField(
                        value = customInstruction,
                        onValueChange = { customInstruction = it },
                        singleLine = true,
                        textStyle = TextStyle(color = Color.White, fontSize = 14.5.sp),
                        cursorBrush = SolidColor(Color.White),
                        modifier = Modifier.weight(1f).padding(vertical = 8.dp),
                        decorationBox = { inner ->
                            if (customInstruction.isEmpty()) {
                                Text("Ask anything about this text…", fontSize = 14.5.sp, color = AuraPalette.Subtle)
                            }
                            inner()
                        },
                    )
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .auraPress(enabled = busy || customInstruction.isNotBlank()) {
                                if (busy) {
                                    LocalAiEngineHost.cancelGeneration()
                                } else {
                                    val q = customInstruction.trim()
                                    if (q.isNotEmpty()) {
                                        customInstruction = ""
                                        runAction(q)
                                    }
                                }
                            }
                            .clip(CircleShape)
                            .background(if (busy || customInstruction.isNotBlank()) Color.White else AuraPalette.SurfacePill),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (busy) Icons.Default.Stop else Icons.Default.ArrowUpward,
                            contentDescription = if (busy) "Stop" else "Ask",
                            tint = if (busy || customInstruction.isNotBlank()) Color.Black else AuraPalette.Subtle,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
            }
        }
    }
}
