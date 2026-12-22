package com.karanavi.app.data.repository

import android.content.Context
import android.content.SharedPreferences
import com.karanavi.app.domain.model.CastPreferencesStore
import com.karanavi.app.domain.model.CastQualityPreference
import com.karanavi.app.domain.model.DefaultVocalTrack
import com.karanavi.app.domain.model.DlnaDevice
import com.karanavi.app.domain.model.PlayTargetMode
import com.karanavi.app.domain.model.ThemeMode
import com.karanavi.app.domain.sync.SyncPipeline
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 纯本地配置持久化存储（零网络请求、零全局单例副作用）。
 */
class AppPreferencesStore(context: Context) : CastPreferencesStore {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _themeMode = MutableStateFlow(loadThemeMode())
    val themeMode = _themeMode.asStateFlow()

    private val _mediaInput = MutableStateFlow(
        prefs.getString(KEY_MEDIA_INPUT, DEFAULT_MEDIA_INPUT) ?: DEFAULT_MEDIA_INPUT
    )
    val mediaInput = _mediaInput.asStateFlow()

    private val _activeFolderId = MutableStateFlow(loadInitialActiveFolderId())
    val activeFolderId = _activeFolderId.asStateFlow()

    private val _aiConfig = MutableStateFlow(loadAiConfig())
    val aiConfig = _aiConfig.asStateFlow()

    private val _biliCookie = MutableStateFlow(prefs.getString(KEY_BILI_COOKIE, "") ?: "")
    val biliCookie = _biliCookie.asStateFlow()

    private val _biliUserSummary = MutableStateFlow(prefs.getString(KEY_BILI_USER_SUMMARY, "") ?: "")
    val biliUserSummary = _biliUserSummary.asStateFlow()

    private val _biliUserMid = MutableStateFlow(prefs.getLong(KEY_BILI_USER_MID, 0L))
    val biliUserMid = _biliUserMid.asStateFlow()

    private val _biliUserName = MutableStateFlow(prefs.getString(KEY_BILI_USER_NAME, "") ?: "")
    val biliUserName = _biliUserName.asStateFlow()

    private val _biliUserAvatar = MutableStateFlow(prefs.getString(KEY_BILI_USER_AVATAR, "") ?: "")
    val biliUserAvatar = _biliUserAvatar.asStateFlow()

    private val _showSongCovers = MutableStateFlow(prefs.getBoolean(KEY_SHOW_SONG_COVERS, true))
    val showSongCovers = _showSongCovers.asStateFlow()

    private val _defaultVocalTrack = MutableStateFlow(loadDefaultVocalTrack())
    val defaultVocalTrack = _defaultVocalTrack.asStateFlow()

    private val _playTargetMode = MutableStateFlow(loadPlayTargetMode())
    override val playTargetMode = _playTargetMode.asStateFlow()

    private val _castQualityPreference = MutableStateFlow(loadCastQualityPreference())
    override val castQualityPreference = _castQualityPreference.asStateFlow()

    private val _isCookieExpired = MutableStateFlow(
        prefs.getBoolean(KEY_BILI_COOKIE_EXPIRED, false) && _biliCookie.value.isNotBlank()
    )
    val isCookieExpired = _isCookieExpired.asStateFlow()

    private val _isExpiryBannerDismissed = MutableStateFlow(false)
    val isExpiryBannerDismissed = _isExpiryBannerDismissed.asStateFlow()

    private val _savedDlnaDevice = MutableStateFlow(loadSavedDlnaDevice())
    override val savedDlnaDevice = _savedDlnaDevice.asStateFlow()

    private val ignoredRemovalLock = Any()

    fun setThemeMode(mode: ThemeMode) {
        _themeMode.value = mode
        prefs.edit().putString(KEY_THEME_MODE, mode.name).apply()
    }

    fun setMediaInput(input: String) {
        val trimmed = input.trim()
        _mediaInput.value = trimmed
        prefs.edit().putString(KEY_MEDIA_INPUT, trimmed).apply()
    }

    fun setActiveFolderId(folderId: Long) {
        _activeFolderId.value = folderId
        val editor = prefs.edit().putLong(KEY_ACTIVE_FOLDER_ID, folderId)
        if (folderId > 0L) {
            val formatted = "ml$folderId"
            _mediaInput.value = formatted
            editor.putString(KEY_MEDIA_INPUT, formatted)
        }
        editor.apply()
    }

