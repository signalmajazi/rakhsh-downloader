package ir.rakhsh.dl.ui.browser

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.DownloadListener
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FindInPage
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import ir.rakhsh.dl.R
import ir.rakhsh.dl.ui.components.IconTile
import ir.rakhsh.dl.ui.components.SoftIconButton
import ir.rakhsh.dl.ui.components.SoftPrimaryButton
import ir.rakhsh.dl.ui.components.SoftSmallButton
import ir.rakhsh.dl.util.resourceFormat

/** What the browser captured from a click that the engine can actually fetch. */
data class CapturedLink(
    val url: String,
    val userAgent: String?,
    val mimeType: String?,
    val contentLength: Long,
    val contentDisposition: String?,
)

/**
 * The in-app browser. It is not meant to replace Chrome: it stands between the user and a
 * page so any file — a plain link, a video stream, an attachment — lands in the download
 * engine with the right name instead of opening as a page.
 */
@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BrowserScreen(
    initialUrl: String,
    onCapture: (CapturedLink) -> Unit,
) {
    val context = LocalContext.current
    val store = remember { BrowserStore(context) }
    val clipboard = LocalClipboardManager.current

    var address by remember { mutableStateOf(initialUrl) }
    var addressFocused by remember { mutableStateOf(false) }
    var currentUrl by remember { mutableStateOf("") }
    var pageTitle by remember { mutableStateOf("") }
    var progress by remember { mutableIntStateOf(0) }
    var canGoBack by remember { mutableStateOf(false) }
    var canGoForward by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf<String?>(null) }

    var desktopMode by remember { mutableStateOf(false) }
    var blockImages by remember { mutableStateOf(false) }
    var textZoom by remember { mutableIntStateOf(100) }

    val detected = remember { mutableStateListOf<DetectedLink>() }
    var showMedia by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var linkMenu by remember { mutableStateOf<String?>(null) }

    var findOpen by remember { mutableStateOf(false) }
    var findQuery by remember { mutableStateOf("") }
    var findActive by remember { mutableIntStateOf(0) }
    var findTotal by remember { mutableIntStateOf(0) }

    var fullscreenView by remember { mutableStateOf<View?>(null) }
    var fullscreenCallback by remember { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }

    var fileCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    var popupUrl by remember { mutableStateOf<String?>(null) }
    var homeVersion by remember { mutableIntStateOf(0) }
    var engine by remember { mutableStateOf(store.engine) }
    var incognito by remember { mutableStateOf(store.incognito) }

    val fileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val callback = fileCallback ?: return@rememberLauncherForActivityResult
        fileCallback = null
        val uris = if (result.resultCode == android.app.Activity.RESULT_OK) {
            val data = result.data
            if (data == null) {
                callback.onReceiveValue(null)
                return@rememberLauncherForActivityResult
            }
            val list = data.clipData
            when {
                list != null -> Array(list.itemCount) { list.getItemAt(it).uri }
                data.data != null -> arrayOf(data.data!!)
                else -> null
            }
        } else {
            null
        }
        callback.onReceiveValue(uris)
    }

    val webView = remember {
        WebView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                loadWithOverviewMode = true
                useWideViewPort = true
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                mediaPlaybackRequiresUserGesture = true
                builtInZoomControls = true
                displayZoomControls = false
                setSupportMultipleWindows(true)
                javaScriptCanOpenWindowsAutomatically = false
                setGeolocationEnabled(false)
                allowFileAccess = false
                allowContentAccess = false
            }
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
        }
    }

    /** Disposable sink so window.open / target=_blank has somewhere to land. */
    val popupView = remember {
        WebView(context).apply {
            settings.javaScriptEnabled = true
            // The popup helper runs with the same restrictions as the main view: it exists
            // only to read the URL a page tried to open in a new window.
            settings.apply {
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                allowFileAccess = false
                allowContentAccess = false
                javaScriptCanOpenWindowsAutomatically = false
                setGeolocationEnabled(false)
            }
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    val url = request.url.toString()
                    val scheme = runCatching { request.url.scheme }.getOrNull().orEmpty().lowercase()
                    // Only real web links may take over the tab; every other scheme is dropped
                    // instead of being handed to another app.
                    if (scheme == "http" || scheme == "https") {
                        popupUrl = url
                    }
                    return true
                }
            }
        }
    }

    // The page must be able to reach the engine without the screen knowing about it.
    val captureRef = remember { mutableStateOf(onCapture) }
    captureRef.value = onCapture

    val openExternal: (String) -> Unit = remember(context) { { url -> openExternally(context, url) } }

    fun go(target: String) {
        if (!isSafeBrowserUrl(target)) return
        loadError = null
        currentUrl = target
        address = target
        webView.loadUrl(target)
    }

    fun goHome() {
        webView.stopLoading()
        webView.loadUrl("about:blank")
        currentUrl = ""
        address = ""
        pageTitle = ""
        progress = 0
        loading = false
        loadError = null
        detected.clear()
        homeVersion++
    }

    // A link tapped inside a popup (or opened by the page itself) takes over this tab.
    LaunchedEffect(popupUrl) {
        val target = popupUrl ?: return@LaunchedEffect
        popupUrl = null
        if (looksLikeFile(target)) {
            captureRef.value(CapturedLink(target, webView.settings.userAgentString, null, -1, null))
        } else {
            go(target)
        }
    }

    remember(webView) {
        webView.webViewClient = object : WebViewClient() {

            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                val value = url.orEmpty()
                if (value == "about:blank") return
                currentUrl = value
                if (!addressFocused) address = value
                progress = 5
                loading = true
                loadError = null
                canGoBack = view.canGoBack()
                canGoForward = view.canGoForward()
                detected.clear()
            }

            override fun onPageFinished(view: WebView, url: String?) {
                val value = url.orEmpty()
                if (value.isBlank() || value == "about:blank") return
                currentUrl = value
                if (!addressFocused) address = value
                canGoBack = view.canGoBack()
                canGoForward = view.canGoForward()
                loading = false
                progress = 100
                store.recordVisit(value, pageTitle)
                homeVersion++
            }

            override fun onReceivedError(
                view: WebView,
                request: WebResourceRequest,
                error: WebResourceError,
            ) {
                if (!request.isForMainFrame) return
                loading = false
                progress = 0
                loadError = error.description?.toString()
            }

            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest,
            ): Boolean {
                val url = request.url.toString()
                val scheme = runCatching { request.url.scheme }.getOrNull().orEmpty().lowercase()
                // The view may only ever render http(s) and its own blank document. file:,
                // content:, data:, javascript: and intent: are never loaded and never leave
                // the app unless the external allowlist explicitly accepts them.
                if (scheme != "http" && scheme != "https") {
                    if (url != "about:blank") openExternal(url)
                    return true
                }
                // A direct file link has nothing to render, so hand it to the engine instead.
                if (looksLikeFile(url)) {
                    captureRef.value(CapturedLink(url, view.settings.userAgentString, null, -1, null))
                    return true
                }
                return false
            }

            override fun shouldInterceptRequest(
                view: WebView,
                request: WebResourceRequest,
            ): WebResourceResponse? {
                // Runs on a WebView thread: only a cheap check here, the UI update is posted.
                if (request.isForMainFrame) return null
                val url = request.url.toString()
                if (url.startsWith("blob:") || url.startsWith("data:")) return null
                val kind = classifyLink(url) ?: return null
                if (url.contains("favicon", ignoreCase = true)) return null
                view.post {
                    if (detected.none { it.url == url } && detected.size < DETECTED_LIMIT) {
                        detected.add(DetectedLink(url, kind))
                    }
                }
                return null
            }
        }

        webView.webChromeClient = object : WebChromeClient() {

            override fun onProgressChanged(view: WebView, newProgress: Int) {
                progress = newProgress
                if (newProgress >= 100) loading = false
            }

            override fun onReceivedTitle(view: WebView, title: String?) {
                pageTitle = title.orEmpty()
            }

            override fun onCreateWindow(
                view: WebView,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: android.os.Message,
            ): Boolean {
                // A page must not be able to open windows on its own: popups (ads, redirect
                // chains) are only read when the user tapped something that opened them.
                if (!isUserGesture) return false
                val transport = resultMsg.obj as? WebView.WebViewTransport ?: return false
                transport.webView = popupView
                resultMsg.sendToTarget()
                return true
            }

            override fun onShowCustomView(view: View, callback: WebChromeClient.CustomViewCallback) {
                fullscreenCallback = callback
                fullscreenView = view
            }

            override fun onHideCustomView() {
                fullscreenView = null
                fullscreenCallback?.onCustomViewHidden()
                fullscreenCallback = null
            }

            override fun onShowFileChooser(
                view: WebView,
                callback: ValueCallback<Array<Uri>>,
                params: WebChromeClient.FileChooserParams?,
            ): Boolean {
                fileCallback?.onReceiveValue(null)
                fileCallback = callback
                val types = params?.acceptTypes?.filter { it.isNotBlank() } ?: emptyList()
                val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = when {
                        types.isEmpty() || types.any { it == "*/*" } -> "*/*"
                        else -> types.first()
                    }
                    if (types.size > 1 && types.none { it == "*/*" }) {
                        putExtra(Intent.EXTRA_MIME_TYPES, types.toTypedArray())
                    }
                    if (params?.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE) {
                        putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                    }
                }
                val started = runCatching { fileLauncher.launch(intent) }.isSuccess
                if (!started) {
                    fileCallback = null
                    callback.onReceiveValue(null)
                }
                return started
            }
        }

        webView.setFindListener { total, active, _ ->
            findTotal = total
            findActive = active
        }

        webView.setDownloadListener(
            DownloadListener { url, userAgent, disposition, mimeType, contentLength ->
                captureRef.value(
                    CapturedLink(
                        url = url,
                        userAgent = userAgent,
                        mimeType = mimeType,
                        contentLength = contentLength,
                        contentDisposition = disposition,
                    ),
                )
            },
        )

        // Long-press on a link or image: our own menu instead of the WebView default.
        webView.setOnLongClickListener { view ->
            val result = (view as? WebView)?.hitTestResult
            val url = when (result?.type) {
                WebView.HitTestResult.SRC_ANCHOR_TYPE,
                WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE,
                WebView.HitTestResult.IMAGE_TYPE,
                -> result.extra
                else -> null
            }
            if (url.isNullOrBlank()) {
                false
            } else {
                linkMenu = url
                true
            }
        }
        true
    }

    val mobileAgent = remember { webView.settings.userAgentString }

    // Text zoom and image blocking apply instantly; desktop mode needs a reload.
    LaunchedEffect(textZoom) { webView.settings.textZoom = textZoom }
    // Incognito browsing should not leave page resources in WebView's disk cache either.
    LaunchedEffect(incognito) {
        val mode = if (incognito) WebSettings.LOAD_NO_CACHE else WebSettings.LOAD_DEFAULT
        webView.settings.cacheMode = mode
        popupView.settings.cacheMode = mode
    }
    LaunchedEffect(blockImages) { webView.settings.blockNetworkImage = blockImages }
    LaunchedEffect(desktopMode) {
        webView.settings.userAgentString = if (desktopMode) DESKTOP_AGENT else mobileAgent
        if (currentUrl.isNotBlank()) webView.reload()
    }

    LaunchedEffect(Unit) {
        // Re-entering the tab restores the page the user left, not a blank start.
        val restore = initialUrl.ifBlank { BrowserSession.url }
        if (currentUrl.isBlank() && restore.isNotBlank()) {
            pageTitle = BrowserSession.title
            address = restore
            go(restore)
        }
    }

    DisposableEffect(webView) {
        onDispose {
            // Switching bottom tabs destroys this screen; keep the address so the page comes back.
            BrowserSession.url = if (currentUrl != "about:blank") currentUrl else ""
            BrowserSession.title = pageTitle
            runCatching { CookieManager.getInstance().flush() }
            runCatching {
                webView.stopLoading()
                webView.loadUrl("about:blank")
                webView.destroy()
            }
            runCatching { popupView.destroy() }
        }
    }

    BackHandler(enabled = canGoBack) {
        if (webView.canGoBack()) webView.goBack()
    }
    BackHandler(enabled = findOpen) {
        findOpen = false
        findQuery = ""
        webView.clearMatches()
    }
    BackHandler(enabled = fullscreenView != null) {
        val callback = fullscreenCallback
        fullscreenView = null
        callback?.onCustomViewHidden()
        fullscreenCallback = null
    }

    val hasPage = currentUrl.isNotBlank() && currentUrl != "about:blank"

    Scaffold(
                containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background.copy(alpha = 0.72f))
                    .statusBarsPadding()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                AddressRow(
                    address = address,
                    onAddressChange = { address = it },
                    onFocusChange = { addressFocused = it },
                    onGo = {
                        val target = normalizeUrl(address, engine)
                        if (target != null) {
                            addressFocused = false
                            address = target
                            go(target)
                        }
                    },
                    canGoBack = canGoBack,
                    canGoForward = canGoForward,
                    loading = loading,
                    hasPage = hasPage,
                    onBack = { if (webView.canGoBack()) webView.goBack() },
                    onForward = { if (webView.canGoForward()) webView.goForward() },
                    onReload = {
                        if (progress in 1..99) webView.stopLoading() else {
                            if (hasPage) webView.reload() else goHome()
                        }
                    },
                    onMenu = { menuOpen = true },
                )

                if (progress in 1..99) {
                    LinearProgressIndicator(
                        progress = { progress / 100f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp),
                    )
                }

                if (findOpen) {
                    FindBar(
                        query = findQuery,
                        onChange = {
                            findQuery = it
                            if (it.isBlank()) {
                                webView.clearMatches()
                                findTotal = 0
                                findActive = 0
                            } else {
                                webView.findAllAsync(it)
                            }
                        },
                        active = findActive,
                        total = findTotal,
                        onPrev = { webView.findNext(false) },
                        onNext = { webView.findNext(true) },
                        onClose = {
                            findOpen = false
                            findQuery = ""
                            webView.clearMatches()
                        },
                    )
                }
            }

            // Anchored to the top-end corner so it drops under the menu button in both layouts.
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopEnd) {
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.browser_menu_home)) },
                        leadingIcon = { Icon(Icons.Rounded.Home, contentDescription = null) },
                        onClick = { menuOpen = false; goHome() },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.browser_menu_download)) },
                        leadingIcon = { Icon(Icons.Rounded.Download, contentDescription = null) },
                        enabled = hasPage,
                        onClick = {
                            menuOpen = false
                            captureRef.value(
                                CapturedLink(currentUrl, webView.settings.userAgentString, null, -1, null),
                            )
                        },
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                stringResource(
                                    if (hasPage && store.isBookmarked(currentUrl)) {
                                        R.string.browser_menu_bookmark_remove
                                    } else {
                                        R.string.browser_menu_bookmark_add
                                    },
                                ),
                            )
                        },
                        leadingIcon = {
                            Icon(
                                if (hasPage && store.isBookmarked(currentUrl)) Icons.Rounded.Bookmark
                                else Icons.Rounded.BookmarkBorder,
                                contentDescription = null,
                            )
                        },
                        enabled = hasPage,
                        onClick = {
                            menuOpen = false
                            store.toggleBookmark(currentUrl, pageTitle)
                            homeVersion++
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.browser_menu_find)) },
                        leadingIcon = { Icon(Icons.Rounded.FindInPage, contentDescription = null) },
                        enabled = hasPage,
                        onClick = { menuOpen = false; findOpen = true },
                    )
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.browser_menu_copy)) },
                        leadingIcon = { Icon(Icons.Rounded.ContentCopy, contentDescription = null) },
                        enabled = hasPage,
                        onClick = {
                            menuOpen = false
                            clipboard.setText(androidx.compose.ui.text.AnnotatedString(currentUrl))
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.browser_menu_share)) },
                        leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null) },
                        enabled = hasPage,
                        onClick = { menuOpen = false; shareUrl(context, currentUrl) },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.browser_menu_external)) },
                        leadingIcon = { Icon(Icons.Rounded.OpenInNew, contentDescription = null) },
                        enabled = hasPage,
                        onClick = { menuOpen = false; openExternal(currentUrl) },
                    )
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.browser_menu_desktop)) },
                        leadingIcon = {
                            Icon(
                                Icons.Rounded.DesktopWindows,
                                contentDescription = null,
                                tint = if (desktopMode) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                        onClick = { menuOpen = false; desktopMode = !desktopMode },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.browser_menu_incognito)) },
                        leadingIcon = {
                            Icon(
                                Icons.Rounded.VisibilityOff,
                                contentDescription = null,
                                tint = if (incognito) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                        onClick = {
                            menuOpen = false
                            incognito = !incognito
                            store.incognito = incognito
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.browser_menu_no_images)) },
                        leadingIcon = {
                            Icon(
                                Icons.Rounded.Image,
                                contentDescription = null,
                                tint = if (blockImages) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                        onClick = { menuOpen = false; blockImages = !blockImages },
                    )
                    DropdownMenuItem(
                        text = { Text(resourceFormat(R.string.browser_menu_text_size, textZoom)) },
                        leadingIcon = { Icon(Icons.Rounded.Language, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            textZoom = when {
                                textZoom >= 150 -> 80
                                else -> textZoom + 20
                            }
                        },
                    )
                }
            }
        },
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            AndroidView(factory = { webView }, modifier = Modifier.fillMaxSize())

            if (detected.isNotEmpty() && hasPage) {
                DetectedChip(
                    count = detected.size,
                    onOpen = { showMedia = true },
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(12.dp),
                )
            }

            if (!hasPage) {
                key(homeVersion) {
                    BrowserHome(
                        store = store,
                        engine = engine,
                        onEngineChange = {
                            engine = it
                            store.engine = it
                        },
                        onNavigate = { target ->
                            val url = normalizeUrl(target, engine)
                            if (url != null) {
                                address = url
                                go(url)
                            }
                        },
                        onPaste = {
                            val text = clipboard.getText()?.text?.trim().orEmpty()
                            if (text.isNotBlank()) {
                                val url = normalizeUrl(text, engine)
                                if (url != null) {
                                    address = url
                                    go(url)
                                }
                            }
                        },
                        onClearHistory = {
                            store.clearHistory()
                            homeVersion++
                        },
                        onRemove = {
                            store.removeHistory(it)
                            homeVersion++
                        },
                    )
                }
            }

            if (loadError != null) {
                ErrorPanel(
                    message = loadError.orEmpty(),
                    onRetry = { if (currentUrl.isNotBlank()) go(currentUrl) else goHome() },
                    onExternal = { openExternal(currentUrl) },
                    modifier = Modifier.fillMaxSize(),
                )
            }

            fullscreenView?.let { view ->
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black),
                ) {
                    AndroidView(
                        factory = { view },
                        modifier = Modifier.fillMaxSize(),
                    )
                    SoftIconButton(
                        onClick = {
                            val callback = fullscreenCallback
                            fullscreenView = null
                            callback?.onCustomViewHidden()
                            fullscreenCallback = null
                        },
                        icon = Icons.Rounded.Close,
                        contentDescription = null,
                        size = 38.dp,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .statusBarsPadding()
                            .padding(8.dp),
                    )
                }
            }
        }
    }

    if (showMedia) {
        ModalBottomSheet(
            onDismissRequest = { showMedia = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            MediaSheet(
                links = detected,
                onDownload = { link ->
                    showMedia = false
                    captureRef.value(
                        CapturedLink(link.url, webView.settings.userAgentString, null, -1, null),
                    )
                },
                onDownloadAll = {
                    showMedia = false
                    detected.forEach { link ->
                        captureRef.value(
                            CapturedLink(link.url, webView.settings.userAgentString, null, -1, null),
                        )
                    }
                },
            )
        }
    }

    linkMenu?.let { url ->
        ModalBottomSheet(
            onDismissRequest = { linkMenu = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(bottom = 16.dp),
            ) {
                Text(
                    text = url,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                )
                SheetAction(Icons.Rounded.Download, stringResource(R.string.browser_sheet_download)) {
                    linkMenu = null
                    captureRef.value(CapturedLink(url, webView.settings.userAgentString, null, -1, null))
                }
                SheetAction(Icons.Rounded.OpenInNew, stringResource(R.string.browser_sheet_open)) {
                    linkMenu = null
                    go(url)
                }
                SheetAction(Icons.Rounded.ContentCopy, stringResource(R.string.browser_sheet_copy)) {
                    linkMenu = null
                    clipboard.setText(androidx.compose.ui.text.AnnotatedString(url))
                }
                SheetAction(Icons.Rounded.Share, stringResource(R.string.browser_sheet_share)) {
                    linkMenu = null
                    shareUrl(context, url)
                }
                SheetAction(Icons.Rounded.DesktopWindows, stringResource(R.string.browser_sheet_external)) {
                    linkMenu = null
                    openExternal(url)
                }
            }
        }
    }
}

