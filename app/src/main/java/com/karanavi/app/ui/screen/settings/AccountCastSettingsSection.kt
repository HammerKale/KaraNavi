package com.karanavi.app.ui.screen.settings

import android.provider.DocumentsContract
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.karanavi.app.data.db.dao.FolderWithStats
import com.karanavi.app.data.repository.NamedBackupFile
import com.karanavi.app.domain.model.CastQualityPreference
import com.karanavi.app.domain.model.DlnaDevice
import com.karanavi.app.domain.model.PlayTargetMode
import com.karanavi.app.domain.model.ThemeMode
import com.karanavi.app.ui.components.BiliAvatarImage
import com.karanavi.app.ui.components.BiliCookieInputSheet
import com.karanavi.app.ui.components.BiliQrLoginSheet
import com.karanavi.app.ui.components.ClearFolderCacheConfirmDialog
import com.karanavi.app.ui.components.FolderManagementDialogHost
import com.karanavi.app.ui.components.PostLoginFolderImportDialog
import com.karanavi.app.ui.components.SubScreenTopBar
import com.karanavi.app.ui.components.TrashBinSheet
import com.karanavi.app.ui.components.formatFolderSyncTime
import com.karanavi.app.ui.util.LocalDlnaCastManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext


@Composable
internal fun ThemeSectionHost(viewModel: SettingsViewModel) {
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val showSongCovers by viewModel.showSongCovers.collectAsStateWithLifecycle()
    ThemeSection(
        themeMode = themeMode,
        showSongCovers = showSongCovers,
        onThemeSelected = viewModel::setThemeMode,
        onToggleShowSongCovers = viewModel::setShowSongCovers
    )
}

@Composable
internal fun BiliCastAndAccountSectionHost(
    viewModel: SettingsViewModel,
    onOpenQrLogin: () -> Unit,
    onOpenCookieInput: () -> Unit
) {
    val context = LocalContext.current
    val castManager = LocalDlnaCastManager.current
    val playTargetMode by viewModel.playTargetMode.collectAsStateWithLifecycle()
    val castQualityPreference by viewModel.castQualityPreference.collectAsStateWithLifecycle()
    val savedDlnaDevice by viewModel.savedDlnaDevice.collectAsStateWithLifecycle()
    val biliCookie by viewModel.biliCookie.collectAsStateWithLifecycle()
    val biliUserSummary by viewModel.biliUserSummary.collectAsStateWithLifecycle()
    val biliUserMid by viewModel.biliUserMid.collectAsStateWithLifecycle()
    val biliUserName by viewModel.biliUserName.collectAsStateWithLifecycle()
    val biliUserAvatar by viewModel.biliUserAvatar.collectAsStateWithLifecycle()
    val isCookieExpired by viewModel.isCookieExpired.collectAsStateWithLifecycle()
    val accountFeedback by viewModel.accountFeedback.collectAsStateWithLifecycle()

    BiliCastAndAccountSection(
        playTargetMode = playTargetMode,
        castQualityPreference = castQualityPreference,
        savedDlnaDevice = savedDlnaDevice,
        biliCookie = biliCookie,
        biliUserSummary = biliUserSummary,
        biliUserMid = biliUserMid,
        biliUserName = biliUserName,
        biliUserAvatar = biliUserAvatar,
        isCookieExpired = isCookieExpired,
        accountFeedback = accountFeedback,
        onSelectPlayTargetMode = viewModel::setPlayTargetMode,
        onSelectCastQuality = viewModel::setCastQualityPreference,
        onOpenCastPicker = {
            if (castManager != null) {
                castManager.openDevicePicker()
            } else {
                Toast.makeText(context, "投屏管理器尚未初始化", Toast.LENGTH_SHORT).show()
            }
        },
        onOpenQrLogin = onOpenQrLogin,
        onOpenCookieInput = onOpenCookieInput,
        onLogout = {
            viewModel.logoutBiliAccount()
            Toast.makeText(context, "已退出Bilibili账号登录", Toast.LENGTH_SHORT).show()
        }
    )
}


