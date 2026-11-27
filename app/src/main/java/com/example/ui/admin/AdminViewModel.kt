package com.example.ui.admin

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AdminRepository
import com.example.data.AppUpdateConfig
import com.example.data.CatalogGame
import com.example.data.CatalogTheme
import com.example.data.CatalogTrack
import com.example.data.UserProfile
import com.example.data.UserReport
import com.example.data.WebRtcIceConfig
import com.example.media.AmbientMusicEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class AdminTab(val label: String) {
    USERS("Users"),
    MUSIC("MP3s"),
    GAMES("Games"),
    THEMES("Themes"),
    CALL_TURN("Config"),
}

data class AdminDashboardUiState(
    val users: List<UserProfile> = emptyList(),
    val reports: List<UserReport> = emptyList(),
    val tracks: List<CatalogTrack> = emptyList(),
    val games: List<CatalogGame> = emptyList(),
    val themes: List<CatalogTheme> = emptyList(),
    val iceConfig: WebRtcIceConfig? = null,
    val appUpdateConfig: AppUpdateConfig? = null,
)

class AdminViewModel(
    private val repository: AdminRepository,
    private val previewEngine: AmbientMusicEngine,
    private val currentUserId: String,
) : ViewModel() {

    private val _selectedTab = MutableStateFlow(AdminTab.USERS)
    val selectedTab: StateFlow<AdminTab> = _selectedTab.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _actionError = MutableStateFlow<String?>(null)
    val actionError: StateFlow<String?> = _actionError.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _previewingUrl = MutableStateFlow<String?>(null)
    val previewingUrl: StateFlow<String?> = _previewingUrl.asStateFlow()

    init {
        viewModelScope.launch {
            repository.ensureSupportAdminConfig()
        }
    }

    val dashboardState: StateFlow<AdminDashboardUiState> = combine(
        repository.observeAllUsers(currentUserId).catch { emit(emptyList()) },
        repository.observeAllReports(currentUserId).catch { emit(emptyList()) },
        repository.observeAllCatalogTracks(currentUserId).catch { emit(emptyList()) },
        repository.observeAllCatalogGames(currentUserId).catch { emit(emptyList()) },
        repository.observeAllCatalogThemes(currentUserId).catch { emit(emptyList()) },
        repository.observeWebRtcIceConfig(currentUserId).catch { emit(null) },
        repository.observeAppUpdateConfig(currentUserId).catch { emit(null) },
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val users = values[0] as List<UserProfile>
        @Suppress("UNCHECKED_CAST")
        val reports = values[1] as List<UserReport>
        @Suppress("UNCHECKED_CAST")
        val tracks = values[2] as List<CatalogTrack>
        @Suppress("UNCHECKED_CAST")
        val games = values[3] as List<CatalogGame>
        @Suppress("UNCHECKED_CAST")
        val themes = values[4] as List<CatalogTheme>
        val iceConfig = values[5] as WebRtcIceConfig?
        val appUpdateConfig = values[6] as AppUpdateConfig?

        AdminDashboardUiState(
            users = users,
            reports = reports,
            tracks = tracks,
            games = games,
            themes = themes,
            iceConfig = iceConfig,
            appUpdateConfig = appUpdateConfig,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = AdminDashboardUiState(),
    )

    fun selectTab(tab: AdminTab) {
        _selectedTab.value = tab
    }

    fun clearError() {
        _actionError.value = null
    }

    fun clearBanner() {
        _statusBanner.value = null
    }

    fun setUserBan(targetUserId: String, banned: Boolean, reason: String) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.setUserBanStatus(targetUserId, banned, reason)
                .onSuccess {
                    _statusBanner.value = if (banned) "User banned and blocked." else "User unbanned."
                }
                .onFailure { _actionError.value = it.localizedMessage ?: "Failed to update user status." }
            _isBusy.value = false
        }
    }

    fun updateReportStatus(reportId: String, status: String) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.updateReportStatus(reportId, status)
                .onSuccess {
                    _statusBanner.value = "Report marked as $status."
                }
                .onFailure { _actionError.value = it.localizedMessage ?: "Failed to update report." }
            _isBusy.value = false
        }
    }

    fun banReportedUser(report: UserReport) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.setUserBanStatus(
                targetUserId = report.reportedUid,
                banned = true,
                reason = "Reported: ${report.reason}",
            ).onSuccess {
                repository.updateReportStatus(report.id, "RESOLVED")
                _statusBanner.value = "${report.reportedName} banned & report resolved."
            }.onFailure {
                _actionError.value = it.localizedMessage ?: "Failed to ban reported user."
            }
            _isBusy.value = false
        }
    }

    fun togglePreviewMp3(url: String) {
        val clean = url.trim()
        if (!clean.startsWith("https://")) {
            _actionError.value = "Enter a valid https:// MP3 link to preview."
            return
        }
        if (_previewingUrl.value == clean) {
            previewEngine.syncPlayback("preview", false, null)
            _previewingUrl.value = null
        } else {
            _previewingUrl.value = clean
            previewEngine.syncPlayback("preview_${clean.hashCode()}", true, clean)
        }
    }

    fun stopPreview() {
        previewEngine.syncPlayback("preview", false, null)
        _previewingUrl.value = null
    }

    fun addMp3Track(
        title: String,
        artist: String,
        mood: String,
        mp3Url: String,
        audienceScope: String = "BOTH",
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.saveCatalogTrack(
                existingTrackId = null,
                title = title,
                artist = artist,
                mood = mood,
                mp3Url = mp3Url,
                audienceScope = audienceScope,
                active = true,
            ).onSuccess {
                _statusBanner.value = "MP3 song \"$title\" published."
            }.onFailure {
                _actionError.value = it.localizedMessage ?: "Failed to save MP3 song."
            }
            _isBusy.value = false
        }
    }

    fun toggleTrackActive(track: CatalogTrack) {
        viewModelScope.launch {
            repository.toggleTrackActive(track)
                .onFailure { _actionError.value = it.localizedMessage }
        }
    }

    fun deleteTrack(trackId: String) {
        viewModelScope.launch {
            repository.deleteCatalogTrack(trackId)
                .onSuccess { _statusBanner.value = "Song removed from catalog." }
                .onFailure { _actionError.value = it.localizedMessage }
        }
    }

    fun addCustomGame(
        title: String,
        description: String,
        templateType: String,
        prompts: List<String>,
        audienceScope: String = "BOTH",
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.saveCatalogGame(
                existingGameId = null,
                title = title,
                description = description,
                templateType = templateType,
                prompts = prompts,
                audienceScope = audienceScope,
                active = true,
            ).onSuccess {
                _statusBanner.value = "Custom game \"$title\" published."
            }.onFailure {
                _actionError.value = it.localizedMessage ?: "Failed to save custom game."
            }
            _isBusy.value = false
        }
    }

    fun toggleGameActive(game: CatalogGame) {
        viewModelScope.launch {
            repository.toggleGameActive(game)
                .onFailure { _actionError.value = it.localizedMessage }
        }
    }

    fun deleteGame(gameId: String) {
        viewModelScope.launch {
            repository.deleteCatalogGame(gameId)
                .onSuccess { _statusBanner.value = "Game removed from catalog." }
                .onFailure { _actionError.value = it.localizedMessage }
        }
    }

    fun saveCustomTheme(
        name: String,
        subtitle: String,
        seasonTag: String,
        wallpaperUrl: String,
        ambientEffect: String,
        audienceScope: String = "BOTH",
        isDark: Boolean,
        bgHex: String,
        bgGlowHex: String,
        primaryHex: String,
        secondaryHex: String,
        myBubbleHex: String,
        myTextHex: String,
        partnerBubbleHex: String,
        partnerTextHex: String,
        inputBarHex: String,
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.saveCatalogTheme(
                existingThemeId = null,
                name = name,
                subtitle = subtitle,
                seasonTag = seasonTag,
                wallpaperUrl = wallpaperUrl,
                ambientEffect = ambientEffect,
                audienceScope = audienceScope,
                isDark = isDark,
                bgHex = bgHex,
                bgGlowHex = bgGlowHex,
                primaryHex = primaryHex,
                secondaryHex = secondaryHex,
                myBubbleHex = myBubbleHex,
                myTextHex = myTextHex,
                partnerBubbleHex = partnerBubbleHex,
                partnerTextHex = partnerTextHex,
                inputBarHex = inputBarHex,
                active = true,
            ).onSuccess {
                _statusBanner.value = "Theme \"$name\" published to rooms."
            }.onFailure {
                _actionError.value = it.localizedMessage ?: "Failed to publish theme."
            }
            _isBusy.value = false
        }
    }

    fun toggleThemeActive(theme: CatalogTheme) {
        viewModelScope.launch {
            repository.toggleThemeActive(theme)
                .onFailure { _actionError.value = it.localizedMessage }
        }
    }

    fun deleteTheme(themeId: String) {
        viewModelScope.launch {
            repository.deleteCatalogTheme(themeId)
                .onSuccess { _statusBanner.value = "Theme removed from catalog." }
                .onFailure { _actionError.value = it.localizedMessage }
        }
    }

    fun saveWebRtcIceConfig(
        turnUrlsRaw: String,
        turnUsername: String,
        turnCredential: String,
        meteredApiUrl: String,
        usePublicOpenRelay: Boolean,
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val urls = turnUrlsRaw.split(",", "\n")
                .map { it.trim() }
                .filter { it.isNotBlank() }
            repository.saveWebRtcIceConfig(
                turnUrls = urls,
                turnUsername = turnUsername,
                turnCredential = turnCredential,
                meteredApiUrl = meteredApiUrl,
                usePublicOpenRelay = usePublicOpenRelay,
            ).onSuccess {
                _statusBanner.value = "WebRTC TURN / ICE servers saved for all calls."
            }.onFailure {
                _actionError.value = it.localizedMessage ?: "Failed to save TURN config."
            }
            _isBusy.value = false
        }
    }

    fun saveAppUpdateConfig(
        versionCodeRaw: String,
        versionName: String,
        releaseNotes: String,
        updateUrl: String,
        githubRepo: String,
        forceUpdate: Boolean,
    ) {
        val code = versionCodeRaw.trim().toLongOrNull()
        if (code == null || code < 1L) {
            _actionError.value = "Enter a valid numeric Version Code (e.g. 2)."
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            repository.saveAppUpdateConfig(
                latestVersionCode = code,
                latestVersionName = versionName,
                releaseNotes = releaseNotes,
                updateUrl = updateUrl,
                githubRepo = githubRepo,
                forceUpdate = forceUpdate,
            ).onSuccess {
                _statusBanner.value = "App update v${versionName.trim().ifBlank { code.toString() }} published to all users."
            }.onFailure {
                _actionError.value = it.localizedMessage ?: "Failed to publish app update."
            }
            _isBusy.value = false
        }
    }

    override fun onCleared() {
        super.onCleared()
        previewEngine.release()
    }
}
