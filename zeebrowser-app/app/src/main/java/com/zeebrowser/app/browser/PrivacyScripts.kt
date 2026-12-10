package com.zeebrowser.app.browser

object PrivacyScripts {

    val ANTI_FINGERPRINT_JS = """
        (function() {
            if (window.__zeeAntiFpInstalled) return;
            window.__zeeAntiFpInstalled = true;
            try {
                Object.defineProperty(navigator, 'hardwareConcurrency', { get: function() { return 4; } });
                if ('deviceMemory' in navigator) {
                    Object.defineProperty(navigator, 'deviceMemory', { get: function() { return 4; } });
                }
                if (navigator.getBattery) {
                    navigator.getBattery = function() {
                        return Promise.resolve({ charging: true, chargingTime: 0, dischargingTime: Infinity, level: 1.0, addEventListener: function(){} });
                    };
                }
                var origToDataUrl = HTMLCanvasElement.prototype.toDataURL;
                var noise = Math.floor(Math.random() * 3) + 1;
                HTMLCanvasElement.prototype.toDataURL = function() {
                    try {
                        if (this.width > 16 && this.height > 16 && this.width <= 400) {
                            var ctx = this.getContext('2d');
                            if (ctx) {
                                var d = ctx.getImageData(0, 0, 1, 1);
                                d.data[0] = (d.data[0] + noise) % 255;
                                ctx.putImageData(d, 0, 0);
                            }
                        }
                    } catch (e) {}
                    return origToDataUrl.apply(this, arguments);
                };
            } catch (e) {}
        })();
    """.trimIndent()

    val BACKGROUND_AUDIO_JS = """
        (function() {
            if (window.__zeeBgAudioInstalled) return;
            window.__zeeBgAudioInstalled = true;
            try {
                Object.defineProperty(document, 'hidden', { get: function() { return false; } });
                Object.defineProperty(document, 'visibilityState', { get: function() { return 'visible'; } });
                document.addEventListener('visibilitychange', function(e) { e.stopImmediatePropagation(); }, true);
            } catch (e) {}
        })();
    """.trimIndent()

    val VIDEO_GESTURES_JS = """
        (function() {
            if (window.__zeeVidGesturesInstalled) return;
            window.__zeeVidGesturesInstalled = true;
            var toast = null;
            var showToast = function(msg) {
                try {
                    if (!toast) {
                        toast = document.createElement('div');
                        toast.style.cssText = 'position:fixed;top:16px;left:50%;transform:translateX(-50%);background:rgba(6,10,19,0.86);color:#38BDF8;padding:6px 14px;border-radius:18px;font:700 13px sans-serif;z-index:2147483647;pointer-events:none;border:1px solid rgba(56,189,248,0.45);transition:opacity 0.2s;';
                        (document.body || document.documentElement).appendChild(toast);
                    }
                    toast.textContent = msg;
                    toast.style.opacity = '1';
                    clearTimeout(toast.__t);
                    toast.__t = setTimeout(function(){ if (toast) toast.style.opacity = '0'; }, 900);
                } catch (e) {}
            };

            var lastTap = 0;
            var holdTimer = null;
            var speedBoosted = false;
            var activeVid = null;
            var startX = 0, startY = 0;

            document.addEventListener('touchstart', function(e) {
                var t = e.target;
                var vid = (t && t.tagName === 'VIDEO') ? t : (t && t.closest ? t.closest('video') : null);
                if (!vid || e.touches.length !== 1) return;
                activeVid = vid;
                startX = e.touches[0].clientX;
                startY = e.touches[0].clientY;
                var now = Date.now();
                if (now - lastTap < 280) {
                    var rect = vid.getBoundingClientRect();
                    if (startX < rect.left + rect.width * 0.4) {
                        vid.currentTime = Math.max(0, vid.currentTime - 10);
                        showToast('-10s');
                    } else if (startX > rect.left + rect.width * 0.6) {
                        vid.currentTime = Math.min(vid.duration || (vid.currentTime + 10), vid.currentTime + 10);
                        showToast('+10s');
                    }
                    lastTap = 0;
                    return;
                }
                lastTap = now;
                clearTimeout(holdTimer);
                holdTimer = setTimeout(function() {
                    if (activeVid && !activeVid.paused) {
                        activeVid.playbackRate = 2.0;
                        speedBoosted = true;
                        showToast('2.0x Speed');
                    }
                }, 400);
            }, { passive: true });

            document.addEventListener('touchmove', function(e) {
                if (!activeVid || e.touches.length !== 1) return;
                var dx = Math.abs(e.touches[0].clientX - startX);
                var dy = e.touches[0].clientY - startY;
                if (dx > 18 || Math.abs(dy) > 18) {
                    clearTimeout(holdTimer);
                }
                if (Math.abs(dy) > 26 && Math.abs(dy) > dx) {
                    var rect = activeVid.getBoundingClientRect();
                    if (startX > rect.left + rect.width * 0.5) {
                        var delta = -dy / 450;
                        activeVid.volume = Math.max(0, Math.min(1, activeVid.volume + delta));
                        startY = e.touches[0].clientY;
                        showToast('Vol ' + Math.round(activeVid.volume * 100) + '%');
                    } else {
                        var curr = parseFloat(activeVid.dataset.zeeBright || '1.0');
                        var nextB = Math.max(0.3, Math.min(1.5, curr + (-dy / 450)));
                        activeVid.dataset.zeeBright = String(nextB);
                        activeVid.style.filter = 'brightness(' + nextB.toFixed(2) + ')';
                        startY = e.touches[0].clientY;
                        showToast('Bright ' + Math.round(nextB * 100) + '%');
                    }
                }
            }, { passive: true });

            var resetSpeed = function() {
                clearTimeout(holdTimer);
                if (speedBoosted && activeVid) {
                    activeVid.playbackRate = 1.0;
                    speedBoosted = false;
                }
                activeVid = null;
            };
            document.addEventListener('touchend', resetSpeed, { passive: true });
            document.addEventListener('touchcancel', resetSpeed, { passive: true });
        })();
    """.trimIndent()

