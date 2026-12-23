package com.plainprint.app.ui.screens

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.plainprint.app.MainUiState
import com.plainprint.app.editor.EditorEngine
import com.plainprint.app.ui.components.*
import com.plainprint.app.ui.icons.AppIcons
import com.plainprint.core.model.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class EditorTab(val label: String) {
    PAGES("Pages"),
    CROP("Crop"),
    CLEANUP("Cleanup"),
    LAYOUT("Layout"),
    MARKUP("Markup")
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
    onUpdatePrintOptions: ((PrintJobOptions) -> PrintJobOptions) -> Unit,
    onToggleSheetPreview: (Boolean) -> Unit,
    onSelectSheetIndex: (Int) -> Unit,
    onSavePdf: () -> Unit,
    onSharePdf: () -> Unit,
    onPrintPrepared: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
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
    var showQuickOptionsSheet by remember { mutableStateOf(false) }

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
        if (activeTab != EditorTab.MARKUP && isRedactingMode) isRedactingMode = false
    }

    val nonDefaultOptionsCount = remember(state.printOptions) {
        var n = 0
        if (state.printOptions.copies > 1) n++
        if (state.printOptions.colorMode != ColorMode.COLOR) n++
        if (state.printOptions.duplexMode != DuplexMode.NONE) n++
        if (state.printOptions.paperSize != PaperSize.A4) n++
        n
    }

    Scaffold(
        containerColor = colors.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = colors.background,
                    titleContentColor = colors.onBackground,
                    navigationIconContentColor = colors.onBackground,
                    actionIconContentColor = colors.onSurfaceVariant
                ),
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                        Icon(AppIcons.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            "Prepare & Edit",
                            style = TextStyle(
                                fontSize = 18.sp,
                                lineHeight = 22.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = (-0.2).sp
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (pages.isNotEmpty()) {
                            val pageLabel = pluralize(pages.size, "page")
                            val sheetLabel = pluralize(state.editorSheetCount, "sheet")
                            Text(
                                "$pageLabel · $sheetLabel (${state.editorLayout.preset.shortLabel})",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFeatureSettings = "tnum"
                                ),
                                color = colors.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                actions = {
                    if (pages.isNotEmpty()) {
                        IconButton(
                            onClick = onSavePdf,
                            enabled = !state.isEditorBusy,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(AppIcons.Download, contentDescription = "Save PDF", modifier = Modifier.size(21.dp))
                        }
                        IconButton(
                            onClick = onSharePdf,
                            enabled = !state.isEditorBusy,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(AppIcons.Share, contentDescription = "Share PDF", modifier = Modifier.size(20.dp))
                        }
                    }
                }
            )
        },
        bottomBar = {
            if (pages.isNotEmpty()) {
                EditorStickyBottomBar(
                    sheetCount = state.editorSheetCount,
                    copies = state.printOptions.copies,
                    badgeCount = nonDefaultOptionsCount,
                    isBusy = state.isEditorBusy,
                    onOpenOptions = { showQuickOptionsSheet = true },
                    onPrint = onPrintPrepared
                )
            }
        }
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
            // 1. Live Preview Canvas (Hero Area)
            val heroBitmap = when {
                isCroppingMode && uncroppedPreview != null -> uncroppedPreview
                state.editorShowSheetPreview -> state.editorSheetPreview
                else -> state.editorPagePreview
            }
            val heroKey = when {
                isCroppingMode -> "crop-${currentPage?.id}"
                state.editorShowSheetPreview -> "sheet-${state.editorSheetPreviewIndex}-${state.editorLayout.preset}-${state.editorLayout.scaleMode}"
                else -> "page-${currentPage?.id}-${currentPage?.adjustments?.filter}-${currentPage?.adjustments?.rotationDegrees}"
            }

            EditorHeroCanvas(
                bitmap = heroBitmap,
                contentKey = heroKey,
                contentDescription = if (state.editorShowSheetPreview) "Sheet layout preview" else "Page preview",
                isSheetView = state.editorShowSheetPreview,
                sheetIndex = state.editorSheetPreviewIndex,
                sheetCount = state.editorSheetCount,
                isBusy = state.isEditorBusy,
                showModeToggle = !isCroppingMode,
                onToggleSheetView = { showSheet ->
                    isRedactingMode = false
                    onToggleSheetPreview(showSheet)
                },
                onSelectSheetIndex = onSelectSheetIndex,
                overlayContent = when {
                    isCroppingMode && uncroppedPreview != null -> {
                        {
                            CropOverlay(
                                crop = draftCrop,
                                onCropChange = { draftCrop = it }
                            )
                        }
                    }
                    isRedactingMode && !state.editorShowSheetPreview -> {
                        {
                            RedactOverlay(
                                onBoxDrawn = { box ->
                                    onAddRedaction(box)
                                    isRedactingMode = false
                                }
                            )
                        }
                    }
                    else -> null
                }
            )

            // 2. Compact Page Thumbnail Strip (48×64dp + dashed "+ Add")
            EditorThumbnailStrip(
                pages = pages,
                thumbnails = state.editorThumbnails,
                selectedIndex = selectedIdx,
                onSelectPage = { idx ->
                    isCroppingMode = false
                    isRedactingMode = false
                    onSelectPage(idx)
                },
                onAddFiles = onAddFiles
            )

            // 3. Unclipped 5-Item Mode Navigation Bar
            EditorModeBar(
                items = EditorTab.entries,
                selected = activeTab,
                label = { it.label },
                icon = { tab ->
                    when (tab) {
                        EditorTab.PAGES -> AppIcons.Layers
                        EditorTab.CROP -> AppIcons.Crop
                        EditorTab.CLEANUP -> AppIcons.AutoFixHigh
                        EditorTab.LAYOUT -> AppIcons.GridView
                        EditorTab.MARKUP -> AppIcons.Draw
                    }
                },
                onSelect = { activeTab = it }
            )

            // 4. Contextual Tool Panel Card
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = colors.surfaceContainerLow,
                border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.7f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                AnimatedContent(
                    targetState = activeTab,
                    transitionSpec = {
                        fadeIn(ExpressiveMotion.snappySpring()) togetherWith
                            fadeOut(ExpressiveMotion.snappySpring())
                    },
                    label = "editorToolPanel"
                ) { tab ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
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
                                onSelectFilter = onUpdateFilter,
                                onApplyFilterAll = onApplyFilterAll,
                                onToneChange = onUpdateTone,
                                onReset = onResetPageAdjustments
                            )

                            EditorTab.LAYOUT -> LayoutTabContent(
                                layout = state.editorLayout,
                                pageCount = pages.size,
                                onUpdateLayout = onUpdateLayout
                            )

                            EditorTab.MARKUP -> MarkupTabContent(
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

            Spacer(Modifier.height(12.dp))
        }
    }

    if (showQuickOptionsSheet) {
        QuickPrintOptionsSheet(
            options = state.printOptions,
            capabilities = state.printerStatus?.capabilities ?: PrinterCapabilities(),
            onUpdateOptions = onUpdatePrintOptions,
            onDismiss = { showQuickOptionsSheet = false }
        )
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
private fun EditorStickyBottomBar(
    sheetCount: Int,
    copies: Int,
    badgeCount: Int,
    isBusy: Boolean,
    onOpenOptions: () -> Unit,
    onPrint: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val optionsInteraction = remember { MutableInteractionSource() }
    val optionsScale = rememberPressScale(optionsInteraction, pressedScale = 0.94f)
    val printInteraction = remember { MutableInteractionSource() }
    val printScale = rememberPressScale(printInteraction, pressedScale = if (!isBusy) 0.96f else 1f)

    Surface(color = colors.surface) {
        Column(modifier = Modifier.fillMaxWidth()) {
            HorizontalDivider(thickness = 1.dp, color = colors.outlineVariant.copy(alpha = 0.75f))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = colors.surfaceContainerHigh,
                    border = BorderStroke(
                        1.dp,
                        if (badgeCount > 0) colors.primary.copy(alpha = 0.55f)
                        else colors.outlineVariant.copy(alpha = 0.75f)
                    ),
                    modifier = Modifier
                        .height(48.dp)
                        .graphicsLayer {
                            scaleX = optionsScale
                            scaleY = optionsScale
                        }
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(interactionSource = optionsInteraction, indication = null, onClick = onOpenOptions)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            AppIcons.Tune,
                            contentDescription = "Quick print options",
                            tint = if (badgeCount > 0) colors.primary else colors.onSurface,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            if (copies > 1) "${copies}×" else "Options",
                            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                            color = if (badgeCount > 0) colors.primary else colors.onSurface,
                            maxLines = 1
                        )
                    }
                }

                Button(
                    onClick = onPrint,
                    enabled = !isBusy,
                    shape = RoundedCornerShape(14.dp),
                    interactionSource = printInteraction,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.primary,
                        contentColor = colors.onPrimary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .graphicsLayer {
                            scaleX = printScale
                            scaleY = printScale
                        }
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = colors.onPrimary
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Preparing…", fontWeight = FontWeight.SemiBold)
                    } else {
                        Icon(AppIcons.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Print · ${pluralize(sheetCount, "sheet")}",
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                fontFeatureSettings = "tnum"
                            ),
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(
    title: String,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        trailing?.invoke()
    }
}

@Composable
private fun EditorActionButton(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isDestructive: Boolean = false
) {
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val scale = rememberPressScale(interaction, pressedScale = if (enabled) 0.95f else 1f)
    val contentColor = when {
        !enabled -> colors.onSurfaceVariant.copy(alpha = 0.4f)
        isDestructive -> colors.error
        else -> colors.onSurface
    }
    val borderColor = if (isDestructive && enabled) colors.error.copy(alpha = 0.4f)
    else colors.outlineVariant.copy(alpha = 0.65f)

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = colors.surfaceContainerHigh,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
            .heightIn(min = 44.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, interactionSource = interaction, indication = null, onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = contentColor,
                maxLines = 1
            )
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
    SectionHeader(title = "Page ${pageIndex + 1} of $pageCount")

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        EditorActionButton(
            label = "Left",
            icon = AppIcons.ChevronLeft,
            enabled = pageIndex > 0,
            onClick = onMoveLeft,
            modifier = Modifier.weight(1f)
        )
        EditorActionButton(
            label = "Right",
            icon = AppIcons.ChevronRight,
            enabled = pageIndex < pageCount - 1,
            onClick = onMoveRight,
            modifier = Modifier.weight(1f)
        )
        EditorActionButton(
            label = "Rotate",
            icon = AppIcons.RotateRight,
            onClick = onRotate,
            modifier = Modifier.weight(1f)
        )
    }

    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        EditorActionButton(label = "Duplicate", icon = AppIcons.ContentCopy, onClick = onDuplicate)
        EditorActionButton(
            label = "Delete",
            icon = AppIcons.DeleteOutline,
            isDestructive = true,
            onClick = onDelete
        )
        EditorActionButton(label = "Merge Files", icon = AppIcons.AddPhotoAlternate, onClick = onAddFiles)
        EditorActionButton(label = "Camera", icon = AppIcons.PhotoCamera, onClick = onTakePhoto)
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
    val colors = MaterialTheme.colorScheme
    SectionHeader(
        title = "Framing & Margins",
        trailing = if (hasCrop && !isCroppingMode) {
            {
                TextButton(
                    onClick = onResetCrop,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    modifier = Modifier.height(30.dp)
                ) {
                    Text("Reset", style = MaterialTheme.typography.labelMedium, color = colors.primary)
                }
            }
        } else null
    )

    if (isCroppingMode) {
        Text(
            "Drag the corner handles on the page above to frame your crop.",
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = onApplyCrop,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(46.dp)
            ) {
                Icon(AppIcons.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Apply Crop", fontWeight = FontWeight.SemiBold)
            }
            OutlinedButton(
                onClick = onCancelCrop,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(46.dp)
            ) {
                Text("Cancel")
            }
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = onEnterCropMode,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.primaryContainer,
                    contentColor = colors.onPrimaryContainer
                ),
                border = BorderStroke(1.dp, colors.primary),
                modifier = Modifier
                    .weight(1f)
                    .height(46.dp)
            ) {
                Icon(AppIcons.Crop, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Manual Crop", fontWeight = FontWeight.SemiBold)
            }
            EditorActionButton(
                label = "Auto-Trim",
                icon = AppIcons.AutoFixHigh,
                onClick = onAutoTrim,
                modifier = Modifier
                    .weight(1f)
                    .height(46.dp)
            )
        }
    }
}

