package com.example.media

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream

object ChatMediaLimits {
    const val MAX_DURATION_SEC = 15
    const val MAX_DURATION_MS = 15_900L // slight tolerance for video container keyframes
    const val MAX_MEDIA_BYTES = 5 * 1024 * 1024 // 5 MB
    const val CHUNK_RAW_BYTES = 420_000 // ~560 KB Base64/encrypted per Firestore chunk (< 1 MB doc limit)
    val QUICK_REACTIONS = listOf("❤️", "😂", "👍", "🔥", "😢", "🙏")
}

data class RecordedVoiceClip(
    val bytes: ByteArray,
    val durationSec: Int,
    val mimeType: String = "audio/mp4",
)

data class PreparedVideoClip(
    val bytes: ByteArray,
    val durationSec: Int,
    val mimeType: String = "video/mp4",
)

class VoiceNoteRecorder(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null
    private var startedAtMs: Long = 0L

    fun start(): Result<Unit> {
        return try {
            stopAndDiscard()
            val dir = File(context.cacheDir, "voice_rec_tmp").apply { mkdirs() }
            val file = File(dir, "voice_${System.currentTimeMillis()}.m4a")
            @Suppress("DEPRECATION")
            val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                MediaRecorder()
            }
            mr.setAudioSource(MediaRecorder.AudioSource.MIC)
            mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            mr.setAudioEncodingBitRate(32_000)
            mr.setAudioSamplingRate(22_050)
            mr.setMaxDuration(ChatMediaLimits.MAX_DURATION_SEC * 1000)
            mr.setOutputFile(file.absolutePath)
            mr.prepare()
            mr.start()
            recorder = mr
            outputFile = file
            startedAtMs = System.currentTimeMillis()
            Result.success(Unit)
        } catch (e: Exception) {
            stopAndDiscard()
            Result.failure(e)
        }
    }

    fun stopAndRead(): Result<RecordedVoiceClip> {
        val mr = recorder
        val file = outputFile
        val elapsedSec = (((System.currentTimeMillis() - startedAtMs) / 1000L).toInt())
            .coerceIn(1, ChatMediaLimits.MAX_DURATION_SEC)
        recorder = null
        outputFile = null
        return try {
            try {
                mr?.stop()
            } catch (_: Throwable) {
            }
            try {
                mr?.reset()
                mr?.release()
            } catch (_: Throwable) {
            }
            val bytes = file?.takeIf { it.exists() }?.readBytes()
                ?: return Result.failure(IllegalStateException("Recording failed."))
            file.delete()
            require(bytes.isNotEmpty()) { "Voice note was too short." }
            require(bytes.size <= ChatMediaLimits.MAX_MEDIA_BYTES) { "Voice note exceeds 5 MB limit." }
            Result.success(RecordedVoiceClip(bytes = bytes, durationSec = elapsedSec))
        } catch (e: Exception) {
            file?.delete()
            Result.failure(e)
        }
    }

    fun stopAndDiscard() {
        try {
            recorder?.stop()
        } catch (_: Throwable) {
        }
        try {
            recorder?.reset()
            recorder?.release()
        } catch (_: Throwable) {
        }
        recorder = null
        outputFile?.delete()
        outputFile = null
    }
}

object ChatMediaHelper {
    suspend fun compressPhotoBytes(
        context: Context,
        uri: Uri,
        maxBytes: Int = 220_000,
    ): ByteArray? = withContext(Dispatchers.IO) {
        try {
            val raw = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@withContext null
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(raw, 0, raw.size, opts)
            var sampleSize = 1
            while ((opts.outWidth / sampleSize) > 1200 || (opts.outHeight / sampleSize) > 1200) {
                sampleSize *= 2
            }
            val decoded = BitmapFactory.decodeByteArray(
                raw,
                0,
                raw.size,
                BitmapFactory.Options().apply { inSampleSize = sampleSize }
            ) ?: return@withContext null

            var quality = 85
            var result: ByteArray
            do {
                val out = ByteArrayOutputStream()
                decoded.compress(Bitmap.CompressFormat.JPEG, quality, out)
                result = out.toByteArray()
                quality -= 12
            } while (result.size > maxBytes && quality >= 35)
            decoded.recycle()
            result.takeIf { it.size <= maxBytes }
        } catch (_: Throwable) {
            null
        }
    }

