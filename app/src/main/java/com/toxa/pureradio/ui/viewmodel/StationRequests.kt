package com.toxa.pureradio.ui.viewmodel

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** The next page belongs to the same search as the first page and its debounce. */
internal class StationRequests {
    var debounce: Job? = null
    var search: Job? = null
    var page: Job? = null
        private set

    fun loadPage(scope: CoroutineScope, block: suspend CoroutineScope.() -> Unit) {
        if (page?.isActive == true) return
        page = scope.launch(block = block)
    }

    fun cancelSearch(): Boolean {
        val running = debounce?.isActive == true || search?.isActive == true || page?.isActive == true
        debounce?.cancel()
        search?.cancel()
        page?.cancel()
        debounce = null
        search = null
        page = null
        return running
    }
}
