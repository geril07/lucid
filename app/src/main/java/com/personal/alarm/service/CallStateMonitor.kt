package com.personal.alarm.service

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat

/**
 * Monitors incoming/active phone calls via TelephonyCallback (when READ_PHONE_STATE is granted)
 * and AudioFocus loss as a universal fallback so the alarm pauses during phone calls.
 */
class CallStateMonitor(
    private val context: Context,
    private val onCallActiveChanged: (Boolean) -> Unit,
) {
    private val telephonyManager = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private var telephonyCallback: TelephonyCallback? = null
    private var focusRequest: AudioFocusRequest? = null

    private var telephonyInCall = false
    private var focusLostTransient = false
    private var lastReported = false

    fun start() {
        registerTelephonyIfPermitted()
        requestAlarmAudioFocus()
    }

    fun stop() {
        telephonyCallback?.let { cb ->
            runCatching { telephonyManager?.unregisterTelephonyCallback(cb) }
        }
        telephonyCallback = null

        focusRequest?.let { req ->
            runCatching { audioManager?.abandonAudioFocusRequest(req) }
        }
        focusRequest = null

        telephonyInCall = false
        focusLostTransient = false
        lastReported = false
    }

    private fun registerTelephonyIfPermitted() {
        val tm = telephonyManager ?: return
        val hasPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_PHONE_STATE,
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasPerm) return

        val callback = object : TelephonyCallback(), TelephonyCallback.CallStateListener {
            override fun onCallStateChanged(state: Int) {
                telephonyInCall = state == TelephonyManager.CALL_STATE_RINGING ||
                    state == TelephonyManager.CALL_STATE_OFFHOOK
                dispatchCombinedState()
            }
        }

        runCatching {
            tm.registerTelephonyCallback(context.mainExecutor, callback)
            telephonyCallback = callback
        }
    }

    private fun requestAlarmAudioFocus() {
        val am = audioManager ?: return
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(attrs)
            .setOnAudioFocusChangeListener { focusChange ->
                when (focusChange) {
                    AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                        focusLostTransient = true
                        dispatchCombinedState()
                    }

                    AudioManager.AUDIOFOCUS_GAIN -> {
                        focusLostTransient = false
                        dispatchCombinedState()
                    }
                }
            }
            .build()

        focusRequest = request
        runCatching { am.requestAudioFocus(request) }
    }

    private fun dispatchCombinedState() {
        val active = telephonyInCall || focusLostTransient
        if (active != lastReported) {
            lastReported = active
            onCallActiveChanged(active)
        }
    }
}
