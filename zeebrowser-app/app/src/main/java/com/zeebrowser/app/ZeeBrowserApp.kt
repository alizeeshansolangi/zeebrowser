package com.zeebrowser.app

import android.app.Application
import com.zeebrowser.app.data.BrowserDatabase
import com.zeebrowser.app.data.BrowserPrefs
import com.zeebrowser.app.data.DiagnosticLogger
import com.zeebrowser.app.download.DownloadOrchestrator

class ZeeBrowserApp : Application() {

    val database: BrowserDatabase by lazy { BrowserDatabase(this) }
    val prefs: BrowserPrefs by lazy { BrowserPrefs(this) }
    val downloadOrchestrator: DownloadOrchestrator by lazy {
        DownloadOrchestrator(this, database, prefs)
    }

    override fun onCreate() {
        super.onCreate()
        DiagnosticLogger.init(this)
    }
}
