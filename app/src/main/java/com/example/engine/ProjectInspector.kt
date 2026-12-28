package com.example.engine

import java.io.File

data class SecurityWarning(
    val filePath: String,
    val severity: String, // HIGH, MEDIUM, INFO
    val title: String,
    val detail: String
)

data class ProjectInspectionResult(
    val isValidAndroidGradleProject: Boolean,
    val projectName: String,
    val detectedRootPath: String,
    val applicationId: String?,
    val namespaceName: String?,
    val minSdk: String?,
    val targetSdk: String?,
    val compileSdk: String?,
    val agpVersion: String?,
    val kotlinVersion: String?,
    val hasGradleWrapper: Boolean,
    val hasWrapperJar: Boolean,
    val gradleWrapperVersion: String?,
    val gradleDistributionUrl: String?,
    val usesCompose: Boolean,
    val usesKsp: Boolean,
    val hasManifest: Boolean,
    val flavors: List<String>,
    val dependenciesCount: Int,
    val offlineCacheSummary: String,
    val validationErrors: List<String>,
    val securityWarnings: List<SecurityWarning>
)

class ProjectInspector {

    fun inspect(rootDir: File, offlineCachePath: String? = null): ProjectInspectionResult {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<SecurityWarning>()

        if (!rootDir.exists() || !rootDir.isDirectory) {
            return ProjectInspectionResult(
                isValidAndroidGradleProject = false,
                projectName = rootDir.name,
                detectedRootPath = rootDir.absolutePath,
                applicationId = null,
                namespaceName = null,
                minSdk = null,
                targetSdk = null,
                compileSdk = null,
                agpVersion = null,
                kotlinVersion = null,
                hasGradleWrapper = false,
                hasWrapperJar = false,
                gradleWrapperVersion = null,
                gradleDistributionUrl = null,
                usesCompose = false,
                usesKsp = false,
                hasManifest = false,
                flavors = emptyList(),
                dependenciesCount = 0,
                offlineCacheSummary = "प्रोजेक्ट डायरेक्टरी उपलब्ध नहीं है।",
                validationErrors = listOf("Project directory नहीं मिली।"),
                securityWarnings = emptyList()
            )
        }

        val settingsFile = firstExisting(rootDir, "settings.gradle.kts", "settings.gradle")
        val rootBuildFile = firstExisting(rootDir, "build.gradle.kts", "build.gradle")
        val appModuleDir = findAppModuleDir(rootDir)
        val appBuildFile = appModuleDir?.let { firstExisting(it, "build.gradle.kts", "build.gradle") }
        val manifestFile = appModuleDir?.let { File(it, "src/main/AndroidManifest.xml") }?.takeIf { it.exists() }
        val gradlewFile = File(rootDir, "gradlew").takeIf { it.exists() }
        val wrapperPropsFile = File(rootDir, "gradle/wrapper/gradle-wrapper.properties").takeIf { it.exists() }
        val wrapperJarFile = File(rootDir, "gradle/wrapper/gradle-wrapper.jar").takeIf { it.exists() }
        val versionCatalogFile = File(rootDir, "gradle/libs.versions.toml").takeIf { it.exists() }

        if (settingsFile == null) {
            errors.add("settings.gradle या settings.gradle.kts नहीं मिली।")
        }
        if (rootBuildFile == null && appBuildFile == null) {
            errors.add("build.gradle(.kts) फाइल नहीं मिली — यह वैध Gradle प्रोजेक्ट नहीं लगता।")
        }
        if (appBuildFile == null) {
            errors.add("Android application module (app/build.gradle.kts) नहीं मिला।")
        }
        if (manifestFile == null) {
            errors.add("src/main/AndroidManifest.xml नहीं मिला।")
        }

        val settingsContent = settingsFile?.safeReadText().orEmpty()
        val rootBuildContent = rootBuildFile?.safeReadText().orEmpty()
        val appBuildContent = appBuildFile?.safeReadText().orEmpty()
        val wrapperPropsContent = wrapperPropsFile?.safeReadText().orEmpty()
        val tomlContent = versionCatalogFile?.safeReadText().orEmpty()

        val projectName = extractRegex(settingsContent, """rootProject\.name\s*=\s*["']([^"']+)["']""")
            ?: rootDir.name
        val applicationId = extractRegex(appBuildContent, """applicationId\s*(?:=)?\s*["']([^"']+)["']""")
        val namespaceName = extractRegex(appBuildContent, """namespace\s*(?:=)?\s*["']([^"']+)["']""")
        val compileSdk = extractRegex(appBuildContent, """compileSdk(?:Version)?\s*(?:=|\s)?\s*(?:release\()?(\d+)""")
        val minSdk = extractRegex(appBuildContent, """minSdk(?:Version)?\s*(?:=|\s)\s*(\d+)""")
        val targetSdk = extractRegex(appBuildContent, """targetSdk(?:Version)?\s*(?:=|\s)\s*(\d+)""")

        val agpVersion = extractRegex(tomlContent, """agp\s*=\s*["']([^"']+)["']""")
            ?: extractRegex(rootBuildContent, """com\.android\.application["']?\s*(?:version\s*["']|:)([^"'\s)]+)""")
            ?: extractRegex(rootBuildContent, """com\.android\.tools\.build:gradle:([^"'\s]+)""")
        val kotlinVersion = extractRegex(tomlContent, """kotlin\s*=\s*["']([^"']+)["']""")
            ?: extractRegex(rootBuildContent, """org\.jetbrains\.kotlin\.android["']?\s*version\s*["']([^"']+)["']""")

        val distUrl = extractRegex(wrapperPropsContent, """distributionUrl\s*=\s*(.+)""")
            ?.replace("\\:", ":")
            ?.trim()
        val wrapperVersion = distUrl?.let { extractRegex(it, """gradle-([0-9]+\.[0-9]+(?:\.[0-9]+)?)-""") }

        if (gradlewFile == null || wrapperPropsFile == null) {
            warnings.add(
                SecurityWarning(
                    filePath = "gradle/wrapper/",
                    severity = "MEDIUM",
                    title = "Gradle Wrapper अधूरा है",
                    detail = "gradlew या gradle-wrapper.properties नहीं मिली। Termux में सिस्टम-इंस्टॉल्ड Gradle का उपयोग करना होगा।"
                )
            )
        } else if (wrapperJarFile == null) {
            warnings.add(
                SecurityWarning(
                    filePath = "gradle/wrapper/gradle-wrapper.jar",
                    severity = "MEDIUM",
                    title = "gradle-wrapper.jar अनुपस्थित है",
                    detail = "Wrapper से build करने के लिए gradle-wrapper.jar आवश्यक है, अन्यथा local Gradle binary उपयोग करें।"
                )
            )
        }

        if (distUrl != null && distUrl.startsWith("http://")) {
            warnings.add(
                SecurityWarning(
                    filePath = "gradle/wrapper/gradle-wrapper.properties",
                    severity = "HIGH",
                    title = "असुरक्षित HTTP Gradle URL",
                    detail = "distributionUrl में HTTPS के बजाय HTTP है। Offline build में local Gradle distribution उपयोग करें।"
                )
            )
        }

        val usesCompose = appBuildContent.contains("compose = true") ||
            appBuildContent.contains("compose true") ||
            appBuildContent.contains("plugin.compose")
        val usesKsp = appBuildContent.contains("ksp") || rootBuildContent.contains("ksp")
        val flavors = extractFlavors(appBuildContent)
        val depsCount = countDependencies(appBuildContent, tomlContent)

        // Scan scripts & Gradle files for untrusted code execution / network downloads
        scanForRisks(rootDir, warnings)

        val offlineSummary = evaluateOfflineCache(depsCount, distUrl, offlineCachePath)
        val isValid = errors.isEmpty()

        return ProjectInspectionResult(
            isValidAndroidGradleProject = isValid,
            projectName = projectName,
            detectedRootPath = rootDir.absolutePath,
            applicationId = applicationId,
            namespaceName = namespaceName,
            minSdk = minSdk,
            targetSdk = targetSdk,
            compileSdk = compileSdk,
            agpVersion = agpVersion,
            kotlinVersion = kotlinVersion,
            hasGradleWrapper = gradlewFile != null && wrapperPropsFile != null,
            hasWrapperJar = wrapperJarFile != null,
            gradleWrapperVersion = wrapperVersion,
            gradleDistributionUrl = distUrl,
            usesCompose = usesCompose,
            usesKsp = usesKsp,
            hasManifest = manifestFile != null,
            flavors = flavors,
            dependenciesCount = depsCount,
            offlineCacheSummary = offlineSummary,
            validationErrors = errors,
            securityWarnings = warnings
        )
    }

