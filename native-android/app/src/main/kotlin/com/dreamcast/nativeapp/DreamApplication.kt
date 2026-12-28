package com.dreamcast.nativeapp

import android.app.Application
import android.content.Context
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.allowRgb565
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.dreamcast.nativeapp.data.Repository
import com.dreamcast.nativeapp.data.Storage
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import androidx.core.content.edit

class DreamApplication : Application(), SingletonImageLoader.Factory {
    /**
     * Posters load over the app's shared HTTP connections (SharedHttp). Coil keeps every
     * downloaded poster on disk until evicted; the poster CDN allows that for a year.
     * Low-RAM TVs decode posters as RGB_565 (opaque JPEGs, half the memory) and keep a smaller
     * memory cache; the disk cache has a fixed budget instead of a share of free space.
     */
    override fun newImageLoader(context: PlatformContext): ImageLoader {
        val lowRam =
            getSystemService(android.app.ActivityManager::class.java)?.isLowRamDevice == true
        return ImageLoader.Builder(context)
            .components {
                add(OkHttpNetworkFetcherFactory(callFactory = { com.dreamcast.nativeapp.data.SharedHttp.base }))
            }
            .allowRgb565(lowRam)
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context, if (lowRam) 0.15 else 0.25)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve(POSTER_DISK_CACHE_DIR))
                    .maxSizeBytes(POSTER_DISK_CACHE_BYTES)
                    .build()
            }
            .build()
    }

    internal val episodeCheckMutex = kotlinx.coroutines.sync.Mutex()
    private val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var startup: Deferred<Unit>? = null
    private val maintenanceStarted = java.util.concurrent.atomic.AtomicBoolean()

    internal fun maintainCacheAfterFirstFrame() {
        if (maintenanceStarted.compareAndSet(false, true)) backgroundScope.launch {
            try {
                // Coil 2's cache: Coil 3 cannot read its entries.
                cacheDir.resolve("image_cache").deleteRecursively()
                awaitStorageReady()
                storage.maintainCache(force = true)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                android.util.Log.e("DCTV_CACHE", "Cache maintenance failed", error)
            }
        }
    }

    suspend fun awaitStorageReady() {
        startup?.await()
    }

    val storage by lazy { Storage(this) }
    internal val progressWriter by lazy {
        ProgressWriter(
            write = { snapshot ->
                storage.saveProgress(
                    snapshot.release,
                    snapshot.episode,
                    snapshot.positionMs,
                    snapshot.durationMs,
                    snapshot.completed,
                    snapshot.nextEpisodeId,
                )
            },
            onError = {
                android.util.Log.e("DCTV_PROGRESS", "Could not save playback progress", it)
            },
        )
    }
    lateinit var repository: Repository

    /** Brings the home screen cards up to date once the queued progress is saved. */
    fun syncWatchNext() {
        backgroundScope.launch {
            awaitStorageReady()
            progressWriter.awaitPending()
            WatchNext.sync(this@DreamApplication, storage)
        }
    }

    override fun onCreate() {
        super.onCreate()
        NativePerformance.processStart
        repository = Repository(storage)
        startup =
            backgroundScope.async {
                if (storage.profile().isBlank()) storage.saveProfile("TV")
                storage.put("settings.onboarding_completed", true)
                // Leftovers of the removed VLC player and of its progress import.
                storage.removeLegacyProgressKeys()
                removeVlcProgressFile()
            }
        WorkManager.getInstance(this).cancelUniqueWork("dream_cast_episode_notification_periodic")
        WorkManager.getInstance(this).cancelUniqueWork("dream_cast_episode_notification_once")
        WorkManager.getInstance(this)
            .enqueueUniquePeriodicWork(
                "native-episode-notifications",
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<EpisodeWorker>(30, TimeUnit.MINUTES)
                    .setConstraints(
                        Constraints.Builder()
                            .setRequiredNetworkType(NetworkType.CONNECTED)
                            .setRequiresBatteryNotLow(true)
                            .build()
                    )
                    .build(),
            )
    }
}

/** Deletes the progress file of the VLC player removed in 0.9.3, if it is still there. */
private fun Context.removeVlcProgressFile() {
    val name = "dream_cast_vlc_progress"
    if (!java.io.File(applicationInfo.dataDir, "shared_prefs/$name.xml").exists()) return
    deleteSharedPreferences(name)
}

/** Posters are ~50–150 KB each: room for a few thousand covers on small TV storage. */
private const val POSTER_DISK_CACHE_BYTES = 192L * 1024 * 1024
private const val POSTER_DISK_CACHE_DIR = "posters"

object EpisodeScheduler {
    fun checkSoon(context: Context) {
        WorkManager.getInstance(context)
            .enqueueUniqueWork(
                "native-episode-notifications-once",
                ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<EpisodeWorker>()
                    .setInitialDelay(15, TimeUnit.MINUTES)
                    .setConstraints(
                        Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
                    )
                    .build(),
            )
    }
}
