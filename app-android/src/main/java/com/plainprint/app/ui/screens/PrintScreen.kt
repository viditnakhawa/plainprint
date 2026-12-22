package com.plainprint.app.ui.screens

import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.plainprint.app.MainUiState
import com.plainprint.app.documents.DocumentProcessor
import com.plainprint.app.documents.PreparedDocument
import com.plainprint.app.ui.components.*
import com.plainprint.app.ui.icons.AppIcons
import com.plainprint.core.model.*
import com.plainprint.core.util.PageRangeParser
import com.plainprint.core.util.PrintPlacement
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class PageSheetTab(val label: String) {
    SIZE("Size"),
    MARGINS("Margins"),
    ROTATE("Rotate"),
    CROP("Crop")
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PrintScreen(
    state: MainUiState,
    documents: DocumentProcessor,
    onBack: () -> Unit,
    onOpenPrinters: () -> Unit,
    onPickFiles: () -> Unit,
    onTakePhoto: () -> Unit,
    onEditDocument: () -> Unit,
    onUpdateOptions: ((PrintJobOptions) -> PrintJobOptions) -> Unit,
    onTogglePageIncluded: (Int) -> Unit,
    onSetPageSelection: (List<Int>) -> Unit,
    onRefreshPrinter: () -> Unit,
    onPrint: () -> Unit,
    onCancelJob: () -> Unit
) {
    val doc = state.printDocument
    val caps = state.printerStatus?.capabilities ?: PrinterCapabilities()
    val options = state.printOptions
    val colors = MaterialTheme.colorScheme
    val grayscaleMatrix = remember { ColorMatrix().apply { setToSaturation(0f) } }
    val colorFilter = remember(options.colorMode) {
        if (options.colorMode == ColorMode.GRAYSCALE) ColorFilter.colorMatrix(grayscaleMatrix) else null
    }

    var isOptionsExpanded by remember { mutableStateOf(false) }
    var zoomedPageIndex by remember { mutableStateOf<Int?>(null) }
    var useInches by remember { mutableStateOf(false) }

    val selectedPages = remember(doc?.pageCount, options.pageRangeText) {
        if (doc == null) emptyList()
        else when (val parsed = PageRangeParser.parse(options.pageRangeText, doc.pageCount)) {
            is PageRangeParser.Result.Valid -> parsed.zeroBasedPages
            is PageRangeParser.Result.Invalid -> (0 until doc.pageCount).toList()
        }
    }
    val selectedSet = remember(selectedPages) { selectedPages.toSet() }
    val sheetCount = remember(selectedPages.size, options.duplexMode, options.copies) {
        computeSheetCount(selectedPages.size, options.duplexMode, options.copies)
    }

    val firstPagePlacement = remember(doc?.id, options, caps.unprintableMarginsMm) {
        if (doc == null) null
        else computePlacementForSource(
            options = options,
            rawWidthPx = doc.sourceWidthPx,
            rawHeightPx = doc.sourceHeightPx,
            rawDpiX = doc.sourceDpiX,
            rawDpiY = doc.sourceDpiY,
            unprintableMarginsMm = caps.unprintableMarginsMm
        )
    }

    Scaffold(
        containerColor = colors.surfaceContainerLowest,
        bottomBar = {
            if (doc != null) {
                Surface(
                    color = colors.surfaceContainerLow,
                    tonalElevation = 4.dp,
                    shadowElevation = 8.dp
                ) {
                    Column(modifier = Modifier.navigationBarsPadding()) {
                        HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.55f))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            BouncyOutlinedPillButton(
                                onClick = onPickFiles,
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 13.dp)
                            ) {
                                Icon(AppIcons.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Change", maxLines = 1)
                            }
                            BouncyPillButton(
                                onClick = onPrint,
                                enabled = !state.isPrinting &&
                                    state.pageRangeError == null &&
                                    state.activePrinter != null &&
                                    sheetCount > 0,
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 13.dp)
                            ) {
                                if (state.isPrinting) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = colors.onPrimary
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Text("Sending…", maxLines = 1)
                                } else {
                                    Icon(AppIcons.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    val sheetLabel = pluralize(sheetCount, "sheet")
                                    val suffix = if (firstPagePlacement?.hasAnyOverflowWarning == true) " · Cropped" else ""
                                    Text(
                                        "Print · $sheetLabel$suffix",
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = padding.calculateBottomPadding())
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Spacer reserving space for the collapsible top bar anchored cleanly at the top
                CollapsibleSystemPrintHeader(
                    state = state,
                    doc = doc,
                    caps = caps,
                    options = options,
                    selectedPageCount = selectedPages.size,
                    expanded = isOptionsExpanded,
                    onToggleExpanded = { isOptionsExpanded = !isOptionsExpanded },
                    onBack = onBack,
                    onOpenPrinters = onOpenPrinters,
                    onEditDocument = onEditDocument,
                    onUpdateOptions = onUpdateOptions,
                    onSetPageSelection = onSetPageSelection
                )

                // Body area beneath the collapsible bar
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    if (doc == null) {
                        EmptyPrintState(
                            isLoading = state.isLoadingDocument,
                            onPickFiles = onPickFiles,
                            onTakePhoto = onTakePhoto,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp)
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = 12.dp,
                                bottom = 28.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            // Active print job progress banner
                            if (state.activePrintJob != null) {
                                item(key = "active-job") {
                                    ActivePrintJobCard(
                                        job = state.activePrintJob,
                                        onCancelJob = onCancelJob
                                    )
                                }
                            }

                            // Full-width error card with plain message + Retry
                            state.printError?.let { err ->
                                item(key = "print-error") {
                                    Surface(
                                        shape = RoundedCornerShape(20.dp),
                                        color = colors.errorContainer,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(14.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            Icon(
                                                AppIcons.ErrorOutline,
                                                contentDescription = null,
                                                tint = colors.onErrorContainer
                                            )
                                            Column(
                                                modifier = Modifier.weight(1f),
                                                verticalArrangement = Arrangement.spacedBy(2.dp)
                                            ) {
                                                Text(
                                                    "Couldn't print",
                                                    style = MaterialTheme.typography.labelLarge,
                                                    color = colors.onErrorContainer,
                                                    fontWeight = FontWeight.Bold
                                                )
                                                Text(
                                                    err,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = colors.onErrorContainer
                                                )
                                            }
                                            TextButton(onClick = onRefreshPrinter) {
                                                Text(
                                                    "Retry",
                                                    color = colors.onErrorContainer,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // Overflow / unprintable margin warning — never silently shrink!
                            if (firstPagePlacement?.hasAnyOverflowWarning == true) {
                                item(key = "overflow-warn") {
                                    Surface(
                                        shape = RoundedCornerShape(16.dp),
                                        color = colors.errorContainer.copy(alpha = 0.88f),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                AppIcons.ErrorOutline,
                                                contentDescription = null,
                                                tint = colors.onErrorContainer,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Text(
                                                if (firstPagePlacement.isOverflowingSheet) {
                                                    "Image extends past the paper edge and will be cropped (dimmed). Tap a page to adjust Size or Margins."
                                                } else {
                                                    "Content enters the printer's unprintable margin area and edges may clip slightly."
                                                },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = colors.onErrorContainer
                                            )
                                        }
                                    }
                                }
                            }

                            // Vertically scrolling large true-proportion page previews
                            items(
                                count = doc.pageCount,
                                key = { idx -> "${doc.id}-page-$idx" }
                            ) { pageIndex ->
                                val isIncluded = pageIndex in selectedSet
                                PrintPagePreviewCard(
                                    doc = doc,
                                    documents = documents,
                                    pageIndex = pageIndex,
                                    totalPages = doc.pageCount,
                                    isIncluded = isIncluded,
                                    options = options,
                                    capabilities = caps,
                                    colorFilter = colorFilter,
                                    useInches = useInches,
                                    onTapPage = { zoomedPageIndex = pageIndex },
                                    onToggleInclude = { onTogglePageIncluded(pageIndex) }
                                )
                            }
                        }
                    }

                    // Scrim over previews when top options bar is expanded (matches Android system print)
                    AnimatedVisibility(
                        visible = isOptionsExpanded,
                        enter = fadeIn(),
                        exit = fadeOut()
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(colors.scrim.copy(alpha = 0.48f))
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) { isOptionsExpanded = false }
                        )
                    }
                }
            }
        }
    }

    // Full-screen zoom modal with Size / Margins / Rotate / Crop bottom sheet
    val openZoomPage = zoomedPageIndex
    if (doc != null && openZoomPage != null) {
        FullScreenPageZoomDialog(
            doc = doc,
            documents = documents,
            pageIndex = openZoomPage,
            options = options,
            capabilities = caps,
            colorFilter = colorFilter,
            useInches = useInches,
            onToggleUnit = { useInches = !useInches },
            onUpdateOptions = onUpdateOptions,
            onDismiss = { zoomedPageIndex = null }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun CollapsibleSystemPrintHeader(
    state: MainUiState,
    doc: PreparedDocument?,
    caps: PrinterCapabilities,
    options: PrintJobOptions,
    selectedPageCount: Int,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onBack: () -> Unit,
    onOpenPrinters: () -> Unit,
    onEditDocument: () -> Unit,
    onUpdateOptions: ((PrintJobOptions) -> PrintJobOptions) -> Unit,
    onSetPageSelection: (List<Int>) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = ExpressiveMotion.bouncySpring(),
        label = "headerChevron"
    )
    val printer = state.activePrinter
    val totalPages = doc?.pageCount ?: 1
    var copiesDraft by remember(options.copies) { mutableStateOf(options.copies.toString()) }

    Surface(
        color = colors.surfaceContainerLow,
        tonalElevation = 2.dp,
        shadowElevation = if (expanded) 10.dp else 2.dp,
        shape = RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp),
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = ExpressiveMotion.bouncySpring())
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
        ) {
            // Row 1: Back + Printer selector (matches Android system print header)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 4.dp, end = 12.dp, top = 6.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                    Icon(AppIcons.ArrowBack, contentDescription = "Back")
                }

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(onClick = onOpenPrinters)
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = colors.primaryContainer,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                if (printer != null) AppIcons.Print else AppIcons.PrintDisabled,
                                contentDescription = null,
                                tint = colors.onPrimaryContainer,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            printer?.name ?: "Select printer",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            printer?.ipAddress ?: "Tap to choose a printer",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(
                        AppIcons.ArrowDown,
                        contentDescription = "Choose printer",
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Collapsed summary bar: Copies + Paper size (tappable to expand)
            if (!expanded) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onToggleExpanded)
                        .padding(horizontal = 20.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            "Copies:",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                        Text(
                            "${options.copies}",
                            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            "Paper size:",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                        Text(
                            shortPaperLabel(options.paperSize),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (doc != null && selectedPageCount < doc.pageCount) {
                        Surface(
                            shape = CircleShape,
                            color = colors.secondaryContainer
                        ) {
                            Text(
                                "$selectedPageCount/${doc.pageCount}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                color = colors.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }

            // Expanded settings grid (scrollable + imePadding so fields stay above keyboard)
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(ExpressiveMotion.bouncySpring()) + fadeIn(),
                exit = shrinkVertically(ExpressiveMotion.snappySpring()) + fadeOut()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState())
                        .imePadding()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Row 1: Copies | Paper size
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(
                            modifier = Modifier.weight(0.44f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                "Copies",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.onSurfaceVariant
                            )
                            OutlinedTextField(
                                value = copiesDraft,
                                onValueChange = { raw ->
                                    val digits = raw.filter { it.isDigit() }.take(2)
                                    copiesDraft = digits
                                    digits.toIntOrNull()?.coerceIn(1, 99)?.let { n ->
                                        onUpdateOptions { it.copy(copies = n) }
                                    }
                                },
                                leadingIcon = {
                                    IconButton(
                                        onClick = {
                                            val next = (options.copies - 1).coerceAtLeast(1)
                                            copiesDraft = next.toString()
                                            onUpdateOptions { it.copy(copies = next) }
                                        },
                                        enabled = options.copies > 1,
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(AppIcons.Remove, contentDescription = "Decrease copies", modifier = Modifier.size(16.dp))
                                    }
                                },
                                trailingIcon = {
                                    IconButton(
                                        onClick = {
                                            val next = (options.copies + 1).coerceAtMost(99)
                                            copiesDraft = next.toString()
                                            onUpdateOptions { it.copy(copies = next) }
                                        },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(AppIcons.Add, contentDescription = "Increase copies", modifier = Modifier.size(16.dp))
                                    }
                                },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp)
                            )
                        }

                        Column(
                            modifier = Modifier.weight(0.56f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                "Paper size",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.onSurfaceVariant
                            )
                            CompactDropdown(
                                selectedLabel = shortPaperLabel(options.paperSize),
                                items = caps.supportedPaperSizes,
                                itemLabel = { it.displayName },
                                onSelect = { size -> onUpdateOptions { it.copy(paperSize = size) } }
                            )
                        }
                    }

                    // Row 2: Color | Orientation
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        val colorModes = if (caps.supportsColor) ColorMode.entries else listOf(ColorMode.GRAYSCALE)
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text("Color", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                            SegmentedControl(
                                items = colorModes,
                                selected = options.colorMode,
                                label = { if (it == ColorMode.COLOR) "Color" else "B&W" },
                                onSelect = { mode -> onUpdateOptions { it.copy(colorMode = mode) } }
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text("Orientation", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                            CompactDropdown(
                                selectedLabel = options.orientation.displayName,
                                items = PageOrientation.entries,
                                itemLabel = { it.displayName },
                                onSelect = { orient -> onUpdateOptions { it.copy(orientation = orient) } }
                            )
                        }
                    }

                    // Row 3: Two-sided | Quality (compact dropdowns so labels never clip at 360dp)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text("Two-sided", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                            CompactDropdown(
                                selectedLabel = shortDuplexLabel(options.duplexMode),
                                items = caps.supportedSides,
                                itemLabel = { it.displayName },
                                onSelect = { duplex -> onUpdateOptions { it.copy(duplexMode = duplex) } }
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text("Quality", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                            CompactDropdown(
                                selectedLabel = options.quality.displayName,
                                items = caps.supportedQualities,
                                itemLabel = { it.displayName },
                                onSelect = { q -> onUpdateOptions { it.copy(quality = q) } }
                            )
                        }
                    }

                    // Row 4: Pages (All / Odd / Even / custom range)
                    if (doc != null && totalPages > 1) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                "Pages ($selectedPageCount of $totalPages selected)",
                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                color = colors.onSurfaceVariant
                            )
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(
                                    selected = options.pageRangeText.isBlank(),
                                    onClick = { onSetPageSelection((0 until totalPages).toList()) },
                                    shape = CircleShape,
                                    label = { Text("All $totalPages") }
                                )
                                FilterChip(
                                    selected = false,
                                    onClick = {
                                        onSetPageSelection((0 until totalPages).filter { it % 2 == 0 })
                                    },
                                    shape = CircleShape,
                                    label = { Text("Odd") }
                                )
                                FilterChip(
                                    selected = false,
                                    onClick = {
                                        val evens = (0 until totalPages).filter { it % 2 == 1 }
                                        if (evens.isNotEmpty()) onSetPageSelection(evens)
                                    },
                                    shape = CircleShape,
                                    label = { Text("Even") }
                                )
                            }
                            OutlinedTextField(
                                value = options.pageRangeText,
                                onValueChange = { txt -> onUpdateOptions { it.copy(pageRangeText = txt) } },
                                placeholder = { Text("All pages (e.g. 1-3, 5)") },
                                isError = state.pageRangeError != null,
                                supportingText = state.pageRangeError?.let { msg -> { Text(msg) } },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp)
                            )
                        }
                    }

                    // More options shortcut into the full Prepare & Edit screen
                    if (doc != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    onToggleExpanded()
                                    onEditDocument()
                                }
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                AppIcons.AutoFixHigh,
                                contentDescription = null,
                                tint = colors.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                "More options (filters, ID card, sign)",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.primary,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                AppIcons.ChevronRight,
                                contentDescription = null,
                                tint = colors.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            // Centered expand/collapse handle chevron (Android system print style)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpanded)
                    .padding(vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    AppIcons.ArrowDown,
                    contentDescription = if (expanded) "Collapse print options" else "Expand print options",
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier
                        .size(22.dp)
                        .graphicsLayer { rotationZ = chevronRotation }
                )
            }
        }
    }
}

