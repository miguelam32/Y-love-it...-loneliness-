package com.agupta07505.smartisland.util

/**
 * Decides whether the Wi-Fi hotspot is on from the signals a phone gives. None of them is reliable on every ROM, so
 * they are asked in order of trust. Not thread-safe: the monitor calls it from one coroutine scope.
 */
internal class HotspotSignals {
    /** WifiManager.isWifiApEnabled has said "on" at least once, so its "off" can be believed too. */
    private var flagWorks = false

    /** Last state from the WIFI_AP_STATE_CHANGED broadcast; null until one says on or off. */
    private var broadcastOn: Boolean? = null

    fun onApState(state: Int) {
        when (state) {
            AP_ENABLED -> broadcastOn = true
            AP_DISABLING, AP_DISABLED, AP_FAILED -> broadcastOn = false
            // Enabling: wait for the outcome, and do not keep an old "off" against it.
            else -> broadcastOn = null
        }
    }

    /**
     * True = on, false = off.
     * @param flag WifiManager.isWifiApEnabled, null when the call is blocked
     * @param apInterfaceUp an access point interface has an address. Some phones leave it up after the hotspot is
     * switched off, so it only counts while nothing better has answered.
     */
    fun isOn(flag: Boolean?, apInterfaceUp: Boolean): Boolean {
        if (flag == true) {
            flagWorks = true
            return true
        }
        if (flag == false && flagWorks) return false
        broadcastOn?.let { return it }
        return apInterfaceUp
    }

    /** "Off" comes from the system itself, not just from seeing nothing: enough to drop a stale notification card. */
    fun isSurelyOff(flag: Boolean?): Boolean = flag != true && ((flag == false && flagWorks) || broadcastOn == false)

    companion object {
        const val AP_DISABLING = 10
        const val AP_DISABLED = 11
        const val AP_ENABLED = 13
        const val AP_FAILED = 14
    }
}
