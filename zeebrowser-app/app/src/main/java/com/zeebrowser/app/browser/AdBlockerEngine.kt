package com.zeebrowser.app.browser

import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream
import java.util.Locale

object AdBlockerEngine {

    private val BLOCKED_HOSTS = hashSetOf(
        // Google / DoubleClick ads & analytics
        "doubleclick.net",
        "adservice.google.com",
        "pagead2.googlesyndication.com",
        "tpc.googlesyndication.com",
        "googleadservices.com",
        "afs.googlesyndication.com",
        "partner.googleadservices.com",
        "google-analytics.com",
        "ssl.google-analytics.com",
        "www.google-analytics.com",
        "analytics.google.com",
        "googletagmanager.com",
        "www.googletagmanager.com",
        "imasdk.googleapis.com",
        // Major ad networks & exchanges
        "adnxs.com",
        "ib.adnxs.com",
        "adsrvr.org",
        "rubiconproject.com",
        "pubmatic.com",
        "openx.net",
        "casalemedia.com",
        "criteo.com",
        "criteo.net",
        "outbrain.com",
        "taboola.com",
        "revcontent.com",
        "mgid.com",
        "adroll.com",
        "media.net",
        "bidswitch.net",
        "sharethrough.com",
        "triplelift.com",
        "indexww.com",
        "smartadserver.com",
        "contextweb.com",
        "sovrn.com",
        "lijit.com",
        "quantserve.com",
        "scorecardresearch.com",
        "chartbeat.com",
        "hotjar.com",
        "mixpanel.com",
        "segment.io",
        "segment.com",
        "amplitude.com",
        "fullstory.com",
        "clarity.ms",
        // Mobile & video ad SDKs
        "applovin.com",
        "adcolony.com",
        "unityads.unity3d.com",
        "vungle.com",
        "chartboost.com",
        "inmobi.com",
        "mopub.com",
        "tapjoy.com",
        "ironsrc.com",
        "supersonicads.com",
        "smaato.net",
        "fyber.com",
        // Pop-unders, redirects, adult ad networks & aggressive scam/malvertising
        "popads.net",
        "popcash.net",
        "propellerads.com",
        "propellerclick.com",
        "adsterra.com",
        "adsterratools.com",
        "exoclick.com",
        "exosrv.com",
        "juicyads.com",
        "trafficjunky.net",
        "trafficfactory.biz",
        "hilltopads.net",
        "clickadu.com",
        "onclickads.net",
        "onclickalgo.com",
        "monetag.com",
        "evadav.com",
        "richpush.co",
        "ad-maven.com",
        "admaven.com",
        "adcash.com",
        "acscdn.com",
        "zeroredirect.com",
        "tsyndicate.com",
        "realsrv.com",
        "adtng.com",
        "betterbanners.org",
        "adsafeprotected.com",
        "moatads.com",
        "doubleverify.com",
        "ero-advertising.com",
        "plugrush.com",
        "trafficstars.com",
        "traffichunt.com",
        "bidvertiser.com",
        "adf.ly",
        "shorte.st",
        "ouo.io",
        "clk.sh",
        "pushame.com",
        "notix.io",
        "onclkds.com",
        "toponclick.com",
        "poperblocker.com",
        "adskeeper.co.uk",
        "adspyglass.com",
        "a-ads.com",
        "coinzilla.com",
        "bitmedia.io",
        // Social tracking pixels
        "connect.facebook.net",
        "pixel.facebook.com",
        "ads-twitter.com",
        "analytics.twitter.com",
        "ads.linkedin.com",
        "analytics.tiktok.com",
        "ads.tiktok.com",
        "ads.pinterest.com",
        "tr.snapchat.com",
        "sc-static.net",
        // Amazon / Yahoo / Bing ads
        "amazon-adsystem.com",
        "aax.amazon-adsystem.com",
        "ads.yahoo.com",
        "gemini.yahoo.com",
        "bat.bing.com",
        "ads.msn.com",
        // Telemetry & crash beacons
        "bugsnag.com",
        "sentry.io",
        "newrelic.com",
        "nr-data.net",
        "demdex.net",
        "omtrdc.net",
        "bluekai.com",
        "krxd.net",
        "rlcdn.com",
        "tapad.com",
        "branch.io",
        "app.link",
        "adjust.com",
        "appsflyer.com"
    )

