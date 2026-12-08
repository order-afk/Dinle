package app.dinle.playback

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import app.dinle.playback.ResourceGovernor.Signals
import app.dinle.playback.ResourceGovernor.Thermal

/**
 * §3.5 sources for [ResourceGovernor]: the thermal status listener (API 29+; below that the governor runs on the
 * runway rule alone, and without the headroom forecast below API 30), power-save mode, and the sticky battery
 * broadcast. Registered by PlaybackService for its lifetime.
 */
class DeviceSignals(private val context: Context, private val governor: ResourceGovernor) {
    private val power: PowerManager = context.getSystemService(PowerManager::class.java)
    private var thermal = Thermal.NONE
    private var batteryPercent = 100
    private var charging = false
    private var thermalListener: Any? = null // PowerManager.OnThermalStatusChangedListener, API 29+
    private var registered = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_BATTERY_CHANGED) readBattery(intent)
            push()
        }
    }

    fun start() {
        if (registered) return
        registered = true
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
        }
        // Sticky: the current battery state arrives with the registration.
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)?.let(::readBattery)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) startThermal()
        push()
    }

    fun stop() {
        if (!registered) return
        registered = false
        context.unregisterReceiver(receiver)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) stopThermal()
    }

    /** `getThermalHeadroom(10)`: the forecast 10 s ahead, 1.0 = throttling. API 30+. */
    fun headroom(): Float? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) power.getThermalHeadroom(HEADROOM_FORECAST_S) else null

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun startThermal() {
        thermal = fold(power.currentThermalStatus)
        val listener = PowerManager.OnThermalStatusChangedListener { status ->
            thermal = fold(status)
            push()
        }
        power.addThermalStatusListener(ContextCompat.getMainExecutor(context), listener)
        thermalListener = listener
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun stopThermal() {
        (thermalListener as? PowerManager.OnThermalStatusChangedListener)?.let(power::removeThermalStatusListener)
        thermalListener = null
    }

    private fun readBattery(intent: Intent) {
        percent(intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1), intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1))
            ?.let { batteryPercent = it }
        charging = onPower(intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1))
    }

    private fun push() {
        governor.onSignals(Signals(thermal, power.isPowerSaveMode, batteryPercent, charging))
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun fold(status: Int): Thermal = when {
        status >= PowerManager.THERMAL_STATUS_CRITICAL -> Thermal.CRITICAL // EMERGENCY and SHUTDOWN included
        status == PowerManager.THERMAL_STATUS_SEVERE -> Thermal.SEVERE
        status == PowerManager.THERMAL_STATUS_MODERATE -> Thermal.MODERATE
        status == PowerManager.THERMAL_STATUS_LIGHT -> Thermal.LIGHT
        else -> Thermal.NONE
    }

    companion object {
        private const val HEADROOM_FORECAST_S = 10

        fun percent(level: Int, scale: Int): Int? = if (level >= 0 && scale > 0) level * 100 / scale else null

        /**
         * "Charging" for the governor means "on external power", read from EXTRA_PLUGGED (AC, USB, wireless, dock).
         * EXTRA_STATUS is not used: it can stay CHARGING or FULL after the cable is pulled (and after
         * `dumpsys battery unplug`, which only clears the plug sources), which hid a low battery from the governor.
         * -1 (extra missing) counts as on battery.
         */
        fun onPower(plugged: Int): Boolean = plugged > 0
    }
}
