package com.toxa.pureradio.dlna

import com.toxa.pureradio.data.model.Station
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal interface DlnaTransport {
    suspend fun setAvTransportUri(device: DlnaDevice, station: Station): Result<Unit>
    suspend fun play(device: DlnaDevice): Result<Unit>
    suspend fun pause(device: DlnaDevice): Result<Unit>
    suspend fun stop(device: DlnaDevice): Result<Unit>
}

/**
 * Called on the main thread. Queue commands before the transport switches to IO, so
 * even a slow, non-cancellable HTTP request can't overtake a later Stop or station.
 */
internal class DlnaPlayback(
    private val scope: CoroutineScope,
    private val transport: DlnaTransport,
    private val now: () -> Long,
    // Stop must survive Activity teardown, including closing the app from PiP.
    private val cleanupScope: CoroutineScope = CoroutineScope(Dispatchers.Main.immediate)
) {
    private val mutex = Mutex()
    private val connectingDevice = MutableStateFlow<DlnaDevice?>(null)
    private val connectedDevice = MutableStateFlow<DlnaDevice?>(null)
    val connecting: StateFlow<DlnaDevice?> = connectingDevice
    val connected: StateFlow<DlnaDevice?> = connectedDevice
    private var transfer: Job? = null
    val restoringLocal: Boolean
        get() = connected.value == null && connecting.value == null && transfer?.isActive == true
    private var startingDevice: DlnaDevice? = null
    private var stationJob: Job? = null
    private var toggleJob: Job? = null
    private var elapsed = 0L
    private var startedAt: Long? = null

    // Live streams often have no UPnP relative position. Count confirmed playing time.
    val elapsedMs: Long get() = elapsed + (startedAt?.let { now() - it } ?: 0L)

    private fun resetClock(playing: Boolean) {
        elapsed = 0L
        startedAt = if (playing) now() else null
    }

    private fun enqueueStop(device: DlnaDevice) = cleanupScope.launch {
        mutex.withLock { transport.stop(device) }
    }

    fun cancelTransfer() {
        transfer?.cancel()
        transfer = null
        connectingDevice.value = null
        // A Play already sent to the renderer can succeed after cancellation.
        startingDevice?.let { enqueueStop(it) }
        startingDevice = null
    }

    fun connect(device: DlnaDevice, station: Station?, play: Boolean, done: (Result<Unit>) -> Unit) {
        if (connecting.value != null || connected.value?.id == device.id) return
        cancelTransfer()
        connectingDevice.value = device
        transfer = scope.launch {
            val result = mutex.withLock {
                if (station == null) return@withLock Result.success(Unit)
                val loaded = transport.setAvTransportUri(device, station)
                ensureActive()
                if (loaded.isFailure || !play) return@withLock loaded
                startingDevice = device
                transport.play(device)
            }
            ensureActive()
            connectingDevice.value = null
            startingDevice = null
            if (result.isSuccess) {
                connected.value?.let { enqueueStop(it) }
                connectedDevice.value = device
                resetClock(station != null && play)
            }
            done(result)
        }
    }

    fun load(station: Station, play: Boolean, failed: (Throwable) -> Unit) {
        val device = connected.value ?: return
        cancelTransfer()
        stationJob?.cancel()
        toggleJob?.cancel()
        resetClock(false)
        stationJob = scope.launch {
            val result = mutex.withLock {
                val loaded = transport.setAvTransportUri(device, station)
                ensureActive()
                if (loaded.isSuccess && play) transport.play(device) else loaded
            }
            ensureActive()
            resetClock(result.isSuccess && play)
            result.onFailure(failed)
        }
    }

    fun setPlaying(play: Boolean, station: Station?, failed: (Throwable) -> Unit) {
        val device = connected.value ?: return
        cancelTransfer()
        toggleJob?.cancel()
        toggleJob = scope.launch {
            val result = mutex.withLock {
                if (!play) return@withLock transport.pause(device)
                val resumed = transport.play(device)
                ensureActive()
                if (resumed.isSuccess || station == null) return@withLock resumed
                val loaded = transport.setAvTransportUri(device, station)
                ensureActive()
                if (loaded.isSuccess) transport.play(device) else loaded
            }
            ensureActive()
            if (result.isSuccess) {
                elapsed = elapsedMs
                startedAt = if (play) now() else null
            } else {
                result.onFailure(failed)
            }
        }
    }

    fun disconnect(restoreLocal: (() -> Unit)? = null) {
        cancelTransfer()
        stationJob?.cancel()
        toggleJob?.cancel()
        val device = connected.value ?: return
        connectedDevice.value = null
        resetClock(false)
        val stop = enqueueStop(device)
        if (restoreLocal != null) {
            // Only the continuation is cancelled by a newer user action. Stop still runs.
            transfer = scope.launch {
                stop.join()
                ensureActive()
                transfer = null
                restoreLocal()
            }
        }
    }
}
