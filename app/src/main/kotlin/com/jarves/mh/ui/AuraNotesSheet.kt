package com.jarves.mh.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarves.mh.model.LocalNoteItem

/**
 * Pure OLED black & white local Notes & Tasks vault sheet.
 * Displays items captured directly by the user or saved via Aura's local @Tool calls.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AuraNotesSheet(
    notes: List<LocalNoteItem>,
    onAddNote: (title: String, body: String, isTask: Boolean) -> Unit,
    onToggleTask: (String) -> Unit,
    onDeleteNote: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var filter by rememberSaveable { mutableStateOf("ALL") }
    var titleInput by rememberSaveable { mutableStateOf("") }
    var bodyInput by rememberSaveable { mutableStateOf("") }
    var asTask by rememberSaveable { mutableStateOf(true) }

    val filtered = when (filter) {
        "TASKS" -> notes.filter { it.isTask }
        "NOTES" -> notes.filter { !it.isTask }
        else -> notes
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = AuraPalette.Surface,
        contentColor = Color.White,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 660.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Notes & Tasks", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    val openTasks = notes.count { it.isTask && !it.completed }
                    Text(
                        "$openTasks open tasks · ${notes.size} local items",
                        fontSize = 12.sp,
                        color = AuraPalette.Muted,
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Default.Close, "Close", tint = AuraPalette.Muted, modifier = Modifier.size(18.dp))
                }
            }

            // Filter Segmented Strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(CircleShape)
                    .background(Color.Black)
                    .border(0.7.dp, AuraPalette.Hairline, CircleShape)
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                AuraChip("All (${notes.size})", filter == "ALL", Modifier.weight(1f)) { filter = "ALL" }
                AuraChip("Tasks", filter == "TASKS", Modifier.weight(1f)) { filter = "TASKS" }
                AuraChip("Notes", filter == "NOTES", Modifier.weight(1f)) { filter = "NOTES" }
            }

            // Quick Capture Box
            AuraCard(elevated = false, padding = 13.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = titleInput,
                        onValueChange = { titleInput = it },
                        singleLine = true,
                        placeholder = { Text(if (asTask) "New task…" else "Note title…") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                    )
                    OutlinedTextField(
                        value = bodyInput,
                        onValueChange = { bodyInput = it },
                        maxLines = 3,
                        placeholder = { Text("Details (optional)") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        AuraChip(if (asTask) "Checkable Task" else "Plain Note", asTask) { asTask = !asTask }
                        AuraPillButton("Save", true, height = 38.dp, enabled = titleInput.isNotBlank()) {
                            onAddNote(titleInput, bodyInput, asTask)
                            titleInput = ""
                            bodyInput = ""
                        }
                    }
                }
            }

            if (filtered.isEmpty()) {
                Text(
                    "Nothing saved yet. Tell Aura \"save a task to revise Physics\" or add one above.",
                    fontSize = 12.5.sp,
                    color = AuraPalette.Muted,
                )
            } else {
                filtered.forEach { item ->
                    AuraCard(elevated = true, cornerRadius = 16.dp, padding = 12.dp) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (item.isTask) {
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(if (item.completed) Color.White else Color.Transparent)
                                        .border(1.2.dp, Color.White, CircleShape)
                                        .clickable { onToggleTask(item.id) },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (item.completed) {
                                        Icon(Icons.Default.Check, "Done", tint = Color.Black, modifier = Modifier.size(14.dp))
                                    }
                                }
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    item.title,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (item.completed) AuraPalette.Muted else Color.White,
                                    textDecoration = if (item.completed) TextDecoration.LineThrough else TextDecoration.None,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (item.body.isNotBlank()) {
                                    Text(
                                        item.body,
                                        fontSize = 12.sp,
                                        color = AuraPalette.Muted,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Text(
                                    if (item.isTask) {
                                        if (item.completed) "TASK · DONE" else "TASK"
                                    } else {
                                        "NOTE"
                                    },
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 9.5.sp,
                                    color = AuraPalette.Subtle,
                                )
                            }
                            IconButton(onClick = { onDeleteNote(item.id) }, modifier = Modifier.size(30.dp)) {
                                Icon(Icons.Default.Delete, "Delete", tint = AuraPalette.Subtle, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
        }
    }
}
