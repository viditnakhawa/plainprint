package com.plainprint.core.util

/**
 * Parses human-entered page ranges such as "1-3, 5, 8-10" into sorted,
 * deduplicated 0-based page indices.
 */
object PageRangeParser {

    sealed class Result {
        data class Valid(val zeroBasedPages: List<Int>) : Result()
        data class Invalid(val message: String) : Result()
    }

    fun parse(input: String, totalPages: Int): Result {
        if (totalPages <= 0) return Result.Invalid("Document has no pages")
        val trimmed = input.trim()
        if (trimmed.isEmpty()) {
            return Result.Valid((0 until totalPages).toList())
        }

        val pages = linkedSetOf<Int>()
        val parts = trimmed.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.isEmpty()) {
            return Result.Invalid("Enter pages like 1-3, 5")
        }

        for (part in parts) {
            if (part.contains("-")) {
                val bounds = part.split("-").map { it.trim() }
                if (bounds.size != 2 || bounds[0].isEmpty() || bounds[1].isEmpty()) {
                    return Result.Invalid("Invalid range \"$part\". Use format like 1-3")
                }
                val start = bounds[0].toIntOrNull()
                val end = bounds[1].toIntOrNull()
                if (start == null || end == null) {
                    return Result.Invalid("Invalid number in \"$part\"")
                }
                if (start < 1 || end < 1 || start > end) {
                    return Result.Invalid("Range \"$part\" must go from low to high (1–$totalPages)")
                }
                if (end > totalPages) {
                    return Result.Invalid("Page $end exceeds document length ($totalPages)")
                }
                for (p in start..end) {
                    pages.add(p - 1)
                }
            } else {
                val single = part.toIntOrNull()
                    ?: return Result.Invalid("Invalid page \"$part\"")
                if (single < 1 || single > totalPages) {
                    return Result.Invalid("Page $single is out of range (1–$totalPages)")
                }
                pages.add(single - 1)
            }
        }

        return Result.Valid(pages.toList())
    }
}
