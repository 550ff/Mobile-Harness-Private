package com.jarves.mh.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.jarves.mh.model.Project
import com.jarves.mh.runtime.ForgeWorkspaceIntel
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class WorkspaceFileNode(
    val file: File,
    val name: String,
    val isDir: Boolean,
    val sizeBytes: Long,
)

/** Clean glassy file browser & monospace code viewer for the active Antigravity workspace. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ForgeWorkspaceFilesSheet(
    project: Project,
    onToast: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    val rootDir = remember(project.id, project.rootPath) {
        ForgeWorkspaceIntel.resolveProjectRoot(context.filesDir, project.id, project.rootPath)
    }
    var currentDir by remember(rootDir) { mutableStateOf(rootDir) }
    var entries by remember { mutableStateOf<List<WorkspaceFileNode>>(emptyList()) }
    var openedFile by remember { mutableStateOf<File?>(null) }
    var openedContent by remember { mutableStateOf<String?>(null) }
    var reloadTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(currentDir, reloadTick) {
        entries = withContext(Dispatchers.IO) {
            val skip = setOf(".git", "node_modules", ".gradle", "build", "__pycache__")
            currentDir.listFiles().orEmpty()
                .filter { it.name !in skip }
                .map { WorkspaceFileNode(it, it.name, it.isDirectory, if (it.isFile) it.length() else 0L) }
                .sortedWith(compareBy<WorkspaceFileNode>({ !it.isDir }, { it.name.lowercase() }))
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
                .heightIn(min = 380.dp, max = 640.dp)
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (openedFile != null) {
                    IconButton(
                        onClick = {
                            openedFile = null
                            openedContent = null
                        },
                        modifier = Modifier.size(34.dp),
                    ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = ForgeGlass.Ink, modifier = Modifier.size(18.dp)) }
                } else if (currentDir != rootDir) {
                    IconButton(
                        onClick = { currentDir.parentFile?.let { currentDir = it } },
                        modifier = Modifier.size(34.dp),
                    ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Up", tint = ForgeGlass.Ink, modifier = Modifier.size(18.dp)) }
                }
                Column(modifier = Modifier.weight(1f).padding(start = 4.dp)) {
                    Text(
                        openedFile?.name ?: currentDir.name.ifBlank { project.name },
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = ForgeGlass.Ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val rel = runCatching {
                        (openedFile ?: currentDir).relativeTo(rootDir).invariantSeparatorsPath
                    }.getOrDefault("")
                    Text(
                        if (rel.isBlank()) "/workspace/${project.slug}" else rel,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        color = ForgeGlass.Muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (openedContent != null) {
                    IconButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(openedContent.orEmpty()))
                            onToast("Copied file")
                        },
                        modifier = Modifier.size(34.dp),
                    ) { Icon(Icons.Default.ContentCopy, "Copy", tint = ForgeGlass.Ink, modifier = Modifier.size(16.dp)) }
                } else {
                    IconButton(onClick = { reloadTick++ }, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Default.Refresh, "Refresh", tint = ForgeGlass.Muted, modifier = Modifier.size(17.dp))
                    }
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Default.Close, "Close", tint = ForgeGlass.Muted, modifier = Modifier.size(18.dp))
                }
            }

            if (openedFile != null) {
                val vScroll = rememberScrollState()
                val hScroll = rememberScrollState()
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xCC06070A))
                        .border(0.8.dp, ForgeGlass.Hairline, RoundedCornerShape(14.dp)),
                ) {
                    SelectionContainer {
                        Text(
                            openedContent ?: "Loading…",
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(vScroll)
                                .horizontalScroll(hScroll)
                                .padding(12.dp),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            lineHeight = 16.sp,
                            color = ForgeGlass.Ink,
                        )
                    }
                }
            } else if (entries.isEmpty()) {
                Box(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Empty workspace folder", fontSize = 13.sp, color = ForgeGlass.Muted)
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(entries, key = { it.file.absolutePath }) { node ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(ForgeGlass.GlassLow)
                                .border(0.6.dp, ForgeGlass.Hairline, RoundedCornerShape(12.dp))
                                .clickable {
                                    if (node.isDir) {
                                        currentDir = node.file
                                    } else {
                                        openedFile = node.file
                                        openedContent = null
                                        scope.launch {
                                            openedContent = withContext(Dispatchers.IO) {
                                                runCatching {
                                                    if (node.sizeBytes > 256 * 1024L) {
                                                        node.file.inputStream().use { inp ->
                                                            val buf = ByteArray(128 * 1024)
                                                            val n = inp.read(buf)
                                                            String(buf, 0, n.coerceAtLeast(0), Charsets.UTF_8) +
                                                                "\n\n[Truncated — file exceeds 256 KB]"
                                                        }
                                                    } else {
                                                        node.file.readText(Charsets.UTF_8)
                                                    }
                                                }.getOrElse { "Could not read file: ${it.message}" }
                                            }
                                        }
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                if (node.isDir) Icons.Default.Folder else Icons.Default.Description,
                                contentDescription = null,
                                tint = if (node.isDir) ForgeGlass.Ink else ForgeGlass.Muted,
                                modifier = Modifier.size(17.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                node.name,
                                fontSize = 13.5.sp,
                                fontWeight = if (node.isDir) FontWeight.Medium else FontWeight.Normal,
                                color = ForgeGlass.Ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (!node.isDir) {
                                Text(
                                    ForgeWorkspaceIntel.formatBytes(node.sizeBytes),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp,
                                    color = ForgeGlass.Subtle,
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}
