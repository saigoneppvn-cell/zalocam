package com.yaahua.vcam.ui

import android.app.Application
import android.media.MediaMetadataRetriever
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.yaahua.vcam.ConfigManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import com.yaahua.vcam.PcmAudioDecoder

data class VideoItem(
    val name: String,
    val file: File,
    val size: Long,
    val durationMs: Long
)

data class AudioItem(
    val name: String,
    val file: File,
    val size: Long,
    val durationMs: Long
)

data class MediaUiState(
    val videos: List<VideoItem> = emptyList(),
    val audios: List<AudioItem> = emptyList(),
    val selectedVideoName: String? = null,
    val selectedAudioName: String? = null,
    val isLoading: Boolean = false,
    val totalVideoSizeMb: Double = 0.0,
    val totalVideoDurationSec: Long = 0,
    val audioDecodeStatuses: Map<String, String> = emptyMap()
)

class MediaViewModel(application: Application) : AndroidViewModel(application) {
    private val _uiState = MutableStateFlow(MediaUiState())
    val uiState: StateFlow<MediaUiState> = _uiState.asStateFlow()

    private val videoDir = File(ConfigManager.DEFAULT_CONFIG_DIR)
    private val configManager = ConfigManager().apply { setContext(application) }
    private val decodeJobs = ConcurrentHashMap<String, Boolean>()

    private fun pcmCacheFile(video: File): File =
        File(videoDir, PcmAudioDecoder.getCacheFileName(video))

    private fun updateDecodeStatus(name: String, status: String) {
        _uiState.update { it.copy(audioDecodeStatuses = it.audioDecodeStatuses + (name to status)) }
    }

    fun ensureVideoAudioDecoded(video: File) {
        val cacheFile = pcmCacheFile(video)
        if (cacheFile.isFile && cacheFile.length() > 0L && cacheFile.length() % 2L == 0L) {
            updateDecodeStatus(video.name, "READY")
            return
        }
        if (decodeJobs.putIfAbsent(video.absolutePath, true) != null) return
        updateDecodeStatus(video.name, "DECODING")
        viewModelScope.launch(Dispatchers.IO) {
            var temporary: File? = null
            try {
                val pcm = PcmAudioDecoder.decodeAudioToPcm16kMono(video.absolutePath)
                    ?: throw IllegalStateException("Không tìm thấy hoặc không giải mã được track âm thanh")
                if (pcm.isEmpty() || pcm.size % 2 != 0) {
                    throw IllegalStateException("Dữ liệu PCM không hợp lệ")
                }
                temporary = File(videoDir, cacheFile.name + ".part")
                FileOutputStream(temporary).use { output ->
                    output.write(pcm)
                    output.flush()
                    output.fd.sync()
                }
                if (cacheFile.exists() && !cacheFile.delete()) {
                    throw java.io.IOException("Không thay thế được PCM cache cũ")
                }
                if (!temporary.renameTo(cacheFile)) {
                    throw java.io.IOException("Không lưu hoàn tất được PCM cache")
                }
                temporary = null
                cacheFile.setReadable(true, false)
                updateDecodeStatus(video.name, "READY")
            } catch (error: Throwable) {
                temporary?.delete()
                updateDecodeStatus(video.name, "FAILED")
            } finally {
                decodeJobs.remove(video.absolutePath)
            }
        }
    }

    init {
        if (!videoDir.exists()) videoDir.mkdirs()
        loadMedia()
    }

