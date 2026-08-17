package com.runanywhere.jobagent.ui.onboarding

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.runanywhere.jobagent.logic.MissingField
import com.runanywhere.jobagent.logic.ProfileCompleteness
import com.runanywhere.jobagent.ui.JobAgentViewModel
import com.runanywhere.jobagent.ui.SetupStep
import com.runanywhere.jobagent.ui.UiState
import com.runanywhere.jobagent.ui.theme.BrandOrange
import com.runanywhere.jobagent.ui.theme.BrandRed

@Composable
fun OnboardingFlow(vm: JobAgentViewModel, ui: UiState) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp),
    ) {
        BrandMark()
        StepDots(ui.setupStep)
        Spacer(Modifier.height(16.dp))
        when (ui.setupStep) {
            SetupStep.WELCOME -> WelcomeStep(onStart = { vm.advanceSetup(SetupStep.RESUME) })
            SetupStep.RESUME -> ResumeStep(vm, ui)
            SetupStep.EXTRACTING -> ExtractingStep()
            SetupStep.REVIEW -> ReviewStep(vm, ui)
            SetupStep.GAPS -> GapsStep(vm, ui)
            SetupStep.PREFS -> PrefsStep(vm, ui)
        }
    }
}

@Composable
private fun BrandMark() {
    Box(
        Modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(RoundedCornerShape(99.dp))
            .background(Brush.horizontalGradient(listOf(BrandOrange, BrandRed))),
    )
    Spacer(Modifier.height(18.dp))
    Text("Jobs", style = MaterialTheme.typography.displaySmall)
}

@Composable
private fun StepDots(step: SetupStep) {
    val order = listOf(SetupStep.WELCOME, SetupStep.RESUME, SetupStep.REVIEW, SetupStep.GAPS, SetupStep.PREFS)
    val active = when (step) {
        SetupStep.EXTRACTING -> SetupStep.RESUME
        else -> step
    }
    val idx = order.indexOf(active).coerceAtLeast(0)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 8.dp)) {
        order.forEachIndexed { i, _ ->
            Box(
                Modifier
                    .height(4.dp)
                    .weight(1f)
                    .clip(RoundedCornerShape(99.dp))
                    .background(if (i <= idx) BrandOrange else MaterialTheme.colorScheme.outline),
            )
        }
    }
}

@Composable
private fun WelcomeStep(onStart: () -> Unit) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Start with your resume", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Upload or paste it once. We fill your profile from that text, you confirm what looks right, and only then can you scan jobs.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "Nothing is submitted for you. Discovery stays locked until this is done.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Button(onClick = onStart, modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            Text("Add resume")
        }
    }
}

@Composable
private fun ResumeStep(vm: JobAgentViewModel, ui: UiState) {
    val ctx = LocalContext.current
    var paste by remember { mutableStateOf(ui.profile.resumeText) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@rememberLauncherForActivityResult
        vm.importResumeBytes(bytes, uri.toString())
    }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Your resume", style = MaterialTheme.typography.headlineSmall)
        Text(
            "PDF or plain text. This becomes the source for skills, experience, and contact details.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (ui.setupError.isNotBlank()) {
            Text(ui.setupError, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }
        Button(onClick = { picker.launch("*/*") }, modifier = Modifier.fillMaxWidth()) {
            Text("Upload file")
        }
        Text("or paste the text", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(
            value = paste,
            onValueChange = { paste = it },
            modifier = Modifier.fillMaxWidth().height(220.dp),
            placeholder = { Text("Paste resume…") },
        )
        Button(
            onClick = { vm.importResume(paste) },
            enabled = paste.trim().length >= 80,
            modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp),
        ) {
            Text(if (paste.trim().length >= 80) "Read resume" else "Need more text")
        }
    }
}

