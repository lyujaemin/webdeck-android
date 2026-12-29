package com.webdeck.launcher.ui.webapp

import android.Manifest
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.AddToHomeScreen
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.webdeck.launcher.MainActivity
import com.webdeck.launcher.data.BuildStatus
import com.webdeck.launcher.data.UrlUtils
import com.webdeck.launcher.data.WebAppItem
import com.webdeck.launcher.data.WebAppRepository
import com.webdeck.launcher.data.WebAppSourceType
import com.webdeck.launcher.local.LocalWebAppImporter
import com.webdeck.launcher.local.LocalWebAppServer
import com.webdeck.launcher.local.OnDeviceBundler
import com.webdeck.launcher.shortcut.PinShortcutResult
import com.webdeck.launcher.shortcut.ShortcutHelper
import com.webdeck.launcher.ui.theme.WebDeckTheme
import kotlinx.coroutines.launch
import java.io.File

class WebAppActivity : ComponentActivity() {

    companion object {
        const val ACTION_OPEN_WEBAPP = "com.webdeck.launcher.ACTION_OPEN_WEBAPP"
        const val EXTRA_APP_ID = "extra_app_id"
        const val EXTRA_APP_NAME = "extra_app_name"
        const val EXTRA_APP_URL = "extra_app_url"
        const val EXTRA_SOURCE_TYPE = "extra_source_type"
        const val EXTRA_LOCAL_SERVE_DIR = "extra_local_serve_dir"
        const val EXTRA_LOCAL_SOURCE_DIR = "extra_local_source_dir"
        const val EXTRA_THEME_COLOR = "extra_theme_color"
        const val EXTRA_DESKTOP_MODE = "extra_desktop_mode"
        const val EXTRA_IMMERSIVE = "extra_immersive"
        const val EXTRA_PULL_TO_REFRESH = "extra_pull_to_refresh"
        const val EXTRA_ALLOW_MEDIA = "extra_allow_media"
        const val EXTRA_ALLOW_GEO = "extra_allow_geo"
    }

    private data class PendingHttpDownload(
        val url: String,
        val userAgent: String,
        val contentDisposition: String,
        val mimeType: String
    )

    private data class WebPermissionPrompt(
        val origin: String,
        val requestedLabels: List<String>,
        val onAllow: () -> Unit,
        val onDeny: () -> Unit
    )

    private lateinit var repository: WebAppRepository
    private lateinit var swipeRefreshLayout: WebViewSwipeRefreshLayout
    private lateinit var webView: WebView
    private lateinit var defaultMobileUserAgent: String

    private var localServer: LocalWebAppServer? = null

    private var appItem by mutableStateOf(
        WebAppItem(name = "WebApp", url = "https://example.com")
    )
    private var currentUrl by mutableStateOf("")
    private var pageTitle by mutableStateOf("")
    private var loadingProgress by mutableIntStateOf(0)
    private var isLoading by mutableStateOf(true)
    private var isOnline by mutableStateOf(true)
    private var errorState by mutableStateOf<WebErrorState?>(null)
    private var buildProgressText by mutableStateOf<String?>(null)
    private var desktopMode by mutableStateOf(false)
    private var immersiveMode by mutableStateOf(false)
    private var pullToRefreshEnabled by mutableStateOf(true)
    private var showQuickMenu by mutableStateOf(false)
    private var activePermissionPrompt by mutableStateOf<WebPermissionPrompt?>(null)

    private var fullscreenCustomView by mutableStateOf<View?>(null)
    private var fullscreenCallback: WebChromeClient.CustomViewCallback? = null

    private var filePathCallback: ValueCallback<Array<Uri>>? = null
    private var pendingCameraPhotoUri: Uri? = null

    private var pendingWebPermissionRequest: PermissionRequest? = null
    private var pendingGeoOrigin: String? = null
    private var pendingGeoCallback: GeolocationPermissions.Callback? = null
    private var pendingHttpDownload: PendingHttpDownload? = null

    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var lastBackPressedAt: Long = 0L

    private val fileChooserLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val callback = filePathCallback
        filePathCallback = null
        if (callback == null) return@registerForActivityResult

