package com.example.media

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class CallAudioPhase {
    IDLE,
    INCOMING_RINGING,
    OUTGOING_RINGING,
    ACTIVE_CALL,
}

class CallAudioController(context: Context) {
    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var currentPhase: CallAudioPhase = CallAudioPhase.IDLE
    private var currentSpeakerOn: Boolean = false
    private var currentIsVideo: Boolean = false

    private var ringtonePlayer: MediaPlayer? = null
    private var ringtoneFallbackJob: Job? = null
    private var ringbackJob: Job? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    private var hasAudioFocus: Boolean = false

    fun updateState(
        phase: CallAudioPhase,
        speakerOn: Boolean,
        isVideo: Boolean,
    ) {
        if (phase == currentPhase && speakerOn == currentSpeakerOn && isVideo == currentIsVideo) {
            return
        }
        val prevPhase = currentPhase
        currentPhase = phase
        currentSpeakerOn = speakerOn
        currentIsVideo = isVideo

        when (phase) {
            CallAudioPhase.IDLE -> {
                stopIncomingRing()
                stopOutgoingRingback()
                if (prevPhase != CallAudioPhase.IDLE) {
                    restoreNormalAudioRoute()
                }
            }

            CallAudioPhase.INCOMING_RINGING -> {
                stopOutgoingRingback()
                if (prevPhase != CallAudioPhase.INCOMING_RINGING) {
                    startIncomingRing()
                }
            }

            CallAudioPhase.OUTGOING_RINGING -> {
                stopIncomingRing()
                applyInCallAudioRoute(wantsSpeaker = speakerOn || isVideo)
                if (prevPhase != CallAudioPhase.OUTGOING_RINGING) {
                    startOutgoingRingback()
                }
            }

            CallAudioPhase.ACTIVE_CALL -> {
                stopIncomingRing()
                stopOutgoingRingback()
                applyInCallAudioRoute(wantsSpeaker = speakerOn || isVideo)
            }
        }
    }

    private fun startIncomingRing() {
        val mode = runCatching { audioManager.ringerMode }.getOrDefault(AudioManager.RINGER_MODE_NORMAL)
        if (mode == AudioManager.RINGER_MODE_SILENT) {
            return
        }
        if (mode == AudioManager.RINGER_MODE_NORMAL) {
            val startedPlayer = runCatching {
                val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                if (uri != null) {
                    val mp = MediaPlayer().apply {
                        setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                .build()
                        )
                        setDataSource(appContext, uri)
                        isLooping = true
                        prepare()
                        start()
                    }
                    ringtonePlayer = mp
                    true
                } else {
                    false
                }
            }.getOrElse { err ->
                Log.w(TAG, "Default ringtone MediaPlayer unavailable, using fallback tone", err)
                false
            }

            if (!startedPlayer) {
                startFallbackIncomingBeepLoop()
            }
        }
        startIncomingVibration()
    }

    private fun startFallbackIncomingBeepLoop() {
        ringtoneFallbackJob?.cancel()
        ringtoneFallbackJob = scope.launch(Dispatchers.IO) {
            val tg = runCatching { ToneGenerator(AudioManager.STREAM_RING, 75) }.getOrNull() ?: return@launch
            try {
                while (isActive) {
                    runCatching { tg.startTone(ToneGenerator.TONE_SUP_RINGTONE, 950) }
                    delay(2_200L)
                }
            } finally {
                runCatching {
                    tg.stopTone()
                    tg.release()
                }
            }
        }
    }

    private fun startIncomingVibration() {
        runCatching {
            val vibrator = obtainVibrator() ?: return
            if (!vibrator.hasVibrator()) return
            val pattern = longArrayOf(0L, 550L, 850L)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createWaveform(pattern, 0))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(pattern, 0)
            }
        }
    }

    private fun stopIncomingRing() {
        ringtoneFallbackJob?.cancel()
        ringtoneFallbackJob = null
        ringtonePlayer?.let { mp ->
            runCatching {
                if (mp.isPlaying) mp.stop()
            }
            runCatching { mp.release() }
        }
        ringtonePlayer = null
        runCatching {
            obtainVibrator()?.cancel()
        }
    }

    private fun startOutgoingRingback() {
        ringbackJob?.cancel()
        ringbackJob = scope.launch(Dispatchers.IO) {
            val tg = runCatching { ToneGenerator(AudioManager.STREAM_VOICE_CALL, 58) }.getOrNull() ?: return@launch
            try {
                while (isActive) {
                    runCatching { tg.startTone(ToneGenerator.TONE_SUP_RINGTONE, 1_100) }
                    delay(3_200L)
                }
            } finally {
                runCatching {
                    tg.stopTone()
                    tg.release()
                }
            }
        }
    }

    private fun stopOutgoingRingback() {
        ringbackJob?.cancel()
        ringbackJob = null
    }

    private fun requestVoiceAudioFocus() {
        if (hasAudioFocus) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAcceptsDelayedFocusGain(false)
                .setWillPauseWhenDucked(false)
                .build()
            val res = runCatching { audioManager.requestAudioFocus(req) }.getOrDefault(AudioManager.AUDIOFOCUS_REQUEST_FAILED)
            if (res == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
                audioFocusRequest = req
                hasAudioFocus = true
            }
        } else {
            @Suppress("DEPRECATION")
            val res = runCatching {
                audioManager.requestAudioFocus(
                    null,
                    AudioManager.STREAM_VOICE_CALL,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT,
                )
            }.getOrDefault(AudioManager.AUDIOFOCUS_REQUEST_FAILED)
            hasAudioFocus = res == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }
    }

    private fun abandonVoiceAudioFocus() {
        if (!hasAudioFocus) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            audioFocusRequest?.let { req ->
                runCatching { audioManager.abandonAudioFocusRequest(req) }
            }
            audioFocusRequest = null
        } else {
            @Suppress("DEPRECATION")
            runCatching { audioManager.abandonAudioFocus(null) }
        }
        hasAudioFocus = false
    }

    private fun applyInCallAudioRoute(wantsSpeaker: Boolean) {
        requestVoiceAudioFocus()
        runCatching {
            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            audioManager.isMicrophoneMute = false
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                val devices = audioManager.availableCommunicationDevices
                if (wantsSpeaker) {
                    val speaker = devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                    if (speaker != null) {
                        audioManager.setCommunicationDevice(speaker)
                    }
                } else {
                    val headset = devices.firstOrNull {
                        it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                            it.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                            it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                            it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                            it.type == AudioDeviceInfo.TYPE_USB_HEADSET
                    }
                    val earpiece = devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE }
                    val chosen = headset ?: earpiece
                    if (chosen != null) {
                        audioManager.setCommunicationDevice(chosen)
                    } else {
                        audioManager.clearCommunicationDevice()
                    }
                }
            }
        }
        @Suppress("DEPRECATION")
        runCatching {
            audioManager.isSpeakerphoneOn = wantsSpeaker
        }
    }

    private fun restoreNormalAudioRoute() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { audioManager.clearCommunicationDevice() }
        }
        @Suppress("DEPRECATION")
        runCatching {
            audioManager.isSpeakerphoneOn = false
        }
        runCatching {
            audioManager.mode = AudioManager.MODE_NORMAL
        }
        abandonVoiceAudioFocus()
    }

    private fun obtainVibrator(): Vibrator? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    fun release() {
        stopIncomingRing()
        stopOutgoingRingback()
        restoreNormalAudioRoute()
        scope.cancel()
    }

    private companion object {
        const val TAG = "CallAudioController"
    }
}
