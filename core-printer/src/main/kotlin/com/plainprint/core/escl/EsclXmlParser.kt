package com.plainprint.core.escl

import com.plainprint.core.model.*
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Namespace-agnostic eSCL / AirScan XML parser and ScanSettings request builder.
 * Uses only standard javax.xml APIs so it works identically on Android and JVM.
 */
object EsclXmlParser {

    fun parseCapabilities(xml: String): ScannerCapabilities {
        val doc = parseXml(xml)
        val root = doc.documentElement
        val version = firstText(root, "Version") ?: "2.0"
        val makeAndModel = firstText(root, "MakeAndModel")

        val platen = firstChild(root, "Platen")
            ?.let { firstChild(it, "PlatenInputCaps") }
            ?.let { parseInputCaps(it) }

        val adf = firstChild(root, "Adf")
        val adfSimplex = adf?.let { firstChild(it, "AdfSimplexInputCaps") }
            ?.let { parseInputCaps(it) }
        val adfDuplex = adf?.let { firstChild(it, "AdfDuplexInputCaps") } != null

        return ScannerCapabilities(
            version = version,
            makeAndModel = makeAndModel,
            platen = platen,
            adfSimplex = adfSimplex,
            adfDuplex = adfDuplex
        )
    }

    fun parseStatus(xml: String): ScannerStatus {
        val doc = parseXml(xml)
        val root = doc.documentElement
        val rawState = firstText(root, "State")?.lowercase()
        val state = when (rawState) {
            "idle" -> ScannerState.IDLE
            "processing" -> ScannerState.PROCESSING
            "testing" -> ScannerState.TESTING
            "stopped" -> ScannerState.STOPPED
            else -> ScannerState.UNKNOWN
        }
        val adfState = firstText(root, "AdfState")
        return ScannerStatus(state = state, adfState = adfState)
    }

    fun buildScanSettingsXml(options: ScanJobOptions, version: String = "2.0"): String {
        return """
            <?xml version="1.0" encoding="UTF-8"?>
            <scan:ScanSettings xmlns:scan="http://schemas.hp.com/imaging/escl/2011/05/03" xmlns:pwg="http://www.pwg.org/schemas/2010/12/sm">
                <pwg:Version>$version</pwg:Version>
                <pwg:ScanRegions>
                    <pwg:ScanRegion>
                        <pwg:ContentRegionUnits>escl:ThreeHundredthsOfInches</pwg:ContentRegionUnits>
                        <pwg:XOffset>0</pwg:XOffset>
                        <pwg:YOffset>0</pwg:YOffset>
                        <pwg:Width>${options.widthPx300Dpi}</pwg:Width>
                        <pwg:Height>${options.heightPx300Dpi}</pwg:Height>
                    </pwg:ScanRegion>
                </pwg:ScanRegions>
                <pwg:InputSource>${options.source.esclValue}</pwg:InputSource>
                <scan:ColorMode>${options.colorMode.esclValue}</scan:ColorMode>
                <scan:XResolution>${options.resolutionDpi}</scan:XResolution>
                <scan:YResolution>${options.resolutionDpi}</scan:YResolution>
                <pwg:DocumentFormat>${options.format.mimeType}</pwg:DocumentFormat>
            </scan:ScanSettings>
        """.trimIndent()
    }

    private fun parseInputCaps(caps: Element): ScanSourceCapabilities {
        val maxWidth = firstText(caps, "MaxWidth")?.toIntOrNull() ?: 2550
        val maxHeight = firstText(caps, "MaxHeight")?.toIntOrNull() ?: 3508
        val maxOptX = firstText(caps, "MaxOpticalXResolution")?.toIntOrNull() ?: 600
        val maxOptY = firstText(caps, "MaxOpticalYResolution")?.toIntOrNull() ?: 600

        val resolutions = allTexts(caps, "XResolution")
            .mapNotNull { it.toIntOrNull() }
            .distinct()
            .sorted()
            .ifEmpty { listOf(150, 200, 300, 600) }

        val colorModes = allTexts(caps, "ColorMode")
            .mapNotNull { raw ->
                ScanColorMode.entries.firstOrNull { it.esclValue.equals(raw, ignoreCase = true) }
            }
            .distinct()
            .ifEmpty { listOf(ScanColorMode.COLOR, ScanColorMode.GRAYSCALE) }

        val formats = allTexts(caps, "DocumentFormat")
            .distinct()
            .ifEmpty { listOf("image/jpeg", "application/pdf") }

        return ScanSourceCapabilities(
            supportedResolutionsDpi = resolutions,
            supportedColorModes = colorModes,
            supportedFormats = formats,
            maxWidthPx300Dpi = maxWidth,
            maxHeightPx300Dpi = maxHeight,
            maxOpticalXRes = maxOptX,
            maxOpticalYRes = maxOptY
        )
    }

    private fun parseXml(xml: String): Document {
        // Reject DOCTYPE / ENTITY declarations explicitly so security holds even on
        // Android DOM implementations that do not support Xerces disallow-doctype-decl.
        val lower = xml.lowercase()
        if (lower.contains("<!doctype") || lower.contains("<!entity")) {
            throw IllegalArgumentException("Scanner XML contains disallowed DTD or entity declaration.")
        }
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            runCatching { isXIncludeAware = false }
            runCatching { isExpandEntityReferences = false }
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            runCatching { setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
        }
        val builder = factory.newDocumentBuilder().apply {
            setEntityResolver { _, _ -> org.xml.sax.InputSource(java.io.StringReader("")) }
        }
        return builder.parse(ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)))
    }

    private fun localNameOf(node: Node): String =
        node.localName ?: node.nodeName.substringAfter(":")

    private fun firstChild(parent: Element, localName: String): Element? {
        val children = parent.childNodes
        for (i in 0 until children.length) {
            val n = children.item(i)
            if (n is Element && localNameOf(n).equals(localName, ignoreCase = true)) {
                return n
            }
        }
        return null
    }

    private fun firstText(parent: Element, localName: String): String? {
        val list = parent.getElementsByTagNameNS("*", localName)
        if (list.length > 0) {
            return list.item(0).textContent?.trim()?.takeIf { it.isNotEmpty() }
        }
        val fallback = parent.getElementsByTagName(localName)
        if (fallback.length > 0) {
            return fallback.item(0).textContent?.trim()?.takeIf { it.isNotEmpty() }
        }
        return null
    }

    private fun allTexts(parent: Element, localName: String): List<String> {
        val list = parent.getElementsByTagNameNS("*", localName)
        val result = mutableListOf<String>()
        for (i in 0 until list.length) {
            list.item(i).textContent?.trim()?.takeIf { it.isNotEmpty() }?.let(result::add)
        }
        return result
    }
}
