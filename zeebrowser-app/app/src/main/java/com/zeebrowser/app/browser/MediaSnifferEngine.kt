package com.zeebrowser.app.browser

import com.zeebrowser.app.data.DetectedMedia
import com.zeebrowser.app.data.MediaType
import com.zeebrowser.app.data.MediaVariantOption
import java.net.URI
import java.util.Locale
import kotlin.math.roundToInt

object MediaSnifferEngine {

    private val IGNORED_EXTENSIONS = setOf(
        "jpg", "jpeg", "png", "gif", "webp", "svg", "ico", "bmp", "avif",
        "css", "js", "mjs", "map", "woff", "woff2", "ttf", "otf", "eot",
        "vtt", "srt", "json", "xml", "html", "htm", "php", "asp", "aspx",
        "ts", "m4s"
    )

    private val HLS_EXTENSIONS = setOf("m3u8", "m3u")
    private val DASH_EXTENSIONS = setOf("mpd")
    private val VIDEO_EXTENSIONS = setOf("mp4", "webm", "mkv", "m4v", "mov", "avi", "flv", "3gp")
    private val AUDIO_EXTENSIONS = setOf("mp3", "m4a", "aac", "flac", "ogg", "opus", "wav")
    private val FILE_EXTENSIONS = setOf(
        "zip", "rar", "7z", "tar", "gz", "bz2", "xz",
        "apk", "xapk", "apks", "pdf", "epub", "iso", "dmg", "exe", "msi", "deb", "doc", "docx"
    )

    private val SOCIAL_VIDEO_CDN_HINTS = listOf(
        "cdninstagram.com",
        "fbcdn.net",
        "video.twimg.com",
        "tiktokcdn.com",
        "tiktokv.com",
        "v.redd.it",
        "packaged-media.redd.it"
    )

    private val RESOLUTION_REGEX = Regex(
        """(?:^|[_\-/=])(?:m2-res_|DASH_|res[_-]?)?(2160|1440|1280|1080|720|540|480|360|240|144)p?(?=[_.\-/?&#]|$)""",
        RegexOption.IGNORE_CASE
    )

    private val GENERIC_FILENAME_REGEX = Regex(
        """^(?:m2-res_\d+p?|dash_\d+|master|index|playlist|stream|video|audio|media|playback|download)(?:\.[a-z0-9]{2,5})?$""",
        RegexOption.IGNORE_CASE
    )

    fun extractExtension(url: String): String? {
        val clean = url.substringBefore('#').substringBefore('?').trim()
        val lastSlash = clean.lastIndexOf('/')
        val filePart = if (lastSlash >= 0) clean.substring(lastSlash + 1) else clean
        val dot = filePart.lastIndexOf('.')
        if (dot <= 0 || dot == filePart.length - 1) return null
        return filePart.substring(dot + 1).lowercase(Locale.ROOT)
    }

    fun extractResolutionFromUrl(url: String): String? {
        val match = RESOLUTION_REGEX.find(url)?.groupValues?.getOrNull(1) ?: return null
        return "${match}p"
    }

    fun resolutionScore(label: String?): Int {
        if (label.isNullOrBlank()) return 0
        val num = Regex("""(\d{3,4})""").find(label)?.groupValues?.getOrNull(1)?.toIntOrNull()
        return num ?: 0
    }

    fun formatDuration(seconds: Double): String? {
        if (!seconds.isFinite() || seconds <= 0.5) return null
        val total = seconds.roundToInt()
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return if (h > 0) {
            String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        } else {
            String.format(Locale.US, "%d:%02d", m, s)
        }
    }

    fun isGenericTitle(title: String?): Boolean {
        val t = title?.trim().orEmpty()
        if (t.isEmpty()) return true
        if (GENERIC_FILENAME_REGEX.matches(t)) return true
        if (t.startsWith("http://", true) || t.startsWith("https://", true)) return true
        if (t.equals("Reddit - The heart of the internet", ignoreCase = true)) return true
        return false
    }

