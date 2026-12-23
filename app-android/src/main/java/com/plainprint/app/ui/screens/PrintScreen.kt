package com.plainprint.app.ui.screens

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.plainprint.app.MainUiState
import com.plainprint.app.ui.components.*
import com.plainprint.app.ui.icons.AppIcons
import com.plainprint.core.model.*
import com.plainprint.core.util.PrintPlacement
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PrintScreen(
    state: MainUiState,
    onBack: () -> Unit,
    onPickFiles: () -> Unit,
    onTakePhoto: () -> Unit,
    onEditDocument: () -> Unit,
    onUpdateOptions: ((PrintJobOptions) -> PrintJobOptions) -> Unit,
    onRefreshPrinter: () -> Unit,
    onPrint: () -> Unit,
    onCancelJob: () -> Unit
) {
    val doc = state.printDocument
    val caps = state.printerStatus?.capabilities ?: PrinterCapabilities()
    val options = state.printOptions
    val colors = MaterialTheme.colorScheme
    val grayscaleMatrix = remember { ColorMatrix().apply { setToSaturation(0f) } }
    var useInches by remember { mutableStateOf(false) }

    val rot = ((options.sourceRotationDegrees % 360) + 360) % 360
    val effSourceW = if (doc != null) {
        if (rot == 90 || rot == 270) doc.sourceHeightPx else doc.sourceWidthPx
    } else 1
    val effSourceH = if (doc != null) {
        if (rot == 90 || rot == 270) doc.sourceWidthPx else doc.sourceHeightPx
    } else 1
    val effDpiX = if (doc != null) {
        if (rot == 90 || rot == 270) doc.sourceDpiY else doc.sourceDpiX
    } else 96f
    val effDpiY = if (doc != null) {
        if (rot == 90 || rot == 270) doc.sourceDpiX else doc.sourceDpiY
    } else 96f

    val placement = remember(doc?.id, options, caps.unprintableMarginsMm) {
        if (doc == null) null
        else PrintPlacement.compute(
            options = options,
            sourceWidthPx = effSourceW,
            sourceHeightPx = effSourceH,
            sourceDpiX = effDpiX,
            sourceDpiY = effDpiY,
            unprintableMarginsMm = caps.unprintableMarginsMm
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Print", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    // Single navigation affordance (Back only, no duplicate Close button)
                    IconButton(onClick = onBack) {
                        Icon(AppIcons.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.background)
            )
        },
        bottomBar = {
            if (doc != null) {
                Surface(
                    color = colors.background.copy(alpha = 0.96f),
                    shadowElevation = 0.dp
                ) {
                    Column {
                        HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f))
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
                                        color = colors.onPrimary
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Text("Sending…")
                                } else {
                                    Icon(AppIcons.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        if (options.copies > 1) "Print ${options.copies} copies"
                                        else if (placement?.isOverflowingSheet == true) "Print (Cropped)"
                                        else "Print",
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        containerColor = colors.background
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
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = container
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (!job.isTerminal) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = content
                                )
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
            }

            state.printError?.let { err ->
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
                        Icon(AppIcons.ErrorOutline, contentDescription = null, tint = colors.onErrorContainer)
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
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
                            Text("Retry", color = colors.onErrorContainer, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            if (doc == null) {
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
                        if (state.isLoadingDocument) {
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
                                "Pick a PDF or photos, snap a quick camera pic, or use Android's Share button from any app.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant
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
                // True-scale live paper sheet preview card
                Surface(
                    shape = RoundedCornerShape(26.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.6f))
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (doc.previewBitmap != null && placement != null) {
                            PrintSheetPreview(
                                bitmap = doc.previewBitmap,
                                placement = placement,
                                rotationDegrees = options.sourceRotationDegrees,
                                grayscale = options.colorMode == ColorMode.GRAYSCALE,
                                colorFilter = if (options.colorMode == ColorMode.GRAYSCALE) {
                                    ColorFilter.colorMatrix(grayscaleMatrix)
                                } else null,
                                useInches = useInches,
                                onDragOffsetMm = { dxMm, dyMm ->
                                    onUpdateOptions {
                                        it.copy(
                                            offsetXMm = (it.offsetXMm + dxMm).coerceIn(-250f, 250f),
                                            offsetYMm = (it.offsetYMm + dyMm).coerceIn(-250f, 250f)
                                        )
                                    }
                                },
                                onPinchScale = { zoom ->
                                    onUpdateOptions {
                                        val nextScale = (it.scalePercent * zoom).roundToInt().coerceIn(10, 400)
                                        it.copy(sizeMode = PrintSizeMode.CUSTOM_SCALE, scalePercent = nextScale)
                                    }
                                }
                            )

                            // Quick preview toolbar: Rotate, Center, Reset
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AssistChip(
                                    onClick = {
                                        onUpdateOptions {
                                            it.copy(sourceRotationDegrees = (it.sourceRotationDegrees + 90) % 360)
                                        }
                                    },
                                    label = { Text("Rotate") },
                                    leadingIcon = { Icon(AppIcons.RotateRight, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                    shape = CircleShape
                                )
                                AssistChip(
                                    onClick = {
                                        onUpdateOptions { it.copy(offsetXMm = 0f, offsetYMm = 0f) }
                                    },
                                    label = { Text("Center") },
                                    shape = CircleShape
                                )
                                AssistChip(
                                    onClick = {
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
                                                sourceRotationDegrees = 0
                                            )
                                        }
                                    },
                                    label = { Text("Reset") },
                                    shape = CircleShape
                                )
                            }

                            // Paper-edge overflow warning — never silently shrink!
                            AnimatedVisibility(visible = placement.isOverflowingSheet) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = colors.errorContainer.copy(alpha = 0.85f),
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
                                            "Image extends past the paper edge and will be cropped (dimmed area). Switch to Fit or lower scale to avoid cutting it off.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.onErrorContainer
                                        )
                                    }
                                }
                            }

                            // Separate informational note for unprintable printer margins (not paper-edge overflow)
                            AnimatedVisibility(visible = !placement.isOverflowingSheet && placement.isClippedByMargins) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = colors.surfaceContainerHigh,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            AppIcons.Info,
                                            contentDescription = null,
                                            tint = colors.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            "Content enters the printer's unprintable margin border.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.onSurfaceVariant
                                        )
                                    }
                                }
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
                                val fmtInfo = if (caps.supportedFormats.isEmpty()) "formats pending"
                                else caps.supportedFormats.firstOrNull {
                                    it.equals("application/pdf", true) ||
                                        it.equals("image/pwg-raster", true) ||
                                        it.equals("image/jpeg", true)
                                } ?: "unsupported"
                                Text(
                                    "${pluralize(doc.pageCount, "page")} · ${formatSize(doc.sizeBytes)} · $fmtInfo",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant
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

                // Image Size & Margins Card
                Surface(
                    shape = RoundedCornerShape(26.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.6f))
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Size & Margins", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            TextButton(onClick = { useInches = !useInches }) {
                                Text(if (useInches) "in" else "mm", fontWeight = FontWeight.Bold)
                            }
                        }

                        OptionSection("Size Preset") {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                PrintSizeMode.entries.forEach { mode ->
                                    FilterChip(
                                        selected = options.sizeMode == mode,
                                        onClick = {
                                            onUpdateOptions { curr ->
                                                val seededW = if (mode == PrintSizeMode.EXACT_SIZE && curr.exactWidthMm == null) {
                                                    placement?.imageWidthMm?.roundToInt()?.toFloat() ?: 85.6f
                                                } else curr.exactWidthMm
                                                val seededH = if (mode == PrintSizeMode.EXACT_SIZE && curr.exactHeightMm == null) {
                                                    placement?.imageHeightMm?.roundToInt()?.toFloat() ?: 54f
                                                } else curr.exactHeightMm
                                                curr.copy(
                                                    sizeMode = mode,
                                                    exactWidthMm = seededW,
                                                    exactHeightMm = seededH
                                                )
                                            }
                                        },
                                        shape = CircleShape,
                                        label = { Text(mode.displayName) }
                                    )
                                }
                            }
                        }

                        if (options.sizeMode == PrintSizeMode.CUSTOM_SCALE) {
                            Column {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("Scale", style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
                                    Text(
                                        "${options.scalePercent}%",
                                        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                        fontWeight = FontWeight.Bold,
                                        color = colors.primary
                                    )
                                }
                                Slider(
                                    value = options.scalePercent.toFloat(),
                                    onValueChange = { v -> onUpdateOptions { it.copy(scalePercent = v.roundToInt()) } },
                                    valueRange = 10f..250f
                                )
                            }
                        }

                        if (options.sizeMode == PrintSizeMode.EXACT_SIZE) {
                            ExactSizeInputs(
                                widthMm = options.exactWidthMm ?: placement?.imageWidthMm ?: 85.6f,
                                heightMm = options.exactHeightMm ?: placement?.imageHeightMm ?: 54f,
                                lockAspectRatio = options.lockAspectRatio,
                                useInches = useInches,
                                imageAspect = effSourceW.toFloat() / effSourceH.coerceAtLeast(1),
                                onToggleLock = { locked -> onUpdateOptions { it.copy(lockAspectRatio = locked) } },
                                onChangeSize = { wMm, hMm ->
                                    onUpdateOptions { it.copy(exactWidthMm = wMm, exactHeightMm = hMm) }
                                }
                            )
                        }

                        OptionSection("Margins (White Border)") {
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
                                                } else {
                                                    curr.copy(marginPreset = MarginPreset.CUSTOM)
                                                }
                                            }
                                        },
                                        shape = CircleShape,
                                        label = { Text(preset.displayName) }
                                    )
                                }
                            }
                        }

                        if (options.marginPreset == MarginPreset.CUSTOM) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Link all sides", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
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
                                            } else {
                                                curr.copy(marginsLinked = false)
                                            }
                                        }
                                    }
                                )
                            }

                            if (options.marginsLinked) {
                                MarginSliderRow("All sides", options.marginTopMm, useInches) { mm ->
                                    onUpdateOptions {
                                        it.copy(
                                            marginTopMm = mm,
                                            marginBottomMm = mm,
                                            marginLeftMm = mm,
                                            marginRightMm = mm
                                        )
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
                }

                // Print options card
                Surface(
                    shape = RoundedCornerShape(26.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.6f))
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Copies", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                            Surface(
                                shape = CircleShape,
                                color = colors.surfaceContainerLow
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
                                        style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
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

            // Generous bottom scroll padding so Two-Sided & other chips never clip under the dock
            Spacer(Modifier.height(44.dp))
        }
    }
}

