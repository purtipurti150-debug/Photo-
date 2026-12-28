package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.BuildTypeOption
import com.example.data.local.BuilderPreferences
import com.example.engine.StorageCleaner
import com.example.engine.TermuxBridge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `app name is properly configured`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Vijender APK Builder", appName)
    }

    @Test
    fun `storage cleaner removes only temp files and preserves zips and apks`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cleaner = StorageCleaner(context)

        val tempFile = File(cleaner.tempBuildsDir.apply { mkdirs() }, "tmp_proj/build.tmp").apply {
            parentFile?.mkdirs()
            writeText("temp data")
        }
        val scriptFile = File(cleaner.buildScriptsDir.apply { mkdirs() }, "vijender_build_1.sh").apply {
            writeText("echo hi")
        }
        val protectedZip = File(cleaner.protectedZipsDir.apply { mkdirs() }, "original.zip").apply {
            writeText("zip backup")
        }
        val protectedApk = File(cleaner.protectedApksDir.apply { mkdirs() }, "release.apk").apply {
            writeText("signed apk")
        }

        val report = cleaner.cleanTemporaryFilesOnly()

        assertFalse("Temp build file must be deleted", tempFile.exists())
        assertFalse("Generated build script must be deleted", scriptFile.exists())
        assertTrue("Original ZIP backup MUST be preserved", protectedZip.exists())
        assertTrue("User APK MUST be preserved", protectedApk.exists())
        assertTrue("Freed bytes should be > 0", report.freedBytes > 0)
        assertEquals(1, report.preservedApksCount)
        assertEquals(1, report.preservedZipsCount)
    }

    @Test
    fun `termux bridge generates offline low-ram gradle command and parses heartbeat`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val bridge = TermuxBridge(context)
        val prefs = BuilderPreferences(maxHeapMb = 1536, maxWorkers = 2)

        val cmd = bridge.buildGradleCommandLine(
            prefs = prefs,
            buildType = BuildTypeOption.DEBUG,
            flavor = "free",
            offlineMode = true,
            lowRamProfile = true
        )
        assertTrue(cmd.contains("assembleFreeDebug"))
        assertTrue(cmd.contains("--offline"))
        assertTrue(cmd.contains("--no-daemon"))
        assertTrue(cmd.contains("-Xmx1536m"))
        assertTrue(cmd.contains("--max-workers=2"))

        val heartbeat = bridge.parseHeartbeatJson(
            """{"jobId":7,"state":"SUCCEEDED","progress":100,"stage":"Build complete","outputApkPath":"/tmp/app.apk"}"""
        )
        assertNotNull(heartbeat)
        assertEquals(7L, heartbeat?.jobId)
        assertEquals("SUCCEEDED", heartbeat?.state)
        assertEquals(100, heartbeat?.progress)
        assertEquals("/tmp/app.apk", heartbeat?.outputApkPath)
    }
}
