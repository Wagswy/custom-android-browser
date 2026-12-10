package com.wagswy.custombrowser

import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.os.Message
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.PermissionRequest
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import org.json.JSONArray
import org.json.JSONObject

class MainActivity : AppCompatActivity() {

    private data class BrowserTab(
        val webView: WebView,
        val isIncognito: Boolean,
        var title: String = "New Tab",
        var url: String = "",
        var desktopMode: Boolean = false
    )

    private data class SearchEngineSpec(
        val authority: String,
        val path: String,
        val queryParam: String
    )

    private val tabs = mutableListOf<BrowserTab>()
    private var currentTabIndex = -1

    private lateinit var rootContainer: FrameLayout
    private lateinit var mainLayout: LinearLayout
    private lateinit var topBar: LinearLayout
    private lateinit var statusIcon: TextView
    private lateinit var urlBar: EditText
    private lateinit var reloadBtn: TextView
    private lateinit var progressBar: ProgressBar
    private lateinit var findBar: LinearLayout
    private lateinit var findInput: EditText
    private lateinit var findCountText: TextView
    private lateinit var swipeRefresh: SwipeRefreshLayout
    private lateinit var webViewContainer: FrameLayout
    private lateinit var bottomBar: LinearLayout
    private lateinit var backBtn: TextView
    private lateinit var forwardBtn: TextView
    private lateinit var homeBtn: TextView
    private lateinit var tabsBtn: TextView
    private lateinit var menuBtn: TextView
    private lateinit var fullscreenContainer: FrameLayout

    private var customView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null
    private var filePathCallback: ValueCallback<Array<Uri>>? = null

    private val prefs by lazy { getSharedPreferences("browser_prefs", Context.MODE_PRIVATE) }

    private val searchEngines = linkedMapOf(
        "Google" to SearchEngineSpec("www.google.com", "search", "q"),
        "DuckDuckGo" to SearchEngineSpec("duckduckgo.com", "", "q"),
        "Bing" to SearchEngineSpec("www.bing.com", "search", "q"),
        "Brave" to SearchEngineSpec("search.brave.com", "search", "q"),
        "Yahoo" to SearchEngineSpec("search.yahoo.com", "search", "p")
    )

    private val desktopUserAgent =
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

