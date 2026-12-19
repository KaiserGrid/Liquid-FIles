package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.widget.MediaController
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.example.data.model.FileItem
import com.example.data.text.TextDocumentHelper
import com.example.ui.components.LiquidCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.Locale
import java.util.zip.ZipInputStream

@Composable
fun UniversalFileViewerScreen(
    file: FileItem,
    onBack: () -> Unit,
    onShare: (FileItem) -> Unit,
    onOpenExternal: (FileItem) -> Unit,
    onMessage: (String) -> Unit,
    siblings: List<FileItem> = emptyList(),
    onSelectSibling: ((FileItem) -> Unit)? = null
) {
    BackHandler { onBack() }

    val currentIndex = remember(file.id, siblings) {
        siblings.indexOfFirst { it.id == file.id }
    }
    val canGoPrev = onSelectSibling != null && currentIndex > 0
    val canGoNext = onSelectSibling != null && currentIndex >= 0 && currentIndex < siblings.lastIndex
    val showSiblingBar = onSelectSibling != null && siblings.size > 1 && currentIndex >= 0 &&
        (TextDocumentHelper.isImage(file) || TextDocumentHelper.isVideo(file) || TextDocumentHelper.isAudio(file))

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Shared compact top bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .testTag("viewer_back_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = file.name,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onBackground
                )
                val positionSuffix = if (showSiblingBar) " · ${currentIndex + 1}/${siblings.size}" else ""
                Text(
                    text = "${formatSize(file.size)} · ${file.mimeType}$positionSuffix",
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f)
                )
            }
            IconButton(onClick = { onShare(file) }) {
                Icon(Icons.Default.Share, contentDescription = "Share", tint = MaterialTheme.colorScheme.primary)
            }
            IconButton(onClick = { onOpenExternal(file) }) {
                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = "Open externally", tint = MaterialTheme.colorScheme.primary)
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.08f))

        Box(modifier = Modifier.fillMaxSize()) {
            when {
                TextDocumentHelper.isImage(file) -> GalleryPagerContent(
                    initialFile = file,
                    siblings = siblings.filter { TextDocumentHelper.isImage(it) },
                    onActiveFileChanged = { active ->
                        if (active.id != file.id) onSelectSibling?.invoke(active)
                    }
                )
                TextDocumentHelper.isVideo(file) -> ExoVideoViewerContent(
                    file = file,
                    onMessage = onMessage,
                    canGoPrev = canGoPrev,
                    canGoNext = canGoNext,
                    onPrev = { if (canGoPrev) onSelectSibling?.invoke(siblings[currentIndex - 1]) },
                    onNext = { if (canGoNext) onSelectSibling?.invoke(siblings[currentIndex + 1]) }
                )
                TextDocumentHelper.isAudio(file) -> ExoAudioViewerContent(
                    file = file,
                    canGoPrev = canGoPrev,
                    canGoNext = canGoNext,
                    onPrev = { if (canGoPrev) onSelectSibling?.invoke(siblings[currentIndex - 1]) },
                    onNext = { if (canGoNext) onSelectSibling?.invoke(siblings[currentIndex + 1]) }
                )
                TextDocumentHelper.isApk(file) -> ApkViewerContent(file, onOpenExternal)
                TextDocumentHelper.isArchive(file) -> EnhancedArchiveViewerContent(file, onMessage)
                TextDocumentHelper.isOfficeOoxml(file) -> OfficeTextPreviewContent(file, onOpenExternal)
                else -> BinaryHexPreviewContent(file, onOpenExternal)
            }
        }
    }
}

private fun resolveUri(context: Context, file: FileItem): Uri? {
    if (!file.contentUri.isNullOrBlank()) return Uri.parse(file.contentUri)
    if (file.path.startsWith("content://")) return Uri.parse(file.path)
    val f = File(file.path)
    if (!f.exists() || !f.canRead()) return null
    return runCatching {
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f)
    }.getOrNull()
}

