package com.runanywhere.jobagent.ui.filters

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.runanywhere.jobagent.data.StoredProfile
import com.runanywhere.jobagent.logic.JobFamily
import com.runanywhere.jobagent.logic.JobFacets
import com.runanywhere.jobagent.logic.Seniority

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FilterPanel(
    profile: StoredProfile,
    onChange: (StoredProfile) -> Unit,
    onApply: () -> Unit,
    modifier: Modifier = Modifier,
    showApply: Boolean = true,
    nestedScroll: Boolean = true,
) {
    val columnMod = if (nestedScroll) {
        modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp)
    } else {
        modifier.fillMaxWidth()
    }
    Column(
        columnMod,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("Filters", style = MaterialTheme.typography.titleLarge)
        Text("Select as many as you want. Apply updates the feed without a new scan.", style = MaterialTheme.typography.bodySmall)

        Label("Workplace")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Chip("Remote", profile.remoteOk) { onChange(profile.copy(remoteOk = !profile.remoteOk)) }
            Chip("Hybrid", profile.hybridOk) { onChange(profile.copy(hybridOk = !profile.hybridOk)) }
            Chip("On-site", profile.onsiteOk) { onChange(profile.copy(onsiteOk = !profile.onsiteOk)) }
        }

        Label("Locations")
        Text("Already-scanned cards update when you apply. Select India to keep only India-based or India-remote roles.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            JobFacets.locationChips.forEach { place ->
                val selected = locationSelection(profile).any { it.equals(place, ignoreCase = true) }
                Chip(place, selected) {
                    val current = locationSelection(profile).toMutableList()
                    if (selected) {
                        current.removeAll { it.equals(place, ignoreCase = true) }
                        onChange(profile.copy(filterLocations = if (current.isEmpty()) "ANY" else current.joinToString(",")))
                    } else {
                        current += place
                        onChange(profile.copy(filterLocations = current.distinct().joinToString(",")))
                    }
                }
            }
        }
        OutlinedTextField(
            value = locationSelection(profile).filter { it !in JobFacets.locationChips }.joinToString(", "),
            onValueChange = { extra ->
                val selected = locationSelection(profile).filter { it in JobFacets.locationChips }
                val custom = extra.split(",").map { it.trim() }.filter { it.isNotBlank() }
                val next = selected + custom
                onChange(profile.copy(filterLocations = if (next.isEmpty()) "ANY" else next.joinToString(",")))
            },
            label = { Text("Other cities / countries") },
            modifier = Modifier.fillMaxWidth(),
        )

        Label("Pay (annual)")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            JobFacets.payChips.forEach { (amount, label) ->
                val selected = if (amount == 0) profile.salaryMin == null else profile.salaryMin == amount
                Chip(label, selected) {
                    onChange(profile.copy(salaryMin = amount.takeIf { it > 0 }))
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = profile.salaryMin?.toString().orEmpty(),
                onValueChange = { onChange(profile.copy(salaryMin = it.filter { ch -> ch.isDigit() }.toIntOrNull())) },
                label = { Text("Min") },
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = profile.salaryMax?.toString().orEmpty(),
                onValueChange = { onChange(profile.copy(salaryMax = it.filter { ch -> ch.isDigit() }.toIntOrNull())) },
                label = { Text("Max") },
                modifier = Modifier.weight(1f),
            )
        }
        Toggle("Include jobs with no pay listed", profile.includeUnspecifiedPay) {
            onChange(profile.copy(includeUnspecifiedPay = it))
        }

        Label("Hours / job type")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Chip("Full-time", profile.fullTimeOk) { onChange(profile.copy(fullTimeOk = !profile.fullTimeOk)) }
            Chip("Part-time", profile.partTimeOk) { onChange(profile.copy(partTimeOk = !profile.partTimeOk)) }
            Chip("Contract", profile.contractOk) { onChange(profile.copy(contractOk = !profile.contractOk)) }
            Chip("Internship", profile.internshipOk) { onChange(profile.copy(internshipOk = !profile.internshipOk)) }
            Chip("Temporary", profile.temporaryOk) { onChange(profile.copy(temporaryOk = !profile.temporaryOk)) }
        }
        Toggle("Include unlisted hours", profile.includeUnspecifiedHours) {
            onChange(profile.copy(includeUnspecifiedHours = it))
        }

        Label("Role")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            familyChip(profile, JobFamily.ENGINEERING, "Engineering", onChange)
            familyChip(profile, JobFamily.AI_ML, "AI / ML", onChange)
            familyChip(profile, JobFamily.ANDROID, "Android", onChange)
            familyChip(profile, JobFamily.DATA, "Data", onChange)
            familyChip(profile, JobFamily.PRODUCT, "Product", onChange)
            familyChip(profile, JobFamily.DESIGN, "Design", onChange)
            familyChip(profile, JobFamily.SALES, "Sales", onChange)
            familyChip(profile, JobFamily.MARKETING, "Marketing", onChange)
            familyChip(profile, JobFamily.SUPPORT, "Support", onChange)
            familyChip(profile, JobFamily.OPERATIONS, "Operations", onChange)
        }

        Label("Seniority")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            seniorityChip(profile, Seniority.INTERN, "Intern", onChange)
            seniorityChip(profile, Seniority.JUNIOR, "Junior", onChange)
            seniorityChip(profile, Seniority.MID, "Mid", onChange)
            seniorityChip(profile, Seniority.SENIOR, "Senior", onChange)
            seniorityChip(profile, Seniority.STAFF, "Staff+", onChange)
            seniorityChip(profile, Seniority.MANAGER, "Manager", onChange)
        }
        Toggle("Include unlisted seniority", profile.includeUnspecifiedSeniority) {
            onChange(profile.copy(includeUnspecifiedSeniority = it))
        }

        Label("Posted")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            JobFacets.postedChips.forEach { (days, label) ->
                Chip(label, profile.postedWithinDays == days) {
                    onChange(profile.copy(postedWithinDays = days))
                }
            }
        }

        OutlinedTextField(
            value = profile.avoidCompanies,
            onValueChange = { onChange(profile.copy(avoidCompanies = it)) },
            label = { Text("Avoid companies") },
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = profile.avoidSectors,
            onValueChange = { onChange(profile.copy(avoidSectors = it)) },
            label = { Text("Avoid keywords") },
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = profile.preferredRoles,
            onValueChange = { onChange(profile.copy(preferredRoles = it)) },
            label = { Text("Preferred role titles") },
            modifier = Modifier.fillMaxWidth(),
        )

        if (showApply) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = onApply, modifier = Modifier.weight(1f)) { Text("Apply filters") }
                TextButton(onClick = { onChange(clearedFilters(profile)); }) { Text("Reset") }
            }
        }
    }
}

