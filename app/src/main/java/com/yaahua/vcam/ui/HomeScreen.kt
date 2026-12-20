package com.yaahua.vcam.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yaahua.vcam.R
import com.yaahua.vcam.ui.theme.AppleIconBadge
import com.yaahua.vcam.ui.theme.LocalAppleColors
import com.yaahua.vcam.ui.theme.liquidGlassSurface

@Composable
fun HomeScreen(
    mainViewModel: MainViewModel,
    onPermissionRequest: () -> Unit
) {
    val mainUiState by mainViewModel.uiState.collectAsState()
    val isWorking = mainUiState.hasPermission && !mainUiState.isModuleDisabled

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        StatusCard(
            isXposedActive = mainUiState.isXposedActive,
            hasPermission = mainUiState.hasPermission,
            isWorking = isWorking,
            isRandomPlay = mainUiState.enableRandomPlay,
            enableMicHook = mainUiState.enableMicHook,
            micHookMode = mainUiState.micHookMode,
            playVideoSound = mainUiState.playVideoSound,
            notificationControlEnabled = mainUiState.notificationControlEnabled,
            onPermissionRequest = onPermissionRequest
        )

        SupportCard()

        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
fun StatusCard(
    isXposedActive: Boolean,
    hasPermission: Boolean,
    isWorking: Boolean,
    isRandomPlay: Boolean,
    enableMicHook: Boolean,
    micHookMode: String,
    playVideoSound: Boolean,
    notificationControlEnabled: Boolean,
    onPermissionRequest: () -> Unit
) {
    val apple = LocalAppleColors.current
    val (accentColor, statusText, statusIcon, badgeTint) = when {
        !isXposedActive -> Quadruple(
            apple.red,
            stringResource(R.string.status_module_inactive),
            Icons.Rounded.Error,
            apple.red.copy(alpha = if (apple.isDark) 0.16f else 0.10f)
        )
        !hasPermission -> Quadruple(
            apple.orange,
            stringResource(R.string.status_no_permission),
            Icons.Rounded.Error,
            apple.orange.copy(alpha = if (apple.isDark) 0.16f else 0.10f)
        )
        isWorking -> Quadruple(
            apple.green,
            stringResource(R.string.status_working),
            Icons.Rounded.CheckCircle,
            apple.green.copy(alpha = if (apple.isDark) 0.15f else 0.08f)
        )
        else -> Quadruple(
            apple.gray,
            stringResource(R.string.status_paused),
            Icons.Rounded.PauseCircle,
            apple.gray.copy(alpha = if (apple.isDark) 0.18f else 0.10f)
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlassSurface(shape = RoundedCornerShape(26.dp), elevation = 10.dp)
            .padding(20.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(badgeTint),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = statusIcon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(30.dp)
                )
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 21.sp
                    ),
                    color = apple.label
                )
                Spacer(modifier = Modifier.height(3.dp))
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(badgeTint)
                        .padding(horizontal = 10.dp, vertical = 3.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(accentColor)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isWorking) stringResource(R.string.status_value_on)
                            else if (!hasPermission || !isXposedActive) "LSPosed"
                            else stringResource(R.string.status_paused),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = accentColor
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        if (!isXposedActive) {
            Text(
                text = stringResource(R.string.status_activate_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = apple.secondaryLabel
            )
        } else if (!hasPermission) {
            Button(
                onClick = onPermissionRequest,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = apple.blue,
                    contentColor = Color.White
                ),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stringResource(R.string.status_grant_permission),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        } else {
            HorizontalDivider(color = apple.separator, thickness = 0.5.dp)
            Spacer(modifier = Modifier.height(10.dp))

            StatusRow(
                icon = Icons.Rounded.Videocam,
                iconBg = apple.blue,
                label = stringResource(R.string.status_label_play_mode),
                value = if (isRandomPlay) stringResource(R.string.status_value_random_play)
                else stringResource(R.string.status_value_sequential_play),
                valueIcon = if (isRandomPlay) Icons.Rounded.Shuffle else null
            )

            val micStatusValue = if (!enableMicHook) {
                stringResource(R.string.status_value_off)
            } else {
                when (micHookMode) {
                    "mute" -> stringResource(R.string.status_value_mic_mute)
                    "replace" -> stringResource(R.string.status_value_mic_replace)
                    "video_sync" -> stringResource(R.string.status_value_mic_sync)
                    else -> stringResource(R.string.status_value_off)
                }
            }
            StatusRow(
                icon = if (enableMicHook) Icons.Rounded.Mic else Icons.Rounded.MicOff,
                iconBg = if (enableMicHook) apple.pink else apple.gray,
                label = stringResource(R.string.status_label_mic),
                value = micStatusValue
            )

            StatusRow(
                icon = if (playVideoSound) Icons.Rounded.VolumeUp else Icons.Rounded.VolumeOff,
                iconBg = if (playVideoSound) apple.orange else apple.gray,
                label = stringResource(R.string.status_label_video_sound),
                value = if (playVideoSound) stringResource(R.string.status_value_on)
                else stringResource(R.string.status_value_off)
            )

            StatusRow(
                icon = if (notificationControlEnabled) Icons.Rounded.Notifications
                else Icons.Rounded.NotificationsOff,
                iconBg = if (notificationControlEnabled) apple.indigo else apple.gray,
                label = stringResource(R.string.status_label_notification),
                value = if (notificationControlEnabled) stringResource(R.string.status_value_on)
                else stringResource(R.string.status_value_off),
                isLast = true
            )
        }
    }
}

@Composable
private fun StatusRow(
    icon: ImageVector,
    iconBg: Color,
    label: String,
    value: String,
    valueIcon: ImageVector? = null,
    isLast: Boolean = false
) {
    val apple = LocalAppleColors.current

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AppleIconBadge(icon = icon, containerColor = iconBg, size = 28.dp, iconSize = 16.dp)
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = apple.label,
            modifier = Modifier.widthIn(min = 60.dp, max = 120.dp)
        )
        Spacer(modifier = Modifier.weight(1f))
        if (valueIcon != null) {
            Icon(
                imageVector = valueIcon,
                contentDescription = null,
                tint = apple.secondaryLabel,
                modifier = Modifier.size(14.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
        }
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = apple.secondaryLabel,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 180.dp)
        )
    }
    if (!isLast) {
        HorizontalDivider(
            color = apple.separator,
            thickness = 0.5.dp,
            modifier = Modifier.padding(start = 40.dp)
        )
    }
}

@Composable
fun SupportCard() {
    val context = LocalContext.current
    val apple = LocalAppleColors.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlassSurface(shape = RoundedCornerShape(24.dp), elevation = 8.dp)
            .padding(20.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppleIconBadge(
                icon = Icons.Rounded.Favorite,
                containerColor = apple.pink,
                size = 28.dp,
                iconSize = 16.dp
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = stringResource(R.string.support_title),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = apple.label
            )
        }

        Spacer(modifier = Modifier.height(12.dp))
        HorizontalDivider(color = apple.separator, thickness = 0.5.dp)

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/Yaahua/vcam"))
                    )
                }
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppleIconBadge(
                icon = Icons.Rounded.Code,
                containerColor = apple.indigo,
                size = 28.dp,
                iconSize = 16.dp
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = stringResource(R.string.support_github),
                style = MaterialTheme.typography.bodyLarge,
                color = apple.label,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = apple.tertiaryLabel,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
