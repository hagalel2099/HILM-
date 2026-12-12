package com.nossouniverso.launcher.ui.drawer

import android.annotation.SuppressLint
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.nossouniverso.launcher.R
import com.nossouniverso.launcher.model.AppInfo
import com.nossouniverso.launcher.model.HilmTransitionConfig
import com.nossouniverso.launcher.ui.views.ElectricIconTouchFrame
import com.nossouniverso.launcher.ui.views.HilmTransitionAnimator
import com.nossouniverso.launcher.ui.views.IconTouchPalette
import com.nossouniverso.launcher.ui.views.StealthVisualPalette

class AppAdapter(
    private val onAppClick: (AppInfo, View) -> Unit,
    private val onAppLongClick: (AppInfo) -> Unit,
    private val itemLayoutResId: Int = R.layout.item_app_drawer,
    private val transitionConfig: HilmTransitionConfig = HilmTransitionConfig()
) : RecyclerView.Adapter<AppAdapter.AppViewHolder>() {

    private val fullList = mutableListOf<AppInfo>()
    private val filteredList = mutableListOf<AppInfo>()
    private var highlightedPackageName: String? = null
    private var accentColor: Int = Color.parseColor("#22D3EE")
    private var notificationCounts: Map<String, Int> = emptyMap()
    private var stealthLowPowerMode: Boolean = false
    private var touchPalette: IconTouchPalette = IconTouchPalette.ELECTRIC_BLUE

    fun setAccentColor(color: Int) {
        accentColor = color
        notifyDataSetChanged()
    }

    fun setIconPackStyle(packId: String?) {
        val next = IconTouchPalette.forIconPack(packId)
        if (touchPalette != next) {
            touchPalette = next
            notifyDataSetChanged()
        }
    }

    fun setStealthLowPowerMode(enabled: Boolean) {
        if (stealthLowPowerMode != enabled) {
            stealthLowPowerMode = enabled
            notifyDataSetChanged()
        }
    }

    fun updateNotificationCounts(counts: Map<String, Int>) {
        if (notificationCounts != counts) {
            notificationCounts = counts
            notifyDataSetChanged()
        }
    }

    fun submitList(apps: List<AppInfo>) {
        fullList.clear()
        fullList.addAll(apps)
        filteredList.clear()
        filteredList.addAll(apps)
        highlightedPackageName = null
        notifyDataSetChanged()
    }

    fun submitFiltered(apps: List<AppInfo>, highlightPackage: String? = null) {
        filteredList.clear()
        filteredList.addAll(apps)
        highlightedPackageName = highlightPackage
        notifyDataSetChanged()
    }

    fun filter(query: String) {
        val q = query.trim().lowercase()
        filteredList.clear()
        highlightedPackageName = null
        if (q.isEmpty()) {
            filteredList.addAll(fullList)
        } else {
            filteredList.addAll(fullList.filter { it.label.lowercase().contains(q) })
        }
        notifyDataSetChanged()
    }

    fun getFirstFilteredApp(): AppInfo? = filteredList.firstOrNull()

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): AppViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(itemLayoutResId, parent, false)
        return AppViewHolder(view)
    }

    override fun onBindViewHolder(holder: AppViewHolder, position: Int) {
        holder.bind(filteredList[position], position)
    }

    override fun getItemCount(): Int = filteredList.size

    inner class AppViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val electricFrame: ElectricIconTouchFrame = itemView.findViewById(R.id.electricIconFrame)
        private val iconView: ImageView = itemView.findViewById(R.id.imgAppIcon)
        private val labelView: TextView = itemView.findViewById(R.id.txtAppLabel)
        private val notifBadgeView: TextView? = itemView.findViewById(R.id.txtAppNotifBadge)
        private val touchSlop = ViewConfiguration.get(itemView.context).scaledTouchSlop.toFloat()

        init {
            if (itemLayoutResId == R.layout.item_app_drawer) {
                labelView.minLines = 2
                labelView.maxLines = 2
                labelView.ellipsize = TextUtils.TruncateAt.END
                labelView.gravity = Gravity.CENTER_HORIZONTAL or Gravity.TOP
            }
        }

        @SuppressLint("ClickableViewAccessibility")
        fun bind(app: AppInfo, position: Int) {
            HilmTransitionAnimator.cancelRunning(itemView)
            HilmTransitionAnimator.cancelRunning(iconView)
            itemView.translationX = 0f
            itemView.translationY = 0f
            itemView.scaleX = 1f
            itemView.scaleY = 1f
            itemView.alpha = 1f
            electricFrame.setIconTarget(iconView)
            electricFrame.touchPalette = touchPalette
            electricFrame.stealthLowPowerMode = stealthLowPowerMode
            electricFrame.resetImmediate()
            iconView.clipBounds = null
            iconView.translationX = 0f
            iconView.translationY = 0f
            iconView.rotation = 0f
            iconView.rotationX = 0f
            iconView.rotationY = 0f
            iconView.scaleX = 1f
            iconView.scaleY = 1f
            iconView.alpha = 1f
            iconView.setImageDrawable(app.icon)
            labelView.text = app.label

            val effectiveAccent = if (stealthLowPowerMode) {
                StealthVisualPalette.COLOR_STEALTH_CYAN
            } else {
                accentColor
            }
            val count = notificationCounts[app.packageName] ?: 0
            if (notifBadgeView != null) {
                if (count > 0) {
                    val density = itemView.resources.displayMetrics.density
                    notifBadgeView.visibility = View.VISIBLE
                    notifBadgeView.text = if (count > 99) "99+" else count.toString()
                    notifBadgeView.background = GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = 8f * density
                        setColor(if (stealthLowPowerMode) Color.BLACK else Color.rgb(10, 18, 32))
                        setStroke((1.1f * density).toInt().coerceAtLeast(1), effectiveAccent)
                    }
                } else {
                    notifBadgeView.visibility = View.GONE
                }
            }

            val isLocked = position == 0 && highlightedPackageName == app.packageName
            if (isLocked) {
                val density = itemView.resources.displayMetrics.density
                itemView.background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 12f * density
                    setColor(
                        Color.argb(
                            if (stealthLowPowerMode) 22 else 34,
                            Color.red(effectiveAccent),
                            Color.green(effectiveAccent),
                            Color.blue(effectiveAccent)
                        )
                    )
                    setStroke((1.2f * density).toInt().coerceAtLeast(1), effectiveAccent)
                }
                labelView.setTextColor(effectiveAccent)
            } else {
                itemView.setBackgroundColor(Color.TRANSPARENT)
                labelView.setTextColor(
                    if (stealthLowPowerMode) Color.parseColor("#CBD5E1")
                    else Color.parseColor("#F1F5F9")
                )
            }

            itemView.setOnTouchListener { v, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                        if (v.alpha < 1f || v.translationY != 0f || v.scaleX != 1f || v.scaleY != 1f) {
                            v.animate().cancel()
                            v.alpha = 1f
                            v.scaleX = 1f
                            v.scaleY = 1f
                            v.translationY = 0f
                        }
                        HilmTransitionAnimator.cancelRunning(iconView)
                        electricFrame.cancelIgnitionPulse()
                        electricFrame.startPressCharge()
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (electricFrame.isPressCharging &&
                            (event.x < -touchSlop || event.x > v.width + touchSlop ||
                                event.y < -touchSlop || event.y > v.height + touchSlop)
                        ) {
                            electricFrame.cancelPressSmoothly()
                        }
                    }
                    MotionEvent.ACTION_CANCEL -> {
                        electricFrame.cancelPressSmoothly()
                    }
                    MotionEvent.ACTION_UP -> {
                        // Safety fallback: if click doesn't trigger (e.g. long-press or edge cancel),
                        // smoothly release the charge instead of staying scaled down.
                        v.post {
                            if (!electricFrame.isOverloading && electricFrame.isPressCharging) {
                                electricFrame.cancelPressSmoothly()
                            }
                        }
                    }
                }
                false
            }

            itemView.setOnClickListener {
                onAppClick(app, electricFrame)
            }
            itemView.setOnLongClickListener {
                electricFrame.cancelPressSmoothly()
                onAppLongClick(app)
                true
            }
        }
    }
}
