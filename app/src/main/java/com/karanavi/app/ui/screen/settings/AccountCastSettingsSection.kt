package com.karanavi.app.ui.screen.settings

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.karanavi.app.domain.model.CastQualityPreference
import com.karanavi.app.domain.model.DefaultVocalTrack
import com.karanavi.app.domain.model.DlnaDevice
import com.karanavi.app.domain.model.PlayTargetMode
import com.karanavi.app.domain.model.ThemeMode
import com.karanavi.app.ui.components.BiliAvatarImage
import com.karanavi.app.ui.util.LocalDlnaCastManager
import java.net.URI

@Composable
internal fun AppearanceSettingsHost(viewModel: SettingsViewModel) {
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val showSongCovers by viewModel.showSongCovers.collectAsStateWithLifecycle()
    AppearanceSection(
        themeMode = themeMode,
        showSongCovers = showSongCovers,
        onThemeSelected = viewModel::setThemeMode,
        onToggleShowSongCovers = viewModel::setShowSongCovers
    )
}

@Composable
internal fun PlaybackCastSettingsHost(viewModel: SettingsViewModel) {
    val context = LocalContext.current
    val castManager = LocalDlnaCastManager.current
    val defaultVocalTrack by viewModel.defaultVocalTrack.collectAsStateWithLifecycle()
    val playTargetMode by viewModel.playTargetMode.collectAsStateWithLifecycle()
    val castQualityPreference by viewModel.castQualityPreference.collectAsStateWithLifecycle()
    val savedDlnaDevice by viewModel.savedDlnaDevice.collectAsStateWithLifecycle()

    PlaybackCastSection(
        defaultVocalTrack = defaultVocalTrack,
        playTargetMode = playTargetMode,
        castQualityPreference = castQualityPreference,
        savedDlnaDevice = savedDlnaDevice,
        onSelectDefaultVocalTrack = viewModel::setDefaultVocalTrack,
        onSelectPlayTargetMode = viewModel::setPlayTargetMode,
        onSelectCastQuality = viewModel::setCastQualityPreference,
        onOpenCastPicker = {
            if (castManager != null) {
                castManager.openDevicePicker()
            } else {
                Toast.makeText(context, "投屏管理器尚未初始化", Toast.LENGTH_SHORT).show()
            }
        },
        onUnbindDevice = {
            viewModel.clearSavedDlnaDevice()
            Toast.makeText(context, "已解绑默认投屏设备", Toast.LENGTH_SHORT).show()
        }
    )
}

