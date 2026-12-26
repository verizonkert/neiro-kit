package neiro.kit.audio

import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.online.HttpSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class BgmCueMachineTest {

    private class RecordingOutput : BgmCueMachine.Output<String> {
        val started = mutableListOf<String>()
        var fadeOutCount = 0
        var lastLoop: Boolean? = null
        var lastMuted: Boolean? = null

        override suspend fun load(track: BgmTrack, source: HttpSource?): String = "media:${track.id}"

        override suspend fun start(item: String, id: String, loop: Boolean): Boolean {
            started += id
            lastLoop = loop
            return true
        }

        override fun setLooping(loop: Boolean) {
            lastLoop = loop
        }

        override fun fadeOutAndRelease() {
            fadeOutCount++
        }

        override fun setMuted(muted: Boolean) {
            lastMuted = muted
        }
    }

    @Test
    fun `online BgmTrack returns null when musicKey is null or blank`() {
        assertNull(BgmTrack.online(Page(url = "p1", imageUrl = "i1", musicKey = null)))
        assertNull(BgmTrack.online(Page(url = "p2", imageUrl = "i2", musicKey = "   ")))
        assertEquals("track-1", BgmTrack.online(Page(url = "p3", imageUrl = "i3", musicKey = "track-1"))?.id)
    }

    @Test
    fun `consecutive pages with same musicKey only start track once`() = runBlocking {
        val output = RecordingOutput()
        val machine = BgmCueMachine(this, output)

        val p1 = BgmTrack.online(Page(url = "1", imageUrl = null, musicKey = "bgm-a"))
        val p2 = BgmTrack.online(Page(url = "2", imageUrl = null, musicKey = "bgm-a"))

        machine.onPageChanged(p1, null, enabled = true, loop = true)
        delay(350)
        assertEquals(listOf("bgm-a"), output.started)
        assertTrue(machine.loading.value)

        machine.onAudible("bgm-a")
        assertFalse(machine.loading.value)

        machine.onPageChanged(p2, null, enabled = true, loop = true)
        delay(350)
        assertEquals(listOf("bgm-a"), output.started)
        machine.reset()
    }

    @Test
    fun `null track fades out and releases`() = runBlocking {
        val output = RecordingOutput()
        val machine = BgmCueMachine(this, output)

        val p1 = BgmTrack.online(Page(url = "1", imageUrl = null, musicKey = "bgm-a"))
        machine.onPageChanged(p1, null, enabled = true, loop = true)
        delay(350)

        machine.onPageChanged(null, null, enabled = true, loop = true)
        assertEquals(1, output.fadeOutCount)
        machine.reset()
    }
}
