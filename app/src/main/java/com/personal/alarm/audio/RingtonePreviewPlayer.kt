package com.personal.alarm.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import com.personal.alarm.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class RingtoneItem(
    val title: String,
    val uriString: String?, // null = system default alarm ringtone
)

class RingtoneRepository(private val context: Context) {

    fun loadAlarmRingtones(): List<RingtoneItem> {
        val items = mutableListOf(
            RingtoneItem(title = context.getString(R.string.ringtone_default), uriString = null)
        )
        runCatching {
            val manager = RingtoneManager(context).apply {
                setType(RingtoneManager.TYPE_ALARM)
            }
            manager.cursor?.use { cursor ->
                while (cursor.moveToNext()) {
                    val position = cursor.position
                    val title = cursor.getString(RingtoneManager.TITLE_COLUMN_INDEX) ?: continue
                    val uri = manager.getRingtoneUri(position)?.toString() ?: continue
                    items.add(RingtoneItem(title = title, uriString = uri))
                }
            }
        }
        return items
    }

    fun resolveTitle(uriString: String?): String {
        if (uriString == null) return context.getString(R.string.ringtone_default)
        return runCatching {
            val ringtone = RingtoneManager.getRingtone(context, Uri.parse(uriString))
            ringtone?.getTitle(context)?.takeIf { it.isNotBlank() }
                ?: context.getString(R.string.ringtone_selected)
        }.getOrDefault(context.getString(R.string.ringtone_selected))
    }
}

/**
 * Plays ringtone previews strictly on USAGE_MEDIA (STREAM_MUSIC), never STREAM_ALARM.
 */
class RingtonePreviewPlayer(private val context: Context) {

    private var mediaPlayer: MediaPlayer? = null
    private val _playingUri = MutableStateFlow<String?>(null)
    val playingUri: StateFlow<String?> = _playingUri.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    fun toggle(uriString: String?) {
        if (_isPlaying.value && _playingUri.value == uriString) {
            stop()
        } else {
            play(uriString)
        }
    }

    fun play(uriString: String?) {
        stop()

        val targetUri: Uri? = uriString?.let { Uri.parse(it) }
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)

        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()

        val player = MediaPlayer()
        val prepared = runCatching {
            player.setAudioAttributes(attrs)
            if (targetUri != null) {
                player.setDataSource(context, targetUri)
            } else {
                loadFallback(player)
            }
            player.prepare()
            true
        }.getOrElse {
            runCatching {
                player.reset()
                player.setAudioAttributes(attrs)
                loadFallback(player)
                player.prepare()
                true
            }.getOrDefault(false)
        }

        if (!prepared) {
            runCatching { player.release() }
            return
        }

        player.setOnCompletionListener {
            stop()
        }
        mediaPlayer = player
        _playingUri.value = uriString
        _isPlaying.value = true
        player.start()
    }

    fun stop() {
        mediaPlayer?.let { player ->
            runCatching {
                if (player.isPlaying) player.stop()
                player.release()
            }
        }
        mediaPlayer = null
        _playingUri.value = null
        _isPlaying.value = false
    }

    private fun loadFallback(player: MediaPlayer) {
        val afd = context.resources.openRawResourceFd(R.raw.alarm_fallback)
        afd.use {
            player.setDataSource(it.fileDescriptor, it.startOffset, it.length)
        }
    }
}