        val uris = mutableListOf<Uri>()
        if (result.resultCode == RESULT_OK) {
            val data = result.data
            val clipData = data?.clipData
            when {
                clipData != null && clipData.itemCount > 0 -> {
                    for (i in 0 until clipData.itemCount) {
                        clipData.getItemAt(i).uri?.let { uris.add(it) }
                    }
                }
                data?.data != null -> {
                    data.data?.let { uris.add(it) }
                }
                pendingCameraPhotoUri != null -> {
                    pendingCameraPhotoUri?.let { uris.add(it) }
                }
            }
        }
        pendingCameraPhotoUri = null
        callback.onReceiveValue(if (uris.isNotEmpty()) uris.toTypedArray() else null)
    }

    private val mediaPermissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val request = pendingWebPermissionRequest ?: return@registerForActivityResult
        pendingWebPermissionRequest = null
        handleMediaPermissionResult(request, grants)
    }

    private val locationPermissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val origin = pendingGeoOrigin
        val callback = pendingGeoCallback
        pendingGeoOrigin = null
        pendingGeoCallback = null
        if (origin == null || callback == null) return@registerForActivityResult

        val granted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            promptUserForGeolocation(origin, callback)
        } else {
            callback.invoke(origin, false, false)
            Toast.makeText(this, "위치 권한이 거부되었습니다.", Toast.LENGTH_SHORT).show()
        }
    }

    private val legacyStoragePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val pending = pendingHttpDownload
        pendingHttpDownload = null
        if (granted && pending != null) {
            enqueueHttpDownload(pending)
        } else if (pending != null) {
            Toast.makeText(this, "저장소 권한이 없어 다운로드할 수 없습니다.", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        repository = WebAppRepository(applicationContext)
        appItem = parseWebAppFromIntent(intent)
        currentUrl = appItem.url
        pageTitle = appItem.name
        desktopMode = appItem.desktopMode
        immersiveMode = appItem.fullScreenImmersive
        pullToRefreshEnabled = appItem.pullToRefreshEnabled
        isOnline = NetworkMonitor.isCurrentlyOnline(this)

        updateTaskDescription(appItem.name, appItem.iconColorHex.toInt())
        applySystemBarsMode(immersiveMode)

        initWebViewContainer()
        setupBackNavigation()

        networkCallback = NetworkMonitor.registerCallback(this) { online ->
            runOnUiThread {
                val wasOffline = !isOnline
                isOnline = online
                if (online && wasOffline && errorState != null && !appItem.isLocal) {
                    reloadCurrentPage()
                }
            }
        }

        setContent {
            WebDeckTheme {
                WebAppRunnerScreen()
            }
        }

        // Load latest stored metadata and start serving/building
        lifecycleScope.launch {
            val saved = repository.getById(appItem.id)
            if (saved != null) {
                appItem = saved
                desktopMode = saved.desktopMode
                immersiveMode = saved.fullScreenImmersive
                pullToRefreshEnabled = saved.pullToRefreshEnabled
                swipeRefreshLayout.isEnabled = pullToRefreshEnabled
                applyUserAgent(desktopMode)
                applySystemBarsMode(immersiveMode)
                repository.markOpened(saved.id)
                ShortcutHelper.pushDynamicShortcut(applicationContext, saved)
            }
            launchCurrentApp()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val incoming = parseWebAppFromIntent(intent)
        if (incoming.id != appItem.id || incoming.url != appItem.url) {
            appItem = incoming
            currentUrl = incoming.url
            pageTitle = incoming.name
            desktopMode = incoming.desktopMode
            immersiveMode = incoming.fullScreenImmersive
            pullToRefreshEnabled = incoming.pullToRefreshEnabled
            swipeRefreshLayout.isEnabled = pullToRefreshEnabled
            applyUserAgent(desktopMode)
            applySystemBarsMode(immersiveMode)
            updateTaskDescription(incoming.name, incoming.iconColorHex.toInt())
            errorState = null
            lifecycleScope.launch {
                val saved = repository.getById(incoming.id)
                if (saved != null) appItem = saved
                launchCurrentApp()
            }
        }
    }

    private suspend fun launchCurrentApp() {
        val current = appItem
        if (current.isLocal) {
            val serveDir = LocalWebAppImporter.resolveServeDir(applicationContext, current)
            if (serveDir == null) {
                errorState = WebErrorState(
                    errorCode = -2,
                    title = "로컬 웹앱 파일을 찾을 수 없습니다",
                    description = "저장된 앱 파일이 삭제되었거나 손상되었습니다. 런처에서 다시 가져와 주세요.",
                    failingUrl = current.url
                )
                isLoading = false
                return
            }

            val indexHtml = File(serveDir, "index.html")
            if (current.sourceType == WebAppSourceType.LOCAL_VITE_SOURCE &&
                (!indexHtml.isFile || current.buildStatus != BuildStatus.READY)
            ) {
                runOnDeviceBuildAndLoad(current)
                return
            }

            if (!indexHtml.isFile) {
                errorState = WebErrorState(
                    errorCode = -2,
                    title = "index.html 파일이 없습니다",
                    description = "실행할 HTML 진입점을 찾을 수 없습니다.",
                    failingUrl = current.url
                )
                isLoading = false
                return
            }

            localServer = LocalWebAppServer(
                virtualHost = WebAppItem.virtualHostFor(current.id),
                serveRootDir = serveDir
            )
            errorState = null
            webView.loadUrl(current.url)
        } else {
            localServer = null
            if (!UrlUtils.isHttpOrHttps(current.url)) {
                errorState = WebErrorState(
                    errorCode = -1,
                    title = "지원하지 않는 주소입니다",
                    description = "http:// 또는 https:// 로 시작하는 웹 주소만 실행할 수 있습니다.",
                    failingUrl = current.url
                )
                isLoading = false
                return
            }
            if (!isOnline) {
                errorState = WebErrorMapper.fromWebViewError(
                    WebViewClient.ERROR_HOST_LOOKUP,
                    null,
                    current.url
                )
                isLoading = false
            } else {
                errorState = null
                webView.loadUrl(current.url)
            }
        }
    }

    private suspend fun runOnDeviceBuildAndLoad(target: WebAppItem) {
        val sourceDir = LocalWebAppImporter.resolveSourceDir(applicationContext, target)
        val builtDir = LocalWebAppImporter.resolveServeDir(applicationContext, target)
        if (sourceDir == null || builtDir == null || !sourceDir.isDirectory) {
            errorState = WebErrorState(
                errorCode = -3,
                title = "소스 폴더를 찾을 수 없습니다",
                description = "빌드할 원본 프로젝트 파일이 없습니다. ZIP 또는 폴더를 다시 가져와 주세요.",
                failingUrl = target.url
            )
            isLoading = false
            return
        }

        errorState = null
        buildProgressText = "온디바이스 빌드 시작 중..."
        val result = OnDeviceBundler.buildProject(
            context = applicationContext,
            sourceDir = sourceDir,
            builtDir = builtDir,
            onProgress = { msg -> runOnUiThread { buildProgressText = msg } }
        )
        buildProgressText = null

        result.onSuccess {
            val updated = target.copy(buildStatus = BuildStatus.READY, buildError = null)
            appItem = updated
            repository.upsert(updated)
            localServer = LocalWebAppServer(
                virtualHost = WebAppItem.virtualHostFor(updated.id),
                serveRootDir = builtDir
            )
            webView.loadUrl(updated.url)
        }.onFailure { err ->
            val msg = err.localizedMessage ?: "빌드 중 오류가 발생했습니다."
            val failed = target.copy(buildStatus = BuildStatus.FAILED, buildError = msg)
            appItem = failed
            repository.upsert(failed)
            errorState = WebErrorState(
                errorCode = -4,
                title = "온디바이스 빌드 실패",
                description = msg,
                failingUrl = target.name
            )
            isLoading = false
        }
    }

    override fun onResume() {
        super.onResume()
        if (::webView.isInitialized) {
            webView.onResume()
        }
        applySystemBarsMode(immersiveMode || fullscreenCustomView != null)
    }

    override fun onPause() {
        if (::webView.isInitialized) {
            webView.onPause()
            CookieManager.getInstance().flush()
        }
        super.onPause()
    }

    override fun onDestroy() {
        NetworkMonitor.unregisterCallback(this, networkCallback)
        networkCallback = null
        filePathCallback?.onReceiveValue(null)
        filePathCallback = null
        pendingWebPermissionRequest?.deny()
        pendingWebPermissionRequest = null
        pendingGeoOrigin?.let { origin ->
            pendingGeoCallback?.invoke(origin, false, false)
        }
        pendingGeoOrigin = null
        pendingGeoCallback = null
        if (::webView.isInitialized) {
            (webView.parent as? ViewGroup)?.removeView(webView)
            webView.stopLoading()
            webView.destroy()
        }
        super.onDestroy()
    }

    private fun parseWebAppFromIntent(intent: Intent): WebAppItem {
        val rawUrl = intent.getStringExtra(EXTRA_APP_URL)
            ?: intent.dataString
            ?: "https://example.com"
        val sourceType = runCatching {
            WebAppSourceType.valueOf(intent.getStringExtra(EXTRA_SOURCE_TYPE) ?: "")
        }.getOrElse {
            if (rawUrl.contains(WebAppItem.LOCAL_VIRTUAL_DOMAIN)) {
                WebAppSourceType.LOCAL_STATIC
            } else {
                WebAppSourceType.REMOTE_URL
            }
        }
        val normalized = if (sourceType == WebAppSourceType.REMOTE_URL) {
            UrlUtils.normalizeUrl(rawUrl).ifEmpty { rawUrl }
        } else {
            rawUrl
        }
        val name = intent.getStringExtra(EXTRA_APP_NAME)
            ?.takeIf { it.isNotBlank() }
            ?: UrlUtils.suggestAppName(normalized).ifBlank { "WebApp" }
        val id = intent.getStringExtra(EXTRA_APP_ID) ?: normalized.hashCode().toString()
        val color = intent.getLongExtra(EXTRA_THEME_COLOR, 0xFF2563EB)
        return WebAppItem(
            id = id,
            name = name,
            url = normalized,
            sourceType = sourceType,
            localServeDir = intent.getStringExtra(EXTRA_LOCAL_SERVE_DIR),
            localSourceDir = intent.getStringExtra(EXTRA_LOCAL_SOURCE_DIR),
            iconColorHex = color,
            desktopMode = intent.getBooleanExtra(EXTRA_DESKTOP_MODE, false),
            fullScreenImmersive = intent.getBooleanExtra(EXTRA_IMMERSIVE, false),
            pullToRefreshEnabled = intent.getBooleanExtra(EXTRA_PULL_TO_REFRESH, true),
            allowMediaCapture = intent.getBooleanExtra(EXTRA_ALLOW_MEDIA, true),
            allowGeolocation = intent.getBooleanExtra(EXTRA_ALLOW_GEO, true)
        )
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun initWebViewContainer() {
        webView = WebView(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS

            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                allowFileAccess = false
                allowContentAccess = true
                mediaPlaybackRequiresUserGesture = false
                javaScriptCanOpenWindowsAutomatically = true
                setSupportMultipleWindows(true)
                setGeolocationEnabled(true)
                loadWithOverviewMode = true
                useWideViewPort = true
                builtInZoomControls = true
                displayZoomControls = false
                cacheMode = WebSettings.LOAD_DEFAULT
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            }

            defaultMobileUserAgent = UserAgentHelper.buildMobileUserAgent(settings.userAgentString)
            applyUserAgent(desktopMode)

            val cookieManager = CookieManager.getInstance()
            cookieManager.setAcceptCookie(true)
            cookieManager.setAcceptThirdPartyCookies(this, true)

            addJavascriptInterface(BlobDownloadBridge(), "WebDeckDownloadBridge")

            webViewClient = createWebViewClient()
            webChromeClient = createWebChromeClient()
            setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
                handleDownload(url, userAgent, contentDisposition, mimeType)
            }
        }

        swipeRefreshLayout = WebViewSwipeRefreshLayout(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            targetWebView = webView
            isEnabled = pullToRefreshEnabled
            setColorSchemeColors(appItem.iconColorHex.toInt())
            addView(webView)
            setOnRefreshListener {
                errorState = null
                webView.reload()
            }
        }
    }

    private fun applyUserAgent(isDesktop: Boolean) {
        if (!::webView.isInitialized) return
        webView.settings.userAgentString = if (isDesktop) {
            UserAgentHelper.desktopUserAgent()
        } else {
            defaultMobileUserAgent
        }
    }

    private fun createWebViewClient(): WebViewClient = object : WebViewClient() {

        override fun shouldInterceptRequest(
            view: WebView?,
            request: WebResourceRequest?
        ): WebResourceResponse? {
            if (request == null) return null
            val server = localServer
            if (server != null && server.shouldIntercept(request.url)) {
                return server.intercept(request)
            }
            return super.shouldInterceptRequest(view, request)
        }

        override fun shouldOverrideUrlLoading(
            view: WebView?,
            request: WebResourceRequest?
        ): Boolean {
            val uri = request?.url ?: return false
            val scheme = uri.scheme?.lowercase() ?: return false
            if (scheme == "http" || scheme == "https") {
                return false
            }
            return handleExternalUri(uri)
        }

        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
            super.onPageStarted(view, url, favicon)
            if (!url.isNullOrBlank()) {
                currentUrl = url
            }
            isLoading = true
            errorState = null
            view?.evaluateJavascript(DataUrlDownloadHelper.buildDownloadNameCaptureShim(), null)
        }

        override fun onPageFinished(view: WebView?, url: String?) {
            super.onPageFinished(view, url)
            isLoading = false
            swipeRefreshLayout.isRefreshing = false
            if (!url.isNullOrBlank()) {
                currentUrl = url
            }
            view?.evaluateJavascript(DataUrlDownloadHelper.buildDownloadNameCaptureShim(), null)
            CookieManager.getInstance().flush()
        }

        override fun onReceivedError(
            view: WebView?,
            request: WebResourceRequest?,
            error: WebResourceError?
        ) {
            super.onReceivedError(view, request, error)
            if (request?.isForMainFrame == true) {
                isLoading = false
                swipeRefreshLayout.isRefreshing = false
                val failingUrl = request.url?.toString() ?: currentUrl
                val code = error?.errorCode ?: ERROR_UNKNOWN
                val desc = error?.description?.toString()
                errorState = WebErrorMapper.fromWebViewError(code, desc, failingUrl)
            }
        }

        override fun onReceivedHttpError(
            view: WebView?,
            request: WebResourceRequest?,
            errorResponse: WebResourceResponse?
        ) {
            super.onReceivedHttpError(view, request, errorResponse)
            val status = errorResponse?.statusCode ?: return
            if (request?.isForMainFrame == true && status >= 500) {
                isLoading = false
                swipeRefreshLayout.isRefreshing = false
                errorState = WebErrorMapper.fromHttpStatus(
                    status,
                    request.url?.toString() ?: currentUrl
                )
            }
        }
    }

    private fun createWebChromeClient(): WebChromeClient = object : WebChromeClient() {

        override fun onProgressChanged(view: WebView?, newProgress: Int) {
            loadingProgress = newProgress
            if (newProgress >= 100) {
                isLoading = false
                swipeRefreshLayout.isRefreshing = false
            }
        }

        override fun onReceivedTitle(view: WebView?, title: String?) {
            if (!title.isNullOrBlank()) {
                pageTitle = title
            }
        }

        override fun onShowFileChooser(
            webView: WebView?,
            filePathCallback: ValueCallback<Array<Uri>>?,
            fileChooserParams: FileChooserParams?
        ): Boolean {
            this@WebAppActivity.filePathCallback?.onReceiveValue(null)
            this@WebAppActivity.filePathCallback = filePathCallback

            return try {
                val baseIntent = fileChooserParams?.createIntent()
                    ?: Intent(Intent.ACTION_GET_CONTENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "*/*"
                    }
                if (fileChooserParams?.mode == FileChooserParams.MODE_OPEN_MULTIPLE) {
                    baseIntent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                }

                val extraIntents = mutableListOf<Intent>()
                val acceptsImage = fileChooserParams?.acceptTypes.orEmpty().any {
                    it.isBlank() || it.contains("image") || it == "*/*"
                }
                if (acceptsImage &&
                    ContextCompat.checkSelfPermission(
                        this@WebAppActivity,
                        Manifest.permission.CAMERA
                    ) == PackageManager.PERMISSION_GRANTED
                ) {
                    createCameraCaptureIntent()?.let { extraIntents.add(it) }
                }

                val chooser = Intent.createChooser(baseIntent, "파일 선택").apply {
                    if (extraIntents.isNotEmpty()) {
                        putExtra(Intent.EXTRA_INITIAL_INTENTS, extraIntents.toTypedArray())
                    }
                }
                fileChooserLauncher.launch(chooser)
                true
            } catch (_: Exception) {
                this@WebAppActivity.filePathCallback?.onReceiveValue(null)
                this@WebAppActivity.filePathCallback = null
                Toast.makeText(
                    this@WebAppActivity,
                    "파일 선택기를 열 수 없습니다.",
                    Toast.LENGTH_SHORT
                ).show()
                false
            }
        }

        override fun onPermissionRequest(request: PermissionRequest?) {
            if (request == null) return
            runOnUiThread {
                if (!appItem.allowMediaCapture) {
                    request.deny()
                    Toast.makeText(
                        this@WebAppActivity,
                        "이 웹앱은 카메라·마이크 권한이 꺼져 있습니다.",
                        Toast.LENGTH_SHORT
                    ).show()
                    return@runOnUiThread
                }

                val androidPerms = mutableListOf<String>()
                if (request.resources.contains(PermissionRequest.RESOURCE_VIDEO_CAPTURE)) {
                    androidPerms.add(Manifest.permission.CAMERA)
                }
                if (request.resources.contains(PermissionRequest.RESOURCE_AUDIO_CAPTURE)) {
                    androidPerms.add(Manifest.permission.RECORD_AUDIO)
                }

                if (androidPerms.isEmpty()) {
                    request.grant(request.resources)
                    return@runOnUiThread
                }

                val missing = androidPerms.filter {
                    ContextCompat.checkSelfPermission(this@WebAppActivity, it) !=
                        PackageManager.PERMISSION_GRANTED
                }

                if (missing.isEmpty()) {
                    val grants = androidPerms.associateWith { true }
                    handleMediaPermissionResult(request, grants)
                } else {
                    pendingWebPermissionRequest?.deny()
                    pendingWebPermissionRequest = request
                    mediaPermissionsLauncher.launch(missing.toTypedArray())
                }
            }
        }

        override fun onGeolocationPermissionsShowPrompt(
            origin: String?,
            callback: GeolocationPermissions.Callback?
        ) {
            if (origin == null || callback == null) return
            runOnUiThread {
                if (!appItem.allowGeolocation) {
                    callback.invoke(origin, false, false)
                    Toast.makeText(
                        this@WebAppActivity,
                        "이 웹앱은 위치 권한이 꺼져 있습니다.",
                        Toast.LENGTH_SHORT
                    ).show()
                    return@runOnUiThread
                }

                val hasFine = ContextCompat.checkSelfPermission(
                    this@WebAppActivity,
                    Manifest.permission.ACCESS_FINE_LOCATION
                ) == PackageManager.PERMISSION_GRANTED
                val hasCoarse = ContextCompat.checkSelfPermission(
                    this@WebAppActivity,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                ) == PackageManager.PERMISSION_GRANTED

                if (hasFine || hasCoarse) {
                    promptUserForGeolocation(origin, callback)
                } else {
                    pendingGeoOrigin = origin
                    pendingGeoCallback = callback
                    locationPermissionsLauncher.launch(
                        arrayOf(
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION
                        )
                    )
                }
            }
        }

        override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
            if (view == null) return
            if (fullscreenCustomView != null) {
                callback?.onCustomViewHidden()
                return
            }
            fullscreenCustomView = view
            fullscreenCallback = callback
            applySystemBarsMode(true)
        }

        override fun onHideCustomView() {
            exitFullscreenCustomView()
        }

        override fun onCreateWindow(
            view: WebView?,
            isDialog: Boolean,
            isUserGesture: Boolean,
            resultMsg: android.os.Message?
        ): Boolean {
            val hitTest = view?.hitTestResult
            val url = hitTest?.extra
            if (UrlUtils.isHttpOrHttps(url) && url != null) {
                view.loadUrl(url)
                return false
            }
            val tempWebView = WebView(this@WebAppActivity).apply {
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        v: WebView?,
                        req: WebResourceRequest?
                    ): Boolean {
                        val target = req?.url?.toString()
                        if (UrlUtils.isHttpOrHttps(target) && target != null) {
                            this@WebAppActivity.webView.loadUrl(target)
                        } else if (req?.url != null) {
                            handleExternalUri(req.url)
                        }
                        v?.destroy()
                        return true
                    }
                }
            }
            val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
            transport.webView = tempWebView
            resultMsg.sendToTarget()
            return true
        }
    }

    private fun handleMediaPermissionResult(
        request: PermissionRequest,
        grants: Map<String, Boolean>
    ) {
        val grantedResources = mutableListOf<String>()
        val labels = mutableListOf<String>()
        for (resource in request.resources) {
            when (resource) {
                PermissionRequest.RESOURCE_VIDEO_CAPTURE -> {
                    val ok = grants[Manifest.permission.CAMERA] == true ||
                        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
                        PackageManager.PERMISSION_GRANTED
                    if (ok) {
                        grantedResources.add(resource)
                        labels.add("카메라")
                    }
                }
                PermissionRequest.RESOURCE_AUDIO_CAPTURE -> {
                    val ok = grants[Manifest.permission.RECORD_AUDIO] == true ||
                        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
                        PackageManager.PERMISSION_GRANTED
                    if (ok) {
                        grantedResources.add(resource)
                        labels.add("마이크")
                    }
                }
                else -> grantedResources.add(resource)
            }
        }

        if (grantedResources.isEmpty()) {
            request.deny()
            Toast.makeText(this, "카메라/마이크 권한이 거부되었습니다.", Toast.LENGTH_SHORT).show()
            return
        }

        val originDisplay = if (appItem.isLocal) appItem.name else (request.origin?.host ?: appItem.name)
        activePermissionPrompt = WebPermissionPrompt(
            origin = originDisplay,
            requestedLabels = labels.ifEmpty { listOf("미디어 장치") },
            onAllow = {
                activePermissionPrompt = null
                runCatching { request.grant(grantedResources.toTypedArray()) }
            },
            onDeny = {
                activePermissionPrompt = null
                runCatching { request.deny() }
            }
        )
    }

    private fun promptUserForGeolocation(
        origin: String,
        callback: GeolocationPermissions.Callback
    ) {
        val host = if (appItem.isLocal) appItem.name else UrlUtils.extractHost(origin).ifBlank { origin }
        activePermissionPrompt = WebPermissionPrompt(
            origin = host,
            requestedLabels = listOf("현재 위치"),
            onAllow = {
                activePermissionPrompt = null
                callback.invoke(origin, true, false)
            },
            onDeny = {
                activePermissionPrompt = null
                callback.invoke(origin, false, false)
            }
        )
    }

    private fun createCameraCaptureIntent(): Intent? {
        return runCatching {
            val cameraDir = File(cacheDir, "camera").apply { mkdirs() }
            val photoFile = File.createTempFile("upload_", ".jpg", cameraDir)
            val uri = FileProvider.getUriForFile(
                this,
                "${packageName}.fileprovider",
                photoFile
            )
            pendingCameraPhotoUri = uri
            Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
                putExtra(MediaStore.EXTRA_OUTPUT, uri)
                addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            }
        }.getOrNull()
    }

    private fun handleDownload(
        url: String,
        userAgent: String,
        contentDisposition: String,
        mimeType: String
    ) {
        val safeFilename = URLUtil.guessFileName(url, contentDisposition, mimeType)

        when {
            url.startsWith("data:", ignoreCase = true) -> {
                val res = DataUrlDownloadHelper.saveDataUrlToDownloads(
                    this,
                    url,
                    safeFilename,
                    mimeType.ifBlank { "application/octet-stream" }
                )
                res.onSuccess { name ->
                    Toast.makeText(this, "다운로드 폴더에 저장됨: $name", Toast.LENGTH_LONG).show()
                }.onFailure { err ->
                    Toast.makeText(
                        this,
                        "다운로드 실패: ${err.localizedMessage ?: "오류"}",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
            url.startsWith("blob:", ignoreCase = true) -> {
                val js = DataUrlDownloadHelper.buildBlobFetchJs(
                    url,
                    safeFilename,
                    mimeType.ifBlank { "application/octet-stream" }
                )
                webView.evaluateJavascript(js, null)
            }
            UrlUtils.isHttpOrHttps(url) -> {
                val download = PendingHttpDownload(url, userAgent, contentDisposition, mimeType)
                if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
                    ContextCompat.checkSelfPermission(
                        this,
                        Manifest.permission.WRITE_EXTERNAL_STORAGE
                    ) != PackageManager.PERMISSION_GRANTED
                ) {
                    pendingHttpDownload = download
                    legacyStoragePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                } else {
                    enqueueHttpDownload(download)
                }
            }
            else -> {
                Toast.makeText(this, "지원하지 않는 다운로드 형식입니다.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun enqueueHttpDownload(download: PendingHttpDownload) {
        runCatching {
            val filename = URLUtil.guessFileName(
                download.url,
                download.contentDisposition,
                download.mimeType
            )
            val request = DownloadManager.Request(Uri.parse(download.url)).apply {
                setMimeType(download.mimeType)
                CookieManager.getInstance().getCookie(download.url)?.let { cookie ->
                    addRequestHeader("Cookie", cookie)
                }
                addRequestHeader("User-Agent", download.userAgent)
                setTitle(filename)
                setDescription("${appItem.name}에서 다운로드 중")
                setNotificationVisibility(
                    DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED
                )
                setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, filename)
            }
            val dm = getSystemService(DOWNLOAD_SERVICE) as DownloadManager
            dm.enqueue(request)
            Toast.makeText(this, "다운로드 시작: $filename", Toast.LENGTH_SHORT).show()
        }.onFailure { err ->
            Toast.makeText(
                this,
                "다운로드를 시작할 수 없습니다: ${err.localizedMessage ?: "오류"}",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private inner class BlobDownloadBridge {
        @JavascriptInterface
        fun onBlobData(dataUrl: String, filename: String, mimeType: String) {
            runOnUiThread {
                val res = DataUrlDownloadHelper.saveDataUrlToDownloads(
                    this@WebAppActivity,
                    dataUrl,
                    filename,
                    mimeType
                )
                res.onSuccess { savedName ->
                    Toast.makeText(
                        this@WebAppActivity,
                        "다운로드 폴더에 저장됨: $savedName",
                        Toast.LENGTH_LONG
                    ).show()
                }.onFailure { err ->
                    Toast.makeText(
                        this@WebAppActivity,
                        "파일 저장 실패: ${err.localizedMessage ?: "오류"}",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }

        @JavascriptInterface
        fun onBlobError(message: String) {
            runOnUiThread {
                Toast.makeText(
                    this@WebAppActivity,
                    "다운로드 처리 실패: $message",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private fun handleExternalUri(uri: Uri): Boolean {
        val raw = uri.toString()
        if (raw.startsWith("intent://", ignoreCase = true)) {
            return runCatching {
                val parsedIntent = Intent.parseUri(raw, Intent.URI_INTENT_SCHEME)
                parsedIntent.addCategory(Intent.CATEGORY_BROWSABLE)
                parsedIntent.component = null
                try {
                    startActivity(parsedIntent)
                    true
                } catch (_: ActivityNotFoundException) {
                    val fallbackUrl = parsedIntent.getStringExtra("browser_fallback_url")
                    if (UrlUtils.isHttpOrHttps(fallbackUrl) && fallbackUrl != null) {
                        webView.loadUrl(fallbackUrl)
                    } else {
                        Toast.makeText(this, "연결된 앱이 설치되어 있지 않습니다.", Toast.LENGTH_SHORT).show()
                    }
                    true
                }
            }.getOrDefault(true)
        }

        return try {
            startActivity(Intent(Intent.ACTION_VIEW, uri))
            true
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "이 링크를 열 수 있는 앱이 없습니다.", Toast.LENGTH_SHORT).show()
            true
        }
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    when {
                        fullscreenCustomView != null -> exitFullscreenCustomView()
                        showQuickMenu -> showQuickMenu = false
                        ::webView.isInitialized && webView.canGoBack() -> {
                            errorState = null
                            webView.goBack()
                        }
                        else -> {
                            val now = System.currentTimeMillis()
                            if (now - lastBackPressedAt < 1800L) {
                                finish()
                            } else {
                                lastBackPressedAt = now
                                Toast.makeText(
                                    this@WebAppActivity,
                                    "한 번 더 뒤로가기하면 종료됩니다",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    }
                }
            }
        )
    }

    private fun exitFullscreenCustomView() {
        fullscreenCallback?.onCustomViewHidden()
        fullscreenCallback = null
        fullscreenCustomView = null
        applySystemBarsMode(immersiveMode)
    }

    private fun applySystemBarsMode(hideBars: Boolean) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (hideBars) {
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    @Suppress("DEPRECATION")
    private fun updateTaskDescription(label: String, color: Int) {
        runCatching {
            val td = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ActivityManager.TaskDescription.Builder()
                    .setLabel(label)
                    .setPrimaryColor(color)
                    .build()
            } else {
                ActivityManager.TaskDescription(label, null, color)
            }
            setTaskDescription(td)
        }
    }

    private fun reloadCurrentPage() {
        errorState = null
        if (!appItem.isLocal && !NetworkMonitor.isCurrentlyOnline(this)) {
            isOnline = false
            errorState = WebErrorMapper.fromWebViewError(
                WebViewClient.ERROR_HOST_LOOKUP,
                null,
                currentUrl.ifBlank { appItem.url }
            )
            return
        }
        val target = webView.url
        if (target.isNullOrBlank() || target == "about:blank") {
            webView.loadUrl(appItem.url)
        } else {
            webView.reload()
        }
    }

    private fun clearCacheAndReload() {
        webView.clearCache(true)
        reloadCurrentPage()
    }

    private fun returnToLauncher() {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        startActivity(intent)
        finish()
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun WebAppRunnerScreen() {
        val rootModifier = if (immersiveMode || fullscreenCustomView != null) {
            Modifier.fillMaxSize()
        } else {
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
        }

        Box(modifier = rootModifier) {
            AndroidView(
                factory = { swipeRefreshLayout },
                modifier = Modifier.fillMaxSize()
            )

            AnimatedVisibility(
                visible = isLoading && loadingProgress in 1..99 && errorState == null && buildProgressText == null,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.TopCenter)
            ) {
                LinearProgressIndicator(
                    progress = { loadingProgress / 100f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp),
                    color = Color(appItem.iconColorHex),
                    trackColor = Color.Transparent
                )
            }

            // Offline pill only for remote URL apps
            AnimatedVisibility(
                visible = !appItem.isLocal && !isOnline && errorState == null,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    tonalElevation = 4.dp,
                    shadowElevation = 4.dp
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WifiOff,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "오프라인 상태입니다",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }

            // On-device build progress overlay for Vite / React / TS source apps
            val activeBuildMsg = buildProgressText
            if (activeBuildMsg != null) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator()
                        Spacer(modifier = Modifier.height(20.dp))
                        Text(
                            text = "${appItem.name} 빌드 중",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = activeBuildMsg,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            // Offline / Error Screen overlay
            val activeError = errorState
            if (activeError != null && activeBuildMsg == null) {
                OfflineErrorOverlay(
                    error = activeError,
                    appName = appItem.name,
                    canRebuild = appItem.sourceType == WebAppSourceType.LOCAL_VITE_SOURCE,
                    onRetry = {
                        if (appItem.sourceType == WebAppSourceType.LOCAL_VITE_SOURCE &&
                            appItem.buildStatus != BuildStatus.READY
                        ) {
                            lifecycleScope.launch { runOnDeviceBuildAndLoad(appItem) }
                        } else {
                            reloadCurrentPage()
                        }
                    },
                    onClearCacheRetry = { clearCacheAndReload() },
                    onGoHome = { returnToLauncher() }
                )
            }

            // Discreet floating quick-menu button
            if (fullscreenCustomView == null && activeBuildMsg == null) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 14.dp, bottom = 18.dp)
                        .alpha(0.45f)
                        .clip(CircleShape)
                        .clickable { showQuickMenu = true },
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    shadowElevation = 4.dp
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreHoriz,
                        contentDescription = "웹앱 메뉴 열기",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .padding(10.dp)
                            .size(20.dp)
                    )
                }
            }

            val customView = fullscreenCustomView
            if (customView != null) {
                AndroidView(
                    factory = { ctx ->
                        FrameLayout(ctx).apply {
                            setBackgroundColor(android.graphics.Color.BLACK)
                            (customView.parent as? ViewGroup)?.removeView(customView)
                            addView(
                                customView,
                                FrameLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                            )
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        if (showQuickMenu) {
            ModalBottomSheet(onDismissRequest = { showQuickMenu = false }) {
                WebAppQuickMenuSheet(
                    title = pageTitle.ifBlank { appItem.name },
                    subtitle = if (appItem.isLocal) {
                        "${appItem.detectedStack ?: "로컬 웹앱"} · 기기 내부 실행"
                    } else {
                        currentUrl.ifBlank { appItem.url }
                    },
                    isLocal = appItem.isLocal,
                    canRebuild = appItem.sourceType == WebAppSourceType.LOCAL_VITE_SOURCE,
                    canGoBack = ::webView.isInitialized && webView.canGoBack(),
                    desktopMode = desktopMode,
                    immersiveMode = immersiveMode,
                    onBack = {
                        showQuickMenu = false
                        if (webView.canGoBack()) webView.goBack()
                    },
                    onReload = {
                        showQuickMenu = false
                        reloadCurrentPage()
                    },
                    onGoStartUrl = {
                        showQuickMenu = false
                        errorState = null
                        webView.loadUrl(appItem.url)
                    },
                    onRebuild = {
                        showQuickMenu = false
                        lifecycleScope.launch { runOnDeviceBuildAndLoad(appItem) }
                    },
                    onToggleDesktop = { enabled ->
                        desktopMode = enabled
                        applyUserAgent(enabled)
                        webView.reload()
                        lifecycleScope.launch {
                            val updated = appItem.copy(desktopMode = enabled)
                            appItem = updated
                            repository.upsert(updated)
                        }
                    },
                    onToggleImmersive = { enabled ->
                        immersiveMode = enabled
                        applySystemBarsMode(enabled)
                        lifecycleScope.launch {
                            val updated = appItem.copy(fullScreenImmersive = enabled)
                            appItem = updated
                            repository.upsert(updated)
                        }
                    },
                    onPinShortcut = {
                        showQuickMenu = false
                        lifecycleScope.launch {
                            when (val res = ShortcutHelper.requestPinShortcut(this@WebAppActivity, appItem)) {
                                PinShortcutResult.Requested -> Toast.makeText(
                                    this@WebAppActivity,
                                    "홈 화면 바로가기 추가를 요청했습니다.",
                                    Toast.LENGTH_SHORT
                                ).show()
                                PinShortcutResult.NotSupported -> Toast.makeText(
                                    this@WebAppActivity,
                                    "현재 런처에서 홈 화면 바로가기를 지원하지 않습니다.",
                                    Toast.LENGTH_SHORT
                                ).show()
                                is PinShortcutResult.Failed -> Toast.makeText(
                                    this@WebAppActivity,
                                    res.message,
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    },
                    onShareUrl = {
                        showQuickMenu = false
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, pageTitle.ifBlank { appItem.name })
                            putExtra(Intent.EXTRA_TEXT, currentUrl.ifBlank { appItem.url })
                        }
                        startActivity(Intent.createChooser(shareIntent, "주소 공유"))
                    },
                    onOpenExternal = {
                        showQuickMenu = false
                        runCatching {
                            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(currentUrl.ifBlank { appItem.url })))
                        }
                    },
                    onReturnLauncher = {
                        showQuickMenu = false
                        returnToLauncher()
                    }
                )
            }
        }

        val prompt = activePermissionPrompt
        if (prompt != null) {
            AlertDialog(
                onDismissRequest = { prompt.onDeny() },
                title = { Text(text = "웹앱 권한 요청") },
                text = {
                    Text(
                        text = "${prompt.origin}에서 ${prompt.requestedLabels.joinToString(", ")} 접근을 요청했습니다. 허용하시겠습니까?"
                    )
                },
                confirmButton = {
                    Button(onClick = { prompt.onAllow() }) {
                        Text("허용")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { prompt.onDeny() }) {
                        Text("거부")
                    }
                }
            )
        }
    }
}

@Composable
private fun OfflineErrorOverlay(
    error: WebErrorState,
    appName: String,
    canRebuild: Boolean,
    onRetry: () -> Unit,
    onClearCacheRetry: () -> Unit,
    onGoHome: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.size(76.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.CloudOff,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.size(38.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            Text(
                text = error.title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = error.description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            if (error.failingUrl.isNotBlank()) {
                Spacer(modifier = Modifier.height(12.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Text(
                        text = "$appName · ${UrlUtils.extractHost(error.failingUrl).ifBlank { error.failingUrl }}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(28.dp))

            Button(
                onClick = onRetry,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    if (canRebuild) Icons.Rounded.Build else Icons.Rounded.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(if (canRebuild) "다시 빌드 및 실행" else "다시 시도")
            }

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedButton(
                onClick = onClearCacheRetry,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("캐시 비우고 새로고침")
            }

            Spacer(modifier = Modifier.height(6.dp))

            TextButton(onClick = onGoHome) {
                Icon(Icons.Rounded.GridView, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("WebDeck 런처로 돌아가기")
            }
        }
    }
}

@Composable
private fun WebAppQuickMenuSheet(
    title: String,
    subtitle: String,
    isLocal: Boolean,
    canRebuild: Boolean,
    canGoBack: Boolean,
    desktopMode: Boolean,
    immersiveMode: Boolean,
    onBack: () -> Unit,
    onReload: () -> Unit,
    onGoStartUrl: () -> Unit,
    onRebuild: () -> Unit,
    onToggleDesktop: (Boolean) -> Unit,
    onToggleImmersive: (Boolean) -> Unit,
    onPinShortcut: () -> Unit,
    onShareUrl: () -> Unit,
    onOpenExternal: () -> Unit,
    onReturnLauncher: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(bottom = 16.dp)
    ) {
        Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            QuickActionTile(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                label = "뒤로",
                enabled = canGoBack,
                onClick = onBack
            )
            QuickActionTile(
                icon = Icons.Rounded.Refresh,
                label = "새로고침",
                onClick = onReload
            )
            QuickActionTile(
                icon = Icons.Rounded.Home,
                label = "첫 화면",
                onClick = onGoStartUrl
            )
            if (!isLocal) {
                QuickActionTile(
                    icon = Icons.Rounded.Share,
                    label = "공유",
                    onClick = onShareUrl
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        HorizontalDivider()

        ListItem(
            headlineContent = { Text("데스크톱(PC) 모드") },
            leadingContent = { Icon(Icons.Rounded.DesktopWindows, contentDescription = null) },
            trailingContent = {
                Switch(checked = desktopMode, onCheckedChange = onToggleDesktop)
            }
        )

        ListItem(
            headlineContent = { Text("전체 화면 몰입 모드") },
            supportingContent = { Text("상단 상태바와 하단 바를 숨깁니다") },
            leadingContent = {
                Icon(
                    if (immersiveMode) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                    contentDescription = null
                )
            },
            trailingContent = {
                Switch(checked = immersiveMode, onCheckedChange = onToggleImmersive)
            }
        )

        HorizontalDivider()

        if (canRebuild) {
            ListItem(
                headlineContent = { Text("소스 다시 빌드") },
                supportingContent = { Text("온디바이스 esbuild로 번들을 재생성합니다") },
                leadingContent = { Icon(Icons.Rounded.Build, contentDescription = null) },
                modifier = Modifier.clickable(onClick = onRebuild)
            )
        }

        ListItem(
            headlineContent = { Text("홈 화면에 바로가기 추가") },
            leadingContent = { Icon(Icons.AutoMirrored.Rounded.AddToHomeScreen, contentDescription = null) },
            modifier = Modifier.clickable(onClick = onPinShortcut)
        )

        if (!isLocal) {
            ListItem(
                headlineContent = { Text("기본 브라우저로 열기") },
                leadingContent = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null) },
                modifier = Modifier.clickable(onClick = onOpenExternal)
            )
        }

        ListItem(
            headlineContent = { Text("WebDeck 런처로 이동") },
            leadingContent = { Icon(Icons.Rounded.GridView, contentDescription = null) },
            modifier = Modifier.clickable(onClick = onReturnLauncher)
        )
    }
}

@Composable
private fun QuickActionTile(
    icon: ImageVector,
    label: String,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .alpha(if (enabled) 1f else 0.38f)
    ) {
        Icon(imageVector = icon, contentDescription = label)
        Spacer(modifier = Modifier.height(4.dp))
        Text(text = label, style = MaterialTheme.typography.labelSmall)
    }
}
