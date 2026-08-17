package com.runanywhere.jobagent.ui.profile

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.runanywhere.jobagent.data.StoredProfile
import com.runanywhere.jobagent.logic.ProfileCompleteness
import com.runanywhere.jobagent.ui.JobAgentViewModel
import com.runanywhere.jobagent.ui.UiState
import com.runanywhere.jobagent.ui.filters.FilterPanel
import com.runanywhere.jobagent.ui.theme.BrandRed

@Composable
fun ProfileScreen(vm: JobAgentViewModel, ui: UiState) {
    var p by remember(ui.profile) { mutableStateOf(ui.profile) }
    val missing = ProfileCompleteness.missing(p)
    val ctx = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@rememberLauncherForActivityResult
        vm.importResumeBytes(bytes, uri.toString())
    }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Profile", style = MaterialTheme.typography.titleLarge)
        Text("Filled from your resume. Stored on this phone.", style = MaterialTheme.typography.bodySmall)
        if (missing.isNotEmpty()) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Discovery is locked until these are filled", color = BrandRed, style = MaterialTheme.typography.titleMedium)
                    missing.forEach { Text("· ${it.hint}", style = MaterialTheme.typography.bodySmall) }
                }
            }
        }
        if (ui.setupError.isNotBlank()) {
            Text(ui.setupError, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }
        field("Full name", p.fullName) { p = p.copy(fullName = it) }
        field("Email", p.email) { p = p.copy(email = it) }
        field("Phone", p.phone) { p = p.copy(phone = it) }
        field("Location", p.location) { p = p.copy(location = it) }
        field("Work authorization", p.workAuth) { p = p.copy(workAuth = it) }
        field("Skills (comma separated)", p.skills) { p = p.copy(skills = it) }
        field("Experience", p.experience) { p = p.copy(experience = it) }
        field("Education", p.education) { p = p.copy(education = it) }
        field("GitHub username", p.githubUsername) { p = p.copy(githubUsername = it) }
        field("GitHub token (optional, stays local)", p.githubToken) { p = p.copy(githubToken = it) }
        field("Portfolio URL", p.portfolioUrl) { p = p.copy(portfolioUrl = it) }
        field("Objective", p.objective) { p = p.copy(objective = it) }
        field("Extra ATS boards (kind:slug:Name)", p.extraBoards) { p = p.copy(extraBoards = it) }
        FilterPanel(profile = p, onChange = { p = it }, onApply = { vm.saveFilters(p) }, showApply = true, nestedScroll = false)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Autopilot prepare (never submit)", Modifier.weight(1f))
            Switch(p.autopilotEnabled, { p = p.copy(autopilotEnabled = it) })
        }
        field("Resume text", p.resumeText) { p = p.copy(resumeText = it) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { picker.launch("*/*") }) { Text("Replace resume") }
            Button(onClick = { vm.importResume(p.resumeText) }) { Text("Re-read resume") }
        }
        Button(onClick = { vm.saveProfile(p) }, modifier = Modifier.fillMaxWidth()) {
            Text(if (missing.isEmpty()) "Save locally" else "Save (still missing required fields)")
        }
        Text("Learned from swipes:\n${p.preferenceBrief.ifBlank { "(none yet)" }}", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun field(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        modifier = Modifier.fillMaxWidth(),
        minLines = if (label.contains("Resume") || label.contains("Experience")) 4 else 1,
    )
}
