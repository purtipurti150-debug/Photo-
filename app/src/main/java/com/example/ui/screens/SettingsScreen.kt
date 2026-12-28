package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.BuilderPreferences
import com.example.ui.components.ForgeSectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.state.BuilderUiState
import com.example.ui.theme.MonoFontFamily

@Composable
fun SettingsScreen(
    state: BuilderUiState,
    onSavePreferences: ((BuilderPreferences) -> BuilderPreferences) -> Unit,
    onOpenSetupGuide: () -> Unit,
    onCopySetupScript: () -> Unit,
    onExportSetupScript: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onRequestTermuxPermission: () -> Unit,
    onChooseSharedWorkspace: () -> Unit,
    onCheckTermuxSetup: () -> Unit
) {
    val prefs = state.preferences
    val metrics = state.transient.deviceMetrics

    var termuxHome by remember(prefs.termuxHomePath) { mutableStateOf(prefs.termuxHomePath) }
    var javaHome by remember(prefs.javaHomePath) { mutableStateOf(prefs.javaHomePath) }
    var sdkPath by remember(prefs.androidSdkPath) { mutableStateOf(prefs.androidSdkPath) }
    var gradleHome by remember(prefs.gradleHomePath) { mutableStateOf(prefs.gradleHomePath) }
    var m2Path by remember(prefs.localMavenRepoPath) { mutableStateOf(prefs.localMavenRepoPath) }
    var minSpaceMb by remember(prefs.minFreeSpaceMb) { mutableFloatStateOf(prefs.minFreeSpaceMb.toFloat()) }
    var maxHeapMb by remember(prefs.maxHeapMb) { mutableFloatStateOf(prefs.maxHeapMb.toFloat()) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("settings_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            ForgeSectionHeader(
                title = "सेटिंग्स & Termux इंजन",
                subtitle = "लोकल पाथ, मेमोरी सीमा, अनुमतियाँ और थीम"
            )
        }

        // Theme selector
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("ऐप थीम", style = MaterialTheme.typography.titleSmall)
                    val modes = listOf("dark" to "Dark", "light" to "Light", "system" to "System")
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        modes.forEachIndexed { idx, (key, label) ->
                            SegmentedButton(
                                selected = prefs.themeMode == key,
                                onClick = { onSavePreferences { it.copy(themeMode = key) } },
                                shape = SegmentedButtonDefaults.itemShape(idx, modes.size)
                            ) {
                                Text(label)
                            }
                        }
                    }
                }
            }
        }

        // Permissions Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Security, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                        Text("अनुमतियाँ (No Root / No Broad Storage)", style = MaterialTheme.typography.titleSmall)
                    }
                    PermissionRow(
                        label = "Termux RUN_COMMAND",
                        granted = metrics?.runCommandPermissionGranted == true,
                        onRequest = onRequestTermuxPermission
                    )
                    Text(
                        text = when (prefs.termuxExternalAppsStatus) {
                            "allowed" -> "Termux allow-external-apps: सक्षम"
                            "blocked" -> "Termux allow-external-apps: बंद / जाँच नहीं हो सकी"
                            "checking" -> "Termux configuration जाँची जा रही है..."
                            else -> "Termux allow-external-apps configuration अभी जाँची नहीं गई।"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (prefs.termuxExternalAppsStatus == "allowed") {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                    OutlinedButton(onClick = onCheckTermuxSetup, modifier = Modifier.fillMaxWidth()) {
                        Text("Termux Setup Checker चलाएं")
                    }
                    if (prefs.termuxExternalAppsStatus != "allowed") {
                        Text(
                            text = "Termux खोलकर ~/.termux/termux.properties में allow-external-apps=true जोड़ें, फिर termux-reload-settings चलाएं। यह ऐप Termux की अनुमति अपने-आप चालू नहीं करेगा।",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.tertiary
                        )
                    }
                    PermissionRow(
                        label = "Build Progress Notifications",
                        granted = metrics?.notificationPermissionGranted == true,
                        onRequest = onRequestNotificationPermission
                    )
                    Text(
                        text = "यह ऐप SAF का उपयोग करता है — किसी भी broad storage या root अनुमति की आवश्यकता नहीं है।",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Termux Paths configuration
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Terminal, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Termux Build Engine पाथ्स", style = MaterialTheme.typography.titleSmall)
                    }
                    OutlinedTextField(
                        value = termuxHome,
                        onValueChange = { termuxHome = it },
                        label = { Text("TERMUX_HOME") },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = javaHome,
                        onValueChange = { javaHome = it },
                        label = { Text("JAVA_HOME (JDK 17)") },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = sdkPath,
                        onValueChange = { sdkPath = it },
                        label = { Text("ANDROID_HOME / SDK पाथ") },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = gradleHome,
                        onValueChange = { gradleHome = it },
                        label = { Text("GRADLE_USER_HOME (Offline Cache)") },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = m2Path,
                        onValueChange = { m2Path = it },
                        label = { Text("Local Maven Repo पाथ") },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedButton(
                        onClick = onChooseSharedWorkspace,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Termux shared build folder चुनें")
                    }
                    Text(
                        text = prefs.sharedWorkspaceUri.ifBlank {
                            "अभी folder नहीं चुना। Internal shared storage चुनें; Termux में termux-setup-storage चलाकर storage access दें।"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Text("न्यूनतम खाली स्टोरेज सीमा: ${minSpaceMb.toInt()} MB", style = MaterialTheme.typography.bodySmall)
                    Slider(
                        value = minSpaceMb,
                        onValueChange = { minSpaceMb = it },
                        valueRange = 512f..4096f,
                        steps = 6
                    )

                    Text("Gradle Max Heap (-Xmx): ${maxHeapMb.toInt()} MB (4 GB RAM के लिए ≤1536m)", style = MaterialTheme.typography.bodySmall)
                    Slider(
                        value = maxHeapMb,
                        onValueChange = { maxHeapMb = it },
                        valueRange = 768f..2048f,
                        steps = 4
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("सफल Build पर Temp ऑटो-साफ करें", style = MaterialTheme.typography.bodyMedium)
                            Text("मूल ZIP व APK सुरक्षित रहते हैं", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(
                            checked = prefs.autoCleanTempOnSuccess,
                            onCheckedChange = { enabled ->
                                onSavePreferences { it.copy(autoCleanTempOnSuccess = enabled) }
                            }
                        )
                    }

                    Button(
                        onClick = {
                            onSavePreferences {
                                it.copy(
                                    termuxHomePath = termuxHome.trim(),
                                    javaHomePath = javaHome.trim(),
                                    androidSdkPath = sdkPath.trim(),
                                    gradleHomePath = gradleHome.trim(),
                                    localMavenRepoPath = m2Path.trim(),
                                    minFreeSpaceMb = minSpaceMb.toInt(),
                                    maxHeapMb = maxHeapMb.toInt(),
                                    termuxEngineConfigured = true
                                )
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("settings_save_button"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("इंजन सेटिंग्स सेव & तैयार चिह्नित करें")
                    }
                }
            }
        }

        // Setup script actions
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Setup Script & गाइड", style = MaterialTheme.typography.titleSmall)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(onClick = onCopySetupScript, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("कॉपी करें")
                        }
                        OutlinedButton(onClick = onExportSetupScript, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Export .sh")
                        }
                    }
                    OutlinedButton(onClick = onOpenSetupGuide, modifier = Modifier.fillMaxWidth()) {
                        Text("First-Time Setup गाइड दोबारा खोलें")
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionRow(
    label: String,
    granted: Boolean,
    onRequest: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        if (granted) {
            StatusPill(
                text = "अनुमत",
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                icon = Icons.Rounded.CheckCircle
            )
        } else {
            OutlinedButton(onClick = onRequest) {
                Text("अनुमति दें")
            }
        }
    }
}
