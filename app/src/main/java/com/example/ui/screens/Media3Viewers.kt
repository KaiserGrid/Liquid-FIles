package com.example.ui.screens

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.media.AudioManager
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.util.Rational
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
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
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.example.data.model.FileItem
import com.example.ui.components.LiquidCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

private fun resolveMediaUri(context: Context, file: FileItem): Uri? {
    if (!file.contentUri.isNullOrBlank()) return Uri.parse(file.contentUri)
    if (file.path.startsWith("content://")) return Uri.parse(file.path)
    val f = File(file.path)
    if (!f.exists() || !f.canRead()) return null
    return runCatching {
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f)
    }.getOrNull()
}

/**
 * Swipeable HorizontalPager gallery with filmstrip thumbnail strip and EXIF overlay toggle.
 */
@Composable
fun GalleryPagerContent(
    initialFile: FileItem,
    siblings: List<FileItem>,
    onActiveFileChanged: (FileItem) -> Unit
) {
    val images = remember(siblings, initialFile) {
        if (siblings.isNotEmpty()) siblings else listOf(initialFile)
    }
    val initialIdx = remember(initialFile.id, images) {
        images.indexOfFirst { it.id == initialFile.id }.coerceAtLeast(0)
    }
    val pagerState = rememberPagerState(initialPage = initialIdx, pageCount = { images.size })
    val scope = rememberCoroutineScope()
    var showExifOverlay by remember { mutableStateOf(false) }
    var rotation by remember(pagerState.currentPage) { mutableFloatStateOf(0f) }
    var scale by remember(pagerState.currentPage) { mutableFloatStateOf(1f) }
    var offset by remember(pagerState.currentPage) { mutableStateOf(Offset.Zero) }

    val currentItem = images.getOrElse(pagerState.currentPage) { initialFile }
    LaunchedEffect(pagerState.currentPage) {
        onActiveFileChanged(currentItem)
    }

    var exifSummary by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    LaunchedEffect(currentItem.id, showExifOverlay) {
        if (!showExifOverlay) return@LaunchedEffect
        exifSummary = withContext(Dispatchers.IO) {
            runCatching {
                val f = File(currentItem.path)
                if (!f.exists()) return@runCatching listOf("Size" to formatSize(currentItem.size))
                val exif = ExifInterface(f.absolutePath)
                buildList {
                    add("File" to currentItem.name)
                    add("Size" to formatSize(currentItem.size))
                    val w = exif.getAttribute(ExifInterface.TAG_IMAGE_WIDTH)
                    val h = exif.getAttribute(ExifInterface.TAG_IMAGE_LENGTH)
                    if (!w.isNullOrBlank() && !h.isNullOrBlank()) add("Resolution" to "${w}×${h}")
                    exif.getAttribute(ExifInterface.TAG_MODEL)?.takeIf { it.isNotBlank() }?.let { add("Camera" to it) }
                    exif.getAttribute(ExifInterface.TAG_DATETIME)?.takeIf { it.isNotBlank() }?.let { add("Date" to it) }
                    exif.getAttribute(ExifInterface.TAG_F_NUMBER)?.takeIf { it.isNotBlank() }?.let { add("Aperture" to "f/$it") }
                    exif.getAttribute(ExifInterface.TAG_ISO_SPEED_RATINGS)?.takeIf { it.isNotBlank() }?.let { add("ISO" to it) }
                }
            }.getOrDefault(listOf("Size" to formatSize(currentItem.size)))
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = scale <= 1.05f,
            modifier = Modifier.fillMaxSize().testTag("gallery_horizontal_pager")
        ) { page ->
            val item = images[page]
            val model: Any = item.contentUri?.let { Uri.parse(it) }
                ?: item.path.takeIf { it.startsWith("content://") }?.let { Uri.parse(it) }
                ?: File(item.path)

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(item.id) {
                        detectTapGestures(onDoubleTap = {
                            if (scale > 1.2f) {
                                scale = 1f; offset = Offset.Zero
                            } else {
                                scale = 2.5f
                            }
                        })
                    }
                    .pointerInput(item.id) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val next = (scale * zoom).coerceIn(1f, 5f)
                            scale = next
                            offset = if (next > 1f) offset + pan else Offset.Zero
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                AsyncImage(
                    model = model,
                    contentDescription = item.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            if (page == pagerState.currentPage) {
                                scaleX = scale
                                scaleY = scale
                                translationX = offset.x
                                translationY = offset.y
                                rotationZ = rotation
                            }
                        }
                )
            }
        }

        // EXIF Overlay Card
        AnimatedVisibility(
            visible = showExifOverlay,
            modifier = Modifier.align(Alignment.TopStart).padding(12.dp)
        ) {
            Column(
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.Black.copy(alpha = 0.72f))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                exifSummary.forEach { (k, v) ->
                    Text(
                        text = "$k: $v",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        }

        // Bottom Toolbar + Filmstrip Thumbnails
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.65f))
                .padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "${pagerState.currentPage + 1} / ${images.size}  •  ${String.format(Locale.US, "%.1f×", scale)}",
                    color = Color.White,
                    fontSize = 12.sp
                )
                IconButton(onClick = { rotation = (rotation + 90f) % 360f }) {
                    Icon(Icons.Default.RotateRight, contentDescription = "Rotate", tint = Color.White)
                }
                IconButton(
                    onClick = { showExifOverlay = !showExifOverlay },
                    modifier = Modifier.testTag("gallery_exif_toggle")
                ) {
                    Icon(
                        Icons.Default.Info,
                        contentDescription = "Toggle EXIF overlay",
                        tint = if (showExifOverlay) Color(0xFF00E5FF) else Color.White
                    )
                }
            }

            if (images.size > 1) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    itemsIndexed(images, key = { _, it -> it.id }) { idx, thumb ->
                        val selected = idx == pagerState.currentPage
                        val thumbModel: Any = thumb.contentUri?.let { Uri.parse(it) }
                            ?: thumb.path.takeIf { it.startsWith("content://") }?.let { Uri.parse(it) }
                            ?: File(thumb.path)
                        AsyncImage(
                            model = thumbModel,
                            contentDescription = thumb.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(if (selected) 52.dp else 44.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .border(
                                    width = if (selected) 2.dp else 0.dp,
                                    color = if (selected) Color(0xFF00E5FF) else Color.Transparent,
                                    shape = RoundedCornerShape(8.dp)
                                )
                                .clickable {
                                    scope.launch { pagerState.animateScrollToPage(idx) }
                                }
                        )
                    }
                }
            }
        }
    }
}

