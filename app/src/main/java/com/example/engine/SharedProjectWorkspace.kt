package com.example.engine

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.example.data.local.ProjectEntity
import java.io.File

data class StagedProject(
    val projectPath: String,
    val workspacePath: String
)

data class TermuxOutputFile(
    val text: String,
    val truncated: Boolean
)

class SharedProjectWorkspace(private val context: Context) {

    fun stageProject(treeUri: Uri, project: ProjectEntity, jobId: Long): StagedProject {
        require(treeUri.authority == "com.android.externalstorage.documents") {
            "Termux build folder के लिए Internal shared storage में folder चुनें।"
        }
        val treeId = DocumentsContract.getTreeDocumentId(treeUri)
        require(treeId.startsWith("primary:")) {
            "Termux build के लिए Internal shared storage चुनें; SD card path अभी समर्थित नहीं है।"
        }
        val source = File(project.detectedRootPath ?: "")
        require(source.isDirectory) { "Imported project folder उपलब्ध नहीं है।" }
        val projectFolderName = FormatUtils.sanitizeFileName(project.name).ifBlank { "project_$jobId" }

        val root = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeId)
        val jobFolder = createDirectory(root, "VijenderBuild_$jobId")
        val projectFolder = createDirectory(jobFolder, projectFolderName)
        copyDirectory(source, projectFolder)

        val basePath = "/storage/emulated/0/${treeId.substringAfter(':')}".trimEnd('/')
        val workspacePath = "$basePath/VijenderBuild_$jobId"
        return StagedProject(
            projectPath = "$workspacePath/$projectFolderName",
            workspacePath = workspacePath
        )
    }

    fun copyApkToPrivateStorage(
        treeUri: Uri,
        apkPath: String,
        projectPath: String,
        jobId: Long,
        expectedSizeBytes: Long
    ): File {
        val treeId = DocumentsContract.getTreeDocumentId(treeUri)
        require(treeId.startsWith("primary:")) {
            "Termux ने APK को supported shared storage में नहीं बनाया।"
        }
        val workspacePath = "/storage/emulated/0/${treeId.substringAfter(':')}".trimEnd('/')
        val normalizedApk = File(apkPath).canonicalPath
        val normalizedProject = File(projectPath).canonicalPath
        require(normalizedProject.startsWith("$workspacePath/VijenderBuild_$jobId/")) {
            "Build project selected shared workspace या इस job directory से संबंधित नहीं है।"
        }
        val apkOutputRoot = File(normalizedProject, "build/outputs/apk").canonicalPath + File.separator
        require(normalizedApk.startsWith(apkOutputRoot)) {
            "APK path इस build के project output folder के बाहर है।"
        }
        require(normalizedApk.startsWith("$workspacePath/")) {
            "APK selected shared workspace के बाहर है।"
        }
        val relativePath = normalizedApk.removePrefix("$workspacePath/")
        val segments = relativePath.split('/').filter { it.isNotBlank() }
        require(segments.isNotEmpty())
        var current = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeId)
        for (segment in segments.dropLast(1)) {
            current = findChild(treeUri, current, segment)
                ?: throw IllegalArgumentException("Shared workspace में APK output नहीं मिला।")
        }
        val apkUri = findChild(treeUri, current, segments.last())
            ?: throw IllegalArgumentException("Shared workspace में APK फाइल नहीं मिली।")

        val destinationDir = File(context.filesDir, "exported_apks").apply { mkdirs() }
        val destination = File(destinationDir, "build_job_$jobId.apk")
        require(!destination.exists()) { "इस build की APK पहले से सुरक्षित की जा चुकी है।" }
        context.contentResolver.openInputStream(apkUri)?.use { input ->
            destination.outputStream().use { output -> input.copyTo(output) }
        } ?: throw IllegalStateException("APK को shared workspace से पढ़ नहीं सके।")
        val validationError = BuildArtifactValidator.validate(
            destination,
            normalizedProject,
            normalizedApk,
            expectedSizeBytes
        )
        if (validationError != null) {
            destination.delete()
            throw IllegalStateException(validationError)
        }
        return destination
    }

    fun readTermuxOutputFile(
        treeUri: Uri,
        projectPath: String,
        jobId: Long,
        fileName: String
    ): TermuxOutputFile? {
        require(fileName in setOf("stdout_$jobId", "stderr_$jobId")) {
            "अमान्य Termux result filename."
        }
        val treeId = DocumentsContract.getTreeDocumentId(treeUri)
        require(treeId.startsWith("primary:")) { "Termux result shared storage path समर्थित नहीं है।" }
        val workspacePath = "/storage/emulated/0/${treeId.substringAfter(':')}".trimEnd('/')
        val project = File(projectPath).canonicalFile
        val resultDirectory = project.parentFile
            ?: throw IllegalArgumentException("Termux result directory उपलब्ध नहीं है।")
        val resultPath = resultDirectory.canonicalPath
        require(resultPath == "$workspacePath/VijenderBuild_$jobId") {
            "Termux result selected shared workspace से संबंधित नहीं है।"
        }
        val relativePath = "${resultPath.removePrefix("$workspacePath/")}/$fileName"
        val segments = relativePath.split('/').filter { it.isNotBlank() }
        var current = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeId)
        for (segment in segments) {
            current = findChild(treeUri, current, segment) ?: return null
        }
        val bytes = context.contentResolver.openInputStream(current)?.use { input ->
            val output = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            var total = 0
            var truncated = false
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                val allowed = (MAX_RESULT_OUTPUT_BYTES + 1 - total).coerceAtLeast(0)
                if (allowed == 0) {
                    truncated = true
                    break
                }
                val toWrite = minOf(read, allowed)
                output.write(buffer, 0, toWrite)
                total += toWrite
                if (toWrite < read || total > MAX_RESULT_OUTPUT_BYTES) {
                    truncated = true
                    break
                }
            }
            TermuxOutputFile(
                text = output.toByteArray().copyOf(minOf(total, MAX_RESULT_OUTPUT_BYTES))
                    .toString(Charsets.UTF_8),
                truncated = truncated
            )
        }
        return bytes
    }

    private fun copyDirectory(source: File, target: Uri) {
        val children = source.listFiles()
            ?: throw IllegalStateException("Project folder पढ़ नहीं सके: ${source.absolutePath}")
        children.sortedBy { it.name }.forEach { child ->
            if (child.isDirectory && child.name != "build" && child.name != ".gradle") {
                copyDirectory(child, createDirectory(target, child.name))
            } else if (child.isFile && child.name != "local.properties") {
                val targetFile = DocumentsContract.createDocument(
                    context.contentResolver,
                    target,
                    "application/octet-stream",
                    child.name
                ) ?: throw IllegalStateException("Project file कॉपी नहीं हो सकी: ${child.name}")
                child.inputStream().use { input ->
                    context.contentResolver.openOutputStream(targetFile, "w")?.use { output ->
                        input.copyTo(output)
                    } ?: throw IllegalStateException("Project file लिख नहीं सके: ${child.name}")
                }
            }
        }
    }

    private fun createDirectory(parent: Uri, name: String): Uri =
        DocumentsContract.createDocument(
            context.contentResolver,
            parent,
            DocumentsContract.Document.MIME_TYPE_DIR,
            name
        ) ?: throw IllegalStateException("Shared workspace में '$name' folder नहीं बना सके।")

    private fun findChild(treeUri: Uri, parent: Uri, name: String): Uri? {
        val parentId = DocumentsContract.getDocumentId(parent)
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            OpenableColumns.DISPLAY_NAME
        )
        context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            val idColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameColumn = cursor.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME)
            while (cursor.moveToNext()) {
                if (cursor.getString(nameColumn) == name) {
                    return DocumentsContract.buildDocumentUriUsingTree(treeUri, cursor.getString(idColumn))
                }
            }
        }
        return null
    }

    companion object {
        private const val MAX_RESULT_OUTPUT_BYTES = 2 * 1024 * 1024
    }
}

