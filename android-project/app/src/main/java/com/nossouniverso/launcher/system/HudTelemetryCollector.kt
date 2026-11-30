package com.nossouniverso.launcher.system

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.TrafficStats
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.StatFs
import android.os.SystemClock
import android.view.WindowManager
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

data class HudTelemetrySnapshot(
    val ramUsedBytes: Long,
    val ramTotalBytes: Long,
    val ramPercent: Int,
    val lowMemory: Boolean,
    val storageUsedBytes: Long,
    val storageTotalBytes: Long,
    val storageFreeBytes: Long,
    val storagePercent: Int,
    val batteryPercent: Int,
    val batteryCharging: Boolean,
    val batteryPlugLabel: String,
    val batteryTempC: Float?,
    val batteryVoltageMv: Int?,
    val batteryCurrentMa: Int?,
    val thermalStatusLabel: String,
    val thermalElevated: Boolean,
    val cpuCores: Int,
    val cpuAvgFreqMhz: Int?,
    val cpuMaxFreqMhz: Int?,
    val cpuClockPercent: Int?,
    val networkLabel: String,
    val downstreamMbps: Int?,
    val totalRxBytes: Long?,
    val totalTxBytes: Long?,
    val rxBytesPerSec: Long?,
    val txBytesPerSec: Long?,
    val refreshRateHz: Int,
    val uptimeMs: Long,
    val androidVersionLabel: String
)

class HudTelemetryCollector(private val context: Context) {

    private var lastSampleTimeMs: Long = 0L
    private var lastRxBytes: Long = -1L
    private var lastTxBytes: Long = -1L

    fun resetTrafficBaseline() {
        lastSampleTimeMs = 0L
        lastRxBytes = -1L
        lastTxBytes = -1L
    }

    fun collect(): HudTelemetrySnapshot {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        if (am != null) {
            am.getMemoryInfo(memInfo)
        }
        val ramTotal = memInfo.totalMem.coerceAtLeast(1L)
        val ramAvail = memInfo.availMem.coerceIn(0L, ramTotal)
        val ramUsed = (ramTotal - ramAvail).coerceAtLeast(0L)
        val ramPct = ((ramUsed * 100.0) / ramTotal).roundToInt().coerceIn(0, 100)

        val (storageUsed, storageTotal, storageFree, storagePct) = readInternalStorage()
        val battery = readBatteryInfo()
        val (thermalLabel, thermalElevated) = readThermalStatus()
        val (cores, avgMhz, maxMhz, clockPct) = readCpuClockInfo()
        val (networkLabel, downMbps) = readNetworkState()

        val nowMs = SystemClock.elapsedRealtime()
        val rawRx = TrafficStats.getTotalRxBytes()
        val rawTx = TrafficStats.getTotalTxBytes()
        val validRx = if (rawRx != TrafficStats.UNSUPPORTED.toLong() && rawRx >= 0L) rawRx else null
        val validTx = if (rawTx != TrafficStats.UNSUPPORTED.toLong() && rawTx >= 0L) rawTx else null

        var rxRate: Long? = null
        var txRate: Long? = null
        if (validRx != null && validTx != null && lastSampleTimeMs > 0L &&
            lastRxBytes >= 0L && lastTxBytes >= 0L
        ) {
            val dtMs = nowMs - lastSampleTimeMs
            if (dtMs >= 400L) {
                rxRate = ((validRx - lastRxBytes).coerceAtLeast(0L) * 1000L) / dtMs
                txRate = ((validTx - lastTxBytes).coerceAtLeast(0L) * 1000L) / dtMs
            }
        }
        if (validRx != null && validTx != null) {
            lastSampleTimeMs = nowMs
            lastRxBytes = validRx
            lastTxBytes = validTx
        }

        return HudTelemetrySnapshot(
            ramUsedBytes = ramUsed,
            ramTotalBytes = ramTotal,
            ramPercent = ramPct,
            lowMemory = memInfo.lowMemory,
            storageUsedBytes = storageUsed,
            storageTotalBytes = storageTotal,
            storageFreeBytes = storageFree,
            storagePercent = storagePct,
            batteryPercent = battery.percent,
            batteryCharging = battery.charging,
            batteryPlugLabel = battery.plugLabel,
            batteryTempC = battery.tempC,
            batteryVoltageMv = battery.voltageMv,
            batteryCurrentMa = battery.currentMa,
            thermalStatusLabel = thermalLabel,
            thermalElevated = thermalElevated,
            cpuCores = cores,
            cpuAvgFreqMhz = avgMhz,
            cpuMaxFreqMhz = maxMhz,
            cpuClockPercent = clockPct,
            networkLabel = networkLabel,
            downstreamMbps = downMbps,
            totalRxBytes = validRx,
            totalTxBytes = validTx,
            rxBytesPerSec = rxRate,
            txBytesPerSec = txRate,
            refreshRateHz = readDisplayRefreshRateHz(),
            uptimeMs = nowMs,
            androidVersionLabel = "${Build.MODEL} · Android ${Build.VERSION.RELEASE}"
        )
    }

