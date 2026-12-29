package com.webdeck.launcher.ui.webapp

import android.content.ContentValues
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import java.io.File
import java.io.FileOutputStream

/**
 * SwipeRefreshLayout subclass that only allows pull-to-refresh when the WebView is scrolled
 * all the way to the top, preventing accidental refreshes during vertical page scrolling.
 */
class WebViewSwipeRefreshLayout(context: Context) : SwipeRefreshLayout(context) {
    var targetWebView: WebView? = null

    override fun canChildScrollUp(): Boolean {
        val webView = targetWebView ?: return super.canChildScrollUp()
        return webView.scrollY > 0
    }
}

data class WebErrorState(
    val errorCode: Int,
    val title: String,
    val description: String,
    val failingUrl: String
)

object WebErrorMapper {
    fun fromWebViewError(errorCode: Int, rawDescription: String?, failingUrl: String): WebErrorState {
        val (title, description) = when (errorCode) {
            WebViewClient.ERROR_HOST_LOOKUP,
            WebViewClient.ERROR_CONNECT,
            WebViewClient.ERROR_IO -> {
                "인터넷에 연결할 수 없습니다" to "네트워크 연결 상태(Wi-Fi 또는 모바일 데이터)를 확인한 뒤 다시 시도해 주세요."
            }
            WebViewClient.ERROR_TIMEOUT -> {
                "응답 시간이 초과되었습니다" to "서버 응답이 지연되고 있습니다. 잠시 후 다시 시도해 주세요."
            }
            WebViewClient.ERROR_FAILED_SSL_HANDSHAKE -> {
                "보안 연결(SSL) 오류" to "이 사이트의 보안 인증서를 확인할 수 없어 연결이 중단되었습니다."
            }
            WebViewClient.ERROR_REDIRECT_LOOP -> {
                "리다이렉션이 너무 많습니다" to "캐시 또는 쿠키 문제일 수 있습니다. 캐시를 비우고 다시 시도해 보세요."
            }
            else -> {
                "페이지를 불러올 수 없습니다" to (rawDescription?.takeIf { it.isNotBlank() }
                    ?: "웹 페이지를 표시하는 중 문제가 발생했습니다.")
            }
        }
        return WebErrorState(
            errorCode = errorCode,
            title = title,
            description = description,
            failingUrl = failingUrl
        )
    }

    fun fromHttpStatus(statusCode: Int, failingUrl: String): WebErrorState {
        val title = when (statusCode) {
            404 -> "페이지를 찾을 수 없습니다 (404)"
            403 -> "접근이 제한되었습니다 (403)"
            in 500..599 -> "서버 오류가 발생했습니다 ($statusCode)"
            else -> "HTTP 오류가 발생했습니다 ($statusCode)"
        }
        val desc = when (statusCode) {
            in 500..599 -> "웹앱 서버에 일시적인 문제가 있습니다. 잠시 후 다시 시도해 주세요."
            else -> "요청한 주소를 불러오지 못했습니다. 주소를 확인하거나 다시 시도해 주세요."
        }
        return WebErrorState(
            errorCode = statusCode,
            title = title,
            description = desc,
            failingUrl = failingUrl
        )
    }
}

object NetworkMonitor {
    fun isCurrentlyOnline(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return true
        val activeNetwork = cm.activeNetwork ?: return false
        val capabilities = cm.getNetworkCapabilities(activeNetwork) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    fun registerCallback(
        context: Context,
        onStateChanged: (Boolean) -> Unit
    ): ConnectivityManager.NetworkCallback? {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return null
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                onStateChanged(true)
            }

            override fun onLost(network: Network) {
                onStateChanged(isCurrentlyOnline(context))
            }

            override fun onCapabilitiesChanged(
                network: Network,
                networkCapabilities: NetworkCapabilities
            ) {
                val online = networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                onStateChanged(online)
            }
        }
        return runCatching {
            cm.registerDefaultNetworkCallback(callback)
            callback
        }.getOrNull()
    }

    fun unregisterCallback(context: Context, callback: ConnectivityManager.NetworkCallback?) {
        if (callback == null) return
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return
        runCatching { cm.unregisterNetworkCallback(callback) }
    }
}

