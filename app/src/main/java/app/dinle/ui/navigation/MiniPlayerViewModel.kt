package app.dinle.ui.navigation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.dinle.core.model.Book
import app.dinle.core.tts.PlaybackController
import app.dinle.core.tts.PlaybackStatus
import app.dinle.ui.common.MiniPlayerItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/** v1.1 T2: the mini-player's book while a playback session exists (playing or paused), else null. */
class MiniPlayerViewModel(private val controller: PlaybackController, books: Flow<List<Book>>) : ViewModel() {
    val item: StateFlow<MiniPlayerItem?> = combine(controller.state, books) { player, list ->
        val id = player.bookId?.takeIf { player.status in SESSION } ?: return@combine null
        list.firstOrNull { it.id == id }?.let { MiniPlayerItem(it, playing = player.status != PlaybackStatus.PAUSED) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Resume when paused; otherwise pause. Never starts a new run: that needs the reader's viewport. */
    fun playPause() {
        if (controller.state.value.status == PlaybackStatus.PAUSED) controller.resume() else controller.pause()
    }

    private companion object {
        val SESSION = setOf(PlaybackStatus.PREPARING, PlaybackStatus.PLAYING, PlaybackStatus.BUFFERING, PlaybackStatus.PAUSED)
    }
}