    suspend fun compressAvatarBase64(
        context: Context,
        uri: Uri,
        maxRawBytes: Int = 20_000,
    ): Pair<String, Int>? = withContext(Dispatchers.IO) {
        try {
            val raw = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@withContext null
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(raw, 0, raw.size, opts)
            var sampleSize = 1
            while ((opts.outWidth / sampleSize) > 256 || (opts.outHeight / sampleSize) > 256) {
                sampleSize *= 2
            }
            val decoded = BitmapFactory.decodeByteArray(
                raw,
                0,
                raw.size,
                BitmapFactory.Options().apply { inSampleSize = sampleSize }
            ) ?: return@withContext null

            val maxDim = maxOf(decoded.width, decoded.height).coerceAtLeast(1)
            val targetMax = 144
            val scaled = if (maxDim > targetMax) {
                val scale = targetMax.toFloat() / maxDim.toFloat()
                Bitmap.createScaledBitmap(
                    decoded,
                    (decoded.width * scale).toInt().coerceAtLeast(1),
                    (decoded.height * scale).toInt().coerceAtLeast(1),
                    true,
                ).also {
                    if (it !== decoded) decoded.recycle()
                }
            } else {
                decoded
            }

            var quality = 82
            var result: ByteArray
            do {
                val out = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
                result = out.toByteArray()
                quality -= 10
            } while (result.size > maxRawBytes && quality >= 22)
            scaled.recycle()

            if (result.size > 28_000) return@withContext null
            val b64 = android.util.Base64.encodeToString(result, android.util.Base64.NO_WRAP)
            b64 to result.size
        } catch (_: Throwable) {
            null
        }
    }

