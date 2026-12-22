package com.plainprint.app.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.plainprint.app.editor.EditablePage
import com.plainprint.app.ui.icons.AppIcons
import com.plainprint.core.model.CleanupFilter
import com.plainprint.core.model.LayoutPreset
import kotlin.math.roundToInt

fun pluralize(count: Int, singular: String, plural: String = "${singular}s"): String =
    "$count ${if (count == 1) singular else plural}"

/**
 * Calm, reactive Material 3 hero stage displaying the white printable sheet at its exact
 * natural aspect ratio without awkward clipping or shifting. Reserves space along the
 * bottom edge for unobtrusive floating pager & Page/Sheet toggle pills.
 */
@Composable
fun EditorHeroCanvas(
    bitmap: Bitmap?,
    contentKey: Any,
    contentDescription: String,
    isSheetView: Boolean,
    sheetIndex: Int,
    sheetCount: Int,
    isBusy: Boolean,
    showModeToggle: Boolean = true,
    onToggleSheetView: (Boolean) -> Unit,
    onSelectSheetIndex: (Int) -> Unit,
    modifier: Modifier = Modifier,
    overlayContent: (@Composable BoxScope.() -> Unit)? = null
) {
    val colors = MaterialTheme.colorScheme
    val stageShape = RoundedCornerShape(18.dp)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(296.dp),
        shape = stageShape,
        color = colors.surfaceContainer,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.7f))
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Reserve bottom rail so floating pills never overlap crop handles or document edges.
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        start = 16.dp,
                        end = 16.dp,
                        top = 14.dp,
                        bottom = if (showModeToggle) 54.dp else 14.dp
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (bitmap == null) {
                    CircularProgressIndicator(
                        color = colors.primary,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(28.dp)
                    )
                } else {
                    AnimatedContent(
                        targetState = contentKey to bitmap,
                        transitionSpec = {
                            (fadeIn(ExpressiveMotion.snappySpring()) +
                                scaleIn(initialScale = 0.96f, animationSpec = ExpressiveMotion.snappySpring())) togetherWith
                                (fadeOut(ExpressiveMotion.snappySpring()) +
                                    scaleOut(targetScale = 0.98f, animationSpec = ExpressiveMotion.snappySpring()))
                        },
                        label = "heroPaperTransition"
                    ) { (_, bmp) ->
                        val imgAspect = (bmp.width.toFloat() / bmp.height.toFloat().coerceAtLeast(1f))
                            .coerceAtLeast(0.1f)
                        val availW = maxWidth
                        val availH = maxHeight
                        val boxAspect = if (availH.value > 0f) availW.value / availH.value else 1f
                        val (paperW, paperH) = if (imgAspect > boxAspect) {
                            availW to (availW / imgAspect)
                        } else {
                            (availH * imgAspect) to availH
                        }

                        Surface(
                            modifier = Modifier.size(width = paperW, height = paperH),
                            shape = RoundedCornerShape(6.dp),
                            color = Color.White,
                            shadowElevation = 8.dp,
                            border = BorderStroke(0.5.dp, colors.outlineVariant)
                        ) {
                            Box(modifier = Modifier.fillMaxSize()) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = contentDescription,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize()
                                )
                                if (overlayContent != null) {
                                    overlayContent()
                                }
                            }
                        }
                    }
                }
            }

            if (isBusy) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .align(Alignment.TopCenter),
                    color = colors.primary,
                    trackColor = Color.Transparent
                )
            }

            // Bottom-left compact sheet pager when in multi-sheet layout view
            if (isSheetView && sheetCount > 1 && showModeToggle) {
                Surface(
                    shape = CircleShape,
                    color = colors.surfaceContainerHigh.copy(alpha = 0.95f),
                    border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.8f)),
                    shadowElevation = 2.dp,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 10.dp, bottom = 8.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { onSelectSheetIndex(sheetIndex - 1) },
                            enabled = sheetIndex > 0,
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                AppIcons.ChevronLeft,
                                contentDescription = "Previous sheet",
                                modifier = Modifier.size(18.dp),
                                tint = if (sheetIndex > 0) colors.onSurface else colors.onSurfaceVariant.copy(alpha = 0.38f)
                            )
                        }
                        Text(
                            "${sheetIndex + 1} / $sheetCount",
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                            color = colors.onSurface,
                            modifier = Modifier.padding(horizontal = 2.dp)
                        )
                        IconButton(
                            onClick = { onSelectSheetIndex(sheetIndex + 1) },
                            enabled = sheetIndex < sheetCount - 1,
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                AppIcons.ChevronRight,
                                contentDescription = "Next sheet",
                                modifier = Modifier.size(18.dp),
                                tint = if (sheetIndex < sheetCount - 1) colors.onSurface else colors.onSurfaceVariant.copy(alpha = 0.38f)
                            )
                        }
                    }
                }
            }

            // Bottom-right subtle floating toggle pill: Page view ↔ Sheet view
            if (showModeToggle) {
                val toggleInteraction = remember { MutableInteractionSource() }
                val toggleScale = rememberPressScale(toggleInteraction, pressedScale = 0.93f)
                Surface(
                    shape = CircleShape,
                    color = colors.surfaceContainerHigh.copy(alpha = 0.95f),
                    border = BorderStroke(
                        1.dp,
                        if (isSheetView) colors.primary.copy(alpha = 0.55f)
                        else colors.outlineVariant.copy(alpha = 0.85f)
                    ),
                    shadowElevation = 2.dp,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 10.dp, bottom = 8.dp)
                        .graphicsLayer {
                            scaleX = toggleScale
                            scaleY = toggleScale
                        }
                        .clip(CircleShape)
                        .clickable(interactionSource = toggleInteraction, indication = null) {
                            onToggleSheetView(!isSheetView)
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            if (isSheetView) AppIcons.Description else AppIcons.GridView,
                            contentDescription = null,
                            tint = if (isSheetView) colors.primary else colors.onSurfaceVariant,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            if (isSheetView) "Sheet view" else "Page view",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isSheetView) colors.primary else colors.onSurface,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

/**
 * Compact horizontal thumbnail strip (48×64dp) with active primary ring,
 * corner page badge, and a dashed "+ Add" card.
 */
@Composable
fun EditorThumbnailStrip(
    pages: List<EditablePage>,
    thumbnails: Map<String, Bitmap>,
    selectedIndex: Int,
    onSelectPage: (Int) -> Unit,
    onAddFiles: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme

    LazyRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        itemsIndexed(pages, key = { _, p -> p.id }) { idx, page ->
            val isSelected = idx == selectedIndex
            val thumb = thumbnails[page.id]
            val interaction = remember { MutableInteractionSource() }
            val scale = rememberPressScale(interaction, pressedScale = 0.92f)
            val ringColor by animateColorAsState(
                targetValue = if (isSelected) colors.primary else colors.outlineVariant.copy(alpha = 0.7f),
                animationSpec = ExpressiveMotion.snappySpring(),
                label = "thumbRing"
            )

            Surface(
                modifier = Modifier
                    .size(width = 48.dp, height = 64.dp)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    }
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(interactionSource = interaction, indication = null) {
                        onSelectPage(idx)
                    },
                shape = RoundedCornerShape(10.dp),
                color = Color.White,
                shadowElevation = if (isSelected) 4.dp else 1.dp,
                border = BorderStroke(if (isSelected) 2.dp else 1.dp, ringColor)
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    if (thumb != null) {
                        Image(
                            bitmap = thumb.asImageBitmap(),
                            contentDescription = "Page ${idx + 1}",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(3.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(
                                if (isSelected) colors.primary
                                else colors.onSurface.copy(alpha = 0.72f)
                            )
                            .padding(horizontal = 4.dp, vertical = 1.dp)
                    ) {
                        Text(
                            "${idx + 1}",
                            style = TextStyle(
                                fontSize = 9.sp,
                                lineHeight = 11.sp,
                                fontWeight = FontWeight.Bold,
                                fontFeatureSettings = "tnum"
                            ),
                            color = if (isSelected) colors.onPrimary else colors.surface
                        )
                    }
                }
            }
        }

        item(key = "add-page-dashed") {
            val interaction = remember { MutableInteractionSource() }
            val scale = rememberPressScale(interaction, pressedScale = 0.92f)
            val outlineColor = colors.outline.copy(alpha = 0.7f)

            Box(
                modifier = Modifier
                    .size(width = 48.dp, height = 64.dp)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    }
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.surfaceContainerLow)
                    .clickable(interactionSource = interaction, indication = null, onClick = onAddFiles),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokePx = 1.3.dp.toPx()
                    drawRoundRect(
                        color = outlineColor,
                        topLeft = Offset(strokePx / 2f, strokePx / 2f),
                        size = Size(size.width - strokePx, size.height - strokePx),
                        cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx()),
                        style = Stroke(
                            width = strokePx,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 7f), 0f)
                        )
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        AppIcons.Add,
                        contentDescription = "Add page",
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        "Add",
                        style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Medium),
                        color = colors.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/**
 * 5-item equal-width icon + short label bar that fits comfortably on 360dp phones
 * without mid-word clipping or hidden horizontal scroll.
 */
