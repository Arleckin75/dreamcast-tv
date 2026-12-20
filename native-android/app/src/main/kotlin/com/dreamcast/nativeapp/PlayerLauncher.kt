package com.dreamcast.nativeapp

import android.content.Intent
import com.dreamcast.nativeapp.data.*

object PlayerLauncher {
    fun launch(activity: MainActivity, release: Release, episode: Episode, stream: VideoStream, fromStart: Boolean) {
        activity.startActivity(
            Intent(activity, PlayerActivity::class.java)
                .putExtra("release", release.json().toString())
                .putExtra("episodeId", episode.id)
                .putExtra("stream", stream.url)
                .putExtra("fromStart", fromStart)
        )
    }
}
