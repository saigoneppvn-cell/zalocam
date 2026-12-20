package com.yaahua.vcam.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.FolderSpecial
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SettingsInputAntenna
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yaahua.vcam.ConfigManager
import com.yaahua.vcam.R
import com.yaahua.vcam.ui.theme.AppleIconBadge
import com.yaahua.vcam.ui.theme.AppleSwitch
import com.yaahua.vcam.ui.theme.LiquidSegmentedControl
import com.yaahua.vcam.ui.theme.LocalAppleColors
import com.yaahua.vcam.ui.theme.liquidGlassSurface

@Composable
fun SettingsScreen(viewModel: MainViewModel) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val scrollState = rememberScrollState()
    val apple = LocalAppleColors.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // General Settings
        SettingsSection(title = stringResource(R.string.settings_category_general)) {
            SettingsSwitchRow(
                icon = Icons.Rounded.NotificationsActive,
                iconBg = apple.red,
                title = stringResource(R.string.settings_notification_control),
                subtitle = stringResource(R.string.settings_notification_control_desc),
                checked = uiState.notificationControlEnabled,
                onCheckedChange = {
                    viewModel.setNotificationControlEnabled(it)
                    if (it) {
                        context.startService(
                            Intent(context, com.yaahua.vcam.NotificationService::class.java).apply {
                                action = "FOREGROUND"
                            }
                        )
                    } else {
                        context.stopService(Intent(context, com.yaahua.vcam.NotificationService::class.java))
                    }
                }
            )
            SettingsDivider()

            SettingsSwitchRow(
                icon = Icons.Rounded.VolumeUp,
                iconBg = apple.orange,
                title = stringResource(R.string.settings_play_sound),
                subtitle = stringResource(R.string.settings_play_sound_desc),
                checked = uiState.playVideoSound,
                onCheckedChange = { viewModel.setPlayVideoSound(it) }
            )
            SettingsDivider()

            SettingsSwitchRow(
                icon = Icons.Rounded.Mic,
                iconBg = apple.pink,
                title = stringResource(R.string.settings_mic_hook),
                subtitle = stringResource(R.string.settings_mic_hook_desc),
                checked = uiState.enableMicHook,
                onCheckedChange = { viewModel.setEnableMicHook(it) }
            )

            AnimatedVisibility(
                visible = uiState.enableMicHook,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 42.dp, top = 4.dp, bottom = 6.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (apple.isDark) Color(0x33FFFFFF) else Color(0x0A000000))
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    MicModeOption(
                        title = stringResource(R.string.mic_mode_mute),
                        description = stringResource(R.string.mic_mode_mute_desc),
                        selected = uiState.micHookMode == "mute",
                        onClick = { viewModel.setMicHookMode("mute") }
                    )
                    HorizontalDivider(color = apple.separator, thickness = 0.5.dp)
                    MicModeOption(
                        title = stringResource(R.string.mic_mode_replace),
                        description = stringResource(R.string.mic_mode_replace_desc),
                        selected = uiState.micHookMode == "replace",
                        onClick = { viewModel.setMicHookMode("replace") }
                    )
                    HorizontalDivider(color = apple.separator, thickness = 0.5.dp)
                    MicModeOption(
                        title = stringResource(R.string.mic_mode_video_sync),
                        description = stringResource(R.string.mic_mode_video_sync_desc),
                        selected = uiState.micHookMode == "video_sync",
                        onClick = { viewModel.setMicHookMode("video_sync") }
                    )
                }
            }
            SettingsDivider()

            SettingsSwitchRow(
                icon = Icons.Rounded.Shuffle,
                iconBg = apple.purple,
                title = stringResource(R.string.settings_random_play),
                subtitle = stringResource(R.string.settings_random_play_desc),
                checked = uiState.enableRandomPlay,
                onCheckedChange = { viewModel.setEnableRandomPlay(it) }
            )
        }

        // Stream Settings
        SettingsSection(title = stringResource(R.string.settings_category_stream)) {
            val isStreamMode = uiState.mediaSourceType == ConfigManager.MEDIA_SOURCE_STREAM

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppleIconBadge(icon = Icons.Rounded.SettingsInputAntenna, containerColor = apple.teal)
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = stringResource(R.string.settings_media_source_type),
                    style = MaterialTheme.typography.bodyLarge,
                    color = apple.label,
                    modifier = Modifier.weight(1f)
                )
            }

            LiquidSegmentedControl(
                options = listOf(
                    stringResource(R.string.settings_media_source_local) to Icons.Rounded.Videocam,
                    stringResource(R.string.settings_media_source_stream) to Icons.Rounded.Link
                ),
                selectedIndex = if (isStreamMode) 1 else 0,
                onSelect = { idx ->
                    viewModel.setMediaSourceType(
                        if (idx == 1) ConfigManager.MEDIA_SOURCE_STREAM
                        else ConfigManager.MEDIA_SOURCE_LOCAL
                    )
                },
                modifier = Modifier.padding(top = 4.dp, bottom = 6.dp)
            )

            AnimatedVisibility(
                visible = isStreamMode,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(modifier = Modifier.padding(top = 8.dp)) {
                    var urlText by remember(uiState.streamUrl) { mutableStateOf(uiState.streamUrl) }
                    OutlinedTextField(
                        value = urlText,
                        onValueChange = { urlText = it },
                        label = { Text(stringResource(R.string.settings_stream_url)) },
                        placeholder = { Text(stringResource(R.string.settings_stream_url_hint)) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = apple.blue,
                            unfocusedBorderColor = apple.separator,
                            focusedLabelColor = apple.blue
                        ),
                        modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri)
                    )
                    if (urlText != uiState.streamUrl) {
                        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                            TextButton(
                                onClick = { viewModel.setStreamUrl(urlText) },
                                colors = ButtonDefaults.textButtonColors(contentColor = apple.blue)
                            ) {
                                Text(stringResource(R.string.positive), fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    SettingsSwitchRow(
                        icon = Icons.Rounded.Refresh,
                        iconBg = apple.blue,
                        title = stringResource(R.string.settings_stream_auto_reconnect),
                        subtitle = stringResource(R.string.settings_stream_auto_reconnect_desc),
                        checked = uiState.streamAutoReconnect,
                        onCheckedChange = { viewModel.setStreamAutoReconnect(it) }
                    )
                    SettingsDivider()

                    SettingsSwitchRow(
                        icon = Icons.Rounded.Videocam,
                        iconBg = apple.mint,
                        title = stringResource(R.string.settings_stream_local_fallback),
                        subtitle = stringResource(R.string.settings_stream_local_fallback_desc),
                        checked = uiState.streamLocalFallback,
                        onCheckedChange = { viewModel.setStreamLocalFallback(it) }
                    )
                    SettingsDivider()

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AppleIconBadge(icon = Icons.Rounded.SettingsInputAntenna, containerColor = apple.indigo)
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = stringResource(R.string.settings_stream_transport_hint),
                            style = MaterialTheme.typography.bodyLarge,
                            color = apple.label,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    LiquidSegmentedControl(
                        options = listOf(
                            stringResource(R.string.settings_stream_transport_auto) to null,
                            stringResource(R.string.settings_stream_transport_tcp) to null,
                            stringResource(R.string.settings_stream_transport_udp) to null
                        ),
                        selectedIndex = when (uiState.streamTransportHint) {
                            "tcp" -> 1
                            "udp" -> 2
                            else -> 0
                        },
                        onSelect = { idx ->
                            viewModel.setStreamTransportHint(
                                when (idx) {
                                    1 -> "tcp"
                                    2 -> "udp"
                                    else -> "auto"
                                }
                            )
                        },
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                    SettingsDivider()

                    var timeoutText by remember(uiState.streamTimeoutMs) {
                        mutableStateOf(uiState.streamTimeoutMs.toString())
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AppleIconBadge(icon = Icons.Rounded.Timer, containerColor = apple.orange)
                        Spacer(modifier = Modifier.width(12.dp))
                        OutlinedTextField(
                            value = timeoutText,
                            onValueChange = { newVal ->
                                timeoutText = newVal
                                newVal.toLongOrNull()?.let { viewModel.setStreamTimeoutMs(it) }
                            },
                            label = { Text(stringResource(R.string.settings_stream_timeout)) },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = apple.blue,
                                unfocusedBorderColor = apple.separator,
                                focusedLabelColor = apple.blue
                            ),
                            modifier = Modifier.weight(1f),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            suffix = { Text("ms", color = apple.secondaryLabel) }
                        )
                    }
                }
            }
        }

        // Advanced Settings
        SettingsSection(title = stringResource(R.string.settings_category_advanced)) {
            SettingsSwitchRow(
                icon = Icons.Rounded.FolderSpecial,
                iconBg = apple.yellow,
                title = stringResource(R.string.settings_force_private_dir),
                subtitle = stringResource(R.string.settings_force_private_dir_desc),
                checked = uiState.forcePrivateDir,
                onCheckedChange = { viewModel.setForcePrivateDir(it) }
            )
            SettingsDivider()

            SettingsSwitchRow(
                icon = Icons.Rounded.NotificationsOff,
                iconBg = apple.gray,
                title = stringResource(R.string.settings_disable_toast),
                subtitle = stringResource(R.string.settings_disable_toast_desc),
                checked = uiState.disableToast,
                onCheckedChange = { viewModel.setDisableToast(it) }
            )
            SettingsDivider()

            SettingsSwitchRow(
                icon = Icons.Rounded.Image,
                iconBg = apple.green,
                title = stringResource(R.string.settings_enable_photo_fake),
                subtitle = stringResource(R.string.settings_enable_photo_fake_desc),
                checked = uiState.enablePhotoFake,
                onCheckedChange = { viewModel.setEnablePhotoFake(it) }
            )
            SettingsDivider()

            SettingsSwitchRow(
                icon = Icons.Rounded.Videocam,
                iconBg = apple.red,
                title = stringResource(R.string.settings_disable_module),
                subtitle = stringResource(R.string.settings_disable_module_desc),
                checked = uiState.isModuleDisabled,
                onCheckedChange = { viewModel.setModuleDisabled(it) }
            )
            SettingsDivider()

            SettingsClickRow(
                icon = Icons.Rounded.Security,
                iconBg = apple.blue,
                title = stringResource(R.string.settings_system_permission),
                subtitle = stringResource(R.string.settings_system_permission_desc),
                onClick = {
                    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.fromParts("package", context.packageName, null)
                    }
                    context.startActivity(intent)
                }
            )
        }

        // About
        SettingsSection(title = stringResource(R.string.about_title)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppleIconBadge(
                    icon = Icons.Rounded.Info,
                    containerColor = apple.blue,
                    size = 36.dp,
                    iconSize = 20.dp
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.about_app_name),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = apple.label
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = stringResource(R.string.about_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = apple.secondaryLabel
                    )
                }
            }
            SettingsDivider()
            SettingsClickRow(
                icon = Icons.Rounded.Code,
                iconBg = apple.indigo,
                title = "GitHub",
                subtitle = stringResource(R.string.support_github),
                onClick = {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/Yaahua/vcam"))
                    )
                }
            )
        }

        Spacer(modifier = Modifier.height(20.dp))
    }
}

