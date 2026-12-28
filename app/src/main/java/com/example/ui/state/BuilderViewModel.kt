package com.example.ui.state

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.BuildJobEntity
import com.example.data.local.BuildLogEntity
import com.example.data.local.BuildTypeOption
import com.example.data.local.BuilderPreferences
import com.example.data.local.ProjectEntity
import com.example.data.repository.BuilderRepository
import com.example.engine.CleanupReport
import com.example.engine.DeviceMetrics
import com.example.engine.EngineReadiness
import com.example.engine.SecurityWarning
import com.example.engine.StorageBreakdown
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay

data class TransientUiState(
    val selectedProjectId: Long? = null,
    val selectedLogJobId: Long? = null,
    val isImportingZip: Boolean = false,
    val importProgressText: String = "",
    val buildType: BuildTypeOption = BuildTypeOption.DEBUG,
    val selectedFlavor: String = "",
    val offlineMode: Boolean = true,
    val lowRamProfile: Boolean = true,
    val userConsentChecked: Boolean = false,
    val signingKeystoreUri: String = "",
    val signingAlias: String = "",
    // Passwords live ONLY in RAM — never persisted to Room or DataStore
    val signingStorePassword: String = "",
    val signingKeyPassword: String = "",
    val logFilter: String = "ALL",
    val snackbarMessage: String? = null,
    val lastCleanupReport: CleanupReport? = null,
    val showOnboarding: Boolean = false,
    val deviceMetrics: DeviceMetrics? = null,
    val storageBreakdown: StorageBreakdown? = null
)

data class BuilderUiState(
    val preferences: BuilderPreferences = BuilderPreferences(),
    val projects: List<ProjectEntity> = emptyList(),
    val buildJobs: List<BuildJobEntity> = emptyList(),
    val activeJob: BuildJobEntity? = null,
    val logs: List<BuildLogEntity> = emptyList(),
    val transient: TransientUiState = TransientUiState()
) {
    val selectedProject: ProjectEntity?
        get() = projects.firstOrNull { it.id == transient.selectedProjectId } ?: projects.firstOrNull()

    val selectedLogJob: BuildJobEntity?
        get() = buildJobs.firstOrNull { it.id == transient.selectedLogJobId }
            ?: activeJob
            ?: buildJobs.firstOrNull()
}

