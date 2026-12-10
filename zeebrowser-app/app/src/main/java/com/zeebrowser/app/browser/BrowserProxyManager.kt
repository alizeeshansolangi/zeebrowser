package com.zeebrowser.app.browser

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewFeature
import java.net.InetSocketAddress
import java.net.Socket

object BrowserProxyManager {

    const val ORBOT_PACKAGE = "org.torproject.android"
    private val mainHandler: Handler by lazy { Handler(Looper.getMainLooper()) }

    fun isProxyOverrideSupported(): Boolean {
        return runCatching {
            WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)
        }.getOrDefault(false)
    }

    fun parseHostPort(raw: String): Pair<String, Int>? {
        val cleaned = raw.trim()
            .removePrefix("http://")
            .removePrefix("https://")
            .removePrefix("socks5://")
            .removePrefix("socks4://")
            .trimEnd('/')
        val idx = cleaned.lastIndexOf(':')
        if (idx <= 0 || idx == cleaned.length - 1) return null
        val host = cleaned.substring(0, idx).trim()
        val port = cleaned.substring(idx + 1).trim().toIntOrNull() ?: return null
        if (host.isBlank() || port !in 1..65535) return null
        return host to port
    }

    fun isProxyReachable(hostPort: String, timeoutMs: Int = 750): Boolean {
        val (host, port) = parseHostPort(hostPort) ?: return false
        return runCatching {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(host, port), timeoutMs)
            }
            true
        }.getOrDefault(false)
    }

    fun applyProxy(
        hostPort: String,
        bypassCsv: String,
        onDone: (Boolean) -> Unit
    ) {
        val clean = hostPort.trim()
        if (clean.isEmpty() || !isProxyOverrideSupported()) {
            mainHandler.post { onDone(false) }
            return
        }
        runCatching {
            val builder = ProxyConfig.Builder().addProxyRule(clean)
            bypassCsv.split(',')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .forEach { builder.addBypassRule(it) }
            ProxyController.getInstance().setProxyOverride(
                builder.build(),
                { it.run() },
                { mainHandler.post { onDone(true) } }
            )
        }.onFailure {
            mainHandler.post { onDone(false) }
        }
    }

    fun clearProxy(onDone: () -> Unit = {}) {
        if (!isProxyOverrideSupported()) {
            mainHandler.post(onDone)
            return
        }
        runCatching {
            ProxyController.getInstance().clearProxyOverride(
                { it.run() },
                { mainHandler.post(onDone) }
            )
        }.onFailure {
            mainHandler.post(onDone)
        }
    }

    fun isOrbotInstalled(context: Context): Boolean {
        return runCatching {
            context.packageManager.getLaunchIntentForPackage(ORBOT_PACKAGE) != null
        }.getOrDefault(false)
    }

    fun launchOrbot(context: Context): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(ORBOT_PACKAGE) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }
}
