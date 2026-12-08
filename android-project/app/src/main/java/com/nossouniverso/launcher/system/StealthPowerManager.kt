package com.nossouniverso.launcher.system

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import androidx.core.content.ContextCompat
import java.util.concurrent.CopyOnWriteArraySet

data class StealthPowerState(
    val isStealthActive: Boolean = false,
    val batteryPercent: Int = 100,
    val isCharging: Boolean = false,
    val isSystemPowerSave: Boolean = false,
    val temperatureC: Float? = null
)

/**
 * Central monitor for Low-Power Stealth Mode:
 * - Observes Intent.ACTION_BATTERY_CHANGED & PowerManager.ACTION_POWER_SAVE_MODE_CHANGED
 * - Activates automatically when unplugged battery drops below 20% OR Android Power Save Mode is active
 * - Restores full GPU/shader power immediately when a charger is connected or charge recovers >= 20% (with Power Save off)
 */
class StealthPowerManager(context: Context) {

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val powerManager = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
    private val batteryManager = appContext.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
    private val listeners = CopyOnWriteArraySet<(StealthPowerState) -> Unit>()

    @Volatile
    var currentState: StealthPowerState = StealthPowerState()
        private set

    private var lastPercent: Int = 100
    private var lastCharging: Boolean = false
    private var lastTempC: Float? = null
    private var receiverRegistered: Boolean = false

    private val powerReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_BATTERY_CHANGED -> {
                    extractBatteryExtras(intent)
                    recomputeAndDispatch()
                }
                PowerManager.ACTION_POWER_SAVE_MODE_CHANGED -> {
                    recomputeAndDispatch()
                }
            }
        }
    }

    init {
        registerReceivers()
        refreshState()
    }

    fun addListener(
        notifyImmediately: Boolean = true,
        listener: (StealthPowerState) -> Unit
    ) {
        listeners.add(listener)
        if (notifyImmediately) {
            val snapshot = currentState
            if (Looper.myLooper() == Looper.getMainLooper()) {
                listener(snapshot)
            } else {
                mainHandler.post { listener(currentState) }
            }
        }
    }

    fun removeListener(listener: (StealthPowerState) -> Unit) {
        listeners.remove(listener)
    }

    fun refreshState() {
        val stickyBattery = try {
            appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        } catch (_: Exception) {
            null
        }
        if (stickyBattery != null) {
            extractBatteryExtras(stickyBattery)
        } else {
            val cap = batteryManager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            if (cap != null && cap in 0..100) {
                lastPercent = cap
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && batteryManager != null) {
                lastCharging = batteryManager.isCharging
            }
        }
        recomputeAndDispatch()
    }

    private fun registerReceivers() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
        }
        try {
            ContextCompat.registerReceiver(
                appContext,
                powerReceiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED
            )
            receiverRegistered = true
        } catch (_: Exception) {
            try {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                appContext.registerReceiver(powerReceiver, filter)
                receiverRegistered = true
            } catch (_: Exception) {
                receiverRegistered = false
            }
        }
    }

    private fun extractBatteryExtras(intent: Intent) {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        if (level >= 0 && scale > 0) {
            lastPercent = ((level * 100f) / scale).toInt().coerceIn(0, 100)
        }
        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        lastCharging = plugged > 0 ||
            status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val tempTenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1)
        if (tempTenths > 0) {
            lastTempC = tempTenths / 10f
        }
    }

    private fun recomputeAndDispatch() {
        val sysPowerSave = try {
            powerManager?.isPowerSaveMode == true
        } catch (_: Exception) {
            false
        }
        val lowCharge = lastPercent < LOW_BATTERY_THRESHOLD_PERCENT && !lastCharging
        val stealthActive = !lastCharging && (lowCharge || sysPowerSave)
        val next = StealthPowerState(
            isStealthActive = stealthActive,
            batteryPercent = lastPercent,
            isCharging = lastCharging,
            isSystemPowerSave = sysPowerSave,
            temperatureC = lastTempC
        )
        if (next != currentState) {
            currentState = next
            if (Looper.myLooper() == Looper.getMainLooper()) {
                listeners.forEach { it(next) }
            } else {
                mainHandler.post {
                    val latest = currentState
                    listeners.forEach { it(latest) }
                }
            }
        }
    }

    companion object {
        const val LOW_BATTERY_THRESHOLD_PERCENT = 20
    }
}
