package com.dreamcast.nativeapp

import com.dreamcast.nativeapp.data.Release
import com.dreamcast.nativeapp.data.WatchProgress
import org.junit.Assert.assertEquals
import org.junit.Test

class WatchNextTest {
    private fun item(release: Int, updatedAt: Long = 100) =
        WatchProgress(Release(release, "Релиз"), "e", "", 1, 0, 0, false, updatedAt)

    @Test
    fun `rows are inserted updated and deleted to match the app`() {
        val plan =
            WatchNext.plan(
                listOf(item(1), item(2)),
                listOf(
                    WatchNext.Published(10, "2", 50, true),
                    WatchNext.Published(11, "3", 50, true),
                ),
            )
        assertEquals(listOf(1), plan.insert.map { it.release.id })
        assertEquals(setOf(10L), plan.update.keys)
        assertEquals(listOf(11L), plan.delete)
    }

    @Test
    fun `a removed card comes back only after the release is watched again`() {
        val removed = listOf(WatchNext.Published(10, "1", 100, false))
        val same = WatchNext.plan(listOf(item(1, updatedAt = 100)), removed)
        assertEquals(0, same.insert.size + same.update.size + same.delete.size)
        val watched = WatchNext.plan(listOf(item(1, updatedAt = 200)), removed)
        assertEquals(1, watched.insert.size)
        assertEquals(listOf(10L), watched.delete)
    }
}