    fun computeGroupKey(url: String): String {
        val parsed = runCatching { URI(url.trim()) }.getOrNull() ?: return url
        val host = parsed.host?.lowercase(Locale.ROOT) ?: return url
        val path = parsed.path ?: "/"

        // Reddit packaged-media.redd.it/<assetId>/... or v.redd.it/<assetId>/...
        if (host.endsWith("redd.it")) {
            val segs = path.split('/').filter { it.isNotBlank() }
            if (segs.isNotEmpty()) {
                return "reddit:${segs[0]}"
            }
        }

        // Group same-directory files whose filenames differ only by resolution tag (_480p vs _1080p)
        val normalizedPath = path
            .replace(Regex("""(?:m2-res_|DASH_|res[_-]?)?(2160|1440|1280|1080|720|540|480|360|240|144)p?""", RegexOption.IGNORE_CASE), "{res}")
            .replace(Regex("""/(?:master|index|playlist)\.m3u8$""", RegexOption.IGNORE_CASE), "/{hls}")
        return "$host$normalizedPath"
    }

    fun classifyMediaUrl(
        url: String,
        mimeType: String? = null,
        contentLength: Long = -1L
    ): MediaType? {
        val lowerUrl = url.lowercase(Locale.ROOT)
        if (!lowerUrl.startsWith("http://") && !lowerUrl.startsWith("https://")) {
            return null
        }

        val mime = mimeType?.lowercase(Locale.ROOT)?.substringBefore(';')?.trim()
        val ext = extractExtension(lowerUrl)

        if (mime == "application/vnd.apple.mpegurl" || mime == "application/x-mpegurl" || mime == "audio/mpegurl") {
            return MediaType.VIDEO_HLS
        }
        if (mime == "application/dash+xml") {
            return MediaType.VIDEO_DASH
        }

        if (ext != null && IGNORED_EXTENSIONS.contains(ext)) {
            return null
        }

        if (ext != null) {
            when {
                HLS_EXTENSIONS.contains(ext) -> return MediaType.VIDEO_HLS
                DASH_EXTENSIONS.contains(ext) -> return MediaType.VIDEO_DASH
                VIDEO_EXTENSIONS.contains(ext) -> return MediaType.VIDEO_DIRECT
                AUDIO_EXTENSIONS.contains(ext) -> return MediaType.AUDIO
                FILE_EXTENSIONS.contains(ext) -> return MediaType.FILE
            }
        }

        if (lowerUrl.contains(".m3u8?") || lowerUrl.contains("format=m3u8")) {
            return MediaType.VIDEO_HLS
        }
        if (lowerUrl.contains(".mpd?") || lowerUrl.contains("format=mpd")) {
            return MediaType.VIDEO_DASH
        }
        if (SOCIAL_VIDEO_CDN_HINTS.any { lowerUrl.contains(it) }) {
            if (lowerUrl.contains("mime_type=video") ||
                lowerUrl.contains("/video/") ||
                lowerUrl.contains(".mp4")
            ) {
                return MediaType.VIDEO_DIRECT
            }
        }

        if (mime != null) {
            if (mime.startsWith("video/") && mime != "video/mp2t") {
                return MediaType.VIDEO_DIRECT
            }
            if (mime.startsWith("audio/")) {
                return MediaType.AUDIO
            }
            if ((mime == "application/octet-stream" || mime == "application/pdf" ||
                    mime == "application/zip" || mime == "application/vnd.android.package-archive") &&
                (contentLength < 0L || contentLength >= 256 * 1024L)
            ) {
                return MediaType.FILE
            }
        }

        if (contentLength >= 5L * 1024L * 1024L) {
            return MediaType.FILE
        }

        return null
    }

