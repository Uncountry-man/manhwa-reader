package com.rungo.manhwa.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Se há internet de verdade (rede com acesso validado pelo sistema).
 * Sem internet o app mostra só o que foi baixado.
 */
class Connectivity(context: Context) {
    private val cm = context.getSystemService(ConnectivityManager::class.java)

    private val _online = MutableStateFlow(check())
    val online: StateFlow<Boolean> = _online.asStateFlow()

    init {
        runCatching {
            cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    _online.value = caps.hasInternet()
                }

                override fun onLost(network: Network) {
                    _online.value = check()
                }

                override fun onUnavailable() {
                    _online.value = false
                }
            })
        }
    }

    private fun check(): Boolean = runCatching {
        cm.getNetworkCapabilities(cm.activeNetwork)?.hasInternet() == true
    }.getOrDefault(true)

    private fun NetworkCapabilities.hasInternet() =
        hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
}
