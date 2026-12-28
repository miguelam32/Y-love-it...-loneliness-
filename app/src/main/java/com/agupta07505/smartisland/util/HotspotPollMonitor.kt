package com.agupta07505.smartisland.util

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.wifi.WifiManager
import androidx.core.content.ContextCompat
import com.agupta07505.smartisland.data.INotificationRepository
import com.agupta07505.smartisland.model.IslandMode
import com.agupta07505.smartisland.model.IslandNotification
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.Collections
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Hotspot detection for ROMs that never post a tethering notification (ZTE/Nubia MyOS). Listens to the access point
 * broadcast and polls as a safety net (see [HotspotSignals]). Posts and removes a synthetic Hotspot card.
 */
class HotspotPollMonitor(
    private val context: Context,
    private val scope: CoroutineScope,
    private val repository: INotificationRepository,
    private val enabled: () -> Boolean
) {
    private var job: Job? = null
    private val signals = HotspotSignals()
    private var receiverRegistered = false
    private var lastLogged: String? = null

    private val apReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            val state = intent.getIntExtra("wifi_state", -1)
            if (state < 0) return
            signals.onApState(state)
            AppLogRecorder.i(TAG, "AP broadcast state=$state")
            check()
        }
    }

    fun start() {
        if (job?.isActive == true) return
        if (!receiverRegistered) {
            runCatchingLogged(TAG, "AP state receiver failed") {
                // Sent by the system, so the receiver has to be exported.
                ContextCompat.registerReceiver(
                    context, apReceiver, IntentFilter(AP_STATE_ACTION), ContextCompat.RECEIVER_EXPORTED
                )
                receiverRegistered = true
            }
        }
        job = scope.launch {
            while (true) {
                check()
                delay(POLL_MS)
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        if (receiverRegistered) {
            runCatchingLogged(TAG, "AP state receiver release failed") { context.unregisterReceiver(apReceiver) }
            receiverRegistered = false
        }
        clearCard()
    }

    /** One look. A failure only loses this look: it must never stop the loop, or the card would stay for ever. */
    private fun check() {
        runCatchingLogged(TAG, "Hotspot check failed") {
            if (!enabled()) {
                clearCard()
                return@runCatchingLogged
            }
            val flag = apFlag()
            val iface = apInterface(flag)
            val on = signals.isOn(flag, iface != null)
            val summary = "on=$on flag=$flag interface=$iface"
            if (summary != lastLogged) {
                lastLogged = summary
                AppLogRecorder.i(TAG, summary)
            }
            if (!on && signals.isSurelyOff(flag)) dropStaleSystemCards()
            val cards = repository.notifications.value
            val realCard = cards.any { it.mode == IslandMode.Hotspot && it.key != KEY }
            val ownCard = cards.any { it.key == KEY }
            if (!on || realCard) {
                // By what is on the island, not by what this object remembers posting: a card left by an earlier
                // service instance goes too.
                if (ownCard) clearCard()
            } else if (!ownCard) {
                repository.postNotification(
                    IslandNotification(
                        key = KEY,
                        packageName = "android",
                        appName = "Hotspot",
                        title = "Hotspot active",
                        text = "Sharing mobile data",
                        timeMillis = System.currentTimeMillis(),
                        category = "hotspot_poll",
                        mode = IslandMode.Hotspot
                    )
                )
            }
        }
    }

    /** The system's own hotspot notification can outlive the hotspot. USB and Bluetooth tethering are another matter. */
    private fun dropStaleSystemCards() {
        repository.notifications.value
            .filter { it.mode == IslandMode.Hotspot && it.key != KEY }
            .filterNot { OTHER_TETHERING.containsMatchIn("${it.title} ${it.text}") }
            .forEach { repository.removeNotification(it.key) }
    }

    private fun apFlag(): Boolean? = runCatching {
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        WifiManager::class.java.getMethod("isWifiApEnabled").invoke(wifi) as Boolean
    }.getOrNull()

    private fun apInterface(flag: Boolean?): String? = runCatching {
        val all = NetworkInterface.getNetworkInterfaces()?.let { Collections.list(it) }.orEmpty()
        all.firstOrNull { ni ->
            ni.isUp && !ni.isLoopback && (if (flag == null) AP_NAMES else AP_STRICT).matches(ni.name) &&
                Collections.list(ni.inetAddresses).any { it is Inet4Address && (it.address[3].toInt() and 0xFF) == 1 }
        }?.name
    }.getOrNull()

    private fun clearCard() = repository.removeNotification(KEY)

    companion object {
        private const val TAG = "HotspotPollMonitor"
        const val KEY = "system_hotspot_poll"
        private const val AP_STATE_ACTION = "android.net.wifi.WIFI_AP_STATE_CHANGED"
        private const val POLL_MS = 2_000L
        private val AP_STRICT = Regex("^(ap\\d+|swlan\\d+|softap\\d+)$")
        private val AP_NAMES = Regex("^(ap\\d+|swlan\\d+|softap\\d+|wlan[1-9]\\d*)$")
        private val OTHER_TETHERING = Regex("usb|bluetooth|ethernet", RegexOption.IGNORE_CASE)
    }
}
