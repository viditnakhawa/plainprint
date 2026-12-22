package com.plainprint.app.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.plainprint.app.MainUiState
import com.plainprint.core.model.*

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PrintScreen(
    state: MainUiState,
    onBack: () -> Unit,
    onPickFiles: () -> Unit,
    onTakePhoto: () -> Unit,
    onClearDocument: () -> Unit,
    onEditDocument: () -> Unit,
    onUpdateOptions: ((PrintJobOptions) -> PrintJobOptions) -> Unit,
    onPrint: () -> Unit,
    onCancelJob: () -> Unit
) {
    val doc = state.printDocument
    val caps = state.printerStatus?.capabilities ?: PrinterCapabilities()
    val options = state.printOptions
    val grayscaleMatrix = remember { ColorMatrix().apply { setToSaturation(0f) } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Print", fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (doc != null) {
                        IconButton(onClick = onClearDocument) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear file")
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        },
        bottomBar = {
            if (doc != null) {
                Surface(
                    shadowElevation = 8.dp,
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Button(
                            onClick = onPrint,
                            enabled = !state.isPrinting && state.pageRangeError == null && state.activePrinter != null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            if (state.isPrinting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(Modifier.width(10.dp))
                                Text("Sending to printer…")
                            } else {
                                Icon(Icons.Rounded.Print, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    "Print ${if (options.copies > 1) "${options.copies} copies" else "Now"}",
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Active print job progress card
            state.activePrintJob?.let { job ->
                val isDone = job.state == JobState.COMPLETED
                val isErr = job.state == JobState.ABORTED || job.state == JobState.CANCELED
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = when {
                            isDone -> Color(0xFFDCFCE7)
                            isErr -> MaterialTheme.colorScheme.errorContainer
                            else -> MaterialTheme.colorScheme.primaryContainer
                        }
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (!job.isTerminal) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(
                                if (isDone) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = if (isDone) Color(0xFF15803D) else MaterialTheme.colorScheme.error
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                job.stateMessage,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = Color(0xFF0F172A)
                            )
                            if (job.jobId > 0) {
                                Text(
                                    "Job #${job.jobId}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFF334155)
                                )
                            }
                        }
                        if (!job.isTerminal) {
                            TextButton(onClick = onCancelJob) {
                                Text("Cancel")
                            }
                        }
                    }
                }
            }

            state.printError?.let { err ->
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                ) {
                    Text(
                        err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }

            // Document picker or preview card
            if (doc == null) {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (state.isLoadingDocument) {
                            CircularProgressIndicator()
                            Text("Opening file…", style = MaterialTheme.typography.bodyMedium)
                        } else {
                            Icon(
                                Icons.Rounded.Description,
                                contentDescription = null,
                                modifier = Modifier.size(48.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                "Choose something to print",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                "Pick a PDF or images, take a quick photo, or use Android's Share button from any app.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(4.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Button(
                                    onClick = onPickFiles,
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Pick File")
                                }
                                OutlinedButton(
                                    onClick = onTakePhoto,
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(Icons.Rounded.PhotoCamera, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Photo")
                                }
                            }
                        }
                    }
                }
            } else {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        doc.previewBitmap?.let { bmp ->
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(220.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color(0xFFE2E8F0)),
                                contentAlignment = Alignment.Center
                            ) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "Print preview",
                                    contentScale = ContentScale.Fit,
                                    colorFilter = if (options.colorMode == ColorMode.GRAYSCALE) {
                                        ColorFilter.colorMatrix(grayscaleMatrix)
                                    } else null,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(8.dp)
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    doc.displayName,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    "${doc.pageCount} page(s) · ${formatSize(doc.sizeBytes)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            TextButton(onClick = onEditDocument) {
                                Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Edit")
                            }
                            TextButton(onClick = onPickFiles) {
                                Text("Change")
                            }
                        }
                    }
                }

                // Print options card
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        // Copies stepper
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Copies", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilledTonalIconButton(
                                    onClick = { onUpdateOptions { it.copy(copies = (it.copies - 1).coerceAtLeast(1)) } },
                                    enabled = options.copies > 1,
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(Icons.Rounded.Remove, contentDescription = "Decrease copies")
                                }
                                Text(
                                    "${options.copies}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                FilledTonalIconButton(
                                    onClick = { onUpdateOptions { it.copy(copies = (it.copies + 1).coerceAtMost(99)) } },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = "Increase copies")
                                }
                            }
                        }

                        // Color Mode
                        OptionSection("Color") {
                            val modes = if (caps.supportsColor) ColorMode.entries else listOf(ColorMode.GRAYSCALE)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                modes.forEach { mode ->
                                    FilterChip(
                                        selected = options.colorMode == mode,
                                        onClick = { onUpdateOptions { it.copy(colorMode = mode) } },
                                        label = { Text(mode.displayName) }
                                    )
                                }
                            }
                        }

                        // Duplex
                        OptionSection("Two-Sided (Duplex)") {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                caps.supportedSides.forEach { duplex ->
                                    FilterChip(
                                        selected = options.duplexMode == duplex,
                                        onClick = { onUpdateOptions { it.copy(duplexMode = duplex) } },
                                        label = { Text(duplex.displayName) }
                                    )
                                }
                            }
                        }

                        // Paper Size dropdown
                        PaperSizeDropdown(
                            selected = options.paperSize,
                            options = caps.supportedPaperSizes,
                            onSelected = { size -> onUpdateOptions { it.copy(paperSize = size) } }
                        )

                        // Quality
                        OptionSection("Quality") {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                caps.supportedQualities.forEach { quality ->
                                    FilterChip(
                                        selected = options.quality == quality,
                                        onClick = { onUpdateOptions { it.copy(quality = quality) } },
                                        label = { Text(quality.displayName) }
                                    )
                                }
                            }
                        }

                        // Orientation
                        OptionSection("Orientation") {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                PageOrientation.entries.forEach { orient ->
                                    FilterChip(
                                        selected = options.orientation == orient,
                                        onClick = { onUpdateOptions { it.copy(orientation = orient) } },
                                        label = { Text(orient.displayName) }
                                    )
                                }
                            }
                        }

                        // Page Range
                        if (doc.pageCount > 1) {
                            OutlinedTextField(
                                value = options.pageRangeText,
                                onValueChange = { txt -> onUpdateOptions { it.copy(pageRangeText = txt) } },
                                label = { Text("Page range (optional)") },
                                placeholder = { Text("All pages (1–${doc.pageCount}), e.g. 1-3, 5") },
                                isError = state.pageRangeError != null,
                                supportingText = state.pageRangeError?.let { msg -> { Text(msg) } },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp)
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun OptionSection(label: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        content()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PaperSizeDropdown(
    selected: PaperSize,
    options: List<PaperSize>,
    onSelected: (PaperSize) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = !expanded }
    ) {
        OutlinedTextField(
            value = selected.displayName,
            onValueChange = {},
            readOnly = true,
            label = { Text("Paper size") },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(MenuAnchorType.PrimaryNotEditable),
            shape = RoundedCornerShape(12.dp)
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            options.forEach { size ->
                DropdownMenuItem(
                    text = { Text(size.displayName) },
                    onClick = {
                        onSelected(size)
                        expanded = false
                    }
                )
            }
        }
    }
}

private fun formatSize(bytes: Long): String = when {
    bytes >= 1_048_576 -> String.format("%.1f MB", bytes / 1_048_576.0)
    bytes >= 1_024 -> "${bytes / 1_024} KB"
    else -> "$bytes B"
}
