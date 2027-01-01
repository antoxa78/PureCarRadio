package com.toxa.pureradio.ui.viewmodel

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class StationRequestsTest {
    @Test fun duplicateScrollCannotHideOldPageFromCancellation() = runTest {
        val requests = StationRequests()
        val response = CompletableDeferred<Unit>()
        val rows = mutableListOf<String>()
        requests.loadPage(this) {
            withContext(NonCancellable) { response.await() }
            ensureActive()
            rows.add("stale")
        }
        runCurrent()
        requests.loadPage(this) { error("Duplicate request") }
        assertTrue(requests.cancelSearch())
        requests.loadPage(this) { rows.add("new") }
        runCurrent()
        response.complete(Unit)
        runCurrent()
        assertEquals(listOf("new"), rows)
    }

    @Test fun clearCancelsDebounceFirstPageAndPagination() = runTest {
        val requests = StationRequests()
        requests.debounce = launch { error("Debounce survived clear") }
        requests.search = launch { error("Search survived clear") }
        requests.loadPage(this) { error("Pagination survived clear") }
        assertTrue(requests.cancelSearch())
        runCurrent()
        assertFalse(requests.cancelSearch())
    }
}