    private val fileChooserLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uris = WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data)
        filePathCallback?.onReceiveValue(uris)
        filePathCallback = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyDarkModeSetting()
        buildUi()
        setupBackNavigation()

        val initialUrl = intent?.dataString ?: getHomepage()
        createTab(initialUrl, incognito = false, switchTo = true)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val url = intent.dataString
        if (!url.isNullOrBlank()) {
            createTab(url, incognito = false, switchTo = true)
        }
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()

    private fun buildUi() {
        rootContainer = FrameLayout(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        mainLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(6), dp(8), dp(6))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(54))
        }

        statusIcon = TextView(this).apply {
            text = "🔒"
            textSize = 14f
            gravity = Gravity.CENTER
            setPadding(dp(6), 0, dp(6), 0)
        }

        urlBar = EditText(this).apply {
            hint = "Search or enter URL"
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            imeOptions = EditorInfo.IME_ACTION_GO
            setSelectAllOnFocus(true)
            textSize = 15f
            setPadding(dp(10), dp(6), dp(10), dp(6))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE) {
                    loadInput(text.toString())
                    hideKeyboard()
                    clearFocus()
                    true
                } else false
            }
        }

        reloadBtn = makeActionText("↻") {
            val wv = activeTab()?.webView ?: return@makeActionText
            if (wv.progress < 100) wv.stopLoading() else wv.reload()
        }

        topBar.addView(statusIcon)
        topBar.addView(urlBar)
        topBar.addView(reloadBtn)

        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(3))
        }

        findBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(4), dp(8), dp(4))
            visibility = View.GONE
            setBackgroundColor(Color.parseColor("#E0E0E0"))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46))
        }

        findInput = EditText(this).apply {
            hint = "Find in page..."
            isSingleLine = true
            textSize = 14f
            setTextColor(Color.BLACK)
            setHintTextColor(Color.DKGRAY)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    val q = s?.toString().orEmpty()
                    val wv = activeTab()?.webView ?: return
                    if (q.isEmpty()) {
                        wv.clearMatches()
                        findCountText.text = "0/0"
                    } else {
                        wv.findAllAsync(q)
                    }
                }
                override fun afterTextChanged(s: Editable?) {}
            })
        }

        findCountText = TextView(this).apply {
            text = "0/0"
            textSize = 12f
            setTextColor(Color.DKGRAY)
            setPadding(dp(6), 0, dp(6), 0)
        }

        findBar.addView(findInput)
        findBar.addView(findCountText)
        findBar.addView(makeActionText("▲") { activeTab()?.webView?.findNext(false) })
        findBar.addView(makeActionText("▼") { activeTab()?.webView?.findNext(true) })
        findBar.addView(makeActionText("✕") { closeFindBar() })

        webViewContainer = FrameLayout(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        swipeRefresh = SwipeRefreshLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            setOnRefreshListener { activeTab()?.webView?.reload() }
            addView(webViewContainer)
        }

        bottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(50))
        }

        backBtn = makeBottomNavBtn("◀") { activeTab()?.webView?.let { if (it.canGoBack()) it.goBack() } }
        forwardBtn = makeBottomNavBtn("▶") { activeTab()?.webView?.let { if (it.canGoForward()) it.goForward() } }
        homeBtn = makeBottomNavBtn("⌂") { loadInput(getHomepage()) }
        tabsBtn = makeBottomNavBtn("[1]") { showTabsDialog() }
        menuBtn = makeBottomNavBtn("⋮") { showMainMenu(it) }

        bottomBar.addView(backBtn)
        bottomBar.addView(forwardBtn)
        bottomBar.addView(homeBtn)
        bottomBar.addView(tabsBtn)
        bottomBar.addView(menuBtn)

        mainLayout.addView(topBar)
        mainLayout.addView(progressBar)
        mainLayout.addView(findBar)
        mainLayout.addView(swipeRefresh)
        mainLayout.addView(bottomBar)

        fullscreenContainer = FrameLayout(this).apply {
            visibility = View.GONE
            setBackgroundColor(Color.BLACK)
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        rootContainer.addView(mainLayout)
        rootContainer.addView(fullscreenContainer)
        setContentView(rootContainer)
    }

    private fun makeActionText(label: String, onClick: (View) -> Unit): TextView =
        TextView(this).apply {
            text = label
            textSize = 18f
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(6), dp(10), dp(6))
            setOnClickListener(onClick)
        }

    private fun makeBottomNavBtn(label: String, onClick: (View) -> Unit): TextView =
        TextView(this).apply {
            text = label
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
            setOnClickListener(onClick)
        }

    private fun activeTab(): BrowserTab? = tabs.getOrNull(currentTabIndex)

    @SuppressLint("SetJavaScriptEnabled")
    private fun createTab(url: String?, incognito: Boolean, switchTo: Boolean): BrowserTab {
        val wv = WebView(this)
        val tab = BrowserTab(webView = wv, isIncognito = incognito)
        configureWebView(tab)
        tabs.add(tab)
        if (switchTo) {
            switchToTab(tabs.lastIndex)
        } else {
            updateToolbarState()
        }
        if (!url.isNullOrBlank()) {
            wv.loadUrl(formatUrlOrSearch(url))
        }
        return tab
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureWebView(tab: BrowserTab) {
        val wv = tab.webView
        wv.layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        wv.settings.apply {
            javaScriptEnabled = isJsEnabled()
            domStorageEnabled = true
            databaseEnabled = !tab.isIncognito
            loadWithOverviewMode = true
            useWideViewPort = true
            builtInZoomControls = true
            displayZoomControls = false
            setSupportZoom(true)
            allowFileAccess = true
            allowContentAccess = true
            mediaPlaybackRequiresUserGesture = false
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            setSupportMultipleWindows(true)
            javaScriptCanOpenWindowsAutomatically = true
            cacheMode = if (tab.isIncognito) WebSettings.LOAD_NO_CACHE else WebSettings.LOAD_DEFAULT
            if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
                WebSettingsCompat.setAlgorithmicDarkeningAllowed(this, isDarkModeEnabled())
            }
        }

        CookieManager.getInstance().setAcceptThirdPartyCookies(wv, !tab.isIncognito)

        wv.setFindListener { activeMatchOrdinal, numberOfMatches, _ ->
            val current = if (numberOfMatches > 0) activeMatchOrdinal + 1 else 0
            findCountText.text = "$current/$numberOfMatches"
        }

        wv.setDownloadListener { downloadUrl, userAgent, contentDisposition, mimeType, _ ->
            startDownload(downloadUrl, userAgent, contentDisposition, mimeType)
        }

        wv.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val uri = request?.url ?: return false
                val scheme = uri.scheme?.lowercase().orEmpty()
                if (scheme == "http" || scheme == "https") return false
                return try {
                    val intent = if (scheme == "intent") {
                        Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME)
                    } else {
                        Intent(Intent.ACTION_VIEW, uri)
                    }
                    startActivity(intent)
                    true
                } catch (_: Exception) {
                    true
                }
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                tab.url = url.orEmpty()
                if (tab == activeTab()) {
                    progressBar.visibility = View.VISIBLE
                    updateToolbarState()
                }
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                tab.url = url.orEmpty()
                tab.title = view?.title?.takeIf { it.isNotBlank() } ?: tab.url
                if (!tab.isIncognito && tab.url.startsWith("http")) {
                    addHistoryEntry(tab.title, tab.url)
                }
                if (tab == activeTab()) {
                    progressBar.visibility = View.GONE
                    swipeRefresh.isRefreshing = false
                    updateToolbarState()
                }
            }
        }

        wv.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                if (tab == activeTab()) {
                    progressBar.progress = newProgress
                    progressBar.visibility = if (newProgress in 1..99) View.VISIBLE else View.GONE
                    reloadBtn.text = if (newProgress < 100) "✕" else "↻"
                }
            }

            override fun onReceivedTitle(view: WebView?, title: String?) {
                if (!title.isNullOrBlank()) {
                    tab.title = title
                }
            }

            override fun onCreateWindow(
                view: WebView?,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message?
            ): Boolean {
                val newTab = createTab(url = null, incognito = tab.isIncognito, switchTo = true)
                val transport = resultMsg?.obj as? WebView.WebViewTransport
                transport?.webView = newTab.webView
                resultMsg?.sendToTarget()
                return true
            }

            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                if (customView != null) {
                    callback?.onCustomViewHidden()
                    return
                }
                customView = view
                customViewCallback = callback
                fullscreenContainer.addView(view)
                fullscreenContainer.visibility = View.VISIBLE
                mainLayout.visibility = View.GONE
            }

            override fun onHideCustomView() {
                customView?.let { fullscreenContainer.removeView(it) }
                customView = null
                fullscreenContainer.visibility = View.GONE
                mainLayout.visibility = View.VISIBLE
                customViewCallback?.onCustomViewHidden()
                customViewCallback = null
            }

            override fun onShowFileChooser(
                webView: WebView?,
                callback: ValueCallback<Array<Uri>>?,
                params: FileChooserParams?
            ): Boolean {
                filePathCallback?.onReceiveValue(null)
                filePathCallback = callback
                return try {
                    val intent = params?.createIntent() ?: Intent(Intent.ACTION_GET_CONTENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "*/*"
                    }
                    fileChooserLauncher.launch(intent)
                    true
                } catch (_: Exception) {
                    filePathCallback = null
                    false
                }
            }

            override fun onGeolocationPermissionsShowPrompt(
                origin: String?,
                callback: GeolocationPermissions.Callback?
            ) {
                AlertDialog.Builder(this@MainActivity)
                    .setTitle("Location Permission")
                    .setMessage("Allow $origin to access your location?")
                    .setPositiveButton("Allow") { _, _ -> callback?.invoke(origin, true, false) }
                    .setNegativeButton("Deny") { _, _ -> callback?.invoke(origin, false, false) }
                    .show()
            }

            override fun onPermissionRequest(request: PermissionRequest?) {
                val req = request ?: return
                AlertDialog.Builder(this@MainActivity)
                    .setTitle("Site Permission")
                    .setMessage("Allow ${req.origin} to access requested device features?")
                    .setPositiveButton("Allow") { _, _ -> req.grant(req.resources) }
                    .setNegativeButton("Deny") { _, _ -> req.deny() }
                    .show()
            }

            override fun onJsAlert(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean {
                AlertDialog.Builder(this@MainActivity)
                    .setMessage(message)
                    .setPositiveButton("OK") { _, _ -> result?.confirm() }
                    .setOnCancelListener { result?.cancel() }
                    .show()
                return true
            }

            override fun onJsConfirm(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean {
                AlertDialog.Builder(this@MainActivity)
                    .setMessage(message)
                    .setPositiveButton("OK") { _, _ -> result?.confirm() }
                    .setNegativeButton("Cancel") { _, _ -> result?.cancel() }
                    .setOnCancelListener { result?.cancel() }
                    .show()
                return true
            }

            override fun onJsPrompt(
                view: WebView?,
                url: String?,
                message: String?,
                defaultValue: String?,
                result: JsPromptResult?
            ): Boolean {
                val input = EditText(this@MainActivity).apply { setText(defaultValue) }
                AlertDialog.Builder(this@MainActivity)
                    .setMessage(message)
                    .setView(input)
                    .setPositiveButton("OK") { _, _ -> result?.confirm(input.text.toString()) }
                    .setNegativeButton("Cancel") { _, _ -> result?.cancel() }
                    .setOnCancelListener { result?.cancel() }
                    .show()
                return true
            }
        }
    }

    private fun switchToTab(index: Int) {
        if (index !in tabs.indices) return
        currentTabIndex = index
        val tab = tabs[index]
        webViewContainer.removeAllViews()
        (tab.webView.parent as? ViewGroup)?.removeView(tab.webView)
        webViewContainer.addView(tab.webView)
        closeFindBar()
        updateToolbarState()
    }

    private fun closeTab(index: Int) {
        if (index !in tabs.indices) return
        val removed = tabs.removeAt(index)
        if (removed.isIncognito) {
            removed.webView.clearCache(true)
            removed.webView.clearHistory()
            removed.webView.clearFormData()
        }
        removed.webView.destroy()
        if (tabs.isEmpty()) {
            createTab(getHomepage(), incognito = false, switchTo = true)
        } else {
            val nextIndex = index.coerceAtMost(tabs.lastIndex)
            switchToTab(nextIndex)
        }
    }

    private fun updateToolbarState() {
        val tab = activeTab() ?: return
        val currentUrl = tab.webView.url ?: tab.url
        if (!urlBar.hasFocus()) {
            urlBar.setText(currentUrl)
        }
        statusIcon.text = when {
            tab.isIncognito -> "🕵️"
            currentUrl.startsWith("https:") -> "🔒"
            else -> "🌐"
        }
        val bg = when {
            tab.isIncognito -> Color.parseColor("#2B213A")
            isDarkModeEnabled() -> Color.parseColor("#1E1E1E")
            else -> Color.parseColor("#F3F4F6")
        }
        val fg = if (tab.isIncognito || isDarkModeEnabled()) Color.WHITE else Color.BLACK
        topBar.setBackgroundColor(bg)
        bottomBar.setBackgroundColor(bg)
        urlBar.setTextColor(fg)
        urlBar.setHintTextColor(if (tab.isIncognito || isDarkModeEnabled()) Color.LTGRAY else Color.GRAY)
        listOf(statusIcon, reloadBtn, backBtn, forwardBtn, homeBtn, tabsBtn, menuBtn).forEach {
            it.setTextColor(fg)
        }
        backBtn.alpha = if (tab.webView.canGoBack()) 1f else 0.35f
        forwardBtn.alpha = if (tab.webView.canGoForward()) 1f else 0.35f
        tabsBtn.text = "[${tabs.size}]"
    }

    private fun loadInput(raw: String) {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return
        activeTab()?.webView?.loadUrl(formatUrlOrSearch(trimmed))
    }

    private fun formatUrlOrSearch(input: String): String {
        val trimmed = input.trim()
        val lower = trimmed.lowercase()
        if (lower.startsWith("http:") || lower.startsWith("https:") || lower.startsWith("about:")) {
            return trimmed
        }
        if (!trimmed.contains(" ") && trimmed.contains(".")) {
            return Uri.Builder().scheme("https").encodedAuthority(trimmed).build().toString()
        }
        val spec = searchEngines[getSearchEngine()] ?: searchEngines.values.first()
        return Uri.Builder()
            .scheme("https")
            .authority(spec.authority)
            .path(spec.path)
            .appendQueryParameter(spec.queryParam, trimmed)
            .build()
            .toString()
    }

    private fun showTabsDialog() {
        val labels = tabs.mapIndexed { idx, t ->
            val prefix = if (t.isIncognito) "🕵️ " else ""
            val activeMark = if (idx == currentTabIndex) "● " else ""
            "$activeMark$prefix${t.title.ifBlank { t.url.ifBlank { "New Tab" } }}"
        }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle("Tabs (${tabs.size})")
            .setItems(labels) { _, which -> switchToTab(which) }
            .setPositiveButton("+ Tab") { _, _ -> createTab(getHomepage(), incognito = false, switchTo = true) }
            .setNeutralButton("+ Incognito") { _, _ -> createTab(getHomepage(), incognito = true, switchTo = true) }
            .setNegativeButton("Close Current") { _, _ -> closeTab(currentTabIndex) }
            .show()
    }

    private fun showMainMenu(anchor: View) {
        val tab = activeTab() ?: return
        val popup = PopupMenu(this, anchor)
        val m = popup.menu
        m.add(0, 1, 0, "New Tab")
        m.add(0, 2, 1, "New Incognito Tab")
        m.add(0, 3, 2, if (isBookmarked(tab.url)) "Remove Bookmark" else "Add Bookmark")
        m.add(0, 4, 3, "Bookmarks")
        m.add(0, 5, 4, "History")
        m.add(0, 6, 5, "Downloads")
        m.add(0, 7, 6, "Find in Page")
        m.add(0, 8, 7, if (tab.desktopMode) "✓ Desktop Site" else "Desktop Site")
        m.add(0, 9, 8, if (isDarkModeEnabled()) "✓ Dark Mode" else "Dark Mode")
        m.add(0, 10, 9, "Share Page")
        m.add(0, 11, 10, "Copy Link")
        m.add(0, 12, 11, "Settings")

        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> createTab(getHomepage(), incognito = false, switchTo = true)
                2 -> createTab(getHomepage(), incognito = true, switchTo = true)
                3 -> toggleBookmark(tab.title, tab.url)
                4 -> showBookmarksDialog()
                5 -> showHistoryDialog()
                6 -> openDownloads()
                7 -> openFindBar()
                8 -> toggleDesktopMode(tab)
                9 -> toggleDarkMode()
                10 -> shareUrl(tab.title, tab.url)
                11 -> copyUrl(tab.url)
                12 -> showSettingsDialog()
            }
            true
        }
        popup.show()
    }

    private fun openFindBar() {
        findBar.visibility = View.VISIBLE
        findInput.requestFocus()
    }

    private fun closeFindBar() {
        findBar.visibility = View.GONE
        findInput.setText("")
        findCountText.text = "0/0"
        activeTab()?.webView?.clearMatches()
    }

    private fun toggleDesktopMode(tab: BrowserTab) {
        tab.desktopMode = !tab.desktopMode
        tab.webView.settings.userAgentString = if (tab.desktopMode) desktopUserAgent else null
        tab.webView.reload()
        Toast.makeText(this, if (tab.desktopMode) "Desktop site enabled" else "Mobile site enabled", Toast.LENGTH_SHORT).show()
    }

    private fun toggleDarkMode() {
        val next = !isDarkModeEnabled()
        prefs.edit().putBoolean("dark_mode", next).apply()
        applyDarkModeSetting()
        tabs.forEach {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
                WebSettingsCompat.setAlgorithmicDarkeningAllowed(it.webView.settings, next)
            }
        }
        updateToolbarState()
    }

    private fun applyDarkModeSetting() {
        AppCompatDelegate.setDefaultNightMode(
            if (isDarkModeEnabled()) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO
        )
    }

    private fun startDownload(url: String, userAgent: String, contentDisposition: String, mimeType: String) {
        try {
            val fileName = URLUtil.guessFileName(url, contentDisposition, mimeType)
            val request = DownloadManager.Request(Uri.parse(url)).apply {
                setMimeType(mimeType)
                val cookies = CookieManager.getInstance().getCookie(url)
                if (!cookies.isNullOrEmpty()) addRequestHeader("Cookie", cookies)
                addRequestHeader("User-Agent", userAgent)
                setTitle(fileName)
                setDescription("Downloading file...")
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
            }
            val dm = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            dm.enqueue(request)
            Toast.makeText(this, "Downloading $fileName", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Download failed: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun openDownloads() {
        try {
            startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS))
        } catch (_: Exception) {
            Toast.makeText(this, "Downloads folder not available", Toast.LENGTH_SHORT).show()
        }
    }

    private fun shareUrl(title: String, url: String) {
        if (url.isBlank()) return
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, url)
        }
        startActivity(Intent.createChooser(intent, "Share link"))
    }

    private fun copyUrl(url: String) {
        if (url.isBlank()) return
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("URL", url))
        Toast.makeText(this, "Link copied", Toast.LENGTH_SHORT).show()
    }

    private fun getBookmarks(): MutableList<Pair<String, String>> {
        val arr = JSONArray(prefs.getString("bookmarks", "[]") ?: "[]")
        val list = mutableListOf<Pair<String, String>>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            list.add(o.optString("title") to o.optString("url"))
        }
        return list
    }

    private fun saveBookmarks(list: List<Pair<String, String>>) {
        val arr = JSONArray()
        list.forEach { (t, u) -> arr.put(JSONObject().put("title", t).put("url", u)) }
        prefs.edit().putString("bookmarks", arr.toString()).apply()
    }

    private fun isBookmarked(url: String): Boolean = getBookmarks().any { it.second == url }

    private fun toggleBookmark(title: String, url: String) {
        if (url.isBlank()) return
        val list = getBookmarks()
        val idx = list.indexOfFirst { it.second == url }
        if (idx >= 0) {
            list.removeAt(idx)
            Toast.makeText(this, "Bookmark removed", Toast.LENGTH_SHORT).show()
        } else {
            list.add(0, title.ifBlank { url } to url)
            Toast.makeText(this, "Bookmarked", Toast.LENGTH_SHORT).show()
        }
        saveBookmarks(list)
    }

    private fun showBookmarksDialog() {
        val list = getBookmarks()
        if (list.isEmpty()) {
            Toast.makeText(this, "No bookmarks yet", Toast.LENGTH_SHORT).show()
            return
        }
        val items = list.map { "${it.first}\n${it.second}" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Bookmarks")
            .setItems(items) { _, which -> loadInput(list[which].second) }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun getHistory(): MutableList<Pair<String, String>> {
        val arr = JSONArray(prefs.getString("history", "[]") ?: "[]")
        val list = mutableListOf<Pair<String, String>>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            list.add(o.optString("title") to o.optString("url"))
        }
        return list
    }

    private fun addHistoryEntry(title: String, url: String) {
        val list = getHistory()
        list.removeAll { it.second == url }
        list.add(0, title.ifBlank { url } to url)
        val trimmed = list.take(200)
        val arr = JSONArray()
        trimmed.forEach { (t, u) -> arr.put(JSONObject().put("title", t).put("url", u)) }
        prefs.edit().putString("history", arr.toString()).apply()
    }

    private fun showHistoryDialog() {
        val list = getHistory()
        if (list.isEmpty()) {
            Toast.makeText(this, "History is empty", Toast.LENGTH_SHORT).show()
            return
        }
        val items = list.map { "${it.first}\n${it.second}" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("History")
            .setItems(items) { _, which -> loadInput(list[which].second) }
            .setNeutralButton("Clear History") { _, _ ->
                prefs.edit().putString("history", "[]").apply()
                Toast.makeText(this, "History cleared", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun showSettingsDialog() {
        val options = arrayOf(
            "Search Engine: ${getSearchEngine()}",
            "Homepage: ${getHomepage()}",
            "JavaScript: ${if (isJsEnabled()) "ON" else "OFF"}",
            "Clear All Browsing Data"
        )
        AlertDialog.Builder(this)
            .setTitle("Settings")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> showSearchEnginePicker()
                    1 -> showHomepageEditor()
                    2 -> {
                        val next = !isJsEnabled()
                        prefs.edit().putBoolean("js_enabled", next).apply()
                        tabs.forEach { it.webView.settings.javaScriptEnabled = next }
                        activeTab()?.webView?.reload()
                    }
                    3 -> clearAllBrowsingData()
                }
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun showSearchEnginePicker() {
        val names = searchEngines.keys.toTypedArray()
        val currentIdx = names.indexOf(getSearchEngine()).coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle("Default Search Engine")
            .setSingleChoiceItems(names, currentIdx) { dialog, which ->
                prefs.edit().putString("search_engine", names[which]).apply()
                dialog.dismiss()
            }
            .show()
    }

    private fun showHomepageEditor() {
        val input = EditText(this).apply { setText(getHomepage()) }
        AlertDialog.Builder(this)
            .setTitle("Homepage URL")
            .setView(input)
            .setPositiveButton("Save") { _, _ ->
                val v = input.text.toString().trim()
                if (v.isNotEmpty()) prefs.edit().putString("homepage", formatUrlOrSearch(v)).apply()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun clearAllBrowsingData() {
        prefs.edit().putString("history", "[]").apply()
        CookieManager.getInstance().removeAllCookies(null)
        CookieManager.getInstance().flush()
        tabs.forEach {
            it.webView.clearCache(true)
            it.webView.clearHistory()
            it.webView.clearFormData()
        }
        Toast.makeText(this, "Browsing data cleared", Toast.LENGTH_SHORT).show()
    }

    private fun getSearchEngine(): String = prefs.getString("search_engine", "Google") ?: "Google"
    private fun getHomepage(): String = prefs.getString("homepage", null)
        ?: Uri.Builder().scheme("https").authority("www.google.com").build().toString()
    private fun isJsEnabled(): Boolean = prefs.getBoolean("js_enabled", true)
    private fun isDarkModeEnabled(): Boolean = prefs.getBoolean("dark_mode", false)

    private fun hideKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(urlBar.windowToken, 0)
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (customView != null) {
                    activeTab()?.webView?.webChromeClient?.onHideCustomView()
                    return
                }
                if (findBar.visibility == View.VISIBLE) {
                    closeFindBar()
                    return
                }
                val wv = activeTab()?.webView
                if (wv != null && wv.canGoBack()) {
                    wv.goBack()
                    return
                }
                if (tabs.size > 1) {
                    closeTab(currentTabIndex)
                    return
                }
                isEnabled = false
                onBackPressedDispatcher.onBackPressed()
            }
        })
    }

    override fun onDestroy() {
        tabs.forEach { it.webView.destroy() }
        tabs.clear()
        super.onDestroy()
    }
}