    val READER_EXTRACT_JS = """
        (function() {
            try {
                var title = '';
                var h1 = document.querySelector('article h1, main h1, h1');
                if (h1 && h1.textContent) title = h1.textContent.trim();
                if (!title) title = document.title || location.hostname;
                var bylineEl = document.querySelector('[rel="author"], .author, .byline, [itemprop="author"]');
                var byline = bylineEl ? bylineEl.textContent.replace(/\s+/g, ' ').trim() : location.hostname;
                var root = document.querySelector('article, main, [role="main"]') || document.body;
                var nodes = root.querySelectorAll('p, h2, h3, blockquote, li');
                var paras = [];
                var wordCount = 0;
                for (var i = 0; i < nodes.length && paras.length < 220; i++) {
                    var n = nodes[i];
                    if (n.closest && n.closest('nav, header, footer, aside, [class*="comment"], [id*="comment"]')) continue;
                    var txt = (n.textContent || '').replace(/\s+/g, ' ').trim();
                    if (txt.length >= 25) {
                        paras.push(txt);
                        wordCount += txt.split(/\s+/).length;
                    }
                }
                if (paras.length === 0 && document.body) {
                    var raw = document.body.innerText.split(/\n+/).map(function(s){return s.trim();}).filter(function(s){return s.length > 30;}).slice(0, 80);
                    paras = raw;
                    wordCount = raw.join(' ').split(/\s+/).length;
                }
                var payload = JSON.stringify({
                    title: title.slice(0, 180),
                    byline: byline.slice(0, 120),
                    paragraphs: paras,
                    url: location.href,
                    readTimeMinutes: Math.max(1, Math.round(wordCount / 200))
                });
                if (window.ZeeBrowserBridge && window.ZeeBrowserBridge.onReaderArticle) {
                    window.ZeeBrowserBridge.onReaderArticle(payload);
                }
            } catch (e) {}
        })();
    """.trimIndent()

    val ELEMENT_ZAPPER_ACTIVATE_JS = """
        (function() {
            if (window.__zeeZapperActive) return;
            window.__zeeZapperActive = true;
            var buildSelector = function(el) {
                if (!el || el === document.body || el === document.documentElement) return '';
                if (el.id && /^[A-Za-z][A-Za-z0-9_-]*$/.test(el.id)) return '#' + el.id;
                var parts = [];
                var cur = el;
                for (var d = 0; d < 4 && cur && cur.nodeType === 1 && cur !== document.body; d++) {
                    var seg = cur.tagName.toLowerCase();
                    if (cur.classList && cur.classList.length > 0) {
                        var cls = Array.prototype.slice.call(cur.classList, 0, 2).filter(function(c){ return /^[A-Za-z0-9_-]+$/.test(c); });
                        if (cls.length > 0) seg += '.' + cls.join('.');
                    }
                    parts.unshift(seg);
                    cur = cur.parentElement;
                }
                return parts.join(' > ');
            };
            window.__zeeZapHandler = function(e) {
                if (!window.__zeeZapperActive) return;
                e.preventDefault();
                e.stopPropagation();
                e.stopImmediatePropagation();
                var el = e.target;
                var sel = buildSelector(el);
                if (!sel) return;
                el.style.outline = '2px solid #FB7185';
                setTimeout(function() {
                    el.style.setProperty('display', 'none', 'important');
                    if (window.ZeeBrowserBridge && window.ZeeBrowserBridge.onElementZapped) {
                        window.ZeeBrowserBridge.onElementZapped(location.hostname.replace(/^www\./, ''), sel);
                    }
                }, 120);
            };
            document.addEventListener('click', window.__zeeZapHandler, true);
        })();
    """.trimIndent()

    val ELEMENT_ZAPPER_DEACTIVATE_JS = """
        (function() {
            window.__zeeZapperActive = false;
            if (window.__zeeZapHandler) {
                document.removeEventListener('click', window.__zeeZapHandler, true);
            }
        })();
    """.trimIndent()

