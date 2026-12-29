package com.webdeck.launcher.ui.home

import android.app.Application
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebStorage
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.webdeck.launcher.data.BuildStatus
import com.webdeck.launcher.data.UrlUtils
import com.webdeck.launcher.data.WebAppItem
import com.webdeck.launcher.data.WebAppRepository
import com.webdeck.launcher.data.WebAppSourceType
import com.webdeck.launcher.local.LocalWebAppImporter
import com.webdeck.launcher.local.OnDeviceBundler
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
    val isSearchActive: Boolean = false,
    val busyMessage: String? = null
) {
    val filteredApps: List<WebAppItem>
        get() {
            val q = searchQuery.trim().lowercase()
            if (q.isEmpty()) return webApps
            return webApps.filter { app ->
                app.name.lowercase().contains(q) ||
                    app.url.lowercase().contains(q) ||
                    (app.detectedStack?.lowercase()?.contains(q) == true)
            }
        }
}

class HomeViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = WebAppRepository(application.applicationContext)

    private val _searchQuery = MutableStateFlow("")
    private val _isSearchActive = MutableStateFlow(false)
    private val _busyMessage = MutableStateFlow<String?>(null)

    private val _events = MutableSharedFlow<String>()
    val events = _events.asSharedFlow()

    val uiState: StateFlow<HomeUiState> = combine(
        repository.webApps,
        _searchQuery,
        _isSearchActive,
        _busyMessage
    ) { apps, query, searchActive, busy ->
        HomeUiState(
            webApps = apps.sortedByDescending { maxOf(it.lastOpenedAt, it.createdAt) },
            searchQuery = query,
            isSearchActive = searchActive,
            busyMessage = busy
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HomeUiState()
    )

    init {
        viewModelScope.launch {
            repository.ensureSampleAppIfFirstRun()
        }
    }

    fun setSearchActive(active: Boolean) {
        _isSearchActive.value = active
        if (!active) _searchQuery.value = ""
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun importZip(uri: Uri) {
        viewModelScope.launch {
            _busyMessage.value = "ZIP 압축 해제 및 프로젝트 분석 중..."
            val imported = runCatching {
                LocalWebAppImporter.importFromZipUri(getApplication(), uri)
            }
            imported.onSuccess { item ->
                handleImportedApp(item)
            }.onFailure { err ->
                _busyMessage.value = null
                emitMessage("ZIP 가져오기 실패: ${err.localizedMessage ?: "파일 형식을 확인해 주세요."}")
            }
        }
    }

    fun importFolder(treeUri: Uri) {
        viewModelScope.launch {
            _busyMessage.value = "폴더 파일 복사 및 프로젝트 분석 중..."
            val imported = runCatching {
                LocalWebAppImporter.importFromFolderUri(getApplication(), treeUri)
            }
            imported.onSuccess { item ->
                handleImportedApp(item)
            }.onFailure { err ->
                _busyMessage.value = null
                emitMessage("폴더 가져오기 실패: ${err.localizedMessage ?: "폴더 내용을 확인해 주세요."}")
            }
        }
    }

    fun importHtml(uri: Uri) {
        viewModelScope.launch {
            _busyMessage.value = "HTML 웹앱 가져오는 중..."
            val imported = runCatching {
                LocalWebAppImporter.importFromHtmlUri(getApplication(), uri)
            }
            imported.onSuccess { item ->
                handleImportedApp(item)
            }.onFailure { err ->
                _busyMessage.value = null
                emitMessage("HTML 가져오기 실패: ${err.localizedMessage ?: "파일을 읽을 수 없습니다."}")
            }
        }
    }

    private suspend fun handleImportedApp(item: WebAppItem) {
        repository.upsert(item)
        ShortcutHelper.pushDynamicShortcut(getApplication(), item)

        if (item.sourceType == WebAppSourceType.LOCAL_VITE_SOURCE) {
            buildLocalSourceApp(item)
        } else {
            _busyMessage.value = null
            emitMessage("'${item.name}' (${item.detectedStack ?: "로컬 웹앱"}) 추가 완료! 바로 실행할 수 있습니다.")
        }
    }

    fun rebuildApp(app: WebAppItem) {
        if (app.sourceType != WebAppSourceType.LOCAL_VITE_SOURCE) return
        viewModelScope.launch {
            buildLocalSourceApp(app)
        }
    }

    private suspend fun buildLocalSourceApp(app: WebAppItem) {
        val sourceDir = LocalWebAppImporter.resolveSourceDir(getApplication(), app)
        val builtDir = LocalWebAppImporter.resolveServeDir(getApplication(), app)
        if (sourceDir == null || builtDir == null || !sourceDir.isDirectory) {
            _busyMessage.value = null
            emitMessage("빌드할 소스 디렉터리를 찾을 수 없습니다.")
            return
        }

        val buildingState = app.copy(buildStatus = BuildStatus.BUILDING, buildError = null)
        repository.upsert(buildingState)
        _busyMessage.value = "'${app.name}' 온디바이스 빌드 준비 중..."

        val result = OnDeviceBundler.buildProject(
            context = getApplication(),
            sourceDir = sourceDir,
            builtDir = builtDir,
            onProgress = { stage -> _busyMessage.value = "'${app.name}': $stage" }
        )
        _busyMessage.value = null

        result.onSuccess { meta ->
            val ready = buildingState.copy(buildStatus = BuildStatus.READY, buildError = null)
            repository.upsert(ready)
            emitMessage("'${app.name}' 온디바이스 빌드 완료! (외부 모듈 ${meta.externalCount}개 연결)")
        }.onFailure { err ->
            val msg = err.localizedMessage ?: "빌드 중 오류가 발생했습니다."
            val failed = buildingState.copy(buildStatus = BuildStatus.FAILED, buildError = msg)
            repository.upsert(failed)
            emitMessage("'${app.name}' 빌드 실패: $msg")
        }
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
        viewModelScope.launch {
            val existing = existingId?.let { repository.getById(it) }
            val cleanEmoji = iconEmoji?.trim()?.takeIf { it.isNotBlank() }

            val item = if (existing != null) {
                val updatedUrl = if (existing.isLocal) {
                    existing.url
                } else {
                    val normalized = UrlUtils.normalizeUrl(rawUrl)
                    if (!UrlUtils.isValidWebUrl(normalized)) {
                        emitMessage("올바른 웹 주소(URL)를 입력해 주세요.")
                        return@launch
                    }
                    normalized
                }
                val cleanName = name.trim().ifBlank { existing.name }
                existing.copy(
                    name = cleanName,
                    url = updatedUrl,
                    iconColorHex = iconColorHex,
                    iconEmoji = cleanEmoji,
                    faviconUrl = if (existing.isLocal) null else UrlUtils.buildFaviconUrl(updatedUrl),
                    desktopMode = desktopMode,
                    fullScreenImmersive = fullScreenImmersive,
                    pullToRefreshEnabled = pullToRefreshEnabled,
                    allowMediaCapture = allowMediaCapture,
                    allowGeolocation = allowGeolocation
                )
            } else {
                val normalizedUrl = UrlUtils.normalizeUrl(rawUrl)
                if (!UrlUtils.isValidWebUrl(normalizedUrl)) {
                    emitMessage("올바른 웹 주소(URL)를 입력해 주세요.")
                    return@launch
                }
                val cleanName = name.trim().ifBlank { UrlUtils.suggestAppName(normalizedUrl).ifBlank { "WebApp" } }
                WebAppItem(
                    name = cleanName,
                    url = normalizedUrl,
                    sourceType = WebAppSourceType.REMOTE_URL,
                    buildStatus = BuildStatus.READY,
                    detectedStack = "원격 URL",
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
            emitMessage("'${app.name}' 웹앱 및 로컬 파일을 삭제했습니다.")
        }
    }

    fun pinToHomeScreen(app: WebAppItem) {
        viewModelScope.launch {
            when (val res = ShortcutHelper.requestPinShortcut(getApplication(), app)) {
                PinShortcutResult.Requested -> emitMessage("'${app.name}' 홈 화면 바로가기 추가를 요청했습니다.")
                PinShortcutResult.NotSupported -> emitMessage("현재 런처에서 홈 화면 바로가기를 지원하지 않습니다.")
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

    fun installSampleApp() {
        viewModelScope.launch {
            runCatching {
                val sample = LocalWebAppImporter.installBuiltInSampleApp(getApplication())
                repository.upsert(sample)
                emitMessage("오프라인 노트 샘플 앱을 추가했습니다.")
            }.onFailure { err ->
                emitMessage("샘플 앱 설치 실패: ${err.localizedMessage ?: "오류"}")
            }
        }
    }

    fun clearAllWebData() {
        viewModelScope.launch {
            runCatching {
                CookieManager.getInstance().removeAllCookies(null)
                CookieManager.getInstance().flush()
                WebStorage.getInstance().deleteAllData()
            }
            emitMessage("모든 웹앱의 localStorage 및 쿠키 데이터를 초기화했습니다.")
        }
    }

    private fun emitMessage(message: String) {
        viewModelScope.launch {
            _events.emit(message)
        }
    }
}