@Composable
fun <T> EditorModeBar(
    items: List<T>,
    selected: T,
    label: (T) -> String,
    icon: (T) -> ImageVector,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = colors.surfaceContainerLow,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.6f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEach { item ->
                val isSelected = item == selected
                val interaction = remember { MutableInteractionSource() }
                val pressScale = rememberPressScale(interaction, pressedScale = 0.92f)
                val pillBg by animateColorAsState(
                    targetValue = if (isSelected) colors.primaryContainer else Color.Transparent,
                    animationSpec = ExpressiveMotion.snappySpring(),
                    label = "modePillBg"
                )
                val fgColor by animateColorAsState(
                    targetValue = if (isSelected) colors.onPrimaryContainer else colors.onSurfaceVariant,
                    animationSpec = ExpressiveMotion.snappySpring(),
                    label = "modeFg"
                )
                val indicatorAlpha by animateFloatAsState(
                    targetValue = if (isSelected) 1f else 0f,
                    animationSpec = ExpressiveMotion.snappySpring(),
                    label = "modeIndicator"
                )

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 50.dp)
                        .graphicsLayer {
                            scaleX = pressScale
                            scaleY = pressScale
                        }
                        .clip(RoundedCornerShape(10.dp))
                        .background(pillBg)
                        .clickable(interactionSource = interaction, indication = null) {
                            onSelect(item)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        modifier = Modifier.padding(vertical = 6.dp, horizontal = 2.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            icon(item),
                            contentDescription = null,
                            tint = if (isSelected) colors.primary else fgColor,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            label(item),
                            style = TextStyle(
                                fontSize = 11.sp,
                                lineHeight = 13.sp,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                            ),
                            color = fgColor,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Clip
                        )
                    }
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 2.dp)
                            .width(18.dp)
                            .height(2.5.dp)
                            .graphicsLayer { alpha = indicatorAlpha }
                            .clip(CircleShape)
                            .background(colors.primary)
                    )
                }
            }
        }
    }
}

