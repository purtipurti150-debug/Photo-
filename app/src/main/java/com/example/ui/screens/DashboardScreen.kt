package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Terminal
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.BuildJobEntity
import com.example.engine.EngineReadiness
import com.example.engine.FormatUtils
import com.example.ui.components.BuildStatusBadge
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ForgeSectionHeader
import com.example.ui.components.MetricCard
import com.example.ui.components.StatusPill
import com.example.ui.state.BuilderUiState
import com.example.ui.theme.DisplayFontFamily

@Composable
fun DashboardScreen(
    state: BuilderUiState,
    onImportZipClick: () -> Unit,
    onOpenSetupGuide: () -> Unit,
    onOpenProjects: () -> Unit,
    onOpenLogsForJob: (Long) -> Unit,
    onCancelActiveBuild: () -> Unit,
    onExportApkClick: (String) -> Unit,
    onOpenStorage: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val metrics = state.transient.deviceMetrics
    val previewHero = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_build_engine_hero)
    } else null

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("dashboard_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Hero banner card with pipeline art
        item {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF0D1117)),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                ) {
                    AsyncImage(
                        model = R.drawable.img_build_engine_hero,
                        contentDescription = stringResource(R.string.cd_hero_illustration),
                        placeholder = previewHero,
                        error = previewHero,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(
                                        Color(0xF20D1117),
                                        Color(0xCC0D1117),
                                        Color(0x330D1117)
                                    )
                                )
                            )
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ReadinessBadge(metrics?.readiness ?: EngineReadiness.TERMUX_NOT_INSTALLED)
                            if (metrics != null) {
                                StatusPill(
                                    text = if (metrics.isLowRamDevice) "4 GB Mode" else "Local Engine",
                                    containerColor = Color(0x3338BDF8),
                                    contentColor = Color(0xFFBAE6FD)
                                )
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = stringResource(R.string.brand_header),
                                style = MaterialTheme.typography.headlineSmall.copy(
                                    fontFamily = DisplayFontFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = Color(0xFFE6EDF3)
                            )
                            Text(
                                text = "सुरक्षित ZIP-to-APK • Termux ऑफलाइन इंजन • Android 15",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF9BA7B4)
                            )
                        }
                    }
                }
            }
        }

        // Quick action row
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onImportZipClick,
                    modifier = Modifier
                        .weight(1.3f)
                        .height(50.dp)
                        .testTag("dashboard_import_zip_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.FolderZip, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.action_import_zip),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                OutlinedButton(
                    onClick = onOpenSetupGuide,
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("dashboard_setup_guide_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.Terminal, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.action_setup_guide),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Storage & RAM telemetry row
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MetricCard(
                    title = "खाली स्टोरेज",
                    value = metrics?.let { FormatUtils.formatBytes(it.freeStorageBytes) } ?: "--",
                    subtitle = "न्यूनतम आवश्यक: ${state.preferences.minFreeSpaceMb} MB",
                    icon = Icons.Rounded.Storage,
                    accentColor = if ((metrics?.freeStorageBytes ?: 0L) < state.preferences.minFreeSpaceMb.toLong() * 1024L * 1024L) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.secondary
                    },
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onOpenStorage() }
                        .testTag("dashboard_storage_card")
                )
                MetricCard(
                    title = "RAM मेमोरी",
                    value = metrics?.let { FormatUtils.formatBytes(it.availableRamBytes) } ?: "--",
                    subtitle = metrics?.let {
                        "कुल: ${FormatUtils.formatBytes(it.totalRamBytes)} • ${if (it.isLowRamDevice) "Low-RAM Safe" else "Standard"}"
                    } ?: "जाँच जारी...",
                    icon = Icons.Rounded.Memory,
                    accentColor = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onOpenSettings() }
                        .testTag("dashboard_ram_card")
                )
            }
        }

        // Engine status action banner when setup is needed
        if (metrics != null && metrics.readiness != EngineReadiness.READY) {
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenSetupGuide() }
                        .testTag("engine_warning_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = stringResource(R.string.cd_security_warning),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = when (metrics.readiness) {
                                    EngineReadiness.TERMUX_NOT_INSTALLED -> "Termux Build Engine इंस्टॉल नहीं है"
                                    EngineReadiness.PERMISSION_REQUIRED -> "Termux RUN_COMMAND अनुमति दें"
                                    EngineReadiness.LOW_STORAGE -> "डिवाइस स्टोरेज बहुत कम है"
                                    else -> "Termux Setup Checker और shared build folder सेट करें"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "असली APK compile करने के लिए Termux, JDK 17, Android SDK और offline cache आवश्यक हैं। Setup गाइड देखने के लिए टैप करें।",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        // Active build card
        item {
            AnimatedVisibility(visible = state.activeJob != null) {
                state.activeJob?.let { job ->
                    ActiveBuildCard(
                        job = job,
                        canCancel = job.status in setOf("QUEUED", "PREPARING", "EXTRACTING", "VALIDATING"),
                        onCancel = onCancelActiveBuild,
                        onOpenLogs = { onOpenLogsForJob(job.id) }
                    )
                }
            }
        }

        // Imported project quick summary
        item {
            ForgeSectionHeader(
                title = "प्रोजेक्ट्स (${state.projects.size})",
                subtitle = state.selectedProject?.let { "सक्रिय: ${it.name}" } ?: "कोई प्रोजेक्ट चयनित नहीं",
                trailing = {
                    TextButton(
                        onClick = onOpenProjects,
                        modifier = Modifier.testTag("dashboard_view_projects_button")
                    ) {
                        Text("सभी देखें")
                    }
                }
            )
        }

        // Recent builds section
        item {
            ForgeSectionHeader(
                title = stringResource(R.string.recent_builds_title),
                subtitle = "कुल रिकॉर्ड: ${state.buildJobs.size} (एक समय में 1 Build अनुमत)"
            )
        }

        if (state.buildJobs.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Rounded.History,
                    title = stringResource(R.string.no_builds_yet),
                    description = "शुरू करने के लिए Android Gradle प्रोजेक्ट का ZIP इंपोर्ट करें। सभी build logs और इतिहास यहां सुरक्षित रहेंगे।",
                    actionButton = {
                        OutlinedButton(
                            onClick = onImportZipClick,
                            modifier = Modifier.testTag("empty_dashboard_import_button")
                        ) {
                            Icon(Icons.Rounded.FolderZip, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.action_import_zip))
                        }
                    }
                )
            }
        } else {
            items(state.buildJobs.take(10), key = { it.id }) { job ->
                BuildHistoryItemCard(
                    job = job,
                    onClick = { onOpenLogsForJob(job.id) },
                    onExportApk = { job.outputApkPath?.let(onExportApkClick) }
                )
            }
        }
    }
}

