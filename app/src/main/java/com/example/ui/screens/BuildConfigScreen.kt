package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.BuildTypeOption
import com.example.engine.SecurityWarning
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ForgeSectionHeader
import com.example.ui.state.BuilderUiState
import com.example.ui.theme.MonoFontFamily

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BuildConfigScreen(
    state: BuilderUiState,
    gradleCommandPreview: String,
    decodeWarnings: (String) -> List<SecurityWarning>,
    onImportZipClick: () -> Unit,
    onSelectProject: (Long) -> Unit,
    onSetBuildType: (BuildTypeOption) -> Unit,
    onSetFlavor: (String) -> Unit,
    onSetOfflineMode: (Boolean) -> Unit,
    onSetLowRam: (Boolean) -> Unit,
    onPickKeystore: () -> Unit,
    onSetSigningAlias: (String) -> Unit,
    onSetStorePassword: (String) -> Unit,
    onSetKeyPassword: (String) -> Unit,
    onSetConsent: (Boolean) -> Unit,
    onCopyCommand: (String) -> Unit,
    onExportBuildScript: () -> Unit,
    onStartBuild: () -> Unit,
    onCancelBuild: () -> Unit
) {
    val selected = state.selectedProject
    val hasActiveBuild = state.activeJob != null
    val canCancelBuild = state.activeJob?.status in setOf("QUEUED", "PREPARING", "EXTRACTING", "VALIDATING")

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("build_config_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            ForgeSectionHeader(
                title = "Build कॉन्फ़िगरेशन",
                subtitle = "Debug या signed Release APK, Offline flags और Low-RAM ट्यूनिंग"
            )
        }

        if (selected == null) {
            item {
                EmptyStateCard(
                    icon = Icons.Rounded.FolderZip,
                    title = "पहले प्रोजेक्ट ZIP चुनें",
                    description = "Build शुरू करने के लिए प्रोजेक्ट्स टैब या नीचे बटन से Android Gradle ZIP इंपोर्ट करें।",
                    actionButton = {
                        Button(onClick = onImportZipClick) {
                            Icon(Icons.Rounded.FolderZip, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.action_import_zip))
                        }
                    }
                )
            }
            return@LazyColumn
        }

        // Single build guard banner
        if (hasActiveBuild) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("एक समय में केवल 1 Build अनुमत है", style = MaterialTheme.typography.titleSmall)
                            Text(
                                if (canCancelBuild) {
                                    "सक्रिय WorkManager job को पूरा होने दें या रोकें।"
                                } else {
                                    "Termux build चल रहा है। WorkManager cancellation से Gradle command नहीं रुकती।"
                                },
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        if (canCancelBuild) {
                            OutlinedButton(onClick = onCancelBuild) {
                                Text("रद्द करें")
                            }
                        }
                    }
                }
            }
        }

        // Project selector
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("चयनित प्रोजेक्ट", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        state.projects.forEach { proj ->
                            FilterChip(
                                selected = proj.id == selected.id,
                                onClick = { onSelectProject(proj.id) },
                                label = { Text(proj.name, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            )
                        }
                    }
                }
            }
        }

        // Build Type (Debug / Release)
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Build प्रकार (Variant)", style = MaterialTheme.typography.titleSmall)
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        SegmentedButton(
                            selected = state.transient.buildType == BuildTypeOption.DEBUG,
                            onClick = { onSetBuildType(BuildTypeOption.DEBUG) },
                            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                            modifier = Modifier.testTag("build_type_debug")
                        ) {
                            Text("Debug APK")
                        }
                        SegmentedButton(
                            selected = state.transient.buildType == BuildTypeOption.RELEASE,
                            onClick = { onSetBuildType(BuildTypeOption.RELEASE) },
                            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                            modifier = Modifier.testTag("build_type_release")
                        ) {
                            Text("Release (Signed)")
                        }
                    }

                    val flavors = selected.flavorsCsv.split(',').map { it.trim() }.filter { it.isNotBlank() }
                    if (flavors.isNotEmpty()) {
                        Text("Product Flavor", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = state.transient.selectedFlavor.isBlank(),
                                onClick = { onSetFlavor("") },
                                label = { Text("Default") }
                            )
                            flavors.forEach { fl ->
                                FilterChip(
                                    selected = state.transient.selectedFlavor == fl,
                                    onClick = { onSetFlavor(fl) },
                                    label = { Text(fl) }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Release Signing Card
        item {
            AnimatedVisibility(visible = state.transient.buildType == BuildTypeOption.RELEASE) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.Key, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Column {
                                Text("Release Signing कॉन्फ़िगरेशन", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "Passwords कभी डिस्क या DataStore में सेव नहीं होते।",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        OutlinedButton(
                            onClick = onPickKeystore,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("pick_keystore_button")
                        ) {
                            Text(
                                text = if (state.transient.signingKeystoreUri.isBlank()) {
                                    "Keystore फाइल (.jks / .keystore) चुनें"
                                } else {
                                    "चयनित Keystore: ${state.transient.signingKeystoreUri.substringAfterLast('/')}"
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        OutlinedTextField(
                            value = state.transient.signingAlias,
                            onValueChange = onSetSigningAlias,
                            label = { Text("Key Alias") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("signing_alias_input")
                        )
                        OutlinedTextField(
                            value = state.transient.signingStorePassword,
                            onValueChange = onSetStorePassword,
                            label = { Text("Store Password (केवल Runtime)") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = state.transient.signingKeyPassword,
                            onValueChange = onSetKeyPassword,
                            label = { Text("Key Password (केवल Runtime)") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

        // Optimization toggles
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("इंजन और मेमोरी विकल्प", style = MaterialTheme.typography.titleSmall)
                    ToggleSettingRow(
                        title = "Offline Mode (--offline)",
                        subtitle = "केवल local Gradle cache का उपयोग करें (नेटवर्क बंद)",
                        checked = state.transient.offlineMode,
                        onCheckedChange = onSetOfflineMode
                    )
                    ToggleSettingRow(
                        title = "Low-RAM Profile (~4 GB सुरक्षित)",
                        subtitle = "--no-daemon, --max-workers=${state.preferences.maxWorkers}, -Xmx${state.preferences.maxHeapMb}m",
                        checked = state.transient.lowRamProfile,
                        onCheckedChange = onSetLowRam
                    )
                }
            }
        }

        // Gradle Command preview
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Gradle कमांड प्रीव्यू", style = MaterialTheme.typography.labelMedium)
                        Row {
                            IconButton(onClick = { onCopyCommand(gradleCommandPreview) }) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = stringResource(R.string.cd_copy_script), modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = onExportBuildScript) {
                                Icon(Icons.Rounded.Download, contentDescription = "Build script एक्सपोर्ट करें", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                    Text(
                        text = gradleCommandPreview,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = MonoFontFamily,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                }
            }
        }

        // Security warning & mandatory user consent
        item {
            val warnings = decodeWarnings(selected.riskWarningsJson)
            val highWarnings = warnings.count { it.severity == "HIGH" }
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = if (highWarnings > 0) {
                        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)
                    } else {
                        MaterialTheme.colorScheme.surface
                    }
                ),
                border = BorderStroke(
                    1.dp,
                    if (highWarnings > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outlineVariant
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSetConsent(!state.transient.userConsentChecked) }
                        .padding(12.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Checkbox(
                        checked = state.transient.userConsentChecked,
                        onCheckedChange = onSetConsent,
                        modifier = Modifier.testTag("build_consent_checkbox")
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(
                                imageVector = if (highWarnings > 0) Icons.Rounded.WarningAmber else Icons.Rounded.Security,
                                contentDescription = null,
                                tint = if (highWarnings > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "अविश्वसनीय Script सुरक्षा सहमति (अनिवार्य)",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                            )
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = if (highWarnings > 0) {
                                "इस प्रोजेक्ट में $highWarnings उच्च सुरक्षा चेतावनी मिली हैं! मैं मानता/मानती हूँ कि मैंने स्रोत कोड और Gradle स्क्रिप्ट्स की समीक्षा कर ली है।"
                            } else {
                                "मैं पुष्टि करता/करती हूँ कि यह प्रोजेक्ट विश्वसनीय है और Termux Build Engine को इसकी Gradle स्क्रिप्ट चलाने की अनुमति देता/देती हूँ।"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Start / Cancel actions
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onStartBuild,
                    enabled = !hasActiveBuild && state.transient.userConsentChecked,
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                        .testTag("start_build_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.action_start_build))
                }
                if (canCancelBuild) {
                    OutlinedButton(
                        onClick = onCancelBuild,
                        modifier = Modifier
                            .height(52.dp)
                            .testTag("cancel_build_button"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Rounded.Cancel, contentDescription = null)
                    }
                }
            }
        }
    }
}

@Composable
private fun ToggleSettingRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