private fun openInputStream(context: Context, file: FileItem): InputStream? {
    if (!file.contentUri.isNullOrBlank()) {
        return runCatching { context.contentResolver.openInputStream(Uri.parse(file.contentUri)) }.getOrNull()
    }
    if (file.path.startsWith("content://")) {
        return runCatching { context.contentResolver.openInputStream(Uri.parse(file.path)) }.getOrNull()
    }
    val f = File(file.path)
    return if (f.exists() && f.canRead()) runCatching { f.inputStream() }.getOrNull() else null
}

@Composable
private fun ImageViewerContent(
    file: FileItem,
    canGoPrev: Boolean = false,
    canGoNext: Boolean = false,
    onPrev: () -> Unit = {},
    onNext: () -> Unit = {}
) {
    var scale by remember(file.id) { mutableFloatStateOf(1f) }
    var offset by remember(file.id) { mutableStateOf(Offset.Zero) }
    var rotation by remember(file.id) { mutableFloatStateOf(0f) }

    val model: Any = file.contentUri?.let { Uri.parse(it) }
        ?: file.path.takeIf { it.startsWith("content://") }?.let { Uri.parse(it) }
        ?: File(file.path)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(file.id) {
                detectTapGestures(
                    onDoubleTap = {
                        if (scale > 1.2f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = 2.5f
                        }
                    }
                )
            }
            .pointerInput(file.id) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val newScale = (scale * zoom).coerceIn(1f, 5f)
                    scale = newScale
                    offset = if (newScale > 1f) offset + pan else Offset.Zero
                }
            },
        contentAlignment = Alignment.Center
    ) {
        AsyncImage(
            model = model,
            contentDescription = file.name,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                    rotationZ = rotation
                }
        )

        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(16.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(Color.Black.copy(alpha = 0.68f))
                .padding(horizontal = 8.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            if (canGoPrev || canGoNext) {
                IconButton(
                    onClick = onPrev,
                    enabled = canGoPrev,
                    modifier = Modifier.testTag("viewer_image_prev")
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Previous image",
                        tint = if (canGoPrev) Color.White else Color.White.copy(alpha = 0.3f)
                    )
                }
            }
            Text(
                text = "${String.format(Locale.US, "%.1f", scale)}×",
                color = Color.White,
                fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 6.dp)
            )
            IconButton(onClick = { rotation = (rotation + 90f) % 360f }) {
                Icon(Icons.Default.RotateRight, contentDescription = "Rotate 90 degrees", tint = Color.White)
            }
            if (canGoPrev || canGoNext) {
                IconButton(
                    onClick = onNext,
                    enabled = canGoNext,
                    modifier = Modifier.testTag("viewer_image_next")
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = "Next image",
                        tint = if (canGoNext) Color.White else Color.White.copy(alpha = 0.3f)
                    )
                }
            }
        }
    }
}

