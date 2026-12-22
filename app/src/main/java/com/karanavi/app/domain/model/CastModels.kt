package com.karanavi.app.domain.model

import kotlinx.coroutines.flow.StateFlow

data class DlnaDevice(
    val udn: String,
    val friendlyName: String,
    val locationUrl: String,
    val avTransportControlUrl: String,
    val renderingControlUrl: String = ""
)

enum class PlayTargetMode(val label: String) {
    DLNA_CAST("DLNA投屏"),
    BILIBILI_CLIENT("跳转Bilibili")
}

enum class DefaultVocalTrack(val label: String) {
    ON_VOCAL("默认原唱"),
    OFF_VOCAL("默认伴奏");

    companion object {
        fun fromStoredName(raw: String?): DefaultVocalTrack =
            entries.firstOrNull { it.name == raw } ?: ON_VOCAL
    }
}

enum class CastQualityPreference(val label: String, val targetQn: Int) {
    AUTO("自动", 80),
    Q_720P("720P", 64),
    Q_360P("360P", 16);

    companion object {
        fun fromStoredName(raw: String?): CastQualityPreference = when (raw) {
            "Q_1080P" -> AUTO
            "Q_480P" -> Q_360P
            else -> entries.firstOrNull { it.name == raw } ?: AUTO
        }
    }
}

/**
 * 投屏配置读写端口，隔离 cast 与 data.repository，消除包级循环依赖。
 */
interface CastPreferencesStore {
    val playTargetMode: StateFlow<PlayTargetMode>
    val castQualityPreference: StateFlow<CastQualityPreference>
    val savedDlnaDevice: StateFlow<DlnaDevice?>

    fun setPlayTargetMode(mode: PlayTargetMode)
    fun setCastQualityPreference(pref: CastQualityPreference)
    fun setSavedDlnaDevice(device: DlnaDevice?)
}