@Composable
private fun PrintPagePreviewCard(
    doc: PreparedDocument,
    documents: DocumentProcessor,
    pageIndex: Int,
    totalPages: Int,
    isIncluded: Boolean,
    options: PrintJobOptions,
    capabilities: PrinterCapabilities,
    colorFilter: ColorFilter?,
    useInches: Boolean,
    onTapPage: () -> Unit,
    onToggleInclude: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    var pageBitmap by remember(doc.id, pageIndex) {
        mutableStateOf(if (pageIndex == 0) doc.previewBitmap else null)
    }
    var pageMetrics by remember(doc.id, pageIndex) {
        mutableStateOf(
            if (pageIndex == 0) (doc.sourceWidthPx to doc.sourceHeightPx)
            else (595 to 842)
        )
    }

    LaunchedEffect(doc.id, pageIndex) {
        if (doc.isPdf) {
            pageMetrics = documents.pdfPageMetrics(doc.file, pageIndex)
            if (pageIndex != 0 || pageBitmap == null) {
                pageBitmap = documents.renderPdfPage(doc.file, pageIndex, maxWidth = 960)
            }
        } else if (pageBitmap == null) {
            pageBitmap = doc.previewBitmap
        }
    }

    val placement = remember(
        pageMetrics,
        doc.sourceDpiX,
        doc.sourceDpiY,
        options,
        capabilities.unprintableMarginsMm
    ) {
        computePlacementForSource(
            options = options,
            rawWidthPx = pageMetrics.first,
            rawHeightPx = pageMetrics.second,
            rawDpiX = if (doc.isPdf) 72f else doc.sourceDpiX,
            rawDpiY = if (doc.isPdf) 72f else doc.sourceDpiY,
            unprintableMarginsMm = capabilities.unprintableMarginsMm
        )
    }

    val displayBitmap = remember(pageBitmap, options.sourceRotationDegrees, options.cropRect) {
        transformPreviewBitmap(pageBitmap, options.sourceRotationDegrees, options.cropRect)
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colors.surfaceContainer,
        border = BorderStroke(
            width = if (isIncluded) 1.dp else 1.dp,
            color = if (isIncluded) colors.outlineVariant.copy(alpha = 0.65f)
            else colors.outlineVariant.copy(alpha = 0.3f)
        ),
        shadowElevation = if (isIncluded) 3.dp else 0.dp,
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = if (isIncluded) 1f else 0.56f }
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Large tappable true-proportion paper stage
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onTapPage)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                val availW = maxWidth
                val maxH = 380.dp
                val boxAspect = if (maxH.value > 0f) availW.value / maxH.value else 1f
                val (sheetW, sheetH) = if (placement.sheetAspect > boxAspect) {
                    availW to (availW / placement.sheetAspect)
                } else {
                    (maxH * placement.sheetAspect) to maxH
                }

                PrintSheetSurface(
                    bitmap = displayBitmap,
                    placement = placement,
                    sheetWidth = sheetW,
                    sheetHeight = sheetH,
                    colorFilter = colorFilter,
                    contentDescription = "Page ${pageIndex + 1} preview, tap to zoom and adjust"
                )

                if (!isIncluded) {
                    Surface(
                        shape = CircleShape,
                        color = colors.surfaceContainerHigh.copy(alpha = 0.94f),
                        border = BorderStroke(1.dp, colors.outlineVariant)
                    ) {
                        Text(
                            "Excluded",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                        )
                    }
                }
            }

            // Bottom page footer strip (matches Android system print: 1/6 centered + include circle checkbox on right)
            Surface(
                color = colors.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 6.dp, top = 2.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val unitLabel = if (useInches) "in" else "mm"
                    val imgW = if (useInches) String.format("%.1f", placement.imageWidthMm / 25.4f)
                    else "${placement.imageWidthMm.roundToInt()}"
                    val imgH = if (useInches) String.format("%.1f", placement.imageHeightMm / 25.4f)
                    else "${placement.imageHeightMm.roundToInt()}"

                    Text(
                        "${imgW}×${imgH} $unitLabel",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = if (placement.isOverflowingSheet) colors.error else colors.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                        maxLines = 1
                    )
                    Text(
                        "${pageIndex + 1}/$totalPages",
                        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f),
                        contentAlignment = Alignment.CenterEnd
                    ) {
                        if (totalPages > 1) {
                            IconButton(
                                onClick = onToggleInclude,
                                modifier = Modifier.size(44.dp)
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = if (isIncluded) colors.primary else Color.Transparent,
                                    border = if (isIncluded) null else BorderStroke(2.dp, colors.onSurfaceVariant),
                                    modifier = Modifier.size(24.dp)
                                ) {
                                    if (isIncluded) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                AppIcons.Check,
                                                contentDescription = "Exclude page ${pageIndex + 1}",
                                                tint = colors.onPrimary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            Spacer(Modifier.size(44.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PrintSheetSurface(
    bitmap: Bitmap?,
    placement: PrintPlacement,
    sheetWidth: androidx.compose.ui.unit.Dp,
    sheetHeight: androidx.compose.ui.unit.Dp,
    colorFilter: ColorFilter?,
    contentDescription: String
) {
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val sheetWPx = with(density) { sheetWidth.toPx() }.coerceAtLeast(1f)
    val sheetHPx = with(density) { sheetHeight.toPx() }.coerceAtLeast(1f)
    val imgWpx = placement.imageWidthFrac * sheetWPx
    val imgHpx = placement.imageHeightFrac * sheetHPx
    val imgXpx = (placement.imageLeftFrac + placement.imageWidthFrac / 2f - 0.5f) * sheetWPx
    val imgYpx = (placement.imageTopFrac + placement.imageHeightFrac / 2f - 0.5f) * sheetHPx

    Box(contentAlignment = Alignment.Center) {
        // Dimmed overflow copy behind paper when oversized (never silently shrink)
        if (bitmap != null && placement.isOverflowingSheet) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                colorFilter = colorFilter,
                alpha = 0.24f,
                modifier = Modifier
                    .size(with(density) { imgWpx.toDp() }, with(density) { imgHpx.toDp() })
                    .offset { IntOffset(imgXpx.roundToInt(), imgYpx.roundToInt()) }
            )
        }

        Surface(
            modifier = Modifier.size(sheetWidth, sheetHeight),
            shape = RoundedCornerShape(4.dp),
            color = Color.White,
            shadowElevation = 6.dp,
            border = BorderStroke(0.75.dp, colors.outlineVariant)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clipToBounds(),
                contentAlignment = Alignment.Center
            ) {
                if (bitmap == null) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(24.dp),
                        color = colors.primary
                    )
                } else {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = contentDescription,
                        contentScale = ContentScale.FillBounds,
                        colorFilter = colorFilter,
                        modifier = Modifier
                            .size(with(density) { imgWpx.toDp() }, with(density) { imgHpx.toDp() })
                            .offset { IntOffset(imgXpx.roundToInt(), imgYpx.roundToInt()) }
                    )
                }

                // Printer-reported unprintable margin shading + user margin dashed frame
                val unprintableColor = colors.error.copy(alpha = 0.14f)
                val guideColor = colors.primary.copy(alpha = 0.55f)
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    if (placement.unprintableMarginsMm?.hasAnyMargin == true) {
                        val t = placement.unprintableTopFrac * h
                        val b = placement.unprintableBottomFrac * h
                        val l = placement.unprintableLeftFrac * w
                        val r = placement.unprintableRightFrac * w
                        if (t > 0f) drawRect(unprintableColor, Offset.Zero, Size(w, t))
                        if (b > 0f) drawRect(unprintableColor, Offset(0f, h - b), Size(w, b))
                        if (l > 0f) drawRect(unprintableColor, Offset(0f, t), Size(l, (h - t - b).coerceAtLeast(0f)))
                        if (r > 0f) drawRect(unprintableColor, Offset(w - r, t), Size(r, (h - t - b).coerceAtLeast(0f)))
                    }
                    if (placement.marginTopMm > 0f || placement.marginBottomMm > 0f ||
                        placement.marginLeftMm > 0f || placement.marginRightMm > 0f
                    ) {
                        drawRect(
                            color = guideColor,
                            topLeft = Offset(placement.printableLeftFrac * w, placement.printableTopFrac * h),
                            size = Size(placement.printableWidthFrac * w, placement.printableHeightFrac * h),
                            style = Stroke(
                                width = 1.2.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
                            )
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FullScreenPageZoomDialog(
    doc: PreparedDocument,
    documents: DocumentProcessor,
    pageIndex: Int,
    options: PrintJobOptions,
    capabilities: PrinterCapabilities,
    colorFilter: ColorFilter?,
    useInches: Boolean,
    onToggleUnit: () -> Unit,
    onUpdateOptions: ((PrintJobOptions) -> PrintJobOptions) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    var activeTab by remember { mutableStateOf(PageSheetTab.SIZE) }
    var viewZoom by remember { mutableFloatStateOf(1f) }
    var viewPan by remember { mutableStateOf(Offset.Zero) }

    var hiResBitmap by remember(doc.id, pageIndex) {
        mutableStateOf(if (pageIndex == 0) doc.previewBitmap else null)
    }
    var pageMetrics by remember(doc.id, pageIndex) {
        mutableStateOf(if (pageIndex == 0) (doc.sourceWidthPx to doc.sourceHeightPx) else (595 to 842))
    }

    LaunchedEffect(doc.id, pageIndex) {
        if (doc.isPdf) {
            pageMetrics = documents.pdfPageMetrics(doc.file, pageIndex)
            hiResBitmap = documents.renderPdfPage(doc.file, pageIndex, maxWidth = 1400) ?: hiResBitmap
        } else {
            hiResBitmap = doc.previewBitmap
        }
    }

    val rotatedOnlyBitmap = remember(hiResBitmap, options.sourceRotationDegrees) {
        transformPreviewBitmap(hiResBitmap, options.sourceRotationDegrees, CropRect.FULL)
    }
    val croppedPreviewBitmap = remember(hiResBitmap, options.sourceRotationDegrees, options.cropRect) {
        transformPreviewBitmap(hiResBitmap, options.sourceRotationDegrees, options.cropRect)
    }

    val placement = remember(
        pageMetrics,
        doc.sourceDpiX,
        doc.sourceDpiY,
        options,
        capabilities.unprintableMarginsMm
    ) {
        computePlacementForSource(
            options = options,
            rawWidthPx = pageMetrics.first,
            rawHeightPx = pageMetrics.second,
            rawDpiX = if (doc.isPdf) 72f else doc.sourceDpiX,
            rawDpiY = if (doc.isPdf) 72f else doc.sourceDpiY,
            unprintableMarginsMm = capabilities.unprintableMarginsMm
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = colors.surfaceContainerLowest
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                // Top bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(AppIcons.Close, contentDescription = "Close zoom view")
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Page ${pageIndex + 1} / ${doc.pageCount}",
                            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.Bold
                        )
                        val unitLabel = if (useInches) "in" else "mm"
                        fun fmt(mm: Float) = if (useInches) String.format("%.2f", mm / 25.4f) else String.format("%.1f", mm)
                        Text(
                            "Sheet ${fmt(placement.sheetWidthMm)}×${fmt(placement.sheetHeightMm)} · Image ${fmt(placement.imageWidthMm)}×${fmt(placement.imageHeightMm)} $unitLabel",
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = if (placement.isOverflowingSheet) colors.error else colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    TextButton(onClick = {
                        viewZoom = 1f
                        viewPan = Offset.Zero
                        onUpdateOptions {
                            it.copy(
                                sizeMode = PrintSizeMode.FIT,
                                scalePercent = 100,
                                exactWidthMm = null,
                                exactHeightMm = null,
                                marginPreset = MarginPreset.NONE,
                                marginTopMm = 0f,
                                marginBottomMm = 0f,
                                marginLeftMm = 0f,
                                marginRightMm = 0f,
                                offsetXMm = 0f,
                                offsetYMm = 0f,
                                sourceRotationDegrees = 0,
                                cropRect = CropRect.FULL
                            )
                        }
                    }) {
                        Text("Reset")
                    }
                }

                // Hero interactive canvas
                BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clipToBounds()
                        .background(colors.surfaceContainer)
                        .padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val availW = maxWidth
                    val availH = maxHeight
                    val boxAspect = if (availH.value > 0f) availW.value / availH.value else 1f

                    if (activeTab == PageSheetTab.CROP && rotatedOnlyBitmap != null) {
                        val imgAspect = (rotatedOnlyBitmap.width.toFloat() / rotatedOnlyBitmap.height.coerceAtLeast(1))
                            .coerceAtLeast(0.1f)
                        val (cw, ch) = if (imgAspect > boxAspect) {
                            availW to (availW / imgAspect)
                        } else {
                            (availH * imgAspect) to availH
                        }
                        Box(
                            modifier = Modifier
                                .size(cw, ch)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color.White)
                        ) {
                            Image(
                                bitmap = rotatedOnlyBitmap.asImageBitmap(),
                                contentDescription = "Crop page",
                                contentScale = ContentScale.Fit,
                                colorFilter = colorFilter,
                                modifier = Modifier.fillMaxSize()
                            )
                            PrintCropOverlay(
                                crop = options.cropRect,
                                onCropChange = { nextCrop ->
                                    onUpdateOptions { it.copy(cropRect = nextCrop) }
                                }
                            )
                        }
                    } else {
                        val (sheetW, sheetH) = if (placement.sheetAspect > boxAspect) {
                            availW to (availW / placement.sheetAspect)
                        } else {
                            (availH * placement.sheetAspect) to availH
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(Unit) {
                                    detectTransformGestures { _, pan, zoom, _ ->
                                        val nextZoom = (viewZoom * zoom).coerceIn(1f, 4f)
                                        viewZoom = nextZoom
                                        viewPan = if (nextZoom <= 1.01f) Offset.Zero else viewPan + pan
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier.graphicsLayer {
                                    scaleX = viewZoom
                                    scaleY = viewZoom
                                    translationX = viewPan.x
                                    translationY = viewPan.y
                                }
                            ) {
                                PrintSheetSurface(
                                    bitmap = croppedPreviewBitmap,
                                    placement = placement,
                                    sheetWidth = sheetW,
                                    sheetHeight = sheetH,
                                    colorFilter = colorFilter,
                                    contentDescription = "Zoomed page preview"
                                )
                            }
                        }
                    }
                }

                // Docked bottom sheet panel with Size / Margins / Rotate / Crop tabs
                Surface(
                    shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                    color = colors.surfaceContainerLow,
                    tonalElevation = 4.dp,
                    shadowElevation = 10.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .imePadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        EditorModeBar(
                            items = PageSheetTab.entries,
                            selected = activeTab,
                            label = { it.label },
                            icon = { tab ->
                                when (tab) {
                                    PageSheetTab.SIZE -> AppIcons.Tune
                                    PageSheetTab.MARGINS -> AppIcons.CropSquare
                                    PageSheetTab.ROTATE -> AppIcons.RotateRight
                                    PageSheetTab.CROP -> AppIcons.Crop
                                }
                            },
                            onSelect = { activeTab = it }
                        )

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 220.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            when (activeTab) {
                                PageSheetTab.SIZE -> {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            "Image Size",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = colors.onSurfaceVariant
                                        )
                                        TextButton(onClick = onToggleUnit) {
                                            Text(if (useInches) "Inches" else "Millimeters", fontWeight = FontWeight.Bold)
                                        }
                                    }
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        PrintSizeMode.entries.forEach { mode ->
                                            FilterChip(
                                                selected = options.sizeMode == mode,
                                                onClick = {
                                                    onUpdateOptions { curr ->
                                                        val seededW = if (mode == PrintSizeMode.EXACT_SIZE && curr.exactWidthMm == null) {
                                                            placement.imageWidthMm
                                                        } else curr.exactWidthMm
                                                        val seededH = if (mode == PrintSizeMode.EXACT_SIZE && curr.exactHeightMm == null) {
                                                            placement.imageHeightMm
                                                        } else curr.exactHeightMm
                                                        curr.copy(sizeMode = mode, exactWidthMm = seededW, exactHeightMm = seededH)
                                                    }
                                                },
                                                shape = CircleShape,
                                                label = { Text(mode.displayName) }
                                            )
                                        }
                                    }
                                    if (options.sizeMode == PrintSizeMode.CUSTOM_SCALE) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text("Scale", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                                            Text(
                                                "${options.scalePercent}%",
                                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                                color = colors.primary,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                        Slider(
                                            value = options.scalePercent.toFloat(),
                                            onValueChange = { v -> onUpdateOptions { it.copy(scalePercent = v.roundToInt()) } },
                                            valueRange = 10f..250f
                                        )
                                    }
                                    if (options.sizeMode == PrintSizeMode.EXACT_SIZE) {
                                        val effAspect = (croppedPreviewBitmap?.width ?: pageMetrics.first).toFloat() /
                                            (croppedPreviewBitmap?.height ?: pageMetrics.second).coerceAtLeast(1)
                                        ExactSizeInputs(
                                            widthMm = options.exactWidthMm ?: placement.imageWidthMm,
                                            heightMm = options.exactHeightMm ?: placement.imageHeightMm,
                                            lockAspectRatio = options.lockAspectRatio,
                                            useInches = useInches,
                                            imageAspect = effAspect,
                                            onToggleLock = { locked -> onUpdateOptions { it.copy(lockAspectRatio = locked) } },
                                            onChangeSize = { wMm, hMm ->
                                                onUpdateOptions { it.copy(exactWidthMm = wMm, exactHeightMm = hMm) }
                                            }
                                        )
                                    }
                                    if (options.offsetXMm != 0f || options.offsetYMm != 0f) {
                                        TextButton(
                                            onClick = { onUpdateOptions { it.copy(offsetXMm = 0f, offsetYMm = 0f) } }
                                        ) {
                                            Text("Center on sheet")
                                        }
                                    }
                                }

                                PageSheetTab.MARGINS -> {
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        MarginPreset.entries.forEach { preset ->
                                            FilterChip(
                                                selected = options.marginPreset == preset,
                                                onClick = {
                                                    onUpdateOptions { curr ->
                                                        val mm = preset.defaultMm
                                                        if (mm != null) {
                                                            curr.copy(
                                                                marginPreset = preset,
                                                                marginTopMm = mm,
                                                                marginBottomMm = mm,
                                                                marginLeftMm = mm,
                                                                marginRightMm = mm
                                                            )
                                                        } else curr.copy(marginPreset = MarginPreset.CUSTOM)
                                                    }
                                                },
                                                shape = CircleShape,
                                                label = { Text(preset.displayName) }
                                            )
                                        }
                                    }
                                    if (options.marginPreset == MarginPreset.CUSTOM) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text("Link all sides", style = MaterialTheme.typography.bodySmall)
                                            Switch(
                                                checked = options.marginsLinked,
                                                onCheckedChange = { linked ->
                                                    onUpdateOptions { curr ->
                                                        if (linked) {
                                                            val m = curr.marginTopMm
                                                            curr.copy(
                                                                marginsLinked = true,
                                                                marginTopMm = m,
                                                                marginBottomMm = m,
                                                                marginLeftMm = m,
                                                                marginRightMm = m
                                                            )
                                                        } else curr.copy(marginsLinked = false)
                                                    }
                                                }
                                            )
                                        }
                                        if (options.marginsLinked) {
                                            MarginSliderRow("All sides", options.marginTopMm, useInches) { mm ->
                                                onUpdateOptions {
                                                    it.copy(marginTopMm = mm, marginBottomMm = mm, marginLeftMm = mm, marginRightMm = mm)
                                                }
                                            }
                                        } else {
                                            MarginSliderRow("Top", options.marginTopMm, useInches) { mm ->
                                                onUpdateOptions { it.copy(marginTopMm = mm) }
                                            }
                                            MarginSliderRow("Bottom", options.marginBottomMm, useInches) { mm ->
                                                onUpdateOptions { it.copy(marginBottomMm = mm) }
                                            }
                                            MarginSliderRow("Left", options.marginLeftMm, useInches) { mm ->
                                                onUpdateOptions { it.copy(marginLeftMm = mm) }
                                            }
                                            MarginSliderRow("Right", options.marginRightMm, useInches) { mm ->
                                                onUpdateOptions { it.copy(marginRightMm = mm) }
                                            }
                                        }
                                    }
                                }

                                PageSheetTab.ROTATE -> {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        BouncyPillButton(
                                            onClick = {
                                                onUpdateOptions {
                                                    it.copy(sourceRotationDegrees = (it.sourceRotationDegrees + 90) % 360)
                                                }
                                            },
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(AppIcons.RotateRight, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Rotate 90°")
                                        }
                                        BouncyOutlinedPillButton(
                                            onClick = { onUpdateOptions { it.copy(sourceRotationDegrees = 0) } },
                                            enabled = options.sourceRotationDegrees % 360 != 0
                                        ) {
                                            Text("${((options.sourceRotationDegrees % 360) + 360) % 360}° · Reset")
                                        }
                                    }
                                }

                                PageSheetTab.CROP -> {
                                    Text(
                                        "Drag the corner handles above to crop. Print output uses this exact crop.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.onSurfaceVariant
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        BouncyOutlinedPillButton(
                                            onClick = { onUpdateOptions { it.copy(cropRect = CropRect.FULL) } },
                                            enabled = !options.cropRect.isFullPage,
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text("Reset Crop")
                                        }
                                        BouncyPillButton(
                                            onClick = { activeTab = PageSheetTab.SIZE },
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(AppIcons.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Done")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PrintCropOverlay(
    crop: CropRect,
    onCropChange: (CropRect) -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var activeHandle by remember { mutableIntStateOf(0) }
    var currentCrop by remember(crop) { mutableStateOf(crop.normalized(0.08f)) }
    val currentOnChange by rememberUpdatedState(onCropChange)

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
                            1 -> currentCrop.copy(left = currentCrop.left + dx, top = currentCrop.top + dy).normalized(0.08f)
                            2 -> currentCrop.copy(right = currentCrop.right + dx, top = currentCrop.top + dy).normalized(0.08f)
                            3 -> currentCrop.copy(left = currentCrop.left + dx, bottom = currentCrop.bottom + dy).normalized(0.08f)
                            4 -> currentCrop.copy(right = currentCrop.right + dx, bottom = currentCrop.bottom + dy).normalized(0.08f)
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
                        currentOnChange(updated)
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
        drawRect(accent, Offset(lx, ty), Size(rx - lx, by - ty), style = Stroke(width = 3.dp.toPx()))

        val r = 9.dp.toPx()
        listOf(Offset(lx, ty), Offset(rx, ty), Offset(lx, by), Offset(rx, by)).forEach { corner ->
            drawCircle(Color.White, radius = r, center = corner)
            drawCircle(accent, radius = r, center = corner, style = Stroke(width = 3.dp.toPx()))
        }
    }
}

@Composable
private fun ActivePrintJobCard(
    job: PrintJobStatus,
    onCancelJob: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val isDone = job.state == JobState.COMPLETED
    val isErr = job.state == JobState.ABORTED || job.state == JobState.CANCELED
    val container = when {
        isDone -> colors.tertiaryContainer
        isErr -> colors.errorContainer
        else -> colors.primaryContainer
    }
    val content = when {
        isDone -> colors.onTertiaryContainer
        isErr -> colors.onErrorContainer
        else -> colors.onPrimaryContainer
    }
    Surface(shape = RoundedCornerShape(20.dp), color = container) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (!job.isTerminal) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = content)
            } else {
                Icon(
                    if (isDone) AppIcons.CheckCircle else AppIcons.ErrorOutline,
                    contentDescription = null,
                    tint = content
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    job.stateMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = content
                )
                if (job.jobId > 0) {
                    Text(
                        "Job #${job.jobId}",
                        style = MaterialTheme.typography.labelSmall,
                        color = content.copy(alpha = 0.8f)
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

@Composable
private fun EmptyPrintState(
    isLoading: Boolean,
    onPickFiles: () -> Unit,
    onTakePhoto: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.6f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(26.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (isLoading) {
                    CircularProgressIndicator()
                    Text("Opening file…", style = MaterialTheme.typography.bodyMedium)
                } else {
                    Surface(
                        shape = CircleShape,
                        color = colors.primaryContainer,
                        modifier = Modifier.size(64.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                AppIcons.Description,
                                contentDescription = null,
                                modifier = Modifier.size(30.dp),
                                tint = colors.onPrimaryContainer
                            )
                        }
                    }
                    Text(
                        "Choose something to print",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Pick a PDF or photos, snap a camera photo, or use Android's Share menu from any app.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        BouncyPillButton(onClick = onPickFiles, modifier = Modifier.weight(1f)) {
                            Icon(AppIcons.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Pick File")
                        }
                        BouncyTonalPillButton(onClick = onTakePhoto, modifier = Modifier.weight(1f)) {
                            Icon(AppIcons.PhotoCamera, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Photo")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExactSizeInputs(
    widthMm: Float,
    heightMm: Float,
    lockAspectRatio: Boolean,
    useInches: Boolean,
    imageAspect: Float,
    onToggleLock: (Boolean) -> Unit,
    onChangeSize: (Float, Float) -> Unit
) {
    val factor = if (useInches) 1f / 25.4f else 1f
    val unit = if (useInches) "in" else "mm"
    var wText by remember(useInches, (widthMm * 10).roundToInt()) {
        mutableStateOf(String.format(if (useInches) "%.2f" else "%.1f", widthMm * factor))
    }
    var hText by remember(useInches, (heightMm * 10).roundToInt()) {
        mutableStateOf(String.format(if (useInches) "%.2f" else "%.1f", heightMm * factor))
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = wText,
                onValueChange = { raw ->
                    wText = raw
                    val parsed = raw.toFloatOrNull()
                    if (parsed != null && parsed > 0f) {
                        val nextW = (parsed / factor).coerceIn(5f, 1000f)
                        val nextH = if (lockAspectRatio) (nextW / imageAspect.coerceAtLeast(0.1f)) else heightMm
                        onChangeSize(nextW, nextH)
                    }
                },
                label = { Text("Width ($unit)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp)
            )
            OutlinedTextField(
                value = hText,
                onValueChange = { raw ->
                    hText = raw
                    val parsed = raw.toFloatOrNull()
                    if (parsed != null && parsed > 0f) {
                        val nextH = (parsed / factor).coerceIn(5f, 1000f)
                        val nextW = if (lockAspectRatio) (nextH * imageAspect.coerceAtLeast(0.1f)) else widthMm
                        onChangeSize(nextW, nextH)
                    }
                },
                label = { Text("Height ($unit)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp)
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Lock aspect ratio",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Switch(checked = lockAspectRatio, onCheckedChange = onToggleLock)
        }
    }
}

@Composable
private fun MarginSliderRow(
    label: String,
    valueMm: Float,
    useInches: Boolean,
    onValueChange: (Float) -> Unit
) {
    val display = if (useInches) String.format("%.2f in", valueMm / 25.4f) else "${valueMm.roundToInt()} mm"
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                display,
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Slider(value = valueMm, onValueChange = onValueChange, valueRange = 0f..50f)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> CompactDropdown(
    selectedLabel: String,
    items: List<T>,
    itemLabel: (T) -> String,
    onSelect: (T) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = !expanded }
    ) {
        OutlinedTextField(
            value = selectedLabel,
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(MenuAnchorType.PrimaryNotEditable),
            shape = RoundedCornerShape(14.dp)
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            items.forEach { item ->
                DropdownMenuItem(
                    text = { Text(itemLabel(item)) },
                    onClick = {
                        onSelect(item)
                        expanded = false
                    }
                )
            }
        }
    }
}

private fun computePlacementForSource(
    options: PrintJobOptions,
    rawWidthPx: Int,
    rawHeightPx: Int,
    rawDpiX: Float,
    rawDpiY: Float,
    unprintableMarginsMm: UnprintableMarginsMm?
): PrintPlacement {
    val rot = ((options.sourceRotationDegrees % 360) + 360) % 360
    val rotW = if (rot == 90 || rot == 270) rawHeightPx else rawWidthPx
    val rotH = if (rot == 90 || rot == 270) rawWidthPx else rawHeightPx
    val dpiX = if (rot == 90 || rot == 270) rawDpiY else rawDpiX
    val dpiY = if (rot == 90 || rot == 270) rawDpiX else rawDpiY
    val crop = options.cropRect.normalized(0.05f)
    val effW = (rotW * crop.width).roundToInt().coerceAtLeast(1)
    val effH = (rotH * crop.height).roundToInt().coerceAtLeast(1)
    return PrintPlacement.compute(
        options = options,
        sourceWidthPx = effW,
        sourceHeightPx = effH,
        sourceDpiX = dpiX.coerceAtLeast(1f),
        sourceDpiY = dpiY.coerceAtLeast(1f),
        unprintableMarginsMm = unprintableMarginsMm
    )
}

private fun transformPreviewBitmap(
    source: Bitmap?,
    rotationDegrees: Int,
    crop: CropRect
): Bitmap? {
    if (source == null) return null
    val normRot = ((rotationDegrees % 360) + 360) % 360
    val rotated = if (normRot == 0) {
        source
    } else {
        val m = Matrix().apply { postRotate(normRot.toFloat()) }
        Bitmap.createBitmap(source, 0, 0, source.width, source.height, m, true)
    }
    val normCrop = crop.normalized(0.05f)
    if (normCrop.isFullPage) return rotated
    val x = (normCrop.left * rotated.width).roundToInt().coerceIn(0, (rotated.width - 1).coerceAtLeast(0))
    val y = (normCrop.top * rotated.height).roundToInt().coerceIn(0, (rotated.height - 1).coerceAtLeast(0))
    val w = (normCrop.width * rotated.width).roundToInt().coerceIn(1, (rotated.width - x).coerceAtLeast(1))
    val h = (normCrop.height * rotated.height).roundToInt().coerceIn(1, (rotated.height - y).coerceAtLeast(1))
    return Bitmap.createBitmap(rotated, x, y, w, h)
}

private fun computeSheetCount(
    selectedPageCount: Int,
    duplexMode: DuplexMode,
    copies: Int
): Int {
    if (selectedPageCount <= 0) return 0
    val perCopy = if (duplexMode == DuplexMode.NONE) selectedPageCount else (selectedPageCount + 1) / 2
    return perCopy * copies.coerceAtLeast(1)
}

private fun shortPaperLabel(size: PaperSize): String =
    size.displayName.substringBefore(" (")

private fun shortDuplexLabel(mode: DuplexMode): String = when (mode) {
    DuplexMode.NONE -> "None"
    DuplexMode.LONG_EDGE -> "Long edge"
    DuplexMode.SHORT_EDGE -> "Short edge"
}
