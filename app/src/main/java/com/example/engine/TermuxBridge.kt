package com.example.engine

import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.data.local.BuildTypeOption
import com.example.data.local.BuilderPreferences
import org.json.JSONObject
import java.io.File

data class SigningInput(
    val keystorePathOrUri: String,
    val alias: String,
    val storePassword: String,
    val keyPassword: String
)

data class TermuxDispatchResult(
    val dispatched: Boolean,
    val commandPreview: String,
    val scriptPath: String?,
    val message: String
)

data class TermuxStatusHeartbeat(
    val jobId: Long,
    val state: String, // RUNNING, SUCCEEDED, FAILED, CANCELLED
    val progress: Int,
    val stage: String,
    val outputApkPath: String?,
    val errorSummary: String?,
    val updatedAt: Long
)

class TermuxBridge(private val context: Context) {

    companion object {
        const val TERMUX_PACKAGE = "com.termux"
        const val TERMUX_SERVICE_CLASS = "com.termux.app.RunCommandService"
        const val ACTION_RUN_COMMAND = "com.termux.RUN_COMMAND"
        const val EXTRA_COMMAND_PATH = "com.termux.RUN_COMMAND_PATH"
        const val EXTRA_ARGUMENTS = "com.termux.RUN_COMMAND_ARGUMENTS"
        const val EXTRA_WORKDIR = "com.termux.RUN_COMMAND_WORKDIR"
        const val EXTRA_BACKGROUND = "com.termux.RUN_COMMAND_BACKGROUND"
        const val EXTRA_SESSION_ACTION = "com.termux.RUN_COMMAND_SESSION_ACTION"
    }

    /**
     * Generates an honest, user-executed Termux setup script.
     * The app NEVER silently downloads gigabytes of SDK/Gradle binaries.
     */
    fun generateSetupScript(prefs: BuilderPreferences): String {
        val sdkPath = sanitizeShellPath(prefs.androidSdkPath)
        val gradleHome = sanitizeShellPath(prefs.gradleHomePath)
        val m2Path = sanitizeShellPath(prefs.localMavenRepoPath)
        return """
            #!/data/data/com.termux/files/usr/bin/bash
            set -euo pipefail

            # =============================================================
            # VIJENDER APK BUILDER - Local Termux Build Engine Setup Script
            # इसे केवल अपनी सहमति से Termux के अंदर चलाएं (no root needed).
            # आवश्यक अनुमानित स्टोरेज: ~3.5 GB से 5 GB (JDK 17 + SDK + Cache)
            # =============================================================

            echo "[1/5] Termux packages अपडेट और JDK 17 + Gradle जाँच..."
            pkg update -y
            pkg install -y openjdk-17 gradle unzip wget aapt2 git

            echo "[2/5] ~/.termux/termux.properties में external apps अनुमति सक्षम करना..."
            mkdir -p "${'$'}HOME/.termux"
            if ! grep -q "allow-external-apps=true" "${'$'}HOME/.termux/termux.properties" 2>/dev/null; then
              echo "allow-external-apps=true" >> "${'$'}HOME/.termux/termux.properties"
            fi

            echo "[3/5] Android SDK एवं Offline Cache फोल्डर तैयार करना..."
            mkdir -p "$sdkPath/cmdline-tools" "$gradleHome" "$m2Path"

            echo "[4/5] Environment Variables (~/.bashrc) कॉन्फ़िगर करना..."
            cat <<'EOF' >> "${'$'}HOME/.bashrc"
            export JAVA_HOME=/data/data/com.termux/files/usr/lib/jvm/java-17-openjdk
            export ANDROID_HOME=$sdkPath
            export ANDROID_SDK_ROOT=$sdkPath
            export GRADLE_USER_HOME=$gradleHome
            export PATH="${'$'}JAVA_HOME/bin:${'$'}ANDROID_HOME/cmdline-tools/latest/bin:${'$'}ANDROID_HOME/platform-tools:${'$'}PATH"
            EOF

            echo "[5/5] महत्वपूर्ण निर्देश:"
            echo "  1. Google की आधिकारिक commandlinetools-linux ZIP डाउनलोड कर $sdkPath/cmdline-tools/latest में रखें।"
            echo "  2. sdkmanager से आवश्यक platforms;android-35 और build-tools;35.0.0 इंस्टॉल करें।"
            echo "  3. ARM64 डिवाइस पर AGP के लिए Termux के aapt2 (/data/data/com.termux/files/usr/bin/aapt2) का उपयोग करें।"
            echo "  4. प्रोजेक्ट को एक बार online चलाकर dependencies को $gradleHome में cache करें, फिर offline builds चलाएं।"
            echo "  5. Termux को बंद करके दोबारा खोलें ताकि allow-external-apps=true लागू हो।"
            echo "Setup गाइड पूर्ण!"
        """.trimIndent()
    }

