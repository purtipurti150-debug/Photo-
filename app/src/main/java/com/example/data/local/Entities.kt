package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class ProjectStatus {
    IMPORTED,
    INSPECTED,
    INVALID_PROJECT,
    SECURITY_FLAGGED,
    READY
}

enum class BuildStatus {
    QUEUED,
    PREPARING,
    EXTRACTING,
    VALIDATING,
    DISPATCHED_TO_TERMUX,
    RUNNING,
    SUCCEEDED,
    FAILED,
    CANCELLED,
    INTERRUPTED
}

enum class BuildTypeOption {
    DEBUG,
    RELEASE
}

enum class LogLevel {
    INFO,
    STAGE,
    WARN,
    ERROR,
    SECURITY,
    SUCCESS
}

@Entity(tableName = "projects")
data class ProjectEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val zipDisplayName: String,
    val zipUriString: String,
    val localZipBackupPath: String? = null,
    val extractedPath: String? = null,
    val detectedRootPath: String? = null,
    val zipSizeBytes: Long = 0L,
    val extractedSizeBytes: Long = 0L,
    val fileCount: Int = 0,
    val status: String = ProjectStatus.IMPORTED.name,
    val applicationId: String? = null,
    val namespaceName: String? = null,
    val minSdk: String? = null,
    val targetSdk: String? = null,
    val compileSdk: String? = null,
    val agpVersion: String? = null,
    val kotlinVersion: String? = null,
    val gradleWrapperVersion: String? = null,
    val gradleDistributionUrl: String? = null,
    val hasGradleWrapper: Boolean = false,
    val hasWrapperJar: Boolean = false,
    val usesCompose: Boolean = false,
    val usesKsp: Boolean = false,
    val hasManifest: Boolean = false,
    val flavorsCsv: String = "",
    val riskWarningsJson: String = "[]",
    val validationErrorsJson: String = "[]",
    val offlineCacheSummary: String = "",
    val dependenciesCount: Int = 0,
    val importedAt: Long = System.currentTimeMillis(),
    val lastInspectedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "build_jobs")
data class BuildJobEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val workRequestId: String? = null,
    val projectId: Long,
    val projectName: String,
    val buildType: String = BuildTypeOption.DEBUG.name,
    val flavor: String = "",
    val status: String = BuildStatus.QUEUED.name,
    val progressPercent: Int = 0,
    val currentStage: String = "",
    val errorSummary: String? = null,
    val gradleCommand: String = "",
    val termuxProjectPath: String? = null,
    val outputApkPath: String? = null,
    val outputApkUriString: String? = null,
    val outputApkSizeBytes: Long = 0L,
    val exportedApkUriString: String? = null,
    val usedOfflineMode: Boolean = true,
    val lowRamProfile: Boolean = true,
    val userConsentAcknowledged: Boolean = false,
    val signingConfigured: Boolean = false,
    val freeSpaceAtStartBytes: Long = 0L,
    val createdAt: Long = System.currentTimeMillis(),
    val startedAt: Long? = null,
    val finishedAt: Long? = null
)

@Entity(tableName = "build_logs")
data class BuildLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val buildJobId: Long,
    val level: String = LogLevel.INFO.name,
    val tag: String = "BUILD",
    val message: String,
    val timestamp: Long = System.currentTimeMillis()
)
