package com.plainprint.app.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.plainprint.app.MainUiState
import com.plainprint.app.editor.EditablePage
import com.plainprint.app.editor.EditorEngine
import com.plainprint.core.model.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

private enum class EditorTab(val label: String) {
    PAGES("Pages"),
    CROP("Crop"),
    CLEANUP("Cleanup"),
    LAYOUT("Layout"),
    ANNOTATE("Sign/Text")
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EditorScreen(
    state: MainUiState,
    editorEngine: EditorEngine,
    onBack: () -> Unit,
    onAddFiles: () -> Unit,
    onTakePhoto: () -> Unit,
    onSelectPage: (Int) -> Unit,
    onMovePage: (Int, Int) -> Unit,
    onDuplicatePage: (Int) -> Unit,
    onDeletePage: (Int) -> Unit,
    onRotatePage: () -> Unit,
    onUpdateCrop: (CropRect) -> Unit,
    onAutoTrim: () -> Unit,
    onUpdateFilter: (CleanupFilter) -> Unit,
    onApplyFilterAll: (CleanupFilter) -> Unit,
    onUpdateTone: (Float, Float) -> Unit,
    onResetPageAdjustments: () -> Unit,
    onAddRedaction: (CropRect) -> Unit,
    onAddTextStamp: (String) -> Unit,
    onAddSignature: (List<List<NormPoint>>, Boolean) -> Unit,
    onStampSavedSignature: () -> Unit,
    onMoveAnnotation: (String, Float, Float) -> Unit,
    onDeleteAnnotation: (String) -> Unit,
    onUpdateLayout: ((LayoutSettings) -> LayoutSettings) -> Unit,
    onToggleSheetPreview: (Boolean) -> Unit,
    onSelectSheetIndex: (Int) -> Unit,
    onSavePdf: () -> Unit,
    onSharePdf: () -> Unit,
    onPrintPrepared: () -> Unit
) {
    val pages = state.editorPages
    val selectedIdx = state.selectedEditorPageIndex.coerceIn(0, (pages.size - 1).coerceAtLeast(0))
    val currentPage = pages.getOrNull(selectedIdx)

    var activeTab by remember { mutableStateOf(EditorTab.CLEANUP) }
    var isCroppingMode by remember { mutableStateOf(false) }
    var draftCrop by remember(currentPage?.id, currentPage?.adjustments?.crop) {
        mutableStateOf(currentPage?.adjustments?.crop ?: CropRect.FULL)
    }
    var uncroppedPreview by remember { mutableStateOf<Bitmap?>(null) }

    var isRedactingMode by remember { mutableStateOf(false) }
    var showTextStampDialog by remember { mutableStateOf(false) }
    var showSignatureDialog by remember { mutableStateOf(false) }

    LaunchedEffect(isCroppingMode, currentPage?.id, currentPage?.adjustments?.rotationDegrees) {
        if (isCroppingMode && currentPage != null) {
            val fullPage = currentPage.copy(adjustments = currentPage.adjustments.copy(crop = CropRect.FULL))
            uncroppedPreview = editorEngine.renderPagePreview(fullPage, maxDim = 1000, includeAnnotations = false)
        } else {
            uncroppedPreview = null
        }
    }

    LaunchedEffect(activeTab) {
        if (activeTab != EditorTab.CROP && isCroppingMode) {
            isCroppingMode = false
        }
        if (activeTab != EditorTab.ANNOTATE && isRedactingMode) {
            isRedactingMode = false
        }
        if (activeTab == EditorTab.LAYOUT && !state.editorShowSheetPreview && pages.isNotEmpty()) {
            onToggleSheetPreview(true)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Prepare & Edit", fontWeight = FontWeight.SemiBold)
                        if (pages.isNotEmpty()) {
                            Text(
                                "${pages.size} page(s) · ${state.editorSheetCount} sheet(s) (${state.editorLayout.preset.shortLabel})",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (pages.isNotEmpty()) {
                        IconButton(onClick = onSavePdf, enabled = !state.isEditorBusy) {
                            Icon(Icons.Rounded.Download, contentDescription = "Save PDF")
                        }
                        IconButton(onClick = onSharePdf, enabled = !state.isEditorBusy) {
                            Icon(Icons.Rounded.Share, contentDescription = "Share PDF")
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        },
        bottomBar = {
            if (pages.isNotEmpty()) {
                Surface(shadowElevation = 8.dp, color = MaterialTheme.colorScheme.surface) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { onToggleSheetPreview(!state.editorShowSheetPreview) },
                            modifier = Modifier.height(48.dp),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(
                                if (state.editorShowSheetPreview) Icons.Rounded.Edit else Icons.Rounded.GridView,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(if (state.editorShowSheetPreview) "Page" else "Sheet")
                        }
                        Button(
                            onClick = onPrintPrepared,
                            enabled = !state.isEditorBusy,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            if (state.isEditorBusy) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Preparing…")
                            } else {
                                Icon(Icons.Rounded.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Print (${state.editorSheetCount} sheet)", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        if (pages.isEmpty()) {
            EmptyEditorPlaceholder(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(24.dp),
                onAddFiles = onAddFiles,
                onTakePhoto = onTakePhoto
            )
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Main Preview Area
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFFE2E8F0))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(310.dp)
                        .padding(10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (isCroppingMode && uncroppedPreview != null) {
                        CropOverlayCanvas(
                            bitmap = uncroppedPreview!!,
                            crop = draftCrop,
                            onCropChange = { draftCrop = it }
                        )
                    } else if (state.editorShowSheetPreview) {
                        val sheetBmp = state.editorSheetPreview
                        if (sheetBmp != null) {
                            Image(
                                bitmap = sheetBmp.asImageBitmap(),
                                contentDescription = "Sheet layout preview",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            CircularProgressIndicator()
                        }
                        if (state.editorSheetCount > 1) {
                            Row(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .background(Color(0xCC0F172A), RoundedCornerShape(20.dp))
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(
                                    onClick = { onSelectSheetIndex(state.editorSheetPreviewIndex - 1) },
                                    enabled = state.editorSheetPreviewIndex > 0,
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = "Prev sheet", tint = Color.White)
                                }
                                Text(
                                    "Sheet ${state.editorSheetPreviewIndex + 1} / ${state.editorSheetCount}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.White
                                )
                                IconButton(
                                    onClick = { onSelectSheetIndex(state.editorSheetPreviewIndex + 1) },
                                    enabled = state.editorSheetPreviewIndex < state.editorSheetCount - 1,
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "Next sheet", tint = Color.White)
                                }
                            }
                        }
                    } else {
                        val pageBmp = state.editorPagePreview
                        if (pageBmp != null) {
                            if (isRedactingMode) {
                                RedactDrawCanvas(
                                    bitmap = pageBmp,
                                    onBoxDrawn = { box ->
                                        onAddRedaction(box)
                                        isRedactingMode = false
                                    }
                                )
                            } else {
                                Image(
                                    bitmap = pageBmp.asImageBitmap(),
                                    contentDescription = "Edited page preview",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        } else {
                            CircularProgressIndicator()
                        }
                    }

                    if (state.isEditorBusy) {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.TopCenter)
                        )
                    }
                }
            }

            // Thumbnail strip + Add Page button
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                itemsIndexed(pages, key = { _, p -> p.id }) { idx, page ->
                    val isSelected = idx == selectedIdx
                    val thumb = state.editorThumbnails[page.id]
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .border(
                                width = if (isSelected) 2.dp else 1.dp,
                                color = if (isSelected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                                shape = RoundedCornerShape(10.dp)
                            )
                            .background(MaterialTheme.colorScheme.surface)
                            .clickable {
                                isCroppingMode = false
                                onSelectPage(idx)
                            }
                            .padding(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(56.dp, 74.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0xFFF1F5F9)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (thumb != null) {
                                Image(
                                    bitmap = thumb.asImageBitmap(),
                                    contentDescription = "Page ${idx + 1}",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = if (isSelected) MaterialTheme.colorScheme.primary else Color(0xAA0F172A),
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(3.dp)
                            ) {
                                Text(
                                    "${idx + 1}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                }
                item {
                    OutlinedButton(
                        onClick = onAddFiles,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.height(74.dp)
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Rounded.Add, contentDescription = null)
                            Text("Add", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }

            // Tool Tabs
            ScrollableTabRow(
                selectedTabIndex = EditorTab.entries.indexOf(activeTab),
                edgePadding = 0.dp,
                containerColor = MaterialTheme.colorScheme.background
            ) {
                EditorTab.entries.forEach { tab ->
                    Tab(
                        selected = activeTab == tab,
                        onClick = { activeTab = tab },
                        text = { Text(tab.label, maxLines = 1) }
                    )
                }
            }

            // Tab Controls Panel
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    when (activeTab) {
                        EditorTab.PAGES -> PagesTabContent(
                            pageIndex = selectedIdx,
                            pageCount = pages.size,
                            onMoveLeft = { onMovePage(selectedIdx, selectedIdx - 1) },
                            onMoveRight = { onMovePage(selectedIdx, selectedIdx + 1) },
                            onRotate = onRotatePage,
                            onDuplicate = { onDuplicatePage(selectedIdx) },
                            onDelete = { onDeletePage(selectedIdx) },
                            onAddFiles = onAddFiles,
                            onTakePhoto = onTakePhoto
                        )

                        EditorTab.CROP -> CropTabContent(
                            isCroppingMode = isCroppingMode,
                            hasCrop = currentPage?.adjustments?.crop?.isFullPage == false,
                            onEnterCropMode = {
                                onToggleSheetPreview(false)
                                isCroppingMode = true
                            },
                            onApplyCrop = {
                                onUpdateCrop(draftCrop)
                                isCroppingMode = false
                            },
                            onCancelCrop = {
                                draftCrop = currentPage?.adjustments?.crop ?: CropRect.FULL
                                isCroppingMode = false
                            },
                            onAutoTrim = {
                                isCroppingMode = false
                                onAutoTrim()
                            },
                            onResetCrop = {
                                draftCrop = CropRect.FULL
                                onUpdateCrop(CropRect.FULL)
                                isCroppingMode = false
                            }
                        )

                        EditorTab.CLEANUP -> CleanupTabContent(
                            adjustments = currentPage?.adjustments ?: PageAdjustments(),
                            pageCount = pages.size,
                            onSelectFilter = {
                                onToggleSheetPreview(false)
                                onUpdateFilter(it)
                            },
                            onApplyFilterAll = onApplyFilterAll,
                            onToneChange = { b, c ->
                                onToggleSheetPreview(false)
                                onUpdateTone(b, c)
                            },
                            onReset = onResetPageAdjustments
                        )

                        EditorTab.LAYOUT -> LayoutTabContent(
                            layout = state.editorLayout,
                            pageCount = pages.size,
                            onUpdateLayout = { transform ->
                                onUpdateLayout(transform)
                                onToggleSheetPreview(true)
                            }
                        )

                        EditorTab.ANNOTATE -> AnnotateTabContent(
                            annotations = currentPage?.annotations.orEmpty(),
                            hasSavedSignature = state.savedSignature.isNotEmpty(),
                            isRedactingMode = isRedactingMode,
                            onOpenSignaturePad = {
                                onToggleSheetPreview(false)
                                showSignatureDialog = true
                            },
                            onStampSavedSignature = {
                                onToggleSheetPreview(false)
                                onStampSavedSignature()
                            },
                            onOpenTextStamp = {
                                onToggleSheetPreview(false)
                                showTextStampDialog = true
                            },
                            onToggleRedact = {
                                onToggleSheetPreview(false)
                                isRedactingMode = !isRedactingMode
                            },
                            onNudgeAnnotation = onMoveAnnotation,
                            onDeleteAnnotation = onDeleteAnnotation
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }

    if (showTextStampDialog) {
        TextStampDialog(
            onDismiss = { showTextStampDialog = false },
            onAddStamp = { text ->
                onAddTextStamp(text)
                showTextStampDialog = false
            }
        )
    }

    if (showSignatureDialog) {
        SignaturePadDialog(
            onDismiss = { showSignatureDialog = false },
            onSave = { strokes, saveDefault ->
                onAddSignature(strokes, saveDefault)
                showSignatureDialog = false
            }
        )
    }
}

@Composable
private fun EmptyEditorPlaceholder(
    modifier: Modifier,
    onAddFiles: () -> Unit,
    onTakePhoto: () -> Unit
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            Icons.Rounded.AutoFixHigh,
            contentDescription = null,
            modifier = Modifier.size(56.dp),
            tint = MaterialTheme.colorScheme.primary
        )
        Spacer(Modifier.height(12.dp))
        Text(
            "Prepare, Clean & Arrange Pages",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "Import PDFs or photos to crop borders, boost faint text, merge pages, arrange ID cards 2-on-1, or add a signature before printing.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(onClick = onAddFiles, shape = RoundedCornerShape(12.dp)) {
                Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Pick Files")
            }
            OutlinedButton(onClick = onTakePhoto, shape = RoundedCornerShape(12.dp)) {
                Icon(Icons.Rounded.PhotoCamera, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Take Photo")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PagesTabContent(
    pageIndex: Int,
    pageCount: Int,
    onMoveLeft: () -> Unit,
    onMoveRight: () -> Unit,
    onRotate: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    onAddFiles: () -> Unit,
    onTakePhoto: () -> Unit
) {
    Text(
        "Page ${pageIndex + 1} of $pageCount",
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FilledTonalButton(onClick = onMoveLeft, enabled = pageIndex > 0) {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = null, modifier = Modifier.size(18.dp))
            Text("Move Left")
        }
        FilledTonalButton(onClick = onMoveRight, enabled = pageIndex < pageCount - 1) {
            Text("Move Right")
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, modifier = Modifier.size(18.dp))
        }
        FilledTonalButton(onClick = onRotate) {
            Icon(Icons.AutoMirrored.Rounded.RotateRight, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
            Text("Rotate 90°")
        }
        FilledTonalButton(onClick = onDuplicate) {
            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Duplicate")
        }
        OutlinedButton(
            onClick = onDelete,
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
        ) {
            Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Delete")
        }
    }
    HorizontalDivider()
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = onAddFiles, modifier = Modifier.weight(1f)) {
            Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Merge PDF/Images")
        }
        OutlinedButton(onClick = onTakePhoto, modifier = Modifier.weight(1f)) {
            Icon(Icons.Rounded.PhotoCamera, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Add Photo")
        }
    }
}

@Composable
private fun CropTabContent(
    isCroppingMode: Boolean,
    hasCrop: Boolean,
    onEnterCropMode: () -> Unit,
    onApplyCrop: () -> Unit,
    onCancelCrop: () -> Unit,
    onAutoTrim: () -> Unit,
    onResetCrop: () -> Unit
) {
    if (isCroppingMode) {
        Text(
            "Drag the blue corners on the image above to crop.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onApplyCrop, modifier = Modifier.weight(1f)) {
                Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Apply Crop")
            }
            OutlinedButton(onClick = onCancelCrop, modifier = Modifier.weight(1f)) {
                Text("Cancel")
            }
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onEnterCropMode, modifier = Modifier.weight(1f)) {
                Icon(Icons.Rounded.Crop, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Manual Crop")
            }
            FilledTonalButton(onClick = onAutoTrim, modifier = Modifier.weight(1f)) {
                Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Auto-Trim")
            }
        }
        if (hasCrop) {
            TextButton(onClick = onResetCrop) {
                Text("Reset to Full Page")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CleanupTabContent(
    adjustments: PageAdjustments,
    pageCount: Int,
    onSelectFilter: (CleanupFilter) -> Unit,
    onApplyFilterAll: (CleanupFilter) -> Unit,
    onToneChange: (Float, Float) -> Unit,
    onReset: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("Scan & Doc Cleanup", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        if (!adjustments.isDefault) {
            TextButton(onClick = onReset) { Text("Reset") }
        }
    }

    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CleanupFilter.entries.forEach { filter ->
            FilterChip(
                selected = adjustments.filter == filter,
                onClick = { onSelectFilter(filter) },
                label = { Text(filter.displayName) }
            )
        }
    }

    if (pageCount > 1) {
        OutlinedButton(
            onClick = { onApplyFilterAll(adjustments.filter) },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp)
        ) {
            Text("Apply \"${adjustments.filter.displayName}\" to All $pageCount Pages")
        }
    }

    Column {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Brightness", style = MaterialTheme.typography.labelMedium)
            Text("${(adjustments.brightness * 100).toInt()}%", style = MaterialTheme.typography.labelSmall)
        }
        Slider(
            value = adjustments.brightness,
            onValueChange = { onToneChange(it, adjustments.contrast) },
            valueRange = -0.35f..0.35f
        )

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Contrast", style = MaterialTheme.typography.labelMedium)
            Text("${(adjustments.contrast * 100).toInt()}%", style = MaterialTheme.typography.labelSmall)
        }
        Slider(
            value = adjustments.contrast,
            onValueChange = { onToneChange(adjustments.brightness, it) },
            valueRange = 0.6f..1.8f
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LayoutTabContent(
    layout: LayoutSettings,
    pageCount: Int,
    onUpdateLayout: ((LayoutSettings) -> LayoutSettings) -> Unit
) {
    Text("Print Sheet Layout", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        LayoutPreset.entries.forEach { preset ->
            FilterChip(
                selected = layout.preset == preset,
                onClick = { onUpdateLayout { it.copy(preset = preset) } },
                label = { Text(preset.shortLabel) }
            )
        }
    }

    if (layout.preset == LayoutPreset.ID_CARD_A4 && pageCount < 2) {
        Text(
            "Tip: Use \"+ Add\" above to add the back of your ID card so Front + Back print centered on one A4 sheet.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.secondary
        )
    } else if (layout.preset == LayoutPreset.PHOTO_GRID) {
        Text(
            "Repeats each selected page in a 2×2 photo grid with dashed cut guides.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    Text("Scaling", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ScaleMode.entries.forEach { mode ->
            FilterChip(
                selected = layout.scaleMode == mode,
                onClick = { onUpdateLayout { it.copy(scaleMode = mode) } },
                label = { Text(mode.displayName) }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AnnotateTabContent(
    annotations: List<AnnotationItem>,
    hasSavedSignature: Boolean,
    isRedactingMode: Boolean,
    onOpenSignaturePad: () -> Unit,
    onStampSavedSignature: () -> Unit,
    onOpenTextStamp: () -> Unit,
    onToggleRedact: () -> Unit,
    onNudgeAnnotation: (String, Float, Float) -> Unit,
    onDeleteAnnotation: (String) -> Unit
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = onOpenSignaturePad) {
            Icon(Icons.Rounded.Draw, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Draw Signature")
        }
        if (hasSavedSignature) {
            FilledTonalButton(onClick = onStampSavedSignature) {
                Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Saved Sig")
            }
        }
        FilledTonalButton(onClick = onOpenTextStamp) {
            Icon(Icons.Rounded.TextFields, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Text / Date")
        }
        FilterChip(
            selected = isRedactingMode,
            onClick = onToggleRedact,
            label = { Text(if (isRedactingMode) "Drag on Page…" else "Redact Box") },
            leadingIcon = { Icon(Icons.Rounded.Rectangle, contentDescription = null, modifier = Modifier.size(16.dp)) }
        )
    }

    if (isRedactingMode) {
        Text(
            "Drag a rectangle over sensitive details on the page preview above to black them out.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.secondary
        )
    }

    if (annotations.isNotEmpty()) {
        HorizontalDivider()
        Text("On This Page", style = MaterialTheme.typography.labelLarge)
        annotations.forEach { ann ->
            val label = when (ann) {
                is AnnotationItem.TextStamp -> "Stamp: \"${ann.text}\""
                is AnnotationItem.SignatureOverlay -> "Signature"
                is AnnotationItem.RedactionBox -> "Redaction Box"
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                IconButton(onClick = { onNudgeAnnotation(ann.id, -0.05f, 0f) }, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = "Move left", modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = { onNudgeAnnotation(ann.id, 0f, -0.05f) }, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Move up", modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = { onNudgeAnnotation(ann.id, 0f, 0.05f) }, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Move down", modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = { onNudgeAnnotation(ann.id, 0.05f, 0f) }, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "Move right", modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = { onDeleteAnnotation(ann.id) }, modifier = Modifier.size(32.dp)) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = "Delete annotation",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun CropOverlayCanvas(
    bitmap: Bitmap,
    crop: CropRect,
    onCropChange: (CropRect) -> Unit
) {
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    var activeHandle by remember { mutableStateOf(0) } // 1=TL, 2=TR, 3=BL, 4=BR, 5=MOVE
    var currentCrop by remember(crop) { mutableStateOf(crop.normalized()) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { boxSize = it },
        contentAlignment = Alignment.Center
    ) {
        // Compute fitted image rectangle inside container
        val cw = boxSize.width.toFloat().coerceAtLeast(1f)
        val ch = boxSize.height.toFloat().coerceAtLeast(1f)
        val scale = minOf(cw / bitmap.width, ch / bitmap.height)
        val imgW = bitmap.width * scale
        val imgH = bitmap.height * scale
        val offX = (cw - imgW) / 2f
        val offY = (ch - imgH) / 2f

        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = "Crop preview",
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize()
        )

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(imgW, imgH, offX, offY) {
                    detectDragGestures(
                        onDragStart = { pos ->
                            val lx = offX + currentCrop.left * imgW
                            val rx = offX + currentCrop.right * imgW
                            val ty = offY + currentCrop.top * imgH
                            val by = offY + currentCrop.bottom * imgH
                            val tol = 56f
                            activeHandle = when {
                                abs(pos.x - lx) < tol && abs(pos.y - ty) < tol -> 1
                                abs(pos.x - rx) < tol && abs(pos.y - ty) < tol -> 2
                                abs(pos.x - lx) < tol && abs(pos.y - by) < tol -> 3
                                abs(pos.x - rx) < tol && abs(pos.y - by) < tol -> 4
                                pos.x in lx..rx && pos.y in ty..by -> 5
                                else -> 0
                            }
                        },
                        onDrag = { change, drag ->
                            change.consume()
                            val dx = drag.x / imgW.coerceAtLeast(1f)
                            val dy = drag.y / imgH.coerceAtLeast(1f)
                            val updated = when (activeHandle) {
                                1 -> currentCrop.copy(left = currentCrop.left + dx, top = currentCrop.top + dy).normalized()
                                2 -> currentCrop.copy(right = currentCrop.right + dx, top = currentCrop.top + dy).normalized()
                                3 -> currentCrop.copy(left = currentCrop.left + dx, bottom = currentCrop.bottom + dy).normalized()
                                4 -> currentCrop.copy(right = currentCrop.right + dx, bottom = currentCrop.bottom + dy).normalized()
                                5 -> {
                                    val w = currentCrop.width
                                    val h = currentCrop.height
                                    val nl = (currentCrop.left + dx).coerceIn(0f, 1f - w)
                                    val nt = (currentCrop.top + dy).coerceIn(0f, 1f - h)
                                    CropRect(nl, nt, nl + w, nt + h)
                                }
                                else -> currentCrop
                            }
                            currentCrop = updated
                            onCropChange(updated)
                        }
                    )
                }
        ) {
            if (imgW <= 1f || imgH <= 1f) return@Canvas
            val lx = offX + currentCrop.left * imgW
            val ty = offY + currentCrop.top * imgH
            val rx = offX + currentCrop.right * imgW
            val by = offY + currentCrop.bottom * imgH

            // Dim outside crop area
            val dim = Color(0x88000000)
            drawRect(dim, Offset(offX, offY), Size(imgW, (ty - offY).coerceAtLeast(0f)))
            drawRect(dim, Offset(offX, by), Size(imgW, (offY + imgH - by).coerceAtLeast(0f)))
            drawRect(dim, Offset(offX, ty), Size((lx - offX).coerceAtLeast(0f), (by - ty).coerceAtLeast(0f)))
            drawRect(dim, Offset(rx, ty), Size((offX + imgW - rx).coerceAtLeast(0f), (by - ty).coerceAtLeast(0f)))

            val accent = Color(0xFF0284C7)
            drawRect(
                color = accent,
                topLeft = Offset(lx, ty),
                size = Size(rx - lx, by - ty),
                style = Stroke(width = 3f)
            )
            val handleRadius = 11f
            listOf(
                Offset(lx, ty),
                Offset(rx, ty),
                Offset(lx, by),
                Offset(rx, by)
            ).forEach { corner ->
                drawCircle(Color.White, radius = handleRadius, center = corner)
                drawCircle(accent, radius = handleRadius, center = corner, style = Stroke(width = 4f))
            }
        }
    }
}

@Composable
private fun RedactDrawCanvas(
    bitmap: Bitmap,
    onBoxDrawn: (CropRect) -> Unit
) {
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    var dragStart by remember { mutableStateOf<Offset?>(null) }
    var dragEnd by remember { mutableStateOf<Offset?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { boxSize = it },
        contentAlignment = Alignment.Center
    ) {
        val cw = boxSize.width.toFloat().coerceAtLeast(1f)
        val ch = boxSize.height.toFloat().coerceAtLeast(1f)
        val scale = minOf(cw / bitmap.width, ch / bitmap.height)
        val imgW = bitmap.width * scale
        val imgH = bitmap.height * scale
        val offX = (cw - imgW) / 2f
        val offY = (ch - imgH) / 2f

        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = "Redact canvas",
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize()
        )

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(imgW, imgH, offX, offY) {
                    detectDragGestures(
                        onDragStart = { pos ->
                            dragStart = pos
                            dragEnd = pos
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            dragEnd = change.position
                        },
                        onDragEnd = {
                            val s = dragStart
                            val e = dragEnd
                            dragStart = null
                            dragEnd = null
                            if (s != null && e != null && imgW > 1f && imgH > 1f) {
                                val l = ((minOf(s.x, e.x) - offX) / imgW).coerceIn(0f, 0.98f)
                                val t = ((minOf(s.y, e.y) - offY) / imgH).coerceIn(0f, 0.98f)
                                val r = ((maxOf(s.x, e.x) - offX) / imgW).coerceIn(l + 0.02f, 1f)
                                val b = ((maxOf(s.y, e.y) - offY) / imgH).coerceIn(t + 0.02f, 1f)
                                onBoxDrawn(CropRect(l, t, r, b))
                            }
                        }
                    )
                }
        ) {
            val s = dragStart
            val e = dragEnd
            if (s != null && e != null) {
                drawRect(
                    color = Color(0xBB000000),
                    topLeft = Offset(minOf(s.x, e.x), minOf(s.y, e.y)),
                    size = Size(abs(e.x - s.x), abs(e.y - s.y))
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TextStampDialog(
    onDismiss: () -> Unit,
    onAddStamp: (String) -> Unit
) {
    val today = remember { SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date()) }
    var text by remember { mutableStateOf(today) }
    val presets = listOf(today, "APPROVED", "COPY", "PAID", "CONFIDENTIAL")

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Text / Date Stamp") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Stamp text") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    presets.forEach { preset ->
                        SuggestionChip(
                            onClick = { text = preset },
                            label = { Text(preset) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onAddStamp(text) }, enabled = text.isNotBlank()) {
                Text("Add")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun SignaturePadDialog(
    onDismiss: () -> Unit,
    onSave: (List<List<NormPoint>>, Boolean) -> Unit
) {
    var strokes by remember { mutableStateOf<List<List<Offset>>>(emptyList()) }
    var activeStroke by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var padSize by remember { mutableStateOf(IntSize(1, 1)) }
    var saveAsDefault by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Draw Signature") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(190.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White)
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
                        .onSizeChanged { padSize = it }
                ) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                detectDragGestures(
                                    onDragStart = { pos -> activeStroke = listOf(pos) },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        activeStroke = activeStroke + change.position
                                    },
                                    onDragEnd = {
                                        if (activeStroke.size >= 2) {
                                            strokes = strokes + listOf(activeStroke)
                                        }
                                        activeStroke = emptyList()
                                    }
                                )
                            }
                    ) {
                        val all = if (activeStroke.isNotEmpty()) strokes + listOf(activeStroke) else strokes
                        all.forEach { pts ->
                            if (pts.size >= 2) {
                                val path = Path().apply {
                                    moveTo(pts.first().x, pts.first().y)
                                    for (i in 1 until pts.size) lineTo(pts[i].x, pts[i].y)
                                }
                                drawPath(
                                    path = path,
                                    color = Color(0xFF0F172A),
                                    style = Stroke(
                                        width = 6f,
                                        cap = StrokeCap.Round,
                                        join = StrokeJoin.Round
                                    )
                                )
                            }
                        }
                    }
                    if (strokes.isEmpty() && activeStroke.isEmpty()) {
                        Text(
                            "Sign here with your finger",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.Gray,
                            modifier = Modifier.align(Alignment.Center)
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = saveAsDefault, onCheckedChange = { saveAsDefault = it })
                        Text("Save for reuse", style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton(onClick = { strokes = emptyList(); activeStroke = emptyList() }) {
                        Text("Clear")
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val w = padSize.width.toFloat().coerceAtLeast(1f)
                    val h = padSize.height.toFloat().coerceAtLeast(1f)
                    val norm = strokes.map { s ->
                        s.map { pt -> NormPoint((pt.x / w).coerceIn(0f, 1f), (pt.y / h).coerceIn(0f, 1f)) }
                    }
                    onSave(norm, saveAsDefault)
                },
                enabled = strokes.isNotEmpty()
            ) {
                Text("Stamp Signature")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
