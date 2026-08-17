package com.runanywhere.jobagent.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.runanywhere.jobagent.JobAgentApp
import com.runanywhere.jobagent.agent.AgentStatus
import com.runanywhere.jobagent.data.ApplicationRow
import com.runanywhere.jobagent.data.ResumeVersionRow
import com.runanywhere.jobagent.data.StoredJob
import com.runanywhere.jobagent.data.StoredProfile
import com.runanywhere.jobagent.inference.HostHealth
import com.runanywhere.jobagent.inference.PcInferenceGateway
import com.runanywhere.jobagent.logic.ApplicationStatus
import com.runanywhere.jobagent.logic.PdfTextExtractor
import com.runanywhere.jobagent.logic.ProfileCompleteness
import com.runanywhere.jobagent.logic.SwipeAction
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class SetupStep {
    WELCOME,
    RESUME,
    EXTRACTING,
    REVIEW,
    GAPS,
    PREFS,
}

data class UiState(
    val profile: StoredProfile = StoredProfile(),
    val feed: List<StoredJob> = emptyList(),
    val saved: List<StoredJob> = emptyList(),
    val applications: List<ApplicationRow> = emptyList(),
    val resumes: Map<String, ResumeVersionRow> = emptyMap(),
    val host: HostHealth = HostHealth(false),
    val pingResult: String = "",
    val selectedJobId: String? = null,
    val resume: ResumeVersionRow? = null,
    val setupStep: SetupStep = SetupStep.WELCOME,
    val setupError: String = "",
    val requestedTab: Int? = null,
)

