package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.engine.FormatUtils
import com.example.ui.components.ForgeSectionHeader
import com.example.ui.state.BuilderUiState

@Composable
fun StorageScreen(
    state: BuilderUiState,
    onRefresh: () -> Unit,
    onCleanTempFiles: () -> Unit
) {
    var showConfirmClean by remember { mutableStateOf(false) }
    val metrics = state.transient.deviceMetrics
    val breakdown = state.transient.storageBreakdown

    val total = metrics?.totalStorageBytes?.coerceAtLeast(1L) ?: 1L
    val used = metrics?.usedStorageBytes ?: 0L
    val free = metrics?.freeStorageBytes ?: 0L
    val usedFraction = (used.toFloat() / total.toFloat()).coerceIn(0f, 1f)
    val minFreeBytes = state.preferences.minFreeSpaceMb.toLong() * 1024L * 1024L
    val lowSpaceWarning = free in 1 until minFreeBytes

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("storage_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            ForgeSectionHeader(
                title = "स्टोरेज मॉनिटर & सफाई",
                subtitle = "केवल Temp फाइलें साफ होती हैं — मूल ZIP व APK हमेशा सुरक्षित",
                trailing = {
                    IconButton(onClick = onRefresh) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "स्टोरेज रिफ्रेश करें")
                    }
                }
            )
        }

        // Visual Gauge Card
        item {
            val primaryColor = if (lowSpaceWarning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
            val trackColor = MaterialTheme.colorScheme.surfaceVariant
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    Box(
                        modifier = Modifier.size(116.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val stroke = 14.dp.toPx()
                            val diameter = minOf(size.width, size.height) - stroke
                            val topLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
                            drawArc(
                                color = trackColor,
                                startAngle = 140f,
                                sweepAngle = 260f,
                                useCenter = false,
                                topLeft = topLeft,
                                size = Size(diameter, diameter),
                                style = Stroke(width = stroke, cap = StrokeCap.Round)
                            )
                            drawArc(
                                color = primaryColor,
                                startAngle = 140f,
                                sweepAngle = 260f * usedFraction,
                                useCenter = false,
                                topLeft = topLeft,
                                size = Size(diameter, diameter),
                                style = Stroke(width = stroke, cap = StrokeCap.Round)
                            )
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "${(usedFraction * 100).toInt()}%",
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                            )
                            Text(
                                text = "उपयोगित",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
                        Text("खाली जगह: ${FormatUtils.formatBytes(free)}", style = MaterialTheme.typography.titleMedium)
                        Text("कुल स्टोरेज: ${FormatUtils.formatBytes(total)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = if (lowSpaceWarning) {
                                "चेतावनी! Pre-build सीमा (${state.preferences.minFreeSpaceMb} MB) से कम जगह है।"
                            } else {
                                "Pre-build सीमा: ${state.preferences.minFreeSpaceMb} MB सुरक्षित"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (lowSpaceWarning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary
                        )
                    }
                }
            }
        }

        // Cleanable Temp section
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.CleaningServices, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("साफ की जा सकने वाली अस्थायी फाइलें", style = MaterialTheme.typography.titleSmall)
                    }
                    StorageRow("Extracted Temp फोल्डर्स", breakdown?.extractedTempBytes ?: 0L)
                    StorageRow("Generated Build Scripts", breakdown?.buildScriptsBytes ?: 0L)
                    StorageRow("App Cache", breakdown?.appCacheBytes ?: 0L)
                    Spacer(modifier = Modifier.height(4.dp))
                    Button(
                        onClick = { showConfirmClean = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("cleanup_temp_button"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Rounded.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Temp फाइलें साफ करें (${FormatUtils.formatBytes(breakdown?.totalCleanableBytes ?: 0L)})")
                    }
                }
            }
        }

        // Protected files section
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.3f)),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.5f))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                        Text("संरक्षित फाइलें (कदापि नहीं हटतीं)", style = MaterialTheme.typography.titleSmall)
                    }
                    StorageRow("मूल ZIP बैकअप संग्रह", breakdown?.originalZipsBytes ?: 0L, protected = true)
                    StorageRow("एक्सपोर्टेड / सेव्ड APK", breakdown?.savedApksBytes ?: 0L, protected = true)
                    Text(
                        text = "सफाई बटन कभी भी मूल प्रोजेक्ट ZIP, आपके source archives, या Build इतिहास को नहीं हटाता।",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // 4 GB RAM tips card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Memory, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                        Text("4 GB RAM & Low-Storage सुझाव", style = MaterialTheme.typography.titleSmall)
                    }
                    Text("• एक समय में केवल 1 Gradle build चलाएं (स्वतः लागू)।", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("• --no-daemon और --max-workers=2 से RAM उपयोग कम रहता है।", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("• Gradle के साथ बड़े बैकग्राउंड ऐप्स बंद रखें।", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }

    if (showConfirmClean) {
        AlertDialog(
            onDismissRequest = { showConfirmClean = false },
            title = { Text("केवल Temp फाइलें साफ करें?") },
            text = {
                Text("यह केवल अस्थायी extracted build folders, generated scripts और cache को हटाएगा। आपके मूल ZIP और सेव्ड APK पूरी तरह सुरक्षित रहेंगे।")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirmClean = false
                        onCleanTempFiles()
                    }
                ) {
                    Text(stringResource(R.string.action_cleanup))
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmClean = false }) {
                    Text(stringResource(R.string.action_close))
                }
            }
        )
    }
}

@Composable
private fun StorageRow(label: String, bytes: Long, protected: Boolean = false) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(
                imageVector = if (protected) Icons.Rounded.Lock else Icons.Rounded.Storage,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = if (protected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(label, style = MaterialTheme.typography.bodyMedium)
        }
        Text(
            text = FormatUtils.formatBytes(bytes),
            style = MaterialTheme.typography.labelMedium,
            color = if (protected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface
        )
    }
}
