package com.plainprint.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.plainprint.core.model.DiscoveredPrinter
import com.plainprint.core.model.NormPoint
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.plainPrintDataStore: DataStore<Preferences> by preferencesDataStore(name = "plainprint_prefs")

enum class RecentItemType {
    PRINT,
    SCAN
}

data class RecentActivityItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val type: RecentItemType,
    val timestampMs: Long,
    val localUri: String? = null
)

class PrinterStore(private val context: Context) {

    private object Keys {
        val SAVED_PRINTERS = stringPreferencesKey("saved_printers_json")
        val ACTIVE_PRINTER_ID = stringPreferencesKey("active_printer_id")
        val RECENT_ITEMS = stringPreferencesKey("recent_items_json")
        val SAVED_SIGNATURE = stringPreferencesKey("saved_signature_json")
        val APPROVED_CERTS = stringPreferencesKey("approved_cert_fingerprints_json")
    }

    val savedPrinters: Flow<List<DiscoveredPrinter>> = context.plainPrintDataStore.data.map { prefs ->
        decodePrinters(prefs[Keys.SAVED_PRINTERS].orEmpty())
    }

    val activePrinterId: Flow<String?> = context.plainPrintDataStore.data.map { prefs ->
        prefs[Keys.ACTIVE_PRINTER_ID]
    }

    val recentItems: Flow<List<RecentActivityItem>> = context.plainPrintDataStore.data.map { prefs ->
        decodeRecentItems(prefs[Keys.RECENT_ITEMS].orEmpty())
    }

    val savedSignature: Flow<List<List<NormPoint>>> = context.plainPrintDataStore.data.map { prefs ->
        decodeSignature(prefs[Keys.SAVED_SIGNATURE].orEmpty())
    }

    val approvedCertFingerprints: Flow<Map<String, String>> = context.plainPrintDataStore.data.map { prefs ->
        decodeCertMap(prefs[Keys.APPROVED_CERTS].orEmpty())
    }

    suspend fun approveCertFingerprint(printerId: String, sha256Fingerprint: String) {
        context.plainPrintDataStore.edit { prefs ->
            val current = decodeCertMap(prefs[Keys.APPROVED_CERTS].orEmpty()).toMutableMap()
            current[printerId] = sha256Fingerprint.trim().uppercase()
            prefs[Keys.APPROVED_CERTS] = encodeCertMap(current)
        }
    }

    suspend fun clearCertFingerprint(printerId: String) {
        context.plainPrintDataStore.edit { prefs ->
            val current = decodeCertMap(prefs[Keys.APPROVED_CERTS].orEmpty()).toMutableMap()
            current.remove(printerId)
            prefs[Keys.APPROVED_CERTS] = encodeCertMap(current)
        }
    }

    suspend fun savePrinter(printer: DiscoveredPrinter, setAsActive: Boolean = true) {
        context.plainPrintDataStore.edit { prefs ->
            val current = decodePrinters(prefs[Keys.SAVED_PRINTERS].orEmpty()).toMutableList()
            val idx = current.indexOfFirst { it.id == printer.id || it.ipAddress == printer.ipAddress }
            if (idx >= 0) {
                current[idx] = printer
            } else {
                current.add(0, printer)
            }
            prefs[Keys.SAVED_PRINTERS] = encodePrinters(current)
            if (setAsActive) {
                prefs[Keys.ACTIVE_PRINTER_ID] = printer.id
            }
        }
    }

    suspend fun setActivePrinter(printerId: String) {
        context.plainPrintDataStore.edit { prefs ->
            prefs[Keys.ACTIVE_PRINTER_ID] = printerId
        }
    }

    suspend fun removePrinter(printerId: String) {
        context.plainPrintDataStore.edit { prefs ->
            val updated = decodePrinters(prefs[Keys.SAVED_PRINTERS].orEmpty())
                .filterNot { it.id == printerId }
            prefs[Keys.SAVED_PRINTERS] = encodePrinters(updated)
            val certs = decodeCertMap(prefs[Keys.APPROVED_CERTS].orEmpty()).toMutableMap()
            certs.remove(printerId)
            prefs[Keys.APPROVED_CERTS] = encodeCertMap(certs)
            if (prefs[Keys.ACTIVE_PRINTER_ID] == printerId) {
                if (updated.isNotEmpty()) {
                    prefs[Keys.ACTIVE_PRINTER_ID] = updated.first().id
                } else {
                    prefs.remove(Keys.ACTIVE_PRINTER_ID)
                }
            }
        }
    }

