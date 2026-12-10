package com.zeebrowser.app.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticLoggerTest {
    @Test
    fun buildExportJsonAggregatesCountsAndMetadata() {
        val events = listOf(
            JSONObject().put("severity", "INFO").put("category", "PAGE_LOADED").put("message", "Loaded"),
            JSONObject().put("severity", "ANOMALY").put("category", "JS_CONSOLE").put("message", "TypeError"),
            JSONObject().put("severity", "ERROR").put("category", "NETWORK").put("message", "Timeout"),
            JSONObject().put("severity", "CRASH").put("category", "UNCAUGHT_CRASH").put("message", "OOM")
        )
        val jsonStr = DiagnosticLogger.buildExportJson(
            events = events,
            appVersionName = "3.3.0",
            appVersionCode = 10,
            deviceInfo = mapOf("model" to "Pixel", "sdkInt" to 34)
        )
        val parsed = JSONObject(jsonStr)
        assertEquals("ZeeBrowser", parsed.getJSONObject("app").getString("name"))
        assertEquals("3.3.0", parsed.getJSONObject("app").getString("versionName"))
        assertEquals(10, parsed.getJSONObject("app").getInt("versionCode"))
        assertEquals("Pixel", parsed.getJSONObject("device").getString("model"))

        val summary = parsed.getJSONObject("summary")
        assertEquals(4, summary.getInt("totalEvents"))
        assertEquals(1, summary.getInt("errors"))
        assertEquals(1, summary.getInt("anomalies"))
        assertEquals(1, summary.getInt("crashes"))
        assertEquals(4, parsed.getJSONArray("events").length())
        assertTrue(parsed.getString("exportedAt").endsWith("Z"))
    }
}
