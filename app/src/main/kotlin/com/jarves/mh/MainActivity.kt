package com.jarves.mh

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.content.IntentCompat
import com.jarves.mh.ui.AuraApp
import com.jarves.mh.ui.AuraTheme
import com.jarves.mh.ui.AuraViewModel

class MainActivity : ComponentActivity() {
    private val viewModel: AuraViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.BLACK),
            navigationBarStyle = SystemBarStyle.dark(Color.BLACK),
        )
        handleIncomingIntent(intent)
        setContent {
            AuraTheme {
                AuraApp(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return

        // 1. Continuation handoff from ProcessTextActivity overlay
        val contPrompt = intent.getStringExtra(EXTRA_CONTINUE_PROMPT)
        val contReply = intent.getStringExtra(EXTRA_CONTINUE_REPLY)
        if (!contPrompt.isNullOrBlank() && !contReply.isNullOrBlank()) {
            intent.removeExtra(EXTRA_CONTINUE_PROMPT)
            intent.removeExtra(EXTRA_CONTINUE_REPLY)
            viewModel.ingestExternalTurn(contPrompt, contReply)
            return
        }

        // 2. Android Share Sheet (`ACTION_SEND`)
        if (intent.action == Intent.ACTION_SEND) {
            val type = intent.type.orEmpty()
            when {
                type.startsWith("text/") -> {
                    val shared = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()
                    if (!shared.isNullOrEmpty()) {
                        intent.removeExtra(Intent.EXTRA_TEXT)
                        viewModel.receiveSharedText(shared)
                    }
                }
                type.startsWith("image/") -> {
                    val uri = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                    if (uri != null) {
                        intent.removeExtra(Intent.EXTRA_STREAM)
                        viewModel.receiveSharedImage(uri)
                    }
                }
            }
        }
    }

    companion object {
        const val EXTRA_CONTINUE_PROMPT = "com.jarves.mh.EXTRA_CONTINUE_PROMPT"
        const val EXTRA_CONTINUE_REPLY = "com.jarves.mh.EXTRA_CONTINUE_REPLY"
    }
}