    private fun evaluateOfflineCache(
        depsCount: Int,
        distUrl: String?,
        offlineCachePath: String?
    ): String {
        if (offlineCachePath.isNullOrBlank()) {
            return "$depsCount dependencies मिलीं। Offline build से पहले Settings में local Gradle cache (.gradle) पाथ सेट करें।"
        }
        val cacheDir = File(offlineCachePath)
        val note = if (distUrl != null) "Wrapper URL: ${distUrl.substringAfterLast('/')}" else "No wrapper URL"
        return if (cacheDir.exists() && cacheDir.canRead()) {
            val hasModules = File(cacheDir, "caches").exists() || cacheDir.list()?.isNotEmpty() == true
            if (hasModules) {
                "$depsCount dependencies • Local cache उपलब्ध ($note)।"
            } else {
                "$depsCount dependencies • Local cache खाली है! पहले आवश्यक Maven/Gradle artifacts cache करें।"
            }
        } else {
            "$depsCount dependencies • Sandbox सीमा: Android ऐप Termux के निजी पाथ को सीधे पढ़ नहीं सकता; build शुरू करने पर Termux engine स्वयं cache जाँचेगा ($note)।"
        }
    }

    private fun scanForRisks(rootDir: File, warnings: MutableList<SecurityWarning>) {
        val scanExtensions = setOf("gradle", "kts", "sh", "properties")
        var scanned = 0
        rootDir.walkTopDown()
            .maxDepth(4)
            .filter { file ->
                file.isFile && (file.extension.lowercase() in scanExtensions || file.name == "gradlew")
            }
            .forEach { file ->
                if (scanned >= 60 || warnings.size >= 20) return@forEach
                scanned++
                val content = file.safeReadText(limitBytes = 128 * 1024)
                val relPath = file.relativeTo(rootDir).path

                if (content.contains("Runtime.getRuntime") || content.contains("ProcessBuilder")) {
                    warnings.add(
                        SecurityWarning(
                            filePath = relPath,
                            severity = "HIGH",
                            title = "बाहरी प्रोसेस निष्पादन मिला",
                            detail = "इस फाइल में Runtime.getRuntime/ProcessBuilder कॉल है जो build के दौरान shell कमांड चला सकता है।"
                        )
                    )
                }
                if (Regex("""\b(exec\s*\{|commandLine\s*\()""").containsMatchIn(content) && file.name != "gradlew") {
                    warnings.add(
                        SecurityWarning(
                            filePath = relPath,
                            severity = "MEDIUM",
                            title = "कस्टम Gradle Exec टास्क",
                            detail = "Build के समय कस्टम script/command चल सकता है। स्रोत कोड जाँचने के बाद ही अनुमति दें।"
                        )
                    )
                }
                if (Regex("""\b(curl|wget)\s+https?://""").containsMatchIn(content) && file.name != "gradlew") {
                    warnings.add(
                        SecurityWarning(
                            filePath = relPath,
                            severity = "HIGH",
                            title = "नेटवर्क डाउनलोड कमांड (curl/wget)",
                            detail = "स्क्रिप्ट इंटरनेट से बाहरी फाइल डाउनलोड कर सकती है; Offline build में इसे ब्लॉक रखें।"
                        )
                    )
                }
                if (Regex("""http://(?!schemas\.android\.com|www\.w3\.org)""").containsMatchIn(content) &&
                    file.extension.lowercase() in setOf("gradle", "kts")
                ) {
                    warnings.add(
                        SecurityWarning(
                            filePath = relPath,
                            severity = "MEDIUM",
                            title = "असुरक्षित HTTP Maven/Repo URL",
                            detail = "Gradle फाइल में असुरक्षित http:// रिपॉज़िटरी लिंक मिला।"
                        )
                    )
                }
                if (content.contains("rm -rf /") || content.contains("chmod 777")) {
                    warnings.add(
                        SecurityWarning(
                            filePath = relPath,
                            severity = "HIGH",
                            title = "खतरनाक shell कमांड मिला",
                            detail = "rm -rf / या chmod 777 जैसे असुरक्षित कमांड पाए गए।"
                        )
                    )
                }
                if (Regex("""(storePassword|keyPassword)\s*=\s*["'][^"']{3,}["']""").containsMatchIn(content)) {
                    warnings.add(
                        SecurityWarning(
                            filePath = relPath,
                            severity = "INFO",
                            title = "Hardcoded Signing Password संकेत",
                            detail = "Build फाइल में signing password लिखा हो सकता है; सुरक्षित Release build के लिए runtime input उपयोग करें।"
                        )
                    )
                }
            }
    }

