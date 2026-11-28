package com.example.media

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaPlayer
import com.example.data.BuiltInTracks
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

class AmbientMusicEngine {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var playbackJob: Job? = null
    private var mediaPlayer: MediaPlayer? = null
    private var activeTrackId: String? = null
    private var activeMp3Url: String? = null
    private var isCurrentlyPlaying = false
    private var onTrackCompletedCallback: (() -> Unit)? = null
    @Volatile
    private var voiceVolumeScale: Float = 1.0f

    fun setVoiceDucking(voiceActive: Boolean, micUnmuted: Boolean) {
        val nextScale = when {
            !voiceActive -> 1.0f
            micUnmuted -> 0.14f
            else -> 0.55f
        }
        voiceVolumeScale = nextScale
        mediaPlayer?.let { mp ->
            runCatching { mp.setVolume(nextScale, nextScale) }
        }
    }

    fun syncPlayback(
        trackId: String,
        shouldPlay: Boolean,
        mp3Url: String? = null,
        onTrackCompleted: (() -> Unit)? = null,
    ) {
        onTrackCompletedCallback = onTrackCompleted
        val cleanUrl = mp3Url?.trim()?.takeIf { it.startsWith("https://") }
        if (shouldPlay == isCurrentlyPlaying && trackId == activeTrackId && cleanUrl == activeMp3Url) {
            mediaPlayer?.let { mp ->
                val wantLoop = onTrackCompleted == null
                if (mp.isLooping != wantLoop) {
                    runCatching { mp.isLooping = wantLoop }
                }
            }
            return
        }
        stopInternal()
        activeTrackId = trackId
        activeMp3Url = cleanUrl
        isCurrentlyPlaying = shouldPlay
        if (!shouldPlay) return

        if (cleanUrl != null) {
            startMp3Stream(trackId, cleanUrl, loopSingleTrack = onTrackCompleted == null)
        } else {
            startBuiltInSynth(trackId)
        }
    }

    private fun startMp3Stream(trackId: String, url: String, loopSingleTrack: Boolean) {
        try {
            val player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                isLooping = loopSingleTrack
                val initialScale = voiceVolumeScale
                runCatching { setVolume(initialScale, initialScale) }
                setDataSource(url)
                setOnPreparedListener { mp ->
                    if (isCurrentlyPlaying && activeTrackId == trackId) {
                        try {
                            val scaleNow = voiceVolumeScale
                            mp.setVolume(scaleNow, scaleNow)
                            mp.start()
                        } catch (_: Throwable) {
                        }
                    }
                }
                setOnCompletionListener {
                    if (isCurrentlyPlaying && activeTrackId == trackId) {
                        val callback = onTrackCompletedCallback
                        if (callback != null) {
                            scope.launch(Dispatchers.Main) {
                                callback.invoke()
                            }
                        }
                    }
                }
                setOnErrorListener { mp, _, _ ->
                    try {
                        mp.reset()
                        mp.release()
                    } catch (_: Throwable) {
                    }
                    true
                }
                prepareAsync()
            }
            mediaPlayer = player
        } catch (_: Throwable) {
            mediaPlayer = null
        }
    }

    private fun startBuiltInSynth(trackId: String) {
        val track = BuiltInTracks.findById(trackId)
        playbackJob = scope.launch {
            val sampleRate = 22050
            val bufferSamples = sampleRate / 2 // 0.5 sec chunks
            val minBuf = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(bufferSamples * 2)

            val audioTrack = try {
                AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(minBuf)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
            } catch (_: Throwable) {
                return@launch
            }

            try {
                audioTrack.play()
                val pcm = ShortArray(bufferSamples)
                var sampleIndex = 0L
                val chord = track.chordHz
                val stepSamples = sampleRate * 2 // 2 seconds per chord note
                while (isActive) {
                    for (i in 0 until bufferSamples) {
                        val globalPos = sampleIndex + i
                        val noteIdx = ((globalPos / stepSamples) % chord.size).toInt()
                        val localPos = (globalPos % stepSamples).toDouble() / sampleRate
                        val freq = chord[noteIdx]
                        val fundamental = track.baseFreqHz * 0.5
                        val env = (1.0 - exp(-localPos * 6.0)) * exp(-localPos * 0.65)
                        val wave = 0.55 * sin(2.0 * PI * freq * globalPos / sampleRate) +
                            0.25 * sin(2.0 * PI * (freq * 1.5) * globalPos / sampleRate) * 0.4 +
                            0.20 * sin(2.0 * PI * fundamental * globalPos / sampleRate)
                        val scale = voiceVolumeScale.toDouble()
                        val sample = (wave * env * 0.22 * scale * Short.MAX_VALUE).toInt()
                            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                        pcm[i] = sample.toShort()
                    }
                    audioTrack.write(pcm, 0, pcm.size)
                    sampleIndex += bufferSamples
                    delay(10)
                }
            } catch (_: Throwable) {
            } finally {
                try {
                    audioTrack.stop()
                    audioTrack.release()
                } catch (_: Throwable) {
                }
            }
        }
    }

    private fun stopInternal() {
        playbackJob?.cancel()
        playbackJob = null
        mediaPlayer?.let { mp ->
            try {
                if (mp.isPlaying) mp.stop()
            } catch (_: Throwable) {
            }
            try {
                mp.reset()
                mp.release()
            } catch (_: Throwable) {
            }
        }
        mediaPlayer = null
        isCurrentlyPlaying = false
    }

    fun release() {
        stopInternal()
        scope.cancel()
    }
}
