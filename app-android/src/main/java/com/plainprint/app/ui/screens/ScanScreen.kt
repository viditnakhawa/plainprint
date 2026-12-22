package com.plainprint.app.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.plainprint.app.MainUiState
import com.plainprint.app.ui.components.*
import com.plainprint.app.ui.icons.AppIcons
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

    var previewIndex by remember { mutableIntStateOf(0) }
    LaunchedEffect(state.scannedPages.size) {
        if (state.scannedPages.isNotEmpty()) {
            previewIndex = state.scannedPages.lastIndex
        } else {
            previewIndex = 0
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Scan", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(AppIcons.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (state.scannedPages.isNotEmpty() && !state.isScanning) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.padding(end = 8.dp)
                        ) {
                            IconButton(onClick = onClearPages) {
                                Icon(AppIcons.DeleteSweep, contentDescription = "Clear scans")
                            }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        },
        bottomBar = {
            FloatingPillDock {
                if (state.isScanning) {
                    BouncyPillButton(
                        onClick = onCancelScan,
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                        modifier = Modifier.weight(1f)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onError
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(state.scanStatusMessage ?: "Scanning… Tap to cancel")
                    }
                } else {
                    BouncyPillButton(
                        onClick = { onStartScan(false) },
                        enabled = state.activePrinter?.supportsScan == true,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(AppIcons.DocumentScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (state.scannedPages.isEmpty()) "Start Scan" else "New Scan", fontWeight = FontWeight.Bold)
                    }
                    if (state.scannedPages.isNotEmpty()) {
                        BouncyTonalPillButton(
                            onClick = { onStartScan(true) },
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
                        ) {
                            Icon(AppIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Add")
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
            // Scan settings card
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Scanner Settings", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        if (state.isLoadingScannerCaps) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Source", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = options.source == ScanSource.PLATEN,
                                onClick = { onUpdateOptions { it.copy(source = ScanSource.PLATEN) } },
                                shape = CircleShape,
                                label = { Text("Flatbed Glass") },
                                leadingIcon = { Icon(AppIcons.CropSquare, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                enabled = caps == null || caps.supportsPlaten
                            )
                            FilterChip(
                                selected = options.source == ScanSource.ADF,
                                onClick = { onUpdateOptions { it.copy(source = ScanSource.ADF) } },
                                shape = CircleShape,
                                label = { Text("ADF Feeder") },
                                leadingIcon = { Icon(AppIcons.Layers, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                enabled = caps == null || caps.supportsAdf
                            )
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Color Mode", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            availableColors.forEach { mode ->
                                FilterChip(
                                    selected = options.colorMode == mode,
                                    onClick = { onUpdateOptions { it.copy(colorMode = mode) } },
                                    shape = CircleShape,
                                    label = { Text(mode.displayName) }
                                )
                            }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Resolution (DPI)", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            availableRes.take(5).forEach { dpi ->
                                FilterChip(
                                    selected = options.resolutionDpi == dpi,
                                    onClick = { onUpdateOptions { it.copy(resolutionDpi = dpi) } },
                                    shape = CircleShape,
                                    label = { Text("$dpi") }
                                )
                            }
                        }
                    }
                }
            }

            state.scanError?.let { err ->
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

            if (!state.isScanning && state.scanStatusMessage != null && state.scanError == null) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    Text(
                        state.scanStatusMessage,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }
            }

            AnimatedVisibility(
                visible = state.scannedPages.isNotEmpty(),
                enter = fadeIn() + expandVertically(animationSpec = ExpressiveMotion.bouncySpring()),
                exit = fadeOut() + shrinkVertically()
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    val activeIdx = previewIndex.coerceIn(0, (state.scannedPages.size - 1).coerceAtLeast(0))
                    val activeScan = state.scannedPages.getOrNull(activeIdx)
                    if (activeScan != null) {
                        val activeBitmap = remember(activeScan.bytes, activeScan.rotationDegrees) {
                            decodeAndRotateScan(activeScan.bytes, activeScan.rotationDegrees, maxDim = 1100)
                        }
                        if (activeBitmap != null) {
                            DocumentPaperFrame(
                                bitmap = activeBitmap,
                                contentDescription = "Scanned page ${activeIdx + 1}",
                                maxHeight = 270.dp,
                                stagePadding = 10.dp
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = Color(0xCC0F172A),
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(10.dp)
                                ) {
                                    Text(
                                        "Page ${activeIdx + 1} / ${state.scannedPages.size}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                                Row(
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(8.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                                        shadowElevation = 2.dp
                                    ) {
                                        IconButton(
                                            onClick = { onRotatePage(activeIdx) },
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Icon(AppIcons.RotateRight, contentDescription = "Rotate page", modifier = Modifier.size(18.dp))
                                        }
                                    }
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                                        shadowElevation = 2.dp
                                    ) {
                                        IconButton(
                                            onClick = { onRemovePage(activeIdx) },
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Icon(
                                                AppIcons.DeleteOutline,
                                                contentDescription = "Remove page",
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (state.scannedPages.size > 1) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            itemsIndexed(
                                state.scannedPages,
                                key = { idx, page -> "${page.pageNumber}-${page.bytes.size}-$idx" }
                            ) { index, page ->
                                ScannedThumbPill(
                                    page = page,
                                    displayIndex = index + 1,
                                    selected = index == activeIdx,
                                    onClick = { previewIndex = index }
                                )
                            }
                        }
                    }

                    // Export & Edit Card
                    Surface(
                        shape = RoundedCornerShape(26.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            BouncyTonalPillButton(
                                onClick = onEditScans,
                                modifier = Modifier.fillMaxWidth(),
                                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                            ) {
                                Icon(AppIcons.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Edit, Cleanup & Layout (Crop / B&W / ID Card)")
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                BouncyPillButton(
                                    onClick = onSavePdf,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(AppIcons.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Save PDF")
                                }
                                BouncyOutlinedPillButton(
                                    onClick = onSaveImages,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(AppIcons.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Save JPG")
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                BouncyOutlinedPillButton(
                                    onClick = onSharePdf,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(AppIcons.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Share PDF")
                                }
                                BouncyTonalPillButton(
                                    onClick = onPrintScans,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(AppIcons.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Print Copy")
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun ScannedThumbPill(
    page: ScannedPage,
    displayIndex: Int,
    selected: Boolean,
    onClick: () -> Unit
) {
    val thumb = remember(page.bytes, page.rotationDegrees) {
        decodeAndRotateScan(page.bytes, page.rotationDegrees, maxDim = 220)
    }
    val ratio = if (thumb != null) {
        (thumb.width.toFloat() / thumb.height.toFloat().coerceAtLeast(1f)).coerceIn(0.55f, 1.6f)
    } else 0.72f

    Surface(
        modifier = Modifier
            .height(94.dp)
            .aspectRatio(ratio)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = Color.White,
        shadowElevation = if (selected) 4.dp else 1.dp,
        border = BorderStroke(
            width = if (selected) 2.5.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (thumb != null) {
                Image(
                    bitmap = thumb.asImageBitmap(),
                    contentDescription = "Page $displayIndex",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(AppIcons.BrokenImage, contentDescription = null, modifier = Modifier.align(Alignment.Center))
            }
            Surface(
                shape = CircleShape,
                color = if (selected) MaterialTheme.colorScheme.primary else Color(0xAA0F172A),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(4.dp)
            ) {
                Text(
                    "$displayIndex",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                )
            }
        }
    }
}

private fun decodeAndRotateScan(bytes: ByteArray, rotationDegrees: Int, maxDim: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    var sample = 1
    val largest = maxOf(bounds.outWidth, bounds.outHeight)
    while (largest / sample > maxDim) sample *= 2
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return null
    val normRot = ((rotationDegrees % 360) + 360) % 360
    if (normRot == 0) return raw
    val matrix = Matrix().apply { postRotate(normRot.toFloat()) }
    val rotated = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
    if (rotated !== raw) raw.recycle()
    return rotated
}
