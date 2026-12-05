package com.nossouniverso.launcher.system

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import com.nossouniverso.launcher.updater.UpdateInstallReceiver
import java.lang.ref.WeakReference

class HilmAccessibilityService : AccessibilityService() {

    enum class LockResult {
        LOCKED,
        NEEDS_PERMISSION,
        UNSUPPORTED
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        activeInstance = WeakReference(this)
        if (UpdateInstallReceiver.consumePendingAccessibilityRelaunch(this)) {
            val relaunchIntent = UpdateInstallReceiver.buildRelaunchHomeIntent(
                this,
                includeRelaunchExtra = true
            )
            performHomeAndLaunch(relaunchIntent)
        }
    }

    override fun onUnbind(intent: Intent?): Boolean {
        if (activeInstance?.get() === this) {
            activeInstance = null
        }
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // No window event tracking needed; service exists solely for global actions.
    }

    override fun onInterrupt() = Unit

    private fun performHomeAndLaunch(relaunchIntent: Intent): Boolean {
        val homeTriggered = try {
            performGlobalAction(GLOBAL_ACTION_HOME)
        } catch (_: Exception) {
            false
        }
        val launched = try {
            startActivity(relaunchIntent)
            true
        } catch (_: Exception) {
            false
        }
        return homeTriggered || launched
    }

    companion object {
        @Volatile
        private var activeInstance: WeakReference<HilmAccessibilityService>? = null

        fun isServiceEnabled(context: Context): Boolean {
            if (activeInstance?.get() != null) return true
            val enabled = try {
                Settings.Secure.getString(
                    context.contentResolver,
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
                )
            } catch (_: Exception) {
                null
            } ?: return false
            val expected = ComponentName(context, HilmAccessibilityService::class.java)
            return enabled.split(':').any { token ->
                val cn = ComponentName.unflattenFromString(token.trim())
                cn == expected || token.contains(HilmAccessibilityService::class.java.name)
            }
        }

        fun requestLockScreen(context: Context): LockResult {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
                return LockResult.UNSUPPORTED
            }
            val service = activeInstance?.get()
            if (service == null) {
                return if (isServiceEnabled(context)) LockResult.UNSUPPORTED else LockResult.NEEDS_PERMISSION
            }
            return if (service.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)) {
                LockResult.LOCKED
            } else {
                LockResult.UNSUPPORTED
            }
        }

        fun requestReturnToHomeAndRelaunch(context: Context, relaunchIntent: Intent): Boolean {
            val service = activeInstance?.get() ?: return false
            return service.performHomeAndLaunch(relaunchIntent)
        }

        fun openAccessibilitySettings(context: Context): Boolean {
            return try {
                val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                true
            } catch (_: Exception) {
                false
            }
        }
    }
}
