package com.ellenox.calendaralarm.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import com.ellenox.calendaralarm.application.PreviewAction
import com.ellenox.calendaralarm.application.PreviewState
import com.ellenox.calendaralarm.application.reduce

class PreviewViewModel : ViewModel() {
    var state by mutableStateOf(PreviewState())
        private set

    fun dispatch(action: PreviewAction) {
        state = reduce(state, action)
    }
}