    fun buildGradleTask(buildType: BuildTypeOption, flavor: String): String {
        val cleanFlavor = flavor.trim().replace(Regex("[^a-zA-Z0-9]"), "")
            .replaceFirstChar { it.uppercaseChar() }
        val typeCap = if (buildType == BuildTypeOption.RELEASE) "Release" else "Debug"
        return "assemble${cleanFlavor}${typeCap}"
    }

    fun buildGradleCommandLine(
        prefs: BuilderPreferences,
        buildType: BuildTypeOption,
        flavor: String,
        offlineMode: Boolean,
        lowRamProfile: Boolean
    ): String {
        val task = buildGradleTask(buildType, flavor)
        val args = mutableListOf(task)
        if (offlineMode) args.add("--offline")
        if (lowRamProfile) {
            args.add("--no-daemon")
            args.add("--max-workers=${prefs.maxWorkers.coerceIn(1, 2)}")
            args.add("-Dorg.gradle.jvmargs=-Xmx${prefs.maxHeapMb.coerceIn(768, 2048)}m -XX:MaxMetaspaceSize=512m -Dfile.encoding=UTF-8")
        } else {
            args.add("-Dorg.gradle.jvmargs=-Xmx${prefs.maxHeapMb.coerceIn(1024, 3072)}m -Dfile.encoding=UTF-8")
        }
        args.add("-Pandroid.aapt2FromMavenOverride=/data/data/com.termux/files/usr/bin/aapt2")
        args.add("--stacktrace")
        return "gradle ${args.joinToString(" ")}"
    }

    fun generateBuildScript(
        jobId: Long,
        projectDirPath: String,
        prefs: BuilderPreferences,
        buildType: BuildTypeOption,
        flavor: String,
        offlineMode: Boolean,
        lowRamProfile: Boolean,
        signing: SigningInput?
    ): String {
        val safeJavaHome = sanitizeShellPath(prefs.javaHomePath)
        val safeSdk = sanitizeShellPath(prefs.androidSdkPath)
        val safeGradleHome = sanitizeShellPath(prefs.gradleHomePath)
        val safeProject = sanitizeShellPath(projectDirPath)
        val task = buildGradleTask(buildType, flavor)
        val gradleCmd = buildGradleCommandLine(prefs, buildType, flavor, offlineMode, lowRamProfile)

        val signingBlock = if (buildType == BuildTypeOption.RELEASE && signing != null) {
            // Pass signing flags securely as temporary shell variables, never stored permanently.
            """
            # Release Signing (Provided at runtime — do NOT save passwords in scripts)
            # कृपया keystore पाथ एवं alias जाँच लें: ${sanitizeShellPath(signing.keystorePathOrUri)}
            SIGNING_ARGS="-Pandroid.injected.signing.store.file=${shellQuote(signing.keystorePathOrUri)} -Pandroid.injected.signing.key.alias=${shellQuote(signing.alias)}"
            """.trimIndent()
        } else {
            "SIGNING_ARGS=\"\""
        }

        return """
            #!/data/data/com.termux/files/usr/bin/bash
            set -euo pipefail

            export JAVA_HOME=${shellQuote(safeJavaHome)}
            export ANDROID_HOME=${shellQuote(safeSdk)}
            export ANDROID_SDK_ROOT=${shellQuote(safeSdk)}
            export GRADLE_USER_HOME=${shellQuote(safeGradleHome)}
            export PATH="${'$'}JAVA_HOME/bin:${'$'}PATH"

            PROJECT_DIR=${shellQuote(safeProject)}
            LOG_FILE="${'$'}HOME/vijender_build_${jobId}.log"
            STATUS_FILE="${'$'}HOME/vijender_status_${jobId}.json"

            write_status() {
              cat <<EOF > "${'$'}STATUS_FILE"
            {"jobId":$jobId,"state":"${'$'}1","progress":${'$'}2,"stage":"${'$'}3","outputApkPath":"${'$'}{4:-}","errorSummary":"${'$'}{5:-}","updatedAt":${'$'}(date +%s)000}
            EOF
            }

            if [ ! -d "${'$'}PROJECT_DIR" ]; then
              write_status "FAILED" 0 "Project folder नहीं मिला" "" "Project directory missing: ${'$'}PROJECT_DIR"
              exit 2
            fi

            cd "${'$'}PROJECT_DIR"
            write_status "RUNNING" 45 "Gradle $task चल रहा है..."

            $signingBlock

            if $gradleCmd ${'$'}SIGNING_ARGS 2>&1 | tee "${'$'}LOG_FILE"; then
              APK_PATH=$(find . -path "*/outputs/apk/*" -name "*.apk" | head -n 1 || true)
              write_status "SUCCEEDED" 100 "Build सफल रहा!" "${'$'}APK_PATH" ""
              echo "APK: ${'$'}APK_PATH"
            else
              write_status "FAILED" 100 "Gradle build विफल" "" "Log देखें: ${'$'}LOG_FILE"
              exit 1
            fi
        """.trimIndent()
    }

