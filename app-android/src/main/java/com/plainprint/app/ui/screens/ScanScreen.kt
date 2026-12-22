package com.plainprint.app.ui.screens

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.plainprint.app.MainUiState
import com.plainprint.core.model.ScanColorMode
import com.plainprint.core.model.ScanJobOptions
import com.plainprint.core.model.ScanSource
import com.plainprint.core.model.ScannedPage

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ScanScreen(
    state: MainUiState,
    onBack: () -> Unit,
    onLoadCapabilities: () -> Unit,
    onUpdateOptions: ((ScanJobOptions) -> ScanJobOptions) -> Unit,
    onStartScan: (append: Boolean) -> Unit,
    onCancelScan: () -> Unit,
    onRotatePage: (Int) -> Unit,
    onRemovePage: (Int) -> Unit,
    onClearPages: () -> Unit,
    onSavePdf: () -> Unit,
    onSaveImages: () -> Unit,
    onSharePdf: () -> Unit,
    onPrintScans: () -> Unit,
    onEditScans: () -> Unit
) {
    LaunchedEffect(state.activePrinter?.esclBaseUrl) {
        if (state.scannerCapabilities == null && state.activePrinter?.supportsScan == true) {
            onLoadCapabilities()
        }
    }

    val caps = state.scannerCapabilities
    val options = state.scanOptions
    val availableRes = caps?.availableResolutions(options.source) ?: listOf(150, 200, 300, 600)
    val availableColors = caps?.availableColorModes(options.source) ?: listOf(
        ScanColorMode.COLOR, ScanColorMode.GRAYSCALE, ScanColorMode.BLACK_AND_WHITE
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Scan", fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (state.scannedPages.isNotEmpty() && !state.isScanning) {
                        IconButton(onClick = onClearPages) {
                            Icon(Icons.Rounded.DeleteSweep, contentDescription = "Clear scans")
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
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
            // Scan settings card
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Scanner Settings", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        if (state.isLoadingScannerCaps) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        }
                    }

                    // Source (Flatbed vs ADF)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Source", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = options.source == ScanSource.PLATEN,
                                onClick = { onUpdateOptions { it.copy(source = ScanSource.PLATEN) } },
                                label = { Text("Flatbed Glass") },
                                leadingIcon = { Icon(Icons.Rounded.CropSquare, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                enabled = caps == null || caps.supportsPlaten
                            )
                            FilterChip(
                                selected = options.source == ScanSource.ADF,
                                onClick = { onUpdateOptions { it.copy(source = ScanSource.ADF) } },
                                label = { Text("ADF Feeder") },
                                leadingIcon = { Icon(Icons.Rounded.Layers, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                enabled = caps == null || caps.supportsAdf
                            )
                        }
                    }

                    // Color Mode
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Color Mode", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            availableColors.forEach { mode ->
                                FilterChip(
                                    selected = options.colorMode == mode,
                                    onClick = { onUpdateOptions { it.copy(colorMode = mode) } },
                                    label = { Text(mode.displayName) }
                                )
                            }
                        }
                    }

                    // DPI Resolution
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Resolution (DPI)", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            availableRes.take(5).forEach { dpi ->
                                FilterChip(
                                    selected = options.resolutionDpi == dpi,
                                    onClick = { onUpdateOptions { it.copy(resolutionDpi = dpi) } },
                                    label = { Text("$dpi") }
                                )
                            }
                        }
                    }

                    // Action Buttons
                    if (state.isScanning) {
                        Button(
                            onClick = onCancelScan,
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onError
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(state.scanStatusMessage ?: "Scanning… (Tap to cancel)")
                        }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = { onStartScan(false) },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp),
                                shape = RoundedCornerShape(12.dp),
                                enabled = state.activePrinter?.supportsScan == true
                            ) {
                                Icon(Icons.Rounded.DocumentScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(if (state.scannedPages.isEmpty()) "Start Scan" else "New Scan")
                            }
                            if (state.scannedPages.isNotEmpty()) {
                                OutlinedButton(
                                    onClick = { onStartScan(true) },
                                    modifier = Modifier.height(50.dp),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Add Page")
                                }
                            }
                        }
                    }
                }
            }

            state.scanError?.let { err ->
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

            if (!state.isScanning && state.scanStatusMessage != null && state.scanError == null) {
                Text(
                    state.scanStatusMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }

            // Scanned pages preview strip
            if (state.scannedPages.isNotEmpty()) {
                Text(
                    "Scanned Pages (${state.scannedPages.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    itemsIndexed(
                        state.scannedPages,
                        key = { idx, page -> "${page.pageNumber}-${page.bytes.size}-$idx" }
                    ) { index, page ->
                        ScannedPageCard(
                            page = page,
                            displayIndex = index + 1,
                            onRotate = { onRotatePage(index) },
                            onDelete = { onRemovePage(index) }
                        )
                    }
                }

                // Export & Quick Copy Actions
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FilledTonalButton(
                            onClick = onEditScans,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Edit, Cleanup & Layout (Crop / B&W / ID Card)")
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = onSavePdf,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Save PDF")
                            }
                            OutlinedButton(
                                onClick = onSaveImages,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Save JPG")
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = onSharePdf,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Share PDF")
                            }
                            FilledTonalButton(
                                onClick = onPrintScans,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Rounded.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Print Copy")
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun ScannedPageCard(
    page: ScannedPage,
    displayIndex: Int,
    onRotate: () -> Unit,
    onDelete: () -> Unit
) {
    val bitmap = remember(page.bytes) {
        BitmapFactory.decodeByteArray(page.bytes, 0, page.bytes.size)?.asImageBitmap()
    }
    Card(
        modifier = Modifier.width(168.dp),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(210.dp)
                    .background(Color(0xFFE2E8F0)),
                contentAlignment = Alignment.Center
            ) {
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap,
                        contentDescription = "Scanned page $displayIndex",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(6.dp)
                            .graphicsLayer { rotationZ = page.rotationDegrees.toFloat() }
                    )
                } else {
                    Icon(Icons.Rounded.BrokenImage, contentDescription = null)
                }
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = Color(0xCC0F172A),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                ) {
                    Text(
                        "Page $displayIndex",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                IconButton(onClick = onRotate) {
                    Icon(Icons.AutoMirrored.Rounded.RotateRight, contentDescription = "Rotate page")
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove page")
                }
            }
        }
    }
}