    private fun extractFlavors(appBuildContent: String): List<String> {
        val blockMatch = Regex("""productFlavors\s*\{([\s\S]{0,1200}?)\}""").find(appBuildContent)
            ?: return emptyList()
        val block = blockMatch.groupValues[1]
        val matches = Regex("""(?:create\(\s*["']([a-zA-Z0-9_]+)["']\s*\)|([a-zA-Z0-9_]+)\s*\{)""")
            .findAll(block)
        val ignored = setOf("dimension", "productFlavors", "flavorDimensions", "buildConfigField", "manifestPlaceholders")
        return matches.mapNotNull { m ->
            (m.groupValues[1].ifBlank { m.groupValues[2] }).takeIf { it.isNotBlank() && it !in ignored }
        }.distinct().take(10).toList()
    }

    private fun countDependencies(appBuildContent: String, tomlContent: String): Int {
        val gradleDeps = Regex("""\b(implementation|api|ksp|kapt|compileOnly|runtimeOnly)\s*\(""").findAll(appBuildContent).count()
        val tomlLibs = Regex("""(?m)^[a-zA-Z0-9_-]+\s*=\s*\{[^}]*group\s*=""").findAll(tomlContent).count()
        return maxOf(gradleDeps, tomlLibs)
    }

    private fun findAppModuleDir(rootDir: File): File? {
        val directApp = File(rootDir, "app")
        if (directApp.isDirectory && firstExisting(directApp, "build.gradle.kts", "build.gradle") != null) {
            return directApp
        }
        return rootDir.listFiles()
            ?.firstOrNull { child ->
                child.isDirectory &&
                    !child.name.startsWith(".") &&
                    firstExisting(child, "build.gradle.kts", "build.gradle") != null &&
                    File(child, "src/main/AndroidManifest.xml").exists()
            }
    }

    private fun firstExisting(dir: File, vararg names: String): File? {
        return names.map { File(dir, it) }.firstOrNull { it.exists() && it.isFile }
    }

    private fun File.safeReadText(limitBytes: Int = 256 * 1024): String {
        return try {
            val bytes = inputStream().use { input ->
                val buf = ByteArray(minOf(length().toInt().coerceAtLeast(1), limitBytes))
                val read = input.read(buf)
                if (read > 0) buf.copyOf(read) else ByteArray(0)
            }
            String(bytes, Charsets.UTF_8)
        } catch (_: Exception) {
            ""
        }
    }

    private fun extractRegex(text: String, pattern: String): String? {
        return Regex(pattern).find(text)?.groupValues?.getOrNull(1)?.trim()
    }
}
