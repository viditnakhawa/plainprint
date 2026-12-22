package com.plainprint.core.util

import com.plainprint.core.model.*

/**
 * Pure Kotlin layout planner computing exact PDF-point sheet slots for:
 * - 1-up (Single)
 * - 2-up
 * - 4-up
 * - ID Card Front + Back centered on one A4/target sheet
 * - Photo Grid (4x copies of each page on one sheet)
 */
object LayoutPlanner {

    fun planSheets(
        pageCount: Int,
        paperSize: PaperSize,
        settings: LayoutSettings,
        pageIsLandscape: (Int) -> Boolean = { false }
    ): List<SheetPlan> {
        if (pageCount <= 0) return emptyList()

        val shortPts = minOf(paperSize.widthMm, paperSize.heightMm) * 72f / 25.4f
        val longPts = maxOf(paperSize.widthMm, paperSize.heightMm) * 72f / 25.4f
        val margin = when (settings.scaleMode) {
            ScaleMode.MARGINS -> maxOf(settings.marginPts, 28f)
            ScaleMode.FILL -> 0f
            ScaleMode.FIT -> settings.marginPts.coerceAtLeast(10f)
        }

        return when (settings.preset) {
            LayoutPreset.SINGLE -> {
                (0 until pageCount).map { idx ->
                    val landscape = pageIsLandscape(idx)
                    val w = if (landscape) longPts else shortPts
                    val h = if (landscape) shortPts else longPts
                    SheetPlan(
                        sheetNumber = idx + 1,
                        sheetWidthPts = w,
                        sheetHeightPts = h,
                        slots = listOf(
                            SheetSlot(
                                pageIndex = idx,
                                leftPts = margin,
                                topPts = margin,
                                widthPts = (w - margin * 2f).coerceAtLeast(10f),
                                heightPts = (h - margin * 2f).coerceAtLeast(10f)
                            )
                        )
                    )
                }
            }

            LayoutPreset.TWO_UP -> {
                // Portrait sheet with 2 stacked horizontal slots (or side-by-side landscape)
                val sheetW = longPts
                val sheetH = shortPts
                val gap = 14f
                val slotW = ((sheetW - margin * 2f - gap) / 2f).coerceAtLeast(10f)
                val slotH = (sheetH - margin * 2f).coerceAtLeast(10f)

                (0 until pageCount step 2).mapIndexed { sheetIdx, startIdx ->
                    val slots = mutableListOf<SheetSlot>()
                    slots.add(SheetSlot(startIdx, margin, margin, slotW, slotH))
                    if (startIdx + 1 < pageCount) {
                        slots.add(SheetSlot(startIdx + 1, margin + slotW + gap, margin, slotW, slotH))
                    }
                    SheetPlan(sheetIdx + 1, sheetW, sheetH, slots)
                }
            }

            LayoutPreset.FOUR_UP -> {
                val sheetW = shortPts
                val sheetH = longPts
                val gap = 14f
                val slotW = ((sheetW - margin * 2f - gap) / 2f).coerceAtLeast(10f)
                val slotH = ((sheetH - margin * 2f - gap) / 2f).coerceAtLeast(10f)

                (0 until pageCount step 4).mapIndexed { sheetIdx, startIdx ->
                    val slots = mutableListOf<SheetSlot>()
                    for (offset in 0 until 4) {
                        val pageIdx = startIdx + offset
                        if (pageIdx >= pageCount) break
                        val col = offset % 2
                        val row = offset / 2
                        slots.add(
                            SheetSlot(
                                pageIndex = pageIdx,
                                leftPts = margin + col * (slotW + gap),
                                topPts = margin + row * (slotH + gap),
                                widthPts = slotW,
                                heightPts = slotH
                            )
                        )
                    }
                    SheetPlan(sheetIdx + 1, sheetW, sheetH, slots)
                }
            }

            LayoutPreset.ID_CARD_A4 -> {
                // Standard ISO ID-1 card is 85.6 x 54 mm (~242 x 153 pt).
                // Scale slightly larger (1.15x) and center front + back vertically with clear spacing.
                val sheetW = shortPts
                val sheetH = longPts
                val cardW = minOf(sheetW - margin * 2f, 300f)
                val cardH = cardW * (54f / 85.6f)
                val gap = 28f
                val totalH = cardH * 2f + gap
                val startY = ((sheetH - totalH) / 2f).coerceAtLeast(margin)
                val leftX = (sheetW - cardW) / 2f

                (0 until pageCount step 2).mapIndexed { sheetIdx, startIdx ->
                    val slots = mutableListOf<SheetSlot>()
                    slots.add(
                        SheetSlot(
                            pageIndex = startIdx,
                            leftPts = leftX,
                            topPts = startY,
                            widthPts = cardW,
                            heightPts = cardH,
                            drawCardFrame = true
                        )
                    )
                    if (startIdx + 1 < pageCount) {
                        slots.add(
                            SheetSlot(
                                pageIndex = startIdx + 1,
                                leftPts = leftX,
                                topPts = startY + cardH + gap,
                                widthPts = cardW,
                                heightPts = cardH,
                                drawCardFrame = true
                            )
                        )
                    }
                    SheetPlan(sheetIdx + 1, sheetW, sheetH, slots)
                }
            }

            LayoutPreset.PHOTO_GRID -> {
                // 2x2 grid repeating each page 4 times per sheet (ideal for passport/photo prints)
                val sheetW = shortPts
                val sheetH = longPts
                val gap = 16f
                val cellW = ((sheetW - margin * 2f - gap) / 2f).coerceAtLeast(10f)
                val cellH = ((sheetH - margin * 2f - gap) / 2f).coerceAtLeast(10f)

                (0 until pageCount).map { pageIdx ->
                    val slots = (0 until 4).map { cell ->
                        val col = cell % 2
                        val row = cell / 2
                        SheetSlot(
                            pageIndex = pageIdx,
                            leftPts = margin + col * (cellW + gap),
                            topPts = margin + row * (cellH + gap),
                            widthPts = cellW,
                            heightPts = cellH,
                            drawCardFrame = true
                        )
                    }
                    SheetPlan(pageIdx + 1, sheetW, sheetH, slots)
                }
            }
        }
    }
}
