package com.dreamcast.nativeapp

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import com.dreamcast.nativeapp.data.Episode
import com.dreamcast.nativeapp.data.Release
import java.util.concurrent.atomic.AtomicInteger

/**
 * The stream with the names the system shows for it. No artwork: the system would download the
 * poster itself, outside the app's own requests.
 */
internal fun mediaItem(url: String, release: Release, episode: Episode?): MediaItem =
    MediaItem.Builder()
        .setUri(url)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(release.title)
                .setArtist(episode?.title)
                .setSubtitle(episode?.title)
                .build()
        )
        .build()

/** A [MediaSession] over [player] whose seeks go through [seek], as the remote's do. */
@OptIn(UnstableApi::class)
internal class PlayerSession(context: Context, player: Player, seek: (Long) -> Unit) {
    private val session =
        MediaSession.Builder(context, SeekRoutingPlayer(player, seek))
            // Ids must differ between sessions alive at once (two player screens).
            .setId("player-${nextId.incrementAndGet()}")
            .setCallback(Callback)
            .build()

    fun release() = session.release()

    /** Other apps may control playback, not replace what is playing. */
    private object Callback : MediaSession.Callback {
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): MediaSession.ConnectionResult =
            MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailablePlayerCommands(
                    MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS.buildUpon()
                        .remove(Player.COMMAND_SET_MEDIA_ITEM)
                        .remove(Player.COMMAND_CHANGE_MEDIA_ITEMS)
                        .build()
                )
                .build()
    }

    private companion object {
        val nextId = AtomicInteger()
    }
}

/** dav1d needs its own keyframe targets (see PlayerActivity.seekToward). */
@OptIn(UnstableApi::class)
internal class SeekRoutingPlayer(player: Player, private val seek: (Long) -> Unit) :
    ForwardingPlayer(player) {
    override fun seekTo(positionMs: Long) = seek(positionMs.coerceAtLeast(0))

    override fun seekTo(mediaItemIndex: Int, positionMs: Long) =
        if (positionMs == androidx.media3.common.C.TIME_UNSET) super.seekTo(mediaItemIndex, positionMs)
        else seek(positionMs.coerceAtLeast(0))

    override fun seekBack() = seek((currentPosition - seekBackIncrement).coerceAtLeast(0))

    override fun seekForward() {
        val end = duration.takeIf { it > 0 } ?: Long.MAX_VALUE
        seek((currentPosition + seekForwardIncrement).coerceAtMost(end))
    }
}