@Composable
private fun ExtractingStep() {
    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 24.dp))
        Spacer(Modifier.height(16.dp))
        Text("Reading your resume", style = MaterialTheme.typography.titleLarge)
        Text("Filling the profile from what’s on the page.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ReviewStep(vm: JobAgentViewModel, ui: UiState) {
    val p = ui.profile
    val missing = ProfileCompleteness.missing(p)
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Check what we pulled", style = MaterialTheme.typography.headlineSmall)
        Text(
            if (missing.isEmpty()) {
                "Looks complete. Confirm to set workplace prefs, then you can discover jobs."
            } else {
                "Some required fields are still blank. Confirm to fill them next."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SummaryRow("Name", p.fullName)
        SummaryRow("Email", p.email)
        SummaryRow("Phone", p.phone)
        SummaryRow("Location", p.location)
        SummaryRow("Skills", p.skills)
        SummaryRow("Experience", p.experience.take(280))
        SummaryRow("Education", p.education.take(180))
        SummaryRow("GitHub", p.githubUsername)
        SummaryRow("Roles", p.preferredRoles)
        Spacer(Modifier.height(8.dp))
        Button(onClick = { vm.confirmReview() }, modifier = Modifier.fillMaxWidth()) {
            Text(if (missing.isEmpty()) "Confirm and continue" else "Fill missing fields")
        }
        OutlinedButton(onClick = { vm.advanceSetup(SetupStep.RESUME) }, modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            Text("Use a different resume")
        }
    }
}

@Composable
private fun GapsStep(vm: JobAgentViewModel, ui: UiState) {
    var p by remember(ui.profile) { mutableStateOf(ui.profile) }
    val missing = ProfileCompleteness.missing(p)
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Finish required details", style = MaterialTheme.typography.headlineSmall)
        Text(
            "These were blank after reading the resume. Fill them, then continue.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (missing.isNotEmpty()) {
            missing.forEach { Text("· ${it.hint}", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        }
        GapField("Full name", p.fullName, missing, "fullName") { p = p.copy(fullName = it) }
        GapField("Email", p.email, missing, "contact") { p = p.copy(email = it) }
        GapField("Phone", p.phone, missing, "contact") { p = p.copy(phone = it) }
        GapField("Location", p.location, missing, "location") { p = p.copy(location = it) }
        GapField("Skills (comma separated)", p.skills, missing, "skills") { p = p.copy(skills = it) }
        GapField("Experience", p.experience, missing, "") { p = p.copy(experience = it) }
        GapField("Education", p.education, missing, "") { p = p.copy(education = it) }
        GapField("GitHub username", p.githubUsername, missing, "") { p = p.copy(githubUsername = it) }
        Button(
            onClick = { vm.saveGapsAndContinue(p) },
            enabled = ProfileCompleteness.missing(p).isEmpty(),
            modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp),
        ) {
            Text(if (missing.isEmpty()) "Continue" else "Fill the blanks to continue")
        }
    }
}

@Composable
private fun PrefsStep(vm: JobAgentViewModel, ui: UiState) {
    var p by remember(ui.profile) { mutableStateOf(ui.profile) }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Workplace prefs", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Optional. You can change filters later from the feed.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        PrefSwitch("Remote", p.remoteOk) { p = p.copy(remoteOk = it) }
        PrefSwitch("Hybrid", p.hybridOk) { p = p.copy(hybridOk = it) }
        PrefSwitch("On-site", p.onsiteOk) { p = p.copy(onsiteOk = it) }
        OutlinedTextField(
            value = p.preferredRoles,
            onValueChange = { p = p.copy(preferredRoles = it) },
            label = { Text("Preferred roles") },
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = p.filterLocations,
            onValueChange = { p = p.copy(filterLocations = it) },
            label = { Text("Locations (comma separated)") },
            modifier = Modifier.fillMaxWidth(),
        )
        Button(onClick = { vm.finishOnboarding(p) }, modifier = Modifier.fillMaxWidth()) {
            Text("Start discovering jobs")
        }
        OutlinedButton(onClick = { vm.finishOnboarding(p) }, modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            Text("Skip prefs")
        }
    }
}

@Composable
private fun PrefSwitch(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        Switch(checked, onChange)
    }
}

@Composable
private fun SummaryRow(label: String, value: String) {
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            value.ifBlank { "Missing" },
            style = MaterialTheme.typography.bodyLarge,
            color = if (value.isBlank()) BrandRed else MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun GapField(label: String, value: String, missing: List<MissingField>, id: String, onChange: (String) -> Unit) {
    val needed = id.isNotBlank() && missing.any { it.id == id }
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(if (needed) "$label *" else label) },
        modifier = Modifier.fillMaxWidth(),
        minLines = if (label.contains("Experience")) 4 else 1,
        isError = needed && value.isBlank(),
    )
}
