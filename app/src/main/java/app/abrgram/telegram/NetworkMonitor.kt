package app.abrgram.telegram

import android.content.Context
import android.net.*
import org.drinkless.tdlib.TdApi

/** Default-network changes matter even when Wi-Fi is replaced by another Wi-Fi network or a VPN. */
class NetworkMonitor(context: Context, private val changed: (TdApi.NetworkType) -> Unit) {
    private val manager = context.getSystemService(ConnectivityManager::class.java)
    private var signature: Pair<Network?, String>? = null
    private val callback = object: ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) { refresh() }
        override fun onLost(network: Network) { refresh() }
        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) { refresh() }
    }
    init { manager.registerDefaultNetworkCallback(callback) }
    @Synchronized fun refresh(force: Boolean = false) {
        val network = manager.activeNetwork
        val capabilities = network?.let(manager::getNetworkCapabilities)
        val type = when {
            network == null -> TdApi.NetworkTypeNone()
            capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true -> TdApi.NetworkTypeWiFi()
            capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true -> TdApi.NetworkTypeMobile()
            else -> TdApi.NetworkTypeOther()
        }
        val next = network to type.javaClass.name
        if(force || next != signature) { signature = next; changed(type) }
    }
}