    fun deduplicateAndAdd(
        existing: List<DetectedMedia>,
        candidate: DetectedMedia,
        maxItems: Int = 30
    ): List<DetectedMedia> {
        val cleanUrl = candidate.url.trim()
        if (cleanUrl.isBlank()) return existing

        val resLabel = candidate.resolution ?: extractResolutionFromUrl(cleanUrl) ?: candidate.mediaType.label
        val groupKey = candidate.groupKey.ifBlank { computeGroupKey(cleanUrl) }
        val normalizedCandidate = candidate.copy(
            url = cleanUrl,
            resolution = resLabel,
            groupKey = groupKey,
            variants = if (candidate.variants.isNotEmpty()) candidate.variants
            else listOf(MediaVariantOption(url = cleanUrl, label = resLabel, contentLength = candidate.contentLength))
        )

        val updated = existing.toMutableList()
        val existingIdx = updated.indexOfFirst { item ->
            item.url == cleanUrl || (groupKey.isNotBlank() && item.groupKey == groupKey)
        }

        if (existingIdx >= 0) {
            val prev = updated[existingIdx]
            val mergedVariants = mergeVariants(prev.variants, normalizedCandidate.variants)
            val bestTitle = when {
                !isGenericTitle(normalizedCandidate.title) -> normalizedCandidate.title
                !isGenericTitle(prev.title) -> prev.title
                normalizedCandidate.title.isNotBlank() -> normalizedCandidate.title
                else -> prev.title
            }
            val primaryVariant = mergedVariants.firstOrNull()
            updated[existingIdx] = prev.copy(
                url = primaryVariant?.url ?: prev.url,
                title = bestTitle,
                thumbnailUrl = normalizedCandidate.thumbnailUrl ?: prev.thumbnailUrl,
                durationSec = if (normalizedCandidate.durationSec > 0.5) normalizedCandidate.durationSec else prev.durationSec,
                resolution = primaryVariant?.label ?: prev.resolution,
                variants = mergedVariants,
                cookies = normalizedCandidate.cookies ?: prev.cookies,
                referer = normalizedCandidate.referer ?: prev.referer,
                userAgent = normalizedCandidate.userAgent ?: prev.userAgent,
                origin = normalizedCandidate.origin ?: prev.origin,
                contentLength = if (normalizedCandidate.contentLength > 0L) normalizedCandidate.contentLength else prev.contentLength,
                isPlaying = normalizedCandidate.isPlaying || prev.isPlaying,
                isVisible = normalizedCandidate.isVisible || prev.isVisible,
                detectedAt = maxOf(prev.detectedAt, normalizedCandidate.detectedAt)
            )
        } else {
            updated.add(0, normalizedCandidate)
        }

        val sorted = updated.sortedWith(
            compareByDescending<DetectedMedia> { it.isPlaying }
                .thenByDescending { it.isVisible }
                .thenBy { priorityRank(it.mediaType) }
                .thenByDescending { it.detectedAt }
        )
        return if (sorted.size > maxItems) sorted.take(maxItems) else sorted
    }

    private fun mergeVariants(
        a: List<MediaVariantOption>,
        b: List<MediaVariantOption>
    ): List<MediaVariantOption> {
        val byUrl = linkedMapOf<String, MediaVariantOption>()
        for (opt in a + b) {
            val prev = byUrl[opt.url]
            if (prev == null || opt.contentLength > prev.contentLength) {
                byUrl[opt.url] = opt
            }
        }
        return byUrl.values.sortedWith(
            compareByDescending<MediaVariantOption> { resolutionScore(it.label) }
                .thenByDescending { it.contentLength }
        )
    }

    private fun priorityRank(type: MediaType): Int = when (type) {
        MediaType.VIDEO_HLS -> 0
        MediaType.VIDEO_DIRECT -> 1
        MediaType.VIDEO_DASH -> 2
        MediaType.AUDIO -> 3
        MediaType.FILE -> 4
    }