@Composable
private fun ReadinessBadge(readiness: EngineReadiness) {
    when (readiness) {
        EngineReadiness.READY -> StatusPill(
            text = stringResource(R.string.engine_ready),
            containerColor = Color(0x3310B981),
            contentColor = Color(0xFF9DF5D2),
            icon = Icons.Rounded.CheckCircle
        )
        EngineReadiness.LOW_STORAGE -> StatusPill(
            text = "कम स्टोरेज",
            containerColor = Color(0x44F87171),
            contentColor = Color(0xFFFECACA),
            icon = Icons.Rounded.WarningAmber
        )
        EngineReadiness.TERMUX_NOT_INSTALLED -> StatusPill(
            text = stringResource(R.string.engine_missing),
            containerColor = Color(0x44F59E0B),
            contentColor = Color(0xFFFFDEA6),
            icon = Icons.Rounded.Terminal
        )
        EngineReadiness.PERMISSION_REQUIRED -> StatusPill(
            text = stringResource(R.string.engine_permission_needed),
            containerColor = Color(0x44F59E0B),
            contentColor = Color(0xFFFFDEA6),
            icon = Icons.Rounded.WarningAmber
        )
        EngineReadiness.CONFIG_INCOMPLETE -> StatusPill(
            text = stringResource(R.string.engine_config_needed),
            containerColor = Color(0x3338BDF8),
            contentColor = Color(0xFFBAE6FD),
            icon = Icons.Rounded.Terminal
        )
    }
}

@Composable
private fun ActiveBuildCard(
    job: BuildJobEntity,
    canCancel: Boolean,
    onCancel: () -> Unit,
    onOpenLogs: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("active_build_card"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.7f))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Build #${job.id} • ${job.projectName}",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${job.buildType}${if (job.flavor.isNotBlank()) " • ${job.flavor}" else ""} • ${job.currentStage}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                BuildStatusBadge(job.status)
            }

            LinearProgressIndicator(
                progress = { (job.progressPercent.coerceIn(0, 100)) / 100f },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp)),
                color = MaterialTheme.colorScheme.tertiary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${job.progressPercent}% पूर्ण",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = onOpenLogs) {
                        Text("Log देखें")
                    }
                    if (canCancel) {
                        OutlinedButton(
                            onClick = onCancel,
                            modifier = Modifier.testTag("active_build_cancel_button")
                        ) {
                            Icon(Icons.Rounded.Cancel, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("रद्द करें")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BuildHistoryItemCard(
    job: BuildJobEntity,
    onClick: () -> Unit,
    onExportApk: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("build_history_item_${job.id}"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Android,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "${job.projectName} (#${job.id})",
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BuildStatusBadge(job.status)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val durationText = if (job.startedAt != null && job.finishedAt != null) {
                    " • ${FormatUtils.formatDurationMs(job.finishedAt - job.startedAt)}"
                } else ""
                Text(
                    text = "${job.buildType}${if (job.flavor.isNotBlank()) "/${job.flavor}" else ""} • ${if (job.usedOfflineMode) "Offline" else "Online"}$durationText",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!job.outputApkPath.isNullOrBlank()) {
                    IconButton(onClick = onExportApk) {
                        Icon(
                            imageVector = Icons.Rounded.SaveAlt,
                            contentDescription = stringResource(R.string.cd_export_apk),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            if (!job.errorSummary.isNullOrBlank()) {
                Text(
                    text = job.errorSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
