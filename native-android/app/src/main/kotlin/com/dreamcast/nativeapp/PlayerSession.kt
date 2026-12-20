package com.dreamcast.nativeapp

import android.content.Context
import android.media.MediaMetadata as SystemMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Handler
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import com.dreamcast.nativeapp.data.Episode
import com.dreamcast.nativeapp.data.Release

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

/**
 * A system media session over [player] whose seeks go through [seek], as the remote's do.
 *
 * The platform class, not media3-session: that one crashes on Android 11 and 12 when a media
 * button arrives from a sender without a package name (androidx/media issue 3563).
 * Other apps can pause, resume and seek, but not replace what is playing.
 */
internal class PlayerSession(
    context: Context,
    private val player: Player,
    private val seek: (Long) -> Unit,
) {
    private val session = MediaSession(context, "player")
    private val listener =
        object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) = publish()
        }

    init {
        session.setCallback(
            object : MediaSession.Callback() {
                override fun onPlay() = player.play()

                override fun onPause() = player.pause()

                override fun onSeekTo(pos: Long) = seek(pos.coerceAtLeast(0))

                override fun onRewind() =
                    seek((player.currentPosition - player.seekBackIncrement).coerceAtLeast(0))

                override fun onFastForward() {
                    val end = player.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
                    seek((player.currentPosition + player.seekForwardIncrement).coerceAtMost(end))
                }
            },
            Handler(player.applicationLooper),
        )
        player.addListener(listener)
        publish()
        session.isActive = true
    }

    fun release() {
        player.removeListener(listener)
        session.release()
    }

    private fun publish() {
        val names = player.mediaMetadata
        session.setMetadata(
            SystemMetadata.Builder()
                .putText(SystemMetadata.METADATA_KEY_TITLE, names.title)
                .putText(SystemMetadata.METADATA_KEY_ARTIST, names.artist)
                .putText(SystemMetadata.METADATA_KEY_DISPLAY_SUBTITLE, names.subtitle)
                .putLong(SystemMetadata.METADATA_KEY_DURATION, player.duration.coerceAtLeast(0))
                .build()
        )
        val state =
            sessionState(
                playing = player.isPlaying,
                loading = player.playWhenReady && player.playbackState == Player.STATE_BUFFERING,
            )
        session.setPlaybackState(
            PlaybackState.Builder()
                .setActions(ACTIONS)
                .setState(state, player.currentPosition, player.playbackParameters.speed)
                .build()
        )
    }

    private companion object {
        const val ACTIONS =
            PlaybackState.ACTION_PLAY or
                PlaybackState.ACTION_PAUSE or
                PlaybackState.ACTION_PLAY_PAUSE or
                PlaybackState.ACTION_SEEK_TO or
                PlaybackState.ACTION_REWIND or
                PlaybackState.ACTION_FAST_FORWARD
    }
}

internal fun sessionState(playing: Boolean, loading: Boolean): Int =
    when {
        playing -> PlaybackState.STATE_PLAYING
        loading -> PlaybackState.STATE_BUFFERING
        else -> PlaybackState.STATE_PAUSED
    }