/**
 * Media3 ExoPlayer video viewer with MKV/HDR/Opus codec support, .srt/.vtt subtitles,
 * left/right vertical swipe gestures for brightness & volume, and Picture-in-Picture (PiP).
 */
@OptIn(UnstableApi::class)
@Composable
fun ExoVideoViewerContent(
    file: FileItem,
    onMessage: (String) -> Unit,
    canGoPrev: Boolean = false,
    canGoNext: Boolean = false,
    onPrev: () -> Unit = {},
    onNext: () -> Unit = {}
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val uri = remember(file.id) { resolveMediaUri(context, file) }

    var subtitleUri by remember(file.id) {
        mutableStateOf<Uri?>(findMatchingSubtitle(file))
    }
    var gestureHudText by remember { mutableStateOf<String?>(null) }
    var isBrightnessHud by remember { mutableStateOf(true) }

    val subtitlePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { picked ->
        if (picked != null) {
            subtitleUri = picked
            onMessage("Subtitle track loaded")
        }
    }

    val player = remember(file.id, subtitleUri) {
        ExoPlayer.Builder(context).build().apply {
            if (uri != null) {
                val builder = MediaItem.Builder().setUri(uri)
                subtitleUri?.let { sub ->
                    val mime = if (sub.toString().endsWith(".vtt", true)) MimeTypes.TEXT_VTT else MimeTypes.APPLICATION_SUBRIP
                    val subCfg = MediaItem.SubtitleConfiguration.Builder(sub)
                        .setMimeType(mime)
                        .setLanguage("en")
                        .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                        .build()
                    builder.setSubtitleConfigurations(listOf(subCfg))
                }
                setMediaItem(builder.build())
                prepare()
                playWhenReady = true
            }
        }
    }

    DisposableEffect(player) {
        onDispose { player.release() }
    }

    LaunchedEffect(gestureHudText) {
        if (gestureHudText != null) {
            delay(1000)
            gestureHudText = null
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {
                detectVerticalDragGestures { change, dragAmount ->
                    val delta = -dragAmount / size.height.coerceAtLeast(1)
                    if (change.position.x < size.width / 2f) {
                        // Left side: Brightness
                        activity?.window?.let { win ->
                            val attrs = win.attributes
                            val current = if (attrs.screenBrightness < 0f) 0.5f else attrs.screenBrightness
                            val next = (current + delta * 1.4f).coerceIn(0.05f, 1f)
                            attrs.screenBrightness = next
                            win.attributes = attrs
                            isBrightnessHud = true
                            gestureHudText = "${(next * 100).toInt()}%"
                        }
                    } else {
                        // Right side: Volume
                        val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                        val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                        val step = if (delta > 0.02f) 1 else if (delta < -0.02f) -1 else 0
                        if (step != 0) {
                            val next = (curVol + step).coerceIn(0, maxVol)
                            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, next, 0)
                            isBrightnessHud = false
                            gestureHudText = "${(next * 100) / maxVol}%"
                        }
                    }
                }
            }
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                PlayerView(ctx).apply {
                    this.player = player
                    useController = true
                    setShowSubtitleButton(true)
                }
            },
            update = { view -> view.player = player }
        )

        // Floating controls (Prev/Next, Subtitles, PiP)
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(12.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(Color.Black.copy(alpha = 0.6f))
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (canGoPrev) {
                IconButton(onClick = onPrev) {
                    Icon(Icons.Default.SkipPrevious, contentDescription = "Previous", tint = Color.White)
                }
            }
            IconButton(
                onClick = { subtitlePicker.launch(arrayOf("*/*")) },
                modifier = Modifier.testTag("video_subtitle_picker")
            ) {
                Icon(
                    Icons.Default.ClosedCaption,
                    contentDescription = "Load subtitles (.srt/.vtt)",
                    tint = if (subtitleUri != null) Color(0xFF00E5FF) else Color.White
                )
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && activity != null) {
                IconButton(
                    onClick = {
                        runCatching {
                            val params = PictureInPictureParams.Builder()
                                .setAspectRatio(Rational(16, 9))
                                .build()
                            activity.enterPictureInPictureMode(params)
                        }.onFailure { onMessage("PiP not available on this device.") }
                    },
                    modifier = Modifier.testTag("video_pip_button")
                ) {
                    Icon(Icons.Default.PictureInPictureAlt, contentDescription = "Picture in Picture", tint = Color.White)
                }
            }
            if (canGoNext) {
                IconButton(onClick = onNext) {
                    Icon(Icons.Default.SkipNext, contentDescription = "Next", tint = Color.White)
                }
            }
        }

        // Brightness / Volume gesture HUD
        AnimatedVisibility(visible = gestureHudText != null, modifier = Modifier.align(Alignment.Center)) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.Black.copy(alpha = 0.78f))
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    if (isBrightnessHud) Icons.Default.Brightness6 else Icons.Default.VolumeUp,
                    contentDescription = null,
                    tint = Color.White
                )
                Text(gestureHudText.orEmpty(), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
        }
    }
}