@Composable
private fun VideoViewerContent(
    file: FileItem,
    onOpenExternal: (FileItem) -> Unit,
    canGoPrev: Boolean = false,
    canGoNext: Boolean = false,
    onPrev: () -> Unit = {},
    onNext: () -> Unit = {}
) {
    val context = LocalContext.current
    val uri = remember(file.id) { resolveUri(context, file) }
    var playbackError by remember(file.id) { mutableStateOf<String?>(null) }
    var isLooping by remember(file.id) { mutableStateOf(false) }
    var activeMediaPlayer by remember(file.id) { mutableStateOf<MediaPlayer?>(null) }

    LaunchedEffect(isLooping, activeMediaPlayer) {
        runCatching { activeMediaPlayer?.isLooping = isLooping }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
        contentAlignment = Alignment.Center
    ) {
        if (uri == null || playbackError != null) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(24.dp)
            ) {
                Text(
                    text = playbackError ?: "Unable to stream video directly from this location.",
                    color = Color.White,
                    fontSize = 14.sp
                )
                Button(onClick = { onOpenExternal(file) }) {
                    Text("Open with External Player")
                }
            }
        } else {
            key(file.id) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        VideoView(ctx).apply {
                            val controller = MediaController(ctx)
                            controller.setAnchorView(this)
                            setMediaController(controller)
                            setVideoURI(uri)
                            setOnPreparedListener { mp ->
                                activeMediaPlayer = mp
                                mp.isLooping = isLooping
                                start()
                            }
                            setOnErrorListener { _, what, extra ->
                                playbackError = "Codec/playback unsupported in built-in player (code $what/$extra)."
                                true
                            }
                        }
                    },
                    onRelease = { view ->
                        activeMediaPlayer = null
                        runCatching { view.stopPlayback() }
                    }
                )
            }
        }

        // Compact floating quick-preview controls at top-right of video viewport
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(12.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(Color.Black.copy(alpha = 0.62f))
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (canGoPrev || canGoNext) {
                IconButton(
                    onClick = onPrev,
                    enabled = canGoPrev,
                    modifier = Modifier.testTag("viewer_video_prev")
                ) {
                    Icon(
                        Icons.Default.SkipPrevious,
                        contentDescription = "Previous video",
                        tint = if (canGoPrev) Color.White else Color.White.copy(alpha = 0.3f)
                    )
                }
            }
            IconButton(
                onClick = { isLooping = !isLooping },
                modifier = Modifier.testTag("viewer_video_loop")
            ) {
                Icon(
                    if (isLooping) Icons.Default.RepeatOne else Icons.Default.Repeat,
                    contentDescription = if (isLooping) "Disable loop" else "Loop video",
                    tint = if (isLooping) Color(0xFF00E5FF) else Color.White
                )
            }
            if (canGoPrev || canGoNext) {
                IconButton(
                    onClick = onNext,
                    enabled = canGoNext,
                    modifier = Modifier.testTag("viewer_video_next")
                ) {
                    Icon(
                        Icons.Default.SkipNext,
                        contentDescription = "Next video",
                        tint = if (canGoNext) Color.White else Color.White.copy(alpha = 0.3f)
                    )
                }
            }
        }
    }
}

private data class AudioMeta(
    val title: String? = null,
    val artist: String? = null,
    val albumArt: Bitmap? = null
)

