package com.zeebrowser.app.browser

import com.zeebrowser.app.data.UserScriptItem

object UserScriptMatcher {

    fun matchesUrl(pattern: String, url: String): Boolean {
        val cleanPattern = pattern.trim()
        val cleanUrl = url.trim()
        if (cleanUrl.isBlank() || cleanUrl.startsWith("about:")) return false
        if (cleanPattern.isEmpty() || cleanPattern == "*" || cleanPattern == "*://*/*" || cleanPattern == "<all_urls>") {
            return cleanUrl.startsWith("http://", ignoreCase = true) ||
                cleanUrl.startsWith("https://", ignoreCase = true)
        }
        val regexBuilder = StringBuilder("^")
        for (ch in cleanPattern) {
            when (ch) {
                '*' -> regexBuilder.append(".*")
                '?' -> regexBuilder.append(".")
                '.', '(', ')', '+', '|', '^', '$', '@', '%', '\\', '[', ']', '{', '}' -> {
                    regexBuilder.append('\\').append(ch)
                }
                else -> regexBuilder.append(ch)
            }
        }
        regexBuilder.append('$')
        return runCatching {
            Regex(regexBuilder.toString(), RegexOption.IGNORE_CASE).matches(cleanUrl)
        }.getOrDefault(false)
    }

    fun wrapScriptForInjection(script: UserScriptItem): String {
        return """
            (function() {
                try {
                    ${script.code}
                } catch (e) {
                    console.warn('ZeeUserScript error:', e);
                }
            })();
        """.trimIndent()
    }
}
