package com.webdeck.launcher.data

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
enum class WebAppSourceType {
    LOCAL_STATIC,
    LOCAL_VITE_SOURCE,
    REMOTE_URL
}

@Serializable
enum class BuildStatus {
    READY,
    NEEDS_BUILD,
    BUILDING,
    FAILED
}

@Serializable
data class WebAppItem(
    val id: String = generateSafeAppId(),
    val name: String,
    val url: String,
    val sourceType: WebAppSourceType = WebAppSourceType.REMOTE_URL,
    /** Relative subdirectory inside filesDir/webapps/<id>/ that holds runnable index.html */
    val localServeDir: String? = null,
    /** Relative subdirectory inside filesDir/webapps/<id>/ that holds Vite/TS source files */
    val localSourceDir: String? = null,
    val buildStatus: BuildStatus = BuildStatus.READY,
    val buildError: String? = null,
    val detectedStack: String? = null,
    val fileCount: Int = 0,
    val totalSizeBytes: Long = 0L,
    val iconColorHex: Long = 0xFF2563EB,
    val iconEmoji: String? = null,
    val faviconUrl: String? = if (sourceType == WebAppSourceType.REMOTE_URL) {
        UrlUtils.buildFaviconUrl(url)
    } else {
        null
    },
    val desktopMode: Boolean = false,
    val fullScreenImmersive: Boolean = false,
    val pullToRefreshEnabled: Boolean = true,
    val allowMediaCapture: Boolean = true,
    val allowGeolocation: Boolean = true,
    val lastOpenedAt: Long = 0L,
    val createdAt: Long = System.currentTimeMillis()
) {
    val isLocal: Boolean
        get() = sourceType != WebAppSourceType.REMOTE_URL

    companion object {
        const val LOCAL_VIRTUAL_DOMAIN = "webdeck.local"

        fun generateSafeAppId(): String {
            return "app-" + UUID.randomUUID().toString().replace("-", "").take(10).lowercase()
        }

        fun virtualOriginFor(appId: String): String {
            val safeHost = appId.lowercase().replace(Regex("[^a-z0-9-]"), "").ifBlank { "app" }
            return "https://$safeHost.$LOCAL_VIRTUAL_DOMAIN/"
        }

        fun virtualHostFor(appId: String): String {
            val safeHost = appId.lowercase().replace(Regex("[^a-z0-9-]"), "").ifBlank { "app" }
            return "$safeHost.$LOCAL_VIRTUAL_DOMAIN"
        }
    }
}

object WebAppColors {
    val palette: List<Long> = listOf(
        0xFF2563EB, // Blue
        0xFF0F766E, // Teal
        0xFF16A34A, // Green
        0xFFEA580C, // Orange
        0xFFDC2626, // Red
        0xFF7C3AED, // Violet
        0xFFDB2777, // Pink
        0xFF334155  // Slate
    )

    fun colorForSeed(seed: String): Long {
        val index = (seed.hashCode() and 0x7FFFFFFF) % palette.size
        return palette[index]
    }
}
