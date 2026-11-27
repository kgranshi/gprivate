package com.example.ui.games.ludo

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

class LudoSoundEngine {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @Volatile
    var muted: Boolean = false

    fun playDiceRoll() {
        if (muted) return
        scope.launch {
            val clacks = listOf(420.0, 560.0, 390.0, 620.0)
            clacks.forEachIndexed { idx, freq ->
                playToneBurst(freqHz = freq, durationMs = 34, gain = 0.22f, decayRate = 18.0)
                if (idx < clacks.lastIndex) delay(48)
            }
        }
    }

    fun playHop(stepIdx: Int) {
        if (muted) return
        scope.launch {
            val base = 520.0 + (stepIdx % 6) * 42.0
            playToneBurst(freqHz = base, durationMs = 45, gain = 0.20f, decayRate = 15.0)
        }
    }

    fun playCapture() {
        if (muted) return
        scope.launch {
            playToneBurst(freqHz = 210.0, durationMs = 110, gain = 0.34f, decayRate = 9.0)
            delay(65)
            playToneBurst(freqHz = 155.0, durationMs = 150, gain = 0.30f, decayRate = 7.0)
        }
    }

    fun playHomeChime() {
        if (muted) return
        scope.launch {
            val notes = listOf(523.25, 659.25, 783.99, 1046.5)
            notes.forEachIndexed { idx, f ->
                playToneBurst(freqHz = f, durationMs = 95, gain = 0.22f, decayRate = 10.0)
                if (idx < notes.lastIndex) delay(70)
            }
        }
    }

    fun playVictory() {
        if (muted) return
        scope.launch {
            val fanfare = listOf(523.25, 659.25, 783.99, 1046.5, 1318.5)
            fanfare.forEachIndexed { idx, f ->
                playToneBurst(
                    freqHz = f,
                    durationMs = if (idx == fanfare.lastIndex) 260 else 110,
                    gain = 0.26f,
                    decayRate = if (idx == fanfare.lastIndex) 5.0 else 9.0,
                )
                if (idx < fanfare.lastIndex) delay(90)
            }
        }
    }

    private fun playToneBurst(
        freqHz: Double,
        durationMs: Int,
        gain: Float,
        decayRate: Double,
    ) {
        runCatching {
            val sampleRate = 22050
            val count = (sampleRate * durationMs) / 1000
            if (count <= 0) return
            val pcm = ShortArray(count)
            for (i in 0 until count) {
                val t = i.toDouble() / sampleRate
                val env = (1.0 - exp(-t * 140.0)) * exp(-t * decayRate)
                val wave = 0.72 * sin(2.0 * PI * freqHz * t) +
                    0.28 * sin(2.0 * PI * (freqHz * 2.0) * t)
                val sample = (wave * env * gain * Short.MAX_VALUE).toInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                pcm[i] = sample.toShort()
            }
            val minBuf = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            ).coerceAtLeast(pcm.size * 2)

            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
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
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()

            try {
                track.write(pcm, 0, pcm.size)
                track.play()
                Thread.sleep(durationMs.toLong() + 25L)
            } finally {
                runCatching { track.stop() }
                runCatching { track.release() }
            }
        }
    }

    fun release() {
        scope.cancel()
    }
}
