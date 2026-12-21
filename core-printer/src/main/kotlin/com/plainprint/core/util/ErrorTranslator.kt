package com.plainprint.core.util

import com.plainprint.core.model.JobState
import com.plainprint.core.model.PrinterState

object ErrorTranslator {

    private val REASON_MESSAGES = mapOf(
        "media-empty" to "Out of paper — load paper into the tray.",
        "media-needed" to "Load paper into the tray to continue.",
        "media-jam" to "Paper jam detected — clear the paper path.",
        "media-low" to "Paper tray is running low.",
        "cover-open" to "Printer cover or scanner lid is open.",
        "door-open" to "Ink access door or cover is open.",
        "interlock-open" to "Printer door is open — close it to continue.",
        "marker-supply-empty" to "Ink tank is empty — refill ink to continue.",
        "marker-supply-low" to "Ink is running low.",
        "toner-empty" to "Ink/toner is empty.",
        "toner-low" to "Ink/toner is low.",
        "paused" to "Printer is paused.",
        "shutdown" to "Printer is shutting down.",
        "offline" to "Printer is offline.",
        "spool-area-full" to "Printer memory is full — wait a moment or cancel queued jobs.",
        "input-tray-missing" to "Paper tray is missing or not fully pushed in.",
        "output-tray-missing" to "Output tray is closed or missing.",
        "output-area-full" to "Output tray is full — remove printed pages.",
        "marker-waste-full" to "Ink absorber/maintenance box is full.",
        "other-error" to "Printer reported an error — check its front panel.",
        "wifi-not-configured" to "Wi-Fi is not configured."
    )

    private val CRITICAL_REASONS = setOf(
        "media-empty", "media-needed", "media-jam", "cover-open", "door-open",
        "interlock-open", "marker-supply-empty", "toner-empty", "offline",
        "shutdown", "input-tray-missing", "output-area-full", "marker-waste-full"
    )

    fun mapPrinterState(rawCode: Int, rawReasons: List<String>): PrinterState {
        val cleaned = rawReasons.map { cleanReason(it) }.filter { it.isNotBlank() && it != "none" }
        if (cleaned.any { it in listOf("offline", "shutdown") }) return PrinterState.OFFLINE
        return when (rawCode) {
            3 -> PrinterState.READY
            4 -> PrinterState.PROCESSING
            5 -> PrinterState.STOPPED
            else -> PrinterState.UNKNOWN
        }
    }

    fun formatPrinterMessage(state: PrinterState, rawReasons: List<String>): String {
        val cleaned = rawReasons.map { cleanReason(it) }.filter { it.isNotBlank() && it != "none" }
        val critical = cleaned.firstOrNull { it in CRITICAL_REASONS }
        if (critical != null) {
            return REASON_MESSAGES[critical] ?: humanizeKeyword(critical)
        }
        val warning = cleaned.firstOrNull { it in REASON_MESSAGES }
        if (warning != null && state != PrinterState.READY) {
            return REASON_MESSAGES[warning] ?: humanizeKeyword(warning)
        }
        val base = when (state) {
            PrinterState.READY -> "Ready to print & scan"
            PrinterState.PROCESSING -> "Printing or busy…"
            PrinterState.STOPPED -> "Stopped — check the printer"
            PrinterState.SLEEPING -> "Sleeping (will wake on job)"
            PrinterState.OFFLINE -> "Printer appears offline"
            PrinterState.UNKNOWN -> "Connected"
        }
        return if (warning != null) {
            "$base · ${REASON_MESSAGES[warning]}"
        } else {
            base
        }
    }

    fun mapJobState(rawCode: Int): JobState = when (rawCode) {
        3 -> JobState.PENDING
        4 -> JobState.HELD
        5 -> JobState.PROCESSING
        6 -> JobState.STOPPED
        7 -> JobState.CANCELED
        8 -> JobState.ABORTED
        9 -> JobState.COMPLETED
        else -> JobState.UNKNOWN
    }

    fun formatJobMessage(state: JobState, reasons: List<String>, pagesCompleted: Int): String {
        val cleaned = reasons.map { cleanReason(it) }.filter { it.isNotBlank() && it != "none" }
        val detail = cleaned.firstNotNullOfOrNull { REASON_MESSAGES[it] }
        val base = when (state) {
            JobState.PENDING -> "Queued on printer…"
            JobState.HELD -> "Job held on printer"
            JobState.PROCESSING -> if (pagesCompleted > 0) "Printing (page $pagesCompleted done)…" else "Printing…"
            JobState.STOPPED -> "Job paused on printer"
            JobState.CANCELED -> "Job cancelled"
            JobState.ABORTED -> "Job aborted by printer"
            JobState.COMPLETED -> if (pagesCompleted > 0) "Done — printed $pagesCompleted page(s)" else "Print completed"
            JobState.UNKNOWN -> "Checking job status…"
        }
        return if (detail != null && state !in setOf(JobState.COMPLETED, JobState.CANCELED)) {
            "$base ($detail)"
        } else {
            base
        }
    }

    fun ippStatusToMessage(statusCode: Int): String = when (statusCode) {
        0x0000 -> "OK"
        0x0001 -> "OK (some unsupported attributes ignored)"
        0x0002 -> "OK (conflicting attributes resolved)"
        0x0400 -> "Bad print request sent to printer"
        0x0401 -> "Printer requires authentication (forbidden)"
        0x0402 -> "Access forbidden by printer"
        0x0403 -> "Printer does not allow this action"
        0x0404 -> "Not found (job or endpoint missing)"
        0x0406 -> "Printer timed out waiting for data"
        0x040A -> "Document format not supported by printer"
        0x040B -> "One or more print options aren't supported"
        0x0500 -> "Printer encountered an internal error"
        0x0503 -> "Printer is busy — try again in a moment"
        0x0507 -> "Printer is busy right now"
        else -> "Printer returned status 0x${statusCode.toString(16).padStart(4, '0')}"
    }

    fun cleanReason(raw: String): String = raw
        .removeSuffix("-error")
        .removeSuffix("-warning")
        .removeSuffix("-report")
        .trim()
        .lowercase()

    private fun humanizeKeyword(keyword: String): String =
        keyword.replace("-", " ").replaceFirstChar { it.uppercase() }
}