    private data class StorageTuple(
        val used: Long,
        val total: Long,
        val free: Long,
        val percent: Int
    )

    private fun readInternalStorage(): StorageTuple {
        return try {
            val stat = StatFs(Environment.getDataDirectory().path)
            val total = stat.totalBytes.coerceAtLeast(1L)
            val free = stat.availableBytes.coerceIn(0L, total)
            val used = (total - free).coerceAtLeast(0L)
            val pct = ((used * 100.0) / total).roundToInt().coerceIn(0, 100)
            StorageTuple(used, total, free, pct)
        } catch (_: Exception) {
            StorageTuple(0L, 1L, 0L, 0)
        }
    }

    private data class BatteryTuple(
        val percent: Int,
        val charging: Boolean,
        val plugLabel: String,
        val tempC: Float?,
        val voltageMv: Int?,
        val currentMa: Int?
    )

    private fun readBatteryInfo(): BatteryTuple {
        val intent = try {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        } catch (_: Exception) {
            null
        }
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) ((level * 100f) / scale).roundToInt().coerceIn(0, 100) else 0
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val plugged = intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val plugLabel = when (plugged) {
            BatteryManager.BATTERY_PLUGGED_AC -> "Tomada (AC)"
            BatteryManager.BATTERY_PLUGGED_USB -> "USB"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Sem fio"
            else -> if (charging) "Carregando" else "Bateria"
        }
        val tempTenths = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) ?: -1
        val tempC = if (tempTenths > 0) tempTenths / 10f else null
        val voltageRaw = intent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1) ?: -1
        val voltageMv = if (voltageRaw > 0) {
            if (voltageRaw < 100) voltageRaw * 1000 else voltageRaw
        } else {
            null
        }

        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val rawCurrent = try {
            bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: Int.MIN_VALUE
        } catch (_: Exception) {
            Int.MIN_VALUE
        }
        val currentMa = if (rawCurrent != Int.MIN_VALUE && rawCurrent != 0) {
            if (abs(rawCurrent) > 10_000) rawCurrent / 1000 else rawCurrent
        } else {
            null
        }

        return BatteryTuple(pct, charging, plugLabel, tempC, voltageMv, currentMa)
    }

    private fun readThermalStatus(): Pair<String, Boolean> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return "Indisponível (Android < 10)" to false
        }
        return try {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
                ?: return "Indisponível" to false
            when (pm.currentThermalStatus) {
                PowerManager.THERMAL_STATUS_NONE -> "Normal" to false
                PowerManager.THERMAL_STATUS_LIGHT -> "Aquecimento leve" to false
                PowerManager.THERMAL_STATUS_MODERATE -> "Moderado" to true
                PowerManager.THERMAL_STATUS_SEVERE -> "Elevado (throttling)" to true
                PowerManager.THERMAL_STATUS_CRITICAL -> "Crítico" to true
                PowerManager.THERMAL_STATUS_EMERGENCY,
                PowerManager.THERMAL_STATUS_SHUTDOWN -> "Emergência térmica" to true
                else -> "Normal" to false
            }
        } catch (_: Exception) {
            "Restrito" to false
        }
    }

    private data class CpuClockTuple(
        val cores: Int,
        val avgMhz: Int?,
        val maxMhz: Int?,
        val percent: Int?
    )

    private fun readCpuClockInfo(): CpuClockTuple {
        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        var sumCurKhz = 0L
        var sumMaxKhz = 0L
        var readableCount = 0

        for (idx in 0 until cores) {
            val curKhz = readSysfsLong("/sys/devices/system/cpu/cpu$idx/cpufreq/scaling_cur_freq")
            val maxKhz = readSysfsLong("/sys/devices/system/cpu/cpu$idx/cpufreq/cpuinfo_max_freq")
                ?: readSysfsLong("/sys/devices/system/cpu/cpu$idx/cpufreq/scaling_max_freq")
            if (curKhz != null && curKhz > 0L) {
                sumCurKhz += curKhz
                if (maxKhz != null && maxKhz > 0L) {
                    sumMaxKhz += maxKhz
                }
                readableCount++
            }
        }

        if (readableCount == 0) {
            return CpuClockTuple(cores, null, null, null)
        }
        val avgMhz = ((sumCurKhz / readableCount) / 1000L).toInt().coerceAtLeast(1)
        val maxMhz = if (sumMaxKhz > 0L) ((sumMaxKhz / readableCount) / 1000L).toInt() else null
        val pct = if (sumMaxKhz > 0L) {
            ((sumCurKhz * 100.0) / sumMaxKhz).roundToInt().coerceIn(0, 100)
        } else {
            null
        }
        return CpuClockTuple(cores, avgMhz, maxMhz, pct)
    }

    private fun readSysfsLong(path: String): Long? {
        return try {
            val file = File(path)
            if (!file.canRead()) return null
            file.readText().trim().toLongOrNull()
        } catch (_: Exception) {
            null
        }
    }

    private fun readNetworkState(): Pair<String, Int?> {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return "Indisponível" to null
            val active = cm.activeNetwork ?: return "Offline" to null
            val caps = cm.getNetworkCapabilities(active) ?: return "Offline" to null
            val hasNet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            val label = when {
                !hasNet -> "Sem internet"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Dados móveis"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
                else -> "Conectado"
            }
            val downKbps = caps.linkDownstreamBandwidthKbps
            val downMbps = if (downKbps > 0) (downKbps / 1000f).roundToInt().coerceAtLeast(1) else null
            label to downMbps
        } catch (_: Exception) {
            "Indisponível" to null
        }
    }

    @Suppress("DEPRECATION")
    private fun readDisplayRefreshRateHz(): Int {
        return try {
            val rate = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                context.display?.refreshRate
            } else {
                (context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager)
                    ?.defaultDisplay
                    ?.refreshRate
            }
            (rate ?: 60f).roundToInt().coerceAtLeast(30)
        } catch (_: Exception) {
            60
        }
    }

    companion object {
        fun formatBytes(bytes: Long): String {
            if (bytes < 1024L) return "$bytes B"
            val kb = bytes / 1024.0
            if (kb < 1024.0) return String.format(Locale.US, "%.0f KB", kb)
            val mb = kb / 1024.0
            if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
            val gb = mb / 1024.0
            return String.format(Locale.US, "%.2f GB", gb)
        }

        fun formatGigabytes(bytes: Long): String {
            val gb = bytes / (1024.0 * 1024.0 * 1024.0)
            return String.format(Locale.US, "%.1f GB", gb)
        }

        fun formatRate(bytesPerSec: Long): String {
            if (bytesPerSec < 1024L) return "$bytesPerSec B/s"
            val kb = bytesPerSec / 1024.0
            if (kb < 1024.0) return String.format(Locale.US, "%.1f KB/s", kb)
            val mb = kb / 1024.0
            return String.format(Locale.US, "%.2f MB/s", mb)
        }

        fun formatUptime(uptimeMs: Long): String {
            val totalMin = (uptimeMs / 60_000L).coerceAtLeast(0L)
            val days = totalMin / (60L * 24L)
            val hours = (totalMin % (60L * 24L)) / 60L
            val mins = totalMin % 60L
            return when {
                days > 0L -> "${days}d ${hours}h ${mins}m"
                hours > 0L -> "${hours}h ${mins}m"
                else -> "${mins}m"
            }
        }
    }
}