class JobAgentViewModel : ViewModel() {
    val agent: StateFlow<AgentStatus> = JobAgentApp.agent.status.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        AgentStatus(),
    )
    private val _ui = MutableStateFlow(UiState())
    val ui: StateFlow<UiState> = _ui
    private var setupHydrated = false

    init {
        refresh()
        viewModelScope.launch {
            while (isActive) {
                _ui.value = _ui.value.copy(host = PcInferenceGateway.health())
                delay(if (_ui.value.host.reachable) 8_000 else 2_000)
            }
        }
        viewModelScope.launch {
            delay(200)
            if (!ProfileCompleteness.canDiscover(JobAgentApp.store.loadProfile())) return@launch
            val ticker = launch {
                while (isActive) {
                    delay(500)
                    val store = JobAgentApp.store
                    _ui.value = _ui.value.copy(feed = store.feedJobs(), profile = store.loadProfile())
                }
            }
            try {
                JobAgentApp.agent.refreshCardFacts()
            } finally {
                ticker.cancel()
                refresh()
            }
        }
    }

    fun refresh() {
        viewModelScope.launch { refreshNow() }
    }

    private suspend fun refreshNow() {
        JobAgentApp.agent.finalizeStuckDrafts()
        val store = JobAgentApp.store
        val apps = store.applications()
        val resumes = apps.associate { it.jobId to store.latestResume(it.jobId) }.filterValues { it != null }.mapValues { it.value!! }
        val profile = store.loadProfile()
        val step = if (!setupHydrated && !profile.onboardingComplete) {
            setupHydrated = true
            inferSetupStep(profile)
        } else {
            setupHydrated = true
            _ui.value.setupStep
        }
        _ui.value = _ui.value.copy(
            profile = profile,
            feed = store.feedJobs(),
            saved = store.savedJobs(),
            applications = apps,
            resumes = resumes,
            resume = _ui.value.selectedJobId?.let { store.latestResume(it) } ?: resumes.values.firstOrNull(),
            setupStep = step,
        )
    }

    fun ping() {
        viewModelScope.launch {
            _ui.value = _ui.value.copy(host = PcInferenceGateway.health())
        }
    }

    fun saveProfile(p: StoredProfile) {
        viewModelScope.launch {
            JobAgentApp.store.saveProfile(p)
            JobAgentApp.agent.rebuildEvidence(p)
            JobAgentApp.agent.applyFilters()
            refresh()
        }
    }

    fun saveFilters(p: StoredProfile) {
        viewModelScope.launch {
            JobAgentApp.store.saveProfile(p)
            JobAgentApp.agent.applyFilters()
            refresh()
        }
    }

    fun scan() {
        viewModelScope.launch {
            if (!ProfileCompleteness.canDiscover(_ui.value.profile)) {
                goToProfile()
                return@launch
            }
            val ticker = launch {
                while (isActive) {
                    delay(900)
                    val store = JobAgentApp.store
                    _ui.value = _ui.value.copy(
                        feed = store.feedJobs(),
                        saved = store.savedJobs(),
                    )
                }
            }
            try {
                JobAgentApp.agent.scan()
            } finally {
                ticker.cancel()
                refresh()
            }
        }
    }

    fun swipe(id: String, action: SwipeAction) {
        viewModelScope.launch {
            JobAgentApp.agent.swipe(id, action)
            refreshNow()
            if (action == SwipeAction.RIGHT) {
                JobAgentApp.agent.prepare(id)
                refreshNow()
            }
        }
    }

    fun ingest(url: String, body: String) {
        viewModelScope.launch {
            if (!ProfileCompleteness.canDiscover(JobAgentApp.store.loadProfile())) return@launch
            JobAgentApp.agent.ingestShared(url, body)
            refresh()
        }
    }

    fun openJob(id: String) {
        viewModelScope.launch {
            _ui.value = _ui.value.copy(selectedJobId = id, resume = JobAgentApp.store.latestResume(id))
        }
    }

    fun prepare(id: String) {
        viewModelScope.launch {
            JobAgentApp.agent.prepare(id)
            refresh()
        }
    }

    fun markApplied(id: String) {
        viewModelScope.launch {
            JobAgentApp.store.updateApplicationStatus(id, ApplicationStatus.APPLIED)
            refresh()
        }
    }

    fun setAppStatus(id: String, status: ApplicationStatus) {
        viewModelScope.launch {
            JobAgentApp.store.updateApplicationStatus(id, status)
            refresh()
        }
    }

    fun debugChat(prompt: String) {
        viewModelScope.launch {
            val result = runCatching {
                PcInferenceGateway.chat(
                    "Reply in one short paragraph. Do not mention product names.",
                    prompt,
                    180,
                )
            }.fold(
                onSuccess = { it },
                onFailure = { PcInferenceGateway.friendlyError(it) },
            )
            ping()
            _ui.value = _ui.value.copy(pingResult = result)
        }
    }

    fun advanceSetup(step: SetupStep) {
        _ui.value = _ui.value.copy(setupStep = step, setupError = "")
    }

    fun importResume(text: String) {
        viewModelScope.launch {
            if (text.trim().length < 80) {
                _ui.value = _ui.value.copy(setupError = "Need more resume text — paste the real content, not a one-liner.")
                return@launch
            }
            val onboarded = _ui.value.profile.onboardingComplete
            if (!onboarded) {
                _ui.value = _ui.value.copy(setupStep = SetupStep.EXTRACTING, setupError = "")
            }
            val merged = runCatching {
                JobAgentApp.agent.extractFromResume(text, JobAgentApp.store.loadProfile())
            }.getOrElse {
                _ui.value = _ui.value.copy(
                    setupStep = if (onboarded) _ui.value.setupStep else SetupStep.RESUME,
                    setupError = it.message ?: "Could not read that resume.",
                )
                return@launch
            }
            val store = JobAgentApp.store
            val apps = store.applications()
            val resumes = apps.associate { it.jobId to store.latestResume(it.jobId) }.filterValues { it != null }.mapValues { it.value!! }
            _ui.value = _ui.value.copy(
                profile = merged,
                feed = store.feedJobs(),
                saved = store.savedJobs(),
                applications = apps,
                resumes = resumes,
                setupStep = if (onboarded) _ui.value.setupStep else SetupStep.REVIEW,
                setupError = "",
            )
        }
    }

    fun importResumeBytes(bytes: ByteArray, filename: String) {
        val looksPdf = filename.contains(".pdf", ignoreCase = true) ||
            bytes.take(5).toByteArray().contentEquals("%PDF-".toByteArray())
        val text = if (looksPdf) PdfTextExtractor.extract(bytes) else bytes.toString(Charsets.UTF_8)
        if (text.trim().length < 80) {
            _ui.value = _ui.value.copy(
                setupStep = if (_ui.value.profile.onboardingComplete) _ui.value.setupStep else SetupStep.RESUME,
                setupError = "Could not read enough text from that file. Try pasting instead.",
            )
            return
        }
        importResume(text)
    }

    fun confirmReview() {
        val missing = ProfileCompleteness.missing(_ui.value.profile)
        _ui.value = _ui.value.copy(
            setupStep = if (missing.isEmpty()) SetupStep.PREFS else SetupStep.GAPS,
            setupError = "",
        )
    }

    fun saveGapsAndContinue(p: StoredProfile) {
        viewModelScope.launch {
            val missing = ProfileCompleteness.missing(p)
            JobAgentApp.store.saveProfile(p)
            if (missing.isNotEmpty()) {
                _ui.value = _ui.value.copy(
                    profile = p,
                    setupStep = SetupStep.GAPS,
                    setupError = missing.first().hint,
                )
                return@launch
            }
            _ui.value = _ui.value.copy(profile = p, setupStep = SetupStep.PREFS, setupError = "")
        }
    }

    fun finishOnboarding(p: StoredProfile) {
        viewModelScope.launch {
            val complete = p.copy(onboardingComplete = true)
            JobAgentApp.store.saveProfile(complete)
            JobAgentApp.agent.rebuildEvidence(complete)
            JobAgentApp.agent.applyFilters()
            refresh()
        }
    }

    fun goToProfile() {
        _ui.value = _ui.value.copy(requestedTab = 3)
    }

    fun clearRequestedTab() {
        _ui.value = _ui.value.copy(requestedTab = null)
    }

    private fun inferSetupStep(profile: StoredProfile): SetupStep {
        if (profile.resumeText.trim().length < 80) return SetupStep.WELCOME
        return if (ProfileCompleteness.missing(profile).isEmpty()) SetupStep.REVIEW else SetupStep.REVIEW
    }
}
