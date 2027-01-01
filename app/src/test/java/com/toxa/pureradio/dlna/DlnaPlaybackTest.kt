package com.toxa.pureradio.dlna

import com.toxa.pureradio.data.model.Station
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DlnaPlaybackTest {
    private val device = DlnaDevice("1", "Living room", null, null, "", "", "")
    private val station = Station("a", "A", "http://example.org/a", "", "", "", null, "", 0, "", 128)
    private var now = 0L
    private val renderer = Renderer()

    private class Renderer : DlnaTransport {
        val actions = mutableListOf<String>()
        var delayAction: String? = null
        val release = CompletableDeferred<Unit>()

        private suspend fun send(action: String): Result<Unit> {
            actions.add(action)
            // Simulate a blocking request already sent when the user changes their mind.
            if (action == delayAction) withContext(NonCancellable) { release.await() }
            return Result.success(Unit)
        }

        override suspend fun setAvTransportUri(device: DlnaDevice, station: Station) = send("Load ${station.name}")
        override suspend fun play(device: DlnaDevice) = send("Play")
        override suspend fun pause(device: DlnaDevice) = send("Pause")
        override suspend fun stop(device: DlnaDevice) = send("Stop")
    }

    private fun TestScope.connected(owner: CoroutineScope = this): DlnaPlayback {
        val playback = DlnaPlayback(owner, renderer, { now }, this)
        playback.connect(device, station, true) { it.getOrThrow() }
        runCurrent()
        assertEquals(device, playback.connected.value)
        return playback
    }

    @Test fun changingStationWhileConnectingPreventsLatePlay() = runTest {
        val playback = DlnaPlayback(this, renderer, { now }, this)
        renderer.delayAction = "Load A"
        playback.connect(device, station, true) { error("Stale connection") }
        runCurrent()
        playback.cancelTransfer()
        renderer.release.complete(Unit)
        runCurrent()
        assertNull(playback.connecting.value)
        assertNull(playback.connected.value)
        assertEquals(listOf("Load A"), renderer.actions)
    }

    @Test fun dismissDuringPlayStopsRendererBeforeReconnecting() = runTest {
        val playback = DlnaPlayback(this, renderer, { now }, this)
        renderer.delayAction = "Play"
        playback.connect(device, station, true) { error("Stale connection") }
        runCurrent()
        playback.cancelTransfer()
        playback.connect(device, station.copy(name = "B"), true) { it.getOrThrow() }
        runCurrent()
        renderer.release.complete(Unit)
        runCurrent()
        assertEquals(listOf("Load A", "Play", "Stop", "Load B", "Play"), renderer.actions)
        assertEquals(device, playback.connected.value)
    }

    @Test fun onlyNewestStationPlaysAfterSlowLoad() = runTest {
        val playback = connected()
        renderer.delayAction = "Load B"
        playback.load(station.copy(name = "B"), true) { throw it }
        runCurrent()
        playback.load(station.copy(name = "C"), true) { throw it }
        renderer.release.complete(Unit)
        runCurrent()
        assertEquals(listOf("Load A", "Play", "Load B", "Load C", "Play"), renderer.actions)
    }

    @Test fun exitReturnsImmediatelyAndStopSurvivesOwnerCancellation() = runTest {
        val owner = CoroutineScope(StandardTestDispatcher(testScheduler))
        val playback = connected(owner)
        renderer.delayAction = "Stop"
        playback.disconnect()
        owner.cancel()
        runCurrent()
        assertNull(playback.connected.value)
        assertEquals("Stop", renderer.actions.last())
        assertFalse(renderer.release.isCompleted)
        renderer.release.complete(Unit)
    }

    @Test fun newStationCancelsPendingLocalRestore() = runTest {
        val playback = connected()
        renderer.delayAction = "Stop"
        playback.disconnect { error("Overwrote new selection") }
        runCurrent()
        assertTrue(playback.restoringLocal)
        playback.cancelTransfer()
        renderer.release.complete(Unit)
        runCurrent()
        assertFalse(playback.restoringLocal)
    }

    @Test fun stopDuringDisconnectDoesNotRestartStation() = runTest {
        val playback = connected()
        renderer.delayAction = "Stop"
        playback.disconnect { error("Restarted after Stop") }
        runCurrent()
        playback.disconnect()
        renderer.release.complete(Unit)
        runCurrent()
        assertEquals(listOf("Load A", "Play", "Stop"), renderer.actions)
    }

    @Test fun normalDisconnectRestoresOnceAfterStop() = runTest {
        val playback = connected()
        renderer.delayAction = "Stop"
        var restores = 0
        playback.disconnect { restores++ }
        runCurrent()
        assertEquals(0, restores)
        renderer.release.complete(Unit)
        runCurrent()
        assertEquals(1, restores)
    }

    @Test fun clockIgnoresPausedTimeAndResetsOnStationChangeAndStop() = runTest {
        val playback = connected()
        now = 3400
        playback.setPlaying(false, station) { throw it }
        runCurrent()
        now = 8400
        assertEquals(3400L, playback.elapsedMs)
        playback.setPlaying(true, station) { throw it }
        runCurrent()
        now = 9400
        assertEquals(4400L, playback.elapsedMs)
        playback.load(station.copy(name = "B"), true) { throw it }
        runCurrent()
        now = 10400
        assertEquals(1000L, playback.elapsedMs)
        playback.disconnect()
        assertEquals(0L, playback.elapsedMs)
    }
}
