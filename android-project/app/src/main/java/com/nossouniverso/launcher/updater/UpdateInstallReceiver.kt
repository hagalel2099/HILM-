package com.nossouniverso.launcher.updater

import android.app.ActivityOptions
import android.app.PendingIntent
import android.app.role.RoleManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import com.nossouniverso.launcher.R
import com.nossouniverso.launcher.data.ShortcutStorage
import com.nossouniverso.launcher.i18n.withHilmLocale
import com.nossouniverso.launcher.ui.home.HomeActivity

class UpdateInstallReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_MY_PACKAGE_REPLACED -> {
                if (shouldAttemptRelaunchOnPackageReplaced(context)) {
                    relaunchHomeActivity(context)
                }
            }
            ACTION_PACKAGE_INSTALL_STATUS -> {
                val resCtx = context.withHilmLocale(ShortcutStorage(context))
                val status = intent.getIntExtra(
                    PackageInstaller.EXTRA_STATUS,
                    PackageInstaller.STATUS_FAILURE
                )
                val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()

                when (status) {
                    PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                        val confirmIntent: Intent? =
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                            } else {
                                @Suppress("DEPRECATION")
                                intent.getParcelableExtra(Intent.EXTRA_INTENT)
                            }
                        if (confirmIntent != null) {
                            val launchedInForeground =
                                HomeActivity.tryLaunchInstallConfirmFromForeground(confirmIntent)
                            if (!launchedInForeground) {
                                val fallbackConfirm = Intent(confirmIntent).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                try {
                                    context.startActivity(fallbackConfirm)
                                } catch (_: Exception) {
                                    markPendingUpdateRelaunch(context, false)
                                    notifyUiResult(
                                        context,
                                        status,
                                        resCtx.getString(R.string.updater_install_confirm_open_failed)
                                    )
                                }
                            }
                        }
                    }
                    PackageInstaller.STATUS_SUCCESS -> {
                        if (consumeSessionSuccessRelaunch(context)) {
                            relaunchHomeActivity(context)
                        }
                        notifyUiResult(context, status, resCtx.getString(R.string.update_installed_success))
                    }
                    PackageInstaller.STATUS_FAILURE_ABORTED -> {
                        markPendingUpdateRelaunch(context, false)
                        notifyUiResult(
                            context,
                            status,
                            resCtx.getString(R.string.update_install_canceled)
                        )
                    }
                    else -> {
                        markPendingUpdateRelaunch(context, false)
                        val cleanMsg = if (message.isNotBlank()) {
                            resCtx.getString(R.string.updater_install_failed_reason_format, message)
                        } else {
                            resCtx.getString(R.string.update_install_failed)
                        }
                        notifyUiResult(context, status, cleanMsg)
                    }
                }
            }
        }
    }

    private fun relaunchHomeActivity(context: Context) {
        val launchFlags = Intent.FLAG_ACTIVITY_NEW_TASK or
            Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED or
            Intent.FLAG_ACTIVITY_CLEAR_TOP or
            Intent.FLAG_ACTIVITY_SINGLE_TOP or
            Intent.FLAG_ACTIVITY_NO_ANIMATION
        val relaunchIntent = if (isDefaultHomeLauncher(context)) {
            Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_HOME)
                setClass(context, HomeActivity::class.java)
                addFlags(launchFlags)
                putExtra(EXTRA_RELAUNCHED_AFTER_UPDATE, true)
            }
        } else {
            Intent(context, HomeActivity::class.java).apply {
                action = Intent.ACTION_MAIN
                addCategory(Intent.CATEGORY_LAUNCHER)
                addFlags(launchFlags)
                putExtra(EXTRA_RELAUNCHED_AFTER_UPDATE, true)
            }
        }

        val noAnimOptions = try {
            ActivityOptions.makeCustomAnimation(context, 0, 0).toBundle()
        } catch (_: Exception) {
            null
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // On Android 10+, BroadcastReceiver.startActivity() can be silently aborted by BAL
            // without throwing an exception; attempt PendingIntent with BAL options first.
            if (trySendRelaunchPendingIntent(context, relaunchIntent)) {
                return
            }
            try {
                if (noAnimOptions != null) {
                    context.startActivity(relaunchIntent, noAnimOptions)
                } else {
                    context.startActivity(relaunchIntent)
                }
            } catch (_: Exception) {
                // System blocked background activity start
            }
        } else {
            try {
                if (noAnimOptions != null) {
                    context.startActivity(relaunchIntent, noAnimOptions)
                } else {
                    context.startActivity(relaunchIntent)
                }
                return
            } catch (_: Exception) {
                // Fall through to PendingIntent fallback
            }
            trySendRelaunchPendingIntent(context, relaunchIntent)
        }
    }

    private fun trySendRelaunchPendingIntent(context: Context, relaunchIntent: Intent): Boolean {
        return try {
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
            val pendingIntent = PendingIntent.getActivity(
                context,
                REQUEST_CODE_RELAUNCH,
                relaunchIntent,
                flags
            )
            val balOptions = buildBackgroundActivityLaunchOptionsBundle(context)
            if (balOptions != null) {
                pendingIntent.send(context, 0, null, null, null, null, balOptions)
            } else {
                pendingIntent.send()
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun buildBackgroundActivityLaunchOptionsBundle(context: Context): Bundle? {
        val options = try {
            ActivityOptions.makeCustomAnimation(context, 0, 0)
        } catch (_: Exception) {
            ActivityOptions.makeBasic()
        }
        if (Build.VERSION.SDK_INT >= 34) {
            try {
                val method = ActivityOptions::class.java.getMethod(
                    "setPendingIntentBackgroundActivityStartMode",
                    Int::class.javaPrimitiveType
                )
                // ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED == 1
                method.invoke(options, 1)
            } catch (_: Exception) {
                // Keep basic/no-anim options if reflection fails
            }
        }
        return options.toBundle()
    }

    private fun notifyUiResult(context: Context, status: Int, message: String) {
        val uiIntent = Intent(ACTION_INSTALL_UI_RESULT).apply {
            setPackage(context.packageName)
            putExtra(EXTRA_INSTALL_STATUS, status)
            putExtra(EXTRA_INSTALL_MESSAGE, message)
        }
        context.sendBroadcast(uiIntent)
    }

    companion object {
        const val ACTION_PACKAGE_INSTALL_STATUS =
            "com.nossouniverso.launcher.action.PACKAGE_INSTALL_STATUS"
        const val ACTION_INSTALL_UI_RESULT =
            "com.nossouniverso.launcher.action.INSTALL_UI_RESULT"
        const val EXTRA_INSTALL_STATUS = "extra_install_status"
        const val EXTRA_INSTALL_MESSAGE = "extra_install_message"
        const val EXTRA_RELAUNCHED_AFTER_UPDATE = "extra_relaunched_after_update"
        const val EXTRA_PACKAGE_INSTALL_CALLBACK = "extra_package_install_callback"

        private const val PREFS_NAME = "nosso_universo_updater_prefs"
        private const val KEY_PENDING_RELAUNCH = "pending_update_relaunch"
        private const val KEY_PENDING_RELAUNCH_AT_MS = "pending_update_relaunch_at_ms"
        private const val KEY_EXPECTS_SESSION_CALLBACK = "pending_expects_session_callback"
        private const val KEY_RELAUNCH_DELIVERED = "pending_relaunch_delivered"
        private const val PENDING_RELAUNCH_TTL_MS = 5 * 60 * 1000L
        private const val REQUEST_CODE_RELAUNCH = 4201

        fun isDefaultHomeLauncher(context: Context): Boolean {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                try {
                    val roleManager = context.getSystemService(RoleManager::class.java)
                    if (roleManager != null && roleManager.isRoleAvailable(RoleManager.ROLE_HOME)) {
                        return roleManager.isRoleHeld(RoleManager.ROLE_HOME)
                    }
                } catch (_: Exception) {
                    // Fall back to PackageManager resolution
                }
            }
            return try {
                val homeIntent = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_HOME)
                }
                val resolveInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    context.packageManager.resolveActivity(
                        homeIntent,
                        PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong())
                    )
                } else {
                    @Suppress("DEPRECATION")
                    context.packageManager.resolveActivity(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
                }
                resolveInfo?.activityInfo?.packageName == context.packageName
            } catch (_: Exception) {
                false
            }
        }

        fun markPendingUpdateRelaunch(
            context: Context,
            pending: Boolean,
            expectsSessionCallback: Boolean = true
        ) {
            val prefs = context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            if (pending) {
                prefs.edit()
                    .putBoolean(KEY_PENDING_RELAUNCH, true)
                    .putLong(KEY_PENDING_RELAUNCH_AT_MS, System.currentTimeMillis())
                    .putBoolean(KEY_EXPECTS_SESSION_CALLBACK, expectsSessionCallback)
                    .putBoolean(KEY_RELAUNCH_DELIVERED, false)
                    .apply()
            } else {
                prefs.edit()
                    .putBoolean(KEY_PENDING_RELAUNCH, false)
                    .putBoolean(KEY_EXPECTS_SESSION_CALLBACK, false)
                    .putBoolean(KEY_RELAUNCH_DELIVERED, false)
                    .apply()
            }
        }

        fun markUpdateRelaunchDelivered(context: Context) {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_PENDING_RELAUNCH, false)
                .putBoolean(KEY_EXPECTS_SESSION_CALLBACK, false)
                .putBoolean(KEY_RELAUNCH_DELIVERED, true)
                .apply()
        }

        private fun isPendingWindowValid(
            prefs: android.content.SharedPreferences
        ): Boolean {
            val pending = prefs.getBoolean(KEY_PENDING_RELAUNCH, false)
            val delivered = prefs.getBoolean(KEY_RELAUNCH_DELIVERED, false)
            if (!pending || delivered) return false
            val startedAt = prefs.getLong(KEY_PENDING_RELAUNCH_AT_MS, 0L)
            if (startedAt <= 0L) return true
            return (System.currentTimeMillis() - startedAt) <= PENDING_RELAUNCH_TTL_MS
        }

        private fun shouldAttemptRelaunchOnPackageReplaced(context: Context): Boolean {
            val prefs = context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            if (!isPendingWindowValid(prefs)) {
                prefs.edit().putBoolean(KEY_PENDING_RELAUNCH, false).apply()
                return false
            }
            val expectsSession = prefs.getBoolean(KEY_EXPECTS_SESSION_CALLBACK, false)
            if (!expectsSession) {
                prefs.edit().putBoolean(KEY_PENDING_RELAUNCH, false).apply()
            }
            return true
        }

        private fun consumeSessionSuccessRelaunch(context: Context): Boolean {
            val prefs = context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val shouldRelaunch = isPendingWindowValid(prefs)
            prefs.edit()
                .putBoolean(KEY_PENDING_RELAUNCH, false)
                .putBoolean(KEY_EXPECTS_SESSION_CALLBACK, false)
                .apply()
            return shouldRelaunch
        }
    }
}
