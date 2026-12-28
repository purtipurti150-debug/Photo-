package com.example.engine

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.local.AppDatabase
import com.example.data.local.BuildLogEntity
import com.example.data.local.BuildStatus
import com.example.data.local.LogLevel
import com.example.data.local.PreferencesStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.File

class TermuxResultReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_BUILD_RESULT = "com.aistudio.vijenderbuilder.BUILD_RESULT"
        const val ACTION_SETUP_CHECK = "com.aistudio.vijenderbuilder.SETUP_CHECK"
        const val EXTRA_JOB_ID = "vijender_job_id"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val bundle = intent.getBundleExtra(TermuxBridge.EXTRA_RESULT_BUNDLE)
                val callbackStdout = bundle?.getString(TermuxBridge.RESULT_STDOUT).orEmpty()
                val callbackStderr = bundle?.getString(TermuxBridge.RESULT_STDERR).orEmpty()
                val exitCode = bundle?.getInt(TermuxBridge.RESULT_EXIT_CODE, Int.MIN_VALUE) ?: Int.MIN_VALUE
                val termuxError = bundle?.getInt(TermuxBridge.RESULT_ERROR, Activity.RESULT_CANCELED)
                    ?: Activity.RESULT_CANCELED

                if (intent.action == ACTION_SETUP_CHECK) {
                    val allowed = termuxError == Activity.RESULT_OK &&
                        exitCode == 0 &&
                        callbackStdout.contains("VJ_ALLOW_EXTERNAL_APPS=true")
                    PreferencesStore(context).update {
                        it.copy(termuxExternalAppsStatus = if (allowed) "allowed" else "blocked")
                    }
                    return@launch
                }

                val jobId = intent.getLongExtra(EXTRA_JOB_ID, -1L)
                if (jobId <= 0L) return@launch
                val db = AppDatabase.getInstance(context)
                val job = db.buildJobDao().getById(jobId) ?: return@launch
                val currentStatus = runCatching { BuildStatus.valueOf(job.status) }.getOrNull()
                if (currentStatus == BuildStatus.CANCELLED ||
                    currentStatus == BuildStatus.FAILED ||
                    currentStatus == BuildStatus.SUCCEEDED
                ) {
                    return@launch
                }

                val workspaceUri = PreferencesStore(context).preferencesFlow.first().sharedWorkspaceUri
                val workspace = SharedProjectWorkspace(context)
                val outputFiles = if (workspaceUri.isNotBlank() && !job.termuxProjectPath.isNullOrBlank()) {
                    try {
                        val uri = android.net.Uri.parse(workspaceUri)
                        workspace.readTermuxOutputFile(uri, job.termuxProjectPath, jobId, "stdout_$jobId") to
                            workspace.readTermuxOutputFile(uri, job.termuxProjectPath, jobId, "stderr_$jobId")
                    } catch (e: Exception) {
                        android.util.Log.w("TermuxResultReceiver", "Could not read full Termux result files.", e)
                        null to null
                    }
                } else {
                    null to null
                }
                val fileStdout = outputFiles.first?.text
                val stdout = listOfNotNull(fileStdout, callbackStdout)
                    .firstOrNull {
                        it.contains("VJ_BUILD_STATUS=SUCCEEDED") &&
                            it.contains("VJ_APK_PATH=") &&
                            it.contains("VJ_APK_SIZE=")
                    }
                    ?: fileStdout
                    ?: callbackStdout
                val stderr = outputFiles.second?.text ?: callbackStderr

                if (stdout.isNotBlank()) {
                    db.buildLogDao().insert(
                        BuildLogEntity(
                            buildJobId = jobId,
                            level = LogLevel.INFO.name,
                            tag = "TERMUX_STDOUT",
                            message = stdout
                        )
                    )
                }
                if (stderr.isNotBlank()) {
                    db.buildLogDao().insert(
                        BuildLogEntity(
                            buildJobId = jobId,
                            level = LogLevel.ERROR.name,
                            tag = "TERMUX_STDERR",
                            message = stderr
                        )
                    )
                }
                val stdoutLength = bundle?.get(TermuxBridge.RESULT_STDOUT_LENGTH)?.toString()
                val stderrLength = bundle?.get(TermuxBridge.RESULT_STDERR_LENGTH)?.toString()
                if (stdoutLength != null || stderrLength != null ||
                    outputFiles.first?.truncated == true || outputFiles.second?.truncated == true
                ) {
                    db.buildLogDao().insert(
                        BuildLogEntity(
                            buildJobId = jobId,
                            level = LogLevel.INFO.name,
                            tag = "TERMUX_OUTPUT_SIZE",
                            message = "Termux output lengths: stdout=$stdoutLength, stderr=$stderrLength; result file truncated=${outputFiles.first?.truncated == true || outputFiles.second?.truncated == true}."
                        )
                    )
                }

                val project = db.projectDao().getById(job.projectId)
                val apkPath = stdout.lineSequence()
                    .firstOrNull { it.startsWith("VJ_APK_PATH=") }
                    ?.substringAfter('=')
                    ?.trim()
                val apkSize = stdout.lineSequence()
                    .firstOrNull { it.startsWith("VJ_APK_SIZE=") }
                    ?.substringAfter('=')
                    ?.trim()
                    ?.toLongOrNull()
                val sourceIntegrityError = project?.let { validateOriginalProject(it) }
                    ?: "Project record नहीं मिला; APK सफलता दर्ज नहीं की गई।"
                var savedApk: File? = null
                var artifactError: String? = null

                if (termuxError == Activity.RESULT_OK &&
                    exitCode == 0 &&
                    stdout.contains("VJ_BUILD_STATUS=SUCCEEDED") &&
                    !apkPath.isNullOrBlank() &&
                    apkSize != null &&
                    !job.termuxProjectPath.isNullOrBlank() &&
                    sourceIntegrityError == null
                ) {
                    try {
                        require(workspaceUri.isNotBlank()) { "Shared workspace सेट नहीं है।" }
                        savedApk = workspace.copyApkToPrivateStorage(
                            treeUri = android.net.Uri.parse(workspaceUri),
                            apkPath = apkPath,
                            projectPath = job.termuxProjectPath,
                            jobId = jobId,
                            expectedSizeBytes = apkSize
                        )
                    } catch (e: Exception) {
                        artifactError = e.message ?: e.javaClass.simpleName
                    }
                }

                val success = termuxError == Activity.RESULT_OK &&
                    exitCode == 0 &&
                    stdout.contains("VJ_BUILD_STATUS=SUCCEEDED") &&
                    savedApk != null &&
                    artifactError == null &&
                    sourceIntegrityError == null
                val detail = when {
                    sourceIntegrityError != null -> sourceIntegrityError
                    termuxError != Activity.RESULT_OK ->
                        "Termux execution error $termuxError: ${bundle?.getString(TermuxBridge.RESULT_ERROR_MESSAGE).orEmpty()}"
                    exitCode != 0 -> "Termux script exit code $exitCode"
                    artifactError != null -> artifactError
                    !stdout.contains("VJ_BUILD_STATUS=SUCCEEDED") -> "Termux ने verified success marker नहीं लौटाया।"
                    else -> null
                }
                db.buildJobDao().update(
                    job.copy(
                        status = if (success) BuildStatus.SUCCEEDED.name else BuildStatus.FAILED.name,
                        progressPercent = if (success) 100 else job.progressPercent,
                        currentStage = if (success) "Termux build और APK verification सफल" else "Termux build विफल",
                        outputApkPath = savedApk?.absolutePath,
                        outputApkSizeBytes = savedApk?.length() ?: 0L,
                        errorSummary = detail?.let { "$it (exit code: $exitCode)" },
                        finishedAt = System.currentTimeMillis()
                    )
                )
                db.buildLogDao().insert(
                    BuildLogEntity(
                        buildJobId = jobId,
                        level = if (success) LogLevel.SUCCESS.name else LogLevel.ERROR.name,
                        tag = "TERMUX_RESULT",
                        message = "वास्तविक Termux परिणाम: exit code=$exitCode, APK=${savedApk?.length() ?: 0L} bytes, internal error=$termuxError"
                    )
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("TermuxResultReceiver", "Could not persist Termux build result.", e)
                val jobId = intent.getLongExtra(EXTRA_JOB_ID, -1L)
                if (intent.action == ACTION_BUILD_RESULT && jobId > 0L) {
                    try {
                        val db = AppDatabase.getInstance(context)
                        val job = db.buildJobDao().getById(jobId)
                        val status = job?.status?.let { runCatching { BuildStatus.valueOf(it) }.getOrNull() }
                        if (job != null &&
                            status != BuildStatus.SUCCEEDED &&
                            status != BuildStatus.FAILED &&
                            status != BuildStatus.CANCELLED
                        ) {
                            db.buildJobDao().update(
                                job.copy(
                                    status = BuildStatus.FAILED.name,
                                    currentStage = "Termux परिणाम सुरक्षित नहीं हो सका",
                                    errorSummary = "Termux परिणाम सुरक्षित करने में त्रुटि: ${e.message ?: e.javaClass.simpleName}",
                                    finishedAt = System.currentTimeMillis()
                                )
                            )
                        }
                    } catch (persistError: Exception) {
                        android.util.Log.e("TermuxResultReceiver", "Could not mark the build result as failed.", persistError)
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun validateOriginalProject(project: com.example.data.local.ProjectEntity): String? {
        val backup = project.localZipBackupPath?.let(::File)
        if (backup == null || !backup.isFile || backup.length() <= 0L) {
            return "मूल ZIP बैकअप मौजूद नहीं है; सफलता दर्ज नहीं की गई।"
        }
        if (project.zipSizeBytes > 0L && backup.length() != project.zipSizeBytes) {
            return "मूल ZIP का आकार बदल गया; सफलता दर्ज नहीं की गई।"
        }
        val zipHasEntries = try {
            java.util.zip.ZipFile(backup).use { it.entries().hasMoreElements() }
        } catch (_: Exception) {
            return "मूल ZIP वैध archive नहीं है; सफलता दर्ज नहीं की गई।"
        }
        if (!zipHasEntries) return "मूल ZIP में कोई project entry नहीं है।"
        val extracted = project.extractedPath?.let { runCatching { File(it).canonicalFile }.getOrNull() }
            ?: return "Extracted project path उपलब्ध नहीं है।"
        val root = project.detectedRootPath?.let { runCatching { File(it).canonicalFile }.getOrNull() }
            ?: return "Detected project path उपलब्ध नहीं है।"
        if (!root.isDirectory ||
            (root.path != extracted.path && !root.path.startsWith(extracted.path + File.separator))
        ) {
            return "Project path मूल extracted ZIP के अंदर नहीं है।"
        }
        return null
    }
}
