@file:OptIn(ExperimentalMaterial3Api::class)
package com.yaahua.vcam.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.decode.VideoFrameDecoder
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.request.videoFrameMillis
import com.yaahua.vcam.R
import com.yaahua.vcam.ui.theme.AppleIconBadge
import com.yaahua.vcam.ui.theme.LiquidSegmentedControl
import com.yaahua.vcam.ui.theme.LocalAppleColors
import com.yaahua.vcam.ui.theme.liquidGlassSurface
import java.io.File
import java.util.Locale

@Composable
fun ManageScreen(viewModel: MediaViewModel) {
    var selectedTab by remember { mutableStateOf(0) }
    var showFabMenu by remember { mutableStateOf(false) }
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val apple = LocalAppleColors.current

    val videoImageLoader = remember(context) {
        ImageLoader.Builder(context)
            .components { add(VideoFrameDecoder.Factory()) }
            .build()
    }

    val videoImportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(50)
    ) { uris ->
        if (uris.isNotEmpty()) viewModel.importFiles(uris, false)
    }

    val audioLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) viewModel.importFiles(uris, true)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            LiquidSegmentedControl(
                options = listOf(
                    stringResource(R.string.tab_video_manage) to Icons.Rounded.VideoLibrary,
                    stringResource(R.string.tab_audio_manage) to Icons.Rounded.MusicNote
                ),
                selectedIndex = selectedTab,
                onSelect = { selectedTab = it },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
            )

            // Stats capsule
            val stats = when (selectedTab) {
                0 -> String.format(
                    Locale.getDefault(),
                    "%d %s  •  %.1f MB",
                    uiState.videos.size,
                    stringResource(R.string.tab_video_manage),
                    uiState.totalVideoSizeMb
                )
                else -> String.format(
                    Locale.getDefault(),
                    "%d %s",
                    uiState.audios.size,
                    stringResource(R.string.tab_audio_manage)
                )
            }
            Text(
                text = stats,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                color = apple.secondaryLabel,
                textAlign = TextAlign.Center
            )

            if (uiState.isLoading) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = apple.blue, strokeWidth = 2.5.dp)
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 92.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (selectedTab == 0) {
                        items(uiState.videos, key = { it.file.absolutePath }) { video ->
                            MediaCard(
                                name = video.name,
                                sizeMb = video.size / 1048576.0,
                                durationMs = video.durationMs,
                                videoPath = video.file.absolutePath,
                                imageLoader = videoImageLoader,
                                decodeStatus = uiState.audioDecodeStatuses[video.name] ?: "NOT_DECODED",
                                isSelected = video.name == uiState.selectedVideoName,
                                isAudio = false,
                                onSelect = { viewModel.selectVideo(video.name) },
                                onDelete = { viewModel.deleteFile(video.file) }
                            )
                        }
                        if (uiState.videos.isEmpty()) {
                            item {
                                EmptyMediaState(text = stringResource(R.string.status_no_video))
                            }
                        }
                    } else {
                        items(uiState.audios, key = { it.file.absolutePath }) { audio ->
                            MediaCard(
                                name = audio.name,
                                sizeMb = audio.size / 1048576.0,
                                durationMs = audio.durationMs,
                                isSelected = audio.name == uiState.selectedAudioName,
                                isAudio = true,
                                onSelect = { viewModel.selectAudio(audio.name) },
                                onDelete = { viewModel.deleteFile(audio.file) }
                            )
                        }
                        if (uiState.audios.isEmpty()) {
                            item {
                                EmptyMediaState(text = stringResource(R.string.status_no_audio))
                            }
                        }
                    }
                }
            }
        }

        // Floating Liquid Glass Add Button + Menu
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 20.dp, bottom = 14.dp)
        ) {
            DropdownMenu(
                expanded = showFabMenu,
                onDismissRequest = { showFabMenu = false },
                modifier = Modifier.background(if (apple.isDark) Color(0xF02C2C2E) else Color(0xF5FFFFFF))
            ) {
                if (selectedTab == 0) {
                    DropdownMenuItem(
                        text = { Text(text = stringResource(R.string.import_to_camera_dir), color = apple.label) },
                        onClick = {
                            showFabMenu = false
                            videoImportLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                            )
                        },
                        leadingIcon = { Icon(Icons.Rounded.Add, null, tint = apple.blue) }
                    )
                } else {
                    DropdownMenuItem(
                        text = { Text(text = stringResource(R.string.import_to_camera_dir), color = apple.label) },
                        onClick = {
                            showFabMenu = false
                            audioLauncher.launch(arrayOf("audio/*"))
                        },
                        leadingIcon = { Icon(Icons.Rounded.Add, null, tint = apple.blue) }
                    )
                }
            }

            Box(
                modifier = Modifier
                    .size(56.dp)
                    .liquidGlassSurface(
                        shape = CircleShape,
                        tintColor = apple.blue.copy(alpha = 0.88f),
                        elevation = 14.dp
                    )
                    .clickable { showFabMenu = true },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = stringResource(R.string.desc_add_media),
                    tint = Color.White,
                    modifier = Modifier.size(28.dp)
                )
            }
        }
    }
}