@Composable
private fun CleanupTabContent(
    adjustments: PageAdjustments,
    pageCount: Int,
    onSelectFilter: (CleanupFilter) -> Unit,
    onApplyFilterAll: (CleanupFilter) -> Unit,
    onToneChange: (Float, Float) -> Unit,
    onReset: () -> Unit
) {
    val colors = MaterialTheme.colorScheme

    SectionHeader(
        title = "Filter Preset",
        trailing = if (!adjustments.isDefault) {
            {
                TextButton(
                    onClick = onReset,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    modifier = Modifier.height(28.dp)
                ) {
                    Text(
                        "Reset",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.primary
                    )
                }
            }
        } else null
    )

    // Equal-width 4-column preset row (no wrapping onto a second line)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        CleanupFilter.entries.forEach { filter ->
            FilterSwatchCard(
                filter = filter,
                selected = adjustments.filter == filter,
                onClick = { onSelectFilter(filter) },
                modifier = Modifier.weight(1f)
            )
        }
    }

    // Truthful center-origin sliders with tabular value readouts
    val brightnessInt = (adjustments.brightness * 200f).roundToInt().coerceIn(-100, 100)
    val brightnessLabel = when {
        brightnessInt > 0 -> "+$brightnessInt"
        else -> "$brightnessInt"
    }
    CenterOriginSlider(
        label = "Brightness",
        value = adjustments.brightness,
        valueRange = -0.5f..0.5f,
        neutralValue = 0f,
        formattedValue = brightnessLabel,
        onValueChange = { onToneChange(it, adjustments.contrast) }
    )

    val contrastPct = (adjustments.contrast * 100f).roundToInt().coerceIn(20, 180)
    CenterOriginSlider(
        label = "Contrast",
        value = adjustments.contrast,
        valueRange = 0.2f..1.8f,
        neutralValue = 1.0f,
        formattedValue = "$contrastPct%",
        onValueChange = { onToneChange(adjustments.brightness, it) }
    )

    if (pageCount > 1) {
        EditorActionButton(
            label = "Apply \"${adjustments.filter.displayName}\" to all $pageCount pages",
            icon = AppIcons.Check,
            onClick = { onApplyFilterAll(adjustments.filter) },
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun LayoutTabContent(
    layout: LayoutSettings,
    pageCount: Int,
    onUpdateLayout: ((LayoutSettings) -> LayoutSettings) -> Unit
) {
    val colors = MaterialTheme.colorScheme

    SectionHeader(title = "Sheet Layout")

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        LayoutPreset.entries.forEach { preset ->
            LayoutPresetWireframeCard(
                preset = preset,
                selected = layout.preset == preset,
                onClick = { onUpdateLayout { it.copy(preset = preset) } },
                modifier = Modifier.weight(1f)
            )
        }
    }

    if (layout.preset == LayoutPreset.ID_CARD_A4 && pageCount < 2) {
        Text(
            "Tip: Tap + Add above to include the back of your ID card so Front & Back center onto one sheet.",
            style = MaterialTheme.typography.bodySmall,
            color = colors.primary
        )
    } else if (layout.preset == LayoutPreset.PHOTO_GRID) {
        Text(
            "Repeats each selected page in a 2×2 grid with subtle cut guides.",
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant
        )
    }

    SectionHeader(title = "Scaling")

    SegmentedControl(
        items = ScaleMode.entries,
        selected = layout.scaleMode,
        label = { it.displayName },
        onSelect = { mode -> onUpdateLayout { it.copy(scaleMode = mode) } }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MarkupTabContent(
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
    val colors = MaterialTheme.colorScheme
    SectionHeader(title = "Add Markup")

    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Button(
            onClick = onOpenSignaturePad,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.height(44.dp)
        ) {
            Icon(AppIcons.Draw, contentDescription = null, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(6.dp))
            Text("Signature")
        }
        if (hasSavedSignature) {
            EditorActionButton(
                label = "Saved Sig",
                icon = AppIcons.Check,
                onClick = onStampSavedSignature
            )
        }
        EditorActionButton(
            label = "Text / Date",
            icon = AppIcons.TextFields,
            onClick = onOpenTextStamp
        )
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = if (isRedactingMode) colors.primaryContainer else colors.surfaceContainerHigh,
            border = BorderStroke(
                1.dp,
                if (isRedactingMode) colors.primary else colors.outlineVariant.copy(alpha = 0.65f)
            ),
            modifier = Modifier
                .height(44.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onToggleRedact)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    AppIcons.Rectangle,
                    contentDescription = null,
                    tint = if (isRedactingMode) colors.primary else colors.onSurface,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    if (isRedactingMode) "Drag on Page…" else "Redact",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isRedactingMode) colors.onPrimaryContainer else colors.onSurface
                )
            }
        }
    }

    if (isRedactingMode) {
        Text(
            "Drag a rectangle over sensitive details on the page preview above to black them out.",
            style = MaterialTheme.typography.bodySmall,
            color = colors.primary
        )
    }

    if (annotations.isNotEmpty()) {
        HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.6f))
        SectionHeader(title = "On This Page")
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
                    color = colors.onSurface,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                IconButton(onClick = { onNudgeAnnotation(ann.id, -0.05f, 0f) }, modifier = Modifier.size(36.dp)) {
                    Icon(AppIcons.ChevronLeft, contentDescription = "Move left", modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = { onNudgeAnnotation(ann.id, 0f, -0.05f) }, modifier = Modifier.size(36.dp)) {
                    Icon(AppIcons.ArrowUp, contentDescription = "Move up", modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = { onNudgeAnnotation(ann.id, 0f, 0.05f) }, modifier = Modifier.size(36.dp)) {
                    Icon(AppIcons.ArrowDown, contentDescription = "Move down", modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = { onNudgeAnnotation(ann.id, 0.05f, 0f) }, modifier = Modifier.size(36.dp)) {
                    Icon(AppIcons.ChevronRight, contentDescription = "Move right", modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = { onDeleteAnnotation(ann.id) }, modifier = Modifier.size(36.dp)) {
                    Icon(
                        AppIcons.Close,
                        contentDescription = "Delete annotation",
                        tint = colors.error,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun QuickPrintOptionsSheet(
    options: PrintJobOptions,
    capabilities: PrinterCapabilities,
    onUpdateOptions: ((PrintJobOptions) -> PrintJobOptions) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceContainerLow,
        contentColor = colors.onSurface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                "Quick Print Options",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            // Copies stepper
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Copies", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colors.surfaceContainerHigh,
                    border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.6f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        IconButton(
                            onClick = { onUpdateOptions { it.copy(copies = (it.copies - 1).coerceAtLeast(1)) } },
                            enabled = options.copies > 1,
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(AppIcons.Remove, contentDescription = "Decrease copies", modifier = Modifier.size(18.dp))
                        }
                        Text(
                            "${options.copies}",
                            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.Bold
                        )
                        IconButton(
                            onClick = { onUpdateOptions { it.copy(copies = (it.copies + 1).coerceAtMost(99)) } },
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(AppIcons.Add, contentDescription = "Increase copies", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            // Color
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Color", style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
                val modes = if (capabilities.supportsColor) ColorMode.entries else listOf(ColorMode.GRAYSCALE)
                SegmentedControl(
                    items = modes,
                    selected = options.colorMode,
                    label = { it.displayName },
                    onSelect = { mode -> onUpdateOptions { it.copy(colorMode = mode) } }
                )
            }

            // Duplex
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Two-Sided", style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    capabilities.supportedSides.forEach { side ->
                        val selected = options.duplexMode == side
                        FilterChip(
                            selected = selected,
                            onClick = { onUpdateOptions { it.copy(duplexMode = side) } },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(
                                1.dp,
                                if (selected) colors.primary else colors.outlineVariant
                            ),
                            label = { Text(side.displayName) }
                        )
                    }
                }
            }

            // Paper size
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Paper Size", style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    capabilities.supportedPaperSizes.take(6).forEach { size ->
                        val selected = options.paperSize == size
                        FilterChip(
                            selected = selected,
                            onClick = { onUpdateOptions { it.copy(paperSize = size) } },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(
                                1.dp,
                                if (selected) colors.primary else colors.outlineVariant
                            ),
                            label = { Text(size.displayName.substringBefore(" (")) }
                        )
                    }
                }
            }

            Button(
                onClick = onDismiss,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text("Done", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun EmptyEditorPlaceholder(
    modifier: Modifier,
    onAddFiles: () -> Unit,
    onTakePhoto: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = colors.primaryContainer,
            modifier = Modifier.size(68.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    AppIcons.AutoFixHigh,
                    contentDescription = null,
                    modifier = Modifier.size(32.dp),
                    tint = colors.onPrimaryContainer
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(
            "Prepare, Clean & Arrange Pages",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = colors.onBackground
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "Import PDFs or photos to crop borders, boost faint text, merge pages, arrange ID cards 2-on-1, or add a signature before printing.",
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant
        )
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = onAddFiles,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.height(48.dp)
            ) {
                Icon(AppIcons.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Pick Files", fontWeight = FontWeight.SemiBold)
            }
            EditorActionButton(
                label = "Take Photo",
                icon = AppIcons.PhotoCamera,
                onClick = onTakePhoto,
                modifier = Modifier.height(48.dp)
            )
        }
    }
}

/**
 * Rendered directly inside EditorHeroCanvas's overlayContent so 0..1 matches exact paper bounds.
 */
@Composable
private fun CropOverlay(
    crop: CropRect,
    onCropChange: (CropRect) -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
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

        val dim = Color.Black.copy(alpha = 0.52f)
        drawRect(dim, Offset(0f, 0f), Size(w, ty))
        drawRect(dim, Offset(0f, by), Size(w, (h - by).coerceAtLeast(0f)))
        drawRect(dim, Offset(0f, ty), Size(lx, (by - ty).coerceAtLeast(0f)))
        drawRect(dim, Offset(rx, ty), Size((w - rx).coerceAtLeast(0f), (by - ty).coerceAtLeast(0f)))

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
                color = Color.Black.copy(alpha = 0.78f),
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
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .imePadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Stamp text") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    presets.forEach { preset ->
                        SuggestionChip(
                            onClick = { text = preset },
                            shape = RoundedCornerShape(10.dp),
                            label = { Text(preset) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onAddStamp(text) },
                enabled = text.isNotBlank(),
                shape = RoundedCornerShape(12.dp)
            ) {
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
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.White)
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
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
                enabled = strokes.isNotEmpty(),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("Stamp Signature")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
