package com.zeebrowser.app.browser

import java.util.Locale

object AdultSiteDetector {

    private val ADULT_DOMAINS = setOf(
        "pornhub.com",
        "xvideos.com",
        "xnxx.com",
        "xhamster.com",
        "redtube.com",
        "youporn.com",
        "spankbang.com",
        "eporner.com",
        "tube8.com",
        "beeg.com",
        "redgifs.com",
        "txxx.com",
        "hclips.com",
        "tnaflix.com",
        "motherless.com",
        "onlyfans.com",
        "chaturbate.com",
        "stripchat.com",
        "bongacams.com",
        "rule34.xxx",
        "hanime.tv",
        "nhentai.net"
    )

    fun isAdultHost(url: String?): Boolean {
        val host = UrlUtils.extractHost(url) ?: return false
        return ADULT_DOMAINS.any { host == it || host.endsWith(".$it") }
    }

    fun isAdultMetaHtml(rating: String?): Boolean {
        if (rating.isNullOrBlank()) return false
        val lower = rating.lowercase(Locale.ROOT)
        return lower.contains("adult") ||
            lower.contains("rta-5042-1996") ||
            lower.contains("mature")
    }
}
