package com.nossouniverso.launcher.system

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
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
    }

    override fun onUnbind(intent: Intent?): Boolean {
        if (activeInstance?.get() === this) {
            activeInstance = null
        }
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // No window event tracking needed; service exists solely for global lock action.
    }

    override fun onInterrupt() = Unit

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
