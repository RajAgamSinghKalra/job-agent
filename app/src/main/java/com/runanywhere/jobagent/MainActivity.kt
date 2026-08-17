package com.runanywhere.jobagent

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.runanywhere.jobagent.ui.JobAgentViewModel
import com.runanywhere.jobagent.ui.shell.JobAgentShell
import com.runanywhere.jobagent.ui.theme.JobAgentTheme

class MainActivity : ComponentActivity() {
    private val vm: JobAgentViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleShare(intent)
        setContent {
            JobAgentTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    JobAgentShell(vm)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShare(intent)
    }

    override fun onResume() {
        super.onResume()
        vm.ping()
        vm.refresh()
    }

    private fun handleShare(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        val text = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
        if (text.isBlank()) return
        val url = Regex("https?://\\S+").find(text)?.value.orEmpty()
        vm.ingest(url.ifBlank { "shared://clip" }, text)
    }
}
