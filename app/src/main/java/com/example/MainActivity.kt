package com.example

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.engine.EnvironmentMonitor
import com.example.ui.navigation.VijenderBuilderShell
import com.example.ui.state.BuilderViewModel
import com.example.ui.theme.VijenderApkBuilderTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val appContainer = (application as VijenderBuilderApp).container

        setContent {
            val viewModel: BuilderViewModel = viewModel(
                factory = BuilderViewModel.Factory(appContainer.repository)
            )
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            var pendingApkExportPath by remember { mutableStateOf<String?>(null) }

            val zipPickerLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument()
            ) { uri ->
                if (uri != null) {
                    viewModel.importZip(uri)
                }
            }

            val sharedWorkspacePicker = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocumentTree()
            ) { uri ->
                if (uri != null) {
                    try {
                        contentResolver.takePersistableUriPermission(
                            uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                        )
                        viewModel.updatePreferences { it.copy(sharedWorkspaceUri = uri.toString()) }
                        viewModel.showMessage("Termux shared build folder सेव हुआ।")
                    } catch (e: Exception) {
                        viewModel.showMessage("Folder permission सेव नहीं हुई: ${e.message ?: e.javaClass.simpleName}")
                    }
                }
            }

            val keystorePickerLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument()
            ) { uri ->
                if (uri != null) {
                    viewModel.setSigningKeystoreUri(uri.toString())
                    viewModel.showMessage("Keystore चयनित हो गया।")
                }
            }

            val exportApkLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.CreateDocument("application/vnd.android.package-archive")
            ) { targetUri ->
                val src = pendingApkExportPath
                pendingApkExportPath = null
                if (targetUri != null && !src.isNullOrBlank()) {
                    viewModel.exportApk(src, targetUri)
                }
            }

            val exportLogsLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.CreateDocument("text/plain")
            ) { targetUri ->
                if (targetUri != null) {
                    viewModel.exportLogs(targetUri)
                }
            }

            val exportSetupScriptLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.CreateDocument("text/x-sh")
            ) { targetUri ->
                if (targetUri != null) {
                    viewModel.exportSetupScript(targetUri)
                }
            }

            val exportBuildScriptLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.CreateDocument("text/x-sh")
            ) { targetUri ->
                if (targetUri != null) {
                    viewModel.exportCurrentBuildScript(targetUri)
                }
            }

            val notificationPermLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) { granted ->
                viewModel.forceRefreshStats()
                viewModel.showMessage(
                    if (granted) "Notification अनुमति मिल गई।"
                    else "Notification अनुमति अस्वीकृत (लॉग स्क्रीन में प्रगति दिखती रहेगी)।"
                )
            }

            val termuxPermLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) { granted ->
                viewModel.forceRefreshStats()
                viewModel.showMessage(
                    if (granted) "Termux RUN_COMMAND अनुमति मिल गई!"
                    else "Termux अनुमति अस्वीकृत या Termux इंस्टॉल नहीं है। Setup गाइड देखें।"
                )
            }

            VijenderApkBuilderTheme(themeMode = state.preferences.themeMode) {
                VijenderBuilderShell(
                    state = state,
                    viewModel = viewModel,
                    onImportZipClick = {
                        zipPickerLauncher.launch(arrayOf("application/zip", "application/x-zip-compressed", "*/*"))
                    },
                    onPickKeystoreClick = {
                        keystorePickerLauncher.launch(arrayOf("*/*"))
                    },
                    onExportApkClick = { apkPath ->
                        pendingApkExportPath = apkPath
                        exportApkLauncher.launch("vijender_build_output.apk")
                    },
                    onExportLogsClick = {
                        exportLogsLauncher.launch("vijender_build_logs.txt")
                    },
                    onExportSetupScriptClick = {
                        exportSetupScriptLauncher.launch("vijender_setup.sh")
                    },
                    onExportBuildScriptClick = {
                        exportBuildScriptLauncher.launch("vijender_build.sh")
                    },
                    onCopyText = { text, toastMsg ->
                        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("vijender_builder", text))
                        viewModel.showMessage(toastMsg)
                    },
                    onRequestNotificationPermission = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            viewModel.showMessage("इस Android संस्करण में Notification अनुमति स्वतः सक्रिय है।")
                        }
                    },
                    onRequestTermuxPermission = {
                        termuxPermLauncher.launch(EnvironmentMonitor.TERMUX_RUN_PERMISSION)
                    },
                    onChooseSharedWorkspace = {
                        sharedWorkspacePicker.launch(null)
                    }
                )
            }
        }
    }
}
