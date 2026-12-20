package com.countrycompass.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.countrycompass.app.data.AtlasData
import com.countrycompass.app.data.AtlasRepository
import com.countrycompass.app.update.AppUpdate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface AtlasState {
    data object Loading : AtlasState
    data class Ready(val data: AtlasData) : AtlasState
    data class Failed(val message: String) : AtlasState
}

class AtlasViewModel(app: Application) : AndroidViewModel(app) {
    private val _state = MutableStateFlow<AtlasState>(AtlasState.Loading)
    val state: StateFlow<AtlasState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            _state.value = try {
                AtlasState.Ready(AtlasRepository.load(getApplication<Application>().assets))
            } catch (e: Exception) {
                AtlasState.Failed(e.message ?: e::class.java.simpleName)
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            AppUpdate.checkOnStart(getApplication())
        }
    }
}
