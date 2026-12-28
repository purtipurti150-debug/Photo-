package com.example.engine

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.StatFs
import androidx.core.content.ContextCompat
import com.example.data.local.BuilderPreferences

enum class EngineReadiness {
    READY,
    TERMUX_NOT_INSTALLED,
    PERMISSION_REQUIRED,
    CONFIG_INCOMPLETE,
    LOW_STORAGE
}

data class DeviceMetrics(
    val totalStorageBytes: Long,
    val freeStorageBytes: Long,
    val usedStorageBytes: Long,
    val totalRamBytes: Long,
    val availableRamBytes: Long,
    val isLowRamDevice: Boolean,
    val androidVersionLabel: String,
    val abiList: String,
    val termuxInstalled: Boolean,
    val termuxVersionName: String?,
    val runCommandPermissionGranted: Boolean,
    val notificationPermissionGranted: Boolean,
    val readiness: EngineReadiness
)

class EnvironmentMonitor(private val context: Context) {

    companion object {
        const val TERMUX_PACKAGE = "com.termux"
        const val TERMUX_RUN_PERMISSION = "com.termux.permission.RUN_COMMAND"
        const val LOW_RAM_THRESHOLD_BYTES = 4_800_000_000L // ~4.5 GB (covers 4 GB RAM devices)
    }

    fun snapshot(prefs: BuilderPreferences): DeviceMetrics {
        val statFs = try {
            StatFs(context.filesDir.absolutePath)
        } catch (_: Exception) {
            null
        }
        val totalStorage = statFs?.totalBytes ?: 0L
        val freeStorage = statFs?.availableBytes ?: 0L
        val usedStorage = (totalStorage - freeStorage).coerceAtLeast(0L)

        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(memInfo)

        val termuxVersion = getTermuxVersion()
        val termuxInstalled = termuxVersion != null
        val runCmdGranted = ContextCompat.checkSelfPermission(
            context,
            TERMUX_RUN_PERMISSION
        ) == PackageManager.PERMISSION_GRANTED

        val notifGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

        val minFreeBytes = prefs.minFreeSpaceMb.toLong() * 1024L * 1024L
        val readiness = when {
            freeStorage in 1 until minFreeBytes -> EngineReadiness.LOW_STORAGE
            !termuxInstalled -> EngineReadiness.TERMUX_NOT_INSTALLED
            !runCmdGranted -> EngineReadiness.PERMISSION_REQUIRED
            !prefs.termuxEngineConfigured ||
                prefs.sharedWorkspaceUri.isBlank() ||
                prefs.termuxExternalAppsStatus != "allowed" -> EngineReadiness.CONFIG_INCOMPLETE
            else -> EngineReadiness.READY
        }

        return DeviceMetrics(
            totalStorageBytes = totalStorage,
            freeStorageBytes = freeStorage,
            usedStorageBytes = usedStorage,
            totalRamBytes = memInfo.totalMem,
            availableRamBytes = memInfo.availMem,
            isLowRamDevice = memInfo.totalMem in 1..LOW_RAM_THRESHOLD_BYTES || memInfo.lowMemory,
            androidVersionLabel = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            abiList = Build.SUPPORTED_ABIS.joinToString(", ").ifBlank { "unknown" },
            termuxInstalled = termuxInstalled,
            termuxVersionName = termuxVersion,
            runCommandPermissionGranted = runCmdGranted,
            notificationPermissionGranted = notifGranted,
            readiness = readiness
        )
    }

    private fun getTermuxVersion(): String? {
        return try {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    TERMUX_PACKAGE,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(TERMUX_PACKAGE, 0)
            }
            info.versionName ?: "installed"
        } catch (_: PackageManager.NameNotFoundException) {
            null
        } catch (_: Exception) {
            null
        }
    }
}
