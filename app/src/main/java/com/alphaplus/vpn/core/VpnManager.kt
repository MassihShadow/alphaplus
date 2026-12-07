package com.alphaplus.vpn.core

import android.content.Context
import android.content.Intent
import com.alphaplus.vpn.model.Profile
import com.alphaplus.vpn.model.VpnState
import com.alphaplus.vpn.model.VpnUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

object VpnManager {

    private val _state = MutableStateFlow(VpnUiState())
    val state: StateFlow<VpnUiState> = _state

    fun update(fn: (VpnUiState) -> VpnUiState) {
        val cur = _state.value
        _state.value = fn(cur)
    }

    fun setState(s: VpnState, remark: String = _state.value.remark, mode: String = _state.value.mode) {
        _state.value = _state.value.copy(state = s, remark = remark, mode = mode)
    }

    fun setMessage(msg: String?) {
        _state.value = _state.value.copy(message = msg)
    }

    fun prepareIntent(ctx: Context): Intent? = android.net.VpnService.prepare(ctx)

    fun connect(ctx: Context, profile: Profile) {
        update { it.copy(remark = profile.remark, message = null) }
        AlphaVpnService.start(ctx, profile.id)
    }

    fun disconnect(ctx: Context) {
        AlphaVpnService.stop(ctx)
    }
}