@OptIn(ExperimentalCoroutinesApi::class)
class BuilderViewModel(
    val repository: BuilderRepository
) : ViewModel() {

    private val transientFlow = MutableStateFlow(TransientUiState())

    private val selectedLogsFlow = transientFlow
        .flatMapLatest { state ->
            val jobId = state.selectedLogJobId
            if (jobId != null) {
                repository.observeLogsForJob(jobId)
            } else {
                repository.recentLogsFlow
            }
        }

    val uiState: StateFlow<BuilderUiState> = combine(
        repository.preferencesFlow,
        repository.projectsFlow,
        repository.buildJobsFlow,
        repository.activeJobFlow,
        combine(selectedLogsFlow, transientFlow) { logs, transient -> logs to transient }
    ) { prefs, projects, jobs, activeJob, (logs, transient) ->
        val metrics = transient.deviceMetrics ?: repository.deviceMetricsSnapshot(prefs)
        val minFreeBytes = prefs.minFreeSpaceMb.toLong() * 1024L * 1024L
        val readiness = when {
            metrics.freeStorageBytes in 1 until minFreeBytes -> EngineReadiness.LOW_STORAGE
            !metrics.termuxInstalled -> EngineReadiness.TERMUX_NOT_INSTALLED
            !metrics.runCommandPermissionGranted -> EngineReadiness.PERMISSION_REQUIRED
            !prefs.termuxEngineConfigured ||
                prefs.sharedWorkspaceUri.isBlank() ||
                prefs.termuxExternalAppsStatus != "allowed" -> EngineReadiness.CONFIG_INCOMPLETE
            else -> EngineReadiness.READY
        }
        val updatedTransient = transient.copy(
            deviceMetrics = metrics.copy(readiness = readiness),
            storageBreakdown = transient.storageBreakdown ?: repository.storageBreakdown(),
            showOnboarding = if (!prefs.setupCompleted && transient.deviceMetrics == null) true else transient.showOnboarding
        )
        BuilderUiState(
            preferences = prefs,
            projects = projects,
            buildJobs = jobs,
            activeJob = activeJob,
            logs = logs,
            transient = updatedTransient
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = BuilderUiState()
    )

    init {
        refreshSystemStats()
    }

    fun refreshSystemStats() {
        viewModelScope.launch {
            repository.preferencesFlow.collect { prefs ->
                val metrics = repository.deviceMetricsSnapshot(prefs)
                val breakdown = repository.storageBreakdown()
                transientFlow.update {
                    it.copy(
                        deviceMetrics = metrics,
                        storageBreakdown = breakdown,
                        offlineMode = prefs.offlineModeDefault,
                        lowRamProfile = prefs.lowRamModeDefault,
                        signingKeystoreUri = it.signingKeystoreUri.ifBlank { prefs.lastKeystoreUri },
                        signingAlias = it.signingAlias.ifBlank { prefs.lastKeystoreAlias },
                        showOnboarding = if (!prefs.setupCompleted) true else it.showOnboarding
                    )
                }
                return@collect
            }
        }
    }

    fun forceRefreshStats() {
        val prefs = uiState.value.preferences
        transientFlow.update {
            it.copy(
                deviceMetrics = repository.deviceMetricsSnapshot(prefs),
                storageBreakdown = repository.storageBreakdown()
            )
        }
    }

    fun dismissOnboarding(markCompleted: Boolean) {
        transientFlow.update { it.copy(showOnboarding = false) }
        if (markCompleted) {
            viewModelScope.launch {
                repository.preferencesStore.update { it.copy(setupCompleted = true) }
            }
        }
    }

    fun openOnboarding() {
        transientFlow.update { it.copy(showOnboarding = true) }
    }

    fun importZip(uri: Uri) {
        if (transientFlow.value.isImportingZip) return
        viewModelScope.launch {
            transientFlow.update {
                it.copy(isImportingZip = true, importProgressText = "ZIP फाइल पढ़ी जा रही है...")
            }
            val result = repository.importAndInspectZip(uri) { progress ->
                transientFlow.update { it.copy(importProgressText = progress) }
            }
            val message = when {
                result.errorMessage != null -> result.errorMessage
                result.rejectedEntries.isNotEmpty() ->
                    "इंपोर्ट पूर्ण! ${result.rejectedEntries.size} असुरक्षित ZIP entries ब्लॉक की गईं (Zip-Slip सुरक्षा)।"
                else -> "प्रोजेक्ट '${result.project?.name}' सफलतापूर्वक इंपोर्ट और जाँच हो गया!"
            }
            transientFlow.update {
                it.copy(
                    isImportingZip = false,
                    importProgressText = "",
                    selectedProjectId = result.project?.id ?: it.selectedProjectId,
                    userConsentChecked = false,
                    snackbarMessage = message,
                    storageBreakdown = repository.storageBreakdown()
                )
            }
        }
    }

    fun cancelImport() {
        repository.cancelActiveExtraction()
    }

    fun selectProject(projectId: Long) {
        transientFlow.update {
            it.copy(
                selectedProjectId = projectId,
                selectedFlavor = "",
                userConsentChecked = false
            )
        }
    }

    fun reinspectProject(project: ProjectEntity) {
        viewModelScope.launch {
            val updated = repository.reinspectProject(project)
            transientFlow.update {
                it.copy(
                    snackbarMessage = if (updated != null) {
                        "'${updated.name}' की पुनः जाँच पूर्ण!"
                    } else {
                        "Extracted प्रोजेक्ट फोल्डर नहीं मिला — ZIP दोबारा इंपोर्ट करें।"
                    }
                )
            }
        }
    }

    fun deleteProject(project: ProjectEntity) {
        viewModelScope.launch {
            repository.deleteProjectRecord(project)
            transientFlow.update {
                it.copy(
                    selectedProjectId = if (it.selectedProjectId == project.id) null else it.selectedProjectId,
                    storageBreakdown = repository.storageBreakdown(),
                    snackbarMessage = "प्रोजेक्ट रिकॉर्ड और Temp फोल्डर हटाया गया (मूल ZIP बैकअप सुरक्षित है)।"
                )
            }
        }
    }

    fun setBuildType(type: BuildTypeOption) {
        transientFlow.update { it.copy(buildType = type) }
    }

    fun setFlavor(flavor: String) {
        transientFlow.update { it.copy(selectedFlavor = flavor) }
    }

    fun setOfflineMode(enabled: Boolean) {
        transientFlow.update { it.copy(offlineMode = enabled) }
    }

    fun setLowRamProfile(enabled: Boolean) {
        transientFlow.update { it.copy(lowRamProfile = enabled) }
    }

    fun setUserConsent(checked: Boolean) {
        transientFlow.update { it.copy(userConsentChecked = checked) }
    }

    fun setSigningKeystoreUri(uri: String) {
        transientFlow.update { it.copy(signingKeystoreUri = uri) }
        viewModelScope.launch {
            repository.preferencesStore.update { it.copy(lastKeystoreUri = uri) }
        }
    }

    fun setSigningAlias(alias: String) {
        transientFlow.update { it.copy(signingAlias = alias) }
        viewModelScope.launch {
            repository.preferencesStore.update { it.copy(lastKeystoreAlias = alias) }
        }
    }

    fun setSigningStorePassword(pwd: String) {
        transientFlow.update { it.copy(signingStorePassword = pwd) }
    }

    fun setSigningKeyPassword(pwd: String) {
        transientFlow.update { it.copy(signingKeyPassword = pwd) }
    }

    fun startBuild(onStarted: (Long) -> Unit = {}) {
        val state = uiState.value
        val project = state.selectedProject
        if (project == null) {
            showMessage("पहले कोई Android Gradle प्रोजेक्ट ZIP इंपोर्ट करें।")
            return
        }
        if (!state.transient.userConsentChecked) {
            showMessage("Build शुरू करने से पहले सुरक्षा सहमति checkbox पर क्लिक करें।")
            return
        }
        if (state.transient.buildType == BuildTypeOption.RELEASE &&
            (state.transient.signingKeystoreUri.isBlank() || state.transient.signingAlias.isBlank())
        ) {
            showMessage("Release APK के लिए Keystore फाइल और Key Alias दर्ज करें।")
            return
        }

        viewModelScope.launch {
            val res = repository.startBuild(
                project = project,
                buildType = state.transient.buildType,
                flavor = state.transient.selectedFlavor,
                offlineMode = state.transient.offlineMode,
                lowRamProfile = state.transient.lowRamProfile,
                userConsentAcknowledged = state.transient.userConsentChecked,
                signingUri = state.transient.signingKeystoreUri,
                signingAlias = state.transient.signingAlias
            )
            // Clear sensitive passwords from memory immediately after queuing
            transientFlow.update {
                it.copy(signingStorePassword = "", signingKeyPassword = "")
            }
            res.onSuccess { jobId ->
                transientFlow.update {
                    it.copy(
                        selectedLogJobId = jobId,
                        snackbarMessage = "Build जॉब #$jobId कतार में जोड़ा गया।"
                    )
                }
                onStarted(jobId)
            }.onFailure { err ->
                showMessage(err.message ?: "Build शुरू करने में त्रुटि।")
            }
        }
    }

    fun cancelActiveBuild() {
        val job = uiState.value.activeJob ?: return
        viewModelScope.launch {
            runCatching { repository.cancelActiveBuild(job) }
                .onSuccess { showMessage("Build #${job.id} रद्द किया गया।") }
                .onFailure { showMessage(it.message ?: "Build रद्द नहीं हो सका।") }
        }
    }

    fun selectLogJob(jobId: Long?) {
        transientFlow.update { it.copy(selectedLogJobId = jobId) }
    }

    fun setLogFilter(filter: String) {
        transientFlow.update { it.copy(logFilter = filter) }
    }

    fun exportLogs(targetUri: Uri) {
        val jobId = uiState.value.transient.selectedLogJobId
        viewModelScope.launch {
            val res = repository.exportLogsToUri(jobId, targetUri)
            res.onSuccess { count ->
                showMessage("$count log पंक्तियाँ सफलतापूर्वक एक्सपोर्ट की गईं।")
            }.onFailure { err ->
                showMessage("Log एक्सपोर्ट विफल: ${err.message}")
            }
        }
    }

    fun exportSetupScript(targetUri: Uri) {
        val script = repository.termuxBridge.generateSetupScript(uiState.value.preferences)
        viewModelScope.launch {
            val res = repository.exportTextToUri(script, targetUri)
            res.onSuccess {
                showMessage("vijender_setup.sh एक्सपोर्ट हो गई! Termux में समीक्षा के बाद चलाएं।")
            }.onFailure { err ->
                showMessage("Script एक्सपोर्ट विफल: ${err.message}")
            }
        }
    }

    fun exportCurrentBuildScript(targetUri: Uri) {
        val state = uiState.value
        val project = state.selectedProject ?: run {
            showMessage("पहले कोई प्रोजेक्ट चुनें।")
            return
        }
        val script = repository.termuxBridge.generateBuildScript(
            jobId = state.activeJob?.id ?: System.currentTimeMillis() % 100_000,
            projectDirPath = project.detectedRootPath ?: "",
            compileSdk = project.compileSdk,
            prefs = state.preferences,
            buildType = state.transient.buildType,
            flavor = state.transient.selectedFlavor,
            offlineMode = state.transient.offlineMode,
            lowRamProfile = state.transient.lowRamProfile,
            signing = null
        )
        viewModelScope.launch {
            repository.exportTextToUri(script, targetUri)
                .onSuccess { showMessage("Build script एक्सपोर्ट हो गई!") }
                .onFailure { showMessage("Script एक्सपोर्ट विफल: ${it.message}") }
        }
    }

    fun exportApk(sourceApkPath: String, targetUri: Uri) {
        viewModelScope.launch {
            repository.exportApkFileToUri(sourceApkPath, targetUri)
                .onSuccess { bytes ->
                    showMessage("APK एक्सपोर्ट पूर्ण (${com.example.engine.FormatUtils.formatBytes(bytes)})!")
                }
                .onFailure { err ->
                    showMessage("APK एक्सपोर्ट विफल: ${err.message}")
                }
        }
    }

    fun cleanTemporaryFiles() {
        viewModelScope.launch {
            val report = repository.cleanTemporaryFiles()
            transientFlow.update {
                it.copy(
                    lastCleanupReport = report,
                    storageBreakdown = repository.storageBreakdown(),
                    deviceMetrics = repository.deviceMetricsSnapshot(uiState.value.preferences),
                    snackbarMessage = "${com.example.engine.FormatUtils.formatBytes(report.freedBytes)} Temp स्पेस खाली हुआ (${report.deletedFilesCount} फाइलें)। मूल ZIP व APK सुरक्षित हैं।"
                )
            }
        }
    }

    fun updatePreferences(transform: (BuilderPreferences) -> BuilderPreferences) {
        viewModelScope.launch {
            repository.preferencesStore.update(transform)
            val updated = repository.preferencesFlow.let {
                // Trigger fresh snapshot
                uiState.value.preferences
            }
            transientFlow.update {
                it.copy(
                    deviceMetrics = repository.deviceMetricsSnapshot(transform(updated)),
                    snackbarMessage = "सेटिंग्स सेव हो गईं।"
                )
            }
        }
    }

    fun checkTermuxExternalApps() {
        viewModelScope.launch {
            repository.preferencesStore.update { it.copy(termuxExternalAppsStatus = "checking") }
            val requestCode = (System.currentTimeMillis() % Int.MAX_VALUE).toInt()
            val result = repository.dispatchTermuxSetupCheck(requestCode)
            if (!result.dispatched) {
                repository.preferencesStore.update { it.copy(termuxExternalAppsStatus = "blocked") }
            }
            showMessage(result.message)
            if (result.dispatched) {
                delay(15_000)
                if (repository.preferencesFlow.first().termuxExternalAppsStatus == "checking") {
                    repository.preferencesStore.update { it.copy(termuxExternalAppsStatus = "blocked") }
                    showMessage("Termux से setup result नहीं मिला। allow-external-apps=true और RUN_COMMAND अनुमति जाँचें।")
                }
            }
        }
    }

    fun decodeWarnings(json: String): List<SecurityWarning> = repository.decodeWarnings(json)
    fun decodeStrings(json: String): List<String> = repository.decodeStrings(json)

    fun gradleCommandPreview(): String {
        val s = uiState.value
        return repository.termuxBridge.buildGradleCommandLine(
            prefs = s.preferences,
            buildType = s.transient.buildType,
            flavor = s.transient.selectedFlavor,
            offlineMode = s.transient.offlineMode,
            lowRamProfile = s.transient.lowRamProfile
        )
    }

    fun setupScriptPreview(): String =
        repository.termuxBridge.generateSetupScript(uiState.value.preferences)

    fun showMessage(msg: String) {
        transientFlow.update { it.copy(snackbarMessage = msg) }
    }

    fun consumeMessage() {
        transientFlow.update { it.copy(snackbarMessage = null) }
    }

    class Factory(private val repository: BuilderRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return BuilderViewModel(repository) as T
        }
    }
}