object DataUrlDownloadHelper {
    /**
     * Saves a data: URI (such as base64 exports or converted blob: downloads) into the system
     * Downloads folder using MediaStore on API 29+ or direct file write on API 26-28.
     */
    fun saveDataUrlToDownloads(
        context: Context,
        dataUrl: String,
        suggestedFilename: String,
        fallbackMimeType: String = "application/octet-stream"
    ): Result<String> = runCatching {
        val commaIndex = dataUrl.indexOf(',')
        require(commaIndex > 0) { "잘못된 데이터 URL 형식입니다." }

        val header = dataUrl.substring(5, commaIndex) // after "data:"
        val payload = dataUrl.substring(commaIndex + 1)
        val mimeType = header.substringBefore(';').ifBlank { fallbackMimeType }
        val isBase64 = header.contains(";base64", ignoreCase = true)

        val bytes = if (isBase64) {
            Base64.decode(payload, Base64.DEFAULT)
        } else {
            java.net.URLDecoder.decode(payload, "UTF-8").toByteArray(Charsets.UTF_8)
        }

        val safeName = suggestedFilename.replace(Regex("[\\\\/:*?\"<>|]"), "_")
            .ifBlank { "download_${System.currentTimeMillis()}" }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: error("다운로드 파일을 생성할 수 없습니다.")
            resolver.openOutputStream(uri)?.use { out ->
                out.write(bytes)
            } ?: error("다운로드 스트림을 열 수 없습니다.")

            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        } else {
            @Suppress("DEPRECATION")
            val downloadsDir = Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_DOWNLOADS
            )
            if (!downloadsDir.exists()) downloadsDir.mkdirs()
            val outFile = File(downloadsDir, safeName)
            FileOutputStream(outFile).use { it.write(bytes) }
        }
        safeName
    }

    fun buildDownloadNameCaptureShim(): String = """
        (function() {
            if (window.__webdeckDownloadHooked) return;
            window.__webdeckDownloadHooked = true;
            document.addEventListener('click', function(e) {
                var el = e.target && e.target.closest ? e.target.closest('a[download]') : null;
                if (el) {
                    var dl = el.getAttribute('download');
                    if (dl) window.__webdeckLastDownloadName = dl;
                }
            }, true);
        })();
    """.trimIndent()

    fun buildBlobFetchJs(blobUrl: String, filename: String, mimeType: String): String {
        val escapedUrl = blobUrl.replace("\\", "\\\\").replace("'", "\\'")
        val escapedName = filename.replace("\\", "\\\\").replace("'", "\\'")
        val escapedMime = mimeType.replace("\\", "\\\\").replace("'", "\\'")
        return """
            (function() {
                var targetName = window.__webdeckLastDownloadName || '$escapedName';
                window.__webdeckLastDownloadName = null;
                fetch('$escapedUrl')
                    .then(function(res) { return res.blob(); })
                    .then(function(blob) {
                        var reader = new FileReader();
                        reader.onloadend = function() {
                            if (window.WebDeckDownloadBridge && reader.result) {
                                window.WebDeckDownloadBridge.onBlobData(reader.result, targetName, '$escapedMime');
                            }
                        };
                        reader.readAsDataURL(blob);
                    })
                    .catch(function(err) {
                        if (window.WebDeckDownloadBridge) {
                            window.WebDeckDownloadBridge.onBlobError(String(err));
                        }
                    });
            })();
        """.trimIndent()
    }
}

object UserAgentHelper {
    private const val DESKTOP_USER_AGENT =
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    fun buildMobileUserAgent(defaultUserAgent: String): String {
        // Removing "; wv" improves compatibility with OAuth and modern web apps
        return defaultUserAgent
            .replace("; wv)", ")")
            .replace("Version/4.0 ", "")
    }

    fun desktopUserAgent(): String = DESKTOP_USER_AGENT
}
