package com.nossouniverso.launcher.updater

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.nossouniverso.launcher.R
import com.nossouniverso.launcher.data.ShortcutStorage
import com.nossouniverso.launcher.i18n.withHilmLocale
import com.nossouniverso.launcher.ui.home.HomeActivity
import java.io.File
import java.lang.ref.WeakReference

class UpdateInstallHostActivity : AppCompatActivity() {

    private var apkPath: String? = null
    private var confirmIntent: Intent? = null
    private var hasDispatchedCurrentPayload = false
    private var updateManager: LauncherUpdateManager? = null

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase.withHilmLocale(ShortcutStorage(newBase)))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        activeInstance = WeakReference(this)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.attributes = window.attributes.apply { dimAmount = 0f }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isStatusBarContrastEnforced = false
            window.isNavigationBarContrastEnforced = false
        }
        disableTransitions()

        readPayloadFromIntent(intent)

        val density = resources.displayMetrics.density
        val padH = (24f * density).toInt()
        val padV = (22f * density).toInt()

        val outerRoot = FrameLayout(this).apply {
            setBackgroundColor(Color.TRANSPARENT)
        }
        ViewCompat.setOnApplyWindowInsetsListener(outerRoot) { v, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(padH, padV, padH, padV)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 16f * density
                setColor(Color.argb(232, 7, 12, 21))
                setStroke(
                    (1.2f * density).toInt().coerceAtLeast(1),
                    ContextCompat.getColor(this@UpdateInstallHostActivity, R.color.hud_cyan)
                )
            }
            layoutParams = FrameLayout.LayoutParams(
                (300f * density).toInt(),
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
        }

        val titleView = TextView(this).apply {
            text = getString(R.string.update_title)
            textSize = 15f
            letterSpacing = 0.08f
            gravity = Gravity.CENTER
            setTextColor(ContextCompat.getColor(this@UpdateInstallHostActivity, R.color.hud_cyan))
        }

        val spinner = ProgressBar(this).apply {
            isIndeterminate = true
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = (18f * density).toInt()
                bottomMargin = (14f * density).toInt()
            }
        }

        val statusView = TextView(this).apply {
            text = getString(R.string.update_opening_installer)
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#D8E6F2"))
        }

        val closeBtn = Button(this).apply {
            text = getString(R.string.update_action_close)
            isAllCaps = false
            setTextColor(Color.parseColor("#B8CBE0"))
            setBackgroundColor(Color.TRANSPARENT)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = (18f * density).toInt()
            }
            setOnClickListener {
                returnToHomeAndFinish()
            }
        }

        card.addView(titleView)
        card.addView(spinner)
        card.addView(statusView)
        card.addView(closeBtn)
        outerRoot.addView(card)
        setContentView(outerRoot)
        ViewCompat.requestApplyInsets(outerRoot)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                returnToHomeAndFinish()
            }
        })

        if (apkPath.isNullOrBlank() && confirmIntent == null) {
            returnToHomeAndFinish()
        }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        disableTransitions()
        readPayloadFromIntent(intent)
    }

    private fun readPayloadFromIntent(sourceIntent: Intent?) {
        val nextApkPath = sourceIntent?.getStringExtra(EXTRA_APK_PATH)
        val nextConfirm: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            sourceIntent?.getParcelableExtra(EXTRA_CONFIRM_INTENT, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            sourceIntent?.getParcelableExtra(EXTRA_CONFIRM_INTENT)
        }
        if (!nextApkPath.isNullOrBlank() || nextConfirm != null) {
            apkPath = nextApkPath
            confirmIntent = nextConfirm
            hasDispatchedCurrentPayload = false
        }
    }

    override fun onResume() {
        super.onResume()
        if (hasDispatchedCurrentPayload) return
        val targetApkPath = apkPath
        val targetConfirm = confirmIntent
        if (targetConfirm != null) {
            hasDispatchedCurrentPayload = true
            confirmIntent = null
            window.decorView.post {
                if (!isFinishing && !isDestroyed) {
                    launchConfirmInsideShieldTask(targetConfirm)
                }
            }
        } else if (!targetApkPath.isNullOrBlank()) {
            hasDispatchedCurrentPayload = true
            apkPath = null
            window.decorView.post {
                if (!isFinishing && !isDestroyed) {
                    commitPackageInstallerSession(File(targetApkPath))
                }
            }
        }
    }

    private fun commitPackageInstallerSession(apkFile: File) {
        val manager = updateManager ?: LauncherUpdateManager(applicationContext).also {
            updateManager = it
        }
        manager.installApkWithPackageInstaller(
            apkFile = apkFile,
            onFallbackLegacyIntent = { legacyIntent ->
                if (!isFinishing && !isDestroyed) {
                    forwardLegacyIntentToHome(legacyIntent)
                }
            },
            onSessionError = { errorMsg ->
                if (!isFinishing && !isDestroyed) {
                    forwardErrorToHome(errorMsg)
                }
            }
        )
    }

    private fun launchConfirmInsideShieldTask(targetConfirm: Intent) {
        try {
            val sameTaskIntent = Intent(targetConfirm).apply {
                flags = flags and (
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_MULTIPLE_TASK or
                        Intent.FLAG_ACTIVITY_NEW_DOCUMENT
                    ).inv()
                addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)
            }
            startActivity(sameTaskIntent)
            disableTransitions()
            return
        } catch (_: Exception) {
            // Fall back to standard launch if OEM installer requires NEW_TASK
        }
        try {
            startActivity(
                Intent(targetConfirm).addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION
                )
            )
            disableTransitions()
        } catch (_: Exception) {
            returnToHomeAndFinish()
        }
    }

    private fun forwardLegacyIntentToHome(legacyIntent: Intent) {
        try {
            val homeIntent = UpdateInstallReceiver.buildRelaunchHomeIntent(
                this,
                includeRelaunchExtra = false
            ).apply {
                putExtra(EXTRA_LEGACY_INSTALL_INTENT, legacyIntent)
            }
            startActivity(homeIntent)
            disableTransitions()
        } catch (_: Exception) {
            // Fall back cleanly if Home cannot be targeted
        }
        finishHostWithoutAnimation()
    }

    private fun forwardErrorToHome(errorMsg: String) {
        try {
            val homeIntent = UpdateInstallReceiver.buildRelaunchHomeIntent(
                this,
                includeRelaunchExtra = false
            ).apply {
                putExtra(EXTRA_INSTALL_SESSION_ERROR, errorMsg)
            }
            startActivity(homeIntent)
            disableTransitions()
        } catch (_: Exception) {
            // Fall back cleanly if Home cannot be targeted
        }
        finishHostWithoutAnimation()
    }

    private fun returnToHomeAndFinish() {
        try {
            val homeIntent = UpdateInstallReceiver.buildRelaunchHomeIntent(
                this,
                includeRelaunchExtra = false
            )
            startActivity(homeIntent)
            disableTransitions()
        } catch (_: Exception) {
            // Ignore if already returning home
        }
        finishHostWithoutAnimation()
    }

    private fun finishHostWithoutAnimation() {
        if (!isFinishing && !isDestroyed) {
            finish()
            disableTransitions()
        }
    }

    private fun disableTransitions() {
        if (Build.VERSION.SDK_INT >= 34) {
            try {
                val method = Activity::class.java.getMethod(
                    "overrideActivityTransition",
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType
                )
                // OVERRIDE_TRANSITION_OPEN == 0, OVERRIDE_TRANSITION_CLOSE == 1
                method.invoke(this, 0, 0, 0)
                method.invoke(this, 1, 0, 0)
                return
            } catch (_: Exception) {
                // Fall back to overridePendingTransition
            }
        }
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    override fun onDestroy() {
        updateManager?.shutdownGracefully()
        updateManager = null
        if (activeInstance?.get() === this) {
            activeInstance = null
        }
        super.onDestroy()
    }

    companion object {
        private const val EXTRA_APK_PATH = "extra_update_apk_path"
        private const val EXTRA_CONFIRM_INTENT = "extra_confirm_intent"
        const val EXTRA_LEGACY_INSTALL_INTENT = "extra_legacy_install_intent"
        const val EXTRA_INSTALL_SESSION_ERROR = "extra_install_session_error"

        @Volatile
        private var activeInstance: WeakReference<UpdateInstallHostActivity>? = null

        fun createHomeBaseIntent(context: Context): Intent {
            return if (UpdateInstallReceiver.isDefaultHomeLauncher(context)) {
                Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_HOME)
                    setClass(context, HomeActivity::class.java)
                    addFlags(
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                            Intent.FLAG_ACTIVITY_CLEAR_TOP or
                            Intent.FLAG_ACTIVITY_NO_ANIMATION
                    )
                }
            } else {
                Intent(context, HomeActivity::class.java).apply {
                    action = Intent.ACTION_MAIN
                    addCategory(Intent.CATEGORY_LAUNCHER)
                    addFlags(
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                            Intent.FLAG_ACTIVITY_CLEAR_TOP or
                            Intent.FLAG_ACTIVITY_NO_ANIMATION
                    )
                }
            }
        }

        fun createInstallFlowIntent(context: Context, apkFile: File): Intent {
            return Intent(context, UpdateInstallHostActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_NO_ANIMATION or
                        Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
                )
                if (context !is Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                putExtra(EXTRA_APK_PATH, apkFile.absolutePath)
            }
        }

        fun createLaunchIntent(context: Context, confirmIntent: Intent): Intent {
            return Intent(context, UpdateInstallHostActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_NO_ANIMATION or
                        Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
                )
                if (context !is Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                putExtra(EXTRA_CONFIRM_INTENT, confirmIntent)
            }
        }

        fun dismissIfActive() {
            val host = activeInstance?.get() ?: return
            host.runOnUiThread {
                host.finishHostWithoutAnimation()
            }
        }
    }
}