fun activeFilterCount(p: StoredProfile): Int {
    var n = 0
    if (!p.remoteOk) n++
    if (!p.hybridOk) n++
    if (p.onsiteOk) n++
    if (locationSelection(p).isNotEmpty()) n++
    if (p.salaryMin != null) n++
    if (p.salaryMax != null) n++
    if (!p.includeUnspecifiedPay) n++
    if (!p.fullTimeOk || !p.partTimeOk || !p.contractOk || !p.internshipOk || !p.temporaryOk) n++
    if (p.jobFamilies.isNotBlank()) n++
    if (p.seniorityLevels.isNotBlank()) n++
    if (p.postedWithinDays > 0) n++
    return n
}

private fun clearedFilters(p: StoredProfile) = p.copy(
    remoteOk = true,
    hybridOk = true,
    onsiteOk = false,
    filterLocations = "ANY",
    salaryMin = null,
    salaryMax = null,
    includeUnspecifiedPay = true,
    fullTimeOk = true,
    partTimeOk = true,
    contractOk = true,
    internshipOk = true,
    temporaryOk = true,
    includeUnspecifiedHours = true,
    jobFamilies = "",
    seniorityLevels = "",
    includeUnspecifiedSeniority = true,
    postedWithinDays = 0,
    avoidCompanies = "",
    avoidSectors = "crypto, gambling",
)

@Composable
private fun Label(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 4.dp))
}

@Composable
private fun Chip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(selected = selected, onClick = onClick, label = { Text(label) })
}

@Composable
private fun Toggle(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked, onChange)
    }
}

@Composable
private fun familyChip(profile: StoredProfile, family: JobFamily, label: String, onChange: (StoredProfile) -> Unit) {
    Chip(label, csvHas(profile.jobFamilies, family.name)) {
        onChange(profile.copy(jobFamilies = csvToggle(profile.jobFamilies, family.name)))
    }
}

@Composable
private fun seniorityChip(profile: StoredProfile, level: Seniority, label: String, onChange: (StoredProfile) -> Unit) {
    Chip(label, csvHas(profile.seniorityLevels, level.name)) {
        onChange(profile.copy(seniorityLevels = csvToggle(profile.seniorityLevels, level.name)))
    }
}

private fun locationSelection(p: StoredProfile): List<String> {
    val raw = p.filterLocations.trim()
    if (raw.equals("ANY", ignoreCase = true) || raw == "*") return emptyList()
    val explicit = csvSet(p.filterLocations)
    if (explicit.isNotEmpty()) return explicit.flatMap { JobFacets.canonicalPlaces(it) }.distinct()
    return JobFacets.canonicalPlaces(p.location)
}

private fun csvSet(raw: String) = raw.split(",", "\n").map { it.trim() }.filter { it.isNotBlank() && !it.equals("ANY", ignoreCase = true) && it != "*" }

private fun csvHas(raw: String, token: String) = csvSet(raw).any { it.equals(token, ignoreCase = true) }

private fun csvToggle(raw: String, token: String): String {
    val set = csvSet(raw).toMutableList()
    val existing = set.firstOrNull { it.equals(token, ignoreCase = true) }
    if (existing != null) set.remove(existing) else set += token
    return set.joinToString(",")
}
