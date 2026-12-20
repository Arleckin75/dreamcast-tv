package com.dreamcast.nativeapp

import android.annotation.SuppressLint
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.tvprovider.media.tv.TvContractCompat
import androidx.tvprovider.media.tv.WatchNextProgram
import com.dreamcast.nativeapp.data.Storage
import com.dreamcast.nativeapp.data.WatchProgress

/** The setting that shows "Continue watching" on the TV home screen. */
internal const val WATCH_NEXT_SETTING = "settings.watch_next"

/** Launch extra of a home screen card: the release to continue watching. */
internal const val EXTRA_RESUME_RELEASE = "resumeRelease"

/**
 * Mirrors the app's "Continue watching" row into the system Watch Next row. The system launcher
 * sees the title, episode and poster address. Devices without a TV provider are ignored.
 */
@SuppressLint("RestrictedApi") // The tvprovider builders are public API marked restricted.
internal object WatchNext {
    /** What to do with the rows already published, keyed by release id. */
    data class Plan(
        val insert: List<WatchProgress>,
        val update: Map<Long, WatchProgress>,
        val delete: List<Long>,
    )

    data class Published(val rowId: Long, val releaseId: String, val engagedAt: Long, val browsable: Boolean)

    /** A card the viewer removed from the home screen stays removed until they watch again. */
    fun plan(wanted: List<WatchProgress>, published: List<Published>): Plan {
        val rows = published.associateBy { it.releaseId }
        val insert = mutableListOf<WatchProgress>()
        val update = mutableMapOf<Long, WatchProgress>()
        for (item in wanted) {
            val row = rows[item.release.id.toString()]
            when {
                row == null -> insert += item
                row.browsable -> update[row.rowId] = item
                item.updatedAt > row.engagedAt -> {
                    // The system keeps a removed row hidden: publish a new one instead.
                    insert += item
                }
            }
        }
        val keep = wanted.mapTo(mutableSetOf()) { it.release.id.toString() }
        val replaced = insert.mapNotNull { rows[it.release.id.toString()]?.rowId }
        val gone = published.filter { it.releaseId !in keep }.map { it.rowId }
        return Plan(insert, update, gone + replaced)
    }

    /** Blocking; call off the main thread. */
    @Synchronized
    fun sync(context: Context, storage: Storage) {
        try {
            val wanted =
                if (storage.boolean(WATCH_NEXT_SETTING, true)) storage.continueProgress() else emptyList()
            val resolver = context.contentResolver
            val plan = plan(wanted, published(context))
            Log.i(
                "DCTV_UI",
                "watch next: wanted=${wanted.size} insert=${plan.insert.size} " +
                    "update=${plan.update.size} delete=${plan.delete.size}",
            )
            plan.delete.forEach {
                resolver.delete(TvContractCompat.buildWatchNextProgramUri(it), null, null)
            }
            plan.update.forEach { (rowId, item) ->
                resolver.update(
                    TvContractCompat.buildWatchNextProgramUri(rowId),
                    program(context, item).toContentValues(),
                    null,
                    null,
                )
            }
            plan.insert.forEach {
                val row =
                    resolver.insert(
                        TvContractCompat.WatchNextPrograms.CONTENT_URI,
                        program(context, it).toContentValues(),
                    )
                Log.i("DCTV_UI", "watch next: inserted row ${row?.let(ContentUris::parseId)}")
            }
        } catch (error: Exception) {
            Log.w("DCTV_UI", "Watch Next is not available: ${error.javaClass.simpleName}")
        }
    }

    /** The system returns only this app's rows. */
    private fun published(context: Context): List<Published> =
        context.contentResolver
            .query(
                TvContractCompat.WatchNextPrograms.CONTENT_URI,
                WatchNextProgram.PROJECTION,
                null,
                null,
                null,
            )
            ?.use { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        val row = WatchNextProgram.fromCursor(cursor)
                        add(
                            Published(
                                row.id,
                                row.internalProviderId.orEmpty(),
                                row.lastEngagementTimeUtcMillis,
                                row.isBrowsable,
                            )
                        )
                    }
                }
            }
            .orEmpty()

    private fun program(context: Context, item: WatchProgress): WatchNextProgram {
        val open =
            Intent(context, MainActivity::class.java)
                .setAction(Intent.ACTION_VIEW)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(EXTRA_RESUME_RELEASE, item.release.id)
        val builder =
            WatchNextProgram.Builder()
                .setType(TvContractCompat.WatchNextPrograms.TYPE_TV_EPISODE)
                .setWatchNextType(
                    if (item.upNext) TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_NEXT
                    else TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_CONTINUE
                )
                .setLastEngagementTimeUtcMillis(item.updatedAt)
                .setInternalProviderId(item.release.id.toString())
                .setTitle(item.release.title)
                .setEpisodeNumber(item.ordinal)
                .setLastPlaybackPositionMillis(item.positionMs.toInt())
                .setDurationMillis(item.durationMs.toInt())
                .setIntentUri(Uri.parse(open.toUri(Intent.URI_INTENT_SCHEME)))
        if (item.episodeTitle.isNotBlank()) builder.setEpisodeTitle(item.episodeTitle)
        if (item.release.posterUrl.isNotBlank())
            builder
                .setPosterArtUri(Uri.parse(item.release.posterUrl))
                .setPosterArtAspectRatio(TvContractCompat.WatchNextPrograms.ASPECT_RATIO_2_3)
        return builder.build()
    }
}
