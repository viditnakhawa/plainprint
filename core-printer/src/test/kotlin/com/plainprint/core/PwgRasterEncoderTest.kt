package com.plainprint.core

import com.plainprint.core.raster.PwgColorSpace
import com.plainprint.core.raster.PwgPageData
import com.plainprint.core.raster.PwgPageHeader
import com.plainprint.core.raster.PwgRasterEncoder
import org.junit.Test
import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PwgRasterEncoderTest {

    @Test
    fun `header has exact RaS2 sync word, 1796 bytes, and valid PWG offsets`() {
        val hdr = PwgPageHeader(
            widthPx = 800,
            heightPx = 1200,
            resolutionDpi = 300,
            pageSizePtsW = 595,
            pageSizePtsH = 842,
            colorSpace = PwgColorSpace.SRGB,
            totalPageCount = 3,
            duplex = true,
            tumble = true,
            mediaSizeName = "iso_a4_210x297mm",
            printQuality = 4
        )
        val raw = PwgRasterEncoder.buildHeaderBytes(hdr)
        assertEquals(1796, raw.size)

        val buf = ByteBuffer.wrap(raw).order(ByteOrder.BIG_ENDIAN)
        assertEquals("PwgRaster", String(raw, 0, 9, Charsets.US_ASCII))
        assertEquals(1, buf.getInt(272)) // Duplex
        assertEquals(300, buf.getInt(276)) // HWResolution X
        assertEquals(300, buf.getInt(280)) // HWResolution Y
        assertEquals(595, buf.getInt(352)) // PageSize W
        assertEquals(842, buf.getInt(356)) // PageSize H
        assertEquals(1, buf.getInt(368)) // Tumble (short edge)
        assertEquals(800, buf.getInt(372)) // cupsWidth
        assertEquals(1200, buf.getInt(376)) // cupsHeight
        assertEquals(8, buf.getInt(384)) // cupsBitsPerColor
        assertEquals(24, buf.getInt(388)) // cupsBitsPerPixel
        assertEquals(2400, buf.getInt(392)) // cupsBytesPerLine
        assertEquals(0, buf.getInt(396)) // cupsColorOrder (chunky)
        assertEquals(19, buf.getInt(400)) // cupsColorSpace (sRGB)
        assertEquals(3, buf.getInt(420)) // cupsNumColors
        assertEquals(3, buf.getInt(452)) // TotalPageCount
        assertEquals(1, buf.getInt(456)) // CrossFeedTransform
        assertEquals(1, buf.getInt(460)) // FeedTransform
        assertEquals(0x00FFFFFF, buf.getInt(480)) // AlternatePrimary
        assertEquals(4, buf.getInt(484)) // PrintQuality
        assertEquals("iso_a4_210x297mm", String(raw, 1732, 16, Charsets.US_ASCII))
    }

    @Test
    fun `PackBits multi-page encode roundtrips identically for sRGB and sGray`() {
        val w = 8
        val h = 6
        val rgbPixels = ByteArray(w * h * 3)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val idx = (y * w + x) * 3
                if (y >= 4) {
                    // Two identical trailing rows to exercise repeatLineCount
                    rgbPixels[idx] = 0xFF.toByte()
                    rgbPixels[idx + 1] = 0x00
                    rgbPixels[idx + 2] = 0x00
                } else if (x in 1..3) {
                    // Repeated run
                    rgbPixels[idx] = 0xFF.toByte()
                    rgbPixels[idx + 1] = 0xFF.toByte()
                    rgbPixels[idx + 2] = 0x00
                } else {
                    // Literal variation
                    rgbPixels[idx] = (x * 30).toByte()
                    rgbPixels[idx + 1] = (y * 40).toByte()
                    rgbPixels[idx + 2] = ((x + y) * 20).toByte()
                }
            }
        }
        val grayPixels = ByteArray(w * h) { i -> (i * 5).toByte() }

        val encoded = PwgRasterEncoder.encodeDocument(
            listOf(
                PwgPageData(
                    PwgPageHeader(w, h, 150, 595, 842, PwgColorSpace.SRGB),
                    rgbPixels
                ),
                PwgPageData(
                    PwgPageHeader(w, h, 150, 595, 842, PwgColorSpace.SGRAY),
                    grayPixels
                )
            )
        )

        val stream = ByteArrayInputStream(encoded)
        val sync = ByteArray(4)
        assertEquals(4, stream.read(sync))
        assertContentEquals(PwgRasterEncoder.SYNC_WORD, sync)

        val decodedPage1 = decodeNextPage(stream)
        assertEquals(2, ByteBuffer.wrap(decodedPage1.first).order(ByteOrder.BIG_ENDIAN).getInt(452))
        assertContentEquals(rgbPixels, decodedPage1.second)

        val decodedPage2 = decodeNextPage(stream)
        assertEquals(18, ByteBuffer.wrap(decodedPage2.first).order(ByteOrder.BIG_ENDIAN).getInt(400))
        assertContentEquals(grayPixels, decodedPage2.second)
        assertEquals(0, stream.available())
    }

    @Test
    fun `format negotiation respects printer reported formats strictly`() {
        assertNull(PwgRasterEncoder.chooseDocumentFormat(emptyList()))
        assertNull(PwgRasterEncoder.chooseDocumentFormat(listOf("application/vnd.hp-pcl")))
        assertEquals(
            "application/pdf",
            PwgRasterEncoder.chooseDocumentFormat(listOf("image/pwg-raster", "application/pdf"))
        )
        assertEquals(
            "image/pwg-raster",
            PwgRasterEncoder.chooseDocumentFormat(listOf("image/jpeg", "image/pwg-raster"))
        )
        assertEquals(
            "image/jpeg",
            PwgRasterEncoder.chooseDocumentFormat(listOf("image/jpeg"))
        )
        assertEquals(PwgColorSpace.SGRAY, PwgRasterEncoder.chooseColorSpace(true, listOf("sgray_8", "srgb_8")))
        assertEquals(PwgColorSpace.SRGB, PwgRasterEncoder.chooseColorSpace(true, listOf("srgb_8")))
        assertEquals(300, PwgRasterEncoder.chooseRasterDpi(200, listOf(150, 300, 600)))
        assertEquals(600, PwgRasterEncoder.chooseRasterDpi(600, listOf(150, 300, 600)))
    }

    private fun decodeNextPage(stream: ByteArrayInputStream): Pair<ByteArray, ByteArray> {
        val header = ByteArray(1796)
        assertEquals(1796, stream.read(header))
        val buf = ByteBuffer.wrap(header).order(ByteOrder.BIG_ENDIAN)
        val width = buf.getInt(372)
        val height = buf.getInt(376)
        val bpp = buf.getInt(388) / 8
        val lineBytes = width * bpp
        val pixels = ByteArray(height * lineBytes)

        var y = 0
        while (y < height) {
            val repeatLines = (stream.read() and 0xFF) + 1
            val line = ByteArray(lineBytes)
            var x = 0
            while (x < width) {
                val ctrl = stream.read() and 0xFF
                if (ctrl <= 127) {
                    val count = ctrl + 1
                    val px = ByteArray(bpp)
                    assertEquals(bpp, stream.read(px))
                    repeat(count) {
                        System.arraycopy(px, 0, line, x * bpp, bpp)
                        x++
                    }
                } else {
                    val count = 257 - ctrl
                    assertEquals(count * bpp, stream.read(line, x * bpp, count * bpp))
                    x += count
                }
            }
            assertTrue(y + repeatLines <= height)
            repeat(repeatLines) {
                System.arraycopy(line, 0, pixels, y * lineBytes, lineBytes)
                y++
            }
        }
        return header to pixels
    }
}
