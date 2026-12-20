package com.yaahua.vcam.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.yaahua.vcam.ConfigManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MainUiState(
    val isModuleDisabled: Boolean = false,
    val playVideoSound: Boolean = false,
    val forcePrivateDir: Boolean = false,
    val disableToast: Boolean = false,
    val enableRandomPlay: Boolean = false,
    val enableMicHook: Boolean = false,
    val micHookMode: String = "mute",
    val enablePhotoFake: Boolean = false,
    val notificationControlEnabled: Boolean = false,
    val overlayControlEnabled: Boolean = false,
    val hasPermission: Boolean = false,
    val isXposedActive: Boolean = true,
    val mediaSourceType: String = ConfigManager.MEDIA_SOURCE_LOCAL,
    val streamUrl: String = "",
    val streamAutoReconnect: Boolean = true,
    val streamLocalFallback: Boolean = true,
    val streamTransportHint: String = "auto",
    val streamTimeoutMs: Long = 8000L
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val configManager = ConfigManager().apply { setContext(application) }
    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    init {
        loadConfig()
    }

    fun loadConfig() {
        viewModelScope.launch(Dispatchers.IO) {
            configManager.reload()
            _uiState.update { currentState ->
                currentState.copy(
                    isModuleDisabled = configManager.getBoolean(ConfigManager.KEY_DISABLE_MODULE, false),
                    playVideoSound = configManager.getBoolean(ConfigManager.KEY_PLAY_VIDEO_SOUND, false),
                    forcePrivateDir = configManager.getBoolean(ConfigManager.KEY_FORCE_PRIVATE_DIR, false),
                    disableToast = configManager.getBoolean(ConfigManager.KEY_DISABLE_TOAST, false),
                    enableRandomPlay = configManager.getBoolean(ConfigManager.KEY_ENABLE_RANDOM_PLAY, false),
                    enableMicHook = configManager.getBoolean(ConfigManager.KEY_ENABLE_MIC_HOOK, false),
                    micHookMode = configManager.getString(ConfigManager.KEY_MIC_HOOK_MODE, ConfigManager.MIC_MODE_MUTE),
                    enablePhotoFake = configManager.getBoolean(ConfigManager.KEY_ENABLE_PHOTO_FAKE, false),
                    notificationControlEnabled = configManager.getBoolean(ConfigManager.KEY_NOTIFICATION_CONTROL_ENABLED, false),
                    overlayControlEnabled = configManager.getBoolean(ConfigManager.KEY_OVERLAY_CONTROL_ENABLED, false),
                    mediaSourceType = configManager.getString(ConfigManager.KEY_MEDIA_SOURCE_TYPE, ConfigManager.MEDIA_SOURCE_LOCAL),
                    streamUrl = configManager.getString(ConfigManager.KEY_STREAM_URL, ""),
                    streamAutoReconnect = configManager.getBoolean(ConfigManager.KEY_STREAM_AUTO_RECONNECT, true),
                    streamLocalFallback = configManager.getBoolean(ConfigManager.KEY_STREAM_LOCAL_FALLBACK, true),
                    streamTransportHint = configManager.getString(ConfigManager.KEY_STREAM_TRANSPORT_HINT, "auto"),
                    streamTimeoutMs = configManager.getLong(ConfigManager.KEY_STREAM_TIMEOUT_MS, 8000L)
                )
            }
        }
    }

    fun updatePermissionStatus(hasPermission: Boolean) {
        _uiState.update { it.copy(hasPermission = hasPermission) }
    }

    // ------ Setters ------

    fun setModuleDisabled(disabled: Boolean) {
        _uiState.update { it.copy(isModuleDisabled = disabled) }
        viewModelScope.launch(Dispatchers.IO) {
            configManager.setBoolean(ConfigManager.KEY_DISABLE_MODULE, disabled)
        }
    }
    fun setPlayVideoSound(enabled: Boolean) {
        _uiState.update { it.copy(playVideoSound = enabled) }
        viewModelScope.launch(Dispatchers.IO) {
            configManager.setBoolean(ConfigManager.KEY_PLAY_VIDEO_SOUND, enabled)
        }
    }
    fun setForcePrivateDir(enabled: Boolean) {
        _uiState.update { it.copy(forcePrivateDir = enabled) }
        viewModelScope.launch(Dispatchers.IO) {
            configManager.setBoolean(ConfigManager.KEY_FORCE_PRIVATE_DIR, enabled)
        }
    }
    fun setDisableToast(disabled: Boolean) {
        _uiState.update { it.copy(disableToast = disabled) }
        viewModelScope.launch(Dispatchers.IO) {
            configManager.setBoolean(ConfigManager.KEY_DISABLE_TOAST, disabled)
        }
    }
    fun setEnableRandomPlay(enabled: Boolean) {
        _uiState.update { it.copy(enableRandomPlay = enabled) }
        viewModelScope.launch(Dispatchers.IO) {
            configManager.setBoolean(ConfigManager.KEY_ENABLE_RANDOM_PLAY, enabled)
        }
    }
    fun setEnableMicHook(enabled: Boolean) {
        _uiState.update { it.copy(enableMicHook = enabled) }
        viewModelScope.launch(Dispatchers.IO) {
            configManager.setBoolean(ConfigManager.KEY_ENABLE_MIC_HOOK, enabled)
        }
    }
    fun setMicHookMode(mode: String) {
        _uiState.update { it.copy(micHookMode = mode) }
        viewModelScope.launch(Dispatchers.IO) {
            configManager.setString(ConfigManager.KEY_MIC_HOOK_MODE, mode)
        }
    }
    fun setEnablePhotoFake(enabled: Boolean) {
        _uiState.update { it.copy(enablePhotoFake = enabled) }
        viewModelScope.launch(Dispatchers.IO) {
            configManager.setBoolean(ConfigManager.KEY_ENABLE_PHOTO_FAKE, enabled)
        }
    }
    fun setNotificationControlEnabled(enabled: Boolean) {
        _uiState.update { it.copy(notificationControlEnabled = enabled) }
        viewModelScope.launch(Dispatchers.IO) {
            configManager.setBoolean(ConfigManager.KEY_NOTIFICATION_CONTROL_ENABLED, enabled)
        }
    }
    fun setOverlayControlEnabled(enabled: Boolean) {
        _uiState.update { it.copy(overlayControlEnabled = enabled) }
        viewModelScope.launch(Dispatchers.IO) {
            configManager.setBoolean(ConfigManager.KEY_OVERLAY_CONTROL_ENABLED, enabled)
        }
    }
    fun setMediaSourceType(type: String) {
        _uiState.update { it.copy(mediaSourceType = type) }
        viewModelScope.launch(Dispatchers.IO) {
            configManager.setString(ConfigManager.KEY_MEDIA_SOURCE_TYPE, type)
        }
    }
    fun setStreamUrl(url: String) {
        _uiState.update { it.copy(streamUrl = url) }
        viewModelScope.launch(Dispatchers.IO) {
            configManager.setString(ConfigManager.KEY_STREAM_URL, url)
        }
    }
    fun setStreamAutoReconnect(enabled: Boolean) {
        _uiState.update { it.copy(streamAutoReconnect = enabled) }
        viewModelScope.launch(Dispatchers.IO) {
            configManager.setBoolean(ConfigManager.KEY_STREAM_AUTO_RECONNECT, enabled)
        }
    }
    fun setStreamLocalFallback(enabled: Boolean) {
        _uiState.update { it.copy(streamLocalFallback = enabled) }
        viewModelScope.launch(Dispatchers.IO) {
            configManager.setBoolean(ConfigManager.KEY_STREAM_LOCAL_FALLBACK, enabled)
        }
    }
    fun setStreamTransportHint(hint: String) {
        _uiState.update { it.copy(streamTransportHint = hint) }
        viewModelScope.launch(Dispatchers.IO) {
            configManager.setString(ConfigManager.KEY_STREAM_TRANSPORT_HINT, hint)
        }
    }
    fun setStreamTimeoutMs(timeout: Long) {
        _uiState.update { it.copy(streamTimeoutMs = timeout) }
        viewModelScope.launch(Dispatchers.IO) {
            configManager.setLong(ConfigManager.KEY_STREAM_TIMEOUT_MS, timeout)
        }
    }
}