package com.runanywhere.jobagent.ui.tracker

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.runanywhere.jobagent.logic.ApplicationStatus
import com.runanywhere.jobagent.ui.JobAgentViewModel
import com.runanywhere.jobagent.ui.UiState
import java.text.DateFormat
import java.util.Date

@Composable
fun TrackerScreen(vm: JobAgentViewModel, ui: UiState) {
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("Tracker", style = MaterialTheme.typography.titleLarge)
        Text("Jobs you swipe right land here.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 12.dp))
        if (ui.applications.isEmpty()) {
            Text("Swipe right on a job to track it.")
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(ui.applications, key = { it.id }) { app ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(app.title, style = MaterialTheme.typography.titleMedium)
                        Text("${app.company} · ${DateFormat.getDateInstance().format(Date(app.createdAt))}")
                        Text(trackerLabel(app.status), style = MaterialTheme.typography.labelMedium)
                        if (app.applyUrl.isNotBlank()) {
                            Text(app.applyUrl, style = MaterialTheme.typography.labelSmall)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(
                                ApplicationStatus.APPLIED,
                                ApplicationStatus.INTERVIEW,
                                ApplicationStatus.REJECTED,
                                ApplicationStatus.OFFER,
                                ApplicationStatus.NO_RESPONSE,
                            ).forEach { st ->
                                FilterChip(app.status == st, { vm.setAppStatus(app.id, st) }, { Text(chipLabel(st)) })
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun trackerLabel(status: ApplicationStatus): String = when (status) {
    ApplicationStatus.DRAFT -> "Preparing"
    ApplicationStatus.PREPARED, ApplicationStatus.AWAITING_APPROVAL -> "Ready to apply"
    ApplicationStatus.OPENED -> "Opened"
    ApplicationStatus.APPLIED -> "Applied"
    ApplicationStatus.INTERVIEW -> "Interview"
    ApplicationStatus.REJECTED -> "Rejected"
    ApplicationStatus.OFFER -> "Offer"
    ApplicationStatus.NO_RESPONSE -> "No response"
}

private fun chipLabel(status: ApplicationStatus): String = when (status) {
    ApplicationStatus.APPLIED -> "applied"
    ApplicationStatus.INTERVIEW -> "interview"
    ApplicationStatus.REJECTED -> "rejected"
    ApplicationStatus.OFFER -> "offer"
    ApplicationStatus.NO_RESPONSE -> "no response"
    else -> status.name.lowercase().replace('_', ' ')
}
