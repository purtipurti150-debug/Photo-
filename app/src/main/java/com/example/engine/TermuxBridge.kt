package com.example.engine

import android.content.Context
import android.content.Intent
import android.app.PendingIntent
import android.os.Build
import com.example.data.local.BuildTypeOption
import com.example.data.local.BuilderPreferences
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
        const val EXTRA_STDIN = "com.termux.RUN_COMMAND_STDIN"
        const val EXTRA_PENDING_INTENT = "com.termux.RUN_COMMAND_PENDING_INTENT"
        const val EXTRA_RESULT_DIRECTORY = "com.termux.RUN_COMMAND_RESULT_DIRECTORY"
        const val EXTRA_RESULT_FILES_SUFFIX = "com.termux.RUN_COMMAND_RESULT_FILES_SUFFIX"
        const val EXTRA_RESULT_BUNDLE = "result"
        const val RESULT_STDOUT = "stdout"
        const val RESULT_STDERR = "stderr"
        const val RESULT_EXIT_CODE = "exitCode"
        const val RESULT_ERROR = "err"
        const val RESULT_ERROR_MESSAGE = "errmsg"
        const val RESULT_STDOUT_LENGTH = "stdout_original_length"
        const val RESULT_STDERR_LENGTH = "stderr_original_length"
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

            echo "[1/4] Termux external command अनुमति की जाँच करें:"
            echo "  Termux खोलें > ~/.termux/termux.properties में allow-external-apps=true सेट करें"
            echo "  फिर Termux में termux-reload-settings चलाएं। यह script आपकी config नहीं बदलेगी।"
            echo "  Package install या बड़ा download जानबूझकर स्वचालित नहीं है।"

            echo "[2/4] Android SDK एवं Offline Cache फोल्डर तैयार करना..."
            mkdir -p "$sdkPath/cmdline-tools" "$gradleHome" "$m2Path"

            echo "[3/4] Environment Variables (~/.bashrc) कॉन्फ़िगर करना..."
            cat <<'EOF' >> "${'$'}HOME/.bashrc"
            export JAVA_HOME=/data/data/com.termux/files/usr/lib/jvm/java-17-openjdk
            export ANDROID_HOME=$sdkPath
            export ANDROID_SDK_ROOT=$sdkPath
            export GRADLE_USER_HOME=$gradleHome
            export PATH="${'$'}JAVA_HOME/bin:${'$'}ANDROID_HOME/cmdline-tools/latest/bin:${'$'}ANDROID_HOME/platform-tools:${'$'}PATH"
            EOF

            echo "[4/4] महत्वपूर्ण निर्देश:"
            echo "  1. Google की आधिकारिक commandlinetools-linux ZIP डाउनलोड कर $sdkPath/cmdline-tools/latest में रखें।"
            echo "  2. आपके प्रोजेक्ट के compileSdk के समान platforms;android-N और matching build-tools रखें।"
            echo "  3. ARM64 डिवाइस पर AGP के लिए Termux के aapt2 (/data/data/com.termux/files/usr/bin/aapt2) का उपयोग करें।"
            echo "  4. प्रोजेक्ट को एक बार online चलाकर dependencies को $gradleHome में cache करें, फिर offline builds चलाएं।"
            echo "  5. Shared project folder पढ़ने के लिए Termux में termux-setup-storage चलाएं।"
            echo "  6. Termux में termux-reload-settings चलाएं या Termux को दोबारा खोलें।"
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
            args.add("-Dorg.gradle.jvmargs=-Xmx${prefs.maxHeapMb.coerceIn(768, 2048)}m")
        } else {
            args.add("-Dorg.gradle.jvmargs=-Xmx${prefs.maxHeapMb.coerceIn(1024, 3072)}m")
        }
        args.add("-Pandroid.aapt2FromMavenOverride=/data/data/com.termux/files/usr/bin/aapt2")
        args.add("--stacktrace")
        return "gradle ${args.joinToString(" ")}"
    }

    fun generateBuildScript(
        jobId: Long,
        projectDirPath: String,
        compileSdk: String?,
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
        val dependencyPreflight = if (offlineMode) {
            """
            [ -d "${'$'}GRADLE_USER_HOME/caches/modules-2/files-2.1" ] && [ -n "${'$'}(find "${'$'}GRADLE_USER_HOME/caches/modules-2/files-2.1" -mindepth 1 -maxdepth 1 -type d -print -quit)" ] || fail "Local Gradle dependency cache खाली है; offline build से पहले cache तैयार करें"
            if ! gradle --offline --no-daemon --max-workers=1 dependencies >/dev/null; then
              fail "Offline dependencies उपलब्ध नहीं हैं या Gradle project configuration विफल है"
            fi
            """.trimIndent()
        } else {
            """
            if ! gradle --no-daemon --max-workers=1 dependencies >/dev/null; then
              fail "Gradle dependencies resolve नहीं हो सकीं"
            fi
            """.trimIndent()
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
            COMPILE_SDK=${shellQuote(compileSdk.orEmpty())}
            fail() {
              echo "VJ_BUILD_ERROR: $1" >&2
              exit "${'$'}{2:-1}"
            }

            [ -d "${'$'}PROJECT_DIR" ] || fail "staged project folder नहीं मिला"
            cd "${'$'}PROJECT_DIR"
            [ -x "${'$'}JAVA_HOME/bin/java" ] || fail "JDK 17 नहीं मिला: ${'$'}JAVA_HOME"
            [ -d "${'$'}ANDROID_HOME" ] || fail "Android SDK path उपलब्ध नहीं: ${'$'}ANDROID_HOME"
            [ -d "${'$'}ANDROID_HOME/platforms/android-${'$'}COMPILE_SDK" ] || fail "SDK platform android-${'$'}COMPILE_SDK उपलब्ध नहीं; offline mode में SDK डाउनलोड नहीं होगा"
            [ -d "${'$'}ANDROID_HOME/build-tools" ] && [ -n "${'$'}(find "${'$'}ANDROID_HOME/build-tools" -mindepth 1 -maxdepth 1 -type d -print -quit)" ] || fail "Android SDK Build Tools उपलब्ध नहीं"
            command -v gradle >/dev/null 2>&1 || fail "Termux में Gradle इंस्टॉल नहीं है"
            command -v unzip >/dev/null 2>&1 || fail "Termux में unzip इंस्टॉल नहीं है"
            command -v aapt2 >/dev/null 2>&1 || fail "Termux में aapt2 उपलब्ध नहीं; offline mode में इसे डाउनलोड नहीं किया जाएगा"

            echo "VJ_BUILD_STAGE: offline dependency and SDK preflight"
            $dependencyPreflight

            echo "VJ_BUILD_STAGE: Gradle $task"
            if ! $gradleCmd; then
              fail "Gradle task विफल हुआ"
            fi

            APK_PATH=$(find "${'$'}PROJECT_DIR" -type f -path "*/build/outputs/apk/*" -name "*.apk" -print -quit)
            [ -n "${'$'}APK_PATH" ] || fail "Gradle पूरा हुआ लेकिन APK file नहीं मिली"
            [ -s "${'$'}APK_PATH" ] || fail "बनी हुई APK खाली है"
            unzip -t "${'$'}APK_PATH" >/dev/null || fail "APK ZIP integrity जाँच विफल"
            unzip -Z1 "${'$'}APK_PATH" | grep -Fx "AndroidManifest.xml" >/dev/null || fail "APK में AndroidManifest.xml नहीं मिली"
            echo "VJ_APK_PATH=${'$'}APK_PATH"
            echo "VJ_APK_SIZE=$(wc -c < "${'$'}APK_PATH" | tr -d ' ')"
            echo "VJ_BUILD_STATUS=SUCCEEDED"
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
        prefs: BuilderPreferences,
        buildType: BuildTypeOption,
        flavor: String,
        offlineMode: Boolean,
        lowRamProfile: Boolean,
        signing: SigningInput?,
        stagedProjectPath: String,
        compileSdk: String?,
        resultPendingIntent: PendingIntent
    ): TermuxDispatchResult {
        val cmdLine = buildGradleCommandLine(prefs, buildType, flavor, offlineMode, lowRamProfile)
        val scriptContent = generateBuildScript(
            jobId = jobId,
            projectDirPath = stagedProjectPath,
            compileSdk = compileSdk,
            prefs = prefs,
            buildType = buildType,
            flavor = flavor,
            offlineMode = offlineMode,
            lowRamProfile = lowRamProfile,
            signing = signing
        )

        val intent = createRunCommandIntent(
            script = scriptContent,
            workingDirectory = stagedProjectPath,
            resultDirectory = File(stagedProjectPath).parent ?: stagedProjectPath,
            resultFilesSuffix = "_$jobId",
            resultPendingIntent = resultPendingIntent
        )
        return try {
            context.startService(intent)
            TermuxDispatchResult(
                dispatched = true,
                commandPreview = cmdLine,
                scriptPath = null,
                message = "Termux में build execute हो रहा है; वास्तविक exit code और APK verification का इंतज़ार है।"
            )
        } catch (se: SecurityException) {
            TermuxDispatchResult(
                dispatched = false,
                commandPreview = cmdLine,
                scriptPath = null,
                message = "Termux RUN_COMMAND अनुमति या allow-external-apps=true सेटिंग उपलब्ध नहीं है। Setup निर्देश खोलें।"
            )
        } catch (e: Exception) {
            TermuxDispatchResult(
                dispatched = false,
                commandPreview = cmdLine,
                scriptPath = null,
                message = "Termux command शुरू नहीं हुआ (${e.javaClass.simpleName}): ${e.message ?: "अनुमति और Termux setup जाँचें"}"
            )
        }
    }

    internal fun createRunCommandIntent(
        script: String,
        workingDirectory: String,
        resultDirectory: String,
        resultFilesSuffix: String,
        resultPendingIntent: PendingIntent
    ): Intent = Intent(ACTION_RUN_COMMAND).apply {
        setClassName(TERMUX_PACKAGE, TERMUX_SERVICE_CLASS)
        putExtra(EXTRA_COMMAND_PATH, "/data/data/com.termux/files/usr/bin/bash")
        putExtra(EXTRA_ARGUMENTS, arrayOf("-s"))
        putExtra(EXTRA_STDIN, script)
        putExtra(EXTRA_WORKDIR, workingDirectory)
        putExtra(EXTRA_BACKGROUND, true)
        putExtra(EXTRA_PENDING_INTENT, resultPendingIntent)
        putExtra(EXTRA_RESULT_DIRECTORY, resultDirectory)
        putExtra(EXTRA_RESULT_FILES_SUFFIX, resultFilesSuffix)
    }

    fun createSetupCheckPendingIntent(context: Context, requestCode: Int): PendingIntent {
        val callback = Intent(context, TermuxResultReceiver::class.java).apply {
            action = TermuxResultReceiver.ACTION_SETUP_CHECK
            data = android.net.Uri.parse("vijender://termux-setup/$requestCode")
        }

        return PendingIntent.getBroadcast(
            context,
            requestCode,
            callback,
            PendingIntent.FLAG_ONE_SHOT or (
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
            )
        )
    }

    fun createBuildResultPendingIntent(context: Context, jobId: Long): PendingIntent {
        val callback = Intent(context, TermuxResultReceiver::class.java).apply {
            action = TermuxResultReceiver.ACTION_BUILD_RESULT
            data = android.net.Uri.parse("vijender://build-result/$jobId")
            putExtra(TermuxResultReceiver.EXTRA_JOB_ID, jobId)
        }
        return PendingIntent.getBroadcast(
            context,
            jobId.toInt(),
            callback,
            PendingIntent.FLAG_ONE_SHOT or (
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
            )
        )
    }

    fun dispatchSetupCheck(pendingIntent: PendingIntent): TermuxDispatchResult {
        val command = "if grep -Eq '^[[:space:]]*allow-external-apps[[:space:]]*=[[:space:]]*true[[:space:]]*$' \"\$HOME/.termux/termux.properties\" 2>/dev/null; then echo VJ_ALLOW_EXTERNAL_APPS=true; else echo VJ_ALLOW_EXTERNAL_APPS=false; exit 1; fi"
        val intent = Intent(ACTION_RUN_COMMAND).apply {
            setClassName(TERMUX_PACKAGE, TERMUX_SERVICE_CLASS)
            putExtra(EXTRA_COMMAND_PATH, "/data/data/com.termux/files/usr/bin/bash")
            putExtra(EXTRA_ARGUMENTS, arrayOf("-lc", command))
            putExtra(EXTRA_WORKDIR, "/data/data/com.termux/files/home")
            putExtra(EXTRA_BACKGROUND, true)
            putExtra(EXTRA_PENDING_INTENT, pendingIntent)
        }
        return try {
            context.startService(intent)
            TermuxDispatchResult(true, "Termux external-app setup check", null, "Termux setup जाँची जा रही है।")
        } catch (e: Exception) {
            TermuxDispatchResult(
                false,
                "Termux external-app setup check",
                null,
                "Termux command नहीं चला। ~/.termux/termux.properties में allow-external-apps=true सेट करें, फिर Termux reload करें। (${e.message ?: e.javaClass.simpleName})"
            )
        }
    }

    internal fun sanitizeShellPath(input: String): String {
        return input.replace(Regex("[;&|`\$<>\\r\\n]"), "").trim()
    }

    internal fun shellQuote(value: String): String {
        return "'" + value.replace("'", "'\"'\"'") + "'"
    }
}