@Composable
private fun AudioViewerContent(
    file: FileItem,
    canGoPrev: Boolean = false,
    canGoNext: Boolean = false,
    onPrev: () -> Unit = {},
    onNext: () -> Unit = {}
) {
    val context = LocalContext.current
    val uri = remember(file.id) { resolveUri(context, file) }
    var isPlaying by remember(file.id) { mutableStateOf(false) }
    var isPrepared by remember(file.id) { mutableStateOf(false) }
    var durationMs by remember(file.id) { mutableIntStateOf(0) }
    var positionMs by remember(file.id) { mutableIntStateOf(0) }
    var errorMsg by remember(file.id) { mutableStateOf<String?>(null) }
    var playerRef by remember(file.id) { mutableStateOf<MediaPlayer?>(null) }
    var isLooping by remember(file.id) { mutableStateOf(false) }
    val speeds = remember { listOf(1f, 1.25f, 1.5f, 2f) }
    var speedIndex by remember(file.id) { mutableIntStateOf(0) }
    var audioMeta by remember(file.id) { mutableStateOf(AudioMeta()) }

    LaunchedEffect(uri) {
        if (uri == null) return@LaunchedEffect
        audioMeta = withContext(Dispatchers.IO) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                val artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                val artBytes = retriever.embeddedPicture
                val bmp = artBytes?.let { bytes ->
                    runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }.getOrNull()
                }
                AudioMeta(title = title?.takeIf { it.isNotBlank() }, artist = artist?.takeIf { it.isNotBlank() }, albumArt = bmp)
            } catch (_: Exception) {
                AudioMeta()
            } finally {
                runCatching { retriever.release() }
            }
        }
    }

    DisposableEffect(uri) {
        val mp = MediaPlayer()
        if (uri != null) {
            runCatching {
                mp.setDataSource(context, uri)
                mp.setOnPreparedListener {
                    durationMs = it.duration.coerceAtLeast(0)
                    it.isLooping = isLooping
                    isPrepared = true
                    it.start()
                    isPlaying = true
                }
                mp.setOnCompletionListener {
                    if (!it.isLooping) {
                        isPlaying = false
                        positionMs = durationMs
                    }
                }
                mp.setOnErrorListener { _, what, extra ->
                    errorMsg = "Audio playback failed (code $what/$extra)."
                    true
                }
                mp.prepareAsync()
            }.onFailure { err ->
                errorMsg = err.localizedMessage ?: "Unable to play audio file."
            }
        } else {
            errorMsg = "Audio file is not readable locally."
        }
        playerRef = mp
        onDispose {
            runCatching {
                mp.stop()
                mp.release()
            }
            playerRef = null
        }
    }

    LaunchedEffect(isLooping, playerRef) {
        runCatching { playerRef?.isLooping = isLooping }
    }

    LaunchedEffect(speedIndex, isPrepared, playerRef) {
        if (isPrepared && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val mp = playerRef ?: return@LaunchedEffect
            val targetSpeed = speeds[speedIndex]
            runCatching {
                val params = mp.playbackParams ?: PlaybackParams()
                params.speed = targetSpeed
                val wasPlaying = mp.isPlaying
                mp.playbackParams = params
                if (!wasPlaying) mp.pause()
            }
        }
    }

    LaunchedEffect(isPlaying, isPrepared) {
        while (isPlaying && isPrepared) {
            positionMs = runCatching { playerRef?.currentPosition ?: 0 }.getOrDefault(0)
            delay(300)
        }
    }

    fun formatMs(ms: Int): String {
        val sec = (ms / 1000).coerceAtLeast(0)
        return String.format(Locale.US, "%d:%02d", sec / 60, sec % 60)
    }

    Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        LiquidCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 24.dp) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (audioMeta.albumArt != null) {
                    Image(
                        bitmap = audioMeta.albumArt!!.asImageBitmap(),
                        contentDescription = "Album art",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(164.dp)
                            .clip(RoundedCornerShape(20.dp))
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(104.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.AudioFile,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(52.dp)
                        )
                    }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = audioMeta.title ?: file.name,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (!audioMeta.artist.isNullOrBlank()) {
                        Text(
                            text = audioMeta.artist!!,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                        )
                    }
                }
                if (errorMsg != null) {
                    Text(errorMsg!!, color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
                } else {
                    Slider(
                        value = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f,
                        onValueChange = { frac ->
                            val target = (frac * durationMs).toInt()
                            positionMs = target
                            runCatching { playerRef?.seekTo(target) }
                        },
                        enabled = isPrepared
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(formatMs(positionMs), fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                        Text(formatMs(durationMs), fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (canGoPrev || canGoNext) {
                            IconButton(
                                onClick = onPrev,
                                enabled = canGoPrev,
                                modifier = Modifier.testTag("viewer_audio_prev")
                            ) {
                                Icon(Icons.Default.SkipPrevious, contentDescription = "Previous track")
                            }
                        }
                        IconButton(
                            onClick = {
                                val next = (positionMs - 10_000).coerceAtLeast(0)
                                positionMs = next
                                runCatching { playerRef?.seekTo(next) }
                            },
                            enabled = isPrepared
                        ) {
                            Icon(Icons.Default.Replay10, contentDescription = "Back 10 seconds")
                        }
                        IconButton(
                            onClick = {
                                val mp = playerRef ?: return@IconButton
                                if (isPlaying) {
                                    runCatching { mp.pause() }
                                    isPlaying = false
                                } else {
                                    runCatching { mp.start() }
                                    isPlaying = true
                                }
                            },
                            enabled = isPrepared,
                            modifier = Modifier
                                .size(56.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                                .testTag("viewer_audio_play_pause")
                        ) {
                            Icon(
                                if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = if (isPlaying) "Pause" else "Play",
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                        IconButton(
                            onClick = {
                                val next = (positionMs + 10_000).coerceAtMost(durationMs)
                                positionMs = next
                                runCatching { playerRef?.seekTo(next) }
                            },
                            enabled = isPrepared
                        ) {
                            Icon(Icons.Default.Forward10, contentDescription = "Forward 10 seconds")
                        }
                        if (canGoPrev || canGoNext) {
                            IconButton(
                                onClick = onNext,
                                enabled = canGoNext,
                                modifier = Modifier.testTag("viewer_audio_next")
                            ) {
                                Icon(Icons.Default.SkipNext, contentDescription = "Next track")
                            }
                        }
                    }

                    // Speed & Loop quick controls
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AssistChip(
                            onClick = { speedIndex = (speedIndex + 1) % speeds.size },
                            enabled = isPrepared && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M,
                            label = {
                                val s = speeds[speedIndex]
                                val label = if (s == s.toInt().toFloat()) "${s.toInt()}×" else "${s}×"
                                Text("Speed $label", fontSize = 12.sp)
                            },
                            modifier = Modifier.testTag("viewer_audio_speed")
                        )
                        IconButton(
                            onClick = { isLooping = !isLooping },
                            modifier = Modifier.testTag("viewer_audio_loop")
                        ) {
                            Icon(
                                if (isLooping) Icons.Default.RepeatOne else Icons.Default.Repeat,
                                contentDescription = if (isLooping) "Disable loop" else "Loop audio",
                                tint = if (isLooping) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                            )
                        }
                    }
                }
            }
        }
    }
}

private data class ArchiveEntryRow(val name: String, val size: Long, val isDir: Boolean)

@Composable
private fun ArchiveViewerContent(file: FileItem, onMessage: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var entries by remember { mutableStateOf<List<ArchiveEntryRow>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var isExtracting by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(file) {
        isLoading = true
        val res = withContext(Dispatchers.IO) {
            runCatching {
                val list = mutableListOf<ArchiveEntryRow>()
                val ins = openInputStream(context, file) ?: error("Unable to open archive stream.")
                ZipInputStream(ins.buffered()).use { zis ->
                    var entry = zis.nextEntry
                    var count = 0
                    while (entry != null && count < 500) {
                        list.add(ArchiveEntryRow(entry.name, entry.size.coerceAtLeast(0L), entry.isDirectory))
                        zis.closeEntry()
                        count++
                        entry = zis.nextEntry
                    }
                }
                list
            }
        }
        res.onSuccess { entries = it }.onFailure { errorMsg = it.localizedMessage ?: "Unsupported or corrupt archive." }
        isLoading = false
    }

    Column(modifier = Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${entries.size} entries inside archive",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground
            )
            Button(
                enabled = !isExtracting && entries.isNotEmpty(),
                onClick = {
                    scope.launch {
                        isExtracting = true
                        val extractResult = withContext(Dispatchers.IO) {
                            runCatching {
                                val baseDir = File(
                                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                                        .takeIf { it.exists() && it.canWrite() }
                                        ?: File(context.filesDir, "received").apply { mkdirs() },
                                    file.name.substringBeforeLast('.').ifBlank { "extracted" }
                                ).apply { mkdirs() }
                                val baseCanonical = baseDir.canonicalPath + File.separator
                                val ins = openInputStream(context, file) ?: error("Cannot read archive")
                                var extractedCount = 0
                                ZipInputStream(ins.buffered()).use { zis ->
                                    var entry = zis.nextEntry
                                    while (entry != null) {
                                        val outFile = File(baseDir, entry.name)
                                        // Strict path traversal guard (Zip Slip protection)
                                        if (!outFile.canonicalPath.startsWith(baseCanonical)) {
                                            zis.closeEntry()
                                            entry = zis.nextEntry
                                            continue
                                        }
                                        if (entry.isDirectory) {
                                            outFile.mkdirs()
                                        } else {
                                            outFile.parentFile?.mkdirs()
                                            FileOutputStream(outFile).use { fos -> zis.copyTo(fos) }
                                            extractedCount++
                                        }
                                        zis.closeEntry()
                                        entry = zis.nextEntry
                                    }
                                }
                                "Extracted $extractedCount files to ${baseDir.name}"
                            }
                        }
                        isExtracting = false
                        extractResult.onSuccess { onMessage(it) }
                            .onFailure { onMessage("Extract failed: ${it.localizedMessage ?: "Error"}") }
                    }
                }
            ) {
                Icon(Icons.Default.Unarchive, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(if (isExtracting) "Extracting..." else "Extract All", fontSize = 12.sp)
            }
        }

        when {
            isLoading -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            errorMsg != null -> Text(errorMsg!!, color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
            else -> LazyColumn(
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                items(entries) { entry ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            if (entry.isDir) Icons.Default.Folder else Icons.Default.InsertDriveFile,
                            contentDescription = null,
                            tint = if (entry.isDir) Color(0xFFFFC107) else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            entry.name,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (!entry.isDir && entry.size > 0L) {
                            Text(formatSize(entry.size), fontSize = 11.sp, color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f))
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.05f))
                }
            }
        }
    }
}

