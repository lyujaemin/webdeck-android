package com.webdeck.launcher.shortcut

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.webdeck.launcher.data.WebAppItem
import com.webdeck.launcher.data.WebAppSourceType
import com.webdeck.launcher.ui.webapp.WebAppActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

sealed interface PinShortcutResult {
    data object Requested : PinShortcutResult
    data object NotSupported : PinShortcutResult
    data class Failed(val message: String) : PinShortcutResult
}

object ShortcutHelper {

    fun buildLaunchIntent(context: Context, app: WebAppItem): Intent {
        return Intent(context, WebAppActivity::class.java).apply {
            action = WebAppActivity.ACTION_OPEN_WEBAPP
            data = Uri.parse(app.url)
            putExtra(WebAppActivity.EXTRA_APP_ID, app.id)
            putExtra(WebAppActivity.EXTRA_APP_NAME, app.name)
            putExtra(WebAppActivity.EXTRA_APP_URL, app.url)
            putExtra(WebAppActivity.EXTRA_SOURCE_TYPE, app.sourceType.name)
            putExtra(WebAppActivity.EXTRA_LOCAL_SERVE_DIR, app.localServeDir)
            putExtra(WebAppActivity.EXTRA_LOCAL_SOURCE_DIR, app.localSourceDir)
            putExtra(WebAppActivity.EXTRA_THEME_COLOR, app.iconColorHex)
            putExtra(WebAppActivity.EXTRA_DESKTOP_MODE, app.desktopMode)
            putExtra(WebAppActivity.EXTRA_IMMERSIVE, app.fullScreenImmersive)
            putExtra(WebAppActivity.EXTRA_PULL_TO_REFRESH, app.pullToRefreshEnabled)
            putExtra(WebAppActivity.EXTRA_ALLOW_MEDIA, app.allowMediaCapture)
            putExtra(WebAppActivity.EXTRA_ALLOW_GEO, app.allowGeolocation)
            addFlags(Intent.FLAG_ACTIVITY_NEW_DOCUMENT)
        }
    }

    suspend fun requestPinShortcut(context: Context, app: WebAppItem): PinShortcutResult {
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(context)) {
            return PinShortcutResult.NotSupported
        }

        return try {
            val icon = createShortcutIcon(app)
            val shortcutInfo = ShortcutInfoCompat.Builder(context, shortcutIdFor(app.id))
                .setShortLabel(app.name.take(24).ifBlank { "WebApp" })
                .setLongLabel(app.name.take(48).ifBlank { app.url })
                .setIcon(icon)
                .setIntent(buildLaunchIntent(context, app))
                .build()

            val requested = ShortcutManagerCompat.requestPinShortcut(context, shortcutInfo, null)
            if (requested) {
                PinShortcutResult.Requested
            } else {
                PinShortcutResult.Failed("홈 화면 바로가기 요청을 처리할 수 없습니다.")
            }
        } catch (e: Exception) {
            PinShortcutResult.Failed(e.localizedMessage ?: "바로가기 생성 중 오류가 발생했습니다.")
        }
    }

    suspend fun pushDynamicShortcut(context: Context, app: WebAppItem) {
        runCatching {
            val icon = createShortcutIcon(app)
            val shortcutInfo = ShortcutInfoCompat.Builder(context, shortcutIdFor(app.id))
                .setShortLabel(app.name.take(24).ifBlank { "WebApp" })
                .setLongLabel(app.name.take(48).ifBlank { app.url })
                .setIcon(icon)
                .setIntent(buildLaunchIntent(context, app))
                .build()
            ShortcutManagerCompat.pushDynamicShortcut(context, shortcutInfo)
        }
    }

    fun removeDynamicShortcut(context: Context, appId: String) {
        runCatching {
            ShortcutManagerCompat.removeDynamicShortcuts(context, listOf(shortcutIdFor(appId)))
        }
    }

    private fun shortcutIdFor(appId: String): String = "webdeck_app_$appId"

    private suspend fun createShortcutIcon(app: WebAppItem): IconCompat {
        val favicon = if (app.sourceType == WebAppSourceType.REMOTE_URL) {
            app.faviconUrl?.let { fetchFaviconBitmap(it) }
        } else {
            null
        }
        val bitmap = renderAdaptiveIconBitmap(app, favicon)
        return IconCompat.createWithAdaptiveBitmap(bitmap)
    }

    private suspend fun fetchFaviconBitmap(faviconUrl: String): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            val connection = (URL(faviconUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 3000
                readTimeout = 3000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "WebDeck-Android/2.0")
            }
            connection.inputStream.use { stream ->
                val decoded = BitmapFactory.decodeStream(stream)
                if (decoded != null && decoded.width >= 16 && decoded.height >= 16) {
                    decoded
                } else {
                    decoded?.recycle()
                    null
                }
            }
        }.getOrNull()
    }

    private fun renderAdaptiveIconBitmap(app: WebAppItem, favicon: Bitmap?): Bitmap {
        val size = 216
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val bgColor = app.iconColorHex.toInt()
        canvas.drawColor(bgColor)

        if (favicon != null && app.iconEmoji.isNullOrBlank()) {
            val tileMargin = 48f
            val tileRect = RectF(tileMargin, tileMargin, size - tileMargin, size - tileMargin)
            val tilePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
            }
            canvas.drawRoundRect(tileRect, 28f, 28f, tilePaint)

            val iconInset = 66
            val destRect = Rect(iconInset, iconInset, size - iconInset, size - iconInset)
            val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            canvas.drawBitmap(favicon, null, destRect, bitmapPaint)
            favicon.recycle()
        } else {
            val label = app.iconEmoji?.takeIf { it.isNotBlank() }
                ?: app.name.trim().firstOrNull()?.uppercaseChar()?.toString()
                ?: "W"

            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textAlign = Paint.Align.CENTER
                textSize = if (!app.iconEmoji.isNullOrBlank()) 74f else 84f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val fm = textPaint.fontMetrics
            val baseline = size / 2f - (fm.ascent + fm.descent) / 2f
            canvas.drawText(label, size / 2f, baseline, textPaint)
        }

        return bitmap
    }
}