    fun updateAiConfig(apiKey: String, baseUrl: String, model: String) {
        val cleaned = AiConfig(
            apiKey = apiKey.trim(),
            baseUrl = baseUrl.trim(),
            model = model.trim()
        )
        _aiConfig.value = cleaned
        prefs.edit()
            .putString(KEY_AI_API_KEY, cleaned.apiKey)
            .putString(KEY_AI_BASE_URL, cleaned.baseUrl)
            .putString(KEY_AI_MODEL, cleaned.model)
            .apply()
    }

    internal fun saveBiliAuth(
        cookie: String,
        userSummary: String,
        mid: Long,
        userName: String,
        avatarUrl: String
    ) {
        val cleanedCookie = cookie.trim()
        val cleanedSummary = userSummary.trim()
        val cleanedName = userName.trim()
        val cleanedAvatar = avatarUrl.trim()
        _biliCookie.value = cleanedCookie
        _biliUserSummary.value = cleanedSummary
        _biliUserMid.value = mid
        _biliUserName.value = cleanedName
        _biliUserAvatar.value = cleanedAvatar
        _isCookieExpired.value = false
        _isExpiryBannerDismissed.value = false
        prefs.edit()
            .putString(KEY_BILI_COOKIE, cleanedCookie)
            .putString(KEY_BILI_USER_SUMMARY, cleanedSummary)
            .putLong(KEY_BILI_USER_MID, mid)
            .putString(KEY_BILI_USER_NAME, cleanedName)
            .putString(KEY_BILI_USER_AVATAR, cleanedAvatar)
            .putBoolean(KEY_BILI_COOKIE_EXPIRED, false)
            .apply()
    }

    internal fun saveBiliProfile(mid: Long, userName: String, avatarUrl: String) {
        val cleanedName = userName.trim()
        val cleanedAvatar = avatarUrl.trim()
        val resolvedSummary = cleanedName.ifBlank { if (mid > 0L) "UID $mid" else _biliUserSummary.value }
        _biliUserMid.value = mid
        _biliUserName.value = cleanedName
        _biliUserAvatar.value = cleanedAvatar
        _biliUserSummary.value = resolvedSummary
        prefs.edit()
            .putLong(KEY_BILI_USER_MID, mid)
            .putString(KEY_BILI_USER_NAME, cleanedName)
            .putString(KEY_BILI_USER_AVATAR, cleanedAvatar)
            .putString(KEY_BILI_USER_SUMMARY, resolvedSummary)
            .apply()
    }

    internal fun saveCookieExpired(expired: Boolean) {
        val effective = expired && _biliCookie.value.isNotBlank()
        _isCookieExpired.value = effective
        if (effective) {
            _isExpiryBannerDismissed.value = false
        }
        prefs.edit().putBoolean(KEY_BILI_COOKIE_EXPIRED, effective).apply()
    }

    fun dismissExpiryBanner() {
        _isExpiryBannerDismissed.value = true
    }

    fun setShowSongCovers(enabled: Boolean) {
        _showSongCovers.value = enabled
        prefs.edit().putBoolean(KEY_SHOW_SONG_COVERS, enabled).apply()
    }

    fun setDefaultVocalTrack(track: DefaultVocalTrack) {
        _defaultVocalTrack.value = track
        prefs.edit().putString(KEY_DEFAULT_VOCAL_TRACK, track.name).apply()
    }

    override fun setPlayTargetMode(mode: PlayTargetMode) {
        _playTargetMode.value = mode
        prefs.edit().putString(KEY_PLAY_TARGET_MODE, mode.name).apply()
    }

    override fun setCastQualityPreference(pref: CastQualityPreference) {
        _castQualityPreference.value = pref
        prefs.edit().putString(KEY_CAST_QUALITY_PREF, pref.name).apply()
    }