private fun findMatchingSubtitle(file: FileItem): Uri? {
    val videoFile = File(file.path)
    val parent = videoFile.parentFile ?: return null
    val base = videoFile.nameWithoutExtension
    return listOf("srt", "vtt")
        .map { File(parent, "$base.$it") }
        .firstOrNull { it.exists() && it.canRead() }
        ?.let { Uri.fromFile(it) }
}

/**
 * Media3 ExoPlayer audio player supporting FLAC, Opus, OGG, M4A, MP3, WAV, speed control, and scrubbing.
 */
@Composable
fun ExoAudioViewerContent(
    file: FileItem,
    canGoPrev: Boolean = false,
    canGoNext: Boolean = false,
    onPrev: () -> Unit = {},
    onNext: () -> Unit = {}
) {
    val context = LocalContext.current
    val uri = remember(file.id) { resolveMediaUri(context, file) }
    var isPlaying by remember { mutableStateOf(false) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    val speeds = listOf(1f, 1.25f, 1.5f, 2f)
    var speedIdx by remember { mutableStateOf(0) }

    val player = remember(file.id) {
        ExoPlayer.Builder(context).build().apply {
            if (uri != null) {
                setMediaItem(MediaItem.fromUri(uri))
                prepare()
                playWhenReady = true
            }
        }
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) { isPlaying = playing }
            override fun onPlaybackStateChanged(state: Int) {
                durationMs = player.duration.coerceAtLeast(0L)
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }

    LaunchedEffect(isPlaying) {
        while (isPlaying) {
            positionMs = player.currentPosition.coerceAtLeast(0L)
            durationMs = player.duration.coerceAtLeast(0L)
            delay(300)
        }
    }

    fun fmt(ms: Long): String {
        val sec = (ms / 1000L).coerceAtLeast(0L)
        return String.format(Locale.US, "%d:%02d", sec / 60L, sec % 60L)
    }

    Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        LiquidCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 24.dp) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(104.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.AudioFile, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(52.dp))
                }
                Text(file.name, fontWeight = FontWeight.Bold, fontSize = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("Media3 ExoPlayer • Hi-Res (FLAC/Opus/MP3)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Slider(
                    value = if (durationMs > 0L) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f,
                    onValueChange = { f ->
                        val target = (f * durationMs).toLong()
                        positionMs = target
                        player.seekTo(target)
                    }
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(fmt(positionMs), fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                    Text(fmt(durationMs), fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (canGoPrev) IconButton(onClick = onPrev) { Icon(Icons.Default.SkipPrevious, contentDescription = "Previous") }
                    IconButton(onClick = { player.seekTo((player.currentPosition - 10_000L).coerceAtLeast(0L)) }) {
                        Icon(Icons.Default.Replay10, contentDescription = "Back 10s")
                    }
                    IconButton(
                        onClick = { if (player.isPlaying) player.pause() else player.play() },
                        modifier = Modifier.size(56.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary)
                    ) {
                        Icon(
                            if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            tint = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                    IconButton(onClick = { player.seekTo((player.currentPosition + 10_000L).coerceAtMost(durationMs)) }) {
                        Icon(Icons.Default.Forward10, contentDescription = "Forward 10s")
                    }
                    if (canGoNext) IconButton(onClick = onNext) { Icon(Icons.Default.SkipNext, contentDescription = "Next") }
                }
                Spacer(Modifier.height(2.dp))
                AssistChip(
                    onClick = {
                        speedIdx = (speedIdx + 1) % speeds.size
                        player.setPlaybackSpeed(speeds[speedIdx])
                    },
                    label = { Text("Speed ${speeds[speedIdx]}×") }
                )
            }
        }
    }
}
