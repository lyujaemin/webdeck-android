package com.webdeck.launcher.ui.home

import android.app.Application
import android.webkit.CookieManager
import android.webkit.WebStorage
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.webdeck.launcher.data.UrlUtils
import com.webdeck.launcher.data.WebAppItem
import com.webdeck.launcher.data.WebAppRepository
import com.webdeck.launcher.shortcut.PinShortcutResult
import com.webdeck.launcher.shortcut.ShortcutHelper
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class HomeUiState(
    val webApps: List<WebAppItem> = emptyList(),
    val searchQuery: String = "",
    val isSearchActive: Boolean = false
) {
    val filteredApps: List<WebAppItem>
        get() {
            val q = searchQuery.trim().lowercase()
            if (q.isEmpty()) return webApps
            return webApps.filter { app ->
                app.name.lowercase().contains(q) || app.url.lowercase().contains(q)
            }
        }
}

class HomeViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = WebAppRepository(application.applicationContext)

    private val _searchQuery = MutableStateFlow("")
    private val _isSearchActive = MutableStateFlow(false)

    private val _events = MutableSharedFlow<String>()
    val events = _events.asSharedFlow()

    val uiState: StateFlow<HomeUiState> = combine(
        repository.webApps,
        _searchQuery,
        _isSearchActive
    ) { apps, query, searchActive ->
        HomeUiState(
            webApps = apps.sortedByDescending { maxOf(it.lastOpenedAt, it.createdAt) },
            searchQuery = query,
            isSearchActive = searchActive
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HomeUiState()
    )

    init {
        viewModelScope.launch {
            repository.ensureStarterAppsIfFirstRun()
        }
    }

    fun setSearchActive(active: Boolean) {
        _isSearchActive.value = active
        if (!active) _searchQuery.value = ""
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun saveWebApp(
        existingId: String?,
        name: String,
        rawUrl: String,
        iconColorHex: Long,
        iconEmoji: String?,
        desktopMode: Boolean,
        fullScreenImmersive: Boolean,
        pullToRefreshEnabled: Boolean,
        allowMediaCapture: Boolean,
        allowGeolocation: Boolean,
        pinAfterSave: Boolean
    ) {
        val normalizedUrl = UrlUtils.normalizeUrl(rawUrl)
        if (!UrlUtils.isValidWebUrl(normalizedUrl)) {
            emitMessage("올바른 웹 주소(URL)를 입력해 주세요.")
            return
        }

        val cleanName = name.trim().ifBlank { UrlUtils.suggestAppName(normalizedUrl).ifBlank { "WebApp" } }
        val cleanEmoji = iconEmoji?.trim()?.takeIf { it.isNotBlank() }

        viewModelScope.launch {
            val existing = existingId?.let { repository.getById(it) }
            val item = if (existing != null) {
                existing.copy(
                    name = cleanName,
                    url = normalizedUrl,
                    iconColorHex = iconColorHex,
                    iconEmoji = cleanEmoji,
                    faviconUrl = UrlUtils.buildFaviconUrl(normalizedUrl),
                    desktopMode = desktopMode,
                    fullScreenImmersive = fullScreenImmersive,
                    pullToRefreshEnabled = pullToRefreshEnabled,
                    allowMediaCapture = allowMediaCapture,
                    allowGeolocation = allowGeolocation
                )
            } else {
                WebAppItem(
                    name = cleanName,
                    url = normalizedUrl,
                    iconColorHex = iconColorHex,
                    iconEmoji = cleanEmoji,
                    faviconUrl = UrlUtils.buildFaviconUrl(normalizedUrl),
                    desktopMode = desktopMode,
                    fullScreenImmersive = fullScreenImmersive,
                    pullToRefreshEnabled = pullToRefreshEnabled,
                    allowMediaCapture = allowMediaCapture,
                    allowGeolocation = allowGeolocation
                )
            }

            repository.upsert(item)
            ShortcutHelper.pushDynamicShortcut(getApplication(), item)

            if (pinAfterSave) {
                pinToHomeScreen(item)
            } else {
                emitMessage(if (existing != null) "'${item.name}' 설정을 저장했습니다." else "'${item.name}' 웹앱을 추가했습니다.")
            }
        }
    }

    fun deleteWebApp(app: WebAppItem) {
        viewModelScope.launch {
            repository.delete(app.id)
            ShortcutHelper.removeDynamicShortcut(getApplication(), app.id)
            emitMessage("'${app.name}' 웹앱을 삭제했습니다.")
        }
    }

    fun pinToHomeScreen(app: WebAppItem) {
        viewModelScope.launch {
            when (val res = ShortcutHelper.requestPinShortcut(getApplication(), app)) {
                PinShortcutResult.Requested -> emitMessage("'${app.name}' 홈 화면 바로가기 추가를 요청했습니다.")
                PinShortcutResult.NotSupported -> emitMessage("현재 사용 중인 런처에서 홈 화면 바로가기를 지원하지 않습니다.")
                is PinShortcutResult.Failed -> emitMessage(res.message)
            }
        }
    }

    fun markAppOpened(app: WebAppItem) {
        viewModelScope.launch {
            repository.markOpened(app.id)
            ShortcutHelper.pushDynamicShortcut(getApplication(), app)
        }
    }

    fun clearAllWebData() {
        viewModelScope.launch {
            runCatching {
                CookieManager.getInstance().removeAllCookies(null)
                CookieManager.getInstance().flush()
                WebStorage.getInstance().deleteAllData()
            }
            emitMessage("모든 웹앱 쿠키 및 저장 데이터를 초기화했습니다.")
        }
    }

    private fun emitMessage(message: String) {
        viewModelScope.launch {
            _events.emit(message)
        }
    }
}