@Composable
private fun EmptyMediaState(text: String) {
    val apple = LocalAppleColors.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlassSurface(shape = RoundedCornerShape(22.dp), subtle = true, elevation = 4.dp)
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = apple.secondaryLabel,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun MediaCard(
    name: String,
    sizeMb: Double,
    durationMs: Long,
    isSelected: Boolean,
    isAudio: Boolean,
    onSelect: () -> Unit,
    onDelete: () -> Unit,
    videoPath: String? = null,
    imageLoader: ImageLoader? = null,
    decodeStatus: String = "NOT_DECODED"
) {
    val context = LocalContext.current
    val apple = LocalAppleColors.current
    val shape = RoundedCornerShape(20.dp)
    val selectedTint = if (isSelected) {
        apple.blue.copy(alpha = if (apple.isDark) 0.24f else 0.12f)
    } else {
        null
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlassSurface(
                shape = shape,
                tintColor = selectedTint,
                elevation = if (isSelected) 10.dp else 5.dp
            )
            .then(
                if (isSelected) Modifier.border(1.2.dp, apple.blue.copy(alpha = 0.65f), shape)
                else Modifier
            )
            .clickable(onClick = onSelect)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (isAudio) {
            AppleIconBadge(
                icon = Icons.Rounded.MusicNote,
                containerColor = if (isSelected) apple.blue else apple.pink,
                size = 54.dp,
                iconSize = 26.dp,
                modifier = Modifier.clip(RoundedCornerShape(14.dp))
            )
        } else {
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (apple.isDark) Color(0xFF2C2C2E) else Color(0xFFE5E5EA)),
                contentAlignment = Alignment.Center
            ) {
                if (videoPath != null) {
                    val request = remember(videoPath) {
                        ImageRequest.Builder(context)
                            .data(File(videoPath))
                            .videoFrameMillis(1000)
                            .memoryCachePolicy(CachePolicy.ENABLED)
                            .diskCachePolicy(CachePolicy.ENABLED)
                            .crossfade(true)
                            .size(112)
                            .build()
                    }
                    AsyncImage(
                        model = request,
                        imageLoader = imageLoader ?: ImageLoader.Builder(context)
                            .components { add(VideoFrameDecoder.Factory()) }
                            .build(),
                        contentDescription = name,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.VideoLibrary,
                        contentDescription = null,
                        tint = if (isSelected) apple.blue else apple.secondaryLabel,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
        }

        Spacer(Modifier.width(12.dp))

        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 15.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                    ),
                    color = apple.label,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (!isAudio) {
                    val statusColor = when (decodeStatus) {
                        "READY" -> apple.green
                        "DECODING" -> apple.orange
                        "FAILED" -> apple.red
                        else -> apple.red
                    }
                    Box(
                        Modifier
                            .padding(start = 8.dp)
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(statusColor)
                    )
                }
            }
            Spacer(Modifier.height(3.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = String.format(Locale.getDefault(), "%.1f MB", sizeMb),
                    style = MaterialTheme.typography.bodySmall,
                    color = apple.secondaryLabel
                )
                if (durationMs > 0) {
                    val s = durationMs / 1000
                    val m = s / 60
                    Text(
                        text = " • ${m}:${String.format(Locale.getDefault(), "%02d", s % 60)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = apple.secondaryLabel
                    )
                }
            }
        }

        if (isSelected) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = apple.blue,
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.width(6.dp))
        }

        IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) {
            Icon(
                imageVector = Icons.Rounded.DeleteOutline,
                contentDescription = null,
                tint = apple.red,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
