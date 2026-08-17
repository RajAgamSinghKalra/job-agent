package com.runanywhere.jobagent.ui.swipe

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.runanywhere.jobagent.agent.AgentStatus
import com.runanywhere.jobagent.data.StoredJob
import com.runanywhere.jobagent.logic.EmploymentKind
import com.runanywhere.jobagent.logic.HtmlText
import com.runanywhere.jobagent.logic.JobFacets
import com.runanywhere.jobagent.logic.ProfileCompleteness
import com.runanywhere.jobagent.logic.Seniority
import com.runanywhere.jobagent.logic.SwipeAction
import com.runanywhere.jobagent.ui.JobAgentViewModel
import com.runanywhere.jobagent.ui.UiState
import com.runanywhere.jobagent.ui.filters.FilterPanel
import com.runanywhere.jobagent.ui.filters.activeFilterCount
import com.runanywhere.jobagent.ui.theme.Amber
import com.runanywhere.jobagent.ui.theme.Emerald
import java.text.DateFormat
import java.util.Date
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SwipeScreen(vm: JobAgentViewModel, ui: UiState, agent: AgentStatus) {
    val job = ui.feed.firstOrNull()
    var showFilters by remember { mutableStateOf(false) }
    var draft by remember(ui.profile) { mutableStateOf(ui.profile) }
    val filterCount = activeFilterCount(ui.profile)
    val ready = ProfileCompleteness.canDiscover(ui.profile)
    if (!ready) {
        val missing = ProfileCompleteness.missing(ui.profile)
        Column(
            Modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Finish setup first", style = MaterialTheme.typography.headlineSmall)
            Text(
                missing.firstOrNull()?.hint ?: "Your profile still has required blanks.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))
            Button(onClick = { vm.goToProfile() }) { Text("Open profile") }
        }
        return
    }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${agent.discovered} found · ${agent.filteredOut} filtered · ${ui.feed.size} to swipe",
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = {
                draft = ui.profile
                showFilters = true
            }) {
                BadgedBox(badge = { if (filterCount > 0) Badge { Text("$filterCount") } }) {
                    Icon(Icons.Outlined.FilterList, contentDescription = "Filters")
                }
            }
            TextButton(onClick = { vm.scan() }, enabled = !agent.busy && ready) { Text(if (agent.busy) "Working…" else "Scan") }
        }
        if (agent.busy) {
            val total = agent.progressTotal
            if (total > 0) {
                LinearProgressIndicator(
                    progress = { (agent.progressCurrent + 1).coerceAtMost(total) / total.toFloat() },
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                )
            } else {
                LinearProgressIndicator(Modifier.fillMaxWidth().padding(bottom = 12.dp))
            }
        }
        if (job == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (agent.busy) {
                        Text("Still working", style = MaterialTheme.typography.titleMedium)
                        Text(
                            agent.detail.ifBlank { "Fetching and ranking jobs. Cards show up as soon as the first batch is ready." },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Text(
                            if (activeFilterCount(ui.profile) > 0) "No jobs match these filters." else "No jobs in the feed yet.",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            if (activeFilterCount(ui.profile) > 0) {
                                "Loosen location, on-site, or role filters — this uses jobs already on the phone."
                            } else {
                                "Set filters, then scan public boards — or share a job URL into the app."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = { vm.scan() }, enabled = !agent.busy) { Text("Discover jobs") }
                        TextButton(onClick = {
                            draft = ui.profile
                            showFilters = true
                        }) { Text("Open filters") }
                    }
                }
            }
        } else {
            Box(Modifier.weight(1f).clipToBounds()) {
                key(job.job.id) {
                    SwipeCard(job, onSwipe = { vm.swipe(job.job.id, it) })
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                OutlinedButton(onClick = { vm.swipe(job.job.id, SwipeAction.LEFT) }) { Text("Nope") }
                OutlinedButton(onClick = { vm.swipe(job.job.id, SwipeAction.UP) }) { Text("Save") }
                Button(onClick = { vm.swipe(job.job.id, SwipeAction.RIGHT) }) { Text("Apply") }
            }
            TextButton(onClick = { vm.swipe(job.job.id, SwipeAction.HIDE_COMPANY) }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text("Hide ${job.job.company}")
            }
        }
    }
    if (showFilters) {
        ModalBottomSheet(onDismissRequest = {
            vm.saveFilters(draft)
            showFilters = false
        }) {
            FilterPanel(
                profile = draft,
                onChange = { draft = it },
                onApply = {
                    vm.saveFilters(draft)
                    showFilters = false
                },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SwipeCard(row: StoredJob, onSwipe: (SwipeAction) -> Unit) {
    val x = remember(row.job.id) { Animatable(0f) }
    val y = remember(row.job.id) { Animatable(0f) }
    val scope = rememberCoroutineScope()
    fun fling(action: SwipeAction) {
        scope.launch {
            when (action) {
                SwipeAction.RIGHT -> x.animateTo(1200f, tween(160))
                SwipeAction.LEFT -> x.animateTo(-1200f, tween(160))
                SwipeAction.UP, SwipeAction.HIDE_COMPANY -> y.animateTo(-1200f, tween(160))
                else -> { }
            }
            onSwipe(action)
        }
    }
    Card(
        modifier = Modifier
            .fillMaxSize()
            .offset { IntOffset(x.value.roundToInt(), y.value.roundToInt()) }
            .graphicsLayer { rotationZ = x.value / 28f }
            .pointerInput(row.job.id) {
                detectDragGestures(
                    onDragEnd = {
                        when {
                            x.value > 220 -> fling(SwipeAction.RIGHT)
                            x.value < -220 -> fling(SwipeAction.LEFT)
                            y.value < -200 -> fling(SwipeAction.UP)
                            else -> scope.launch {
                                x.animateTo(0f)
                                y.animateTo(0f)
                            }
                        }
                    },
                    onDrag = { change, amount ->
                        change.consume()
                        scope.launch {
                            x.snapTo(x.value + amount.x)
                            y.snapTo(y.value + amount.y)
                        }
                    },
                )
            },
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(),
        elevation = CardDefaults.cardElevation(8.dp),
    ) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
        ) {
            Text(row.job.title, style = MaterialTheme.typography.headlineSmall)
            Text(row.job.company, style = MaterialTheme.typography.titleMedium, color = Emerald)
            Text(
                listOfNotNull(
                    row.job.location.ifBlank { null },
                    row.job.workMode.name.lowercase().takeIf { it != "unknown" },
                    facetHours(row),
                    facetSeniority(row),
                    salary(row),
                    row.job.postedAtMillis?.let { DateFormat.getDateInstance().format(Date(it)) },
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Score("Fit", row.scores.fit, Emerald)
                Score("Resume", row.scores.resume, Amber)
                Score("Interest", row.scores.interest, MaterialTheme.colorScheme.primary)
            }
            Spacer(Modifier.height(12.dp))
            if (row.scores.why.isNotBlank()) {
                Text(row.scores.why, style = MaterialTheme.typography.bodyMedium)
            }
            val blurb = HtmlText.strip(row.job.description).replace(Regex("\\s+"), " ").trim()
            if (blurb.isNotBlank()) {
                Text(
                    blurb.take(420),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 10.dp),
                )
            }
            Spacer(Modifier.height(10.dp))
            Text("Matched", style = MaterialTheme.typography.labelLarge)
            if (row.scores.matchedSkills.isEmpty()) {
                Text("None from your profile yet", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.scores.matchedSkills.take(8).forEach { AssistChip(onClick = {}, label = { Text(it) }) }
                }
            }
            Text("Missing", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
            if (row.scores.missingSkills.isEmpty()) {
                Text("No extra tools called out", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.scores.missingSkills.take(6).forEach { AssistChip(onClick = {}, label = { Text(it) }) }
                }
            }
            if (row.scores.relevantProjects.isNotEmpty()) {
                Text("Projects: ${row.scores.relevantProjects.joinToString()}", modifier = Modifier.padding(top = 8.dp))
            }
            Text("From ${row.job.source} · swipe right to tailor locally", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp))
        }
    }
}

@Composable
private fun Score(label: String, value: Int, color: androidx.compose.ui.graphics.Color) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = color)
        Text("$value", style = MaterialTheme.typography.headlineMedium, color = color)
    }
}

private fun salary(row: StoredJob): String? {
    if (HtmlText.looksBogusSalary(row.job.salaryMin, row.job.salaryMax, row.job.salaryCurrency)) return null
    val min = row.job.salaryMin ?: return null
    val max = row.job.salaryMax ?: min
    val cur = row.job.salaryCurrency ?: ""
    return "$cur $min–$max"
}

private fun facetHours(row: StoredJob): String? = when (JobFacets.employment(row.job)) {
    EmploymentKind.UNKNOWN -> null
    EmploymentKind.FULL_TIME -> "full-time"
    EmploymentKind.PART_TIME -> "part-time"
    EmploymentKind.CONTRACT -> "contract"
    EmploymentKind.INTERNSHIP -> "internship"
    EmploymentKind.TEMPORARY -> "temporary"
}

private fun facetSeniority(row: StoredJob): String? = when (JobFacets.seniority(row.job)) {
    Seniority.UNKNOWN -> null
    Seniority.INTERN -> "intern"
    Seniority.JUNIOR -> "junior"
    Seniority.MID -> "mid"
    Seniority.SENIOR -> "senior"
    Seniority.STAFF -> "staff+"
    Seniority.MANAGER -> "manager"
}