    @Volatile
    private var customBlockedDomains: Set<String> = emptySet()

    private val SAFE_MEDIA_CDN_HINTS = listOf(
        "googlevideo.com",
        "ytimg.com",
        "cdninstagram.com",
        "fbcdn.net",
        "twimg.com",
        "tiktokcdn.com",
        "akamaized.net",
        "cloudfront.net",
        "cloudflare.com",
        "redgifs.com",
        "gfycat.com",
        "i.imgur.com",
        "imgur.com",
        "redd.it",
        "redditstatic.com",
        "redditmedia.com",
        "streamable.com",
        "vimeocdn.com",
        "v.redd.it",
        "packaged-media.redd.it",
        "preview.redd.it"
    )

    private val AD_PATH_HINTS = listOf(
        "/pagead/",
        "/adserver/",
        "/ad_banner",
        "/popunder",
        "/vast.xml",
        "/vpaid",
        "/prebid"
    )

    private val STRICT_EXTRA_PATHS = listOf(
        "/ads/",
        "/ad-banner",
        "/tracking/",
        "/telemetry",
        "/beacon",
        "/analytics.",
        "/doubleclick"
    )

    fun setCustomDomains(domains: Set<String>) {
        customBlockedDomains = domains.toSet()
    }

    fun customDomainCount(): Int = customBlockedDomains.size

    fun parseBlocklistText(rawText: String): Set<String> {
        val out = hashSetOf<String>()
        val domainRegex = Regex("^[a-z0-9][a-z0-9.-]*\\.[a-z]{2,}$")
        for (lineRaw in rawText.lineSequence()) {
            val line = lineRaw.trim()
            if (line.isEmpty() || line.startsWith("#") || line.startsWith("!")) continue

            val candidate = when {
                line.startsWith("||") -> {
                    line.removePrefix("||")
                        .substringBefore('^')
                        .substringBefore('/')
                        .substringBefore('$')
                        .trim()
                }
                line.startsWith("0.0.0.0 ") || line.startsWith("127.0.0.1 ") -> {
                    line.substringAfter(' ').substringBefore('#').trim()
                }
                else -> line.substringBefore('#').trim()
            }.lowercase(Locale.ROOT).removePrefix("www.")

            if (candidate != "localhost" && domainRegex.matches(candidate)) {
                out += candidate
            }
            if (out.size >= 25_000) break
        }
        return out
    }

    fun isKnownAdOrRedirectHost(url: String): Boolean {
        val host = UrlUtils.extractHost(url) ?: return false
        var current: String? = host
        while (current != null && current.contains('.')) {
            if (BLOCKED_HOSTS.contains(current) || customBlockedDomains.contains(current)) return true
            val dot = current.indexOf('.')
            current = if (dot >= 0 && dot + 1 < current.length) current.substring(dot + 1) else null
        }
        return false
    }

    fun shouldBlock(url: String, pageHost: String? = null, strict: Boolean = false): Boolean {
        val lower = url.lowercase(Locale.ROOT)
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) return false

        val host = UrlUtils.extractHost(lower) ?: return false

        val normalizedPageHost = pageHost?.lowercase(Locale.ROOT)?.removePrefix("www.")
        if (normalizedPageHost != null && host == normalizedPageHost) {
            return false
        }
        if (SAFE_MEDIA_CDN_HINTS.any { host == it || host.endsWith(".$it") }) {
            return false
        }

        if (isKnownAdOrRedirectHost(lower)) return true

        if (normalizedPageHost != null && !host.endsWith(".$normalizedPageHost")) {
            if (AD_PATH_HINTS.any { lower.contains(it) }) {
                return true
            }
            if (strict && STRICT_EXTRA_PATHS.any { lower.contains(it) }) {
                return true
            }
        }
        return false
    }

    fun emptyResponse(): WebResourceResponse {
        return WebResourceResponse(
            "text/plain",
            "utf-8",
            200,
            "OK",
            mapOf("Cache-Control" to "no-store"),
            ByteArrayInputStream(ByteArray(0))
        )
    }
}
