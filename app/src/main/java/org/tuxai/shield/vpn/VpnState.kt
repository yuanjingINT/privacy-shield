package org.tuxai.shield.vpn

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.tuxai.shield.data.ProtectionTier

sealed interface ProtectionState {
    data object Off : ProtectionState
    data object Preparing : ProtectionState
    data class Running(val tier: ProtectionTier) : ProtectionState
    data class Failed(val message: String) : ProtectionState
}

object VpnState {
    private val _state = MutableStateFlow<ProtectionState>(ProtectionState.Off)
    val state: StateFlow<ProtectionState> = _state.asStateFlow()

    private val _blocked = MutableStateFlow(0L)
    val blocked: StateFlow<Long> = _blocked.asStateFlow()

    fun set(value: ProtectionState) {
        _state.value = value
    }

    fun fail(message: String) {
        _state.value = ProtectionState.Failed(message)
    }

    fun onBlocked() {
        _blocked.value += 1
    }

    fun resetSession() {
        _blocked.value = 0
    }
}
