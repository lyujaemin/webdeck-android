package com.webdeck.launcher.local

import android.annotation.SuppressLint
import android.content.Context
import android.util.Base64
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File

data class OnDeviceBuildResult(
    val entryPoint: String,
    val externalCount: Int,
    val tailwindVersion: Int
)

/**
 * Runs the bundled `esbuild-wasm` compiler inside an off-screen Android WebView to bundle
 * Vite / React / TypeScript / JSX / CSS source projects directly on the device into runnable
 * `built/index.html`, `built/bundle.js`, and `built/bundle.css`.
 */
object OnDeviceBundler {

    private const val BUILDER_HOST = "builder.webdeck.local"
    private const val BUILD_TIMEOUT_MS = 90_000L

    @SuppressLint("SetJavaScriptEnabled")
    suspend fun buildProject(
        context: Context,
        sourceDir: File,
        builtDir: File,
        onProgress: (String) -> Unit
    ): Result<OnDeviceBuildResult> {
        val canonicalSource = sourceDir.canonicalFile
        val canonicalBuilt = builtDir.canonicalFile.apply { mkdirs() }

        // Ensure static files from public/ are copied into built/
        val publicDir = File(canonicalSource, "public")
        if (publicDir.isDirectory) {
            publicDir.copyRecursively(canonicalBuilt, overwrite = true)
        }

        val deferred = CompletableDeferred<Result<OnDeviceBuildResult>>()
        var builderWebView: WebView? = null

        return try {
            withTimeout(BUILD_TIMEOUT_MS) {
                withContext(Dispatchers.Main) {
                    val webView = WebView(context.applicationContext).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = false
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                    }
                    builderWebView = webView

                    val bridge = BuilderJsBridge(
                        sourceRoot = canonicalSource,
                        builtRoot = canonicalBuilt,
                        onProgress = onProgress,
                        onSuccess = { metaJson ->
                            val parsed = runCatching {
                                val obj = JSONObject(metaJson)
                                OnDeviceBuildResult(
                                    entryPoint = obj.optString("entryPoint", ""),
                                    externalCount = obj.optInt("externalCount", 0),
                                    tailwindVersion = obj.optInt("tailwindVersion", 0)
                                )
                            }.getOrElse {
                                OnDeviceBuildResult(entryPoint = "", externalCount = 0, tailwindVersion = 0)
                            }
                            deferred.complete(Result.success(parsed))
                        },
                        onError = { message ->
                            deferred.complete(Result.failure(RuntimeException(message)))
                        }
                    )

                    webView.addJavascriptInterface(bridge, "WebDeckBuilderBridge")

                    webView.webChromeClient = object : WebChromeClient() {
                        override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                            if (consoleMessage?.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                                val msg = consoleMessage.message().orEmpty()
                                if (msg.isNotBlank() && !deferred.isCompleted &&
                                    (msg.contains("Uncaught") || msg.contains("SyntaxError"))
                                ) {
                                    deferred.complete(Result.failure(RuntimeException(msg)))
                                }
                            }
                            return true
                        }
                    }

                    webView.webViewClient = object : WebViewClient() {
                        override fun shouldInterceptRequest(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): WebResourceResponse? {
                            val uri = request?.url ?: return null
                            if (uri.host != BUILDER_HOST) return null
                            val assetName = (uri.path ?: "/index.html").trimStart('/').ifBlank { "index.html" }
                            return serveBuilderAsset(context, assetName)
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            super.onPageFinished(view, url)
                            view?.evaluateJavascript("window.runWebDeckBuild();", null)
                        }
                    }

                    onProgress("빌드 환경 준비 중...")
                    webView.loadUrl("https://$BUILDER_HOST/index.html")
                }

                deferred.await()
            }
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            withContext(Dispatchers.Main) {
                builderWebView?.let { wv ->
                    wv.stopLoading()
                    wv.removeJavascriptInterface("WebDeckBuilderBridge")
                    wv.destroy()
                }
                builderWebView = null
            }
        }
    }

    private fun serveBuilderAsset(context: Context, assetName: String): WebResourceResponse {
        val allowed = setOf("index.html", "esbuild-browser.min.js", "bundler.js", "esbuild.wasm")
        if (assetName !in allowed) {
            return WebResourceResponse(
                "text/plain",
                "UTF-8",
                404,
                "Not Found",
                emptyMap(),
                ByteArrayInputStream("Not Found".toByteArray())
            )
        }
        val (mime, encoding) = MimeTypeHelper.mimeAndEncodingFor(assetName)
        return runCatching {
            val stream = context.assets.open("builder/$assetName")
            WebResourceResponse(
                mime,
                encoding,
                200,
                "OK",
                mapOf(
                    "Access-Control-Allow-Origin" to "*",
                    "Cache-Control" to "no-store"
                ),
                stream
            )
        }.getOrElse {
            WebResourceResponse(
                "text/plain",
                "UTF-8",
                500,
                "Asset Error",
                emptyMap(),
                ByteArrayInputStream("Asset missing: $assetName".toByteArray())
            )
        }
    }

    private class BuilderJsBridge(
        private val sourceRoot: File,
        private val builtRoot: File,
        private val onProgress: (String) -> Unit,
        private val onSuccess: (String) -> Unit,
        private val onError: (String) -> Unit
    ) {
        private val sourcePrefix = sourceRoot.canonicalPath + File.separator
        private val builtPrefix = builtRoot.canonicalPath + File.separator

        @JavascriptInterface
        fun listFiles(): String {
            val array = JSONArray()
            sourceRoot.walkTopDown().forEach { file ->
                if (file.isFile) {
                    val rel = file.relativeTo(sourceRoot).path.replace('\\', '/')
                    array.put(rel)
                }
            }
            return array.toString()
        }

        @JavascriptInterface
        fun readFileText(relPath: String): String {
            val target = resolveSafe(sourceRoot, sourcePrefix, relPath)
            return target.readText(Charsets.UTF_8)
        }

        @JavascriptInterface
        fun readFileBase64(relPath: String): String {
            val target = resolveSafe(sourceRoot, sourcePrefix, relPath)
            return Base64.encodeToString(target.readBytes(), Base64.NO_WRAP)
        }

        @JavascriptInterface
        fun writeOutputFile(relPath: String, content: String) {
            val target = resolveSafe(builtRoot, builtPrefix, relPath)
            target.parentFile?.mkdirs()
            target.writeText(content, Charsets.UTF_8)
        }

        @JavascriptInterface
        fun onProgress(stage: String) {
            onProgress.invoke(stage)
        }

        @JavascriptInterface
        fun onSuccess(metaJson: String) {
            onSuccess.invoke(metaJson)
        }

        @JavascriptInterface
        fun onError(message: String) {
            onError.invoke(message)
        }

        private fun resolveSafe(root: File, prefix: String, relPath: String): File {
            val candidate = File(root, relPath).canonicalFile
            if (!candidate.path.startsWith(prefix)) {
                throw SecurityException("Access denied outside workspace: $relPath")
            }
            return candidate
        }
    }
}
