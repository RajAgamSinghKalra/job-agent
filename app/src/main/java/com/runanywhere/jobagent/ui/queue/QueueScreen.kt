package com.runanywhere.jobagent.ui.queue

import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.runanywhere.jobagent.data.ApplicationRow
import com.runanywhere.jobagent.logic.ApplicationStatus
import com.runanywhere.jobagent.ui.JobAgentViewModel
import com.runanywhere.jobagent.ui.UiState
import org.json.JSONObject

@Composable
fun QueueScreen(vm: JobAgentViewModel, ui: UiState) {
    val ctx = LocalContext.current
    val pending = ui.applications.filter {
        it.status == ApplicationStatus.AWAITING_APPROVAL || it.status == ApplicationStatus.PREPARED || it.status == ApplicationStatus.DRAFT
    }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("Queue", style = MaterialTheme.typography.titleLarge)
        Text("Opening the employer site does not submit. You approve first.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 12.dp))
        if (pending.isEmpty()) {
            Text("Swipe right on a job to prepare a packet.")
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(pending, key = { it.id }) { app ->
                PacketCard(app, ui, onOpen = {
                    runCatching {
                        CustomTabsIntent.Builder().build().launchUrl(ctx, Uri.parse(app.applyUrl))
                    }
                    vm.markApplied(app.id)
                }, onSkip = { vm.setAppStatus(app.id, ApplicationStatus.NO_RESPONSE) })
            }
        }
    }
}

@Composable
private fun PacketCard(app: ApplicationRow, ui: UiState, onOpen: () -> Unit, onSkip: () -> Unit) {
    val packet = runCatching { JSONObject(app.packetJson) }.getOrNull()
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("${app.title}", style = MaterialTheme.typography.titleMedium)
            Text(app.company, style = MaterialTheme.typography.bodyMedium)
            val canOpen = app.applyUrl.isNotBlank()
            Text(
                if (!canOpen) "Preparing packet · will not auto-submit"
                else "Ready · opening the site does not submit",
                style = MaterialTheme.typography.labelMedium,
            )
            packet?.optJSONArray("contact_answers")?.let { arr ->
                Text("FACT FROM PROFILE")
                for (i in 0 until arr.length()) Text("· ${arr.optString(i)}")
            }
            packet?.optJSONArray("screening_answers")?.let { arr ->
                Text("MODEL answers (review)")
                for (i in 0 until arr.length()) Text("· ${arr.optString(i)}")
            }
            if (app.needsInput.isNotBlank()) {
                Text("Needs your input:\n${app.needsInput}", color = MaterialTheme.colorScheme.error)
            }
            val rv = ui.resumes[app.jobId]
            if (rv != null) {
                Text("Resume match ${rv.originalScore}% → ${rv.optimizedScore}%")
                Text(rv.diffJson)
                if (rv.flagged.isNotBlank() && rv.flagged != "[]") Text("Claim checker: ${rv.flagged}", color = MaterialTheme.colorScheme.error)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onOpen,
                    enabled = canOpen,
                ) { Text("Approve & open apply URL") }
                OutlinedButton(onClick = onSkip) { Text("Skip") }
            }
        }
    }
}