    override fun setSavedDlnaDevice(device: DlnaDevice?) {
        _savedDlnaDevice.value = device
        val editor = prefs.edit()
        if (device == null) {
            editor
                .remove(KEY_DLNA_UDN)
                .remove(KEY_DLNA_NAME)
                .remove(KEY_DLNA_LOCATION)
                .remove(KEY_DLNA_CONTROL_URL)
                .remove(KEY_DLNA_RENDERING_URL)
        } else {
            editor
                .putString(KEY_DLNA_UDN, device.udn)
                .putString(KEY_DLNA_NAME, device.friendlyName)
                .putString(KEY_DLNA_LOCATION, device.locationUrl)
                .putString(KEY_DLNA_CONTROL_URL, device.avTransportControlUrl)
                .putString(KEY_DLNA_RENDERING_URL, device.renderingControlUrl)
        }
        editor.apply()
    }

    fun getIgnoredRemovalBvids(mediaId: Long): Set<String> {
        if (mediaId <= 0L) return emptySet()
        val prefix = "$mediaId:"
        return synchronized(ignoredRemovalLock) {
            prefs.getStringSet(KEY_IGNORED_REMOVAL_KEYS, emptySet())
                .orEmpty()
                .mapNotNull { key -> if (key.startsWith(prefix)) key.removePrefix(prefix) else null }
                .toSet()
        }
    }

    fun markIgnoredRemovals(mediaId: Long, bvids: Collection<String>) {
        if (mediaId <= 0L || bvids.isEmpty()) return
        synchronized(ignoredRemovalLock) {
            val current = HashSet(prefs.getStringSet(KEY_IGNORED_REMOVAL_KEYS, emptySet()).orEmpty())
            bvids.forEach { bvid ->
                if (bvid.isNotBlank()) current.add("$mediaId:$bvid")
            }
            prefs.edit().putStringSet(KEY_IGNORED_REMOVAL_KEYS, current).apply()
        }
    }

    fun unmarkIgnoredRemovals(mediaId: Long, bvids: Collection<String>) {
        if (mediaId <= 0L || bvids.isEmpty()) return
        synchronized(ignoredRemovalLock) {
            val current = HashSet(prefs.getStringSet(KEY_IGNORED_REMOVAL_KEYS, emptySet()).orEmpty())
            var changed = false
            bvids.forEach { bvid ->
                if (current.remove("$mediaId:$bvid")) changed = true
            }
            if (changed) {
                prefs.edit().putStringSet(KEY_IGNORED_REMOVAL_KEYS, current).apply()
            }
        }
    }

    fun clearIgnoredRemovalsForFolder(mediaId: Long) {
        if (mediaId <= 0L) return
        val prefix = "$mediaId:"
        synchronized(ignoredRemovalLock) {
            val current = HashSet(prefs.getStringSet(KEY_IGNORED_REMOVAL_KEYS, emptySet()).orEmpty())
            if (current.removeAll { it.startsWith(prefix) }) {
                prefs.edit().putStringSet(KEY_IGNORED_REMOVAL_KEYS, current).apply()
            }
        }
    }

    fun consumeLegacyMediaIdIfNeeded(): Long? {
        if (prefs.getBoolean(KEY_LEGACY_FOLDER_MIGRATED, false)) return null
        prefs.edit().putBoolean(KEY_LEGACY_FOLDER_MIGRATED, true).apply()
        val legacyInput = prefs.getString(KEY_MEDIA_INPUT, DEFAULT_MEDIA_INPUT).orEmpty()
        return SyncPipeline.parseMediaId(legacyInput)?.takeIf { it > 0L }
    }

    private fun loadInitialActiveFolderId(): Long {
        if (prefs.contains(KEY_ACTIVE_FOLDER_ID)) {
            return prefs.getLong(KEY_ACTIVE_FOLDER_ID, NO_FOLDER_ID)
        }
        val legacyInput = prefs.getString(KEY_MEDIA_INPUT, DEFAULT_MEDIA_INPUT).orEmpty()
        val parsed = SyncPipeline.parseMediaId(legacyInput) ?: NO_FOLDER_ID
        if (parsed > 0L) {
            prefs.edit().putLong(KEY_ACTIVE_FOLDER_ID, parsed).apply()
        }
        return parsed
    }

    private fun loadThemeMode(): ThemeMode {
        val raw = prefs.getString(KEY_THEME_MODE, ThemeMode.SYSTEM.name) ?: ThemeMode.SYSTEM.name
        return ThemeMode.entries.firstOrNull { it.name == raw } ?: ThemeMode.SYSTEM
    }

