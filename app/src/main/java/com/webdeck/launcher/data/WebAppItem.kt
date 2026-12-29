package com.webdeck.launcher.data

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
data class WebAppItem(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val url: String,
    val iconColorHex: Long = 0xFF2563EB,
    val iconEmoji: String? = null,
    val faviconUrl: String? = UrlUtils.buildFaviconUrl(url),
    val desktopMode: Boolean = false,
    val fullScreenImmersive: Boolean = false,
    val pullToRefreshEnabled: Boolean = true,
    val allowMediaCapture: Boolean = true,
    val allowGeolocation: Boolean = true,
    val lastOpenedAt: Long = 0L,
    val createdAt: Long = System.currentTimeMillis()
)

data class WebAppPreset(
    val name: String,
    val url: String,
    val iconColorHex: Long,
    val iconEmoji: String? = null
)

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

object PresetWebApps {
    val quickPresets: List<WebAppPreset> = listOf(
        WebAppPreset("ChatGPT", "https://chatgpt.com", 0xFF0F766E),
        WebAppPreset("YouTube", "https://m.youtube.com", 0xFFDC2626),
        WebAppPreset("Notion", "https://www.notion.so", 0xFF334155),
        WebAppPreset("GitHub", "https://github.com", 0xFF1E293B),
        WebAppPreset("네이버 지도", "https://m.map.naver.com", 0xFF16A34A),
        WebAppPreset("Google Calendar", "https://calendar.google.com", 0xFF2563EB),
        WebAppPreset("Figma", "https://www.figma.com", 0xFF7C3AED),
        WebAppPreset("Wikipedia", "https://ko.m.wikipedia.org", 0xFF475569)
    )

    fun defaultStarterApps(): List<WebAppItem> = listOf(
        WebAppItem(
            id = "starter-chatgpt",
            name = "ChatGPT",
            url = "https://chatgpt.com",
            iconColorHex = 0xFF0F766E
        ),
        WebAppItem(
            id = "starter-github",
            name = "GitHub",
            url = "https://github.com",
            iconColorHex = 0xFF334155
        ),
        WebAppItem(
            id = "starter-naver-map",
            name = "네이버 지도",
            url = "https://m.map.naver.com",
            iconColorHex = 0xFF16A34A
        ),
        WebAppItem(
            id = "starter-youtube",
            name = "YouTube",
            url = "https://m.youtube.com",
            iconColorHex = 0xFFDC2626
        )
    )
}