private data class ApkInfo(
    val appLabel: String,
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val minSdk: Int,
    val targetSdk: Int,
    val permissions: List<String>
)

@Composable
private fun ApkViewerContent(file: FileItem, onOpenExternal: (FileItem) -> Unit) {
    val context = LocalContext.current
    var info by remember { mutableStateOf<ApkInfo?>(null) }

    LaunchedEffect(file) {
        info = withContext(Dispatchers.IO) {
            val disk = File(file.path)
            if (!disk.exists()) return@withContext null
            runCatching {
                val pm = context.packageManager
                @Suppress("DEPRECATION")
                val pkgInfo = pm.getPackageArchiveInfo(disk.absolutePath, PackageManager.GET_PERMISSIONS) ?: return@runCatching null
                val appInfo = pkgInfo.applicationInfo
                appInfo?.sourceDir = disk.absolutePath
                appInfo?.publicSourceDir = disk.absolutePath
                val label = appInfo?.let { pm.getApplicationLabel(it).toString() } ?: file.name
                val vCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) pkgInfo.longVersionCode else @Suppress("DEPRECATION") pkgInfo.versionCode.toLong()
                ApkInfo(
                    appLabel = label,
                    packageName = pkgInfo.packageName,
                    versionName = pkgInfo.versionName ?: "—",
                    versionCode = vCode,
                    minSdk = appInfo?.minSdkVersion ?: 0,
                    targetSdk = appInfo?.targetSdkVersion ?: 0,
                    permissions = pkgInfo.requestedPermissions?.toList().orEmpty()
                )
            }.getOrNull()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        LiquidCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Default.Android, contentDescription = null, tint = Color(0xFF4CAF50), modifier = Modifier.size(40.dp))
                    Column {
                        Text(info?.appLabel ?: file.name, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                        Text(info?.packageName ?: "Android Package Archive", fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                    }
                }
                if (info != null) {
                    HorizontalDivider()
                    Text("Version: ${info!!.versionName} (code ${info!!.versionCode})", fontSize = 13.sp)
                    Text("SDK: min ${info!!.minSdk} / target ${info!!.targetSdk}", fontSize = 13.sp)
                    Text("Permissions requested: ${info!!.permissions.size}", fontSize = 13.sp)
                }
                Spacer(modifier = Modifier.height(4.dp))
                Button(onClick = { onOpenExternal(file) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Open with System Installer")
                }
            }
        }
        if (!info?.permissions.isNullOrEmpty()) {
            Text("Requested Permissions", fontWeight = FontWeight.Bold, fontSize = 14.sp)
            info!!.permissions.forEach { perm ->
                Text(
                    text = "• ${perm.removePrefix("android.permission.")}",
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.78f)
                )
            }
        }
    }
}

