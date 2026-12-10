package com.zeebrowser.app.browser

import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import com.zeebrowser.app.data.DiagnosticLogger
import com.zeebrowser.app.download.DoHDns
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.net.InetAddress
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

class WebViewDoHInterceptor(
    dnsResolver: DoHDns
) {

    private val dnsBlockedCache = ConcurrentHashMap<String, Pair<Long, Boolean>>()

    private val client: OkHttpClient = OkHttpClient.Builder()
        .dns(dnsResolver)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val noRedirectClient: OkHttpClient = client.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    private fun isSystemDnsBlocked(host: String): Boolean {
        val now = System.currentTimeMillis()
        val cached = dnsBlockedCache[host]
        if (cached != null && now - cached.first < 120_000L) {
            return cached.second
        }
        val blocked = runCatching {
            val addrs = InetAddress.getAllByName(host)
            addrs.isEmpty() || addrs.all { isSinkholeOrPrivateAddress(it) }
        }.getOrDefault(true)
        if (blocked) {
            DiagnosticLogger.log(
                DiagnosticLogger.Severity.ANOMALY,
                "DOH_DNS_BLOCKED",
                "System DNS failed or sinkholed host; routing via DoH",
                mapOf("host" to host)
            )
        }
        dnsBlockedCache[host] = now to blocked
        return blocked
    }

    fun interceptGetRequest(request: WebResourceRequest): WebResourceResponse? {
        if (!request.method.equals("GET", ignoreCase = true)) return null
        val url = request.url?.toString() ?: return null
        if (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)) {
            return null
        }

        val host = UrlUtils.extractHost(url) ?: return null
        if (host == "localhost" || host == "127.0.0.1" || host == "::1") {
            return null
        }
        // Only hijack via OkHttp+DoH when system DNS is actually failing or sinkholed!
        if (!isSystemDnsBlocked(host)) {
            return null
        }

        val reqBuilder = Request.Builder().url(url).get()
        var hasCookieHeader = false
        request.requestHeaders?.forEach { (k, v) ->
            val lower = k.lowercase(Locale.ROOT)
            if (lower !in SKIPPED_REQ_HEADERS) {
                if (lower == "cookie") hasCookieHeader = true
                reqBuilder.header(k, v)
            }
        }
        if (!hasCookieHeader) {
            val cookies = runCatching { CookieManager.getInstance().getCookie(url) }.getOrNull()
            if (!cookies.isNullOrBlank()) {
                reqBuilder.header("Cookie", cookies)
            }
        }

        val activeClient = if (request.isForMainFrame) noRedirectClient else client
        val resp: Response = runCatching { activeClient.newCall(reqBuilder.build()).execute() }.getOrNull()
            ?: return null

        return try {
            val cookieMgr = runCatching { CookieManager.getInstance() }.getOrNull()
            if (cookieMgr != null) {
                resp.headers("Set-Cookie").forEach { setCookie ->
                    runCatching { cookieMgr.setCookie(url, setCookie) }
                }
            }

            if (request.isForMainFrame && resp.isRedirect) {
                val loc = resp.header("Location")
                val resolved = loc?.let { resp.request.url.resolve(it)?.toString() }
                resp.close()
                DiagnosticLogger.log(
                    DiagnosticLogger.Severity.INFO,
                    "DOH_REDIRECT",
                    "Main-frame redirect handed off to WebView",
                    mapOf("from" to url, "to" to (resolved ?: ""))
                )
                return if (resolved != null) buildMainFrameRedirectResponse(resolved) else null
            }

            val code = resp.code
            if (code == 204 || code == 304 || code == 403 || code == 429 || code >= 500 || code !in 200..599) {
                if (code == 403 || code == 429 || code >= 500) {
                    DiagnosticLogger.log(
                        DiagnosticLogger.Severity.ANOMALY,
                        "DOH_HTTP_FALLBACK",
                        "DoH upstream returned HTTP $code; falling back to native WebView",
                        mapOf("url" to url, "code" to code)
                    )
                }
                resp.close()
                return null
            }

            val (mime, charset) = extractMimeAndCharset(resp.header("Content-Type"), url)
            val responseHeaders = LinkedHashMap<String, String>()
            val headers = resp.headers
            for (i in 0 until headers.size) {
                val name = headers.name(i)
                val lower = name.lowercase(Locale.ROOT)
                if (lower in SKIPPED_RESP_HEADERS) continue
                if (lower == "content-length" && code != 206) continue
                responseHeaders[name] = headers.value(i)
            }

            val reason = resp.message.ifBlank { httpReasonPhrase(code) }
            val stream = resp.body?.byteStream() ?: ByteArrayInputStream(ByteArray(0))
            WebResourceResponse(mime, charset, code, reason, responseHeaders, stream)
        } catch (_: Throwable) {
            runCatching { resp.close() }
            null
        }
    }

    private fun buildMainFrameRedirectResponse(targetUrl: String): WebResourceResponse {
        val html = buildMainFrameRedirectHtml(targetUrl)
        return WebResourceResponse(
            "text/html",
            "utf-8",
            200,
            "OK",
            mapOf("Cache-Control" to "no-store"),
            ByteArrayInputStream(html.toByteArray(Charsets.UTF_8))
        )
    }

    companion object {
        private val SKIPPED_REQ_HEADERS = setOf("host", "connection", "accept-encoding", "content-length")
        private val SKIPPED_RESP_HEADERS = setOf("content-encoding", "transfer-encoding", "set-cookie")

        fun buildMainFrameRedirectHtml(targetUrl: String): String {
            val jsQuoted = JSONObject.quote(targetUrl)
            val attrEscaped = targetUrl
                .replace("&", "&amp;")
                .replace("\"", "&quot;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
            return """<!DOCTYPE html><html><head><meta charset="utf-8"><meta http-equiv="refresh" content="0;url=$attrEscaped"><script>location.replace($jsQuoted);</script></head><body></body></html>"""
        }

        fun isSinkholeOrPrivateAddress(addr: InetAddress): Boolean {
            return addr.isAnyLocalAddress ||
                addr.isLoopbackAddress ||
                addr.isLinkLocalAddress ||
                addr.isSiteLocalAddress
        }

        fun sanitizeUserAgent(rawUa: String): String {
            val cleaned = rawUa
                .replace("; wv", "", ignoreCase = true)
                .replace(Regex("""\bVersion/\d+(?:\.\d+)*\s*""", RegexOption.IGNORE_CASE), "")
                .replace(Regex("""\s{2,}"""), " ")
                .trim()
            return if (cleaned.contains("Mobile", ignoreCase = true)) {
                cleaned
            } else {
                "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
            }
        }

        fun extractMimeAndCharset(contentType: String?, url: String): Pair<String, String?> {
            val raw = contentType?.trim().orEmpty()
            var mime = raw.substringBefore(';').trim().lowercase(Locale.ROOT)
            var charset: String? = null
            if (raw.contains("charset=", ignoreCase = true)) {
                charset = raw.substringAfter("charset=", "")
                    .substringBefore(';')
                    .trim()
                    .trim('"', '\'')
                    .ifBlank { null }
            }

            if (mime.isBlank()) {
                val ext = url.substringBefore('#').substringBefore('?').substringAfterLast('.', "").lowercase(Locale.ROOT)
                mime = when (ext) {
                    "html", "htm" -> "text/html"
                    "js", "mjs" -> "application/javascript"
                    "css" -> "text/css"
                    "json" -> "application/json"
                    "xml" -> "application/xml"
                    "svg" -> "image/svg+xml"
                    "png" -> "image/png"
                    "jpg", "jpeg" -> "image/jpeg"
                    "webp" -> "image/webp"
                    "gif" -> "image/gif"
                    "mp4", "m4v" -> "video/mp4"
                    "webm" -> "video/webm"
                    "m3u8" -> "application/vnd.apple.mpegurl"
                    "mpd" -> "application/dash+xml"
                    "mp3" -> "audio/mpeg"
                    else -> "application/octet-stream"
                }
            }

            val isTextLike = mime.startsWith("text/") ||
                mime.contains("json") ||
                mime.contains("javascript") ||
                mime.contains("xml") ||
                mime == "application/vnd.apple.mpegurl"
            val resolvedCharset = when {
                charset != null -> charset
                isTextLike -> "utf-8"
                else -> null
            }
            return mime to resolvedCharset
        }

        fun httpReasonPhrase(code: Int): String = when (code) {
            200 -> "OK"
            201 -> "Created"
            202 -> "Accepted"
            206 -> "Partial Content"
            301 -> "Moved Permanently"
            302 -> "Found"
            307 -> "Temporary Redirect"
            308 -> "Permanent Redirect"
            400 -> "Bad Request"
            401 -> "Unauthorized"
            403 -> "Forbidden"
            404 -> "Not Found"
            416 -> "Range Not Satisfiable"
            429 -> "Too Many Requests"
            500 -> "Internal Server Error"
            502 -> "Bad Gateway"
            503 -> "Service Unavailable"
            else -> "OK"
        }
    }
}