    fun decodeAvatarBitmap(base64: String?): Bitmap? {
        val clean = base64?.trim().orEmpty()
        if (clean.isBlank()) return null
        return try {
            val bytes = android.util.Base64.decode(clean, android.util.Base64.NO_WRAP)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (_: Throwable) {
            null
        }
    }

    suspend fun prepareShortVideo(
        context: Context,
        uri: Uri,
    ): Result<PreparedVideoClip> = withContext(Dispatchers.IO) {
        try {
            val retriever = MediaMetadataRetriever()
            var durationMs = 0L
            try {
                retriever.setDataSource(context, uri)
                durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0L
            } finally {
                runCatching { retriever.release() }
            }

            if (durationMs > ChatMediaLimits.MAX_DURATION_MS) {
                return@withContext Result.failure(
                    IllegalArgumentException("Video must be ${ChatMediaLimits.MAX_DURATION_SEC} seconds or shorter (selected ${(durationMs / 1000L)}s).")
                )
            }

            val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(16_384)
                var total = 0
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    total += read
                    if (total > ChatMediaLimits.MAX_MEDIA_BYTES) {
                        return@withContext Result.failure(
                            IllegalArgumentException("Video must be 5 MB or smaller.")
                        )
                    }
                    out.write(buf, 0, read)
                }
                out.toByteArray()
            } ?: return@withContext Result.failure(IllegalStateException("Could not open selected video."))

            if (bytes.isEmpty()) {
                return@withContext Result.failure(IllegalArgumentException("Selected video is empty."))
            }

            val mime = context.contentResolver.getType(uri)?.takeIf { it.startsWith("video/") } ?: "video/mp4"
            val sec = ((durationMs / 1000L).toInt()).coerceIn(1, ChatMediaLimits.MAX_DURATION_SEC)
            Result.success(PreparedVideoClip(bytes = bytes, durationSec = sec, mimeType = mime))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun tempMediaFile(
        context: Context,
        mediaId: String,
        extension: String,
        isPrivateRoom: Boolean,
    ): File {
        val folder = if (isPrivateRoom) "private_room_media" else "normal_chat_media"
        val dir = File(context.cacheDir, folder).apply { mkdirs() }
        val safeId = mediaId.replace(Regex("[^A-Za-z0-9_-]"), "_")
        return File(dir, "$safeId.$extension")
    }

    fun clearPrivateRoomMediaCache(context: Context) {
        runCatching {
            File(context.cacheDir, "private_room_media").deleteRecursively()
        }
    }

    suspend fun saveToDeviceDownloads(
        context: Context,
        fileName: String,
        mimeType: String,
        bytes: ByteArray,
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, mimeType)
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/GPrivateChat")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: return@withContext Result.failure(IllegalStateException("Could not create download file."))
                resolver.openOutputStream(uri)?.use { it.write(bytes) }
                    ?: return@withContext Result.failure(IllegalStateException("Could not write downloaded file."))
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                Result.success("Saved to Downloads/GPrivateChat/$fileName")
            } else {
                val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
                val targetDir = File(dir, "GPrivateChat").apply { mkdirs() }
                val file = File(targetDir, fileName)
                FileOutputStream(file).use { it.write(bytes) }
                Result.success("Saved to Downloads/GPrivateChat/$fileName")
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}

@Composable
fun InlineVoiceNotePlayer(
    mediaId: String,
    durationSec: Int,
    cachedBytes: ByteArray?,
    isLoading: Boolean,
    textColor: Color,
    accentColor: Color,
    isPrivateRoom: Boolean,
    onRequestLoad: () -> Unit,
) {
    val context = LocalContext.current
    var isPlaying by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var mediaPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var pendingAutoPlay by remember { mutableStateOf(false) }

    fun releasePlayer() {
        try {
            mediaPlayer?.stop()
        } catch (_: Throwable) {
        }
        try {
            mediaPlayer?.reset()
            mediaPlayer?.release()
        } catch (_: Throwable) {
        }
        mediaPlayer = null
        isPlaying = false
    }

    DisposableEffect(mediaId) {
        onDispose { releasePlayer() }
    }

    fun startPlayback(bytes: ByteArray) {
        releasePlayer()
        try {
            val file = ChatMediaHelper.tempMediaFile(context, mediaId, "m4a", isPrivateRoom)
            if (!file.exists() || file.length() == 0L) {
                FileOutputStream(file).use { it.write(bytes) }
            }
            val mp = MediaPlayer().apply {
                setDataSource(file.absolutePath)
                prepare()
                setOnCompletionListener {
                    isPlaying = false
                    progress = 0f
                }
                start()
            }
            mediaPlayer = mp
            isPlaying = true
        } catch (_: Throwable) {
            isPlaying = false
        }
    }

    LaunchedEffect(cachedBytes, pendingAutoPlay) {
        if (cachedBytes != null && pendingAutoPlay) {
            pendingAutoPlay = false
            startPlayback(cachedBytes)
        }
    }

    LaunchedEffect(isPlaying, mediaPlayer) {
        while (isPlaying) {
            val mp = mediaPlayer
            if (mp != null) {
                val dur = mp.duration.coerceAtLeast(1)
                progress = (mp.currentPosition.toFloat() / dur.toFloat()).coerceIn(0f, 1f)
            }
            delay(150L)
        }
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
    ) {
        IconButton(
            onClick = {
                if (isPlaying) {
                    releasePlayer()
                    progress = 0f
                } else if (cachedBytes != null) {
                    startPlayback(cachedBytes)
                } else {
                    pendingAutoPlay = true
                    onRequestLoad()
                }
            },
            modifier = Modifier
                .size(40.dp)
                .background(accentColor.copy(alpha = 0.22f), CircleShape)
                .minimumInteractiveComponentSize(),
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = accentColor,
                )
            } else {
                Icon(
                    imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = if (isPlaying) "Pause voice note" else "Play voice note",
                    tint = textColor,
                )
            }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.GraphicEq,
                    contentDescription = null,
                    tint = textColor.copy(alpha = 0.8f),
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = "Voice • ${durationSec.coerceAtLeast(1)}s",
                    style = MaterialTheme.typography.labelMedium,
                    color = textColor,
                )
            }
            LinearProgressIndicator(
                progress = { progress },
                color = accentColor,
                trackColor = textColor.copy(alpha = 0.2f),
                modifier = Modifier.fillMaxWidth().height(4.dp),
            )
        }
    }
}

@Composable
fun InAppVideoPlayerDialog(
    title: String,
    mediaId: String,
    bytes: ByteArray,
    isPrivateRoom: Boolean,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val videoFile = remember(mediaId, bytes) {
        val f = ChatMediaHelper.tempMediaFile(context, mediaId, "mp4", isPrivateRoom)
        if (!f.exists() || f.length() != bytes.size.toLong()) {
            FileOutputStream(f).use { it.write(bytes) }
        }
        f
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            color = Color(0xFF0A0C12),
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White,
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = "Close video", tint = Color.White)
                    }
                }
                Spacer(Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(340.dp)
                        .background(Color.Black, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    AndroidView(
                        factory = { ctx ->
                            VideoView(ctx).apply {
                                val controller = MediaController(ctx)
                                controller.setAnchorView(this)
                                setMediaController(controller)
                                setVideoPath(videoFile.absolutePath)
                                setOnPreparedListener { mp ->
                                    mp.isLooping = false
                                    start()
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth().height(340.dp),
                    )
                }
            }
        }
    }
}
