package dev.getmoist.unabridged.playback

import android.os.SystemClock
import androidx.media3.common.*
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.*
import dev.getmoist.unabridged.library.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow

data class Sleep(val until: Long = 0, val part: String = "", val end: Long = 0)

val sleep = MutableStateFlow(Sleep())

@androidx.media3.common.util.UnstableApi
class Listening : MediaSessionService(), Player.Listener {
    private lateinit var session: MediaSession
    private lateinit var player: ExoPlayer
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private val writes = Dispatchers.IO.limitedParallelism(1)

    override fun onCreate() {
        super.onCreate()
        val attrs =
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
                .build()
        player =
            ExoPlayer.Builder(this)
                .setAudioAttributes(attrs, true)
                .setWakeMode(C.WAKE_MODE_LOCAL)
                .setHandleAudioBecomingNoisy(true)
                .setSeekBackIncrementMs(15000)
                .setSeekForwardIncrementMs(30000)
                .build()
        session =
            MediaSession.Builder(this, player)
                .setCallback(
                    object : MediaSession.Callback {
                        override fun onConnect(
                            session: MediaSession,
                            controller: MediaSession.ControllerInfo,
                        ): MediaSession.ConnectionResult {
                            val result = super.onConnect(session, controller)
                            if (controller.packageName == packageName) return result
                            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                                .setAvailablePlayerCommands(
                                    result.availablePlayerCommands
                                        .buildUpon()
                                        .remove(Player.COMMAND_CHANGE_MEDIA_ITEMS)
                                        .remove(Player.COMMAND_SET_MEDIA_ITEM)
                                        .build()
                                )
                                .build()
                        }
                    }
                )
                .build()
        player.addListener(this)
        scope.launch {
            var tick = 0
            while (isActive) {
                delay(250)
                val s = sleep.value
                if (
                    (s.until > 0 && SystemClock.elapsedRealtime() >= s.until) ||
                        (s.part.isNotEmpty() &&
                            (player.currentMediaItem?.mediaId != s.part ||
                                player.currentPosition >= s.end))
                ) {
                    player.pause()
                    sleep.value = Sleep()
                }
                if (++tick % 12 == 0 && player.isPlaying) save()
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    private fun save(
        item: MediaItem? = player.currentMediaItem,
        time: Long = player.currentPosition,
    ) {
        val key = item?.mediaId?.split('/') ?: return
        if (key.size != 2) return
        val position =
            Position(key[0], key[1], time.coerceAtLeast(0), player.playbackParameters.speed)
        app.scope.launch(writes) { app.dao.save(position) }
    }

    override fun onPositionDiscontinuity(
        oldPosition: Player.PositionInfo,
        newPosition: Player.PositionInfo,
        reason: Int,
    ) {
        if (oldPosition.mediaItem != newPosition.mediaItem)
            save(oldPosition.mediaItem, oldPosition.positionMs)
        save()
    }

    override fun onEvents(player: Player, events: Player.Events) {
        if (
            events.containsAny(
                Player.EVENT_IS_PLAYING_CHANGED,
                Player.EVENT_PLAYBACK_PARAMETERS_CHANGED,
                Player.EVENT_MEDIA_ITEM_TRANSITION,
                Player.EVENT_PLAY_WHEN_READY_CHANGED,
            )
        )
            save()
    }

    override fun onDestroy() {
        save()
        scope.cancel()
        session.release()
        player.release()
        super.onDestroy()
    }
}
