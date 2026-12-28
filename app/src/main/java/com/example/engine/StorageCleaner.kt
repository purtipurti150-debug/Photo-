package com.example.engine

import android.content.Context
import java.io.File

data class StorageBreakdown(
    val extractedTempBytes: Long,
    val buildScriptsBytes: Long,
    val appCacheBytes: Long,
    val savedApksBytes: Long,      // PROTECTED
    val originalZipsBytes: Long,   // PROTECTED
    val totalCleanableBytes: Long
)

data class CleanupReport(
    val freedBytes: Long,
    val deletedFilesCount: Int,
    val preservedApksCount: Int,
    val preservedZipsCount: Int
)

/**
 * Safe cleanup utility.
 * STRICT GUARANTEE:
 * Only deletes generated temporary build/extraction/cache files.
 * NEVER deletes original imported ZIP backups, source archives, or user exported/saved APKs.
 */
class StorageCleaner(private val context: Context) {

    val tempBuildsDir: File get() = File(context.filesDir, "temp_builds")
    val buildScriptsDir: File get() = File(context.filesDir, "build_scripts")
    val protectedApksDir: File get() = File(context.filesDir, "exported_apks")
    val protectedZipsDir: File get() = File(context.filesDir, "imported_zips")

    fun computeBreakdown(): StorageBreakdown {
        val tempBytes = directorySize(tempBuildsDir)
        val scriptsBytes = directorySize(buildScriptsDir)
        val cacheBytes = directorySize(context.cacheDir)
        val apksBytes = directorySize(protectedApksDir)
        val zipsBytes = directorySize(protectedZipsDir)
        return StorageBreakdown(
            extractedTempBytes = tempBytes,
            buildScriptsBytes = scriptsBytes,
            appCacheBytes = cacheBytes,
            savedApksBytes = apksBytes,
            originalZipsBytes = zipsBytes,
            totalCleanableBytes = tempBytes + scriptsBytes + cacheBytes
        )
    }

    fun cleanTemporaryFilesOnly(keepActiveDirName: String? = null): CleanupReport {
        var freed = 0L
        var deletedCount = 0

        if (tempBuildsDir.exists()) {
            tempBuildsDir.listFiles()?.forEach { child ->
                if (keepActiveDirName != null && child.name == keepActiveDirName) return@forEach
                val result = deleteRecursivelyWithStats(child)
                freed += result.first
                deletedCount += result.second
            }
        }

        if (buildScriptsDir.exists()) {
            val result = deleteContentsWithStats(buildScriptsDir)
            freed += result.first
            deletedCount += result.second
        }

        if (context.cacheDir.exists()) {
            val result = deleteContentsWithStats(context.cacheDir)
            freed += result.first
            deletedCount += result.second
        }

        val preservedApks = protectedApksDir.listFiles()?.count { it.isFile } ?: 0
        val preservedZips = protectedZipsDir.listFiles()?.count { it.isFile } ?: 0

        return CleanupReport(
            freedBytes = freed,
            deletedFilesCount = deletedCount,
            preservedApksCount = preservedApks,
            preservedZipsCount = preservedZips
        )
    }

    fun deleteProjectTempFolder(extractedPath: String?) {
        if (extractedPath.isNullOrBlank()) return
        val file = File(extractedPath)
        val tempCanonical = tempBuildsDir.canonicalPath + File.separator
        if (file.exists() && file.canonicalPath.startsWith(tempCanonical)) {
            file.deleteRecursively()
        }
    }

    private fun directorySize(dir: File): Long {
        if (!dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    private fun deleteContentsWithStats(dir: File): Pair<Long, Int> {
        var bytes = 0L
        var count = 0
        dir.listFiles()?.forEach { child ->
            val (b, c) = deleteRecursivelyWithStats(child)
            bytes += b
            count += c
        }
        return bytes to count
    }

    private fun deleteRecursivelyWithStats(target: File): Pair<Long, Int> {
        var bytes = 0L
        var count = 0
        if (target.isDirectory) {
            target.listFiles()?.forEach { child ->
                val (b, c) = deleteRecursivelyWithStats(child)
                bytes += b
                count += c
            }
        } else {
            bytes += target.length()
            count += 1
        }
        target.delete()
        return bytes to count
    }
}