    val INJECTED_MEDIA_SNIFFER_JS = """
        (function() {
            if (window.__zeeSnifferInstalled) return;
            window.__zeeSnifferInstalled = true;

            var cleanText = function(s) {
                if (!s) return '';
                return s.replace(/\s+/g, ' ').trim().slice(0, 140);
            };

            var findInRoots = function(root, sel) {
                var res = [];
                try {
                    if (root.querySelectorAll) {
                        var list = root.querySelectorAll(sel);
                        for (var i = 0; i < list.length; i++) res.push(list[i]);
                    }
                    var all = root.querySelectorAll ? root.querySelectorAll('*') : [];
                    for (var j = 0; j < all.length && j < 400; j++) {
                        if (all[j].shadowRoot) {
                            res = res.concat(findInRoots(all[j].shadowRoot, sel));
                        }
                    }
                } catch (e) {}
                return res;
            };

            var findContextForElement = function(el) {
                var title = '';
                var poster = '';
                try {
                    if (el && el.poster) poster = el.poster;
                    var node = el;
                    for (var depth = 0; depth < 12 && node; depth++) {
                        if (!title) {
                            if (node.getAttribute && node.getAttribute('post-title')) {
                                title = node.getAttribute('post-title');
                            }
                            if (!title && node.querySelector) {
                                var cand = node.querySelector('[slot="title"], [data-testid="tweetText"], h1, h2, h3, .slim-video-information-title');
                                if (cand && cand.textContent) title = cand.textContent;
                            }
                            if (!title && node.getAttribute && node.getAttribute('aria-label')) {
                                var al = node.getAttribute('aria-label');
                                if (al && al.length > 10) title = al;
                            }
                        }
                        if (!poster && node.getAttribute && node.getAttribute('poster')) {
                            var pAttr = node.getAttribute('poster');
                            if (pAttr && pAttr.indexOf('http') === 0) poster = pAttr;
                        }
                        if (!poster && node.querySelector) {
                            var img = node.querySelector('img[src*="preview.redd.it"], img[src*="external-preview"], img[src]:not([src*="avatar"]):not([src*="icon"]):not([src*="emoji"])');
                            if (img && img.src && img.src.indexOf('http') === 0) poster = img.src;
                        }
                        if (title && poster) break;
                        node = node.parentElement || (node.getRootNode ? node.getRootNode().host : null);
                    }
                    if (!poster) {
                        var og = document.querySelector('meta[property="og:image"], meta[name="twitter:image"]');
                        if (og && og.content) poster = og.content;
                    }
                    if (!title) title = document.title || '';
                } catch (e) {}
                return { title: cleanText(title), poster: poster || '' };
            };

            var isElementVisible = function(el) {
                try {
                    if (!el || !el.getBoundingClientRect) return false;
                    var r = el.getBoundingClientRect();
                    return r.width > 40 && r.height > 40 && r.bottom > 0 && r.top < (window.innerHeight || 800);
                } catch (e) { return false; }
            };

            var reportRich = function(url, mime, el) {
                try {
                    if (!url || typeof url !== 'string') return;
                    if (url.indexOf('http://') !== 0 && url.indexOf('https://') !== 0) return;
                    var ctx = el ? findContextForElement(el) : { title: cleanText(document.title), poster: '' };
                    var dur = (el && isFinite(el.duration) && el.duration > 0) ? el.duration : -1;
                    var playing = !!(el && !el.paused && !el.ended && el.readyState > 2);
                    var visible = el ? isElementVisible(el) : false;
                    if (playing || visible) {
                        window.__zeeActiveMediaCtx = ctx;
                    }
                    if (window.ZeeBrowserBridge && window.ZeeBrowserBridge.onRichMediaFound) {
                        window.ZeeBrowserBridge.onRichMediaFound(url, mime || '', ctx.title, ctx.poster, dur, playing, visible);
                    } else if (window.ZeeBrowserBridge && window.ZeeBrowserBridge.onMediaFound) {
                        window.ZeeBrowserBridge.onMediaFound(url, mime || '', ctx.title);
                    }
                } catch (e) {}
            };

            var scanVideoEl = function(v) {
                if (!v) return;
                var src = v.currentSrc || v.src || v.getAttribute('src');
                if (src) reportRich(src, v.type || 'video/mp4', v);
                if (v.querySelectorAll) {
                    var sources = v.querySelectorAll('source');
                    for (var j = 0; j < sources.length; j++) {
                        var s = sources[j].src || sources[j].getAttribute('src');
                        if (s) reportRich(s, sources[j].type || 'video/mp4', v);
                    }
                }
            };

            var observer = window.IntersectionObserver ? new IntersectionObserver(function(entries) {
                for (var i = 0; i < entries.length; i++) {
                    if (entries[i].isIntersecting) scanVideoEl(entries[i].target);
                }
            }, { threshold: 0.25 }) : null;

            var attachVideoHooks = function() {
                try {
                    var vids = findInRoots(document, 'video, audio, shreddit-player, shreddit-player-2');
                    for (var i = 0; i < vids.length; i++) {
                        var v = vids[i];
                        if (v.tagName === 'SHREDDIT-PLAYER' || v.tagName === 'SHREDDIT-PLAYER-2') {
                            var inner = v.shadowRoot ? v.shadowRoot.querySelector('video') : v.querySelector('video');
                            if (inner) v = inner;
                            else {
                                var pSrc = v.getAttribute('src');
                                if (pSrc) reportRich(pSrc, 'video/mp4', v);
                                continue;
                            }
                        }
                        if (!v.__zeeWatched) {
                            v.__zeeWatched = true;
                            if (observer) observer.observe(v);
                        }
                        scanVideoEl(v);
                    }
                } catch (e) {}
            };

            document.addEventListener('play', function(e) {
                if (e.target && (e.target.tagName === 'VIDEO' || e.target.tagName === 'AUDIO')) {
                    scanVideoEl(e.target);
                }
            }, true);

            document.addEventListener('loadedmetadata', function(e) {
                if (e.target && (e.target.tagName === 'VIDEO' || e.target.tagName === 'AUDIO')) {
                    scanVideoEl(e.target);
                }
            }, true);

            if (window.fetch) {
                var origFetch = window.fetch;
                window.fetch = function(input) {
                    try {
                        var u = (typeof input === 'string') ? input : (input && input.url);
                        if (u && /\.(m3u8|mpd|mp4|webm|mkv|mp3|m4a)(\?|$)/i.test(u)) {
                            var ctx = window.__zeeActiveMediaCtx || { title: cleanText(document.title), poster: '' };
                            if (window.ZeeBrowserBridge && window.ZeeBrowserBridge.onRichMediaFound) {
                                window.ZeeBrowserBridge.onRichMediaFound(u, '', ctx.title, ctx.poster, -1, false, false);
                            }
                        }
                    } catch (e) {}
                    return origFetch.apply(this, arguments);
                };
            }

            if (window.XMLHttpRequest) {
                var origOpen = XMLHttpRequest.prototype.open;
                XMLHttpRequest.prototype.open = function(method, url) {
                    try {
                        if (typeof url === 'string' && /\.(m3u8|mpd|mp4|webm|mkv|mp3|m4a)(\?|$)/i.test(url)) {
                            var ctx = window.__zeeActiveMediaCtx || { title: cleanText(document.title), poster: '' };
                            if (window.ZeeBrowserBridge && window.ZeeBrowserBridge.onRichMediaFound) {
                                window.ZeeBrowserBridge.onRichMediaFound(url, '', ctx.title, ctx.poster, -1, false, false);
                            }
                        }
                    } catch (e) {}
                    return origOpen.apply(this, arguments);
                };
            }

            attachVideoHooks();
            setTimeout(attachVideoHooks, 1800);
        })();
    """.trimIndent()

    val DARK_MODE_CSS_JS = """
        (function() {
            if (document.getElementById('__zee_dark_style')) return;
            var st = document.createElement('style');
            st.id = '__zee_dark_style';
            st.textContent = 'html { filter: invert(0.9) hue-rotate(180deg) !important; background: #0f172a !important; } img, video, picture, canvas, iframe { filter: invert(1) hue-rotate(180deg) !important; }';
            (document.head || document.documentElement).appendChild(st);
        })();
    """.trimIndent()
}