@Composable
private fun SettingsSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    val apple = LocalAppleColors.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title.uppercase(),
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.6.sp
            ),
            color = apple.secondaryLabel,
            modifier = Modifier.padding(start = 14.dp, bottom = 6.dp)
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .liquidGlassSurface(shape = RoundedCornerShape(22.dp), elevation = 6.dp)
                .padding(horizontal = 14.dp, vertical = 4.dp)
        ) {
            content()
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    icon: ImageVector,
    iconBg: Color,
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val apple = LocalAppleColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AppleIconBadge(icon = icon, containerColor = iconBg)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge, color = apple.label)
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = apple.secondaryLabel,
                    lineHeight = 16.sp
                )
            }
        }
        Spacer(modifier = Modifier.width(10.dp))
        AppleSwitch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SettingsClickRow(
    icon: ImageVector,
    iconBg: Color,
    title: String,
    subtitle: String? = null,
    onClick: () -> Unit
) {
    val apple = LocalAppleColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AppleIconBadge(icon = icon, containerColor = iconBg)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge, color = apple.label)
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = apple.secondaryLabel,
                    lineHeight = 16.sp
                )
            }
        }
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = apple.tertiaryLabel,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun MicModeOption(
    title: String,
    description: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val apple = LocalAppleColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = apple.label
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = apple.secondaryLabel,
                lineHeight = 15.sp
            )
        }
        if (selected) {
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(apple.blue),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

@Composable
private fun SettingsDivider() {
    val apple = LocalAppleColors.current
    HorizontalDivider(
        color = apple.separator,
        thickness = 0.5.dp,
        modifier = Modifier.padding(start = 42.dp)
    )
}