/**
 * Visual wireframe sheet mini-preview card for Layout presets (1-up, 2-up, 4-up, ID Card, 4× Photo).
 */
@Composable
fun LayoutPresetWireframeCard(
    preset: LayoutPreset,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val scale = rememberPressScale(interaction, pressedScale = 0.93f)

    val bgColor by animateColorAsState(
        targetValue = if (selected) colors.primaryContainer else colors.surfaceContainerHigh,
        animationSpec = ExpressiveMotion.snappySpring(),
        label = "layoutCardBg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) colors.primary else colors.outlineVariant.copy(alpha = 0.6f),
        animationSpec = ExpressiveMotion.snappySpring(),
        label = "layoutCardBorder"
    )
    val fgColor by animateColorAsState(
        targetValue = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
        animationSpec = ExpressiveMotion.snappySpring(),
        label = "layoutCardFg"
    )
    val slotColor = if (selected) colors.primary.copy(alpha = 0.35f) else colors.onSurfaceVariant.copy(alpha = 0.25f)
    val sheetBorder = if (selected) colors.primary else colors.onSurfaceVariant.copy(alpha = 0.6f)

    Surface(
        modifier = modifier
            .heightIn(min = 68.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(12.dp))
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = bgColor,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 3.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Canvas(modifier = Modifier.size(width = 34.dp, height = 34.dp)) {
                val pad = 2.dp.toPx()
                val strokeW = 1.3.dp.toPx()
                val sheetIsLandscape = preset == LayoutPreset.TWO_UP
                val sw = if (sheetIsLandscape) size.width - pad * 2f else (size.height - pad * 2f) * 0.72f
                val sh = if (sheetIsLandscape) (size.width - pad * 2f) * 0.72f else size.height - pad * 2f
                val sx = (size.width - sw) / 2f
                val sy = (size.height - sh) / 2f

                // Outer sheet frame
                drawRoundRect(
                    color = sheetBorder,
                    topLeft = Offset(sx, sy),
                    size = Size(sw, sh),
                    cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                    style = Stroke(width = strokeW)
                )

                val innerPad = 3.dp.toPx()
                val gap = 2.dp.toPx()
                when (preset) {
                    LayoutPreset.SINGLE -> {
                        drawRoundRect(
                            color = slotColor,
                            topLeft = Offset(sx + innerPad, sy + innerPad),
                            size = Size(sw - innerPad * 2f, sh - innerPad * 2f),
                            cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
                        )
                    }
                    LayoutPreset.TWO_UP -> {
                        val cw = (sw - innerPad * 2f - gap) / 2f
                        val ch = sh - innerPad * 2f
                        repeat(2) { i ->
                            drawRoundRect(
                                color = slotColor,
                                topLeft = Offset(sx + innerPad + i * (cw + gap), sy + innerPad),
                                size = Size(cw, ch),
                                cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
                            )
                        }
                    }
                    LayoutPreset.FOUR_UP -> {
                        val cw = (sw - innerPad * 2f - gap) / 2f
                        val ch = (sh - innerPad * 2f - gap) / 2f
                        repeat(4) { i ->
                            val col = i % 2
                            val row = i / 2
                            drawRoundRect(
                                color = slotColor,
                                topLeft = Offset(
                                    sx + innerPad + col * (cw + gap),
                                    sy + innerPad + row * (ch + gap)
                                ),
                                size = Size(cw, ch),
                                cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
                            )
                        }
                    }
                    LayoutPreset.ID_CARD_A4 -> {
                        val cardW = sw - innerPad * 2f
                        val cardH = cardW * 0.56f
                        val cardGap = 3.dp.toPx()
                        val topY = sy + (sh - (cardH * 2f + cardGap)) / 2f
                        repeat(2) { row ->
                            drawRoundRect(
                                color = slotColor,
                                topLeft = Offset(sx + innerPad, topY + row * (cardH + cardGap)),
                                size = Size(cardW, cardH),
                                cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx())
                            )
                        }
                    }
                    LayoutPreset.PHOTO_GRID -> {
                        val cw = (sw - innerPad * 2f - gap) / 2f
                        val ch = (sh - innerPad * 2f - gap) / 2f
                        repeat(4) { i ->
                            val col = i % 2
                            val row = i / 2
                            val tl = Offset(sx + innerPad + col * (cw + gap), sy + innerPad + row * (ch + gap))
                            drawRect(color = slotColor, topLeft = tl, size = Size(cw, ch))
                            drawRect(color = sheetBorder.copy(alpha = 0.65f), topLeft = tl, size = Size(cw, ch), style = Stroke(width = 0.7.dp.toPx()))
                        }
                    }
                }
            }

            Text(
                preset.shortLabel,
                style = TextStyle(
                    fontSize = 10.sp,
                    lineHeight = 12.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                ),
                color = fgColor,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Clip
            )
        }
    }
}

