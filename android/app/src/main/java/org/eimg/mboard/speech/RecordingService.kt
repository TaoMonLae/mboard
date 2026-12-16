package org.eimg.mboard.speech

import android.app.*
import android.content.Intent
import org.eimg.mboard.R
import org.eimg.mboard.ui.SPEECH_TAB
import org.eimg.mboard.ui.VoiceNotes

/** Only a visible, user-initiated ∞ session can start capture. Never restart the mic after death. */
class RecordingService : Service() {
    override fun onBind(intent: Intent?) = null
    private var owner: NoteRecording? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val session = NoteRecording.current
        if (session == null || !session.matches(intent)) {
            if (owner == null) stopSelf(startId)
            return START_NOT_STICKY
        }
        if (intent?.action == "stop") {
            session.stop()
            return START_NOT_STICKY
        }
        owner = session
        val channel = "continuous"
        try {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(channel, "MSpeech Lite recording", NotificationManager.IMPORTANCE_LOW))
            val open = PendingIntent.getActivity(this, 0, Intent(this, VoiceNotes::class.java)
                .putExtra(SPEECH_TAB, true).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE)
            val stop = PendingIntent.getService(this, 1, Intent(intent).setAction("stop"),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            startForeground(503, Notification.Builder(this, channel)
                .setSmallIcon(R.drawable.ic_mic).setContentTitle("MSpeech Lite")
                .setContentText("Continuous recording · Tap to return")
                .setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true)
                .addAction(Notification.Action.Builder(null, "Stop", stop).build()).build())
            session.begin()
        } catch (_: Exception) {
            session.serviceFailed()
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        owner?.stop()
        owner = null
        super.onDestroy()
    }
}
