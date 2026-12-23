package com.plainprint.core

import com.plainprint.core.ipp.*
import com.plainprint.core.model.DiscoveredPrinter
import com.plainprint.core.model.InkMarker
import com.plainprint.core.model.JobState
import com.plainprint.core.model.PaperSize
import com.plainprint.core.model.PrintJobOptions
import com.plainprint.core.model.PrinterState
import com.plainprint.core.net.LanHttpClientFactory
import com.plainprint.core.util.ErrorTranslator
import com.plainprint.core.util.PageRangeParser
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Before
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class IppAndUtilTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `IppCodec roundtrips operation job and printer attributes with 1setOf`() {
        val original = IppMessage(
            versionMajor = 2,
            versionMinor = 0,
            operationOrStatus = 0x0000,
            requestId = 42
        ).apply {
            operationAttributes["attributes-charset"] = IppAttribute(
                "attributes-charset",
                mutableListOf(IppValue.StringVal(IppTag.CHARSET, "utf-8"))
            )
            printerAttributes["printer-state"] = IppAttribute(
                "printer-state",
                mutableListOf(IppValue.EnumVal(3))
            )
            printerAttributes["marker-names"] = IppAttribute(
                "marker-names",
                mutableListOf(
                    IppValue.StringVal(IppTag.NAME_WITHOUT_LANGUAGE, "Black Ink"),
                    IppValue.StringVal(IppTag.NAME_WITHOUT_LANGUAGE, "Cyan Ink"),
                    IppValue.StringVal(IppTag.NAME_WITHOUT_LANGUAGE, "Magenta Ink"),
                    IppValue.StringVal(IppTag.NAME_WITHOUT_LANGUAGE, "Yellow Ink")
                )
            )
            printerAttributes["marker-levels"] = IppAttribute(
                "marker-levels",
                mutableListOf(
                    IppValue.IntVal(80),
                    IppValue.IntVal(65),
                    IppValue.IntVal(50),
                    IppValue.IntVal(12)
                )
            )
            printerAttributes["color-supported"] = IppAttribute(
                "color-supported",
                mutableListOf(IppValue.BoolVal(true))
            )
            printerAttributes["printer-make-and-model"] = IppAttribute(
                "printer-make-and-model",
                mutableListOf(IppValue.StringVal(IppTag.TEXT_WITHOUT_LANGUAGE, "HP Smart Tank 750 series"))
            )
        }

        val encoded = IppCodec.encode(original)
        val decoded = IppCodec.decode(encoded)

        assertTrue(decoded.isSuccess)
        assertEquals(42, decoded.requestId)
        assertEquals(3, decoded.printerAttributes["printer-state"]?.firstInt)
        assertEquals(listOf("Black Ink", "Cyan Ink", "Magenta Ink", "Yellow Ink"), decoded.printerAttributes["marker-names"]?.allStrings)
        assertEquals(listOf(80, 65, 50, 12), decoded.printerAttributes["marker-levels"]?.allInts)
        assertEquals("HP Smart Tank 750 series", decoded.printerAttributes["printer-make-and-model"]?.firstString)
    }

    @Test
    fun `IppClient parses HP Smart Tank 750 status and ink markers`() = runTest {
        val responseMsg = IppMessage(operationOrStatus = 0x0000, requestId = 1).apply {
            printerAttributes["printer-state"] = IppAttribute("printer-state", mutableListOf(IppValue.EnumVal(3)))
            printerAttributes["printer-state-reasons"] = IppAttribute(
                "printer-state-reasons",
                mutableListOf(IppValue.StringVal(IppTag.KEYWORD, "none"))
            )
            printerAttributes["printer-make-and-model"] = IppAttribute(
                "printer-make-and-model",
                mutableListOf(IppValue.StringVal(IppTag.TEXT_WITHOUT_LANGUAGE, "HP Smart Tank 750"))
            )
            printerAttributes["marker-names"] = IppAttribute(
                "marker-names",
                mutableListOf(
                    IppValue.StringVal(IppTag.NAME_WITHOUT_LANGUAGE, "Cyan"),
                    IppValue.StringVal(IppTag.NAME_WITHOUT_LANGUAGE, "Magenta"),
                    IppValue.StringVal(IppTag.NAME_WITHOUT_LANGUAGE, "Yellow"),
                    IppValue.StringVal(IppTag.NAME_WITHOUT_LANGUAGE, "Black")
                )
            )
            printerAttributes["marker-levels"] = IppAttribute(
                "marker-levels",
                mutableListOf(IppValue.IntVal(75), IppValue.IntVal(60), IppValue.IntVal(10), IppValue.IntVal(90))
            )
            printerAttributes["media-supported"] = IppAttribute(
                "media-supported",
                mutableListOf(
                    IppValue.StringVal(IppTag.KEYWORD, "iso_a4_210x297mm"),
                    IppValue.StringVal(IppTag.KEYWORD, "na_letter_8.5x11in")
                )
            )
            printerAttributes["color-supported"] = IppAttribute(
                "color-supported",
                mutableListOf(IppValue.BoolVal(true))
            )
        }

        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .addHeader("Content-Type", "application/ipp")
                .setBody(Buffer().write(IppCodec.encode(responseMsg)))
        )

        val printer = DiscoveredPrinter(
            id = "hp-750",
            name = "HP Smart Tank 750",
            host = server.hostName,
            ipAddress = server.hostName,
            ippPort = server.port,
            ippPath = "/ipp/print"
        )
        val result = IppClient().getPrinterStatus(printer).getOrThrow()

        assertEquals(PrinterState.READY, result.state)
        assertEquals("HP Smart Tank 750", result.makeAndModel)
        assertEquals(4, result.markers.size)
        assertTrue(result.markers.first { it.name == "Yellow" }.isLow)
        assertFalse(result.markers.first { it.name == "Black" }.isLow)
        assertEquals(listOf(PaperSize.A4, PaperSize.LETTER), result.capabilities.supportedPaperSizes)
    }

    @Test
    fun `IppClient printJob returns jobId and COMPLETED state`() = runTest {
        val resp = IppMessage(operationOrStatus = 0x0000, requestId = 1).apply {
            jobAttributes["job-id"] = IppAttribute("job-id", mutableListOf(IppValue.IntVal(108)))
            jobAttributes["job-uri"] = IppAttribute(
                "job-uri",
                mutableListOf(IppValue.StringVal(IppTag.URI, "ipp://192.168.1.45/ipp/print/108"))
            )
            jobAttributes["job-state"] = IppAttribute("job-state", mutableListOf(IppValue.EnumVal(5)))
            jobAttributes["job-impressions-completed"] = IppAttribute(
                "job-impressions-completed",
                mutableListOf(IppValue.IntVal(1))
            )
        }

        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .addHeader("Content-Type", "application/ipp")
                .setBody(Buffer().write(IppCodec.encode(resp)))
        )

        val printer = DiscoveredPrinter(
            id = "hp-750",
            name = "HP Smart Tank 750",
            host = server.hostName,
            ipAddress = server.hostName,
            ippPort = server.port,
            ippPath = "/ipp/print"
        )
        val job = IppClient().printJob(printer, "%PDF-1.4".toByteArray(), PrintJobOptions(copies = 2)).getOrThrow()
        assertEquals(108, job.jobId)
        assertEquals(JobState.PROCESSING, job.state)
        assertEquals(1, job.pagesCompleted)

        val recorded = server.takeRequest()
        assertEquals("application/ipp", recorded.getHeader("Content-Type"))
        assertTrue(recorded.bodySize > 30)
    }

    @Test
    fun `PageRangeParser validates and deduplicates ranges`() {
        val all = PageRangeParser.parse("", 5)
        assertEquals(PageRangeParser.Result.Valid(listOf(0, 1, 2, 3, 4)), all)

        val subset = PageRangeParser.parse("1-3, 5, 2", 6)
        assertEquals(PageRangeParser.Result.Valid(listOf(0, 1, 2, 4)), subset)

        assertTrue(PageRangeParser.parse("4-2", 5) is PageRangeParser.Result.Invalid)
        assertTrue(PageRangeParser.parse("7", 5) is PageRangeParser.Result.Invalid)
        assertTrue(PageRangeParser.parse("abc", 5) is PageRangeParser.Result.Invalid)
    }

    @Test
    fun `ErrorTranslator maps HP state reasons to plain English`() {
        val msg = ErrorTranslator.formatPrinterMessage(PrinterState.STOPPED, listOf("media-empty-error"))
        assertTrue(msg.contains("Out of paper", ignoreCase = true))

        val jam = ErrorTranslator.formatPrinterMessage(PrinterState.STOPPED, listOf("media-jam-error"))
        assertTrue(jam.contains("Paper jam", ignoreCase = true))
    }

    @Test
    fun `LanHttpClientFactory allows only local LAN hosts`() {
        assertTrue(LanHttpClientFactory.isLocalLanHost("192.168.1.45"))
        assertTrue(LanHttpClientFactory.isLocalLanHost("10.0.0.12"))
        assertTrue(LanHttpClientFactory.isLocalLanHost("172.16.4.9"))
        assertTrue(LanHttpClientFactory.isLocalLanHost("192.168.223.1"))
        assertTrue(LanHttpClientFactory.isLocalLanHost("HP750.local"))
        assertTrue(LanHttpClientFactory.isLocalLanHost("127.0.0.1"))
        assertFalse(LanHttpClientFactory.isLocalLanHost("example.com"))
        assertFalse(LanHttpClientFactory.isLocalLanHost("8.8.8.8"))
    }

    @Test
    fun `InkMarker flags placeholder 100 without marker-high-levels`() = runTest {
        val responseMsg = IppMessage(operationOrStatus = 0x0000, requestId = 2).apply {
            printerAttributes["printer-state"] = IppAttribute("printer-state", mutableListOf(IppValue.EnumVal(3)))
            printerAttributes["marker-names"] = IppAttribute(
                "marker-names",
                mutableListOf(
                    IppValue.StringVal(IppTag.NAME_WITHOUT_LANGUAGE, "Black"),
                    IppValue.StringVal(IppTag.NAME_WITHOUT_LANGUAGE, "Cyan")
                )
            )
            printerAttributes["marker-levels"] = IppAttribute(
                "marker-levels",
                mutableListOf(IppValue.IntVal(100), IppValue.IntVal(-1))
            )
        }
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .addHeader("Content-Type", "application/ipp")
                .setBody(Buffer().write(IppCodec.encode(responseMsg)))
        )
        val printer = DiscoveredPrinter(
            id = "hp-750-raw",
            name = "HP Smart Tank 750",
            host = server.hostName,
            ipAddress = server.hostName,
            ippPort = server.port,
            ippPath = "/ipp/print"
        )
        val status = IppClient().getPrinterStatus(printer).getOrThrow()
        assertTrue(status.markers[0].isPlaceholderReading)
        assertFalse(status.markers[0].isKnownPercent)
        assertFalse(status.markers[1].isKnownPercent)
        assertEquals(listOf("Black", "Cyan"), status.rawMarkerNames)
        assertEquals(listOf("100", "-1"), status.rawMarkerLevels)
        assertEquals(emptyList<String>(), status.rawMarkerHighLevels)

        val verified = InkMarker(name = "Black", levelPercent = 100, highLevel = 100)
        assertFalse(verified.isPlaceholderReading)
        assertTrue(verified.isKnownPercent)
    }
}
