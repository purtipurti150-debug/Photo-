package com.example.engine

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream

data class ZipLimits(
    val maxEntries: Int = 15_000,
    val maxSingleFileBytes: Long = 128L * 1024L * 1024L, // 128 MB
    val maxTotalBytes: Long = 600L * 1024L * 1024L,      // 600 MB
    val maxCompressionRatio: Double = 100.0
)

data class ExtractionResult(
    val success: Boolean,
    val targetDir: File,
    val detectedRootDir: File?,
    val filesExtracted: Int,
    val totalBytesExtracted: Long,
    val rejectedEntries: List<String>,
    val errorMessage: String? = null
)

class SafeZipExtractor(
    private val limits: ZipLimits = ZipLimits()
) {

    fun extract(
        inputStream: InputStream,
        destinationDir: File,
        cancelled: AtomicBoolean = AtomicBoolean(false),
        onProgress: (files: Int, bytes: Long, currentEntry: String) -> Unit = { _, _, _ -> }
    ): ExtractionResult {
        val rejected = mutableListOf<String>()
        if (!destinationDir.exists() && !destinationDir.mkdirs()) {
            return ExtractionResult(
                success = false,
                targetDir = destinationDir,
                detectedRootDir = null,
                filesExtracted = 0,
                totalBytesExtracted = 0L,
                rejectedEntries = rejected,
                errorMessage = "Destination directory नहीं बन सकी: ${destinationDir.absolutePath}"
            )
        }

        val canonicalDest = destinationDir.canonicalPath + File.separator
        var fileCount = 0
        var totalBytes = 0L
        val buffer = ByteArray(16 * 1024)

        try {
            ZipInputStream(BufferedInputStream(inputStream, 32 * 1024)).use { zis ->
                var entry: ZipEntry? = zis.nextEntry
                while (entry != null) {
                    if (cancelled.get()) {
                        return ExtractionResult(
                            success = false,
                            targetDir = destinationDir,
                            detectedRootDir = null,
                            filesExtracted = fileCount,
                            totalBytesExtracted = totalBytes,
                            rejectedEntries = rejected,
                            errorMessage = "Extraction उपयोगकर्ता द्वारा रद्द किया गया।"
                        )
                    }

                    fileCount++
                    if (fileCount > limits.maxEntries) {
                        return ExtractionResult(
                            success = false,
                            targetDir = destinationDir,
                            detectedRootDir = null,
                            filesExtracted = fileCount,
                            totalBytesExtracted = totalBytes,
                            rejectedEntries = rejected,
                            errorMessage = "ZIP सुरक्षा सीमा पार: ${limits.maxEntries} से अधिक फाइलें मिलीं (Zip-Bomb सुरक्षा)।"
                        )
                    }

                    val normalizedName = entry.name
                        .replace('\\', '/')
                        .trim()

                    val safetyError = validateEntryName(normalizedName)
                    if (safetyError != null) {
                        rejected.add("$normalizedName ($safetyError)")
                        zis.closeEntry()
                        entry = zis.nextEntry
                        continue
                    }

                    val targetFile = File(destinationDir, normalizedName)
                    val canonicalTarget = try {
                        targetFile.canonicalPath
                    } catch (e: IOException) {
                        rejected.add("$normalizedName (invalid canonical path)")
                        zis.closeEntry()
                        entry = zis.nextEntry
                        continue
                    }

                    // Strict Zip-Slip protection
                    if (!canonicalTarget.startsWith(canonicalDest) && canonicalTarget != destinationDir.canonicalPath) {
                        rejected.add("$normalizedName (Zip-Slip path traversal blocked)")
                        zis.closeEntry()
                        entry = zis.nextEntry
                        continue
                    }

                    if (entry.isDirectory) {
                        targetFile.mkdirs()
                    } else {
                        targetFile.parentFile?.let { parent ->
                            if (!parent.exists()) parent.mkdirs()
                        }

                        var entryBytes = 0L
                        FileOutputStream(targetFile).use { fos ->
                            BufferedOutputStream(fos, 16 * 1024).use { bos ->
                                while (true) {
                                    if (cancelled.get()) {
                                        return ExtractionResult(
                                            success = false,
                                            targetDir = destinationDir,
                                            detectedRootDir = null,
                                            filesExtracted = fileCount,
                                            totalBytesExtracted = totalBytes,
                                            rejectedEntries = rejected,
                                            errorMessage = "Extraction रद्द किया गया।"
                                        )
                                    }
                                    val read = zis.read(buffer)
                                    if (read <= 0) break
                                    entryBytes += read
                                    totalBytes += read

                                    if (entryBytes > limits.maxSingleFileBytes) {
                                        targetFile.delete()
                                        return ExtractionResult(
                                            success = false,
                                            targetDir = destinationDir,
                                            detectedRootDir = null,
                                            filesExtracted = fileCount,
                                            totalBytesExtracted = totalBytes,
                                            rejectedEntries = rejected,
                                            errorMessage = "Zip-Bomb सुरक्षा: '$normalizedName' फाइल बहुत बड़ी है।"
                                        )
                                    }
                                    if (totalBytes > limits.maxTotalBytes) {
                                        targetFile.delete()
                                        return ExtractionResult(
                                            success = false,
                                            targetDir = destinationDir,
                                            detectedRootDir = null,
                                            filesExtracted = fileCount,
                                            totalBytesExtracted = totalBytes,
                                            rejectedEntries = rejected,
                                            errorMessage = "Zip-Bomb सुरक्षा: कुल extracted आकार सीमा (${FormatUtils.formatBytes(limits.maxTotalBytes)}) से अधिक हो गया।"
                                        )
                                    }
                                    bos.write(buffer, 0, read)
                                }
                            }
                        }

                        // Guard against extreme compression ratio (>100:1 on >1 MB output)
                        val compressedSize = entry.compressedSize
                        if (compressedSize > 0 && entryBytes > 1024 * 1024) {
                            val ratio = entryBytes.toDouble() / compressedSize.toDouble()
                            if (ratio > limits.maxCompressionRatio) {
                                targetFile.delete()
                                return ExtractionResult(
                                    success = false,
                                    targetDir = destinationDir,
                                    detectedRootDir = null,
                                    filesExtracted = fileCount,
                                    totalBytesExtracted = totalBytes,
                                    rejectedEntries = rejected,
                                    errorMessage = "Zip-Bomb सुरक्षा: संदिग्ध compression ratio (${ratio.toInt()}:1) '$normalizedName' में मिला।"
                                )
                            }
                        }

                        if (fileCount % 15 == 0 || fileCount == 1) {
                            onProgress(fileCount, totalBytes, normalizedName)
                        }
                    }

                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        } catch (e: Exception) {
            return ExtractionResult(
                success = false,
                targetDir = destinationDir,
                detectedRootDir = null,
                filesExtracted = fileCount,
                totalBytesExtracted = totalBytes,
                rejectedEntries = rejected,
                errorMessage = "ZIP फाइल पढ़ने में त्रुटि: ${e.message ?: "अमान्य ZIP संग्रह"}"
            )
        }

        val detectedRoot = findProjectRoot(destinationDir)
        onProgress(fileCount, totalBytes, "पूर्ण")
        return ExtractionResult(
            success = true,
            targetDir = destinationDir,
            detectedRootDir = detectedRoot,
            filesExtracted = fileCount,
            totalBytesExtracted = totalBytes,
            rejectedEntries = rejected
        )
    }

    internal fun validateEntryName(normalizedName: String): String? {
        if (normalizedName.isBlank()) return "empty path"
        if (normalizedName.contains('\u0000')) return "null byte in path"
        if (normalizedName.startsWith("/") || Regex("^[a-zA-Z]:/").containsMatchIn(normalizedName)) {
            return "absolute path"
        }
        val segments = normalizedName.split('/')
        if (segments.any { it == ".." }) return "parent directory traversal"
        if (normalizedName.startsWith("__MACOSX/")) return "macOS metadata skipped"
        return null
    }

    private fun findProjectRoot(baseDir: File): File {
        if (looksLikeGradleRoot(baseDir)) return baseDir
        val children = baseDir.listFiles()?.filter { it.isDirectory && !it.name.startsWith(".") } ?: emptyList()
        if (children.size == 1 && looksLikeGradleRoot(children.first())) {
            return children.first()
        }
        // Depth-2 search for settings.gradle(.kts)
        for (child in children) {
            if (looksLikeGradleRoot(child)) return child
            val grandChildren = child.listFiles()?.filter { it.isDirectory } ?: emptyList()
            for (gc in grandChildren) {
                if (looksLikeGradleRoot(gc)) return gc
            }
        }
        return if (children.size == 1) children.first() else baseDir
    }

    private fun looksLikeGradleRoot(dir: File): Boolean {
        return File(dir, "settings.gradle").exists() ||
            File(dir, "settings.gradle.kts").exists() ||
            File(dir, "build.gradle").exists() ||
            File(dir, "build.gradle.kts").exists()
    }
}
