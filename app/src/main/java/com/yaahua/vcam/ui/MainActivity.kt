package com.yaahua.vcam.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.yaahua.vcam.ConfigManager
import com.yaahua.vcam.NotificationService
import com.yaahua.vcam.R
import com.yaahua.vcam.ui.theme.LiquidGlassBackground
import com.yaahua.vcam.ui.theme.LocalAppleColors
import com.yaahua.vcam.ui.theme.VCAMTheme
import com.yaahua.vcam.ui.theme.liquidGlassSurface
import java.io.File

class MainActivity : ComponentActivity() {

    private val mainViewModel: MainViewModel by viewModels()
    private val mediaViewModel: MediaViewModel by viewModels()

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        checkPermissionsStatus()
    }

    private val manageExternalStorageLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        checkPermissionsStatus()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)

        val configManager = ConfigManager()
        if (configManager.migrateIfNeeded()) {
            Toast.makeText(this, getString(R.string.config_migrated), Toast.LENGTH_LONG).show()
        }

        if (configManager.getBoolean(ConfigManager.KEY_NOTIFICATION_CONTROL_ENABLED, false)) {
            try {
                startService(Intent(this, NotificationService::class.java))
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

        setContent {
            VCAMTheme {
                MainApp()
            }
        }
    }

    @Composable
    fun MainApp() {
        val navController = rememberNavController()
        val items = listOf(Screen.Home, Screen.Manage, Screen.Settings)
        val navBackStackEntry by navController.currentBackStackEntryAsState()
        val currentRoute = navBackStackEntry?.destination?.route
        val apple = LocalAppleColors.current

        LiquidGlassBackground {
            Scaffold(
                containerColor = Color.Transparent,
                topBar = {
                    val titleText = when (currentRoute) {
                        Screen.Home.route -> stringResource(id = R.string.app_name)
                        Screen.Manage.route -> stringResource(Screen.Manage.titleResId)
                        Screen.Settings.route -> stringResource(Screen.Settings.titleResId)
                        else -> null
                    }
                    if (titleText != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .statusBarsPadding()
                                .padding(horizontal = 20.dp, vertical = 14.dp)
                        ) {
                            Text(
                                text = titleText,
                                style = MaterialTheme.typography.displayLarge.copy(
                                    fontSize = 30.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = (-0.5).sp
                                ),
                                color = apple.label
                            )
                        }
                    }
                },
                bottomBar = {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 24.dp, vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        LiquidGlassTabBar(
                            items = items,
                            currentRoute = currentRoute,
                            onSelect = { screen ->
                                navController.navigate(screen.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            }
                        )
                    }
                }
            ) { innerPadding ->
                NavHost(
                    navController = navController,
                    startDestination = Screen.Home.route,
                    modifier = Modifier.padding(innerPadding),
                    enterTransition = { fadeIn(animationSpec = tween(180)) },
                    exitTransition = { fadeOut(animationSpec = tween(150)) },
                    popEnterTransition = { fadeIn(animationSpec = tween(180)) },
                    popExitTransition = { fadeOut(animationSpec = tween(150)) }
                ) {
                    composable(Screen.Home.route) {
                        HomeScreen(
                            mainViewModel = mainViewModel,
                            onPermissionRequest = { checkAndRequestPermissions() }
                        )
                    }
                    composable(Screen.Manage.route) {
                        ManageScreen(viewModel = mediaViewModel)
                    }
                    composable(Screen.Settings.route) {
                        SettingsScreen(viewModel = mainViewModel)
                    }
                }
            }
        }
    }

    @Composable
    private fun LiquidGlassTabBar(
        items: List<Screen>,
        currentRoute: String?,
        onSelect: (Screen) -> Unit
    ) {
        val apple = LocalAppleColors.current
        val activePillColor = if (apple.isDark) Color(0x3DFFFFFF) else Color(0xE6FFFFFF)

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .liquidGlassSurface(shape = CircleShape, elevation = 16.dp)
                .padding(5.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEach { screen ->
                val selected = currentRoute == screen.route
                val tint by animateColorAsState(
                    targetValue = if (selected) apple.blue else apple.secondaryLabel,
                    animationSpec = tween(180),
                    label = "tabTint"
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .then(
                            if (selected) {
                                Modifier
                                    .clip(CircleShape)
                                    .background(activePillColor)
                                    .border(
                                        width = 0.75.dp,
                                        color = apple.glassBorderTop.copy(alpha = 0.7f),
                                        shape = CircleShape
                                    )
                            } else {
                                Modifier.clip(CircleShape)
                            }
                        )
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { onSelect(screen) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = screen.icon,
                        contentDescription = stringResource(screen.titleResId),
                        tint = tint,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = stringResource(screen.titleResId),
                        fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        color = tint,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        checkPermissionsStatus()
        mainViewModel.loadConfig()
        mediaViewModel.loadMedia()

        val configManager = ConfigManager()
        if (configManager.getBoolean(ConfigManager.KEY_OVERLAY_CONTROL_ENABLED, false)
            && Settings.canDrawOverlays(this)
        ) {
            try {
                startService(Intent(this, com.yaahua.vcam.NotificationService::class.java))
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private fun checkPermissionsStatus() {
        mainViewModel.updatePermissionStatus(hasStoragePermission())
    }

    private fun checkAndRequestPermissions() {
        if (!hasStoragePermission()) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                if (!android.os.Environment.isExternalStorageManager()) {
                    try {
                        val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)
                        intent.addCategory("android.intent.category.DEFAULT")
                        intent.data = Uri.parse("package:$packageName")
                        manageExternalStorageLauncher.launch(intent)
                    } catch (e: Exception) {
                        val intent = Intent()
                        intent.action = Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION
                        manageExternalStorageLauncher.launch(intent)
                    }
                }
            } else {
                requestPermissionLauncher.launch(
                    arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                )
            }
        }

        // Notification permission (optional, only on Android 13+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissionLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
            }
        }
    }

    private fun hasStoragePermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            android.os.Environment.isExternalStorageManager()
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE).all {
                ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
            }
        }
    }

    private fun initDirectory() {
        val cameraDir = File(android.os.Environment.getExternalStorageDirectory().absolutePath + "/DCIM/Camera1/")
        if (!cameraDir.exists()) cameraDir.mkdirs()
    }
}