@Composable
private fun AddressRow(
    address: String,
    onAddressChange: (String) -> Unit,
    onFocusChange: (Boolean) -> Unit,
    onGo: () -> Unit,
    canGoBack: Boolean,
    canGoForward: Boolean,
    loading: Boolean,
    hasPage: Boolean,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onReload: () -> Unit,
    onMenu: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        SoftIconButton(
            onClick = onBack,
            icon = Icons.Rounded.ArrowBack,
            contentDescription = stringResource(R.string.browser_back),
            enabled = canGoBack,
            size = 38.dp,
            tint = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.width(6.dp))

        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
            border = androidx.compose.foundation.BorderStroke(
                1.dp,
                MaterialTheme.colorScheme.outlineVariant,
            ),
            modifier = Modifier.weight(1f),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val icon = when {
                    !hasPage -> Icons.Rounded.Search
                    address.startsWith("https://") -> Icons.Rounded.Lock
                    else -> Icons.Rounded.Language
                }
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier
                        .padding(start = 12.dp)
                        .size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextField(
                    value = address,
                    onValueChange = onAddressChange,
                    placeholder = {
                        Text(
                            stringResource(R.string.browser_address_hint),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Go,
                    ),
                    keyboardActions = KeyboardActions(onGo = { onGo() }),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        disabledContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        disabledIndicatorColor = Color.Transparent,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .onFocusChanged { onFocusChange(it.isFocused) },
                )
            }
        }

        // Only takes space once there is somewhere to go forward to.
        if (canGoForward) {
            Spacer(Modifier.width(6.dp))
            SoftIconButton(
                onClick = onForward,
                icon = Icons.Rounded.ArrowForward,
                contentDescription = stringResource(R.string.browser_forward),
                size = 38.dp,
            )
        }

        Spacer(Modifier.width(6.dp))
        SoftIconButton(
            onClick = onReload,
            icon = if (loading) Icons.Rounded.Close else Icons.Rounded.Refresh,
            contentDescription = stringResource(R.string.browser_reload),
            size = 38.dp,
        )

        Spacer(Modifier.width(6.dp))
        SoftIconButton(
            onClick = onMenu,
            icon = Icons.Rounded.MoreVert,
            contentDescription = stringResource(R.string.action_more),
            size = 38.dp,
        )
    }
}