@Composable
private fun PrintSheetPreview(
    bitmap: Bitmap,
    placement: PrintPlacement,
    rotationDegrees: Int,
    grayscale: Boolean,
    colorFilter: ColorFilter?,
    useInches: Boolean,
    onDragOffsetMm: (Float, Float) -> Unit,
    onPinchScale: (Float) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val currentOnDrag by rememberUpdatedState(onDragOffsetMm)
    val currentOnPinch by rememberUpdatedState(onPinchScale)
    val displayBitmap = remember(bitmap, rotationDegrees) {
        val norm = ((rotationDegrees % 360) + 360) % 360
        if (norm == 0) bitmap
        else {
            val m = android.graphics.Matrix().apply { postRotate(norm.toFloat()) }
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, m, true)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(300.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(colors.surfaceContainer)
                .padding(18.dp),
            contentAlignment = Alignment.Center
        ) {
            val availW = maxWidth
            val availH = maxHeight
            val boxAspect = if (availH.value > 0f) availW.value / availH.value else 1f
            val (sheetW, sheetH) = if (placement.sheetAspect > boxAspect) {
                availW to (availW / placement.sheetAspect)
            } else {
                (availH * placement.sheetAspect) to availH
            }
            val sheetWPx = with(density) { sheetW.toPx() }.coerceAtLeast(1f)
            val sheetHPx = with(density) { sheetH.toPx() }.coerceAtLeast(1f)

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(placement.sheetWidthMm, placement.sheetHeightMm) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            if (kotlin.math.abs(zoom - 1f) > 0.01f) {
                                currentOnPinch(zoom)
                            }
                            if (pan != Offset.Zero) {
                                val dxMm = pan.x / sheetWPx * placement.sheetWidthMm
                                val dyMm = pan.y / sheetHPx * placement.sheetHeightMm
                                currentOnDrag(dxMm, dyMm)
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                val imgWpx = placement.imageWidthFrac * sheetWPx
                val imgHpx = placement.imageHeightFrac * sheetHPx
                val imgXpx = (placement.imageLeftFrac + placement.imageWidthFrac / 2f - 0.5f) * sheetWPx
                val imgYpx = (placement.imageTopFrac + placement.imageHeightFrac / 2f - 0.5f) * sheetHPx

                // Dimmed copy of image behind the paper to visualize cropped overflow area
                if (placement.isOverflowingSheet) {
                    Image(
                        bitmap = displayBitmap.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.FillBounds,
                        colorFilter = colorFilter,
                        alpha = 0.25f,
                        modifier = Modifier
                            .size(with(density) { imgWpx.toDp() }, with(density) { imgHpx.toDp() })
                            .offset { IntOffset(imgXpx.roundToInt(), imgYpx.roundToInt()) }
                    )
                }

                // Physical paper sheet at exact true aspect ratio
                Surface(
                    modifier = Modifier.size(sheetW, sheetH),
                    shape = RoundedCornerShape(4.dp),
                    color = Color.White,
                    shadowElevation = 8.dp,
                    border = BorderStroke(1.dp, colors.outlineVariant)
                ) {
                    Box(modifier = Modifier.fillMaxSize().clipToBounds()) {
                        Image(
                            bitmap = displayBitmap.asImageBitmap(),
                            contentDescription = "True-scale print preview",
                            contentScale = ContentScale.FillBounds,
                            colorFilter = colorFilter,
                            modifier = Modifier
                                .size(with(density) { imgWpx.toDp() }, with(density) { imgHpx.toDp() })
                                .offset { IntOffset(imgXpx.roundToInt(), imgYpx.roundToInt()) }
                        )

                        // Unprintable hardware margin shading (only if reported by printer IPP) + dashed user margin box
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

        // Physical dimension readout beneath the preview
        val unitLabel = if (useInches) "in" else "mm"
        fun fmt(mm: Float): String = if (useInches) {
            String.format("%.2f", mm / 25.4f)
        } else {
            String.format("%.1f", mm)
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Sheet: ${fmt(placement.sheetWidthMm)} × ${fmt(placement.sheetHeightMm)} $unitLabel",
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = colors.onSurfaceVariant
            )
            Text(
                "Image: ${fmt(placement.imageWidthMm)} × ${fmt(placement.imageHeightMm)} $unitLabel",
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = if (placement.isOverflowingSheet) colors.error else colors.primary,
                fontWeight = FontWeight.SemiBold
            )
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
    val display = if (useInches) {
        String.format("%.2f in", valueMm / 25.4f)
    } else {
        "${valueMm.roundToInt()} mm"
    }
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
        Slider(
            value = valueMm,
            onValueChange = onValueChange,
            valueRange = 0f..50f
        )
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
