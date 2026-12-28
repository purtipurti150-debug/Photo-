package com.example.engine

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.R
import com.example.data.local.AppDatabase
import com.example.data.local.BuildLogEntity
import com.example.data.local.BuildStatus
import com.example.data.local.BuildTypeOption
import com.example.data.local.LogLevel
import com.example.data.local.PreferencesStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import java.io.File

class BuildWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    companion object {
        const val UNIQUE_WORK_NAME = "vijender_single_apk_build"
        const val CHANNEL_ID = "vijender_build_channel"
        const val NOTIFICATION_ID = 4107

        const val KEY_JOB_ID = "job_id"
        const val KEY_PROJECT_ID = "project_id"
        const val KEY_BUILD_TYPE = "build_type"
        const val KEY_FLAVOR = "flavor"
        const val KEY_OFFLINE_MODE = "offline_mode"
        const val KEY_LOW_RAM = "low_ram"
        const val KEY_SIGNING_URI = "signing_uri"
        const val KEY_SIGNING_ALIAS = "signing_alias"
        const val KEY_PROGRESS = "progress"
        const val KEY_STAGE = "stage"
    }

    private val db = AppDatabase.getInstance(appContext)
    private val prefsStore = PreferencesStore(appContext)
    private val envMonitor = EnvironmentMonitor(appContext)
    private val inspector = ProjectInspector()
    private val termuxBridge = TermuxBridge(appContext)
    private val sharedWorkspace = SharedProjectWorkspace(appContext)

    override suspend fun doWork(): Result {
        val jobId = inputData.getLong(KEY_JOB_ID, -1L)
        val projectId = inputData.getLong(KEY_PROJECT_ID, -1L)
        if (jobId <= 0 || projectId <= 0) {
            return Result.failure(workDataOf(KEY_STAGE to "अमान्य Build ID"))
        }

        val buildTypeName = inputData.getString(KEY_BUILD_TYPE) ?: BuildTypeOption.DEBUG.name
        val buildType = runCatching { BuildTypeOption.valueOf(buildTypeName) }.getOrDefault(BuildTypeOption.DEBUG)
        val flavor = inputData.getString(KEY_FLAVOR).orEmpty()
        val offlineMode = inputData.getBoolean(KEY_OFFLINE_MODE, true)
        val lowRam = inputData.getBoolean(KEY_LOW_RAM, true)
        val signingUri = inputData.getString(KEY_SIGNING_URI).orEmpty()
        val signingAlias = inputData.getString(KEY_SIGNING_ALIAS).orEmpty()

        val prefs = prefsStore.preferencesFlow.first()
        val now = System.currentTimeMillis()
        val existingJob = db.buildJobDao().getById(jobId) ?: return Result.failure()

        try {
            ensureNotificationChannel()
            runCatching { setForeground(createForegroundInfo("Build तैयार हो रहा है...", 5)) }

            db.buildJobDao().update(
                existingJob.copy(
                    status = BuildStatus.PREPARING.name,
                    progressPercent = 10,
                    currentStage = "प्री-बिल्ड स्टोरेज एवं RAM जाँच...",
                    startedAt = now,
                    workRequestId = id.toString()
                )
            )
            log(jobId, LogLevel.STAGE, "PRECHECK", "Pre-build जाँच प्रारंभ (एक समय में केवल एक build अनुमत है)...")

            val metrics = envMonitor.snapshot(prefs)
            val minFreeBytes = prefs.minFreeSpaceMb.toLong() * 1024L * 1024L
            log(
                jobId,
                LogLevel.INFO,
                "DEVICE",
                "Device: ${metrics.androidVersionLabel} | RAM: ${FormatUtils.formatBytes(metrics.availableRamBytes)} / ${FormatUtils.formatBytes(metrics.totalRamBytes)} | Free Storage: ${FormatUtils.formatBytes(metrics.freeStorageBytes)}"
            )

            if (metrics.freeStorageBytes in 1 until minFreeBytes) {
                val msg = "अपर्याप्त स्टोरेज: कम से कम ${prefs.minFreeSpaceMb} MB खाली जगह आवश्यक है (उपलब्ध: ${FormatUtils.formatBytes(metrics.freeStorageBytes)})। कृपया Storage स्क्रीन से Temp फाइलें साफ करें।"
                failJob(jobId, msg)
                return Result.failure(workDataOf(KEY_STAGE to msg))
            }

            if (metrics.isLowRamDevice && !lowRam) {
                log(
                    jobId,
                    LogLevel.WARN,
                    "RAM",
                    "4 GB / Low-RAM डिवाइस पहचाना गया — crash से बचने के लिए Low-RAM Gradle flags अनुशंसित हैं।"
                )
            }

            if (isStopped) {
                cancelJob(jobId, "Build रद्द किया गया (pre-check के बाद)।")
                return Result.failure()
            }

            updateProgress(jobId, BuildStatus.VALIDATING, 30, "Android Gradle प्रोजेक्ट सत्यापन...")
            val project = db.projectDao().getById(projectId)
            if (project == null || project.detectedRootPath.isNullOrBlank()) {
                val msg = "प्रोजेक्ट फोल्डर उपलब्ध नहीं है। कृपया ZIP दोबारा इंपोर्ट करें।"
                failJob(jobId, msg)
                return Result.failure()
            }

            val rootDir = File(project.detectedRootPath)
            val extractedDir = project.extractedPath?.let(::File)
            val originalZip = project.localZipBackupPath?.let(::File)
            val pathsAreRelated = runCatching {
                val rootPath = rootDir.canonicalPath
                val extractedPath = extractedDir?.canonicalPath ?: return@runCatching false
                rootPath == extractedPath || rootPath.startsWith(extractedPath + File.separator)
            }.getOrDefault(false)
            val originalZipIsValid = runCatching {
                originalZip?.let { java.util.zip.ZipFile(it).use { zip -> zip.entries().hasMoreElements() } } == true
            }.getOrDefault(false)
            if (extractedDir == null || originalZip == null || !originalZip.isFile ||
                (project.zipSizeBytes > 0 && originalZip.length() != project.zipSizeBytes) ||
                !rootDir.isDirectory ||
                !pathsAreRelated ||
                !originalZipIsValid
            ) {
                val msg = "मूल ZIP बैकअप, उसका आकार या extracted Project Path सत्यापित नहीं हुआ; build शुरू नहीं किया।"
                failJob(jobId, msg)
                return Result.failure(workDataOf(KEY_STAGE to msg))
            }
            val inspection = inspector.inspect(rootDir, prefs.gradleHomePath)
            if (!inspection.isValidAndroidGradleProject) {
                val errDetail = inspection.validationErrors.joinToString("; ")
                log(jobId, LogLevel.ERROR, "INSPECT", "प्रोजेक्ट अमान्य: $errDetail")
                failJob(jobId, "अमान्य Android Gradle प्रोजेक्ट: $errDetail")
                return Result.failure()
            }

            log(
                jobId,
                LogLevel.INFO,
                "GRADLE",
                "Project: ${inspection.projectName} | compileSdk=${inspection.compileSdk ?: "?"} | AGP=${inspection.agpVersion ?: "?"} | Wrapper=${inspection.gradleWrapperVersion ?: "missing"}"
            )
            log(jobId, LogLevel.INFO, "CACHE", inspection.offlineCacheSummary)

            val highRisks = inspection.securityWarnings.filter { it.severity == "HIGH" }
            if (highRisks.isNotEmpty() && !existingJob.userConsentAcknowledged) {
                val msg = "उच्च सुरक्षा चेतावनी (${highRisks.size}) मिली! Build रोकने के लिए सुरक्षा सहमति अनिवार्य है।"
                log(jobId, LogLevel.SECURITY, "SEC", msg)
                failJob(jobId, msg)
                return Result.failure()
            }

            if (buildType == BuildTypeOption.RELEASE && (signingUri.isBlank() || signingAlias.isBlank())) {
                val msg = "Release APK build के लिए Keystore और Key Alias आवश्यक है।"
                failJob(jobId, msg)
                return Result.failure()
            }

            if (isStopped) {
                cancelJob(jobId, "Build रद्द किया गया (validation के बाद)।")
                return Result.failure()
            }

            updateProgress(jobId, BuildStatus.RUNNING, 55, "Termux build की तैयारी...")
            val signingInput = if (buildType == BuildTypeOption.RELEASE && signingUri.isNotBlank()) {
                SigningInput(
                    keystorePathOrUri = signingUri,
                    alias = signingAlias,
                    storePassword = "", // Password is NEVER saved in WorkManager InputData!
                    keyPassword = ""
                )
            } else null

            val gradleCmd = termuxBridge.buildGradleCommandLine(
                prefs = prefs,
                buildType = buildType,
                flavor = flavor,
                offlineMode = offlineMode,
                lowRamProfile = lowRam
            )
            log(jobId, LogLevel.STAGE, "CMD", gradleCmd)

            if (buildType == BuildTypeOption.RELEASE) {
                log(
                    jobId,
                    LogLevel.SECURITY,
                    "SIGN",
                    "सुरक्षा नियम: Keystore password डिस्क या WorkManager में सेव नहीं किया जाता। Termux में निष्पादन पर सुरक्षित रूप से दर्ज करें।"
                )
            }

            if (!metrics.termuxInstalled) {
                val msg = "Termux इंस्टॉल नहीं है। इस Android sandbox में Gradle/SDK उपलब्ध नहीं हैं; Settings > Setup गाइड देखें।"
                log(jobId, LogLevel.WARN, "TERMUX", msg)
                failJob(jobId, msg)
                return Result.failure(workDataOf(KEY_STAGE to msg))
            }

            if (!metrics.runCommandPermissionGranted) {
                val msg = "Termux RUN_COMMAND अनुमति अभी नहीं दी गई है। Settings में Termux permission दें।"
                log(jobId, LogLevel.WARN, "PERM", msg)
                failJob(jobId, msg)
                return Result.failure(workDataOf(KEY_STAGE to msg))
            }

            if (prefs.sharedWorkspaceUri.isBlank()) {
                val msg = "Termux shared workspace नहीं चुना है। Settings में Internal shared storage का folder चुनें।"
                failJob(jobId, msg)
                return Result.failure(workDataOf(KEY_STAGE to msg))
            }

            if (prefs.termuxExternalAppsStatus != "allowed") {
                val msg = "Termux Setup Checker ने allow-external-apps=true की पुष्टि नहीं की। Settings में checker चलाएं और जरूरत हो तो निर्देश पूरे करें।"
                failJob(jobId, msg)
                return Result.failure(workDataOf(KEY_STAGE to msg))
            }

            updateProgress(jobId, BuildStatus.PREPARING, 60, "Project को Termux shared workspace में कॉपी कर रहे हैं...")
            val staged = sharedWorkspace.stageProject(
                treeUri = android.net.Uri.parse(prefs.sharedWorkspaceUri),
                project = project,
                jobId = jobId
            )
            log(jobId, LogLevel.INFO, "STAGING", "Original ZIP और extracted files सुरक्षित हैं। Build copy: ${staged.projectPath}")
            if (isStopped) {
                cancelJob(jobId, "Shared workspace copy के बाद, Termux dispatch से पहले build रोक दिया गया।")
                return Result.failure()
            }

            updateProgress(jobId, BuildStatus.DISPATCHED_TO_TERMUX, 75, "Termux Build Engine को भेज रहे हैं...")
            val beforeDispatch = db.buildJobDao().getById(jobId) ?: existingJob
            db.buildJobDao().update(
                beforeDispatch.copy(
                    termuxProjectPath = staged.projectPath,
                    currentStage = "Termux build चल रहा है; exit code और APK verification प्रतीक्षित",
                    progressPercent = 75
                )
            )

            val dispatch = termuxBridge.dispatchToTermux(
                jobId = jobId,
                prefs = prefs,
                buildType = buildType,
                flavor = flavor,
                offlineMode = offlineMode,
                lowRamProfile = lowRam,
                signing = signingInput,
                stagedProjectPath = staged.projectPath,
                compileSdk = project.compileSdk,
                resultPendingIntent = termuxBridge.createBuildResultPendingIntent(applicationContext, jobId)
            )

            log(
                jobId,
                if (dispatch.dispatched) LogLevel.INFO else LogLevel.ERROR,
                "TERMUX",
                dispatch.message
            )

            if (dispatch.dispatched) {
                // The receiver owns terminal state; don't overwrite a fast Termux callback here.
                log(jobId, LogLevel.INFO, "TERMUX", "RUN_COMMAND accepted; awaiting its exit result.")
            } else {
                failJob(jobId, dispatch.message)
            }

            return if (dispatch.dispatched) {
                Result.success(workDataOf(KEY_PROGRESS to 80, KEY_STAGE to "Termux build चल रहा है"))
            } else {
                Result.failure(workDataOf(KEY_STAGE to dispatch.message))
            }
        } catch (ce: CancellationException) {
            cancelJob(jobId, "Build उपयोगकर्ता द्वारा रद्द किया गया।")
            throw ce
        } catch (e: Exception) {
            val msg = "Build orchestration त्रुटि: ${e.message ?: e.javaClass.simpleName}"
            failJob(jobId, msg)
            return Result.failure(workDataOf(KEY_STAGE to msg))
        }
    }

    private suspend fun updateProgress(jobId: Long, status: BuildStatus, percent: Int, stage: String) {
        setProgress(workDataOf(KEY_PROGRESS to percent, KEY_STAGE to stage))
        runCatching { setForeground(createForegroundInfo(stage, percent)) }
        db.buildJobDao().updateStatus(
            jobId = jobId,
            status = status.name,
            progress = percent,
            stage = stage
        )
    }

    private suspend fun failJob(jobId: Long, errorMessage: String) {
        log(jobId, LogLevel.ERROR, "ERROR", errorMessage)
        db.buildJobDao().updateStatus(
            jobId = jobId,
            status = BuildStatus.FAILED.name,
            progress = 100,
            stage = "विफल / ध्यान आवश्यक",
            error = errorMessage,
            finishedAt = System.currentTimeMillis()
        )
    }

    private suspend fun cancelJob(jobId: Long, reason: String) {
        log(jobId, LogLevel.WARN, "CANCEL", reason)
        db.buildJobDao().updateStatus(
            jobId = jobId,
            status = BuildStatus.CANCELLED.name,
            progress = 0,
            stage = "रद्द किया गया",
            error = reason,
            finishedAt = System.currentTimeMillis()
        )
    }

    private suspend fun log(jobId: Long, level: LogLevel, tag: String, message: String) {
        db.buildLogDao().insert(
            BuildLogEntity(
                buildJobId = jobId,
                level = level.name,
                tag = tag,
                message = message
            )
        )
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val existing = nm.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "APK Build Progress",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Vijender APK Builder लोकल build प्रगति सूचनाएं"
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    private fun createForegroundInfo(stage: String, progress: Int): ForegroundInfo {
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Vijender APK Builder")
            .setContentText(stage)
            .setProgress(100, progress, false)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }
}
