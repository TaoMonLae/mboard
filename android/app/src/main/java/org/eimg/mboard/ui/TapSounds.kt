package org.eimg.mboard.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import org.eimg.mboard.R
import org.eimg.mboard.speech.occupied

internal enum class TapSound(val label: String) {
    OFF("ပိတ်ထားမည်"), SYSTEM("စနစ်၏ ခလုတ်နှိပ်သံ"), MBOARD("MBoard ခလုတ်နှိပ်သံ")
}

internal enum class TapVolume(val label: String, val gain: Float) {
    SOFT("တိုးတိုး", .5f), NORMAL("ပုံမှန်", .75f), STRONG("ကျယ်ကျယ်", 1f)
}

/** One short effect on Android's system stream. Never request audio focus or change device settings. */
internal class TapSounds(private val context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private var pool: SoundPool? = null
    private var sample = 0

    fun prepare() {
        if (pool != null) return
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        val player = SoundPool.Builder().setMaxStreams(2).setAudioAttributes(attributes).build()
        pool = player
        player.setOnLoadCompleteListener { source, id, status ->
            if (source === pool && status == 0) sample = id
        }
        player.load(context, R.raw.key_tap, 1)
    }

    fun play(volume: TapVolume) {
        if (occupied.get() || sample == 0 || audio.ringerMode != AudioManager.RINGER_MODE_NORMAL ||
            audio.isStreamMute(AudioManager.STREAM_SYSTEM) ||
            audio.getStreamVolume(AudioManager.STREAM_SYSTEM) == 0) return
        pool?.play(sample, volume.gain, volume.gain, 1, 0, 1f)
    }

    fun release() {
        pool?.release()
        pool = null
        sample = 0
    }
}