    fun writeScriptToAppFiles(jobId: Long, scriptContent: String): File {
        val dir = File(context.filesDir, "build_scripts").apply { mkdirs() }
        val file = File(dir, "vijender_build_${jobId}.sh")
        file.writeText(scriptContent, Charsets.UTF_8)
        return file
    }

    fun dispatchToTermux(
        jobId: Long,
        projectDirPath: String,
        prefs: BuilderPreferences,
        buildType: BuildTypeOption,
        flavor: String,
        offlineMode: Boolean,
        lowRamProfile: Boolean,
        signing: SigningInput?
    ): TermuxDispatchResult {
        val cmdLine = buildGradleCommandLine(prefs, buildType, flavor, offlineMode, lowRamProfile)
        val scriptContent = generateBuildScript(
            jobId = jobId,
            projectDirPath = projectDirPath,
            prefs = prefs,
            buildType = buildType,
            flavor = flavor,
            offlineMode = offlineMode,
            lowRamProfile = lowRamProfile,
            signing = signing
        )
        val scriptFile = writeScriptToAppFiles(jobId, scriptContent)

        val intent = Intent(ACTION_RUN_COMMAND).apply {
            setClassName(TERMUX_PACKAGE, TERMUX_SERVICE_CLASS)
            putExtra(EXTRA_COMMAND_PATH, "/data/data/com.termux/files/usr/bin/bash")
            putExtra(EXTRA_ARGUMENTS, arrayOf("-lc", "cd ${shellQuote(sanitizeShellPath(prefs.termuxHomePath))} && echo 'Vijender APK Builder job #$jobId ready' && echo 'Project: ${sanitizeShellPath(projectDirPath)}' && echo 'Run your exported script: bash ${shellQuote(scriptFile.name)}'"))
            putExtra(EXTRA_WORKDIR, sanitizeShellPath(prefs.termuxHomePath))
            putExtra(EXTRA_BACKGROUND, false)
            putExtra(EXTRA_SESSION_ACTION, "0")
        }

        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
            TermuxDispatchResult(
                dispatched = true,
                commandPreview = cmdLine,
                scriptPath = scriptFile.absolutePath,
                message = "Termux Build Engine को कमांड भेजी गई। Termux विंडो में प्रगति देखें।"
            )
        } catch (se: SecurityException) {
            TermuxDispatchResult(
                dispatched = false,
                commandPreview = cmdLine,
                scriptPath = scriptFile.absolutePath,
                message = "Termux RUN_COMMAND अनुमति अस्वीकृत या termux.properties में allow-external-apps=true सक्षम नहीं है। स्क्रिप्ट एक्सपोर्ट करके Termux में सीधे चलाएं।"
            )
        } catch (e: Exception) {
            TermuxDispatchResult(
                dispatched = false,
                commandPreview = cmdLine,
                scriptPath = scriptFile.absolutePath,
                message = "Termux लॉन्च नहीं हो सका (${e.javaClass.simpleName}): Android 15 background restriction के कारण स्क्रिप्ट कॉपी या एक्सपोर्ट कर Termux में चलाएं।"
            )
        }
    }

    fun parseHeartbeatJson(rawJson: String): TermuxStatusHeartbeat? {
        return try {
            val obj = JSONObject(rawJson)
            TermuxStatusHeartbeat(
                jobId = obj.getLong("jobId"),
                state = obj.optString("state", "RUNNING"),
                progress = obj.optInt("progress", 0).coerceIn(0, 100),
                stage = obj.optString("stage", ""),
                outputApkPath = obj.optString("outputApkPath").takeIf { it.isNotBlank() },
                errorSummary = obj.optString("errorSummary").takeIf { it.isNotBlank() },
                updatedAt = obj.optLong("updatedAt", System.currentTimeMillis())
            )
        } catch (_: Exception) {
            null
        }
    }

    internal fun sanitizeShellPath(input: String): String {
        return input.replace(Regex("[;&|`\$<>\\r\\n]"), "").trim()
    }

    internal fun shellQuote(value: String): String {
        return "'" + value.replace("'", "'\"'\"'") + "'"
    }
}
