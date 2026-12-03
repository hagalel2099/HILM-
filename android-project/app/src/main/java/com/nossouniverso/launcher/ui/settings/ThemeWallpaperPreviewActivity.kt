package com.nossouniverso.launcher.ui.settings

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.nossouniverso.launcher.NossoUniversoApp
import com.nossouniverso.launcher.R
import com.nossouniverso.launcher.data.ShortcutStorage
import com.nossouniverso.launcher.data.ThemeWallpaperManager
import com.nossouniverso.launcher.i18n.withHilmLocale
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.roundToInt

class ThemeWallpaperPreviewActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_THEME_ID = "extra_theme_id"
        const val EXTRA_PREVIEW_FILE_PATH = "extra_preview_file_path"
    }

    private lateinit var app: NossoUniversoApp
    private lateinit var wallpaperFramingView: WallpaperFramingView
    private lateinit var txtPreviewThemeTitle: TextView
    private lateinit var btnToggleHudGuides: Button
    private lateinit var txtPreviewZoomValue: TextView
    private lateinit var btnResetWallpaperFrame: Button
    private lateinit var seekPreviewZoom: SeekBar
    private lateinit var btnCancelWallpaperPreview: Button
    private lateinit var btnConfirmWallpaperPreview: Button

    private val bgExecutor = Executors.newSingleThreadExecutor()
    private var previewBitmap: Bitmap? = null
    private var previewFile: File? = null
    private var themeId: String = ""
    private var isUpdatingSlider = false
    private var committed = false

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase.withHilmLocale(ShortcutStorage(newBase)))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isStatusBarContrastEnforced = false
            window.isNavigationBarContrastEnforced = false
        }

        setContentView(R.layout.activity_theme_wallpaper_preview)
        app = application as NossoUniversoApp

        val previewRoot = findViewById<View>(R.id.previewRoot)
        WindowInsetsControllerCompat(window, previewRoot).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }

        val topOverlay = findViewById<View>(R.id.previewTopOverlay)
        val bottomOverlay = findViewById<View>(R.id.previewBottomOverlay)
        val basePadPx = (14f * resources.displayMetrics.density).toInt()
        ViewCompat.setOnApplyWindowInsetsListener(previewRoot) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            topOverlay.setPadding(
                basePadPx + bars.left,
                basePadPx + bars.top,
                basePadPx + bars.right,
                basePadPx / 2
            )
            bottomOverlay.setPadding(
                basePadPx + bars.left,
                basePadPx / 2,
                basePadPx + bars.right,
                basePadPx + bars.bottom
            )
            insets
        }
        ViewCompat.requestApplyInsets(previewRoot)

        wallpaperFramingView = findViewById(R.id.wallpaperFramingView)
        txtPreviewThemeTitle = findViewById(R.id.txtPreviewThemeTitle)
        btnToggleHudGuides = findViewById(R.id.btnToggleHudGuides)
        txtPreviewZoomValue = findViewById(R.id.txtPreviewZoomValue)
        btnResetWallpaperFrame = findViewById(R.id.btnResetWallpaperFrame)
        seekPreviewZoom = findViewById(R.id.seekPreviewZoom)
        btnCancelWallpaperPreview = findViewById(R.id.btnCancelWallpaperPreview)
        btnConfirmWallpaperPreview = findViewById(R.id.btnConfirmWallpaperPreview)

        themeId = ThemeWallpaperManager.normalizeThemeId(
            intent.getStringExtra(EXTRA_THEME_ID) ?: app.shortcutStorage.getLauncherTheme()
        )
        txtPreviewThemeTitle.text = ThemeWallpaperManager.getThemeDisplayName(this, themeId)

        val filePath = intent.getStringExtra(EXTRA_PREVIEW_FILE_PATH).orEmpty()
        val file = if (filePath.isNotBlank()) File(filePath) else null
        previewFile = file

        val decoded = if (file != null && file.exists()) {
            ThemeWallpaperManager.decodeWallpaperBitmap(file.absolutePath, 2560)
        } else {
            null
        }
        if (decoded == null) {
            Toast.makeText(this, R.string.theme_wallpaper_load_error, Toast.LENGTH_SHORT).show()
            cleanupTempPreviewFile()
            setResult(Activity.RESULT_CANCELED)
            finish()
            return
        }

        previewBitmap = decoded
        wallpaperFramingView.themeId = themeId
        wallpaperFramingView.bitmap = decoded
        wallpaperFramingView.showHudGuides = true
        updateZoomUi(wallpaperFramingView.zoom)
        updateGuideButtonLabel()

        wallpaperFramingView.onTransformChanged = { zoom, _, _ ->
            updateZoomUi(zoom)
        }

        seekPreviewZoom.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (!fromUser || isUpdatingSlider) return
                val targetZoom = (ThemeWallpaperManager.MIN_ZOOM + progress / 100f)
                    .coerceIn(ThemeWallpaperManager.MIN_ZOOM, ThemeWallpaperManager.MAX_ZOOM)
                wallpaperFramingView.setZoomKeepingCenter(targetZoom)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })

        btnToggleHudGuides.setOnClickListener {
            wallpaperFramingView.showHudGuides = !wallpaperFramingView.showHudGuides
            updateGuideButtonLabel()
        }

        btnResetWallpaperFrame.setOnClickListener {
            wallpaperFramingView.resetFraming()
        }

        btnCancelWallpaperPreview.setOnClickListener {
            cancelPreview()
        }

        btnConfirmWallpaperPreview.setOnClickListener {
            confirmPreview()
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                cancelPreview()
            }
        })
    }

    private fun updateZoomUi(zoom: Float) {
        val percent = (zoom * 100f).roundToInt().coerceIn(100, 300)
        txtPreviewZoomValue.text = getString(R.string.theme_wallpaper_zoom_format, percent)
        isUpdatingSlider = true
        seekPreviewZoom.progress = (percent - 100).coerceIn(0, 200)
        isUpdatingSlider = false
    }

    private fun updateGuideButtonLabel() {
        btnToggleHudGuides.text = getString(
            if (wallpaperFramingView.showHudGuides) R.string.theme_wallpaper_guides_hide
            else R.string.theme_wallpaper_guides_show
        )
    }

    private fun cancelPreview() {
        cleanupTempPreviewFile()
        setResult(Activity.RESULT_CANCELED)
        finish()
    }

    private fun confirmPreview() {
        val file = previewFile
        if (file == null || !file.exists()) {
            Toast.makeText(this, R.string.theme_wallpaper_save_error, Toast.LENGTH_SHORT).show()
            return
        }
        btnConfirmWallpaperPreview.isEnabled = false
        btnCancelWallpaperPreview.isEnabled = false
        val targetZoom = wallpaperFramingView.zoom
        val targetPanX = wallpaperFramingView.panX
        val targetPanY = wallpaperFramingView.panY

        bgExecutor.execute {
            val saved = ThemeWallpaperManager.commitPreviewWallpaper(
                context = applicationContext,
                storage = app.shortcutStorage,
                themeId = themeId,
                previewFile = file,
                zoom = targetZoom,
                panX = targetPanX,
                panY = targetPanY
            )
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (saved) {
                    committed = true
                    setResult(Activity.RESULT_OK)
                    finish()
                } else {
                    btnConfirmWallpaperPreview.isEnabled = true
                    btnCancelWallpaperPreview.isEnabled = true
                    Toast.makeText(
                        this,
                        R.string.theme_wallpaper_save_error,
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    private fun cleanupTempPreviewFile() {
        val file = previewFile ?: return
        if (!committed && file.exists()) {
            try {
                file.delete()
            } catch (_: Exception) {
            }
        }
    }

    override fun onDestroy() {
        bgExecutor.shutdownNow()
        wallpaperFramingView.bitmap = null
        previewBitmap?.let { bmp ->
            if (!bmp.isRecycled) bmp.recycle()
        }
        previewBitmap = null
        if (isFinishing && !committed) {
            cleanupTempPreviewFile()
        }
        super.onDestroy()
    }
}
