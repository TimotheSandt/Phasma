package com.phasma.launcher.widgets.official.common

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Empty notification listener: its only use is to let PHASMA read the media sessions (« Lecture en
 * cours », T-133), which Android grants to enabled listeners. It reads no notification.
 */
class MediaListenerService : NotificationListenerService()

/**
 * Media sessions of the phone for « Lecture en cours » (T-133): what plays, its cover, and the
 * play / pause / skip buttons. Needs the notification access ([accessIntent]); without it nothing is read.
 */
@Singleton
class MediaReader @Inject constructor(@ApplicationContext private val context: Context) {
    private val listener = ComponentName(context, MediaListenerService::class.java)

    fun hasAccess(): Boolean = context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)

    private fun controllers(): List<MediaController> {
        if (!hasAccess()) return emptyList()
        return try {
            context.getSystemService(MediaSessionManager::class.java)?.getActiveSessions(listener).orEmpty()
        } catch (e: SecurityException) {
            Log.w(TAG, "Media sessions refused", e)
            emptyList()
        }
    }

    private fun MediaController.snapshot(): NowPlaying? {
        val meta = metadata ?: return null
        val title = meta.getString(MediaMetadata.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() }
            ?: meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE) ?: return null
        val artist = meta.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: meta.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE).orEmpty()
        val state = playbackState
        val duration = meta.getLong(MediaMetadata.METADATA_KEY_DURATION).takeIf { it > 0 }
        return NowPlaying(packageName, title, artist, state?.state == PlaybackState.STATE_PLAYING, position(state), duration)
    }

    /** Position now, moved on from the last report while playing. */
    private fun position(state: PlaybackState?): Long? {
        state ?: return null
        if (state.position < 0) return null
        if (state.state != PlaybackState.STATE_PLAYING) return state.position
        val elapsed = android.os.SystemClock.elapsedRealtime() - state.lastPositionUpdateTime
        return state.position + (elapsed * state.playbackSpeed).toLong()
    }

    /** What to show now, or null when nothing plays or the access is missing. */
    fun current(): NowPlaying? = NowPlaying.pick(controllers().mapNotNull { it.snapshot() })

    /** Cover of what [packageName] plays, small enough for a widget. */
    fun cover(packageName: String): Bitmap? {
        val meta = controllers().firstOrNull { it.packageName == packageName }?.metadata ?: return null
        return meta.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: meta.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: meta.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
    }

    private fun controls(packageName: String) = controllers().firstOrNull { it.packageName == packageName }?.transportControls

    fun playPause(now: NowPlaying) {
        val c = controls(now.packageName) ?: return
        if (now.playing) c.pause() else c.play()
    }

    fun next(packageName: String) = controls(packageName)?.skipToNext()

    fun previous(packageName: String) = controls(packageName)?.skipToPrevious()

    /** Opens the player: its own screen when the session gives one, else the app. */
    fun open(packageName: String): Boolean {
        val session = controllers().firstOrNull { it.packageName == packageName }?.sessionActivity
        if (session != null) {
            try {
                session.send(context, 0, null, null, null, null, sendOptions())
                return true
            } catch (e: PendingIntent.CanceledException) {
                Log.w(TAG, "Player screen gone", e)
            }
        }
        val launch = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
        context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return true
    }

    fun appLabel(packageName: String): String = runCatching {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
    }.getOrDefault(packageName)

    companion object {
        private const val TAG = "MediaWidget"

        /** Screen of the settings where the notification access is granted. */
        val accessIntent: Intent get() = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
    }
}
