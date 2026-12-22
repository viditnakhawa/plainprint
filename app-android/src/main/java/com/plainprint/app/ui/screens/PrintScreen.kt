package com.plainprint.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.plainprint.app.MainUiState
import com.plainprint.app.ui.components.*
import com.plainprint.app.ui.icons.AppIcons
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
                title = { Text("Print", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(AppIcons.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (doc != null) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.padding(end = 8.dp)
                        ) {
                            IconButton(onClick = onClearDocument) {
                                Icon(AppIcons.Close, contentDescription = "Clear file")
                            }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        },
        bottomBar = {
            if (doc != null) {
                FloatingPillDock {
                    BouncyTonalPillButton(
                        onClick = onEditDocument,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Icon(AppIcons.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Edit")
                    }
                    BouncyPillButton(
                        onClick = onPrint,
                        enabled = !state.isPrinting && state.pageRangeError == null && state.activePrinter != null,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)
                    ) {
                        if (state.isPrinting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(Modifier.width(10.dp))
                            Text("Sending…")
                        } else {
                            Icon(AppIcons.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "Print ${if (options.copies > 1) "${options.copies} copies" else "Now"}",
                                fontWeight = FontWeight.Bold
                            )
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
            AnimatedVisibility(
                visible = state.activePrintJob != null,
                enter = fadeIn() + scaleIn(initialScale = 0.94f, animationSpec = ExpressiveMotion.bouncySpring()),
                exit = fadeOut() + scaleOut(targetScale = 0.94f)
            ) {
                state.activePrintJob?.let { job ->
                    val isDone = job.state == JobState.COMPLETED
                    val isErr = job.state == JobState.ABORTED || job.state == JobState.CANCELED
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = when {
                            isDone -> Color(0xFFDCFCE7)
                            isErr -> MaterialTheme.colorScheme.errorContainer
                            else -> MaterialTheme.colorScheme.primaryContainer
                        }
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
                                    if (isDone) AppIcons.CheckCircle else AppIcons.ErrorOutline,
                                    contentDescription = null,
                                    tint = if (isDone) Color(0xFF15803D) else MaterialTheme.colorScheme.error
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    job.stateMessage,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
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
                                BouncyTonalPillButton(
                                    onClick = onCancelJob,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Text("Cancel")
                                }
                            }
                        }
                    }
                }
            }

            state.printError?.let { err ->
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.errorContainer
                ) {
                    Text(
                        err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }

            if (doc == null) {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(26.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (state.isLoadingDocument) {
                            CircularProgressIndicator()
                            Text("Opening file…", style = MaterialTheme.typography.bodyMedium)
                        } else {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.size(64.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        AppIcons.Description,
                                        contentDescription = null,
                                        modifier = Modifier.size(30.dp),
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                            Text(
                                "Choose something to print",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                "Pick a PDF or photos, snap a quick camera pic, or use Android's Share button from any app.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(4.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                BouncyPillButton(
                                    onClick = onPickFiles,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(AppIcons.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Pick File")
                                }
                                BouncyTonalPillButton(
                                    onClick = onTakePhoto,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(AppIcons.PhotoCamera, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Photo")
                                }
                            }
                        }
                    }
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(26.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        doc.previewBitmap?.let { bmp ->
                            AnimatedContent(
                                targetState = doc.id to options.colorMode,
                                transitionSpec = {
                                    fadeIn(ExpressiveMotion.snappySpring()) togetherWith
                                        fadeOut(ExpressiveMotion.snappySpring())
                                },
                                label = "printPreview"
                            ) { (_, colorMode) ->
                                DocumentPaperFrame(
                                    bitmap = bmp,
                                    contentDescription = "Print preview",
                                    maxHeight = 250.dp,
                                    stagePadding = 10.dp,
                                    colorFilter = if (colorMode == ColorMode.GRAYSCALE) {
                                        ColorFilter.colorMatrix(grayscaleMatrix)
                                    } else null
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
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    "${doc.pageCount} page(s) · ${formatSize(doc.sizeBytes)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            BouncyTonalPillButton(
                                onClick = onPickFiles,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                            ) {
                                Text("Change")
                            }
                        }
                    }
                }

                // Print options card
                Surface(
                    shape = RoundedCornerShape(26.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        // Copies stepper
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Copies", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainerLow
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    FilledTonalIconButton(
                                        onClick = { onUpdateOptions { it.copy(copies = (it.copies - 1).coerceAtLeast(1)) } },
                                        enabled = options.copies > 1,
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(AppIcons.Remove, contentDescription = "Decrease copies", modifier = Modifier.size(18.dp))
                                    }
                                    Text(
                                        "${options.copies}",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    FilledTonalIconButton(
                                        onClick = { onUpdateOptions { it.copy(copies = (it.copies + 1).coerceAtMost(99)) } },
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(AppIcons.Add, contentDescription = "Increase copies", modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }

                        OptionSection("Color") {
                            val modes = if (caps.supportsColor) ColorMode.entries else listOf(ColorMode.GRAYSCALE)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                modes.forEach { mode ->
                                    FilterChip(
                                        selected = options.colorMode == mode,
                                        onClick = { onUpdateOptions { it.copy(colorMode = mode) } },
                                        shape = CircleShape,
                                        label = { Text(mode.displayName) }
                                    )
                                }
                            }
                        }

                        OptionSection("Two-Sided (Duplex)") {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                caps.supportedSides.forEach { duplex ->
                                    FilterChip(
                                        selected = options.duplexMode == duplex,
                                        onClick = { onUpdateOptions { it.copy(duplexMode = duplex) } },
                                        shape = CircleShape,
                                        label = { Text(duplex.displayName) }
                                    )
                                }
                            }
                        }

                        PaperSizeDropdown(
                            selected = options.paperSize,
                            options = caps.supportedPaperSizes,
                            onSelected = { size -> onUpdateOptions { it.copy(paperSize = size) } }
                        )

                        OptionSection("Quality") {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                caps.supportedQualities.forEach { quality ->
                                    FilterChip(
                                        selected = options.quality == quality,
                                        onClick = { onUpdateOptions { it.copy(quality = quality) } },
                                        shape = CircleShape,
                                        label = { Text(quality.displayName) }
                                    )
                                }
                            }
                        }

                        OptionSection("Orientation") {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                PageOrientation.entries.forEach { orient ->
                                    FilterChip(
                                        selected = options.orientation == orient,
                                        onClick = { onUpdateOptions { it.copy(orientation = orient) } },
                                        shape = CircleShape,
                                        label = { Text(orient.displayName) }
                                    )
                                }
                            }
                        }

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
                                shape = CircleShape
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(24.dp))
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
            shape = CircleShape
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
