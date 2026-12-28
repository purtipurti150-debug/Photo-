package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.ProjectEntity
import com.example.engine.FormatUtils
import com.example.engine.SecurityWarning
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ForgeSectionHeader
import com.example.ui.components.ProjectStatusBadge
import com.example.ui.components.StatusPill
import com.example.ui.state.BuilderUiState
import com.example.ui.theme.MonoFontFamily

@Composable
fun ProjectsScreen(
    state: BuilderUiState,
    decodeWarnings: (String) -> List<SecurityWarning>,
    decodeStrings: (String) -> List<String>,
    onImportZipClick: () -> Unit,
    onCancelImport: () -> Unit,
    onSelectForBuild: (Long) -> Unit,
    onReinspect: (ProjectEntity) -> Unit,
    onDelete: (ProjectEntity) -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("projects_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            ForgeSectionHeader(
                title = "प्रोजेक्ट पिकर & जाँच",
                subtitle = "SAF द्वारा सुरक्षित ZIP इंपोर्ट (Zip-Slip & Zip-Bomb सुरक्षा सहित)"
            )
        }

        item {
            Button(
                onClick = onImportZipClick,
                enabled = !state.transient.isImportingZip,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("projects_import_zip_button"),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.Rounded.FolderZip, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("सिस्टम File Picker से ZIP चुनें")
            }
        }

        if (state.transient.isImportingZip) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.35f)),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "सुरक्षित Extraction जारी...",
                                style = MaterialTheme.typography.titleSmall
                            )
                            IconButton(onClick = onCancelImport) {
                                Icon(Icons.Rounded.Close, contentDescription = "Extraction रद्द करें")
                            }
                        }
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Text(
                            text = state.transient.importProgressText,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = MonoFontFamily,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        if (state.projects.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Rounded.FolderZip,
                    title = "कोई Android प्रोजेक्ट इंपोर्ट नहीं है",
                    description = "अपने Android Studio / Gradle प्रोजेक्ट का .zip चुनें। ऐप सुरक्षित रूप से extract करके settings.gradle, wrapper, SDK और सुरक्षा जोखिमों की जाँच करेगा।"
                )
            }
        } else {
            items(state.projects, key = { it.id }) { project ->
                val isSelected = state.selectedProject?.id == project.id
                ProjectCard(
                    project = project,
                    isSelected = isSelected,
                    warnings = decodeWarnings(project.riskWarningsJson),
                    validationErrors = decodeStrings(project.validationErrorsJson),
                    onSelectForBuild = { onSelectForBuild(project.id) },
                    onReinspect = { onReinspect(project) },
                    onDelete = { onDelete(project) }
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProjectCard(
    project: ProjectEntity,
    isSelected: Boolean,
    warnings: List<SecurityWarning>,
    validationErrors: List<String>,
    onSelectForBuild: () -> Unit,
    onReinspect: () -> Unit,
    onDelete: () -> Unit
) {
    var expanded by remember { mutableStateOf(isSelected) }
    val highCount = warnings.count { it.severity == "HIGH" }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("project_card_${project.id}"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = project.name,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${project.zipDisplayName} • ${FormatUtils.formatBytes(project.zipSizeBytes)} (${project.fileCount} files)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                ProjectStatusBadge(project.status)
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                project.compileSdk?.let {
                    StatusPill("compileSdk $it", MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
                }
                project.minSdk?.let {
                    StatusPill("minSdk $it", MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
                }
                project.gradleWrapperVersion?.let {
                    StatusPill("Gradle $it", MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.onTertiaryContainer)
                }
                if (project.usesCompose) {
                    StatusPill("Compose", MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)
                }
                if (project.usesKsp) {
                    StatusPill("KSP", MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (warnings.isNotEmpty()) {
                    StatusPill(
                        text = "${warnings.size} चेतावनी${if (highCount > 0) " ($highCount High)" else ""}",
                        containerColor = if (highCount > 0) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer,
                        contentColor = if (highCount > 0) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer,
                        icon = Icons.Rounded.WarningAmber
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(onClick = { expanded = !expanded }) {
                        Icon(
                            imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = "विवरण दिखाएं या छुपाएं"
                        )
                    }
                    IconButton(onClick = onReinspect) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "पुनः जाँच करें")
                    }
                    IconButton(onClick = onDelete) {
                        Icon(
                            Icons.Rounded.DeleteOutline,
                            contentDescription = stringResource(R.string.cd_delete_item),
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
                Button(
                    onClick = onSelectForBuild,
                    modifier = Modifier.testTag("select_project_build_${project.id}"),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Rounded.Build, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isSelected) "Build कॉन्फ़िग खोलें" else "Build चुनें")
                }
            }

            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    InfoRow("Application ID", project.applicationId ?: "अज्ञात")
                    InfoRow("AGP / Kotlin", "${project.agpVersion ?: "?"} / ${project.kotlinVersion ?: "?"}")
                    InfoRow(
                        "Gradle Wrapper",
                        when {
                            project.hasGradleWrapper && project.hasWrapperJar -> "वैध (gradlew + wrapper.jar)"
                            project.hasGradleWrapper -> "अधूरा (gradle-wrapper.jar अनुपस्थित)"
                            else -> "अनुपस्थित (System Gradle आवश्यक)"
                        }
                    )
                    InfoRow("Offline Cache स्थिति", project.offlineCacheSummary.ifBlank { "जाँच बाकी" })

                    if (validationErrors.isNotEmpty()) {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f))
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    "सत्यापन त्रुटियाँ",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.error
                                )
                                validationErrors.forEach { err ->
                                    Text("• $err", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
                                }
                            }
                        }
                    }

                    if (warnings.isNotEmpty()) {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(Icons.Rounded.Security, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                                    Text("सुरक्षा जाँच निष्कर्ष", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                }
                                warnings.take(8).forEach { w ->
                                    Column {
                                        Text(
                                            "[${w.severity}] ${w.title} (${w.filePath})",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = MonoFontFamily,
                                            color = if (w.severity == "HIGH") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(w.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    } else if (validationErrors.isEmpty()) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(16.dp))
                            Text("कोई संदिग्ध स्क्रिप्ट पैटर्न नहीं मिला।", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.4f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = MonoFontFamily,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(0.6f)
        )
    }
}
