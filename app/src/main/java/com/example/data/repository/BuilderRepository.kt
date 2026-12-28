package com.example.data.repository

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.example.data.local.AppDatabase
import com.example.data.local.BuildJobEntity
import com.example.data.local.BuildLogEntity
import com.example.data.local.BuildStatus
import com.example.data.local.BuildTypeOption
import com.example.data.local.BuilderPreferences
import com.example.data.local.LogLevel
import com.example.data.local.PreferencesStore
import com.example.data.local.ProjectEntity
import com.example.data.local.ProjectStatus
import com.example.engine.BuildWorker
import com.example.engine.CleanupReport
import com.example.engine.DeviceMetrics
import com.example.engine.EnvironmentMonitor
import com.example.engine.FormatUtils
import com.example.engine.ProjectInspector
import com.example.engine.SafeZipExtractor
import com.example.engine.SecurityWarning
import com.example.engine.StorageBreakdown
import com.example.engine.StorageCleaner
import com.example.engine.TermuxBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicBoolean

data class ImportZipResult(
    val project: ProjectEntity?,
    val rejectedEntries: List<String>,
    val errorMessage: String? = null
)

class BuilderRepository(
    private val context: Context,
    private val db: AppDatabase,
    val preferencesStore: PreferencesStore
) {
    val envMonitor = EnvironmentMonitor(context)
    val safeZipExtractor = SafeZipExtractor()
    val inspector = ProjectInspector()
    val termuxBridge = TermuxBridge(context)
    val storageCleaner = StorageCleaner(context)

    private val workManager: WorkManager by lazy { WorkManager.getInstance(context) }
    private val buildMutex = Mutex()
    private val activeExtractCancel = AtomicBoolean(false)

    val projectsFlow: Flow<List<ProjectEntity>> = db.projectDao().observeAll()
    val buildJobsFlow: Flow<List<BuildJobEntity>> = db.buildJobDao().observeAll()
    val activeJobFlow: Flow<BuildJobEntity?> = db.buildJobDao().observeActiveJob()
    val recentLogsFlow: Flow<List<BuildLogEntity>> = db.buildLogDao().observeRecent()
    val preferencesFlow: Flow<BuilderPreferences> = preferencesStore.preferencesFlow

    fun observeLogsForJob(jobId: Long): Flow<List<BuildLogEntity>> =
        db.buildLogDao().observeByJob(jobId)

    fun deviceMetricsSnapshot(prefs: BuilderPreferences): DeviceMetrics =
        envMonitor.snapshot(prefs)

    fun storageBreakdown(): StorageBreakdown =
        storageCleaner.computeBreakdown()

    /**
     * Reconciles orphaned in-progress builds after an app restart/process death.
     */
    suspend fun recoverInterruptedBuildsOnStartup() = withContext(Dispatchers.IO) {
        val staleJobs = runCatching { db.buildJobDao().getInProgressJobs() }.getOrDefault(emptyList())
        for (job in staleJobs) {
            val isWorkActive = job.workRequestId?.let { idStr ->
                runCatching {
                    val uuid = java.util.UUID.fromString(idStr)
                    val info = workManager.getWorkInfoById(uuid).get()
                    info != null && !info.state.isFinished
                }.getOrDefault(false)
            } ?: false

            if (!isWorkActive) {
                db.buildJobDao().updateStatus(
                    jobId = job.id,
                    status = BuildStatus.INTERRUPTED.name,
                    progress = job.progressPercent,
                    stage = "ऐप रीस्टार्ट के कारण बाधित — Recovery उपलब्ध",
                    error = "प्रक्रिया बीच में बंद हो गई थी। आप पुनः Build शुरू कर सकते हैं या लॉग देख सकते हैं।",
                    finishedAt = System.currentTimeMillis()
                )
                db.buildLogDao().insert(
                    BuildLogEntity(
                        buildJobId = job.id,
                        level = LogLevel.WARN.name,
                        tag = "RECOVERY",
                        message = "ऐप रीस्टार्ट होने पर यह अधूरा Build जॉब पुनर्प्राप्त (recovered) किया गया।"
                    )
                )
            }
        }
    }

    suspend fun importAndInspectZip(
        uri: Uri,
        onProgress: (String) -> Unit
    ): ImportZipResult = withContext(Dispatchers.IO) {
        activeExtractCancel.set(false)
        try {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }

            val displayName = resolveDisplayName(uri) ?: "project_${System.currentTimeMillis()}.zip"
            val sanitizedName = FormatUtils.sanitizeFileName(displayName.removeSuffix(".zip"))
            val timestamp = System.currentTimeMillis()

            // Preserve original ZIP safely inside protected imported_zips directory
            val zipBackupDir = storageCleaner.protectedZipsDir.apply { mkdirs() }
            val zipBackupFile = File(zipBackupDir, "${sanitizedName}_$timestamp.zip")

            onProgress("ZIP बैकअप कॉपी हो रहा है...")
            var zipSize = 0L
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(zipBackupFile).use { output ->
                    zipSize = input.copyTo(output, bufferSize = 32 * 1024)
                }
            } ?: return@withContext ImportZipResult(
                project = null,
                rejectedEntries = emptyList(),
                errorMessage = "चयनित ZIP फाइल खोली नहीं जा सकी।"
            )

            // Safe extraction to temp_builds/<project>_<ts>
            val extractDir = File(storageCleaner.tempBuildsDir, "${sanitizedName}_$timestamp").apply { mkdirs() }
            onProgress("Zip-Slip सुरक्षा के साथ extraction जारी...")
            val extraction = FileInputStream(zipBackupFile).use { fis ->
                safeZipExtractor.extract(
                    inputStream = fis,
                    destinationDir = extractDir,
                    cancelled = activeExtractCancel
                ) { files, _, current ->
                    onProgress("Extracted: $files files • ${current.substringAfterLast('/')}")
                }
            }

            if (!extraction.success || extraction.detectedRootDir == null) {
                extractDir.deleteRecursively()
                return@withContext ImportZipResult(
                    project = null,
                    rejectedEntries = extraction.rejectedEntries,
                    errorMessage = extraction.errorMessage ?: "ZIP extraction विफल रहा।"
                )
            }

            onProgress("Android Gradle प्रोजेक्ट की जाँच जारी...")
            val prefs = preferencesStore.preferencesFlow.first()
            val inspection = inspector.inspect(extraction.detectedRootDir, prefs.gradleHomePath)

            val status = when {
                !inspection.isValidAndroidGradleProject -> ProjectStatus.INVALID_PROJECT
                inspection.securityWarnings.any { it.severity == "HIGH" } -> ProjectStatus.SECURITY_FLAGGED
                else -> ProjectStatus.READY
            }

            val project = ProjectEntity(
                name = inspection.projectName,
                zipDisplayName = displayName,
                zipUriString = uri.toString(),
                localZipBackupPath = zipBackupFile.absolutePath,
                extractedPath = extractDir.absolutePath,
                detectedRootPath = inspection.detectedRootPath,
                zipSizeBytes = zipSize,
                extractedSizeBytes = extraction.totalBytesExtracted,
                fileCount = extraction.filesExtracted,
                status = status.name,
                applicationId = inspection.applicationId,
                namespaceName = inspection.namespaceName,
                minSdk = inspection.minSdk,
                targetSdk = inspection.targetSdk,
                compileSdk = inspection.compileSdk,
                agpVersion = inspection.agpVersion,
                kotlinVersion = inspection.kotlinVersion,
                gradleWrapperVersion = inspection.gradleWrapperVersion,
                gradleDistributionUrl = inspection.gradleDistributionUrl,
                hasGradleWrapper = inspection.hasGradleWrapper,
                hasWrapperJar = inspection.hasWrapperJar,
                usesCompose = inspection.usesCompose,
                usesKsp = inspection.usesKsp,
                hasManifest = inspection.hasManifest,
                flavorsCsv = inspection.flavors.joinToString(","),
                riskWarningsJson = encodeWarnings(inspection.securityWarnings),
                validationErrorsJson = encodeStrings(inspection.validationErrors),
                offlineCacheSummary = inspection.offlineCacheSummary,
                dependenciesCount = inspection.dependenciesCount,
                importedAt = timestamp,
                lastInspectedAt = System.currentTimeMillis()
            )
            val newId = db.projectDao().insert(project)
            ImportZipResult(
                project = project.copy(id = newId),
                rejectedEntries = extraction.rejectedEntries
            )
        } catch (e: Exception) {
            ImportZipResult(
                project = null,
                rejectedEntries = emptyList(),
                errorMessage = "ZIP इंपोर्ट त्रुटि: ${e.message ?: e.javaClass.simpleName}"
            )
        }
    }

    fun cancelActiveExtraction() {
        activeExtractCancel.set(true)
    }

    suspend fun reinspectProject(project: ProjectEntity): ProjectEntity? = withContext(Dispatchers.IO) {
        val rootPath = project.detectedRootPath ?: return@withContext null
        val rootDir = File(rootPath)
        if (!rootDir.exists()) return@withContext null

        val prefs = preferencesStore.preferencesFlow.first()
        val inspection = inspector.inspect(rootDir, prefs.gradleHomePath)
        val status = when {
            !inspection.isValidAndroidGradleProject -> ProjectStatus.INVALID_PROJECT
            inspection.securityWarnings.any { it.severity == "HIGH" } -> ProjectStatus.SECURITY_FLAGGED
            else -> ProjectStatus.READY
        }

        val updated = project.copy(
            name = inspection.projectName,
            status = status.name,
            applicationId = inspection.applicationId,
            namespaceName = inspection.namespaceName,
            minSdk = inspection.minSdk,
            targetSdk = inspection.targetSdk,
            compileSdk = inspection.compileSdk,
            agpVersion = inspection.agpVersion,
            kotlinVersion = inspection.kotlinVersion,
            gradleWrapperVersion = inspection.gradleWrapperVersion,
            gradleDistributionUrl = inspection.gradleDistributionUrl,
            hasGradleWrapper = inspection.hasGradleWrapper,
            hasWrapperJar = inspection.hasWrapperJar,
            usesCompose = inspection.usesCompose,
            usesKsp = inspection.usesKsp,
            hasManifest = inspection.hasManifest,
            flavorsCsv = inspection.flavors.joinToString(","),
            riskWarningsJson = encodeWarnings(inspection.securityWarnings),
            validationErrorsJson = encodeStrings(inspection.validationErrors),
            offlineCacheSummary = inspection.offlineCacheSummary,
            dependenciesCount = inspection.dependenciesCount,
            lastInspectedAt = System.currentTimeMillis()
        )
        db.projectDao().update(updated)
        updated
    }

    suspend fun deleteProjectRecord(project: ProjectEntity) = withContext(Dispatchers.IO) {
        // Delete ONLY temp extracted folder — preserve original ZIP backup unless user deletes manually
        storageCleaner.deleteProjectTempFolder(project.extractedPath)
        db.projectDao().deleteById(project.id)
    }

    suspend fun startBuild(
        project: ProjectEntity,
        buildType: BuildTypeOption,
        flavor: String,
        offlineMode: Boolean,
        lowRamProfile: Boolean,
        userConsentAcknowledged: Boolean,
        signingUri: String,
        signingAlias: String
    ): Result<Long> = buildMutex.withLock {
        withContext(Dispatchers.IO) {
            val active = db.buildJobDao().getInProgressJobs()
            if (active.isNotEmpty()) {
                return@withContext Result.failure(
                    IllegalStateException("एक समय में केवल एक ही Build चल सकता है (Low-RAM सुरक्षा)। पहले सक्रिय Build पूर्ण या रद्द करें।")
                )
            }

            val prefs = preferencesStore.preferencesFlow.first()
            val metrics = envMonitor.snapshot(prefs)
            val gradlePreview = termuxBridge.buildGradleCommandLine(
                prefs = prefs,
                buildType = buildType,
                flavor = flavor,
                offlineMode = offlineMode,
                lowRamProfile = lowRamProfile
            )

            val job = BuildJobEntity(
                projectId = project.id,
                projectName = project.name,
                buildType = buildType.name,
                flavor = flavor,
                status = BuildStatus.QUEUED.name,
                progressPercent = 2,
                currentStage = "Build कतार में (WorkManager)...",
                gradleCommand = gradlePreview,
                usedOfflineMode = offlineMode,
                lowRamProfile = lowRamProfile,
                userConsentAcknowledged = userConsentAcknowledged,
                signingConfigured = buildType == BuildTypeOption.RELEASE && signingUri.isNotBlank() && signingAlias.isNotBlank(),
                freeSpaceAtStartBytes = metrics.freeStorageBytes
            )
            val jobId = db.buildJobDao().insert(job)

            val request = OneTimeWorkRequestBuilder<BuildWorker>()
                .setInputData(
                    workDataOf(
                        BuildWorker.KEY_JOB_ID to jobId,
                        BuildWorker.KEY_PROJECT_ID to project.id,
                        BuildWorker.KEY_BUILD_TYPE to buildType.name,
                        BuildWorker.KEY_FLAVOR to flavor,
                        BuildWorker.KEY_OFFLINE_MODE to offlineMode,
                        BuildWorker.KEY_LOW_RAM to lowRamProfile,
                        BuildWorker.KEY_SIGNING_URI to signingUri,
                        BuildWorker.KEY_SIGNING_ALIAS to signingAlias
                    )
                )
                .build()

            db.buildJobDao().update(job.copy(id = jobId, workRequestId = request.id.toString()))
            workManager.enqueueUniqueWork(
                BuildWorker.UNIQUE_WORK_NAME,
                ExistingWorkPolicy.KEEP,
                request
            )
            Result.success(jobId)
        }
    }

    suspend fun cancelActiveBuild(job: BuildJobEntity) = withContext(Dispatchers.IO) {
        workManager.cancelUniqueWork(BuildWorker.UNIQUE_WORK_NAME)
        db.buildJobDao().updateStatus(
            jobId = job.id,
            status = BuildStatus.CANCELLED.name,
            progress = 0,
            stage = "उपयोगकर्ता द्वारा रद्द किया गया",
            error = "Build को रोक दिया गया है।",
            finishedAt = System.currentTimeMillis()
        )
        db.buildLogDao().insert(
            BuildLogEntity(
                buildJobId = job.id,
                level = LogLevel.WARN.name,
                tag = "CANCEL",
                message = "Build WorkManager से रद्द किया गया।"
            )
        )
    }

    suspend fun importStatusJson(rawJson: String): String = withContext(Dispatchers.IO) {
        val heartbeat = termuxBridge.parseHeartbeatJson(rawJson)
            ?: return@withContext "अमान्य Termux status JSON।"
        val job = db.buildJobDao().getById(heartbeat.jobId)
            ?: return@withContext "Build Job #${heartbeat.jobId} डेटाबेस में नहीं मिला।"

        val mappedStatus = when (heartbeat.state.uppercase()) {
            "SUCCEEDED" -> BuildStatus.SUCCEEDED
            "FAILED" -> BuildStatus.FAILED
            "CANCELLED" -> BuildStatus.CANCELLED
            else -> BuildStatus.RUNNING
        }
        val finished = mappedStatus in setOf(BuildStatus.SUCCEEDED, BuildStatus.FAILED, BuildStatus.CANCELLED)

        db.buildJobDao().update(
            job.copy(
                status = mappedStatus.name,
                progressPercent = heartbeat.progress,
                currentStage = heartbeat.stage.ifBlank { mappedStatus.name },
                outputApkPath = heartbeat.outputApkPath ?: job.outputApkPath,
                errorSummary = heartbeat.errorSummary,
                finishedAt = if (finished) System.currentTimeMillis() else null
            )
        )
        db.buildLogDao().insert(
            BuildLogEntity(
                buildJobId = job.id,
                level = if (mappedStatus == BuildStatus.FAILED) LogLevel.ERROR.name else LogLevel.INFO.name,
                tag = "TERMUX_SYNC",
                message = "Status अपडेट: ${mappedStatus.name} (${heartbeat.progress}%) — ${heartbeat.stage}"
            )
        )
        "Job #${job.id} अपडेट किया गया: ${mappedStatus.name}"
    }

    suspend fun exportLogsToUri(jobId: Long?, targetUri: Uri): Result<Int> = withContext(Dispatchers.IO) {
        try {
            val logs = if (jobId != null) {
                db.buildLogDao().getByJob(jobId)
            } else {
                db.buildLogDao().observeRecent().first().reversed()
            }
            val text = buildString {
                appendLine("=== VIJENDER APK BUILDER — Build Logs ===")
                logs.forEach { l ->
                    appendLine("[${l.level}] [${l.tag}] ${l.message}")
                }
            }
            context.contentResolver.openOutputStream(targetUri)?.use { os ->
                os.write(text.toByteArray(Charsets.UTF_8))
            } ?: return@withContext Result.failure(Exception("Output stream नहीं खुला।"))
            Result.success(logs.size)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun exportTextToUri(content: String, targetUri: Uri): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            context.contentResolver.openOutputStream(targetUri)?.use { os ->
                os.write(content.toByteArray(Charsets.UTF_8))
            } ?: return@withContext Result.failure(Exception("Output stream नहीं खुला।"))
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun exportApkFileToUri(sourceApkPath: String, targetUri: Uri): Result<Long> = withContext(Dispatchers.IO) {
        try {
            val src = File(sourceApkPath)
            if (!src.exists() || !src.isFile) {
                return@withContext Result.failure(Exception("APK फाइल स्थानीय पाथ पर नहीं मिली।"))
            }
            var copied = 0L
            FileInputStream(src).use { input ->
                context.contentResolver.openOutputStream(targetUri)?.use { output ->
                    copied = input.copyTo(output, bufferSize = 32 * 1024)
                } ?: return@withContext Result.failure(Exception("Target document stream नहीं खुला।"))
            }
            Result.success(copied)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun cleanTemporaryFiles(): CleanupReport = withContext(Dispatchers.IO) {
        val activeJob = db.buildJobDao().getInProgressJobs().firstOrNull()
        val activeDirName = activeJob?.let { job ->
            db.projectDao().getById(job.projectId)?.extractedPath?.let { File(it).name }
        }
        storageCleaner.cleanTemporaryFilesOnly(keepActiveDirName = activeDirName)
    }

    fun decodeWarnings(json: String): List<SecurityWarning> {
        return try {
            val arr = JSONArray(json)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        SecurityWarning(
                            filePath = o.optString("filePath"),
                            severity = o.optString("severity", "INFO"),
                            title = o.optString("title"),
                            detail = o.optString("detail")
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun decodeStrings(json: String): List<String> {
        return try {
            val arr = JSONArray(json)
            List(arr.length()) { idx -> arr.optString(idx) }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun encodeWarnings(warnings: List<SecurityWarning>): String {
        val arr = JSONArray()
        warnings.forEach { w ->
            arr.put(
                JSONObject().apply {
                    put("filePath", w.filePath)
                    put("severity", w.severity)
                    put("title", w.title)
                    put("detail", w.detail)
                }
            )
        }
        return arr.toString()
    }

    private fun encodeStrings(items: List<String>): String {
        val arr = JSONArray()
        items.forEach { arr.put(it) }
        return arr.toString()
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        } catch (_: Exception) {
            null
        }
    }
}