@Composable
private fun FindBar(
    query: String,
    onChange: (String) -> Unit,
    active: Int,
    total: Int,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        ) {
            Icon(
                Icons.Rounded.FindInPage,
                contentDescription = null,
                modifier = Modifier
                    .padding(start = 12.dp)
                    .size(18.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextField(
                value = query,
                onValueChange = onChange,
                placeholder = {
                    Text(stringResource(R.string.browser_find_hint), style = MaterialTheme.typography.bodySmall)
                },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
                modifier = Modifier.weight(1f),
            )
            if (query.isNotBlank()) {
                Text(
                    text = if (total == 0) "0 / 0" else "${active + 1} / $total",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SoftIconButton(
                    onClick = onPrev,
                    icon = Icons.Rounded.KeyboardArrowUp,
                    contentDescription = null,
                    size = 32.dp,
                    enabled = total > 1,
                )
                SoftIconButton(
                    onClick = onNext,
                    icon = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = null,
                    size = 32.dp,
                    enabled = total > 1,
                )
            }
            SoftIconButton(
                onClick = onClose,
                icon = Icons.Rounded.Close,
                contentDescription = null,
                size = 32.dp,
            )
        }
    }
}

@Composable
private fun DetectedChip(
    count: Int,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.primary,
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
        ),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        modifier = modifier.clickable(onClick = onOpen),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            Icon(
                Icons.Rounded.Download,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = resourceFormat(R.string.browser_detected, count),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onPrimary,
            )
        }
    }
}