object BuildArtifactValidator {
    fun validate(
        apk: File,
        projectPath: String,
        reportedApkPath: String,
        expectedSizeBytes: Long
    ): String? {
        val project = runCatching { File(projectPath).canonicalFile }.getOrNull()
            ?: return "Project path मान्य नहीं है।"
        val outputRoot = File(project, "build/outputs/apk").canonicalPath + File.separator
        val reported = runCatching { File(reportedApkPath).canonicalPath }.getOrNull()
            ?: return "Gradle ने invalid APK path दिया।"
        if (!reported.startsWith(outputRoot)) return "APK project के build/outputs/apk path में नहीं है।"
        if (!apk.exists() || !apk.isFile || apk.length() <= 0L) return "APK मौजूद नहीं है या खाली है।"
        if (expectedSizeBytes <= 0L || apk.length() != expectedSizeBytes) {
            return "APK आकार सत्यापन विफल: घोषित $expectedSizeBytes bytes, प्राप्त ${apk.length()} bytes।"
        }
        return try {
            java.util.zip.ZipFile(apk).use { zip ->
                if (zip.getEntry("AndroidManifest.xml") == null) {
                    "APK ZIP में AndroidManifest.xml नहीं मिली।"
                } else {
                    null
                }
            }
        } catch (_: Exception) {
            "बनाई गई फाइल valid APK ZIP नहीं है।"
        }
    }
}
