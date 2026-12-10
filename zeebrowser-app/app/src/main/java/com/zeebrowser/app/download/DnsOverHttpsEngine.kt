package com.zeebrowser.app.download

import com.zeebrowser.app.data.DnsProvider
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.InetAddress
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

class DoHDns(
    private val providerLookup: () -> DnsProvider
) : Dns {

    private val cache = ConcurrentHashMap<String, Pair<Long, List<InetAddress>>>()
    private val dohClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .build()

    override fun lookup(hostname: String): List<InetAddress> {
        return lookupWithProvider(hostname, null)
    }

    fun lookupWithProvider(hostname: String, overrideProvider: DnsProvider? = null): List<InetAddress> {
        val provider = overrideProvider ?: providerLookup()
        if (provider == DnsProvider.SYSTEM || provider.dohEndpoint.isBlank()) {
            return Dns.SYSTEM.lookup(hostname)
        }

        val cacheKey = "${provider.name}:$hostname"
        val now = System.currentTimeMillis()
        val cached = cache[cacheKey]
        if (cached != null && now - cached.first < 300_000L && cached.second.isNotEmpty()) {
            return cached.second
        }

        val endpoints = listOf(
            provider.dohEndpoint,
            "https://1.1.1.1/dns-query",
            "https://1.0.0.1/dns-query",
            "https://8.8.8.8/resolve"
        ).distinct()

        val encoded = runCatching { URLEncoder.encode(hostname, "UTF-8") }.getOrDefault(hostname)
        for (endpoint in endpoints) {
            val resolved = queryDohEndpoint(endpoint, encoded)
            if (resolved.isNotEmpty()) {
                cache[cacheKey] = now to resolved
                return resolved
            }
        }
        return Dns.SYSTEM.lookup(hostname)
    }

    private fun queryDohEndpoint(endpoint: String, encodedHostname: String): List<InetAddress> {
        return runCatching {
            val req = Request.Builder()
                .url("$endpoint?name=$encodedHostname&type=A")
                .header("Accept", "application/dns-json")
                .get()
                .build()
            dohClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching emptyList()
                val body = resp.body?.string() ?: return@runCatching emptyList()
                parseDnsJsonIps(body).mapNotNull { ip ->
                    runCatching { InetAddress.getByName(ip) }.getOrNull()
                }
            }
        }.getOrDefault(emptyList())
    }

    companion object {
        fun parseDnsJsonIps(body: String): List<String> {
            val answers = runCatching { JSONObject(body).optJSONArray("Answer") }.getOrNull()
                ?: return emptyList()
            val ipv4 = mutableListOf<String>()
            val ipv6 = mutableListOf<String>()
            for (i in 0 until answers.length()) {
                val obj = answers.optJSONObject(i) ?: continue
                val type = obj.optInt("type")
                val data = obj.optString("data").trim()
                if (data.isBlank()) continue
                when (type) {
                    1 -> ipv4 += data
                    28 -> ipv6 += data
                }
            }
            return if (ipv4.isNotEmpty()) ipv4 else ipv6
        }
    }
}
