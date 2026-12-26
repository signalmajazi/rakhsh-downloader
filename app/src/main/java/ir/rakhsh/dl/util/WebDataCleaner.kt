package ir.rakhsh.dl.util

import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView

/**
 * Wipes what the in-app browser keeps on disk: WebView's HTTP cache, cookies and site
 * storage. Without this the "clear browser data" action only emptied our own history
 * and bookmarks while WebView's cache kept growing in the app's data folder.
 *
 * Must be called on the main thread (WebView construction requires a Looper).
 */
object WebDataCleaner {

    /** Clears only WebView's HTTP cache; cookies and site data are kept. */
    fun clearHttpCache(context: Context) {
        runCatching {
            val probe = WebView(context)
            probe.clearCache(true)
            probe.destroy()
        }
    }

    /** Clears the HTTP cache, cookies and site storage as well as form/history state. */
    fun clear(context: Context) {
        runCatching {
            val probe = WebView(context)
            probe.clearCache(true)
            probe.clearHistory()
            probe.clearFormData()
            probe.destroy()
        }
        runCatching { WebStorage.getInstance().deleteAllData() }
        runCatching { CookieManager.getInstance().removeAllCookies(null) }
        runCatching { CookieManager.getInstance().flush() }
    }
}
