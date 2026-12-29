package com.webdeck.launcher.local

import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.net.URLDecoder
import java.util.Locale

/**
 * Serves a local web app directory under a dedicated virtual HTTPS origin
 * (`https://<app-id>.webdeck.local/`) via WebView's `shouldInterceptRequest`.
 *
 * Benefits over `file://`:
 * - Proper HTTPS Secure Context (`window.isSecureContext === true`)
 * - Full ES module (`<script type="module">`) and root-relative (`/assets/...`) support
 * - Per-app isolated `localStorage`, `IndexedDB`, and cookies
 * - Automatic SPA history fallback to `index.html`
 */
class LocalWebAppServer(
    val virtualHost: String,
    private val serveRootDir: File
) {

    fun shouldIntercept(uri: Uri?): Boolean {
        val host = uri?.host?.lowercase(Locale.ROOT) ?: return false
        return host == virtualHost.lowercase(Locale.ROOT)
    }

    fun intercept(request: WebResourceRequest): WebResourceResponse? {
        val uri = request.url ?: return null
        if (!shouldIntercept(uri)) return null

        val decodedPath = runCatching {
            URLDecoder.decode(uri.path ?: "/", "UTF-8")
        }.getOrDefault(uri.path ?: "/")

        val cleanRelPath = decodedPath.trimStart('/')
        val canonicalRoot = runCatching { serveRootDir.canonicalFile }.getOrNull()
            ?: return notFoundResponse()
        val rootPrefix = canonicalRoot.path + File.separator

        val requestedFile = if (cleanRelPath.isEmpty()) {
            File(canonicalRoot, "index.html")
        } else {
            val candidate = File(canonicalRoot, cleanRelPath)
            if (candidate.isDirectory) File(candidate, "index.html") else candidate
        }

        val canonicalTarget = runCatching { requestedFile.canonicalFile }.getOrNull()
            ?: return notFoundResponse()

        // Guard against path traversal
        if (canonicalTarget.path != canonicalRoot.path && !canonicalTarget.path.startsWith(rootPrefix)) {
            return forbiddenResponse()
        }

        if (canonicalTarget.isFile) {
            return fileResponse(canonicalTarget)
        }

        // SPA history fallback (e.g. /portfolio, /settings -> index.html)
        val hasAssetExtension = cleanRelPath.substringAfterLast('/').contains('.')
        val acceptHeader = request.requestHeaders["Accept"].orEmpty()
        if (request.isForMainFrame || (!hasAssetExtension && acceptHeader.contains("text/html"))) {
            val indexFile = File(canonicalRoot, "index.html")
            if (indexFile.isFile) {
                return fileResponse(indexFile)
            }
        }

        return notFoundResponse()
    }

    private fun fileResponse(file: File): WebResourceResponse {
        val (mime, encoding) = MimeTypeHelper.mimeAndEncodingFor(file.name)
        val headers = mapOf(
            "Access-Control-Allow-Origin" to "*",
            "Cache-Control" to "no-cache"
        )
        if (mime == "text/html") {
            val html = runCatching { file.readText(Charsets.UTF_8) }.getOrNull()
            if (html != null) {
                val injected = injectEarlyScript(
                    html,
                    com.webdeck.launcher.ui.webapp.DataUrlDownloadHelper.buildDownloadNameCaptureShim()
                )
                return WebResourceResponse(
                    mime,
                    "UTF-8",
                    200,
                    "OK",
                    headers,
                    ByteArrayInputStream(injected.toByteArray(Charsets.UTF_8))
                )
            }
        }
        return WebResourceResponse(
            mime,
            encoding,
            200,
            "OK",
            headers,
            FileInputStream(file)
        )
    }

    companion object {
        internal fun injectEarlyScript(html: String, scriptBody: String): String {
            val tag = "<script>\n$scriptBody\n</script>\n"
            val headRegex = Regex("<head\\b[^>]*>", RegexOption.IGNORE_CASE)
            val match = headRegex.find(html)
            return if (match != null) {
                val insertPos = match.range.last + 1
                html.substring(0, insertPos) + "\n" + tag + html.substring(insertPos)
            } else {
                tag + html
            }
        }
    }

    private fun notFoundResponse(): WebResourceResponse {
        return WebResourceResponse(
            "text/plain",
            "UTF-8",
            404,
            "Not Found",
            mapOf("Cache-Control" to "no-store"),
            ByteArrayInputStream("404 Not Found".toByteArray(Charsets.UTF_8))
        )
    }

    private fun forbiddenResponse(): WebResourceResponse {
        return WebResourceResponse(
            "text/plain",
            "UTF-8",
            403,
            "Forbidden",
            mapOf("Cache-Control" to "no-store"),
            ByteArrayInputStream("403 Forbidden".toByteArray(Charsets.UTF_8))
        )
    }
}

object MimeTypeHelper {
    fun mimeAndEncodingFor(filename: String): Pair<String, String?> {
        val ext = filename.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return when (ext) {
            "html", "htm" -> "text/html" to "UTF-8"
            "js", "mjs", "cjs" -> "application/javascript" to "UTF-8"
            "css" -> "text/css" to "UTF-8"
            "json", "map", "webmanifest" -> "application/json" to "UTF-8"
            "svg" -> "image/svg+xml" to "UTF-8"
            "txt", "md", "csv" -> "text/plain" to "UTF-8"
            "xml" -> "application/xml" to "UTF-8"
            "wasm" -> "application/wasm" to null
            "png" -> "image/png" to null
            "jpg", "jpeg" -> "image/jpeg" to null
            "gif" -> "image/gif" to null
            "webp" -> "image/webp" to null
            "ico" -> "image/x-icon" to null
            "avif" -> "image/avif" to null
            "woff" -> "font/woff" to null
            "woff2" -> "font/woff2" to null
            "ttf" -> "font/ttf" to null
            "otf" -> "font/otf" to null
            "mp3" -> "audio/mpeg" to null
            "wav" -> "audio/wav" to null
            "ogg" -> "audio/ogg" to null
            "mp4" -> "video/mp4" to null
            "webm" -> "video/webm" to null
            "pdf" -> "application/pdf" to null
            else -> "application/octet-stream" to null
        }
    }
}
