package com.runanywhere.jobagent.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Style
import androidx.compose.material.icons.outlined.WorkOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.runanywhere.jobagent.ui.JobAgentViewModel
import com.runanywhere.jobagent.ui.debug.DebugScreen
import com.runanywhere.jobagent.ui.onboarding.OnboardingFlow
import com.runanywhere.jobagent.ui.profile.ProfileScreen
import com.runanywhere.jobagent.ui.queue.QueueScreen
import com.runanywhere.jobagent.ui.swipe.SwipeScreen
import com.runanywhere.jobagent.ui.theme.BrandOrange
import com.runanywhere.jobagent.ui.theme.BrandRed
import com.runanywhere.jobagent.ui.theme.Success
import com.runanywhere.jobagent.ui.tracker.TrackerScreen

@Composable
fun JobAgentShell(vm: JobAgentViewModel) {
    var tab by remember { mutableIntStateOf(0) }
    val ui by vm.ui.collectAsState()
    val agent by vm.agent.collectAsState()
    LaunchedEffect(ui.requestedTab) {
        val want = ui.requestedTab
        if (want != null) {
            tab = want
            vm.clearRequestedTab()
        }
    }
    Scaffold(
        topBar = {
            Column(
                Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusDot(ui.host.reachable)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (ui.host.reachable) "Online" else "Offline",
                        style = MaterialTheme.typography.titleMedium,
                        color = if (ui.host.reachable) Success else BrandRed,
                    )
                }
                Text(
                    agent.detail.ifBlank { agent.phase }.let { if (it.equals("Idle", ignoreCase = true)) "Ready" else it },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        bottomBar = {
            if (ui.profile.onboardingComplete) {
                NavigationBar {
                    NavigationBarItem(tab == 0, { tab = 0 }, { Icon(Icons.Outlined.Style, null) }, label = { Text("Feed") })
                    NavigationBarItem(tab == 1, { tab = 1 }, { Icon(Icons.Outlined.WorkOutline, null) }, label = { Text("Queue") })
                    NavigationBarItem(tab == 2, { tab = 2 }, { Icon(Icons.Outlined.History, null) }, label = { Text("Tracker") })
                    NavigationBarItem(tab == 3, { tab = 3 }, { Icon(Icons.Outlined.Person, null) }, label = { Text("Profile") })
                    NavigationBarItem(tab == 4, { tab = 4 }, { Icon(Icons.Outlined.Science, null) }, label = { Text("Debug") })
                }
            }
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            if (!ui.profile.onboardingComplete) {
                OnboardingFlow(vm, ui)
            } else {
                when (tab) {
                    0 -> SwipeScreen(vm, ui, agent)
                    1 -> QueueScreen(vm, ui)
                    2 -> TrackerScreen(vm, ui)
                    3 -> ProfileScreen(vm, ui)
                    4 -> DebugScreen(vm, ui, agent)
                }
            }
        }
    }
}

@Composable
private fun StatusDot(ok: Boolean) {
    androidx.compose.foundation.layout.Box(
        Modifier
            .size(9.dp)
            .clip(CircleShape)
            .background(if (ok) Success else BrandRed),
    )
}

@Composable
fun MetricChip(label: String, value: String) {
    Row(
        Modifier.padding(end = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Bolt, null, modifier = Modifier.size(14.dp), tint = BrandOrange)
        Text("$label $value", style = MaterialTheme.typography.labelSmall)
    }
}
