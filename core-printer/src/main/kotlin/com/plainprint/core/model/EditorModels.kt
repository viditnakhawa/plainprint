package com.plainprint.core.model

/**
 * Normalized [0f..1f] crop rectangle relative to the rotated page dimensions.
 */
data class CropRect(
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 1f,
    val bottom: Float = 1f
) {
    val isFullPage: Boolean
        get() = left <= 0.002f && top <= 0.002f && right >= 0.998f && bottom >= 0.998f

    val width: Float get() = (right - left).coerceAtLeast(0.05f)
    val height: Float get() = (bottom - top).coerceAtLeast(0.05f)

    fun normalized(minSpan: Float = 0.08f): CropRect {
        val l = left.coerceIn(0f, 1f - minSpan)
        val t = top.coerceIn(0f, 1f - minSpan)
        val r = right.coerceIn(l + minSpan, 1f)
        val b = bottom.coerceIn(t + minSpan, 1f)
        return CropRect(l, t, r, b)
    }

    companion object {
        val FULL = CropRect(0f, 0f, 1f, 1f)
    }
}

enum class CleanupFilter(val displayName: String) {
    NONE("Original"),
    AUTO_ENHANCE("Clean Doc"),
    BW_THRESHOLD("Crisp B&W"),
    GRAYSCALE("Grayscale")
}

data class PageAdjustments(
    val rotationDegrees: Int = 0,
    val crop: CropRect = CropRect.FULL,
    val filter: CleanupFilter = CleanupFilter.NONE,
    val brightness: Float = 0f, // -0.5f .. +0.5f
    val contrast: Float = 1f    //  0.5f ..  2.0f
) {
    val isDefault: Boolean
        get() = (rotationDegrees % 360 == 0) &&
            crop.isFullPage &&
            filter == CleanupFilter.NONE &&
            kotlin.math.abs(brightness) < 0.01f &&
            kotlin.math.abs(contrast - 1f) < 0.01f
}

data class NormPoint(val x: Float, val y: Float)

sealed class AnnotationItem {
    abstract val id: String

    data class TextStamp(
        override val id: String,
        val text: String,
        val x: Float, // center x in 0..1
        val y: Float, // center y in 0..1
        val widthFraction: Float = 0.36f,
        val colorArgb: Int = 0xFF0F172A.toInt()
    ) : AnnotationItem()

    data class RedactionBox(
        override val id: String,
        val rect: CropRect,
        val colorArgb: Int = 0xFF000000.toInt()
    ) : AnnotationItem()

    data class SignatureOverlay(
        override val id: String,
        val strokes: List<List<NormPoint>>, // each point normalized 0..1 inside `bounds`
        val bounds: CropRect,
        val colorArgb: Int = 0xFF0F172A.toInt(),
        val strokeWidthFraction: Float = 0.035f
    ) : AnnotationItem()
}

enum class LayoutPreset(
    val displayName: String,
    val shortLabel: String,
    val pagesPerSheet: Int
) {
    SINGLE("1 Page per Sheet", "1-up", 1),
    TWO_UP("2-up (2 per Sheet)", "2-up", 2),
    FOUR_UP("4-up (4 per Sheet)", "4-up", 4),
    ID_CARD_A4("ID Card (Front + Back)", "ID Card", 2),
    PHOTO_GRID("Photo Grid (4×)", "4× Photo", 4)
}

enum class ScaleMode(val displayName: String) {
    FIT("Fit"),
    FILL("Fill"),
    MARGINS("Margins")
}

data class LayoutSettings(
    val preset: LayoutPreset = LayoutPreset.SINGLE,
    val scaleMode: ScaleMode = ScaleMode.FIT,
    val marginPts: Float = 18f
)

data class SheetSlot(
    val pageIndex: Int,
    val leftPts: Float,
    val topPts: Float,
    val widthPts: Float,
    val heightPts: Float,
    val drawCardFrame: Boolean = false
)

data class SheetPlan(
    val sheetNumber: Int,
    val sheetWidthPts: Float,
    val sheetHeightPts: Float,
    val slots: List<SheetSlot>
)
