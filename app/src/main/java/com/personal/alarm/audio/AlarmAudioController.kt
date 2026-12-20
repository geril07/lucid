package com.personal.alarm.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.personal.alarm.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class AlarmAudioController(
    private val context: Context,
    private val scope: CoroutineScope,
) {
    private var mediaPlayer: MediaPlayer? = null
    private var rampJob: Job? = null
    private var currentRingtoneUri: String? = null

    private val vibrator: Vibrator? by lazy {
        val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
        manager?.defaultVibrator
    }

    fun startRinging(ringtoneUri: String?, rampDurationSec: Int, vibrate: Boolean) {
        currentRingtoneUri = ringtoneUri
        rampJob?.cancel()

        val player = ensureAlarmPlayer(ringtoneUri)
        if (player != null) {
            if (rampDurationSec > 0) {
                player.setVolume(0.1f, 0.1f)
                if (!player.isPlaying) {
                    runCatching { player.start() }
                }
                rampJob = scope.launch {
                    val steps = (rampDurationSec * 4).coerceAtLeast(1)
                    val stepDelayMs = (rampDurationSec * 1000L) / steps
                    for (i in 1..steps) {
                        delay(stepDelayMs)
                        if (!isActive) break
                        val vol = (0.1f + 0.9f * (i.toFloat() / steps)).coerceIn(0.1f, 1.0f)
                        runCatching { mediaPlayer?.setVolume(vol, vol) }
                    }
                    runCatching { mediaPlayer?.setVolume(1.0f, 1.0f) }
                }
            } else {
                player.setVolume(1.0f, 1.0f)
                if (!player.isPlaying) {
                    runCatching { player.start() }
                }
            }
        }

        if (vibrate) {
            startAlarmVibration()
        } else {
            stopVibration()
        }
    }

    fun mute() {
        rampJob?.cancel()
        rampJob = null
        runCatching {
            mediaPlayer?.setVolume(0f, 0f)
        }
        stopVibration()
    }

    fun playWakeCheckCue(vibrate: Boolean) {
        stop()
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val player = MediaPlayer()
        val ready = runCatching {
            player.setAudioAttributes(attrs)
            val afd = context.resources.openRawResourceFd(R.raw.alarm_fallback)
            afd.use {
                player.setDataSource(it.fileDescriptor, it.startOffset, it.length)
            }
            player.isLooping = false
            player.setVolume(0.55f, 0.55f)
            player.prepare()
            true
        }.getOrDefault(false)

        if (ready) {
            player.setOnCompletionListener { mp ->
                runCatching { mp.release() }
                if (mediaPlayer === mp) mediaPlayer = null
            }
            mediaPlayer = player
            runCatching { player.start() }
        } else {
            runCatching { player.release() }
        }

        if (vibrate) {
            runCatching {
                val effect = VibrationEffect.createWaveform(longArrayOf(0, 220, 140, 220), -1)
                val vibAttrs = VibrationAttributes.Builder()
                    .setUsage(VibrationAttributes.USAGE_ALARM)
                    .build()
                vibrator?.vibrate(effect, vibAttrs)
            }
        }
    }

    fun triggerShortErrorHaptic() {
        runCatching {
            val effect = VibrationEffect.createOneShot(80L, VibrationEffect.DEFAULT_AMPLITUDE)
            val vibAttrs = VibrationAttributes.Builder()
                .setUsage(VibrationAttributes.USAGE_TOUCH)
                .build()
            vibrator?.vibrate(effect, vibAttrs)
        }
    }

    fun stop() {
        rampJob?.cancel()
        rampJob = null
        mediaPlayer?.let { player ->
            runCatching {
                if (player.isPlaying) player.stop()
                player.release()
            }
        }
        mediaPlayer = null
        stopVibration()
    }

    private fun ensureAlarmPlayer(ringtoneUri: String?): MediaPlayer? {
        mediaPlayer?.let { existing ->
            if (existing.isLooping) return existing
            runCatching {
                if (existing.isPlaying) existing.stop()
                existing.release()
            }
            mediaPlayer = null
        }

        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val targetUri: Uri? = ringtoneUri?.let { Uri.parse(it) }
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)

        val player = MediaPlayer()
        val prepared = runCatching {
            player.setAudioAttributes(attrs)
            if (targetUri != null) {
                player.setDataSource(context, targetUri)
            } else {
                loadFallback(player)
            }
            player.isLooping = true
            player.prepare()
            true
        }.getOrElse {
            runCatching {
                player.reset()
                player.setAudioAttributes(attrs)
                loadFallback(player)
                player.isLooping = true
                player.prepare()
                true
            }.getOrDefault(false)
        }

        if (!prepared) {
            runCatching { player.release() }
            return null
        }
        mediaPlayer = player
        return player
    }

    private fun loadFallback(player: MediaPlayer) {
        val afd = context.resources.openRawResourceFd(R.raw.alarm_fallback)
        afd.use {
            player.setDataSource(it.fileDescriptor, it.startOffset, it.length)
        }
    }

    private fun startAlarmVibration() {
        runCatching {
            val effect = VibrationEffect.createWaveform(longArrayOf(0, 500, 500), 0)
            val vibAttrs = VibrationAttributes.Builder()
                .setUsage(VibrationAttributes.USAGE_ALARM)
                .build()
            vibrator?.vibrate(effect, vibAttrs)
        }
    }

    private fun stopVibration() {
        runCatching { vibrator?.cancel() }
    }
}
