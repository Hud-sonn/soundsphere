package com.soundsphere.music.data

import com.soundsphere.music.data.SyncSnapshot.Companion.removedElsewhere
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class SyncSnapshotTest {
    @Test
    fun `only things the server had before count as removed`() {
        assertEquals(setOf("b"), removedElsewhere(before = setOf("a", "b"), now = setOf("a", "c")))
        assertEquals(emptySet<String>(), removedElsewhere(before = emptySet(), now = setOf("a")))
    }

    @Test
    fun `removing the last few items works but a sudden empty answer removes nothing`() {
        assertEquals(setOf("a"), removedElsewhere(before = setOf("a"), now = emptySet()))
        val many = (1..50).map { "$it" }.toSet()
        assertEquals(emptySet<String>(), removedElsewhere(before = many, now = emptySet()))
    }

    @Test
    fun `the snapshot survives a restart and clears for another account`() {
        val file = Files.createTempDirectory("sync").resolve("snapshot.json").toFile()
        val snapshot = SyncSnapshot(setOf("l1"), setOf("a1"), mapOf("p1" to setOf("s1", "s2"), "p2" to emptySet()))
        SyncSnapshotStore(file).update { snapshot }
        assertEquals(snapshot, SyncSnapshotStore(file).read())
        SyncSnapshotStore(file).clear()
        assertEquals(SyncSnapshot(), SyncSnapshotStore(file).read())
    }

    @Test
    fun `a damaged file is treated as a first sync`() {
        val file = Files.createTempFile("sync", ".json").toFile().apply { writeText("{broken") }
        assertTrue(SyncSnapshotStore(file).read().likes.isEmpty())
    }
}
