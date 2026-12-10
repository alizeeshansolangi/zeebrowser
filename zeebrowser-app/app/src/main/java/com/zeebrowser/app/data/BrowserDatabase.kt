package com.zeebrowser.app.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject

class BrowserDatabase(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE bookmarks (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                title TEXT NOT NULL,
                url TEXT NOT NULL UNIQUE,
                is_private INTEGER NOT NULL DEFAULT 0,
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE history (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                title TEXT NOT NULL,
                url TEXT NOT NULL,
                visited_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE userscripts (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                match_pattern TEXT NOT NULL,
                code TEXT NOT NULL,
                enabled INTEGER NOT NULL DEFAULT 1,
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE downloads (
                id TEXT PRIMARY KEY,
                url TEXT NOT NULL,
                file_name TEXT NOT NULL,
                save_path TEXT NOT NULL,
                media_type TEXT NOT NULL,
                total_bytes INTEGER NOT NULL,
                downloaded_bytes INTEGER NOT NULL,
                speed_bytes_per_sec INTEGER NOT NULL,
                eta_seconds INTEGER NOT NULL,
                thread_count INTEGER NOT NULL,
                status TEXT NOT NULL,
                error_message TEXT,
                headers_json TEXT NOT NULL,
                segments_json TEXT NOT NULL,
                hls_total_segments INTEGER NOT NULL,
                hls_done_segments INTEGER NOT NULL,
                is_private INTEGER NOT NULL DEFAULT 0,
                is_vault_file INTEGER NOT NULL DEFAULT 0,
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        createV2Tables(db)
        createV3Tables(db)
        seedDefaults(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            runCatching { db.execSQL("ALTER TABLE bookmarks ADD COLUMN is_private INTEGER NOT NULL DEFAULT 0") }
            runCatching { db.execSQL("ALTER TABLE downloads ADD COLUMN is_private INTEGER NOT NULL DEFAULT 0") }
            createV2Tables(db)
        }
        if (oldVersion < 3) {
            runCatching { db.execSQL("ALTER TABLE downloads ADD COLUMN is_vault_file INTEGER NOT NULL DEFAULT 0") }
            createV3Tables(db)
        }
    }

    private fun createV2Tables(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS site_rules (
                host TEXT PRIMARY KEY,
                ad_block_mode INTEGER NOT NULL DEFAULT 0,
                block_third_party_cookies INTEGER NOT NULL DEFAULT 0,
                mute_autoplay INTEGER NOT NULL DEFAULT 0,
                auto_shred_cookies INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS zapped_elements (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                host TEXT NOT NULL,
                css_selector TEXT NOT NULL,
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }

    private fun createV3Tables(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS saved_logins (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                host TEXT NOT NULL,
                url TEXT NOT NULL,
                username TEXT NOT NULL,
                encrypted_password TEXT NOT NULL,
                iv TEXT NOT NULL,
                note TEXT NOT NULL DEFAULT '',
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS custom_blocklist (
                domain TEXT PRIMARY KEY
            )
            """.trimIndent()
        )
    }

    private fun seedDefaults(db: SQLiteDatabase) {
        val now = System.currentTimeMillis()
        val speedDial = listOf(
            "Google" to "https://www.google.com",
            "YouTube" to "https://m.youtube.com",
            "Wikipedia" to "https://en.m.wikipedia.org",
            "GitHub" to "https://github.com",
            "Reddit" to "https://www.reddit.com",
            "DuckDuckGo" to "https://duckduckgo.com"
        )
        speedDial.forEachIndexed { idx, (title, url) ->
            val cv = ContentValues().apply {
                put("title", title)
                put("url", url)
                put("is_private", 0)
                put("created_at", now + idx)
            }
            db.insertWithOnConflict("bookmarks", null, cv, SQLiteDatabase.CONFLICT_IGNORE)
        }

        val scripts = listOf(
            Triple(
                "Force Enable Copy & Right-Click",
                "*://*/*",
                """
                ['copy','cut','paste','contextmenu','selectstart'].forEach(function(evt){
                  document.addEventListener(evt, function(e){ e.stopPropagation(); }, true);
                });
                if (document.body) { document.body.style.userSelect = 'text'; document.body.style.webkitUserSelect = 'text'; }
                """.trimIndent()
            ),
            Triple(
                "Hide Sticky Cookie/App Banners",
                "*://*/*",
                """
                var sels = ['[id*="cookie-banner"]','[class*="cookie-banner"]','[class*="consent-banner"]','[class*="app-banner"]'];
                sels.forEach(function(s){
                  document.querySelectorAll(s).forEach(function(el){ el.style.display='none'; });
                });
                """.trimIndent()
            )
        )
        scripts.forEachIndexed { idx, (name, pattern, code) ->
            val cv = ContentValues().apply {
                put("name", name)
                put("match_pattern", pattern)
                put("code", code)
                put("enabled", if (idx == 0) 1 else 0)
                put("created_at", now + idx)
            }
            db.insert("userscripts", null, cv)
        }
    }

    // ---- Bookmarks ----

    fun getAllBookmarks(): List<BookmarkItem> {
        val out = mutableListOf<BookmarkItem>()
        readableDatabase.rawQuery(
            "SELECT id, title, url, is_private, created_at FROM bookmarks ORDER BY created_at DESC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                out += BookmarkItem(
                    id = c.getLong(0),
                    title = c.getString(1),
                    url = c.getString(2),
                    isPrivate = c.getInt(3) != 0,
                    createdAt = c.getLong(4)
                )
            }
        }
        return out
    }

    fun isBookmarked(url: String): Boolean {
        if (url.isBlank() || url == "about:home") return false
        readableDatabase.rawQuery(
            "SELECT 1 FROM bookmarks WHERE url = ? LIMIT 1",
            arrayOf(url)
        ).use { c ->
            return c.moveToFirst()
        }
    }

    fun addBookmark(title: String, url: String, isPrivate: Boolean = false): BookmarkItem {
        val cleanTitle = title.ifBlank { url }
        val now = System.currentTimeMillis()
        val cv = ContentValues().apply {
            put("title", cleanTitle)
            put("url", url)
            put("is_private", if (isPrivate) 1 else 0)
            put("created_at", now)
        }
        val id = writableDatabase.insertWithOnConflict("bookmarks", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        return BookmarkItem(id = id, title = cleanTitle, url = url, isPrivate = isPrivate, createdAt = now)
    }

    fun removeBookmarkByUrl(url: String) {
        writableDatabase.delete("bookmarks", "url = ?", arrayOf(url))
    }

    fun removeBookmarkById(id: Long) {
        writableDatabase.delete("bookmarks", "id = ?", arrayOf(id.toString()))
    }

    // ---- History ----

    fun addHistory(title: String, url: String) {
        if (url.isBlank() || url.startsWith("about:") || url.startsWith("data:") || url.startsWith("javascript:")) {
            return
        }
        val cleanTitle = title.ifBlank { url }
        val cv = ContentValues().apply {
            put("title", cleanTitle)
            put("url", url)
            put("visited_at", System.currentTimeMillis())
        }
        writableDatabase.insert("history", null, cv)
    }

    fun getHistory(query: String = "", limit: Int = 200): List<HistoryItem> {
        val out = mutableListOf<HistoryItem>()
        val sql: String
        val args: Array<String>?
        if (query.isBlank()) {
            sql = "SELECT id, title, url, visited_at FROM history ORDER BY visited_at DESC LIMIT $limit"
            args = null
        } else {
            sql = "SELECT id, title, url, visited_at FROM history WHERE title LIKE ? OR url LIKE ? ORDER BY visited_at DESC LIMIT $limit"
            val q = "%${query.trim()}%"
            args = arrayOf(q, q)
        }
        readableDatabase.rawQuery(sql, args).use { c ->
            while (c.moveToNext()) {
                out += HistoryItem(
                    id = c.getLong(0),
                    title = c.getString(1),
                    url = c.getString(2),
                    visitedAt = c.getLong(3)
                )
            }
        }
        return out
    }

    fun deleteHistoryItem(id: Long) {
        writableDatabase.delete("history", "id = ?", arrayOf(id.toString()))
    }

    fun deleteHistoryByUrl(url: String) {
        if (url.isBlank()) return
        writableDatabase.delete("history", "url = ?", arrayOf(url))
    }

    fun clearHistory() {
        writableDatabase.delete("history", null, null)
    }

    fun factoryWipeAllTables() {
        val db = writableDatabase
        db.beginTransaction()
        try {
            listOf(
                "history",
                "bookmarks",
                "userscripts",
                "downloads",
                "site_rules",
                "zapped_elements",
                "saved_logins",
                "custom_blocklist"
            ).forEach { table ->
                db.delete(table, null, null)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    // ---- UserScripts ----

    fun getAllUserScripts(): List<UserScriptItem> {
        val out = mutableListOf<UserScriptItem>()
        readableDatabase.rawQuery(
            "SELECT id, name, match_pattern, code, enabled, created_at FROM userscripts ORDER BY created_at DESC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                out += UserScriptItem(
                    id = c.getLong(0),
                    name = c.getString(1),
                    matchPattern = c.getString(2),
                    code = c.getString(3),
                    enabled = c.getInt(4) != 0,
                    createdAt = c.getLong(5)
                )
            }
        }
        return out
    }

    fun upsertUserScript(script: UserScriptItem): Long {
        val cv = ContentValues().apply {
            put("name", script.name.trim())
            put("match_pattern", script.matchPattern.trim().ifBlank { "*://*/*" })
            put("code", script.code)
            put("enabled", if (script.enabled) 1 else 0)
            put("created_at", script.createdAt)
        }
        return if (script.id > 0L) {
            writableDatabase.update("userscripts", cv, "id = ?", arrayOf(script.id.toString()))
            script.id
        } else {
            writableDatabase.insert("userscripts", null, cv)
        }
    }

    fun toggleUserScript(id: Long, enabled: Boolean) {
        val cv = ContentValues().apply { put("enabled", if (enabled) 1 else 0) }
        writableDatabase.update("userscripts", cv, "id = ?", arrayOf(id.toString()))
    }

    fun deleteUserScript(id: Long) {
        writableDatabase.delete("userscripts", "id = ?", arrayOf(id.toString()))
    }

    // ---- Site Rules ----

    fun getAllSiteRules(): Map<String, SiteRule> {
        val map = mutableMapOf<String, SiteRule>()
        readableDatabase.rawQuery(
            "SELECT host, ad_block_mode, block_third_party_cookies, mute_autoplay, auto_shred_cookies FROM site_rules",
            null
        ).use { c ->
            while (c.moveToNext()) {
                val host = c.getString(0)
                map[host] = SiteRule(
                    host = host,
                    adBlockMode = SiteAdBlockMode.fromCode(c.getInt(1)),
                    blockThirdPartyCookies = c.getInt(2) != 0,
                    muteAutoplay = c.getInt(3) != 0,
                    autoShredCookies = c.getInt(4) != 0
                )
            }
        }
        return map
    }

    fun upsertSiteRule(rule: SiteRule) {
        val cv = ContentValues().apply {
            put("host", rule.host)
            put("ad_block_mode", rule.adBlockMode.code)
            put("block_third_party_cookies", if (rule.blockThirdPartyCookies) 1 else 0)
            put("mute_autoplay", if (rule.muteAutoplay) 1 else 0)
            put("auto_shred_cookies", if (rule.autoShredCookies) 1 else 0)
        }
        writableDatabase.insertWithOnConflict("site_rules", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    // ---- Zapped Elements ----

    fun getZappedSelectorsForHost(host: String): List<String> {
        val out = mutableListOf<String>()
        readableDatabase.rawQuery(
            "SELECT css_selector FROM zapped_elements WHERE host = ? ORDER BY id ASC",
            arrayOf(host)
        ).use { c ->
            while (c.moveToNext()) {
                out += c.getString(0)
            }
        }
        return out
    }

    fun addZappedElement(host: String, selector: String) {
        val cv = ContentValues().apply {
            put("host", host)
            put("css_selector", selector)
            put("created_at", System.currentTimeMillis())
        }
        writableDatabase.insert("zapped_elements", null, cv)
    }

    fun clearZappedElementsForHost(host: String) {
        writableDatabase.delete("zapped_elements", "host = ?", arrayOf(host))
    }

    // ---- Saved Logins (Hardware AES-256-GCM Encrypted Passwords) ----

    fun getAllSavedLogins(): List<SavedLogin> {
        val out = mutableListOf<SavedLogin>()
        readableDatabase.rawQuery(
            "SELECT id, host, url, username, encrypted_password, iv, note, created_at FROM saved_logins ORDER BY created_at DESC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                out += SavedLogin(
                    id = c.getLong(0),
                    host = c.getString(1),
                    url = c.getString(2),
                    username = c.getString(3),
                    encryptedPassword = c.getString(4),
                    iv = c.getString(5),
                    note = c.getString(6),
                    createdAt = c.getLong(7)
                )
            }
        }
        return out
    }

    fun getSavedLoginsForHost(host: String): List<SavedLogin> {
        val out = mutableListOf<SavedLogin>()
        readableDatabase.rawQuery(
            "SELECT id, host, url, username, encrypted_password, iv, note, created_at FROM saved_logins WHERE host = ? ORDER BY created_at DESC",
            arrayOf(host)
        ).use { c ->
            while (c.moveToNext()) {
                out += SavedLogin(
                    id = c.getLong(0),
                    host = c.getString(1),
                    url = c.getString(2),
                    username = c.getString(3),
                    encryptedPassword = c.getString(4),
                    iv = c.getString(5),
                    note = c.getString(6),
                    createdAt = c.getLong(7)
                )
            }
        }
        return out
    }

    fun upsertSavedLogin(login: SavedLogin): Long {
        val db = writableDatabase
        val existingId: Long? = readableDatabase.rawQuery(
            "SELECT id FROM saved_logins WHERE host = ? AND username = ? LIMIT 1",
            arrayOf(login.host, login.username)
        ).use { c ->
            if (c.moveToFirst()) c.getLong(0) else null
        }

        val cv = ContentValues().apply {
            put("host", login.host)
            put("url", login.url)
            put("username", login.username)
            put("encrypted_password", login.encryptedPassword)
            put("iv", login.iv)
            put("note", login.note)
            put("created_at", login.createdAt)
        }
        val targetId = if (login.id > 0L) login.id else existingId
        return if (targetId != null && targetId > 0L) {
            db.update("saved_logins", cv, "id = ?", arrayOf(targetId.toString()))
            targetId
        } else {
            db.insert("saved_logins", null, cv)
        }
    }

    fun deleteSavedLogin(id: Long) {
        writableDatabase.delete("saved_logins", "id = ?", arrayOf(id.toString()))
    }

    // ---- Custom Blocklist ----

    fun getCustomBlockedDomains(): Set<String> {
        val set = hashSetOf<String>()
        readableDatabase.rawQuery("SELECT domain FROM custom_blocklist", null).use { c ->
            while (c.moveToNext()) {
                set.add(c.getString(0))
            }
        }
        return set
    }

    fun replaceCustomBlockedDomains(domains: Set<String>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("custom_blocklist", null, null)
            val stmt = db.compileStatement("INSERT OR IGNORE INTO custom_blocklist (domain) VALUES (?)")
            var count = 0
            for (d in domains) {
                if (count >= 25_000) break
                stmt.bindString(1, d)
                stmt.executeInsert()
                count++
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    // ---- Downloads ----

    fun getAllDownloads(): List<DownloadItem> {
        val out = mutableListOf<DownloadItem>()
        readableDatabase.rawQuery(
            """
            SELECT id, url, file_name, save_path, media_type, total_bytes, downloaded_bytes,
                   speed_bytes_per_sec, eta_seconds, thread_count, status, error_message,
                   headers_json, segments_json, hls_total_segments, hls_done_segments, is_private, is_vault_file, created_at
            FROM downloads ORDER BY created_at DESC
            """.trimIndent(),
            null
        ).use { c ->
            while (c.moveToNext()) {
                val statusStr = c.getString(10)
                val parsedStatus = runCatching { DownloadStatus.valueOf(statusStr) }
                    .getOrDefault(DownloadStatus.FAILED)
                val mediaType = runCatching { MediaType.valueOf(c.getString(4)) }
                    .getOrDefault(MediaType.FILE)
                out += DownloadItem(
                    id = c.getString(0),
                    url = c.getString(1),
                    fileName = c.getString(2),
                    savePath = c.getString(3),
                    mediaType = mediaType,
                    totalBytes = c.getLong(5),
                    downloadedBytes = c.getLong(6),
                    speedBytesPerSec = c.getLong(7),
                    etaSeconds = c.getLong(8),
                    threadCount = c.getInt(9),
                    status = parsedStatus,
                    errorMessage = c.getString(11),
                    headersJson = c.getString(12),
                    segments = decodeSegments(c.getString(13)),
                    hlsTotalSegments = c.getInt(14),
                    hlsDoneSegments = c.getInt(15),
                    isPrivate = c.getInt(16) != 0,
                    isVaultFile = c.getInt(17) != 0,
                    createdAt = c.getLong(18)
                )
            }
        }
        return out
    }

    fun upsertDownload(item: DownloadItem) {
        val cv = ContentValues().apply {
            put("id", item.id)
            put("url", item.url)
            put("file_name", item.fileName)
            put("save_path", item.savePath)
            put("media_type", item.mediaType.name)
            put("total_bytes", item.totalBytes)
            put("downloaded_bytes", item.downloadedBytes)
            put("speed_bytes_per_sec", item.speedBytesPerSec)
            put("eta_seconds", item.etaSeconds)
            put("thread_count", item.threadCount)
            put("status", item.status.name)
            put("error_message", item.errorMessage)
            put("headers_json", item.headersJson)
            put("segments_json", encodeSegments(item.segments))
            put("hls_total_segments", item.hlsTotalSegments)
            put("hls_done_segments", item.hlsDoneSegments)
            put("is_private", if (item.isPrivate) 1 else 0)
            put("is_vault_file", if (item.isVaultFile) 1 else 0)
            put("created_at", item.createdAt)
        }
        writableDatabase.insertWithOnConflict("downloads", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun deleteDownload(id: String) {
        writableDatabase.delete("downloads", "id = ?", arrayOf(id))
    }

    fun markActiveAsPausedOnStartup() {
        val cv = ContentValues().apply {
            put("status", DownloadStatus.PAUSED.name)
            put("speed_bytes_per_sec", 0L)
            put("eta_seconds", -1L)
        }
        writableDatabase.update(
            "downloads",
            cv,
            "status IN (?, ?, ?, ?)",
            arrayOf(
                DownloadStatus.QUEUED.name,
                DownloadStatus.PROBING.name,
                DownloadStatus.DOWNLOADING.name,
                DownloadStatus.MERGING.name
            )
        )
    }

    private fun encodeSegments(segments: List<SegmentProgress>): String {
        val arr = JSONArray()
        for (s in segments) {
            arr.put(
                JSONObject().apply {
                    put("i", s.index)
                    put("s", s.startByte)
                    put("e", s.endByte)
                    put("d", s.downloadedBytes)
                }
            )
        }
        return arr.toString()
    }

    private fun decodeSegments(json: String?): List<SegmentProgress> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            List(arr.length()) { idx ->
                val obj = arr.getJSONObject(idx)
                SegmentProgress(
                    index = obj.getInt("i"),
                    startByte = obj.getLong("s"),
                    endByte = obj.getLong("e"),
                    downloadedBytes = obj.getLong("d")
                )
            }
        }.getOrDefault(emptyList())
    }

    companion object {
        private const val DB_NAME = "zeebrowser.db"
        private const val DB_VERSION = 3
    }
}
