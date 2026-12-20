package com.yaahua.vcam.ui

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.ui.graphics.vector.ImageVector
import com.yaahua.vcam.R

sealed class Screen(val route: String, @StringRes val titleResId: Int, val icon: ImageVector) {
    object Home : Screen("home", R.string.nav_home, Icons.Rounded.Home)
    object Manage : Screen("manage", R.string.nav_manage, Icons.Rounded.VideoLibrary)
    object Settings : Screen("settings", R.string.nav_settings, Icons.Rounded.Settings)
}