    private fun loadDefaultVocalTrack(): DefaultVocalTrack {
        val raw = prefs.getString(KEY_DEFAULT_VOCAL_TRACK, DefaultVocalTrack.ON_VOCAL.name)
            ?: DefaultVocalTrack.ON_VOCAL.name
        return DefaultVocalTrack.entries.firstOrNull { it.name == raw } ?: DefaultVocalTrack.ON_VOCAL
    }

    private fun loadAiConfig(): AiConfig {
        return AiConfig(
            apiKey = prefs.getString(KEY_AI_API_KEY, "") ?: "",
            baseUrl = prefs.getString(KEY_AI_BASE_URL, DEFAULT_AI_BASE_URL) ?: DEFAULT_AI_BASE_URL,
            model = prefs.getString(KEY_AI_MODEL, DEFAULT_AI_MODEL) ?: DEFAULT_AI_MODEL
        )
    }

    private fun loadPlayTargetMode(): PlayTargetMode {
        val raw = prefs.getString(KEY_PLAY_TARGET_MODE, PlayTargetMode.DLNA_CAST.name)
            ?: PlayTargetMode.DLNA_CAST.name
        return PlayTargetMode.entries.firstOrNull { it.name == raw } ?: PlayTargetMode.DLNA_CAST
    }

    private fun loadCastQualityPreference(): CastQualityPreference {
        val raw = prefs.getString(KEY_CAST_QUALITY_PREF, CastQualityPreference.AUTO.name)
        return CastQualityPreference.fromStoredName(raw)
    }

    private fun loadSavedDlnaDevice(): DlnaDevice? {
        val controlUrl = prefs.getString(KEY_DLNA_CONTROL_URL, "") ?: ""
        if (controlUrl.isBlank()) return null
        return DlnaDevice(
            udn = prefs.getString(KEY_DLNA_UDN, "") ?: controlUrl,
            friendlyName = prefs.getString(KEY_DLNA_NAME, "已保存电视") ?: "已保存电视",
            locationUrl = prefs.getString(KEY_DLNA_LOCATION, controlUrl) ?: controlUrl,
            avTransportControlUrl = controlUrl,
            renderingControlUrl = prefs.getString(KEY_DLNA_RENDERING_URL, "") ?: ""
        )
    }

    companion object {
        private const val PREFS_NAME = "karanavi_prefs"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_MEDIA_INPUT = "saved_media_input"
        private const val KEY_ACTIVE_FOLDER_ID = "active_folder_id"
        private const val KEY_LEGACY_FOLDER_MIGRATED = "legacy_folder_migrated_v4"
        private const val KEY_AI_API_KEY = "ai_api_key"
        private const val KEY_AI_BASE_URL = "ai_base_url"
        private const val KEY_AI_MODEL = "ai_model"
        private const val KEY_BILI_COOKIE = "bili_cookie"
        private const val KEY_BILI_USER_SUMMARY = "bili_user_summary"
        private const val KEY_BILI_USER_MID = "bili_user_mid"
        private const val KEY_BILI_USER_NAME = "bili_user_name"
        private const val KEY_BILI_USER_AVATAR = "bili_user_avatar"
        private const val KEY_SHOW_SONG_COVERS = "show_song_covers"
        private const val KEY_DEFAULT_VOCAL_TRACK = "default_vocal_track"
        private const val KEY_PLAY_TARGET_MODE = "play_target_mode"
        private const val KEY_CAST_QUALITY_PREF = "cast_quality_pref"
        private const val KEY_BILI_COOKIE_EXPIRED = "bili_cookie_expired"
        private const val KEY_DLNA_UDN = "dlna_device_udn"
        private const val KEY_DLNA_NAME = "dlna_device_name"
        private const val KEY_DLNA_LOCATION = "dlna_device_location"
        private const val KEY_DLNA_CONTROL_URL = "dlna_device_control_url"
        private const val KEY_DLNA_RENDERING_URL = "dlna_device_rendering_url"
        private const val KEY_IGNORED_REMOVAL_KEYS = "ignored_pending_removal_keys"

        const val ALL_FOLDERS_ID = -1L
        const val NO_FOLDER_ID = 0L

        const val DEFAULT_MEDIA_INPUT = ""
        const val DEFAULT_AI_BASE_URL = "https://api.deepseek.com"
        const val DEFAULT_AI_MODEL = "deepseek-chat"
    }
}
