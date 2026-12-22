package com.plainprint.app.ui.screens

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import com.plainprint.app.editor.EditorEngine
import com.plainprint.app.ui.components.*
import com.plainprint.app.ui.icons.AppIcons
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

@OptIn(ExperimentalMaterial3Api::class)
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
        if (activeTab != EditorTab.CROP && isCroppingMode) isCroppingMode = false
        if (activeTab != EditorTab.ANNOTATE && isRedactingMode) isRedactingMode = false
        if (activeTab == EditorTab.LAYOUT && !state.editorShowSheetPreview && pages.isNotEmpty()) {
            onToggleSheetPreview(true)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Prepare & Edit", fontWeight = FontWeight.Bold)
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
                        Icon(AppIcons.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (pages.isNotEmpty()) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.padding(end = 4.dp)
                        ) {
                            Row {
                                IconButton(onClick = onSavePdf, enabled = !state.isEditorBusy) {
                                    Icon(AppIcons.Download, contentDescription = "Save PDF")
                                }
                                IconButton(onClick = onSharePdf, enabled = !state.isEditorBusy) {
                                    Icon(AppIcons.Share, contentDescription = "Share PDF")
                                }
                            }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        },
        bottomBar = {
            if (pages.isNotEmpty()) {
                FloatingPillDock {
                    BouncyTonalPillButton(
                        onClick = { onToggleSheetPreview(!state.editorShowSheetPreview) },
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Icon(
                            if (state.editorShowSheetPreview) AppIcons.Edit else AppIcons.GridView,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (state.editorShowSheetPreview) "Page" else "Sheet")
                    }
                    BouncyPillButton(
                        onClick = onPrintPrepared,
                        enabled = !state.isEditorBusy,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp)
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
                            Icon(AppIcons.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Print (${state.editorSheetCount} sheet)", fontWeight = FontWeight.Bold)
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
            // Aspect-matched paper preview stage (no weird giant letterbox slabs)
            Box(modifier = Modifier.fillMaxWidth()) {
                when {
                    isCroppingMode && uncroppedPreview != null -> {
                        DocumentPaperFrame(
                            bitmap = uncroppedPreview!!,
                            contentDescription = "Crop preview",
                            maxHeight = 320.dp
                        ) {
                            CropOverlay(
                                crop = draftCrop,
                                onCropChange = { draftCrop = it }
                            )
                        }
                    }
                    state.editorShowSheetPreview -> {
                        val sheetBmp = state.editorSheetPreview
                        if (sheetBmp != null) {
                            DocumentPaperFrame(
                                bitmap = sheetBmp,
                                contentDescription = "Sheet layout preview",
                                maxHeight = 320.dp
                            ) {
                                if (state.editorSheetCount > 1) {
                                    Surface(
                                        shape = CircleShape,
                                        color = Color(0xCC0F172A),
                                        modifier = Modifier
                                            .align(Alignment.BottomCenter)
                                            .padding(8.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            IconButton(
                                                onClick = { onSelectSheetIndex(state.editorSheetPreviewIndex - 1) },
                                                enabled = state.editorSheetPreviewIndex > 0,
                                                modifier = Modifier.size(30.dp)
                                            ) {
                                                Icon(AppIcons.ChevronLeft, contentDescription = "Prev sheet", tint = Color.White)
                                            }
                                            Text(
                                                "Sheet ${state.editorSheetPreviewIndex + 1} / ${state.editorSheetCount}",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = Color.White
                                            )
                                            IconButton(
                                                onClick = { onSelectSheetIndex(state.editorSheetPreviewIndex + 1) },
                                                enabled = state.editorSheetPreviewIndex < state.editorSheetCount - 1,
                                                modifier = Modifier.size(30.dp)
                                            ) {
                                                Icon(AppIcons.ChevronRight, contentDescription = "Next sheet", tint = Color.White)
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(220.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator()
                            }
                        }
                    }
                    else -> {
                        val pageBmp = state.editorPagePreview
                        if (pageBmp != null) {
                            DocumentPaperFrame(
                                bitmap = pageBmp,
                                contentDescription = "Edited page preview",
                                maxHeight = 320.dp
                            ) {
                                if (isRedactingMode) {
                                    RedactOverlay(
                                        onBoxDrawn = { box ->
                                            onAddRedaction(box)
                                            isRedactingMode = false
                                        }
                                    )
                                }
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(220.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator()
                            }
                        }
                    }
                }

                if (state.isEditorBusy) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .align(Alignment.TopCenter)
                            .clip(CircleShape)
                    )
                }
            }

            // Aspect-matched thumbnail strip + Add pill
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                itemsIndexed(pages, key = { _, p -> p.id }) { idx, page ->
                    val isSelected = idx == selectedIdx
                    val thumb = state.editorThumbnails[page.id]
                    val thumbRatio = if (thumb != null) {
                        (thumb.width.toFloat() / thumb.height.toFloat().coerceAtLeast(1f)).coerceIn(0.55f, 1.55f)
                    } else 0.72f

                    Surface(
                        modifier = Modifier
                            .height(78.dp)
                            .aspectRatio(thumbRatio)
                            .clickable {
                                isCroppingMode = false
                                onSelectPage(idx)
                            },
                        shape = RoundedCornerShape(12.dp),
                        color = Color.White,
                        shadowElevation = if (isSelected) 4.dp else 1.dp,
                        border = BorderStroke(
                            width = if (isSelected) 2.5.dp else 1.dp,
                            color = if (isSelected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outlineVariant
                        )
                    ) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            if (thumb != null) {
                                Image(
                                    bitmap = thumb.asImageBitmap(),
                                    contentDescription = "Page ${idx + 1}",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            Surface(
                                shape = CircleShape,
                                color = if (isSelected) MaterialTheme.colorScheme.primary else Color(0xAA0F172A),
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(4.dp)
                            ) {
                                Text(
                                    "${idx + 1}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                }
                item {
                    BouncyTonalPillButton(
                        onClick = onAddFiles,
                        modifier = Modifier.height(54.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        Icon(AppIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Add")
                    }
                }
            }

            // Floating Pill Tool Selector
            FloatingPillSelector(
                items = EditorTab.entries,
                selected = activeTab,
                label = { it.label },
                icon = { tab ->
                    when (tab) {
                        EditorTab.PAGES -> AppIcons.Layers
                        EditorTab.CROP -> AppIcons.Crop
                        EditorTab.CLEANUP -> AppIcons.AutoFixHigh
                        EditorTab.LAYOUT -> AppIcons.GridView
                        EditorTab.ANNOTATE -> AppIcons.Draw
                    }
                },
                onSelect = { activeTab = it }
            )

            // Active Tool Panel with smooth fade transition
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            ) {
                AnimatedContent(
                    targetState = activeTab,
                    transitionSpec = {
                        fadeIn(ExpressiveMotion.snappySpring()) togetherWith
                            fadeOut(ExpressiveMotion.snappySpring())
                    },
                    label = "editorTabContent"
                ) { tab ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        when (tab) {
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
            }

            Spacer(Modifier.height(24.dp))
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
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.tertiaryContainer,
            modifier = Modifier.size(72.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    AppIcons.AutoFixHigh,
                    contentDescription = null,
                    modifier = Modifier.size(34.dp),
                    tint = MaterialTheme.colorScheme.onTertiaryContainer
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(
            "Prepare, Clean & Arrange Pages",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "Import PDFs or photos to crop borders, boost faint text, merge pages, arrange ID cards 2-on-1, or add a signature before printing.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BouncyPillButton(onClick = onAddFiles) {
                Icon(AppIcons.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Pick Files")
            }
            BouncyTonalPillButton(onClick = onTakePhoto) {
                Icon(AppIcons.PhotoCamera, contentDescription = null, modifier = Modifier.size(18.dp))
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
        fontWeight = FontWeight.Bold
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BouncyTonalPillButton(onClick = onMoveLeft, enabled = pageIndex > 0) {
            Icon(AppIcons.ChevronLeft, contentDescription = null, modifier = Modifier.size(18.dp))
            Text("Move Left")
        }
        BouncyTonalPillButton(onClick = onMoveRight, enabled = pageIndex < pageCount - 1) {
            Text("Move Right")
            Icon(AppIcons.ChevronRight, contentDescription = null, modifier = Modifier.size(18.dp))
        }
        BouncyTonalPillButton(onClick = onRotate) {
            Icon(AppIcons.RotateRight, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
            Text("Rotate 90°")
        }
        BouncyTonalPillButton(onClick = onDuplicate) {
            Icon(AppIcons.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Duplicate")
        }
        BouncyOutlinedPillButton(
            onClick = onDelete,
            contentColor = MaterialTheme.colorScheme.error
        ) {
            Icon(AppIcons.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Delete")
        }
    }
    HorizontalDivider()
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        BouncyOutlinedPillButton(onClick = onAddFiles, modifier = Modifier.weight(1f)) {
            Icon(AppIcons.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Merge Files")
        }
        BouncyOutlinedPillButton(onClick = onTakePhoto, modifier = Modifier.weight(1f)) {
            Icon(AppIcons.PhotoCamera, contentDescription = null, modifier = Modifier.size(18.dp))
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
            "Drag the blue handles on the page corners above to crop.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BouncyPillButton(onClick = onApplyCrop, modifier = Modifier.weight(1f)) {
                Icon(AppIcons.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Apply Crop")
            }
            BouncyOutlinedPillButton(onClick = onCancelCrop, modifier = Modifier.weight(1f)) {
                Text("Cancel")
            }
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BouncyPillButton(onClick = onEnterCropMode, modifier = Modifier.weight(1f)) {
                Icon(AppIcons.Crop, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Manual Crop")
            }
            BouncyTonalPillButton(onClick = onAutoTrim, modifier = Modifier.weight(1f)) {
                Icon(AppIcons.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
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
        Text("Scan & Doc Cleanup", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        if (!adjustments.isDefault) {
            TextButton(onClick = onReset) { Text("Reset") }
        }
    }

    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CleanupFilter.entries.forEach { filter ->
            FilterChip(
                selected = adjustments.filter == filter,
                onClick = { onSelectFilter(filter) },
                shape = CircleShape,
                label = { Text(filter.displayName) }
            )
        }
    }

    if (pageCount > 1) {
        BouncyOutlinedPillButton(
            onClick = { onApplyFilterAll(adjustments.filter) },
            modifier = Modifier.fillMaxWidth()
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
    Text("Print Sheet Layout", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        LayoutPreset.entries.forEach { preset ->
            FilterChip(
                selected = layout.preset == preset,
                onClick = { onUpdateLayout { it.copy(preset = preset) } },
                shape = CircleShape,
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
                shape = CircleShape,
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
        BouncyPillButton(onClick = onOpenSignaturePad) {
            Icon(AppIcons.Draw, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Draw Signature")
        }
        if (hasSavedSignature) {
            BouncyTonalPillButton(onClick = onStampSavedSignature) {
                Icon(AppIcons.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Saved Sig")
            }
        }
        BouncyTonalPillButton(onClick = onOpenTextStamp) {
            Icon(AppIcons.TextFields, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Text / Date")
        }
        FilterChip(
            selected = isRedactingMode,
            onClick = onToggleRedact,
            shape = CircleShape,
            label = { Text(if (isRedactingMode) "Drag on Page…" else "Redact Box") },
            leadingIcon = { Icon(AppIcons.Rectangle, contentDescription = null, modifier = Modifier.size(16.dp)) }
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
                    Icon(AppIcons.ChevronLeft, contentDescription = "Move left", modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = { onNudgeAnnotation(ann.id, 0f, -0.05f) }, modifier = Modifier.size(32.dp)) {
                    Icon(AppIcons.ArrowUp, contentDescription = "Move up", modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = { onNudgeAnnotation(ann.id, 0f, 0.05f) }, modifier = Modifier.size(32.dp)) {
                    Icon(AppIcons.ArrowDown, contentDescription = "Move down", modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = { onNudgeAnnotation(ann.id, 0.05f, 0f) }, modifier = Modifier.size(32.dp)) {
                    Icon(AppIcons.ChevronRight, contentDescription = "Move right", modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = { onDeleteAnnotation(ann.id) }, modifier = Modifier.size(32.dp)) {
                    Icon(
                        AppIcons.Close,
                        contentDescription = "Delete annotation",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

/**
 * Rendered directly inside DocumentPaperFrame's overlayContent so 0..1 matches exact paper bounds.
 */
@Composable
private fun CropOverlay(
    crop: CropRect,
    onCropChange: (CropRect) -> Unit
) {
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var activeHandle by remember { mutableIntStateOf(0) } // 1=TL, 2=TR, 3=BL, 4=BR, 5=MOVE
    var currentCrop by remember(crop) { mutableStateOf(crop.normalized()) }

    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { canvasSize = it }
            .pointerInput(canvasSize) {
                val w = canvasSize.width.toFloat().coerceAtLeast(1f)
                val h = canvasSize.height.toFloat().coerceAtLeast(1f)
                detectDragGestures(
                    onDragStart = { pos ->
                        val lx = currentCrop.left * w
                        val rx = currentCrop.right * w
                        val ty = currentCrop.top * h
                        val by = currentCrop.bottom * h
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
                        val dx = drag.x / w
                        val dy = drag.y / h
                        val updated = when (activeHandle) {
                            1 -> currentCrop.copy(left = currentCrop.left + dx, top = currentCrop.top + dy).normalized()
                            2 -> currentCrop.copy(right = currentCrop.right + dx, top = currentCrop.top + dy).normalized()
                            3 -> currentCrop.copy(left = currentCrop.left + dx, bottom = currentCrop.bottom + dy).normalized()
                            4 -> currentCrop.copy(right = currentCrop.right + dx, bottom = currentCrop.bottom + dy).normalized()
                            5 -> {
                                val cw = currentCrop.width
                                val ch = currentCrop.height
                                val nl = (currentCrop.left + dx).coerceIn(0f, 1f - cw)
                                val nt = (currentCrop.top + dy).coerceIn(0f, 1f - ch)
                                CropRect(nl, nt, nl + cw, nt + ch)
                            }
                            else -> currentCrop
                        }
                        currentCrop = updated
                        onCropChange(updated)
                    }
                )
            }
    ) {
        val w = size.width
        val h = size.height
        val lx = currentCrop.left * w
        val ty = currentCrop.top * h
        val rx = currentCrop.right * w
        val by = currentCrop.bottom * h

        val dim = Color(0x88000000)
        drawRect(dim, Offset(0f, 0f), Size(w, ty))
        drawRect(dim, Offset(0f, by), Size(w, (h - by).coerceAtLeast(0f)))
        drawRect(dim, Offset(0f, ty), Size(lx, (by - ty).coerceAtLeast(0f)))
        drawRect(dim, Offset(rx, ty), Size((w - rx).coerceAtLeast(0f), (by - ty).coerceAtLeast(0f)))

        val accent = Color(0xFF0B57D0)
        drawRect(
            color = accent,
            topLeft = Offset(lx, ty),
            size = Size(rx - lx, by - ty),
            style = Stroke(width = 3.5f)
        )
        val r = 12f
        listOf(
            Offset(lx, ty),
            Offset(rx, ty),
            Offset(lx, by),
            Offset(rx, by)
        ).forEach { corner ->
            drawCircle(Color.White, radius = r, center = corner)
            drawCircle(accent, radius = r, center = corner, style = Stroke(width = 4f))
        }
    }
}

@Composable
private fun RedactOverlay(
    onBoxDrawn: (CropRect) -> Unit
) {
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var dragStart by remember { mutableStateOf<Offset?>(null) }
    var dragEnd by remember { mutableStateOf<Offset?>(null) }

    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { canvasSize = it }
            .pointerInput(canvasSize) {
                val w = canvasSize.width.toFloat().coerceAtLeast(1f)
                val h = canvasSize.height.toFloat().coerceAtLeast(1f)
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
                        if (s != null && e != null) {
                            val l = (minOf(s.x, e.x) / w).coerceIn(0f, 0.98f)
                            val t = (minOf(s.y, e.y) / h).coerceIn(0f, 0.98f)
                            val r = (maxOf(s.x, e.x) / w).coerceIn(l + 0.02f, 1f)
                            val b = (maxOf(s.y, e.y) / h).coerceIn(t + 0.02f, 1f)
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
                    shape = CircleShape,
                    modifier = Modifier.fillMaxWidth()
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    presets.forEach { preset ->
                        SuggestionChip(
                            onClick = { text = preset },
                            shape = CircleShape,
                            label = { Text(preset) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            BouncyPillButton(onClick = { onAddStamp(text) }, enabled = text.isNotBlank()) {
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
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color.White)
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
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
            BouncyPillButton(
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