    private fun readDuration(file: File): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
            0L
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
                // Ignore release failures while scanning media.
            }
        }
    }

    fun loadMedia() {
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(isLoading = true) }

            val videoExts = setOf("mp4", "mov", "avi", "mkv", "webm", "mpeg", "mpg", "3gp")
            val videoFiles = videoDir.listFiles { f ->
                videoExts.contains(f.extension.lowercase())
            }?.sorted() ?: emptyList()

            val videoItems = videoFiles.map { f ->
                VideoItem(f.name, f, f.length(), readDuration(f))
            }

            val audioExts = setOf("mp3", "wav", "aac", "m4a", "ogg", "flac", "opus", "wma")
            val audioFiles = videoDir.listFiles { f ->
                audioExts.contains(f.extension.lowercase())
            }?.sorted() ?: emptyList()

            val audioItems = audioFiles.map { f ->
                AudioItem(f.name, f, f.length(), readDuration(f))
            }

            configManager.reload()
            val selectedVideo = configManager.getString(ConfigManager.KEY_SELECTED_VIDEO, null)
            val selectedAudio = configManager.getString(ConfigManager.KEY_SELECTED_AUDIO, null)

            val totalSize = videoFiles.sumOf { it.length() }
            val totalDur = videoItems.sumOf { it.durationMs }

            _uiState.update {
                it.copy(
                    videos = videoItems,
                    audios = audioItems,
                    selectedVideoName = selectedVideo?.let { n ->
                        if (n.startsWith("/")) File(n).name else n
                    },
                    selectedAudioName = selectedAudio,
                    isLoading = false,
                    totalVideoSizeMb = totalSize / 1048576.0,
                    totalVideoDurationSec = totalDur / 1000,
                    audioDecodeStatuses = videoItems.associate { item ->
                        val cache = pcmCacheFile(item.file)
                        item.name to if (cache.isFile && cache.length() > 0L && cache.length() % 2L == 0L)
                            "READY" else "NOT_DECODED"
                    }
                )
            }
            val selectedName = selectedVideo?.let { if (it.startsWith("/")) File(it).name else it }
            val selectedItem = videoItems.firstOrNull { it.name == selectedName }
            if (selectedItem != null) ensureVideoAudioDecoded(selectedItem.file)
        }
    }

    fun selectVideo(name: String) {
        viewModelScope.launch(Dispatchers.IO) {
            configManager.reload()
            val current = configManager.getString(ConfigManager.KEY_SELECTED_VIDEO, null)
            val currentName = if (current != null && current.startsWith("/")) File(current).name else current

            if (currentName == name) {
                configManager.setString(ConfigManager.KEY_SELECTED_VIDEO, "")
                _uiState.update { it.copy(selectedVideoName = null) }
            } else {
                val targetPath = File(videoDir, name).absolutePath
                configManager.setString(ConfigManager.KEY_SELECTED_VIDEO, targetPath)
                _uiState.update { it.copy(selectedVideoName = name) }
                _uiState.value.videos.firstOrNull { it.name == name }?.let { ensureVideoAudioDecoded(it.file) }
            }
        }
    }

    fun selectAudio(name: String) {
        viewModelScope.launch(Dispatchers.IO) {
            configManager.reload()
            val current = configManager.getString(ConfigManager.KEY_SELECTED_AUDIO, null)
            if (current == name) {
                configManager.setString(ConfigManager.KEY_SELECTED_AUDIO, "")
                _uiState.update { it.copy(selectedAudioName = null) }
            } else {
                configManager.setString(ConfigManager.KEY_SELECTED_AUDIO, name)
                _uiState.update { it.copy(selectedAudioName = name) }
            }
        }
    }

    fun deleteFile(file: File) {
        viewModelScope.launch(Dispatchers.IO) {
            file.delete()
            loadMedia()
        }
    }

    fun importFiles(uris: List<android.net.Uri>, isAudio: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            val app = getApplication<Application>()
            if (!videoDir.exists()) videoDir.mkdirs()

            for (uri in uris) {
                var tempFile: File? = null
                try {
                    val resolver = app.contentResolver
                    val mimeType = resolver.getType(uri).orEmpty()
                    if (isAudio && mimeType.isNotEmpty() && !mimeType.startsWith("audio/")) continue
                    if (!isAudio && mimeType.isNotEmpty() && !mimeType.startsWith("video/")) continue

                    var displayName: String? = null
                    resolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                            if (index >= 0) displayName = cursor.getString(index)
                        }
                    }

                    val safeName = File(displayName.orEmpty()).name
                        .replace("\\", "_")
                        .replace("/", "_")
                        .replace(":", "_")
                        .replace("*", "_")
                        .replace("?", "_")
                        .replace("\"", "_")
                        .replace("<", "_")
                        .replace(">", "_")
                        .replace("|", "_")
                        .trim()
                        .take(180)
                    val fallbackExt = when {
                        mimeType.endsWith("quicktime") -> "mov"
                        mimeType.endsWith("webm") -> "webm"
                        mimeType.endsWith("mpeg") -> "mpeg"
                        mimeType.endsWith("wav") -> "wav"
                        mimeType.endsWith("ogg") -> "ogg"
                        mimeType.endsWith("mp4") -> "mp4"
                        mimeType.endsWith("mpeg4") -> if (isAudio) "m4a" else "mp4"
                        else -> if (isAudio) "m4a" else "mp4"
                    }
                    val baseName = (safeName.ifBlank { "import_${System.currentTimeMillis()}.$fallbackExt" })
                    val name = if (baseName.contains('.')) baseName else "$baseName.$fallbackExt"
                    val stem = name.substringBeforeLast('.', name)
                    val ext = name.substringAfterLast('.', "")
                    var destination = File(videoDir, name)
                    var suffix = 1
                    while (destination.exists()) {
                        destination = File(videoDir, "$stem (${suffix++}).$ext")
                    }

                    val temporary = File(videoDir, ".${destination.name}.${System.nanoTime()}.part")
                    tempFile = temporary
                    val input = resolver.openInputStream(uri) ?: throw java.io.IOException("Cannot open media")
                    try {
                        resolver.takePersistableUriPermission(
                            uri,
                            android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                        )
                    } catch (_: Exception) {
                        // Picker providers may grant only a temporary read permission; copy immediately below.
                    }
                    input.use { source ->
                        FileOutputStream(temporary).use { output ->
                            source.copyTo(output)
                            output.flush()
                            output.fd.sync()
                        }
                    }
                    if (!temporary.renameTo(destination)) {
                        throw java.io.IOException("Cannot finalize imported media")
                    }
                    tempFile = null
                    destination.setReadable(true, false)
                    if (!isAudio) {
                        configManager.setString(ConfigManager.KEY_SELECTED_VIDEO, destination.absolutePath)
                    }
                } catch (_: Exception) {
                    tempFile?.delete()
                }
            }
            loadMedia()
        }
    }
}