@Composable
private fun OfficeTextPreviewContent(file: FileItem, onOpenExternal: (FileItem) -> Unit) {
    val context = LocalContext.current
    var extracted by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(true) }

    LaunchedEffect(file) {
        extracted = withContext(Dispatchers.IO) {
            runCatching {
                val ins = openInputStream(context, file) ?: return@runCatching null
                val sb = StringBuilder()
                ZipInputStream(ins.buffered()).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null && sb.length < 100_000) {
                        val n = entry.name.lowercase(Locale.US)
                        if (n == "word/document.xml" || n == "xl/sharedstrings.xml" || (n.startsWith("ppt/slides/slide") && n.endsWith(".xml"))) {
                            val xml = zis.bufferedReader(Charsets.UTF_8).readText()
                            val clean = xml
                                .replace(Regex("</(w:p|a:p|si)>"), "\n")
                                .replace(Regex("<[^>]+>"), " ")
                                .replace("&amp;", "&")
                                .replace("&lt;", "<")
                                .replace("&gt;", ">")
                                .replace("&quot;", "\"")
                                .replace(Regex("[ \\t]+"), " ")
                                .replace(Regex("\\n{3,}"), "\n\n")
                                .trim()
                            if (clean.isNotEmpty()) {
                                if (sb.isNotEmpty()) sb.append("\n\n---\n\n")
                                sb.append(clean)
                            }
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
                sb.toString().ifBlank { null }
            }.getOrNull()
        }
        isLoading = false
    }

    Column(modifier = Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (isLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else if (extracted != null) {
            Text(
                text = "Extracted Document Text Preview",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
            Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                Text(
                    text = extracted!!,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
            OutlinedButton(onClick = { onOpenExternal(file) }, modifier = Modifier.fillMaxWidth()) {
                Text("Open Full Formatting Externally")
            }
        } else {
            BinaryHexPreviewContent(file, onOpenExternal)
        }
    }
}

@Composable
private fun BinaryHexPreviewContent(file: FileItem, onOpenExternal: (FileItem) -> Unit) {
    val context = LocalContext.current
    var hexDump by remember { mutableStateOf("Reading bytes...") }

    LaunchedEffect(file) {
        hexDump = withContext(Dispatchers.IO) {
            runCatching {
                val ins = openInputStream(context, file) ?: return@runCatching "Unable to read binary stream."
                val buf = ByteArray(1024)
                val read = ins.use { it.read(buf) }
                if (read <= 0) return@runCatching "(Empty file)"
                buildString {
                    var i = 0
                    while (i < read) {
                        append(String.format(Locale.US, "%04X  ", i))
                        val end = (i + 8).coerceAtMost(read)
                        for (j in i until i + 8) {
                            if (j < end) append(String.format(Locale.US, "%02X ", buf[j])) else append("   ")
                        }
                        append(" ")
                        for (j in i until end) {
                            val c = buf[j].toInt() and 0xFF
                            append(if (c in 32..126) c.toChar() else '.')
                        }
                        append('\n')
                        i += 8
                    }
                }
            }.getOrElse { "Preview unavailable: ${it.localizedMessage ?: "Error"}" }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        LiquidCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("File Inspector & Hex Preview", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text(
                    "First 1 KB hex & ASCII preview. Use the button below to launch in a specialized app if needed.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                )
                Button(onClick = { onOpenExternal(file) }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Open with External App")
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .padding(12.dp)
        ) {
            Text(
                text = hexDump,
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                lineHeight = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
