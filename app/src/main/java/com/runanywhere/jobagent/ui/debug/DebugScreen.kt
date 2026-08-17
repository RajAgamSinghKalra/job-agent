package com.runanywhere.jobagent.ui.debug

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.runanywhere.jobagent.agent.AgentStatus
import com.runanywhere.jobagent.inference.PcInferenceGateway
import com.runanywhere.jobagent.ui.JobAgentViewModel
import com.runanywhere.jobagent.ui.UiState
import com.runanywhere.jobagent.ui.theme.Emerald

@Composable
fun DebugScreen(vm: JobAgentViewModel, ui: UiState, agent: AgentStatus) {
    var prompt by remember { mutableStateOf("Reply with exactly: ready") }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Status", style = MaterialTheme.typography.titleLarge)
        Line("Link", if (ui.host.reachable) "Online" else "Offline")
        Line("Model", "local")
        Line("Runtime", if (ui.host.reachable) "Ready" else "Offline")
        Line("tok/s", "%.1f".format(PcInferenceGateway.lastTokensPerSec()))
        Line("last latency", "${PcInferenceGateway.lastLatencyMs()} ms")
        Line("last error", ui.host.error.ifBlank { PcInferenceGateway.lastFailure().ifBlank { "—" } })
        Line("phase", "${agent.phase} · ${agent.detail}")
        Line("feed / prepared", "${ui.feed.size} / ${agent.prepared}")
        Button(onClick = { vm.ping() }) { Text("Recheck link") }
        OutlinedTextField(prompt, { prompt = it }, label = { Text("Test prompt") }, modifier = Modifier.fillMaxWidth())
        Button(onClick = { vm.debugChat(prompt) }) { Text("Send") }
        if (ui.pingResult.isNotBlank()) {
            Text(ui.pingResult, color = Emerald)
        }
    }
}

@Composable
private fun Line(k: String, v: String) {
    Text("$k  ·  $v", style = MaterialTheme.typography.bodyMedium)
}