@Composable
private fun MediaSheet(
    links: List<DetectedLink>,
    onDownload: (DetectedLink) -> Unit,
    onDownloadAll: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .navigationBarsPadding(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 4.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.browser_detected_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = resourceFormat(R.string.browser_detected_body, links.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (links.size > 1) {
                SoftSmallButton(
                    text = stringResource(R.string.browser_download_all),
                    onClick = onDownloadAll,
                    height = 36.dp,
                )
            }
        }
        LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
            items(links, key = { it.url }) { link ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onDownload(link) }
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                ) {
                    IconTile(
                        icon = kindIcon(link.kind),
                        tint = MaterialTheme.colorScheme.primary,
                        size = 38.dp,
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = link.name,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = kindLabel(link.kind),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(
                        Icons.Rounded.Download,
                        contentDescription = stringResource(R.string.browser_sheet_download),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun SheetAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(16.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun ErrorPanel(
    message: String,
    onRetry: () -> Unit,
    onExternal: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
        ) {
            Icon(
                Icons.Rounded.ErrorOutline,
                contentDescription = null,
                modifier = Modifier.size(56.dp),
                tint = MaterialTheme.colorScheme.error,
            )
            Spacer(Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.browser_error_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SoftPrimaryButton(
                    text = stringResource(R.string.action_retry),
                    onClick = onRetry,
                    height = 44.dp,
                )
                SoftSmallButton(
                    text = stringResource(R.string.browser_open_external),
                    onClick = onExternal,
                    height = 44.dp,
                )
            }
        }
    }
}

@Composable
private fun kindIcon(kind: LinkKind): ImageVector = when (kind) {
    LinkKind.VIDEO, LinkKind.HLS, LinkKind.DASH -> Icons.Rounded.Movie
    LinkKind.AUDIO -> Icons.Rounded.MusicNote
    LinkKind.IMAGE -> Icons.Rounded.Image
    LinkKind.ARCHIVE -> Icons.Rounded.FolderZip
    LinkKind.APP -> Icons.Rounded.Android
    LinkKind.DOCUMENT -> Icons.Rounded.Description
    LinkKind.OTHER -> Icons.Rounded.Star
}

@Composable
private fun kindLabel(kind: LinkKind): String = when (kind) {
    LinkKind.VIDEO -> stringResource(R.string.kind_video)
    LinkKind.HLS -> stringResource(R.string.kind_hls)
    LinkKind.DASH -> stringResource(R.string.kind_dash)
    LinkKind.AUDIO -> stringResource(R.string.kind_audio)
    LinkKind.IMAGE -> stringResource(R.string.kind_image)
    LinkKind.ARCHIVE -> stringResource(R.string.kind_archive)
    LinkKind.APP -> stringResource(R.string.kind_app)
    LinkKind.DOCUMENT -> stringResource(R.string.kind_document)
    LinkKind.OTHER -> stringResource(R.string.kind_other)
}

/** Accepts a bare host, adds https, and turns plain words into a search. */
internal fun normalizeUrl(raw: String, engine: SearchEngine = SearchEngine.GOOGLE): String? {
    val text = raw.trim()
    if (text.isEmpty()) return null
    // An address bar entry must never open a local file or run script: those schemes are
    // refused instead of being turned into a search query either.
    if (isBlockedUrlScheme(text)) return null
    fun query() = engine.template.replace("%s", encodeQuery(text))
    return when {
        text.startsWith("http://", ignoreCase = true) ||
            text.startsWith("https://", ignoreCase = true) -> text

        text.contains(' ') -> query()
        text.contains('.') && !text.contains('/') -> "https://$text"
        text.contains('.') -> "https://$text"
        else -> query()
    }
}

/** Percent-encodes a search query; spaces become %20 like the browser address field. */
private fun encodeQuery(text: String): String =
    java.net.URLEncoder.encode(text, "UTF-8").replace("+", "%20")

/**
 * Extracts the scheme of [url] with the same tolerance browsers use: leading spaces and
 * control characters are ignored, and a scheme must be a letter followed by letters, digits,
 * `+`, `-` or `.` up to the colon. Returns lower-case or null when there is no scheme.
 */
internal fun urlScheme(url: String): String? {
    var i = 0
    while (i < url.length && url[i] <= ' ') i++
    val start = i
    while (i < url.length) {
        val c = url[i]
        if (c == ':') {
            return if (i > start) url.substring(start, i).lowercase() else null
        }
        val letter = c in 'a'..'z' || c in 'A'..'Z'
        val rest = c in '0'..'9' || c == '+' || c == '-' || c == '.'
        if (!(letter || (i > start && rest))) return null
        i++
    }
    return null
}

private const val DETECTED_LIMIT = 60

private const val DESKTOP_AGENT =
    "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) " +
        "Chrome/124.0.0.0 Safari/537.36"

/** Only real web pages may be loaded into the browser view. */
internal fun isSafeBrowserUrl(url: String): Boolean {
    val scheme = urlScheme(url)
    return scheme == "http" || scheme == "https"
}

/** Local or executable schemes that must never be loaded or turned into a search query. */
internal fun isBlockedUrlScheme(url: String): Boolean =
    urlScheme(url) in BLOCKED_SCHEMES

private val BLOCKED_SCHEMES = setOf(
    "file", "content", "javascript", "data", "about", "intent", "blob", "vbscript",
)

private val FILE_EXTENSIONS = setOf(
    "zip", "rar", "7z", "tar", "gz", "apk", "apks", "xapk", "exe", "msi",
    // Streaming manifests: the engine handles these, so they must not open as a page.
    "m3u8", "mpd",
    "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "epub",
    "mp4", "mkv", "avi", "mov", "webm", "flv", "ts", "m4v",
    "mp3", "m4a", "ogg", "opus", "wav", "flac", "aac",
    "jpg", "jpeg", "png", "gif", "webp", "iso", "dmg",
)

/** A web link that ends in a known file extension is treated as a download, not a page. */
internal fun looksLikeFile(url: String): Boolean {
    if (!isSafeBrowserUrl(url)) return false
    val path = url.substringBefore('#').substringBefore('?')
    val extension = path.substringAfterLast('.', "").lowercase()
    return extension in FILE_EXTENSIONS
}

private fun shareUrl(context: android.content.Context, url: String) {
    if (url.isBlank()) return
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, url)
    }
    runCatching {
        context.startActivity(Intent.createChooser(intent, null))
    }
}

/** Schemes a web page is allowed to hand over to another app. */
private val EXTERNAL_SCHEMES = setOf(
    "http", "https", "mailto", "tel", "sms", "magnet", "market", "tg", "whatsapp",
)

private fun openExternally(context: android.content.Context, url: String) {
    if (url.isBlank()) return
    val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return
    val scheme = uri.scheme?.lowercase().orEmpty()
    // Never forward intent:, file:, content:, data: or javascript: to the system: a page must
    // not be able to launch arbitrary components or probe local files through this path.
    if (scheme !in EXTERNAL_SCHEMES) return
    val intent = Intent(Intent.ACTION_VIEW, uri)
    runCatching { context.startActivity(intent) }
}