    fun buildZappedCssInjectionJs(selectors: List<String>): String {
        if (selectors.isEmpty()) return ""
        val joined = selectors.joinToString(", ") { it.replace("'", "\\'") }
        return """
            (function() {
                var st = document.getElementById('__zee_zapped');
                if (!st) {
                    st = document.createElement('style');
                    st.id = '__zee_zapped';
                    (document.head || document.documentElement).appendChild(st);
                }
                st.textContent = '$joined { display: none !important; }';
            })();
        """.trimIndent()
    }

    val DESKTOP_VIEWPORT_JS = """
        (function() {
            try {
                var vp = document.querySelector('meta[name="viewport"]');
                if (!vp) {
                    vp = document.createElement('meta');
                    vp.name = 'viewport';
                    (document.head || document.documentElement).appendChild(vp);
                }
                vp.content = 'width=1024, initial-scale=0.36, maximum-scale=5.0, user-scalable=yes';
            } catch (e) {}
        })();
    """.trimIndent()

    val ANTI_APP_NAG_JS = """
        (function() {
            if (window.__zeeAntiAppNagInstalled) return;
            window.__zeeAntiAppNagInstalled = true;
            var clean = function() {
                try {
                    var sels = [
                        'xpromo-nsfw-blocking-modal',
                        'xpromo-app-selector',
                        '[data-testid="xpromo-modal"]',
                        '[class*="DivBottomBanner"]'
                    ];
                    var hidAny = false;
                    for (var i = 0; i < sels.length; i++) {
                        document.querySelectorAll(sels[i]).forEach(function(el) {
                            el.style.setProperty('display', 'none', 'important');
                            hidAny = true;
                        });
                    }
                    if (hidAny) {
                        if (document.body && getComputedStyle(document.body).overflow === 'hidden') {
                            document.body.style.setProperty('overflow', 'auto', 'important');
                        }
                        if (document.documentElement && getComputedStyle(document.documentElement).overflow === 'hidden') {
                            document.documentElement.style.setProperty('overflow', 'auto', 'important');
                        }
                    }
                } catch (e) {}
            };
            clean();
            setTimeout(clean, 1000);
            setTimeout(clean, 2800);
        })();
    """.trimIndent()

    val GHOST_DECOY_REFERER_JS = """
        (function() {
            try {
                Object.defineProperty(document, 'referrer', {
                    get: function() { return 'https://en.wikipedia.org/wiki/Cell_biology'; }
                });
            } catch (e) {}
        })();
    """.trimIndent()

    val ADULT_META_CHECK_JS = """
        (function() {
            try {
                var m = document.querySelector('meta[name="rating"], meta[name="RATING"]');
                var val = m ? (m.content || '') : '';
                if (val && window.ZeeBrowserBridge && window.ZeeBrowserBridge.onMetaRatingDetected) {
                    window.ZeeBrowserBridge.onMetaRatingDetected(val);
                }
            } catch (e) {}
        })();
    """.trimIndent()

    val PASSWORD_CAPTURE_JS = """
        (function() {
            if (window.__zeePwdCaptureInstalled) return;
            window.__zeePwdCaptureInstalled = true;
            var captureFromContainer = function(root) {
                try {
                    var passEl = root.querySelector('input[type="password"]');
                    if (!passEl || !passEl.value || passEl.value.length < 2) return;
                    var userEl = root.querySelector('input[type="email"], input[autocomplete="username"], input[name*="user" i], input[name*="email" i], input[name*="login" i], input[type="text"]');
                    var user = userEl ? (userEl.value || '').trim() : '';
                    var host = location.hostname.replace(/^www\./, '');
                    if (window.ZeeBrowserBridge && window.ZeeBrowserBridge.onLoginSubmitted) {
                        window.ZeeBrowserBridge.onLoginSubmitted(host, location.href, user, passEl.value);
                    }
                } catch (e) {}
            };
            document.addEventListener('submit', function(e) {
                captureFromContainer(e.target && e.target.querySelector ? e.target : document);
            }, true);
            document.addEventListener('change', function(e) {
                if (e.target && e.target.type === 'password' && e.target.value) {
                    var form = e.target.closest('form') || document;
                    captureFromContainer(form);
                }
            }, true);
        })();
    """.trimIndent()

    fun buildPasswordFillJs(username: String, password: String): String {
        val uEsc = org.json.JSONObject.quote(username)
        val pEsc = org.json.JSONObject.quote(password)
        return """
            (function() {
                var setNative = function(el, val) {
                    if (!el) return;
                    var proto = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value');
                    if (proto && proto.set) proto.set.call(el, val);
                    else el.value = val;
                    el.dispatchEvent(new Event('input', { bubbles: true }));
                    el.dispatchEvent(new Event('change', { bubbles: true }));
                };
                var passEl = document.querySelector('input[type="password"]');
                var root = (passEl && passEl.closest('form')) || document;
                var userEl = root.querySelector('input[type="email"], input[autocomplete="username"], input[name*="user" i], input[name*="email" i], input[name*="login" i], input[type="text"]');
                if (userEl) setNative(userEl, $uEsc);
                if (passEl) setNative(passEl, $pEsc);
            })();
        """.trimIndent()
    }
}