/**
 * Full-width segmented control with a spring-animated sliding active pill.
 */
@Composable
fun <T> SegmentedControl(
    items: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val selectedIdx = items.indexOf(selected).coerceAtLeast(0)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp),
        shape = RoundedCornerShape(12.dp),
        color = colors.surfaceContainerHigh,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.55f))
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(3.dp)
        ) {
            val count = items.size.coerceAtLeast(1)
            val segmentW = maxWidth / count
            val indicatorOffset by animateDpAsState(
                targetValue = segmentW * selectedIdx,
                animationSpec = ExpressiveMotion.bouncySpring(),
                label = "segOffset"
            )

            Box(
                modifier = Modifier
                    .offset(x = indicatorOffset)
                    .width(segmentW)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(9.dp))
                    .background(colors.primaryContainer)
                    .border(1.dp, colors.primary, RoundedCornerShape(9.dp))
            )

            Row(modifier = Modifier.fillMaxSize()) {
                items.forEach { item ->
                    val isSelected = item == selected
                    val fg by animateColorAsState(
                        targetValue = if (isSelected) colors.onPrimaryContainer else colors.onSurfaceVariant,
                        animationSpec = ExpressiveMotion.snappySpring(),
                        label = "segText"
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(9.dp))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { onSelect(item) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            label(item),
                            style = TextStyle(
                                fontSize = 13.sp,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                            ),
                            color = fg,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}

/**
 * Equal-width 4-column cleanup filter swatch card with crisp mini-document preview.
 */
@Composable
fun FilterSwatchCard(
    filter: CleanupFilter,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val scale = rememberPressScale(interaction, pressedScale = 0.93f)

    val bgColor by animateColorAsState(
        targetValue = if (selected) colors.primaryContainer else colors.surfaceContainerHigh,
        animationSpec = ExpressiveMotion.snappySpring(),
        label = "filterBg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) colors.primary else colors.outlineVariant.copy(alpha = 0.6f),
        animationSpec = ExpressiveMotion.snappySpring(),
        label = "filterBorder"
    )
    val fgColor by animateColorAsState(
        targetValue = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
        animationSpec = ExpressiveMotion.snappySpring(),
        label = "filterFg"
    )

    Surface(
        modifier = modifier
            .heightIn(min = 66.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(12.dp))
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = bgColor,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Canvas(modifier = Modifier.size(width = 30.dp, height = 28.dp)) {
                val (paperBg, lineMain, lineAccent) = when (filter) {
                    CleanupFilter.NONE -> Triple(
                        Color(0xFFF3EFE6),
                        Color(0xFF475569),
                        Color(0xFF3B82F6)
                    )
                    CleanupFilter.AUTO_ENHANCE -> Triple(
                        Color(0xFFFFFFFF),
                        Color(0xFF0F172A),
                        Color(0xFF0284C7)
                    )
                    CleanupFilter.BW_THRESHOLD -> Triple(
                        Color(0xFFFFFFFF),
                        Color(0xFF000000),
                        Color(0xFF000000)
                    )
                    CleanupFilter.GRAYSCALE -> Triple(
                        Color(0xFFE5E7EB),
                        Color(0xFF374151),
                        Color(0xFF6B7280)
                    )
                }
                drawRoundRect(
                    color = paperBg,
                    cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                )
                drawRoundRect(
                    color = Color.Black.copy(alpha = 0.14f),
                    cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
                    style = Stroke(width = 0.9.dp.toPx())
                )
                val xStart = 5.dp.toPx()
                val stroke = 2.dp.toPx()
                drawLine(lineAccent, Offset(xStart, 8.dp.toPx()), Offset(size.width - 7.dp.toPx(), 8.dp.toPx()), stroke, StrokeCap.Round)
                drawLine(lineMain, Offset(xStart, 14.dp.toPx()), Offset(size.width - 5.dp.toPx(), 14.dp.toPx()), stroke, StrokeCap.Round)
                drawLine(lineMain.copy(alpha = 0.7f), Offset(xStart, 20.dp.toPx()), Offset(size.width - 10.dp.toPx(), 20.dp.toPx()), stroke, StrokeCap.Round)
            }
            Text(
                filter.displayName,
                style = TextStyle(
                    fontSize = 10.5.sp,
                    lineHeight = 12.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                ),
                color = fgColor,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Clip
            )
        }
    }
}

/**
 * Slim 4dp center-origin slider whose active track grows outward from the neutral midpoint
 * (0 for Brightness, 100% for Contrast), paired with a tabular-nums value readout.
 */
@Composable
fun CenterOriginSlider(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    neutralValue: Float,
    formattedValue: String,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    var isDragging by remember { mutableStateOf(false) }
    val thumbScale by animateFloatAsState(
        targetValue = if (isDragging) 1.18f else 1f,
        animationSpec = ExpressiveMotion.bouncySpring(),
        label = "thumbScale"
    )
    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.001f)
    val valueFraction = ((value - valueRange.start) / span).coerceIn(0f, 1f)
    val neutralFraction = ((neutralValue - valueRange.start) / span).coerceIn(0f, 1f)
    val isNeutral = kotlin.math.abs(value - neutralValue) < span * 0.015f

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                label,
                style = MaterialTheme.typography.labelLarge,
                color = colors.onSurfaceVariant
            )
            Text(
                formattedValue,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontFeatureSettings = "tnum",
                    fontWeight = if (isNeutral) FontWeight.Medium else FontWeight.Bold
                ),
                color = if (isNeutral) colors.onSurfaceVariant else colors.primary
            )
        }

        val currentOnChange by rememberUpdatedState(onValueChange)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
                .pointerInput(valueRange) {
                    val thumbRadiusPx = with(density) { 10.dp.toPx() }
                    fun xToValue(x: Float): Float {
                        val usable = (size.width - thumbRadiusPx * 2f).coerceAtLeast(1f)
                        val frac = ((x - thumbRadiusPx) / usable).coerceIn(0f, 1f)
                        // Subtle magnetic snap right at neutral center
                        val raw = valueRange.start + frac * span
                        return if (kotlin.math.abs(raw - neutralValue) < span * 0.025f) neutralValue else raw
                    }
                    detectTapGestures(
                        onTap = { pos -> currentOnChange(xToValue(pos.x)) }
                    )
                }
                .pointerInput(valueRange) {
                    val thumbRadiusPx = with(density) { 10.dp.toPx() }
                    fun xToValue(x: Float): Float {
                        val usable = (size.width - thumbRadiusPx * 2f).coerceAtLeast(1f)
                        val frac = ((x - thumbRadiusPx) / usable).coerceIn(0f, 1f)
                        val raw = valueRange.start + frac * span
                        return if (kotlin.math.abs(raw - neutralValue) < span * 0.022f) neutralValue else raw
                    }
                    detectHorizontalDragGestures(
                        onDragStart = { pos ->
                            isDragging = true
                            currentOnChange(xToValue(pos.x))
                        },
                        onDragEnd = { isDragging = false },
                        onDragCancel = { isDragging = false },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            currentOnChange(xToValue(change.position.x))
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val trackH = 4.dp.toPx()
                val thumbPad = 10.dp.toPx()
                val usableW = (size.width - thumbPad * 2f).coerceAtLeast(1f)
                val centerY = size.height / 2f

                // Inactive slim track
                drawLine(
                    color = colors.surfaceContainerHigh,
                    start = Offset(thumbPad, centerY),
                    end = Offset(size.width - thumbPad, centerY),
                    strokeWidth = trackH,
                    cap = StrokeCap.Round
                )

                // Active track growing outward from neutral midpoint
                val neutralX = thumbPad + neutralFraction * usableW
                val valueX = thumbPad + valueFraction * usableW
                drawLine(
                    color = colors.primary,
                    start = Offset(minOf(neutralX, valueX), centerY),
                    end = Offset(maxOf(neutralX, valueX), centerY),
                    strokeWidth = trackH,
                    cap = StrokeCap.Round
                )

                // Subtle midpoint tick mark
                drawLine(
                    color = if (isNeutral) colors.primary else colors.onSurfaceVariant.copy(alpha = 0.55f),
                    start = Offset(neutralX, centerY - 5.dp.toPx()),
                    end = Offset(neutralX, centerY + 5.dp.toPx()),
                    strokeWidth = 1.6.dp.toPx(),
                    cap = StrokeCap.Round
                )

                // Crisp circular thumb
                val r = 8.dp.toPx() * thumbScale
                drawCircle(
                    color = colors.surface,
                    radius = r + 2.dp.toPx(),
                    center = Offset(valueX, centerY)
                )
                drawCircle(
                    color = colors.primary,
                    radius = r,
                    center = Offset(valueX, centerY)
                )
            }
        }
    }
}
