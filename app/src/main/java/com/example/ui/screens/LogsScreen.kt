package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.BuildLogEntity
import com.example.ui.components.BuildStatusBadge
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ForgeSectionHeader
import com.example.ui.state.BuilderUiState
import com.example.ui.theme.MonoFontFamily
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun LogsScreen(
    state: BuilderUiState,
    onSelectJob: (Long?) -> Unit,
    onSetFilter: (String) -> Unit,
    onCopyLogs: (String) -> Unit,
    onExportLogs: () -> Unit,
    onSyncHeartbeatJson: (String) -> Unit
) {
    var showSyncDialog by remember { mutableStateOf(false) }
    var heartbeatInput by remember { mutableStateOf("") }

    val filteredLogs = remember(state.logs, state.transient.logFilter) {
        if (state.transient.logFilter == "ALL") state.logs
        else state.logs.filter { it.level.equals(state.transient.logFilter, ignoreCase = true) }
    }

    val logsPlainText = remember(filteredLogs) {
        filteredLogs.joinToString("\n") { "[${it.level}] [${it.tag}] ${it.message}" }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .testTag("logs_screen"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ForgeSectionHeader(
            title = "लाइव Build लॉग्स",
            subtitle = state.selectedLogJob?.let { "Job #${it.id} • ${it.projectName}" } ?: "सभी हालिया लॉग्स",
            trailing = {
                Row {
                    IconButton(
                        onClick = { showSyncDialog = true },
                        modifier = Modifier.testTag("logs_sync_termux_button")
                    ) {
                        Icon(Icons.Rounded.Sync, contentDescription = "Termux status sync करें")
                    }
                    IconButton(
                        onClick = { onCopyLogs(logsPlainText) },
                        modifier = Modifier.testTag("logs_copy_button")
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = stringResource(R.string.action_copy_logs))
                    }
                    IconButton(
                        onClick = onExportLogs,
                        modifier = Modifier.testTag("logs_export_button")
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = stringResource(R.string.action_export_logs))
                    }
                }
            }
        )

        // Job selector row
        if (state.buildJobs.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = state.transient.selectedLogJobId == null,
                    onClick = { onSelectJob(null) },
                    label = { Text("सभी Jobs") }
                )
                state.buildJobs.take(8).forEach { job ->
                    FilterChip(
                        selected = state.transient.selectedLogJobId == job.id,
                        onClick = { onSelectJob(job.id) },
                        label = { Text("#${job.id} ${job.projectName.take(14)}") }
                    )
                }
            }
        }

        // Active / selected job summary strip
        state.selectedLogJob?.let { job ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(job.currentStage.ifBlank { job.status }, style = MaterialTheme.typography.titleSmall)
                        if (!job.errorSummary.isNullOrBlank()) {
                            Text(
                                job.errorSummary,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    BuildStatusBadge(job.status)
                }
            }
        }

        // Filter chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf("ALL" to "सभी", "STAGE" to "Stage", "INFO" to "Info", "WARN" to "Warn", "ERROR" to "Error", "SECURITY" to "Security")
                .forEach { (key, label) ->
                    FilterChip(
                        selected = state.transient.logFilter == key,
                        onClick = { onSetFilter(key) },
                        label = { Text(label) }
                    )
                }
        }

        // Terminal log output
        if (filteredLogs.isEmpty()) {
            EmptyStateCard(
                icon = Icons.Rounded.Terminal,
                title = "कोई लॉग प्रविष्टि नहीं",
                description = "Build शुरू करने के बाद सभी pre-check, Gradle, सुरक्षा और Termux output लॉग यहां दिखाई देंगे।"
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFF0A0E13))
                    .padding(12.dp)
            ) {
                LazyColumn(
                    contentPadding = PaddingValues(bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(filteredLogs, key = { it.id }) { log ->
                        TerminalLogRow(log)
                    }
                }
            }
        }
    }

    if (showSyncDialog) {
        AlertDialog(
            onDismissRequest = { showSyncDialog = false },
            title = { Text("Termux Status Recovery / Sync") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Termux द्वारा बनाई गई ~/vijender_status_<jobId>.json फाइल का JSON पेस्ट करें:",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = heartbeatInput,
                        onValueChange = { heartbeatInput = it },
                        placeholder = { Text("{\"jobId\":1,\"state\":\"SUCCEEDED\",\"progress\":100,\"stage\":\"Done\"}") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSyncHeartbeatJson(heartbeatInput.trim())
                        heartbeatInput = ""
                        showSyncDialog = false
                    }
                ) {
                    Text("सिंक करें")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSyncDialog = false }) {
                    Text(stringResource(R.string.action_close))
                }
            }
        )
    }
}

@Composable
private fun TerminalLogRow(log: BuildLogEntity) {
    val timeFormat = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
    val timeStr = remember(log.timestamp) { timeFormat.format(Date(log.timestamp)) }
    val color = when (log.level.uppercase()) {
        "ERROR" -> Color(0xFFF87171)
        "WARN" -> Color(0xFFFBBF24)
        "SECURITY" -> Color(0xFFFB923C)
        "SUCCESS" -> Color(0xFF34D399)
        "STAGE" -> Color(0xFF38BDF8)
        else -> Color(0xFFD1D5DB)
    }

    Text(
        text = "$timeStr [${log.tag}] ${log.message}",
        style = MaterialTheme.typography.labelSmall,
        fontFamily = MonoFontFamily,
        color = color
    )
}
