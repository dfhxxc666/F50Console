package dev.f50.console

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.tappableElement
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.net.URI

class LuciActivity : BrowserActivity(Service.LUCI)
class ClashActivity : BrowserActivity(Service.CLASH)
class FilesActivity : BrowserActivity(Service.FILES)
class StockActivity : BrowserActivity(Service.STOCK)
class ToolsActivity : BrowserActivity(Service.TOOLS)

abstract class BrowserActivity(private val service: Service) : ComponentActivity() {
    private lateinit var browser: WebView
    private lateinit var entry: Entry
    private lateinit var vault: Vault
    private var pageProgress by mutableStateOf(0)
    private var notice by mutableStateOf("")
    private var helper by mutableStateOf("")
    private var panelDiagnostics by mutableStateOf<String?>(null)
    private var livePanelDiagnostics by mutableStateOf(false)
    private var panelDiagnosticPolling: Job? = null
    private val canStreamPanelDiagnostics
        get() = EXPERIMENTAL_GLASS && hasPanel &&
            (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
    private var navigationColors by mutableStateOf(emptyList<Color>())
    private var edgePolling: Job? = null
    private var edgeSampleQueued = false
    private var edgeSampling = false
    private val sampleEdges = Runnable {
        edgeSampleQueued = false
        sampleWebEdges()
    }
    private var statusColor by mutableStateOf<Color?>(null)
    private var panelHint by mutableStateOf(false)
    private var openListAdmin by mutableStateOf(false)
    private var welcomeShown = false
    private var welcome by mutableStateOf<PoemGreeting?>(null)
    private var form by mutableStateOf<LoginPrompt?>(null)
    private var confirmSignOut by mutableStateOf(false)
    private var scan: Job? = null
    private var window = 0L
    private var submitted = false
    private var attemptedGuestLogin = false
    private var restoreTarget = false
    private var restoreAt: String? = null
    private var fileCallback: ValueCallback<Array<Uri>>? = null
    private var download: Download? = null
    private var browserStarted = false
    private var previousLuciWifi: Network? = null
    private var luciReconnectPending = false
    private var interruptedPage: String? = null
    private var loginReturnUrl: String? = null
    private var luciManualLogout = false
    private var wifiRecovery: Job? = null
    @Volatile private var blockedForWifi = false
    private val wifiCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = runOnUiThread { networkChanged() }
        override fun onLost(network: Network) = runOnUiThread {
            if (network == previousLuciWifi) luciReconnectPending = true
            networkChanged()
        }
    }
    private val locations = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}
    private val pickFile = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        fileCallback?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data))
        fileCallback = null
    }
    private val saveFile = registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val selected = download
        download = null
        if (uri != null && selected != null) receiveDownload(selected, uri)
    }
    private val hasPanel get() = service == Service.CLASH

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val named = intent.getStringExtra("entry")
        entry = Entry.entries.find { it.name == named && it.service == service } ?: run { finish(); return }
        vault = vaultFor(entry)
        welcomeShown = savedInstanceState?.getBoolean("openlist_welcome_shown") == true
        luciManualLogout = savedInstanceState?.getBoolean("luci_logout") == true
        savedInstanceState?.getString("download")?.takeIf(service::accepts)?.let {
            download = Download(it, savedInstanceState.getString("download_agent").orEmpty())
        }
        configureConsoleEdges()
        browser = WebView(this)
        configureBrowser()
        setContent {
            val pageTheme = statusColor?.let { if (it.luminance() > .2f) "light" else "dark" }
            ConsoleTheme(pageTheme ?: intent.getStringExtra("theme") ?: "system") {
                val top = statusColor ?: MaterialTheme.colorScheme.background
                val bottom = navigationColors.getOrNull(navigationColors.size / 2) ?: top
                val foreground = if (top.luminance() > .18f) Color(0xff171a1a) else Color(0xfff1f5f4)
                ConsoleBarContrast(getWindow(), top, bottom)
                Surface(Modifier.fillMaxSize(), color = top, contentColor = foreground) {
                    Column(Modifier.windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
                    ).imePadding()) {
                        BackHandler { back() }
                        Toolbar(foreground)
                        if (pageProgress in 1..99) {
                            LinearProgressIndicator(progress = { pageProgress / 100f }, modifier = Modifier.fillMaxWidth())
                        }
                        if (notice.isNotBlank()) Text(notice, style = MaterialTheme.typography.bodySmall)
                        if (helper.isNotEmpty() || panelHint) {
                            Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp)) {
                                if (helper.isNotEmpty()) Text(helper, style = MaterialTheme.typography.bodySmall)
                                if (panelHint) TextButton(onClick = ::showPanelSetup) { Text("连接 F50 控制器") }
                                if (helper == FILE_LOGIN_HINT) {
                                    TextButton(onClick = ::train) { Text("保存 OpenList 登录") }
                                }
                            }
                        }
                        if (entry == Entry.FILES) {
                            Box(Modifier.weight(1f).fillMaxWidth()) {
                                AndroidView(factory = { browser }, modifier = Modifier.fillMaxSize())
                                welcome?.let { poem ->
                                    Surface(Modifier.align(Alignment.TopCenter)
                                        .fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                                        shape = ConsoleCorner,
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        tonalElevation = 3.dp, shadowElevation = 4.dp) {
                                        Row(Modifier.padding(start = 14.dp, top = 8.dp, bottom = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically) {
                                            Column(Modifier.weight(1f)) {
                                                Text(poem.line, style = MaterialTheme.typography.titleSmall)
                                                Text("欢迎回来 · ${poem.source}", style = MaterialTheme.typography.labelSmall)
                                            }
                                            IconButton(onClick = { welcome = null }) {
                                                Icon(Icons.Default.Close, "关闭欢迎词")
                                            }
                                        }
                                    }
                                }
                            }
                        } else AndroidView(factory = { browser }, modifier = Modifier.weight(1f).fillMaxWidth())
                        if (EXPERIMENTAL_GLASS) {
                            // Keep three-button navigation clear. Gesture mode has no tappable bottom inset.
                            Box(Modifier.fillMaxWidth().windowInsetsBottomHeight(WindowInsets.tappableElement))
                        } else {
                            val gestureBackground = if (navigationColors.size > 1) {
                                Modifier.background(Brush.horizontalGradient(navigationColors))
                            } else Modifier.background(bottom)
                            Box(Modifier.fillMaxWidth().windowInsetsBottomHeight(WindowInsets.navigationBars)
                                .then(gestureBackground))
                        }
                        form?.let { LoginDialog(it) }
                        if (confirmSignOut) AlertDialog(
                            onDismissRequest = { confirmSignOut = false },
                            title = { Text("退出并忘记登录？") },
                            text = { Text("将清除 ${service.title} 的网页登录数据和已保存凭据。") },
                            confirmButton = { TextButton(onClick = ::signOut) { Text("退出") } },
                            dismissButton = { TextButton(onClick = { confirmSignOut = false }) { Text("取消") } },
                        )
                    }
                }
            }
        }
        // Restore only the last GET address. WebView history may contain a form POST.
        val restored = savedInstanceState?.getString("page")?.takeIf(service::accepts)
        val setup = if (intent.getBooleanExtra("panel_setup", false)) entry.panelSetupUrl else null
        load(restored ?: setup ?: entry.url, autoLogin = !luciManualLogout && (restored == null || service == Service.LUCI))
    }

    override fun onStart() {
        super.onStart()
        if (!::browser.isInitialized) return
        runCatching {
            val connectivity = getSystemService(ConnectivityManager::class.java)
            if (service == Service.LUCI) connectivity.registerNetworkCallback(
                NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(), wifiCallback
            ) else connectivity.registerDefaultNetworkCallback(wifiCallback)
            browserStarted = true
        }
        networkChanged()
    }

    override fun onResume() {
        super.onResume()
        if (::browser.isInitialized) {
            scheduleEdgeSample()
            edgePolling = lifecycleScope.launch {
                while (true) {
                    delay(600)
                    if (hasWindowFocus()) scheduleEdgeSample()
                }
            }
        }
        if (::browser.isInitialized && service == Service.LUCI) {
            networkChanged()
            browser.url?.let(::armLuciLogin)
        }
    }

    override fun onPause() {
        livePanelDiagnostics = false
        panelDiagnosticPolling?.cancel()
        edgePolling?.cancel()
        if (::browser.isInitialized) {
            browser.removeCallbacks(sampleEdges)
            edgeSampleQueued = false
            CookieManager.getInstance().flush()
        }
        super.onPause()
    }

    override fun onStop() {
        if (browserStarted) {
            runCatching { getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(wifiCallback) }
            browserStarted = false
        }
        wifiRecovery?.cancel()
        super.onStop()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        if (::browser.isInitialized) outState.putString("page", browser.url)
        outState.putBoolean("luci_logout", luciManualLogout)
        outState.putBoolean("openlist_welcome_shown", welcomeShown)
        download?.let {
            outState.putString("download", it.url)
            outState.putString("download_agent", it.agent)
        }
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        scan?.cancel()
        fileCallback?.onReceiveValue(null)
        if (::browser.isInitialized) {
            browser.stopLoading()
            (browser.parent as? android.view.ViewGroup)?.removeView(browser)
            browser.destroy()
        }
        super.onDestroy()
    }

    private fun configureBrowser() {
        browser.setOnScrollChangeListener { _, _, _, _, _ -> scheduleEdgeSample() }
        browser.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            if (EXPERIMENTAL_GLASS && (service == Service.FILES || hasPanel)) useWideViewPort = true
            allowFileAccess = false
            allowContentAccess = false
            setSupportMultipleWindows(false)
            javaScriptCanOpenWindowsAutomatically = false
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(browser, false)
        browser.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val url = request.url.toString()
                if (blockedForWifi || !service.accepts(url)) return true
                if (request.isForMainFrame && service == Service.LUCI &&
                    request.url.path?.trimEnd('/') == "/cgi-bin/luci/admin/logout") {
                    luciManualLogout = true
                    window = 0
                    scan?.cancel()
                }
                return false
            }

            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                if (!blockedForWifi && (service.accepts(request.url.toString()) ||
                        (service == Service.FILES && !request.isForMainFrame && request.method == "GET" &&
                            (request.url.toString() == OPENLIST_LOGO ||
                                request.url.toString() == OPENLIST_ABOUT_README)))) null
                else WebResourceResponse("text/plain", "UTF-8", 403, "Outside service", emptyMap(),
                    ByteArrayInputStream(ByteArray(0)))

            override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                if (!service.accepts(url)) {
                    view.stopLoading()
                    notice = "已拦截跳出当前服务的页面"
                }
            }

            override fun onPageFinished(view: WebView, url: String) {
                if (!service.accepts(url)) return
                if (restoreAt == url) {
                    restoreAt = null
                    view.clearHistory()
                }
                if (service == Service.LUCI) armLuciLogin(url)
                else if (activeWindow()) scheduleLogin()
                updatePage(url)
                if (entry == Entry.FILES && service.accepts(url) && isTfFilesPath(URI(url).path) && !welcomeShown) {
                    welcomeShown = true
                    welcome = OPENLIST_GREETINGS.random()
                    lifecycleScope.launch {
                        delay(3_000)
                        welcome = null
                    }
                }
            }

            override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
                if (!service.accepts(url)) return
                if (activeWindow()) scheduleLogin()
                updatePage(url)
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: android.webkit.WebResourceError) {
                if (request.isForMainFrame) {
                    if (service == Service.LUCI && !luciManualLogout) {
                        interruptedPage = request.url.toString().takeIf(::eligibleLoginUrl)
                    }
                    notice = "暂时无法打开页面，可刷新重试"
                    window = 0
                }
            }
        }
        browser.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                pageProgress = newProgress
            }

            override fun onShowFileChooser(view: WebView, callback: ValueCallback<Array<Uri>>,
                params: FileChooserParams): Boolean {
                if (service != Service.FILES || !service.accepts(view.url.orEmpty())) return false
                fileCallback?.onReceiveValue(null)
                fileCallback = callback
                return try {
                    pickFile.launch(params.createIntent())
                    true
                } catch (_: ActivityNotFoundException) {
                    fileCallback = null
                    false
                }
            }
        }
        browser.setDownloadListener { url, agent, disposition, mime, _ ->
            if (service != Service.FILES || !service.accepts(url) || !service.accepts(browser.url.orEmpty())) {
                notice = "下载需要来自 F50 的 OpenList 站点"
                return@setDownloadListener
            }
            val name = URLUtil.guessFileName(url, disposition, mime)
            download = Download(url, agent.orEmpty())
            saveFile.launch(name)
        }
    }

    private fun updatePage(url: String) {
        if (browser.url != url || !service.accepts(url)) return
        val uri = URI(url)
        val fileLogin = service == Service.FILES && uri.path == "/@login"
        openListAdmin = service == Service.FILES && (uri.path == "/@manage" || uri.path.startsWith("/@manage/"))
        val fragment = uri.fragment.orEmpty().substringBefore('?')
        val setup = hasPanel && (fragment == "/setup" ||
            (EXPERIMENTAL_GLASS && entry == Entry.META && fragment in setOf("", "/") &&
                uri.path.trimEnd('/') == entry.path.trimEnd('/')))
        helper = when {
            fileLogin -> FILE_LOGIN_HINT
            setup -> "控制器 http://192.168.77.1:9090。有密钥时填 OpenClash 的控制器密钥，未设置则留空。"
            else -> ""
        }
        panelHint = hasPanel && !setup && !getSharedPreferences("panel_help_v2", MODE_PRIVATE)
            .getBoolean(entry.name, false)
        if (fileLogin) browser.evaluateJavascript(openListLoginLayout(url), null)
        if (entry == Entry.FILES && isTfFilesPath(uri.path)) {
            browser.evaluateJavascript(suppressDefaultOpenListAnnouncement(url), null)
        }
        if (openListAdmin) browser.evaluateJavascript(openListManageLayout(url, EXPERIMENTAL_GLASS), null)
        if (EXPERIMENTAL_GLASS && hasPanel) {
            browser.evaluateJavascript(panelEdgeToEdgeLayout(url), null)
            browser.evaluateJavascript(panelSetupLayout(url, setup), null)
            val insets = ViewCompat.getRootWindowInsets(browser)
            val gestureInset = if (insets != null &&
                insets.getInsets(WindowInsetsCompat.Type.tappableElement()).bottom == 0
            ) insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom else 0
            browser.evaluateJavascript(restoreCollapsedPanelHeight(url, setup, gestureInset), null)
        }
        if (setup) fillControllerWhenReady(url, retries = 6)
        scheduleEdgeSample()
    }

    private fun scheduleEdgeSample() {
        if (edgeSampleQueued || edgeSampling || isDestroyed || isFinishing) return
        edgeSampleQueued = true
        browser.postDelayed(sampleEdges, 100)
    }

    private fun sampleWebEdges() {
        if (isDestroyed || isFinishing || !hasWindowFocus()) return
        val url = browser.url?.takeIf(service::accepts) ?: return
        edgeSampling = true
        browser.evaluateJavascript(navigationBackgroundScript(url)) { result ->
            edgeSampling = false
            if (!isDestroyed && browser.url == url) {
                val colors = result.orEmpty().trim('"').split('|').map { value ->
                    val rgb = value.split(',').mapNotNull { it.trim().toIntOrNull() }
                    if (rgb.size == 3 && rgb.all { it in 0..255 }) Color(rgb[0], rgb[1], rgb[2]) else null
                }
                colors.firstOrNull()?.let { statusColor = it }
                val bottom = colors.drop(1)
                if (bottom.size == 7 && bottom.all { it != null }) navigationColors = bottom.filterNotNull()
            }
        }
    }

    private fun fillControllerWhenReady(url: String, retries: Int) {
        if (isDestroyed || browser.url != url) return
        browser.evaluateJavascript(fillPanelAddress(url)) { result ->
            if (result != "true" && retries > 0 && !isDestroyed && browser.url == url) {
                browser.postDelayed({ fillControllerWhenReady(url, retries - 1) }, 300)
            }
        }
    }

    private fun showPanelSetup() {
        val setup = entry.panelSetupUrl ?: return
        getSharedPreferences("panel_help_v2", MODE_PRIVATE).edit().putBoolean(entry.name, true).apply()
        load(setup, true)
    }

    private fun inspectPanelViewport() {
        val url = browser.url?.takeIf(service::accepts) ?: return
        browser.evaluateJavascript(panelViewportDiagnostics(url)) { value ->
            if (isDestroyed || isFinishing || browser.url != url) return@evaluateJavascript
            val result = runCatching { JSONObject(value) }.getOrNull()
            if (result == null) {
                panelDiagnostics = "页面尚未完成加载，请等页面显示后再检查。"
                return@evaluateJavascript
            }
            val responses = result.optJSONObject("responses")
            val requests = listOf("/version", "/configs", "/proxies", "/providers/proxies", "/rules", "/connections")
                .filter { responses?.has(it) == true }
                .joinToString("\n") { path ->
                    val status = responses?.optInt(path)?.takeIf { it in 100..599 }?.toString() ?: "状态不可读"
                    "$path  $status"
                }.ifEmpty { "页面记录中没有同源控制器请求。" }
            panelDiagnostics = buildString {
                appendLine("WebView 物理尺寸 ${browser.width} × ${browser.height} px")
                appendLine("页面视口 ${result.optInt("width")} × ${result.optInt("height")} CSS px")
                appendLine("可见高度 ${result.optInt("visualHeight")} CSS px")
                appendLine("面板高度 ${result.optInt("appHeight")}，内容高度 ${result.optInt("appScrollHeight")} CSS px")
                appendLine()
                append(requests)
                result.optJSONObject("layout")?.let { layout ->
                    appendLine()
                    appendLine()
                    appendLine("高度补丁 ${if (layout.optBoolean("fix")) "已应用" else "未应用"}")
                    for ((key, label) in listOf("viewport" to "HTML", "body" to "Body", "root" to "根容器", "content" to "首个子容器")) {
                        val node = layout.optJSONObject(key) ?: continue
                        appendLine("$label ${node.optString("display")} / ${node.optString("position")}")
                        appendLine("高度 ${node.optInt("height")} / 滚动 ${node.optInt("scroll")} / 子元素 ${node.optInt("children")}")
                    }
                }
            }
        }
    }

    private fun toggleLivePanelDiagnostics() {
        if (!canStreamPanelDiagnostics) return
        livePanelDiagnostics = !livePanelDiagnostics
        panelDiagnosticPolling?.cancel()
        if (!livePanelDiagnostics) return
        panelDiagnosticPolling = lifecycleScope.launch {
            var previousReport: String? = null
            while (livePanelDiagnostics) {
                val url = browser.url?.takeIf(service::accepts)
                if (url != null) {
                    browser.evaluateJavascript(panelViewportDiagnostics(url)) { result ->
                        if (livePanelDiagnostics && browser.url == url && result?.startsWith("{") == true) {
                            val route = URI(url).fragment.orEmpty().substringBefore('?')
                            val safeRoute = route.takeIf {
                                it in setOf("/overview", "/proxies", "/rules", "/connections", "/setup", "/")
                            }.orEmpty()
                            val report = "${entry.name} $safeRoute ${browser.width}x${browser.height} $result"
                            if (report != previousReport) {
                                previousReport = report
                                Log.i("F50PanelDiag", report)
                            }
                        }
                    }
                }
                delay(1_000)
            }
        }
    }

    private fun receiveDownload(selected: Download, destination: Uri) {
        if (!validateNetwork()) return
        lifecycleScope.launch {
            notice = "正在下载"
            val success = withContext(Dispatchers.IO) {
                runCatching {
                    var url = selected.url
                    repeat(5) {
                        check(service.accepts(url))
                        check(isBoundOrUnconfigured())
                        val conn = connection(url)
                        try {
                            CookieManager.getInstance().getCookie(url)?.let { conn.setRequestProperty("Cookie", it) }
                            if (selected.agent.isNotBlank()) conn.setRequestProperty("User-Agent", selected.agent)
                            when (conn.responseCode) {
                                in 200..299 -> {
                                    val output = contentResolver.openOutputStream(destination, "wt") ?: error("无法写入")
                                    output.use { target -> conn.inputStream.use { it.copyTo(target) } }
                                    return@runCatching true
                                }
                                in 300..399 -> url = URI(url).resolve(conn.getHeaderField("Location")
                                    ?: error("下载重定向缺少地址")).toString()
                                else -> error("下载请求失败")
                            }
                        } finally {
                            conn.disconnect()
                        }
                    }
                    false
                }.getOrDefault(false)
            }
            notice = if (success) "下载完成" else "下载失败，可检查文件权限后重试"
        }
    }

    private fun vaultFor(entry: Entry) = Vault(this, if (hasPanel) entry.name else service.name)

    private fun isBoundOrUnconfigured(): Boolean {
        val saved = vault.read() ?: if (hasPanel) {
            vaultFor(if (entry == Entry.META) Entry.ZASH else Entry.META).read()
        } else null
        return saved == null || currentWifi(this)?.bssid == saved.optString("wifi")
    }

    private fun validateNetwork(): Boolean {
        if (!::browser.isInitialized || isFinishing || isDestroyed) return false
        blockedForWifi = !isBoundOrUnconfigured()
        if (blockedForWifi) {
            if (service == Service.LUCI && pageProgress in 1..99) {
                interruptedPage = browser.url?.takeIf(::eligibleLoginUrl) ?: entry.url
            }
            window = 0
            browser.stopLoading()
            notice = "当前 Wi-Fi 与已绑定的 F50 不一致。重新连接后点刷新。"
        }
        return !blockedForWifi
    }

    private fun networkChanged() {
        if (!::browser.isInitialized || isFinishing || isDestroyed) return
        if (service != Service.LUCI) {
            validateNetwork()
            return
        }
        val wifi = currentWifi(this)
        if (previousLuciWifi != null && previousLuciWifi != wifi?.network) luciReconnectPending = true
        if (wifi != null && isBoundOrUnconfigured()) previousLuciWifi = wifi.network
        if (!validateNetwork()) luciReconnectPending = true
        if (!luciReconnectPending || luciManualLogout || wifiRecovery?.isActive == true) return
        wifiRecovery = lifecycleScope.launch {
            repeat(8) {
                delay(400)
                if (!lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) return@launch
                if (luciManualLogout) return@launch
                val saved = vault.read() ?: return@launch
                val connected = currentWifi(this@BrowserActivity) ?: return@repeat
                if (connected.bssid != saved.optString("wifi") || !validateNetwork()) return@repeat
                previousLuciWifi = connected.network
                luciReconnectPending = false
                val interrupted = interruptedPage
                interruptedPage = null
                if (interrupted != null || browser.url == null) {
                    val target = interrupted ?: entry.url
                    load(target, autoLogin = true)
                } else {
                    scan?.cancel()
                    notice = ""
                    submitted = false
                    restoreTarget = false
                    loginReturnUrl = browser.url?.takeIf(::eligibleLoginUrl)
                    window = SystemClock.elapsedRealtime() + 15_000
                    scheduleLogin()
                }
                return@launch
            }
        }
    }

    private fun back() {
        window = 0
        if (browser.canGoBack()) browser.goBack() else finish()
    }

    private fun load(url: String, autoLogin: Boolean) {
        scan?.cancel()
        if (!validateNetwork()) {
            if (service == Service.LUCI) interruptedPage = url.takeIf(::eligibleLoginUrl)
            return
        }
        notice = ""
        interruptedPage = null
        loginReturnUrl = url.takeIf { service == Service.LUCI && eligibleLoginUrl(it) }
        submitted = false
        attemptedGuestLogin = false
        restoreTarget = false
        restoreAt = null
        window = if (autoLogin) SystemClock.elapsedRealtime() + 15_000 else 0L
        browser.loadUrl(url)
    }

    private fun activeWindow() = SystemClock.elapsedRealtime() < window

    private fun armLuciLogin(url: String) {
        if (luciManualLogout || blockedForWifi || !eligibleLoginUrl(url)) return
        if (!activeWindow() && !submitted) {
            loginReturnUrl = url
            window = SystemClock.elapsedRealtime() + 15_000
        }
        if (activeWindow()) scheduleLogin()
    }

    private fun evaluate(url: String, data: JSONObject?, submit: Boolean, result: (JSONObject?) -> Unit) {
        if (!service.accepts(url) || browser.url != url) return result(null)
        browser.evaluateJavascript(loginScript(url, data, submit, service)) { value ->
            result(runCatching { JSONObject(value) }.getOrNull())
        }
    }

    private fun scheduleLogin() {
        if (scan?.isActive == true) return
        val saved = vault.read() ?: return
        scan = lifecycleScope.launch {
            repeat(12) {
                delay(350)
                if (!activeWindow() || !lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) return@launch
                val url = browser.url ?: return@repeat
                if (!service.accepts(url)) return@launch
                val wifi = currentWifi(this@BrowserActivity)
                if (wifi == null || wifi.bssid != saved.optString("wifi")) {
                    if (service == Service.LUCI) luciReconnectPending = true
                    if (matchesSavedPage(url, saved)) notice = "Wi-Fi 未匹配已保存的登录，可手动登录"
                    window = 0
                    return@launch
                }
                if (!submitted) {
                    // Allow the DOM to settle before running the trained login action.
                    if (pageProgress < 100) return@repeat
                    if (!matchesSavedPage(url, saved)) {
                        if (service == Service.FILES && !attemptedGuestLogin && url == entry.url) {
                            browser.evaluateJavascript("""
                                [...document.querySelectorAll('a[href]')].some(a =>
                                  a.origin === location.origin && a.pathname === '/@login' && a.getClientRects().length)
                            """.trimIndent()) { found ->
                                if (found == "true" && activeWindow() && browser.url == url && !attemptedGuestLogin) {
                                    attemptedGuestLogin = true
                                    browser.loadUrl(service.origin + "/@login")
                                }
                            }
                        }
                        return@repeat
                    }
                    evaluate(url, saved, true) { response ->
                        if (response?.optBoolean("submitted") == true) {
                            submitted = true
                            restoreTarget = true
                            notice = "正在重新登录"
                        } else if (response?.optBoolean("filled") == true) {
                            submitted = true
                            notice = "已填写，请在网页上确认登录"
                        }
                    }
                } else if (restoreTarget && pageProgress == 100) {
                    if (!matchesSavedPage(url, saved)) {
                        restoreEntry(url)
                        return@launch
                    }
                    if (service == Service.LUCI) evaluate(url, null, false) {
                        if (it == null && browser.url == url && restoreTarget && activeWindow()) restoreEntry(url)
                    }
                }
            }
            if (notice == "正在重新登录") notice = "请确认网页登录结果，必要时更新凭据"
        }
    }

    private fun restoreEntry(url: String) {
        restoreTarget = false
        if (service == Service.LUCI) submitted = false
        window = 0
        notice = ""
        val target = loginReturnUrl ?: entry.url
        if (url != target) {
            restoreAt = target
            browser.loadUrl(target)
        } else browser.clearHistory()
        CookieManager.getInstance().flush()
    }

    private fun matchesSavedPage(url: String, saved: JSONObject): Boolean =
        eligibleLoginUrl(url) && (service == Service.LUCI || pageIdentity(url) == saved.optString("page"))

    private fun pageIdentity(url: String): String = runCatching {
        URI(url).let { "${it.rawPath.ifEmpty { "/" }}#${it.rawFragment.orEmpty()}" }
    }.getOrDefault("")

    private fun eligibleLoginUrl(url: String): Boolean {
        if (!service.accepts(url)) return false
        val path = URI(url).path.ifEmpty { "/" }
        return when (service) {
            Service.LUCI -> path.trimEnd('/') != "/cgi-bin/luci/admin/logout" &&
                (path == "/" || path == "/cgi-bin/luci" || path.startsWith("/cgi-bin/luci/"))
            Service.FILES -> path == "/@login"
            Service.CLASH -> path.removeSuffix("/") == entry.path.substringBefore('#').removeSuffix("/")
            Service.STOCK, Service.TOOLS -> path in setOf("/", "/index.html", "/login", "/login/", "/login.html")
        }
    }

    private fun train() {
        window = 0
        val url = browser.url.orEmpty()
        if (!eligibleLoginUrl(url)) {
            notice = "请先打开该后台的登录或连接页"
            return
        }
        evaluate(url, null, false) { data ->
            if (data == null) {
                notice = "请先打开该后台的登录或连接表单"
            } else {
                form = LoginPrompt(url, data.getString("descriptor"), data.optBoolean("user"))
            }
        }
    }

    private fun saveLogin(prompt: LoginPrompt, user: String, password: String, reuse: Boolean) {
        val wifi = currentWifi(this)
        if (wifi == null) {
            notice = "请连接 F50 Wi-Fi，并允许读取 Wi-Fi 标识后再保存"
            return
        }
        val other = if (hasPanel) vaultFor(if (entry == Entry.META) Entry.ZASH else Entry.META).read() else null
        val secret = if (reuse) other?.optString("password").orEmpty() else password
        if (secret.isEmpty() || (prompt.user && user.isBlank())) {
            notice = "请补全登录凭据"
            return
        }
        if (browser.url != prompt.url) {
            form = null
            notice = "页面已变化，请重新识别登录表单"
            return
        }
        val data = JSONObject().put("descriptor", prompt.descriptor).put("page", pageIdentity(prompt.url))
            .put("user", user).put("password", secret).put("wifi", wifi.bssid)
        if (runCatching { vault.save(data) }.isFailure) {
            notice = "加密保存失败"
            return
        }
        luciManualLogout = false
        form = null
        submitted = false
        restoreTarget = false
        window = SystemClock.elapsedRealtime() + 15_000
        scheduleLogin()
    }

    private fun signOut() {
        window = 0
        confirmSignOut = false
        vault.forget()
        if (hasPanel) vaultFor(if (entry == Entry.META) Entry.ZASH else Entry.META).forget()
        CookieManager.getInstance().removeAllCookies {
            CookieManager.getInstance().flush()
            WebStorage.getInstance().deleteAllData()
            finish()
        }
    }

    @Composable
    private fun Toolbar(foreground: Color) {
        panelDiagnostics?.let { details ->
            AlertDialog(
                onDismissRequest = { panelDiagnostics = null },
                title = { Text("内嵌面板诊断") },
                text = { Text(details, Modifier.verticalScroll(rememberScrollState())) },
                confirmButton = { TextButton(onClick = { panelDiagnostics = null }) { Text("关闭") } },
            )
        }
        var menu by remember { mutableStateOf(false) }
        var adminMenu by remember { mutableStateOf(false) }
        PageBar(entry.title, ::finish, foreground = foreground) {
            if (openListAdmin) Box {
                IconButton(onClick = { adminMenu = true }) { Icon(Icons.Default.Menu, "OpenList 管理菜单") }
                DropdownMenu(expanded = adminMenu, onDismissRequest = { adminMenu = false }) {
                    OPENLIST_MANAGE_LINKS.forEach { (label, path) ->
                        DropdownMenuItem(text = { Text(label) }, onClick = {
                            adminMenu = false
                            load(service.origin + path, true)
                        })
                    }
                }
            }
            IconButton(onClick = { load(browser.url?.takeIf(service::accepts) ?: entry.url, true) }) {
                Icon(Icons.Default.Refresh, "重新加载")
            }
            androidx.compose.foundation.layout.Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "网页选项") }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem(text = { Text("在浏览器打开") }, onClick = {
                        menu = false
                        val url = browser.url?.takeIf {
                            service.accepts(it) && '?' !in it &&
                                (!hasPanel || URI(it).fragment != "/setup")
                        } ?: entry.url
                        if (!openBrowser(this@BrowserActivity, service, url, intent.getStringExtra("theme") ?: "system")) {
                            notice = "没有可用的浏览器"
                        }
                    })
                    DropdownMenuItem(text = { Text("保存当前登录表单") }, onClick = { menu = false; train() })
                    if (hasPanel) {
                        if (EXPERIMENTAL_GLASS) DropdownMenuItem(
                            text = { Text("检查内嵌页面") },
                            onClick = { menu = false; inspectPanelViewport() },
                        )
                        if (canStreamPanelDiagnostics) DropdownMenuItem(
                            text = { Text(if (livePanelDiagnostics) "停止实时诊断" else "开始实时诊断") },
                            onClick = { menu = false; toggleLivePanelDiagnostics() },
                        )
                        DropdownMenuItem(text = { Text("连接 F50 控制器") }, onClick = { menu = false; showPanelSetup() })
                    }
                    if (service == Service.FILES) {
                        DropdownMenuItem(text = { Text("打开 OpenList 登录页") }, onClick = {
                            menu = false
                            load(service.origin + "/@login", true)
                        })
                    }
                    DropdownMenuItem(text = { Text("返回入口") }, onClick = { menu = false; load(entry.url, true) })
                    DropdownMenuItem(text = { Text("退出并忘记登录") }, onClick = { menu = false; confirmSignOut = true })
                }
            }
        }
    }

    @Composable
    private fun LoginDialog(prompt: LoginPrompt) {
        var user by remember(prompt) { mutableStateOf("") }
        var password by remember(prompt) { mutableStateOf("") }
        var error by remember(prompt) { mutableStateOf("") }
        AlertDialog(onDismissRequest = { form = null }, title = { Text("保存 ${service.title} 登录") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("确认当前连接的是你的 F50。只在绑定的 Wi-Fi 和此登录页面自动填写。")
                    if (prompt.user) OutlinedTextField(user, { user = it }, label = { Text("用户名") }, singleLine = true)
                    OutlinedTextField(password, { password = it }, label = { Text(if (hasPanel) "控制器密钥" else "密码") },
                        singleLine = true, visualTransformation = PasswordVisualTransformation())
                    TextButton(onClick = { locations.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION)) }) { Text("允许读取 Wi-Fi 标识") }
                    if (hasPanel) TextButton(onClick = {
                        saveLogin(prompt, user.trim(), "", reuse = true)
                        error = notice
                    }) { Text("复用另一个面板的密钥") }
                    if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
                }
            }, confirmButton = {
                TextButton(onClick = {
                    saveLogin(prompt, user.trim(), password, reuse = false)
                    error = notice
                }) { Text("保存并登录") }
            }, dismissButton = { TextButton(onClick = { form = null }) { Text("取消") } })
    }

    private data class LoginPrompt(val url: String, val descriptor: String, val user: Boolean)
    private data class Download(val url: String, val agent: String)
    private data class PoemGreeting(val line: String, val source: String)

    private companion object {
        const val FILE_LOGIN_HINT = "登录后，TF 卡文件和 OpenList 管理共用会话。"
        const val OPENLIST_LOGO = "https://res.oplist.org/logo/logo.svg"
        val OPENLIST_GREETINGS = listOf(
            PoemGreeting("行到水穷处，坐看云起时。", "王维《终南别业》"),
            PoemGreeting("明月松间照，清泉石上流。", "王维《山居秋暝》"),
            PoemGreeting("山光悦鸟性，潭影空人心。", "常建《题破山寺后禅院》"),
            PoemGreeting("海上生明月，天涯共此时。", "张九龄《望月怀远》"),
            PoemGreeting("江流天地外，山色有无中。", "王维《汉江临泛》"),
            PoemGreeting("疏影横斜水清浅，暗香浮动月黄昏。", "林逋《山园小梅》"),
        )
        const val OPENLIST_ABOUT_README = "https://raw.githubusercontent.com/OpenListTeam/OpenList/main/README.md"
        val OPENLIST_MANAGE_LINKS = listOf(
            "个人资料" to "/@manage", "存储" to "/@manage/storages",
            "用户" to "/@manage/users", "分享" to "/@manage/shares",
            "元信息" to "/@manage/metas", "索引" to "/@manage/indexes",
            "备份和还原" to "/@manage/backup-restore", "关于" to "/@manage/about"
        )
    }
}
