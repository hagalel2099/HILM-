package com.nossouniverso.launcher.system

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import java.util.concurrent.CopyOnWriteArraySet

data class StealthPowerState(
    val isStealthActive: Boolean = false,
    val batteryPercent: Int = 100,
    val isCharging: Boolean = false,
    val temperatureC: Float? = null
)

/**
 * Central monitor for ECO Mode:
 * - Observes Intent.ACTION_BATTERY_CHANGED exclusively
 * - Activates automatically when battery drops below 20% and is not charging
 * - Restores full grid icon effects immediately when charging starts or charge reaches >= 20%
 */
class StealthPowerManager(context: Context) {

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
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
            if (intent?.action == Intent.ACTION_BATTERY_CHANGED) {
                extractBatteryExtras(intent)
                recomputeAndDispatch()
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
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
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
        val stealthActive = lastPercent < LOW_BATTERY_THRESHOLD_PERCENT && !lastCharging
        val next = StealthPowerState(
            isStealthActive = stealthActive,
            batteryPercent = lastPercent,
            isCharging = lastCharging,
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
