package com.plainprint.core

import com.plainprint.core.escl.EsclClient
import com.plainprint.core.escl.EsclXmlParser
import com.plainprint.core.model.*
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Before
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class EsclClientTest {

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

    private val sampleCapsXml = """
        <?xml version="1.0" encoding="UTF-8"?>
        <scan:ScannerCapabilities xmlns:scan="http://schemas.hp.com/imaging/escl/2011/05/03" xmlns:pwg="http://www.pwg.org/schemas/2010/12/sm">
            <pwg:Version>2.63</pwg:Version>
            <pwg:MakeAndModel>HP Smart Tank 750 series</pwg:MakeAndModel>
            <scan:Platen>
                <scan:PlatenInputCaps>
                    <scan:MaxWidth>2550</scan:MaxWidth>
                    <scan:MaxHeight>3508</scan:MaxHeight>
                    <scan:SettingProfiles>
                        <scan:SettingProfile>
                            <scan:ColorModes>
                                <scan:ColorMode>RGB24</scan:ColorMode>
                                <scan:ColorMode>Grayscale8</scan:ColorMode>
                            </scan:ColorModes>
                            <scan:DocumentFormats>
                                <pwg:DocumentFormat>image/jpeg</pwg:DocumentFormat>
                                <pwg:DocumentFormat>application/pdf</pwg:DocumentFormat>
                            </scan:DocumentFormats>
                            <scan:SupportedResolutions>
                                <scan:DiscreteResolutions>
                                    <scan:DiscreteResolution><scan:XResolution>150</scan:XResolution><scan:YResolution>150</scan:YResolution></scan:DiscreteResolution>
                                    <scan:DiscreteResolution><scan:XResolution>300</scan:XResolution><scan:YResolution>300</scan:YResolution></scan:DiscreteResolution>
                                    <scan:DiscreteResolution><scan:XResolution>600</scan:XResolution><scan:YResolution>600</scan:YResolution></scan:DiscreteResolution>
                                </scan:DiscreteResolutions>
                            </scan:SupportedResolutions>
                        </scan:SettingProfile>
                    </scan:SettingProfiles>
                    <scan:MaxOpticalXResolution>1200</scan:MaxOpticalXResolution>
                    <scan:MaxOpticalYResolution>1200</scan:MaxOpticalYResolution>
                </scan:PlatenInputCaps>
            </scan:Platen>
            <scan:Adf>
                <scan:AdfSimplexInputCaps>
                    <scan:MaxWidth>2550</scan:MaxWidth>
                    <scan:MaxHeight>4200</scan:MaxHeight>
                    <scan:SettingProfiles>
                        <scan:SettingProfile>
                            <scan:ColorModes>
                                <scan:ColorMode>RGB24</scan:ColorMode>
                                <scan:ColorMode>Grayscale8</scan:ColorMode>
                            </scan:ColorModes>
                            <scan:SupportedResolutions>
                                <scan:DiscreteResolutions>
                                    <scan:DiscreteResolution><scan:XResolution>200</scan:XResolution><scan:YResolution>200</scan:YResolution></scan:DiscreteResolution>
                                    <scan:DiscreteResolution><scan:XResolution>300</scan:XResolution><scan:YResolution>300</scan:YResolution></scan:DiscreteResolution>
                                </scan:DiscreteResolutions>
                            </scan:SupportedResolutions>
                        </scan:SettingProfile>
                    </scan:SettingProfiles>
                </scan:AdfSimplexInputCaps>
            </scan:Adf>
        </scan:ScannerCapabilities>
    """.trimIndent()

    @Test
    fun `EsclXmlParser parses Platen and ADF capabilities`() {
        val caps = EsclXmlParser.parseCapabilities(sampleCapsXml)
        assertEquals("2.63", caps.version)
        assertEquals("HP Smart Tank 750 series", caps.makeAndModel)
        assertNotNull(caps.platen)
        assertNotNull(caps.adfSimplex)
        assertEquals(listOf(150, 300, 600), caps.availableResolutions(ScanSource.PLATEN))
        assertEquals(listOf(200, 300), caps.availableResolutions(ScanSource.ADF))
        assertEquals(listOf(ScanColorMode.COLOR, ScanColorMode.GRAYSCALE), caps.availableColorModes(ScanSource.PLATEN))
    }

    @Test
    fun `EsclXmlParser builds valid ScanSettings XML`() {
        val xml = EsclXmlParser.buildScanSettingsXml(
            ScanJobOptions(
                source = ScanSource.ADF,
                colorMode = ScanColorMode.GRAYSCALE,
                resolutionDpi = 200,
                format = ScanOutputFormat.JPEG
            ),
            version = "2.63"
        )
        assertTrue(xml.contains("<pwg:InputSource>Feeder</pwg:InputSource>"))
        assertTrue(xml.contains("<scan:ColorMode>Grayscale8</scan:ColorMode>"))
        assertTrue(xml.contains("<scan:XResolution>200</scan:XResolution>"))
        assertTrue(xml.contains("<pwg:DocumentFormat>image/jpeg</pwg:DocumentFormat>"))
    }

    @Test
    fun `EsclClient scans multiple ADF pages until 404`() = runTest {
        val page1Bytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x01, 0x02)
        val page2Bytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x03, 0x04)

        // 1. POST /eSCL/ScanJobs -> 201 Created with relative Location header
        server.enqueue(
            MockResponse()
                .setResponseCode(201)
                .addHeader("Location", "/eSCL/ScanJobs/abc-123")
        )
        // 2. First page
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .addHeader("Content-Type", "image/jpeg")
                .setBody(Buffer().write(page1Bytes))
        )
        // 3. Second page
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .addHeader("Content-Type", "image/jpeg")
                .setBody(Buffer().write(page2Bytes))
        )
        // 4. End of ADF stack
        server.enqueue(MockResponse().setResponseCode(404))

        val baseUrl = server.url("/eSCL").toString()
        val events = EsclClient().scan(
            esclBaseUrl = baseUrl,
            options = ScanJobOptions(source = ScanSource.ADF)
        ).toList()

        assertTrue(events[0] is ScanEvent.Started)
        assertEquals(2, events.filterIsInstance<ScanEvent.PageReceived>().size)
        val done = events.last() as ScanEvent.Completed
        assertEquals(2, done.totalPages)
    }

    @Test
    fun `EsclXmlParser rejects DOCTYPE and ENTITY declarations`() {
        val doctypeXml = """
            <?xml version="1.0"?>
            <!DOCTYPE foo [<!ENTITY xxe SYSTEM "file:///etc/passwd">]>
            <scan:ScannerCapabilities xmlns:scan="http://schemas.hp.com/imaging/escl/2011/05/03">
                <pwg:Version xmlns:pwg="http://www.pwg.org/schemas/2010/12/sm">&xxe;</pwg:Version>
            </scan:ScannerCapabilities>
        """.trimIndent()
        val failed = runCatching { EsclXmlParser.parseCapabilities(doctypeXml) }
        assertTrue(failed.isFailure)
        assertTrue(failed.exceptionOrNull() is IllegalArgumentException)
    }

    @Test
    fun `EsclClient rejects cross-host Location header without logging full URL`() = runTest {
        val logs = mutableListOf<String>()
        val client = EsclClient(securityLog = { logs.add(it) })
        val badHost = "http://evil.example.com:8080/eSCL/ScanJobs/secret-id-123"
        server.enqueue(
            MockResponse()
                .setResponseCode(201)
                .addHeader("Location", badHost)
        )
        val baseUrl = server.url("/eSCL").toString()
        val res = client.startScanJob(baseUrl, ScanJobOptions(source = ScanSource.PLATEN))
        assertTrue(res.isFailure)
        assertEquals(1, logs.size)
        assertTrue(logs.first().contains("host mismatch"))
        assertTrue(!logs.first().contains("secret-id-123"))
        assertTrue(!logs.first().contains("evil.example.com"))
    }

    @Test
    fun `EsclClient allows absolute Location header matching connected host`() {
        val client = EsclClient()
        val resolved = client.resolveJobUri(
            "http://192.168.1.50:8080/eSCL",
            "https://192.168.1.50/eSCL/ScanJobs/job-42"
        )
        assertEquals("https://192.168.1.50/eSCL/ScanJobs/job-42", resolved)
    }
}