@Composable
internal fun BiliAccountSectionHost(
    viewModel: SettingsViewModel,
    onOpenQrLogin: () -> Unit,
    onOpenCookieInput: () -> Unit,
    onOpenImportFolders: () -> Unit
) {
    val biliCookie by viewModel.biliCookie.collectAsStateWithLifecycle()
    val biliUserSummary by viewModel.biliUserSummary.collectAsStateWithLifecycle()
    val biliUserMid by viewModel.biliUserMid.collectAsStateWithLifecycle()
    val biliUserName by viewModel.biliUserName.collectAsStateWithLifecycle()
    val biliUserAvatar by viewModel.biliUserAvatar.collectAsStateWithLifecycle()
    val isCookieExpired by viewModel.isCookieExpired.collectAsStateWithLifecycle()
    val accountFeedback by viewModel.accountFeedback.collectAsStateWithLifecycle()

    var showLogoutConfirm by remember { mutableStateOf(false) }

    BiliAccountSection(
        biliCookie = biliCookie,
        biliUserSummary = biliUserSummary,
        biliUserMid = biliUserMid,
        biliUserName = biliUserName,
        biliUserAvatar = biliUserAvatar,
        isCookieExpired = isCookieExpired,
        accountFeedback = accountFeedback,
        onOpenQrLogin = onOpenQrLogin,
        onOpenCookieInput = onOpenCookieInput,
        onOpenImportFolders = onOpenImportFolders,
        onRequestLogout = { showLogoutConfirm = true }
    )

    if (showLogoutConfirm) {
        AlertDialog(
            onDismissRequest = { showLogoutConfirm = false },
            title = { Text("退出 Bilibili 账号登录？") },
            text = {
                Text("退出后将清除本机保存的 Cookie，私有收藏夹同步与高清投屏取流将恢复游客权限（不会删除本地已同步曲库）。")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showLogoutConfirm = false
                        viewModel.logoutBiliAccount()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text("确认退出")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showLogoutConfirm = false }) {
                    Text("取消")
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppearanceSection(
    themeMode: ThemeMode,
    showSongCovers: Boolean,
    onThemeSelected: (ThemeMode) -> Unit,
    onToggleShowSongCovers: (Boolean) -> Unit
) {
    SettingsCard(
        icon = Icons.Rounded.Tune,
        title = "外观显示"
    ) {
        Text(
            text = "主题模式",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(8.dp))
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            val modes = ThemeMode.entries
            modes.forEachIndexed { index, mode ->
                SegmentedButton(
                    selected = themeMode == mode,
                    onClick = { onThemeSelected(mode) },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = modes.size),
                    icon = {},
                    label = {
                        Text(
                            text = mode.title,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                )
            }
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(10.dp))
                .toggleable(
                    value = showSongCovers,
                    role = Role.Switch,
                    onValueChange = onToggleShowSongCovers
                )
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "列表显示视频封面",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "开启后在歌曲卡片左侧显示缩略图，点击封面可快速标星",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Switch(
                checked = showSongCovers,
                onCheckedChange = null
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlaybackCastSection(
    defaultVocalTrack: DefaultVocalTrack,
    playTargetMode: PlayTargetMode,
    castQualityPreference: CastQualityPreference,
    savedDlnaDevice: DlnaDevice?,
    onSelectDefaultVocalTrack: (DefaultVocalTrack) -> Unit,
    onSelectPlayTargetMode: (PlayTargetMode) -> Unit,
    onSelectCastQuality: (CastQualityPreference) -> Unit,
    onOpenCastPicker: () -> Unit,
    onUnbindDevice: () -> Unit
) {
    SettingsCard(
        icon = Icons.Rounded.Cast,
        title = "点歌与投屏播放",
        subtitle = "配置双音轨默认播放音轨、点歌播放方式及 DLNA 投屏设备"
    ) {
        Text(
            text = "双音轨默认点击播放",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "点击含「原唱 / 伴奏」分P的歌曲整行时默认播放的音轨，也可随时点击行内胶囊单独选择",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(8.dp))
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            val tracks = DefaultVocalTrack.entries
            tracks.forEachIndexed { index, track ->
                SegmentedButton(
                    selected = defaultVocalTrack == track,
                    onClick = { onSelectDefaultVocalTrack(track) },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = tracks.size),
                    icon = {},
                    label = {
                        Text(
                            text = track.label,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                )
            }
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 14.dp))

        Text(
            text = "默认点歌方式",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(8.dp))
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            val modes = PlayTargetMode.entries
            modes.forEachIndexed { index, mode ->
                SegmentedButton(
                    selected = playTargetMode == mode,
                    onClick = { onSelectPlayTargetMode(mode) },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = modes.size),
                    icon = {},
                    label = {
                        Text(
                            text = mode.label,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                )
            }
        }

        AnimatedVisibility(
            visible = playTargetMode == PlayTargetMode.DLNA_CAST,
            enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
            exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = "偏好投屏画质",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(6.dp))
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    val qualities = CastQualityPreference.entries
                    qualities.forEachIndexed { index, pref ->
                        SegmentedButton(
                            selected = castQualityPreference == pref,
                            onClick = { onSelectCastQuality(pref) },
                            shape = SegmentedButtonDefaults.itemShape(index = index, count = qualities.size),
                            icon = {},
                            label = {
                                Text(
                                    text = pref.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                val hostSubtitle = remember(savedDlnaDevice?.locationUrl) {
                    savedDlnaDevice?.let { extractDlnaHostDisplay(it.locationUrl) }
                        ?: "点歌时将自动扫描局域网 DLNA 设备"
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (savedDlnaDevice != null) {
                                        "默认电视：${savedDlnaDevice.friendlyName}"
                                    } else {
                                        "暂未绑定默认投屏设备"
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = hostSubtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilledTonalButton(
                                onClick = onOpenCastPicker,
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(40.dp)
                            ) {
                                Icon(
                                    imageVector = if (savedDlnaDevice != null) {
                                        Icons.Rounded.CastConnected
                                    } else {
                                        Icons.Rounded.Cast
                                    },
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "管理投屏设备",
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (savedDlnaDevice != null) {
                                OutlinedButton(
                                    onClick = onUnbindDevice,
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                    modifier = Modifier.height(40.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.LinkOff,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "解绑",
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BiliAccountSection(
    biliCookie: String,
    biliUserSummary: String,
    biliUserMid: Long,
    biliUserName: String,
    biliUserAvatar: String,
    isCookieExpired: Boolean,
    accountFeedback: TestFeedback?,
    onOpenQrLogin: () -> Unit,
    onOpenCookieInput: () -> Unit,
    onOpenImportFolders: () -> Unit,
    onRequestLogout: () -> Unit
) {
    val isLoggedIn = biliCookie.isNotBlank()
    val displayName = biliUserName.ifBlank {
        biliUserSummary.substringBefore(" (UID").trim().ifBlank { "Cookie已配置" }
    }
    SettingsCard(
        icon = Icons.Rounded.AccountCircle,
        title = "Bilibili 登录状态",
        subtitle = "登录后可同步私有收藏夹、一键导入账号收藏夹，并解锁 720P 高清投屏取流"
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = when {
                isLoggedIn && isCookieExpired -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f)
                isLoggedIn -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
                else -> MaterialTheme.colorScheme.surfaceContainer
            },
            border = when {
                isLoggedIn && isCookieExpired -> BorderStroke(1.dp, MaterialTheme.colorScheme.error)
                isLoggedIn -> BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                else -> null
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isLoggedIn) {
                    BiliAvatarImage(
                        url = biliUserAvatar,
                        contentDescription = displayName,
                        placeholderIconSize = 22.dp,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            isLoggedIn && isCookieExpired -> "$displayName（登录态已失效）"
                            isLoggedIn -> displayName
                            else -> "当前为游客模式"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        color = if (isLoggedIn && isCookieExpired) {
                            MaterialTheme.colorScheme.onErrorContainer
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (isLoggedIn && biliUserMid > 0L) {
                        Text(
                            text = "UID $biliUserMid",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isCookieExpired) {
                                MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f)
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = when {
                            isLoggedIn && isCookieExpired ->
                                "Cookie 已过期，请重新扫码或更新 Cookie"
                            isLoggedIn ->
                                "同步收藏夹与 DLNA 投屏取流均会自动携带该账号凭据"
                            else ->
                                "可正常投屏并手动导入公开收藏夹"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isLoggedIn && isCookieExpired) {
                            MaterialTheme.colorScheme.onErrorContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = onOpenQrLogin,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
            ) {
                Icon(Icons.Rounded.QrCode2, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (isLoggedIn) "重新扫码" else "扫码登录",
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
            FilledTonalButton(
                onClick = onOpenCookieInput,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
            ) {
                Icon(Icons.Rounded.VpnKey, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (isLoggedIn) "更新 Cookie" else "配置 Cookie",
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (isLoggedIn) {
            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedButton(
                    onClick = onOpenImportFolders,
                    enabled = !isCookieExpired,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    modifier = Modifier.height(40.dp)
                ) {
                    Icon(Icons.Rounded.FolderCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "导入账号收藏夹",
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                TextButton(
                    onClick = onRequestLogout,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    modifier = Modifier.height(40.dp)
                ) {
                    Text(
                        text = "退出登录",
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        AnimatedVisibility(visible = accountFeedback != null) {
            FeedbackBanner(feedback = accountFeedback)
        }
    }
}

private fun extractDlnaHostDisplay(locationUrl: String): String {
    val trimmed = locationUrl.trim()
    if (trimmed.isBlank()) return "已绑定局域网设备"
    return runCatching {
        val uri = URI(trimmed)
        val host = uri.host?.takeIf { it.isNotBlank() } ?: return@runCatching trimmed
        val port = uri.port
        if (port > 0) "局域网地址：$host:$port" else "局域网地址：$host"
    }.getOrDefault(trimmed)
}