    suspend fun addRecentItem(item: RecentActivityItem) {
        context.plainPrintDataStore.edit { prefs ->
            val updated = listOf(item) + decodeRecentItems(prefs[Keys.RECENT_ITEMS].orEmpty())
                .filterNot { it.id == item.id }
                .take(19)
            prefs[Keys.RECENT_ITEMS] = encodeRecentItems(updated)
        }
    }

    suspend fun clearRecentItems() {
        context.plainPrintDataStore.edit { prefs ->
            prefs.remove(Keys.RECENT_ITEMS)
        }
    }

    suspend fun saveSignature(strokes: List<List<NormPoint>>) {
        context.plainPrintDataStore.edit { prefs ->
            prefs[Keys.SAVED_SIGNATURE] = encodeSignature(strokes)
        }
    }

    suspend fun clearSignature() {
        context.plainPrintDataStore.edit { prefs ->
            prefs.remove(Keys.SAVED_SIGNATURE)
        }
    }

    private fun encodePrinters(list: List<DiscoveredPrinter>): String {
        val arr = JSONArray()
        list.forEach { p ->
            arr.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("host", p.host)
                    put("ipAddress", p.ipAddress)
                    put("ippPort", p.ippPort)
                    put("ippPath", p.ippPath)
                    put("ippUseTls", p.ippUseTls)
                    put("esclBaseUrl", p.esclBaseUrl ?: JSONObject.NULL)
                    put("model", p.model ?: JSONObject.NULL)
                    put("uuid", p.uuid ?: JSONObject.NULL)
                    put("isManual", p.isManual)
                }
            )
        }
        return arr.toString()
    }

    private fun decodePrinters(raw: String): List<DiscoveredPrinter> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val obj = arr.getJSONObject(i)
                DiscoveredPrinter(
                    id = obj.getString("id"),
                    name = obj.getString("name"),
                    host = obj.getString("host"),
                    ipAddress = obj.getString("ipAddress"),
                    ippPort = obj.optInt("ippPort", 631),
                    ippPath = obj.optString("ippPath", "/ipp/print"),
                    ippUseTls = obj.optBoolean("ippUseTls", false),
                    esclBaseUrl = obj.optString("esclBaseUrl").takeIf { it.isNotBlank() && it != "null" },
                    model = obj.optString("model").takeIf { it.isNotBlank() && it != "null" },
                    uuid = obj.optString("uuid").takeIf { it.isNotBlank() && it != "null" },
                    isManual = obj.optBoolean("isManual", false)
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun encodeRecentItems(list: List<RecentActivityItem>): String {
        val arr = JSONArray()
        list.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("title", item.title)
                    put("subtitle", item.subtitle)
                    put("type", item.type.name)
                    put("timestampMs", item.timestampMs)
                    put("localUri", item.localUri ?: JSONObject.NULL)
                }
            )
        }
        return arr.toString()
    }

    private fun decodeRecentItems(raw: String): List<RecentActivityItem> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val obj = arr.getJSONObject(i)
                RecentActivityItem(
                    id = obj.getString("id"),
                    title = obj.getString("title"),
                    subtitle = obj.optString("subtitle"),
                    type = runCatching { RecentItemType.valueOf(obj.getString("type")) }
                        .getOrDefault(RecentItemType.PRINT),
                    timestampMs = obj.optLong("timestampMs", 0L),
                    localUri = obj.optString("localUri").takeIf { it.isNotBlank() && it != "null" }
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun encodeSignature(strokes: List<List<NormPoint>>): String {
        val arr = JSONArray()
        strokes.forEach { stroke ->
            val sArr = JSONArray()
            stroke.forEach { pt ->
                sArr.put(JSONArray().put(pt.x.toDouble()).put(pt.y.toDouble()))
            }
            arr.put(sArr)
        }
        return arr.toString()
    }

    private fun decodeSignature(raw: String): List<List<NormPoint>> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val sArr = arr.getJSONArray(i)
                (0 until sArr.length()).map { j ->
                    val pt = sArr.getJSONArray(j)
                    NormPoint(pt.getDouble(0).toFloat(), pt.getDouble(1).toFloat())
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun encodeCertMap(map: Map<String, String>): String {
        val obj = JSONObject()
        map.forEach { (k, v) -> obj.put(k, v) }
        return obj.toString()
    }

    private fun decodeCertMap(raw: String): Map<String, String> {
        if (raw.isBlank()) return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            val result = mutableMapOf<String, String>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val value = obj.optString(key)
                if (value.isNotBlank()) result[key] = value
            }
            result
        }.getOrDefault(emptyMap())
    }
}
