package com.nossouniverso.launcher.ui.settings

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.util.LruCache
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.card.MaterialCardView
import com.nossouniverso.launcher.NossoUniversoApp
import com.nossouniverso.launcher.R
import com.nossouniverso.launcher.data.ShortcutStorage
import com.nossouniverso.launcher.data.WallpaperCatalog
import com.nossouniverso.launcher.i18n.withHilmLocale
import com.nossouniverso.launcher.model.LauncherWallpaperSpec
import com.nossouniverso.launcher.ui.views.HilmTransitionAnimator
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

class WallpaperGalleryActivity : AppCompatActivity() {

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase.withHilmLocale(ShortcutStorage(newBase)))
    }

    private lateinit var app: NossoUniversoApp
    private lateinit var txtWallpaperGalleryStatus: TextView
    private lateinit var btnRestoreSystemWallpaper: Button
    private lateinit var recyclerWallpapers: RecyclerView
    private lateinit var adapter: WallpaperGridAdapter

    private lateinit var layoutWallpaperFullscreenPreview: FrameLayout
    private lateinit var imgWallpaperFullscreenPreview: ImageView
    private lateinit var previewWallpaperTopBar: LinearLayout
    private lateinit var previewWallpaperBottomBar: LinearLayout
    private lateinit var txtPreviewWallpaperCategory: TextView
    private lateinit var txtPreviewWallpaperTitle: TextView
    private lateinit var txtPreviewWallpaperActiveBadge: TextView
    private lateinit var btnCloseFullscreenPreview: Button
    private lateinit var btnApplyToLauncher: Button
    private lateinit var btnApplyToSystem: Button
    private lateinit var progressWallpaperApply: ProgressBar

    private val ioExecutor = Executors.newSingleThreadExecutor()
    private val previewLoadSeq = AtomicInteger(0)
    private val thumbCache = LruCache<String, Bitmap>(12)
    private var previewBitmap: Bitmap? = null
    private var previewingSpec: LauncherWallpaperSpec? = null
    private var isApplyingSystemWallpaper = false

    private enum class SystemTarget {
        HOME,
        LOCK,
        BOTH
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.parseColor("#06090F")
        window.navigationBarColor = Color.parseColor("#06090F")
        setContentView(R.layout.activity_wallpaper_gallery)
        app = application as NossoUniversoApp

        val root = findViewById<View>(R.id.wallpaperGalleryRoot)
        WindowInsetsControllerCompat(window, root).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }

        txtWallpaperGalleryStatus = findViewById(R.id.txtWallpaperGalleryStatus)
        btnRestoreSystemWallpaper = findViewById(R.id.btnRestoreSystemWallpaper)
        recyclerWallpapers = findViewById(R.id.recyclerWallpapers)

        layoutWallpaperFullscreenPreview = findViewById(R.id.layoutWallpaperFullscreenPreview)
        imgWallpaperFullscreenPreview = findViewById(R.id.imgWallpaperFullscreenPreview)
        previewWallpaperTopBar = findViewById(R.id.previewWallpaperTopBar)
        previewWallpaperBottomBar = findViewById(R.id.previewWallpaperBottomBar)
        txtPreviewWallpaperCategory = findViewById(R.id.txtPreviewWallpaperCategory)
        txtPreviewWallpaperTitle = findViewById(R.id.txtPreviewWallpaperTitle)
        txtPreviewWallpaperActiveBadge = findViewById(R.id.txtPreviewWallpaperActiveBadge)
        btnCloseFullscreenPreview = findViewById(R.id.btnCloseFullscreenPreview)
        btnApplyToLauncher = findViewById(R.id.btnApplyToLauncher)
        btnApplyToSystem = findViewById(R.id.btnApplyToSystem)
        progressWallpaperApply = findViewById(R.id.progressWallpaperApply)

        setupPreviewOverlayStyling(root)

        findViewById<Button>(R.id.btnBackFromWallpaperGallery).setOnClickListener {
            finish()
        }

        btnRestoreSystemWallpaper.setOnClickListener {
            app.shortcutStorage.restoreSystemDefaultWallpaper()
            refreshStatusAndGrid()
            Toast.makeText(
                this,
                R.string.wallpaper_gallery_restored_system_toast,
                Toast.LENGTH_SHORT
            ).show()
        }

        btnCloseFullscreenPreview.setOnClickListener {
            closeFullscreenPreview()
        }

        btnApplyToLauncher.setOnClickListener {
            val spec = previewingSpec ?: return@setOnClickListener
            if (isApplyingSystemWallpaper) return@setOnClickListener
            app.shortcutStorage.setActiveWallpaperId(spec.id)
            refreshStatusAndGrid()
            updateFullscreenActiveBadge(spec)
            Toast.makeText(
                this,
                getString(R.string.wallpaper_gallery_applied_launcher_toast, spec.title),
                Toast.LENGTH_SHORT
            ).show()
        }

        btnApplyToSystem.setOnClickListener {
            val spec = previewingSpec ?: return@setOnClickListener
            if (isApplyingSystemWallpaper) return@setOnClickListener
            promptAndroidSystemTarget(spec)
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (layoutWallpaperFullscreenPreview.visibility == View.VISIBLE) {
                    if (!isApplyingSystemWallpaper) {
                        closeFullscreenPreview()
                    }
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })

        adapter = WallpaperGridAdapter { spec ->
            openFullscreenPreview(spec)
        }
        recyclerWallpapers.layoutManager = GridLayoutManager(this, 2)
        recyclerWallpapers.adapter = adapter

        refreshStatusAndGrid()
    }

    override fun onResume() {
        super.onResume()
        refreshStatusAndGrid()
    }

    override fun onDestroy() {
        previewLoadSeq.incrementAndGet()
        if (::imgWallpaperFullscreenPreview.isInitialized) {
            imgWallpaperFullscreenPreview.setImageDrawable(null)
        }
        previewBitmap?.let { bmp ->
            if (!bmp.isRecycled) bmp.recycle()
        }
        previewBitmap = null
        thumbCache.evictAll()
        ioExecutor.shutdownNow()
        super.onDestroy()
    }

    override fun finish() {
        super.finish()
        HilmTransitionAnimator.applyActivityExitTransition(
            this,
            app.shortcutStorage.getTransitionConfig()
        )
    }

    private fun setupPreviewOverlayStyling(root: View) {
        val density = resources.displayMetrics.density
        previewWallpaperTopBar.background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                Color.parseColor("#CC05070B"),
                Color.parseColor("#6605070B"),
                Color.TRANSPARENT
            )
        )
        previewWallpaperBottomBar.background = GradientDrawable(
            GradientDrawable.Orientation.BOTTOM_TOP,
            intArrayOf(
                Color.parseColor("#EB05070B"),
                Color.parseColor("#9905070B"),
                Color.TRANSPARENT
            )
        )
        txtPreviewWallpaperActiveBadge.background = GradientDrawable().apply {
            cornerRadius = 999f
            setColor(Color.parseColor("#CC164E63"))
            setStroke((1f * density).toInt().coerceAtLeast(1), Color.parseColor("#22D3EE"))
        }

        val hPad = (16f * density).toInt()
        val topBase = (14f * density).toInt()
        val botBase = (18f * density).toInt()
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            previewWallpaperTopBar.setPadding(
                hPad + bars.left,
                topBase + bars.top,
                hPad + bars.right,
                (20f * density).toInt()
            )
            previewWallpaperBottomBar.setPadding(
                hPad + bars.left,
                (24f * density).toInt(),
                hPad + bars.right,
                botBase + bars.bottom
            )
            insets
        }
        ViewCompat.requestApplyInsets(root)
    }

    private fun refreshStatusAndGrid() {
        val activeId = app.shortcutStorage.getActiveWallpaperId()
        val activeSpec = WallpaperCatalog.findById(activeId)
        val useSystem = app.shortcutStorage.isUseSystemWallpaper()

        txtWallpaperGalleryStatus.text = when {
            activeSpec != null -> getString(R.string.wallpaper_gallery_status_active_format, activeSpec.title)
            useSystem -> getString(R.string.wallpaper_gallery_status_system)
            else -> getString(R.string.wallpaper_gallery_status_theme)
        }
        txtWallpaperGalleryStatus.setTextColor(
            ContextCompat.getColor(
                this,
                if (activeSpec != null || useSystem) R.color.hud_cyan else R.color.hud_text_secondary
            )
        )

        val isSystemActive = activeSpec == null && useSystem
        btnRestoreSystemWallpaper.isEnabled = !isSystemActive
        btnRestoreSystemWallpaper.alpha = if (isSystemActive) 0.5f else 1f
        btnRestoreSystemWallpaper.text = getString(
            if (isSystemActive) R.string.wallpaper_gallery_system_active_badge
            else R.string.wallpaper_gallery_restore_system
        )

        adapter.submit(WallpaperCatalog.getAll(), activeSpec?.id)
    }

    private fun openFullscreenPreview(spec: LauncherWallpaperSpec) {
        previewingSpec = spec
        txtPreviewWallpaperCategory.text = spec.category.uppercase()
        txtPreviewWallpaperTitle.text = spec.title
        updateFullscreenActiveBadge(spec)

        layoutWallpaperFullscreenPreview.visibility = View.VISIBLE
        layoutWallpaperFullscreenPreview.alpha = 0f
        layoutWallpaperFullscreenPreview.animate().alpha(1f).setDuration(180L).start()

        val seq = previewLoadSeq.incrementAndGet()
        val dm = resources.displayMetrics
        val reqW = dm.widthPixels.coerceIn(720, 1440)
        val reqH = dm.heightPixels.coerceIn(1280, 2560)
        ioExecutor.execute {
            val decoded = WallpaperCatalog.decodeSampledBitmap(
                resources = resources,
                resId = spec.drawableResId,
                reqWidth = reqW,
                reqHeight = reqH,
                preferRgb565 = false
            )
            runOnUiThread {
                if (isFinishing || isDestroyed || seq != previewLoadSeq.get()) {
                    if (decoded != null && !decoded.isRecycled) decoded.recycle()
                    return@runOnUiThread
                }
                val old = previewBitmap
                previewBitmap = decoded
                if (decoded != null) {
                    imgWallpaperFullscreenPreview.setImageBitmap(decoded)
                } else {
                    imgWallpaperFullscreenPreview.setImageResource(spec.drawableResId)
                }
                if (old != null && old !== decoded && !old.isRecycled) {
                    old.recycle()
                }
            }
        }
    }

    private fun closeFullscreenPreview() {
        previewLoadSeq.incrementAndGet()
        layoutWallpaperFullscreenPreview.animate().cancel()
        layoutWallpaperFullscreenPreview.visibility = View.GONE
        imgWallpaperFullscreenPreview.setImageDrawable(null)
        previewBitmap?.let { bmp ->
            if (!bmp.isRecycled) bmp.recycle()
        }
        previewBitmap = null
        previewingSpec = null
    }

    private fun updateFullscreenActiveBadge(spec: LauncherWallpaperSpec) {
        val isActive = app.shortcutStorage.getActiveWallpaperId() == spec.id
        txtPreviewWallpaperActiveBadge.visibility = if (isActive) View.VISIBLE else View.GONE
    }

    private fun promptAndroidSystemTarget(spec: LauncherWallpaperSpec) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            val options = arrayOf(
                getString(R.string.wallpaper_gallery_system_target_home),
                getString(R.string.wallpaper_gallery_system_target_lock),
                getString(R.string.wallpaper_gallery_system_target_both)
            )
            AlertDialog.Builder(this)
                .setTitle(R.string.wallpaper_gallery_system_dialog_title)
                .setItems(options) { _, which ->
                    val target = when (which) {
                        0 -> SystemTarget.HOME
                        1 -> SystemTarget.LOCK
                        else -> SystemTarget.BOTH
                    }
                    applyToAndroidSystem(spec, target)
                }
                .setNegativeButton(R.string.cancel_btn, null)
                .show()
        } else {
            applyToAndroidSystem(spec, SystemTarget.HOME)
        }
    }

    private fun applyToAndroidSystem(spec: LauncherWallpaperSpec, target: SystemTarget) {
        isApplyingSystemWallpaper = true
        progressWallpaperApply.visibility = View.VISIBLE
        btnApplyToLauncher.isEnabled = false
        btnApplyToSystem.isEnabled = false
        btnCloseFullscreenPreview.isEnabled = false

        val dm = resources.displayMetrics
        val reqW = dm.widthPixels.coerceIn(1080, 2160)
        val reqH = dm.heightPixels.coerceIn(1920, 3840)

        ioExecutor.execute {
            var success = false
            var bmp: Bitmap? = null
            try {
                bmp = WallpaperCatalog.decodeSampledBitmap(
                    resources = resources,
                    resId = spec.drawableResId,
                    reqWidth = reqW,
                    reqHeight = reqH,
                    preferRgb565 = false
                )
                if (bmp != null) {
                    val wm = WallpaperManager.getInstance(applicationContext)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                        val flags = when (target) {
                            SystemTarget.HOME -> WallpaperManager.FLAG_SYSTEM
                            SystemTarget.LOCK -> WallpaperManager.FLAG_LOCK
                            SystemTarget.BOTH -> WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK
                        }
                        wm.setBitmap(bmp, null, true, flags)
                    } else {
                        wm.setBitmap(bmp)
                    }
                    success = true
                }
            } catch (_: Exception) {
                success = false
            } finally {
                if (bmp != null && !bmp.isRecycled) {
                    bmp.recycle()
                }
            }

            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                isApplyingSystemWallpaper = false
                progressWallpaperApply.visibility = View.GONE
                btnApplyToLauncher.isEnabled = true
                btnApplyToSystem.isEnabled = true
                btnCloseFullscreenPreview.isEnabled = true

                if (success) {
                    if (target == SystemTarget.HOME || target == SystemTarget.BOTH) {
                        app.shortcutStorage.restoreSystemDefaultWallpaper()
                        refreshStatusAndGrid()
                        updateFullscreenActiveBadge(spec)
                    }
                    val toastMsg = when (target) {
                        SystemTarget.HOME -> getString(R.string.wallpaper_gallery_applied_system_home_toast, spec.title)
                        SystemTarget.LOCK -> getString(R.string.wallpaper_gallery_applied_system_lock_toast, spec.title)
                        SystemTarget.BOTH -> getString(R.string.wallpaper_gallery_applied_system_both_toast, spec.title)
                    }
                    Toast.makeText(this, toastMsg, Toast.LENGTH_LONG).show()
                } else {
                    Toast.makeText(
                        this,
                        R.string.wallpaper_gallery_apply_system_error,
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    private inner class WallpaperGridAdapter(
        private val onItemClick: (LauncherWallpaperSpec) -> Unit
    ) : RecyclerView.Adapter<WallpaperGridAdapter.WallpaperHolder>() {

        private var items: List<LauncherWallpaperSpec> = emptyList()
        private var activeId: String? = null

        fun submit(newItems: List<LauncherWallpaperSpec>, newActiveId: String?) {
            items = newItems
            activeId = newActiveId
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): WallpaperHolder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_wallpaper_card, parent, false)
            return WallpaperHolder(view)
        }

        override fun onBindViewHolder(holder: WallpaperHolder, position: Int) {
            val spec = items[position]
            holder.bind(spec, spec.id == activeId)
        }

        override fun getItemCount(): Int = items.size

        inner class WallpaperHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
            private val cardRoot: MaterialCardView = itemView.findViewById(R.id.cardWallpaperRoot)
            private val imgThumb: ImageView = itemView.findViewById(R.id.imgWallpaperThumb)
            private val scrim: View = itemView.findViewById(R.id.viewWallpaperBottomScrim)
            private val txtActiveBadge: TextView = itemView.findViewById(R.id.txtWallpaperActiveBadge)
            private val txtCategory: TextView = itemView.findViewById(R.id.txtWallpaperCategory)
            private val txtTitle: TextView = itemView.findViewById(R.id.txtWallpaperTitle)
            private var boundWallpaperId: String? = null

            init {
                val density = itemView.resources.displayMetrics.density
                scrim.background = GradientDrawable(
                    GradientDrawable.Orientation.BOTTOM_TOP,
                    intArrayOf(
                        Color.parseColor("#EE06090F"),
                        Color.parseColor("#8806090F"),
                        Color.TRANSPARENT
                    )
                )
                txtActiveBadge.background = GradientDrawable().apply {
                    cornerRadius = 999f
                    setColor(Color.parseColor("#D9164E63"))
                    setStroke((1f * density).toInt().coerceAtLeast(1), Color.parseColor("#22D3EE"))
                }
            }

            fun bind(spec: LauncherWallpaperSpec, isActive: Boolean) {
                boundWallpaperId = spec.id
                txtCategory.text = spec.category.uppercase()
                txtTitle.text = spec.title
                txtActiveBadge.visibility = if (isActive) View.VISIBLE else View.GONE

                cardRoot.strokeColor = if (isActive) {
                    Color.parseColor("#22D3EE")
                } else {
                    Color.parseColor("#1E293B")
                }
                val density = itemView.resources.displayMetrics.density
                cardRoot.strokeWidth = ((if (isActive) 2.0f else 1.25f) * density).toInt().coerceAtLeast(1)

                val cached = thumbCache.get(spec.id)
                if (cached != null && !cached.isRecycled) {
                    imgThumb.setImageBitmap(cached)
                } else {
                    imgThumb.setImageDrawable(null)
                    val targetId = spec.id
                    ioExecutor.execute {
                        val decoded = WallpaperCatalog.decodeSampledBitmap(
                            resources = itemView.resources,
                            resId = spec.drawableResId,
                            reqWidth = 420,
                            reqHeight = 746,
                            preferRgb565 = true
                        )
                        if (decoded != null) {
                            thumbCache.put(targetId, decoded)
                        }
                        itemView.post {
                            if (boundWallpaperId == targetId) {
                                if (decoded != null && !decoded.isRecycled) {
                                    imgThumb.setImageBitmap(decoded)
                                } else {
                                    imgThumb.setImageResource(spec.drawableResId)
                                }
                            }
                        }
                    }
                }

                cardRoot.setOnClickListener { onItemClick(spec) }
            }
        }
    }
}
