package com.nossouniverso.launcher.updater

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.nossouniverso.launcher.R
import com.nossouniverso.launcher.data.ShortcutStorage
import com.nossouniverso.launcher.i18n.withHilmLocale
import java.lang.ref.WeakReference

class UpdateInstallHostActivity : AppCompatActivity() {

    private var confirmIntent: Intent? = null
    private var hasLaunchedConfirm = false

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase.withHilmLocale(ShortcutStorage(newBase)))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        activeInstance = WeakReference(this)

        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        window.statusBarColor = Color.parseColor("#06090F")
        window.navigationBarColor = Color.parseColor("#06090F")

        confirmIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent?.getParcelableExtra(EXTRA_CONFIRM_INTENT, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent?.getParcelableExtra(EXTRA_CONFIRM_INTENT)
        }

        val density = resources.displayMetrics.density
        val padH = (28f * density).toInt()
        val padV = (32f * density).toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#06090F"))
            setPadding(padH, padV, padH, padV)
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
                topMargin = (20f * density).toInt()
                bottomMargin = (16f * density).toInt()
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
                topMargin = (28f * density).toInt()
            }
            setOnClickListener {
                returnToHomeAndFinish()
            }
        }

        root.addView(titleView)
        root.addView(spinner)
        root.addView(statusView)
        root.addView(closeBtn)
        setContentView(root)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                returnToHomeAndFinish()
            }
        })

        if (confirmIntent == null) {
            returnToHomeAndFinish()
        }
    }

    override fun onResume() {
        super.onResume()
        val pendingConfirm = confirmIntent
        if (!hasLaunchedConfirm && pendingConfirm != null) {
            hasLaunchedConfirm = true
            window.decorView.post {
                if (!isFinishing && !isDestroyed) {
                    launchConfirmInsideHostTask(pendingConfirm)
                }
            }
        }
    }

    private fun launchConfirmInsideHostTask(targetConfirm: Intent) {
        try {
            val sameTaskIntent = Intent(targetConfirm).apply {
                flags = flags and (
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_MULTIPLE_TASK or
                        Intent.FLAG_ACTIVITY_NEW_DOCUMENT
                    ).inv()
            }
            startActivity(sameTaskIntent)
            return
        } catch (_: Exception) {
            // Fall back to standard launch if OEM installer forbids same-task launch
        }
        try {
            startActivity(Intent(targetConfirm).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            returnToHomeAndFinish()
        }
    }

    private fun returnToHomeAndFinish() {
        try {
            val homeIntent = UpdateInstallReceiver.buildRelaunchHomeIntent(
                this,
                includeRelaunchExtra = false
            )
            startActivity(homeIntent)
        } catch (_: Exception) {
            // Ignore if already returning home
        }
        finishHostWithoutAnimation()
    }

    private fun finishHostWithoutAnimation() {
        if (!isFinishing && !isDestroyed) {
            finishAndRemoveTask()
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    override fun onDestroy() {
        if (activeInstance?.get() === this) {
            activeInstance = null
        }
        super.onDestroy()
    }

    companion object {
        private const val EXTRA_CONFIRM_INTENT = "extra_confirm_intent"

        @Volatile
        private var activeInstance: WeakReference<UpdateInstallHostActivity>? = null

        fun createLaunchIntent(context: Context, confirmIntent: Intent): Intent {
            return Intent(context, UpdateInstallHostActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_NO_ANIMATION or
                        Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
                )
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
