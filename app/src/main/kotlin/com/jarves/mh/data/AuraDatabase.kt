package com.jarves.mh.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.jarves.mh.model.AiPersonaChat
import com.jarves.mh.model.ChatTurn
import com.jarves.mh.model.LearnedRule
import com.jarves.mh.model.LocalNoteItem
import com.jarves.mh.model.PendingDeviceAction
import com.jarves.mh.model.RuleCategory
import com.jarves.mh.model.StyleProfile
import com.jarves.mh.model.TrainingExample

/** Storage contract for local notes/tasks so AuraDeviceToolSet is 100% JVM unit-testable. */
interface AuraNotesStore {
    fun listNotes(query: String = "", onlyOpenTasks: Boolean = false): List<LocalNoteItem>
    fun upsertNote(note: LocalNoteItem)
    fun completeTaskByIdOrTitle(idOrTitle: String): LocalNoteItem?
    fun toggleNoteCompleted(noteId: String)
    fun deleteNote(noteId: String)
}

/**
 * 100% local SQLite storage for chats, messages (with Action Cards), notes/tasks,
 * auto-learned style DNA, learned routines/procedures, and user-trained Q&A examples.
 * Zero cloud sync, zero external telemetry.
 */
class AuraDatabase(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION), AuraNotesStore {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE chats (
                id TEXT PRIMARY KEY,
                title TEXT NOT NULL,
                purpose TEXT NOT NULL DEFAULT '',
                updated_at INTEGER NOT NULL,
                use_global_memory INTEGER NOT NULL DEFAULT 1,
                temperature REAL NOT NULL DEFAULT 0.7
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE messages (
                id TEXT PRIMARY KEY,
                chat_id TEXT NOT NULL,
                from_user INTEGER NOT NULL,
                text TEXT NOT NULL,
                image_path TEXT,
                tokens_per_sec REAL NOT NULL DEFAULT 0,
                ttft_ms INTEGER NOT NULL DEFAULT 0,
                feedback INTEGER NOT NULL DEFAULT 0,
                learned_note TEXT,
                actions_json TEXT,
                created_at INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX idx_messages_chat ON messages(chat_id, created_at)")

        db.execSQL(
            """
            CREATE TABLE learned_rules (
                id TEXT PRIMARY KEY,
                chat_id TEXT,
                category TEXT NOT NULL,
                content TEXT NOT NULL,
                pinned INTEGER NOT NULL DEFAULT 0,
                confidence INTEGER NOT NULL DEFAULT 1,
                source TEXT NOT NULL DEFAULT 'auto',
                created_at INTEGER NOT NULL
            )
            """.trimIndent(),
        )

        db.execSQL(
            """
            CREATE TABLE training_examples (
                id TEXT PRIMARY KEY,
                chat_id TEXT,
                user_prompt TEXT NOT NULL,
                ideal_response TEXT NOT NULL,
                created_at INTEGER NOT NULL
            )
            """.trimIndent(),
        )

        db.execSQL(
            """
            CREATE TABLE style_profile (
                id INTEGER PRIMARY KEY CHECK (id = 1),
                total_turns INTEGER NOT NULL DEFAULT 0,
                avg_words REAL NOT NULL DEFAULT 0,
                casual_score REAL NOT NULL DEFAULT 0,
                concise_score REAL NOT NULL DEFAULT 0.5,
                structured_score REAL NOT NULL DEFAULT 0.3,
                hinglish_score REAL NOT NULL DEFAULT 0,
                custom_tone_tag TEXT NOT NULL DEFAULT ''
            )
            """.trimIndent(),
        )
        db.execSQL("INSERT INTO style_profile (id) VALUES (1)")

        createNotesTable(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            createNotesTable(db)
            runCatching { db.execSQL("ALTER TABLE messages ADD COLUMN actions_json TEXT") }
        }
    }

    private fun createNotesTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS notes_tasks (
                id TEXT PRIMARY KEY,
                title TEXT NOT NULL,
                body TEXT NOT NULL DEFAULT '',
                is_task INTEGER NOT NULL DEFAULT 0,
                completed INTEGER NOT NULL DEFAULT 0,
                pinned INTEGER NOT NULL DEFAULT 0,
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_notes_updated ON notes_tasks(pinned DESC, completed ASC, updated_at DESC)")
    }

    // --- Chats ---

    fun listChats(): List<AiPersonaChat> = readableDatabase.rawQuery(
        "SELECT id, title, purpose, updated_at, use_global_memory, temperature FROM chats ORDER BY updated_at DESC",
        null,
    ).use { c ->
        buildList {
            while (c.moveToNext()) {
                add(
                    AiPersonaChat(
                        id = c.getString(0),
                        title = c.getString(1),
                        purpose = c.getString(2),
                        updatedAtMillis = c.getLong(3),
                        useGlobalMemory = c.getInt(4) != 0,
                        temperature = c.getDouble(5),
                    ),
                )
            }
        }
    }

    fun upsertChat(chat: AiPersonaChat) {
        val values = ContentValues().apply {
            put("id", chat.id)
            put("title", chat.title)
            put("purpose", chat.purpose)
            put("updated_at", chat.updatedAtMillis)
            put("use_global_memory", if (chat.useGlobalMemory) 1 else 0)
            put("temperature", chat.temperature)
        }
        writableDatabase.insertWithOnConflict("chats", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun deleteChat(chatId: String) {
        val db = writableDatabase
        db.delete("messages", "chat_id = ?", arrayOf(chatId))
        db.delete("learned_rules", "chat_id = ?", arrayOf(chatId))
        db.delete("training_examples", "chat_id = ?", arrayOf(chatId))
        db.delete("chats", "id = ?", arrayOf(chatId))
    }

    // --- Messages ---

    fun listMessages(chatId: String): List<ChatTurn> = readableDatabase.rawQuery(
        """
        SELECT id, chat_id, from_user, text, image_path, tokens_per_sec, ttft_ms, feedback, learned_note, actions_json, created_at
        FROM messages WHERE chat_id = ? ORDER BY created_at ASC
        """.trimIndent(),
        arrayOf(chatId),
    ).use { c ->
        buildList {
            while (c.moveToNext()) {
                add(
                    ChatTurn(
                        id = c.getString(0),
                        chatId = c.getString(1),
                        fromUser = c.getInt(2) != 0,
                        text = c.getString(3),
                        imagePath = c.getString(4),
                        tokensPerSec = c.getFloat(5),
                        ttftMillis = c.getLong(6),
                        feedback = c.getInt(7),
                        learnedNote = c.getString(8),
                        actions = PendingDeviceAction.decodeList(c.getString(9)),
                        createdAtMillis = c.getLong(10),
                    ),
                )
            }
        }
    }

    fun upsertMessage(turn: ChatTurn) {
        val values = ContentValues().apply {
            put("id", turn.id)
            put("chat_id", turn.chatId)
            put("from_user", if (turn.fromUser) 1 else 0)
            put("text", turn.text)
            put("image_path", turn.imagePath)
            put("tokens_per_sec", turn.tokensPerSec)
            put("ttft_ms", turn.ttftMillis)
            put("feedback", turn.feedback)
            put("learned_note", turn.learnedNote)
            put("actions_json", PendingDeviceAction.encodeList(turn.actions))
            put("created_at", turn.createdAtMillis)
        }
        writableDatabase.insertWithOnConflict("messages", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    // --- Local Notes & Tasks ---

    override fun listNotes(query: String, onlyOpenTasks: Boolean): List<LocalNoteItem> {
        val whereClauses = mutableListOf<String>()
        val args = mutableListOf<String>()
        if (onlyOpenTasks) {
            whereClauses += "is_task = 1 AND completed = 0"
        }
        val clean = query.trim()
        if (clean.isNotEmpty()) {
            whereClauses += "(LOWER(title) LIKE ? OR LOWER(body) LIKE ?)"
            val like = "%${clean.lowercase()}%"
            args += like
            args += like
        }
        val whereSql = if (whereClauses.isEmpty()) "" else "WHERE " + whereClauses.joinToString(" AND ")
        return readableDatabase.rawQuery(
            """
            SELECT id, title, body, is_task, completed, pinned, created_at, updated_at
            FROM notes_tasks $whereSql
            ORDER BY pinned DESC, completed ASC, updated_at DESC
            LIMIT 100
            """.trimIndent(),
            args.toTypedArray(),
        ).use { c ->
            buildList {
                while (c.moveToNext()) {
                    add(
                        LocalNoteItem(
                            id = c.getString(0),
                            title = c.getString(1),
                            body = c.getString(2),
                            isTask = c.getInt(3) != 0,
                            completed = c.getInt(4) != 0,
                            pinned = c.getInt(5) != 0,
                            createdAtMillis = c.getLong(6),
                            updatedAtMillis = c.getLong(7),
                        ),
                    )
                }
            }
        }
    }

    override fun upsertNote(note: LocalNoteItem) {
        val values = ContentValues().apply {
            put("id", note.id)
            put("title", note.title)
            put("body", note.body)
            put("is_task", if (note.isTask) 1 else 0)
            put("completed", if (note.completed) 1 else 0)
            put("pinned", if (note.pinned) 1 else 0)
            put("created_at", note.createdAtMillis)
            put("updated_at", note.updatedAtMillis)
        }
        writableDatabase.insertWithOnConflict("notes_tasks", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    override fun completeTaskByIdOrTitle(idOrTitle: String): LocalNoteItem? {
        val key = idOrTitle.trim()
        if (key.isEmpty()) return null
        val all = listNotes(onlyOpenTasks = true)
        val match = all.firstOrNull { it.id.equals(key, ignoreCase = true) }
            ?: all.firstOrNull { it.title.equals(key, ignoreCase = true) }
            ?: all.firstOrNull { it.title.contains(key, ignoreCase = true) }
            ?: return null
        val updated = match.copy(completed = true, updatedAtMillis = System.currentTimeMillis())
        upsertNote(updated)
        return updated
    }

    override fun toggleNoteCompleted(noteId: String) {
        val current = listNotes().firstOrNull { it.id == noteId } ?: return
        upsertNote(
            current.copy(
                isTask = true,
                completed = !current.completed,
                updatedAtMillis = System.currentTimeMillis(),
            ),
        )
    }

    override fun deleteNote(noteId: String) {
        writableDatabase.delete("notes_tasks", "id = ?", arrayOf(noteId))
    }

    // --- Learned Rules & Procedures ---

    fun listRules(): List<LearnedRule> = readableDatabase.rawQuery(
        "SELECT id, chat_id, category, content, pinned, confidence, source, created_at FROM learned_rules ORDER BY pinned DESC, confidence DESC, created_at DESC",
        null,
    ).use { c ->
        buildList {
            while (c.moveToNext()) {
                add(
                    LearnedRule(
                        id = c.getString(0),
                        chatId = c.getString(1),
                        category = runCatching { RuleCategory.valueOf(c.getString(2)) }.getOrDefault(RuleCategory.FACT),
                        content = c.getString(3),
                        pinned = c.getInt(4) != 0,
                        confidence = c.getInt(5),
                        source = c.getString(6),
                        createdAtMillis = c.getLong(7),
                    ),
                )
            }
        }
    }

    fun upsertRule(rule: LearnedRule) {
        val values = ContentValues().apply {
            put("id", rule.id)
            put("chat_id", rule.chatId)
            put("category", rule.category.name)
            put("content", rule.content)
            put("pinned", if (rule.pinned) 1 else 0)
            put("confidence", rule.confidence)
            put("source", rule.source)
            put("created_at", rule.createdAtMillis)
        }
        writableDatabase.insertWithOnConflict("learned_rules", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun incrementRuleConfidence(ruleId: String) {
        writableDatabase.execSQL(
            "UPDATE learned_rules SET confidence = MIN(confidence + 1, 20) WHERE id = ?",
            arrayOf(ruleId),
        )
    }

    fun deleteRule(ruleId: String) {
        writableDatabase.delete("learned_rules", "id = ?", arrayOf(ruleId))
    }

    // --- Few-Shot Training Examples ---

    fun listExamples(): List<TrainingExample> = readableDatabase.rawQuery(
        "SELECT id, chat_id, user_prompt, ideal_response, created_at FROM training_examples ORDER BY created_at DESC",
        null,
    ).use { c ->
        buildList {
            while (c.moveToNext()) {
                add(
                    TrainingExample(
                        id = c.getString(0),
                        chatId = c.getString(1),
                        userPrompt = c.getString(2),
                        idealResponse = c.getString(3),
                        createdAtMillis = c.getLong(4),
                    ),
                )
            }
        }
    }

    fun upsertExample(example: TrainingExample) {
        val values = ContentValues().apply {
            put("id", example.id)
            put("chat_id", example.chatId)
            put("user_prompt", example.userPrompt)
            put("ideal_response", example.idealResponse)
            put("created_at", example.createdAtMillis)
        }
        writableDatabase.insertWithOnConflict("training_examples", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun deleteExample(exampleId: String) {
        writableDatabase.delete("training_examples", "id = ?", arrayOf(exampleId))
    }

    // --- Style Profile ---

    fun loadStyleProfile(): StyleProfile = readableDatabase.rawQuery(
        "SELECT total_turns, avg_words, casual_score, concise_score, structured_score, hinglish_score, custom_tone_tag FROM style_profile WHERE id = 1",
        null,
    ).use { c ->
        if (!c.moveToFirst()) return@use StyleProfile()
        StyleProfile(
            totalUserTurns = c.getInt(0),
            avgUserWords = c.getFloat(1),
            casualScore = c.getFloat(2),
            conciseScore = c.getFloat(3),
            structuredScore = c.getFloat(4),
            hinglishScore = c.getFloat(5),
            customToneTag = c.getString(6).orEmpty(),
        )
    }

    fun saveStyleProfile(profile: StyleProfile) {
        val values = ContentValues().apply {
            put("id", 1)
            put("total_turns", profile.totalUserTurns)
            put("avg_words", profile.avgUserWords)
            put("casual_score", profile.casualScore)
            put("concise_score", profile.conciseScore)
            put("structured_score", profile.structuredScore)
            put("hinglish_score", profile.hinglishScore)
            put("custom_tone_tag", profile.customToneTag)
        }
        writableDatabase.insertWithOnConflict("style_profile", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun resetBrain() {
        val db = writableDatabase
        db.delete("learned_rules", null, null)
        db.delete("training_examples", null, null)
        saveStyleProfile(StyleProfile())
    }

    companion object {
        private const val DB_NAME = "aura_local.db"
        private const val DB_VERSION = 2
    }
}
