package com.lyricnotify.app.data

import com.lyricnotify.app.lyrics.LiveLyricState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

object LiveLyricStateStore {
    private val _state = MutableStateFlow(LiveLyricState())
    val state: StateFlow<LiveLyricState> = _state.asStateFlow()

    fun update(transform: (LiveLyricState) -> LiveLyricState) {
        _state.update(transform)
    }
}
