package local.mediahub.watchtower.ui.state

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import local.mediahub.watchtower.data.NetResult
import local.mediahub.watchtower.domain.BuildsResponse
import local.mediahub.watchtower.domain.DiscoveryResponse
import local.mediahub.watchtower.domain.ItemsResponse
import local.mediahub.watchtower.domain.LogsResponse
import local.mediahub.watchtower.domain.NetworkInfo

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Content<T>(val data: T, val staleAgeMs: Long = 0) : UiState<T> {
        val offline: Boolean get() = staleAgeMs > 0
    }
    data class Empty(val title: String, val message: String, val action: String? = null) : UiState<Nothing>
    data class Error(val message: String, val diagnosticId: String, val status: Int = 0) : UiState<Nothing> {
        val isNetwork: Boolean get() = status == 0
    }
}

/** Small state holder that turns a suspend read into a UiState flow. */
class Loadable<T>(private val block: suspend () -> NetResult<T>, private val isEmpty: (T) -> Boolean = ::defaultIsEmpty) {
    private val _state = MutableStateFlow<UiState<T>>(UiState.Loading)
    val state: StateFlow<UiState<T>> = _state.asStateFlow()

    var lastLoadedAt: Long = 0
        private set

    suspend fun load() {
        if (_state.value is UiState.Content && System.currentTimeMillis() - lastLoadedAt < 1500) return
        _state.value = UiState.Loading
        apply(block())
    }

    /** Refresh without dropping the current content (keeps the screen stable). */
    suspend fun refresh() {
        apply(block())
    }

    private fun apply(res: NetResult<T>) {
        _state.value = when (res) {
            is NetResult.Ok -> {
                lastLoadedAt = System.currentTimeMillis()
                if (isEmpty(res.value)) UiState.Empty("Nothing here yet", "There is nothing to show right now.")
                else UiState.Content(res.value, res.staleAgeMs)
            }
            is NetResult.Err -> UiState.Error(res.message, res.diagnosticId, res.status)
        }
    }
}

/**
 * Default emptiness rule: a list-shaped response with no rows is empty, not a
 * blank Content screen. Screens with a bespoke notion of "empty" pass their own.
 */
private fun defaultIsEmpty(value: Any?): Boolean = when (value) {
    is ItemsResponse -> value.items.isEmpty()
    is LogsResponse -> value.lines.isEmpty()
    is BuildsResponse -> value.tv.isEmpty() && value.mobile.isEmpty()
    is DiscoveryResponse -> value.feeds.isEmpty()
    is NetworkInfo -> value.interfaces.isEmpty() && value.peers.isEmpty()
    else -> false
}