@Composable
private fun BiliCastAndAccountSection(
    playTargetMode: PlayTargetMode,
    castQualityPreference: CastQualityPreference,
    savedDlnaDevice: DlnaDevice?,
    biliCookie: String,
    biliUserSummary: String,
    biliUserMid: Long,
    biliUserName: String,
    biliUserAvatar: String,
    isCookieExpired: Boolean,
    accountFeedback: TestFeedback?,
    onSelectPlayTargetMode: (PlayTargetMode) -> Unit,
    onSelectCastQuality: (CastQualityPreference) -> Unit,
    onOpenCastPicker: () -> Unit,
    onOpenQrLogin: () -> Unit,
    onOpenCookieInput: () -> Unit,
    onLogout: () -> Unit
) {
    val isLoggedIn = biliCookie.isNotBlank()
    val displayName = biliUserName.ifBlank {
        biliUserSummary.substringBefore(" (UID").trim().ifBlank { "Cookie已配置" }
    }
    SettingsCard(
        icon = Icons.Rounded.Cast,
        title = "账号管理与投屏播放",
        subtitle = "登录后可便捷同步和管理您的收藏夹"
    ) {
        Text(
            text = "Bilibili登陆状态",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(8.dp))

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
                                "Cookie已过期，请重新扫码或更新Cookie"
                            isLoggedIn ->
                                "同步收藏夹与DLNA投屏取流均会自动携带该账号Cookie"
                            else ->
                                "可正常投屏并手动导入收藏夹"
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
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = onOpenQrLogin,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
            ) {
                Icon(Icons.Rounded.QrCode2, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "扫码登录",
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    softWrap = false
                )
            }
            FilledTonalButton(
                onClick = onOpenCookieInput,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                modifier = Modifier
                    .weight(if (isLoggedIn) 1.18f else 1f)
                    .height(40.dp)
            ) {
                Icon(Icons.Rounded.VpnKey, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = if (isLoggedIn) "更新Cookie" else "配置Cookie",
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    softWrap = false
                )
            }
            if (isLoggedIn) {
                OutlinedButton(
                    onClick = onLogout,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    modifier = Modifier
                        .weight(0.92f)
                        .height(40.dp)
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

        if (accountFeedback != null) {
            Spacer(modifier = Modifier.height(10.dp))
            val bg = when {
                !accountFeedback.isSuccess -> MaterialTheme.colorScheme.errorContainer
                accountFeedback.isWarning -> MaterialTheme.colorScheme.secondaryContainer
                else -> MaterialTheme.colorScheme.primaryContainer
            }
            val fg = when {
                !accountFeedback.isSuccess -> MaterialTheme.colorScheme.onErrorContainer
                accountFeedback.isWarning -> MaterialTheme.colorScheme.onSecondaryContainer
                else -> MaterialTheme.colorScheme.onPrimaryContainer
            }
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = bg,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = accountFeedback.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = fg,
                    modifier = Modifier.padding(10.dp)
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
                            softWrap = false
                        )
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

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
                            softWrap = false
                        )
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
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
                        text = savedDlnaDevice?.locationUrl ?: "点歌时将自动扫描局域网DLNA设备",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                FilledTonalButton(
                    onClick = onOpenCastPicker,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    modifier = Modifier.height(36.dp)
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
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "设备列表",
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ThemeSection(
    themeMode: ThemeMode,
    showSongCovers: Boolean,
    onThemeSelected: (ThemeMode) -> Unit,
    onToggleShowSongCovers: (Boolean) -> Unit
) {
    SettingsCard(
        icon = Icons.Rounded.Tune,
        title = "主题"
    ) {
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
                            softWrap = false
                        )
                    }
                )
            }
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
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
                    text = "开启后在歌曲卡片左侧显示缩略图，点击封面可收藏歌曲",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Switch(
                checked = showSongCovers,
                onCheckedChange = onToggleShowSongCovers
            )
        }
    }
}
