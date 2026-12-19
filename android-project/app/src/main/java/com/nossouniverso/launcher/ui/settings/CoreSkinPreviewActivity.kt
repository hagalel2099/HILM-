package com.nossouniverso.launcher.ui.settings

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import com.nossouniverso.launcher.NossoUniversoApp
import com.nossouniverso.launcher.R
import com.nossouniverso.launcher.data.ShortcutStorage
import com.nossouniverso.launcher.data.WallpaperCatalog
import com.nossouniverso.launcher.i18n.withHilmLocale
import com.nossouniverso.launcher.model.CoreSizeMode
import com.nossouniverso.launcher.model.CoreSkinAvailabilityState
import com.nossouniverso.launcher.model.CoreSkinCatalogEntry
import com.nossouniverso.launcher.model.CoreSkinHudColorMode
import com.nossouniverso.launcher.model.CoreSkinSpec
import com.nossouniverso.launcher.model.CoreSkinTier
import com.nossouniverso.launcher.model.SkinDimensionSpec
import com.nossouniverso.launcher.ui.views.HilmCoreView
import com.nossouniverso.launcher.ui.views.HilmTransitionAnimator
import com.nossouniverso.launcher.ui.views.IriunayaHudOverlayView
import java.util.concurrent.Executors

/**
 * Interactive preview screen using the real HilmCoreView renderer.
 * Previewing never alters ShortcutStorage or forces acquisition/installation;
 * exiting without applying preserves the user's prior nucleus appearance.
 */
class CoreSkinPreviewActivity : AppCompatActivity() {

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase.withHilmLocale(ShortcutStorage(newBase)))
    }

    private lateinit var app: NossoUniversoApp
    private lateinit var previewIriunayaHudOverlay: IriunayaHudOverlayView
    private lateinit var previewHilmCoreView: HilmCoreView
    private val previewCoreBoundsScratch = RectF()
    private lateinit var progressBar: ProgressBar
    private lateinit var txtPreviewSkinName: TextView
    private lateinit var txtPreviewSkinMeta: TextView
    private lateinit var txtPreviewSkinDescription: TextView
    private lateinit var txtPreviewError: TextView
    private lateinit var switchPreviewHarmonizeHud: SwitchCompat
    private lateinit var switchPreviewTelemetry: SwitchCompat
    private lateinit var layoutPreviewSizeSelector: LinearLayout
    private lateinit var btnPreviewSizeCompact: TextView
    private lateinit var btnPreviewSizeExpanded: TextView
    private lateinit var btnPreviewSizeImmersive: TextView
    private lateinit var btnPreviewApplyRecommendedWallpaper: Button
    private lateinit var btnPreviewAcquire: Button
    private lateinit var btnPreviewInstall: Button
    private lateinit var btnPreviewApply: Button
    private lateinit var btnPreviewRemove: Button

    private val ioExecutor = Executors.newSingleThreadExecutor()
    private var targetSkinId: String = ""
    private var currentEntry: CoreSkinCatalogEntry? = null
    private var basePreviewSpec: CoreSkinSpec? = null
    private var selectedSizeMode: CoreSizeMode = CoreSizeMode.COMPACT
    private var persistedSizeMode: CoreSizeMode = CoreSizeMode.COMPACT

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_core_skin_preview)
        app = application as NossoUniversoApp

        targetSkinId = intent.getStringExtra(EXTRA_SKIN_ID).orEmpty().trim()
        if (targetSkinId.isEmpty()) {
            finish()
            return
        }

        previewIriunayaHudOverlay = findViewById(R.id.previewIriunayaHudOverlay)
        previewIriunayaHudOverlay.setInteractiveSelectorEnabled(false)
        previewHilmCoreView = findViewById(R.id.previewHilmCoreView)
        previewHilmCoreView.enforceLauncherSafeMargins = false
        previewHilmCoreView.onRenderBoundsChanged = { rect ->
            syncPreviewIriunayaHudCoreBounds(rect)
        }
        previewHilmCoreView.onVoiceAmplitudeChanged = { amp ->
            if (::previewIriunayaHudOverlay.isInitialized) {
                previewIriunayaHudOverlay.setVoiceAmplitude(amp)
            }
        }
        previewIriunayaHudOverlay.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            syncPreviewIriunayaHudCoreBounds()
        }
        progressBar = findViewById(R.id.progressCoreSkinPreview)
        txtPreviewSkinName = findViewById(R.id.txtPreviewSkinName)
        txtPreviewSkinMeta = findViewById(R.id.txtPreviewSkinMeta)
        txtPreviewSkinDescription = findViewById(R.id.txtPreviewSkinDescription)
        txtPreviewError = findViewById(R.id.txtPreviewError)
        switchPreviewHarmonizeHud = findViewById(R.id.switchPreviewHarmonizeHud)
        switchPreviewTelemetry = findViewById(R.id.switchPreviewTelemetry)
        layoutPreviewSizeSelector = findViewById(R.id.layoutPreviewSizeSelector)
        btnPreviewSizeCompact = findViewById(R.id.btnPreviewSizeCompact)
        btnPreviewSizeExpanded = findViewById(R.id.btnPreviewSizeExpanded)
        btnPreviewSizeImmersive = findViewById(R.id.btnPreviewSizeImmersive)
        btnPreviewApplyRecommendedWallpaper = findViewById(R.id.btnPreviewApplyRecommendedWallpaper)
        btnPreviewAcquire = findViewById(R.id.btnPreviewAcquire)
        btnPreviewInstall = findViewById(R.id.btnPreviewInstall)
        btnPreviewApply = findViewById(R.id.btnPreviewApply)
        btnPreviewRemove = findViewById(R.id.btnPreviewRemove)

        findViewById<Button>(R.id.btnCloseCoreSkinPreview).setOnClickListener {
            finish()
        }

        val initialHudHarmonize = app.shortcutStorage.getCoreSkinHudColorMode() == CoreSkinHudColorMode.HARMONIZE_HUD
        switchPreviewHarmonizeHud.isChecked = initialHudHarmonize
        switchPreviewHarmonizeHud.setOnCheckedChangeListener { _, _ ->
            applySpecToPreviewView()
        }

        switchPreviewTelemetry.setOnCheckedChangeListener { _, checked ->
            if (checked) {
                previewHilmCoreView.updateBatteryTelemetry(78, true)
                previewHilmCoreView.updateNotificationTelemetry(4)
            } else {
                previewHilmCoreView.updateBatteryTelemetry(100, false)
                previewHilmCoreView.updateNotificationTelemetry(0)
            }
        }

        btnPreviewSizeCompact.setOnClickListener { selectPreviewSizeMode(CoreSizeMode.COMPACT) }
        btnPreviewSizeExpanded.setOnClickListener { selectPreviewSizeMode(CoreSizeMode.EXPANDED) }
        btnPreviewSizeImmersive.setOnClickListener { selectPreviewSizeMode(CoreSizeMode.IMMERSIVE) }
        btnPreviewApplyRecommendedWallpaper.setOnClickListener { handleApplyRecommendedWallpaperClick() }

        previewHilmCoreView.setOnClickListener {
            previewHilmCoreView.triggerInteractionBurst()
        }

        btnPreviewAcquire.setOnClickListener { handleAcquireClick() }
        btnPreviewInstall.setOnClickListener { handleInstallClick() }
        btnPreviewApply.setOnClickListener { handleApplyClick() }
        btnPreviewRemove.setOnClickListener { handleRemoveClick() }

        loadPreviewAsync()
    }

    override fun onResume() {
        super.onResume()
        previewHilmCoreView.setHostResumed(true)
        previewIriunayaHudOverlay.setHostResumed(true)
        if (basePreviewSpec != null) {
            applySpecToPreviewView()
        }
        refreshRecommendedWallpaperButton()
    }

    override fun onPause() {
        previewHilmCoreView.setHostResumed(false)
        previewIriunayaHudOverlay.setHostResumed(false)
        super.onPause()
    }

    override fun onDestroy() {
        previewHilmCoreView.applyCoreSkin(null)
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

    private fun loadPreviewAsync() {
        progressBar.visibility = View.VISIBLE
        txtPreviewError.visibility = View.GONE
        ioExecutor.execute {
            val result = app.coreSkinManager.preparePreview(targetSkinId)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                progressBar.visibility = View.GONE
                result.onSuccess { prepared ->
                    currentEntry = prepared.entry
                    basePreviewSpec = prepared.spec
                    persistedSizeMode = app.coreSkinManager.getSizeModeForSkin(
                        prepared.entry.skinId,
                        prepared.spec.dimensionSpec
                    )
                    selectedSizeMode = persistedSizeMode
                    bindEntryMetadata(prepared.entry)
                    bindDimensionModeSelector(prepared.spec.dimensionSpec)
                    refreshRecommendedWallpaperButton()
                    applySpecToPreviewView()
                    refreshActionButtons()
                }.onFailure { err ->
                    val fallbackEntry = app.coreSkinManager.findEntry(targetSkinId)
                    if (fallbackEntry != null) {
                        currentEntry = fallbackEntry
                        bindEntryMetadata(fallbackEntry)
                    }
                    layoutPreviewSizeSelector.visibility = View.GONE
                    btnPreviewApplyRecommendedWallpaper.visibility = View.GONE
                    txtPreviewError.visibility = View.VISIBLE
                    txtPreviewError.text = err.message ?: getString(R.string.core_skin_preview_load_error)
                    refreshActionButtons()
                }
            }
        }
    }

    private fun refreshRecommendedWallpaperButton() {
        val wallpaperId = basePreviewSpec?.recommendedWallpaperId
            ?: currentEntry?.recommendedWallpaperId
        val wallpaperSpec = WallpaperCatalog.findById(wallpaperId)
        if (wallpaperSpec == null) {
            btnPreviewApplyRecommendedWallpaper.visibility = View.GONE
            return
        }
        val isActive = !app.shortcutStorage.isUseSystemWallpaper() &&
            app.shortcutStorage.getActiveWallpaperId() == wallpaperSpec.id
        btnPreviewApplyRecommendedWallpaper.visibility = View.VISIBLE
        if (isActive) {
            btnPreviewApplyRecommendedWallpaper.text =
                getString(R.string.core_skin_recommended_wallpaper_applied_btn)
            btnPreviewApplyRecommendedWallpaper.backgroundTintList =
                ColorStateList.valueOf(Color.parseColor("#164E63"))
            btnPreviewApplyRecommendedWallpaper.setTextColor(Color.parseColor("#ECFEFF"))
        } else {
            btnPreviewApplyRecommendedWallpaper.text =
                getString(R.string.core_skin_apply_recommended_wallpaper)
            btnPreviewApplyRecommendedWallpaper.backgroundTintList =
                ColorStateList.valueOf(Color.parseColor("#0D1B2E"))
            btnPreviewApplyRecommendedWallpaper.setTextColor(Color.parseColor("#22D3EE"))
        }
    }

    private fun handleApplyRecommendedWallpaperClick() {
        val wallpaperId = basePreviewSpec?.recommendedWallpaperId
            ?: currentEntry?.recommendedWallpaperId
        val wallpaperSpec = WallpaperCatalog.findById(wallpaperId) ?: return
        app.shortcutStorage.setActiveWallpaperId(wallpaperSpec.id)
        refreshRecommendedWallpaperButton()
        Toast.makeText(
            this,
            getString(R.string.core_skin_recommended_wallpaper_applied_toast, wallpaperSpec.title),
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun bindEntryMetadata(entry: CoreSkinCatalogEntry) {
        txtPreviewSkinName.text = entry.name
        val isBuiltInCatalogSkin = isEmbeddedBuiltInSkin(entry.skinId)
        val tierLabel = if (!isBuiltInCatalogSkin && entry.commerce.tier == CoreSkinTier.COMMERCIAL) {
            entry.commerce.priceLabel.ifBlank { getString(R.string.core_skin_tier_commercial) }
        } else {
            getString(R.string.core_skin_tier_free)
        }
        txtPreviewSkinMeta.text = getString(
            R.string.core_skin_meta_format,
            entry.author,
            entry.version,
            tierLabel
        )
        txtPreviewSkinDescription.text = entry.description
        switchPreviewHarmonizeHud.isEnabled = basePreviewSpec?.allowsHudHarmonize ?: true
    }

    private fun bindDimensionModeSelector(dimSpec: SkinDimensionSpec) {
        val supported = dimSpec.supportedModes
        if (supported.isEmpty()) {
            layoutPreviewSizeSelector.visibility = View.GONE
            return
        }
        layoutPreviewSizeSelector.visibility = View.VISIBLE
        selectedSizeMode = dimSpec.resolveMode(selectedSizeMode)
        configureSizeChip(btnPreviewSizeCompact, CoreSizeMode.COMPACT, supported)
        configureSizeChip(btnPreviewSizeExpanded, CoreSizeMode.EXPANDED, supported)
        configureSizeChip(btnPreviewSizeImmersive, CoreSizeMode.IMMERSIVE, supported)
    }

    private fun configureSizeChip(
        chip: TextView,
        mode: CoreSizeMode,
        supported: Set<CoreSizeMode>
    ) {
        val isSupported = mode in supported
        chip.visibility = if (isSupported) View.VISIBLE else View.GONE
        chip.isEnabled = isSupported && supported.size > 1
        chip.isClickable = isSupported && supported.size > 1
        if (!isSupported) return

        val isSelected = selectedSizeMode == mode
        val density = resources.displayMetrics.density
        chip.background = GradientDrawable().apply {
            cornerRadius = 8f * density
            if (isSelected) {
                setColor(Color.parseColor("#164E63"))
                setStroke((1.2f * density).toInt().coerceAtLeast(1), Color.parseColor("#22D3EE"))
            } else {
                setColor(Color.TRANSPARENT)
            }
        }
        chip.setTextColor(
            if (isSelected) Color.parseColor("#ECFEFF") else Color.parseColor("#94A3B8")
        )
        chip.alpha = if (supported.size <= 1 && !isSelected) 0.55f else 1f
    }

    private fun selectPreviewSizeMode(mode: CoreSizeMode) {
        val dimSpec = basePreviewSpec?.dimensionSpec ?: return
        if (!dimSpec.supports(mode)) return
        val resolved = dimSpec.resolveMode(mode)
        if (selectedSizeMode == resolved) return
        selectedSizeMode = resolved
        bindDimensionModeSelector(dimSpec)
        if (previewHilmCoreView.getCurrentSkinId() == basePreviewSpec?.skinId) {
            previewHilmCoreView.setCoreSizeMode(selectedSizeMode)
        } else {
            applySpecToPreviewView()
        }
        refreshActionButtons()
    }

    private fun applySpecToPreviewView() {
        val baseSpec = basePreviewSpec ?: return
        val useHudColors = switchPreviewHarmonizeHud.isChecked
        val primary = app.shortcutStorage.parseColorSafe(
            app.shortcutStorage.getHudPrimaryAccentHex(),
            Color.parseColor(ShortcutStorage.DEFAULT_PRIMARY_ACCENT_HEX)
        )
        val secondary = app.shortcutStorage.parseColorSafe(
            app.shortcutStorage.getHudSecondaryAccentHex(),
            Color.parseColor(ShortcutStorage.DEFAULT_SECONDARY_ACCENT_HEX)
        )
        val glow = app.shortcutStorage.getHudGlowIntensity()

        val effectiveSpec = app.coreSkinManager.applyHudColorModeIfNeeded(
            spec = baseSpec,
            primaryAccentColor = primary,
            secondaryAccentColor = secondary,
            glowIntensityPercent = glow,
            customAccentEnabled = true,
            overrideHudMode = if (useHudColors) {
                CoreSkinHudColorMode.HARMONIZE_HUD
            } else {
                CoreSkinHudColorMode.ORIGINAL
            }
        )
        selectedSizeMode = effectiveSpec.dimensionSpec.resolveMode(selectedSizeMode)
        previewHilmCoreView.applyCoreSkin(effectiveSpec, selectedSizeMode)
        previewIriunayaHudOverlay.updateActiveSkin(
            effectiveSpec,
            app.shortcutStorage.isIriunayaEntityHudEnabled()
        )
        previewIriunayaHudOverlay.setVoiceAmplitude(previewHilmCoreView.getVoiceAmplitude())
        previewHilmCoreView.post { syncPreviewIriunayaHudCoreBounds() }
    }

    private fun syncPreviewIriunayaHudCoreBounds(bounds: RectF? = null) {
        if (!::previewIriunayaHudOverlay.isInitialized || !::previewHilmCoreView.isInitialized) return
        if (previewIriunayaHudOverlay.visibility != View.VISIBLE) return
        val rect = bounds ?: previewCoreBoundsScratch.also { previewHilmCoreView.getRenderBounds(it) }
        if (rect.isEmpty || previewHilmCoreView.width <= 0 || previewHilmCoreView.height <= 0) return
        val centerX = previewHilmCoreView.left + previewHilmCoreView.translationX + rect.centerX() - previewIriunayaHudOverlay.left
        val bottomY = previewHilmCoreView.top + previewHilmCoreView.translationY + rect.bottom - previewIriunayaHudOverlay.top
        previewIriunayaHudOverlay.syncCoreBounds(centerX, bottomY, rect.width())
    }

    private fun refreshActionButtons() {
        val refreshed = app.coreSkinManager.findEntry(targetSkinId) ?: currentEntry
        currentEntry = refreshed
        if (refreshed == null) {
            btnPreviewAcquire.visibility = View.GONE
            btnPreviewInstall.visibility = View.GONE
            btnPreviewApply.visibility = View.GONE
            btnPreviewRemove.visibility = View.GONE
            return
        }

        val state = refreshed.availabilityState
        val isActive = state == CoreSkinAvailabilityState.ACTIVE
        val hasPendingSizeChange = isActive && selectedSizeMode != persistedSizeMode
        val isAppliedUpToDate = isActive && !hasPendingSizeChange

        if (isEmbeddedBuiltInSkin(refreshed.skinId)) {
            btnPreviewAcquire.visibility = View.GONE
            btnPreviewInstall.visibility = View.GONE
            btnPreviewRemove.visibility = View.GONE
            if (refreshed.isCompatible) {
                btnPreviewApply.visibility = View.VISIBLE
                btnPreviewApply.isEnabled = !isAppliedUpToDate
                btnPreviewApply.text = if (isAppliedUpToDate) {
                    getString(R.string.core_skin_status_applied)
                } else {
                    getString(R.string.core_skin_action_apply)
                }
            } else {
                btnPreviewApply.visibility = View.GONE
            }
            return
        }

        btnPreviewAcquire.visibility = if (state == CoreSkinAvailabilityState.AVAILABLE_COMMERCIAL) View.VISIBLE else View.GONE
        btnPreviewInstall.visibility = if (
            state == CoreSkinAvailabilityState.ACQUIRED_NOT_INSTALLED ||
            state == CoreSkinAvailabilityState.AVAILABLE_FREE
        ) {
            View.VISIBLE
        } else {
            View.GONE
        }

        if (state == CoreSkinAvailabilityState.INSTALLED || isActive) {
            btnPreviewApply.visibility = View.VISIBLE
            btnPreviewApply.isEnabled = !isAppliedUpToDate
            btnPreviewApply.text = if (isAppliedUpToDate) {
                getString(R.string.core_skin_status_applied)
            } else {
                getString(R.string.core_skin_action_apply)
            }
            btnPreviewRemove.visibility = View.VISIBLE
        } else {
            btnPreviewApply.visibility = View.GONE
            btnPreviewRemove.visibility = View.GONE
        }
    }

    private fun handleAcquireClick() {
        val entry = currentEntry ?: return
        if (isEmbeddedBuiltInSkin(entry.skinId)) return
        val priceInfo = entry.commerce.priceLabel.ifBlank { getString(R.string.core_skin_tier_commercial) }
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.core_skin_acquire_dialog_title, entry.name))
            .setMessage(getString(R.string.core_skin_acquire_dialog_msg, entry.name, priceInfo, entry.commerce.sku))
            .setPositiveButton(R.string.core_skin_action_acquire) { _, _ ->
                app.coreSkinManager.acquireSkin(entry.skinId).onSuccess {
                    refreshActionButtons()
                    Toast.makeText(
                        this,
                        getString(R.string.core_skin_acquired_toast, entry.name),
                        Toast.LENGTH_SHORT
                    ).show()
                }.onFailure { err ->
                    Toast.makeText(
                        this,
                        err.message ?: getString(R.string.core_skin_operation_error),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
            .setNegativeButton(R.string.cancel_btn, null)
            .show()
    }

    private fun handleInstallClick() {
        val entry = currentEntry ?: return
        btnPreviewInstall.isEnabled = false
        btnPreviewInstall.text = getString(R.string.core_skin_installing_short)
        ioExecutor.execute {
            val res = app.coreSkinManager.installCatalogSkin(entry.skinId)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                btnPreviewInstall.isEnabled = true
                btnPreviewInstall.text = getString(R.string.core_skin_action_install)
                res.onSuccess {
                    refreshActionButtons()
                    Toast.makeText(
                        this,
                        getString(R.string.core_skin_installed_toast, entry.name),
                        Toast.LENGTH_SHORT
                    ).show()
                }.onFailure { err ->
                    Toast.makeText(
                        this,
                        err.message ?: getString(R.string.core_skin_operation_error),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    private fun handleApplyClick() {
        val entry = currentEntry ?: return
        if (isEmbeddedBuiltInSkin(entry.skinId) && !entry.isInstalled) {
            btnPreviewApply.isEnabled = false
            ioExecutor.execute {
                val installRes = app.coreSkinManager.installCatalogSkin(entry.skinId)
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    installRes.onSuccess {
                        applyInstalledSkinNow(entry)
                    }.onFailure { err ->
                        refreshActionButtons()
                        Toast.makeText(
                            this,
                            err.message ?: getString(R.string.core_skin_operation_error),
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
            return
        }
        applyInstalledSkinNow(entry)
    }

    private fun applyInstalledSkinNow(entry: CoreSkinCatalogEntry) {
        val savedMode = app.coreSkinManager.setSizeModeForSkin(
            skinId = entry.skinId,
            mode = selectedSizeMode,
            dimensionSpec = basePreviewSpec?.dimensionSpec
        )
        if (app.coreSkinManager.applySkin(entry.skinId)) {
            persistedSizeMode = savedMode
            selectedSizeMode = savedMode
            basePreviewSpec?.dimensionSpec?.let { bindDimensionModeSelector(it) }
            refreshActionButtons()
            val activeTheme = app.shortcutStorage.getLauncherTheme()
            val msg = when {
                activeTheme == ShortcutStorage.THEME_LUNA -> getString(R.string.core_skin_applied_luna_note, entry.name)
                activeTheme == ShortcutStorage.THEME_HAGALEL -> getString(R.string.core_skin_applied_hagalel_note, entry.name)
                !app.shortcutStorage.isMainCoreVisible() ->
                    getString(R.string.core_skin_applied_hidden_note, entry.name)
                else -> getString(R.string.core_skin_applied_toast, entry.name)
            }
            Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
        } else {
            refreshActionButtons()
        }
    }

    private fun handleRemoveClick() {
        val entry = currentEntry ?: return
        AlertDialog.Builder(this)
            .setTitle(R.string.core_skin_remove_dialog_title)
            .setMessage(getString(R.string.core_skin_remove_dialog_msg, entry.name))
            .setPositiveButton(R.string.core_skin_action_remove) { _, _ ->
                app.coreSkinManager.uninstallSkin(entry.skinId)
                persistedSizeMode = CoreSizeMode.COMPACT
                selectedSizeMode = CoreSizeMode.COMPACT
                basePreviewSpec?.dimensionSpec?.let { bindDimensionModeSelector(it) }
                refreshActionButtons()
                Toast.makeText(this, R.string.core_skin_removed_toast, Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(R.string.cancel_btn, null)
            .show()
    }

    companion object {
        const val EXTRA_SKIN_ID = "extra_core_skin_id"
        private const val REATOR_SOLAR_SKIN_ID = "reator_solar"
        private const val LUMEN_SOLAR_SKIN_ID = "lumen_solar"
        private const val DRAGAO_PLASMA_SKIN_ID = "dragao_plasma"
        private const val VORTICE_NEBULOSA_SKIN_ID = "vortice_nebulosa"
        private const val SINGULARIDADE_ABISSAL_SKIN_ID = "singularidade_abissal"
        private const val KITSUNE_ASTRAL_SKIN_ID = "kitsune_astral"
        private const val CIDADELA_ORBITAL_SKIN_ID = "cidadela_orbital"
        private const val FENDA_DIMENSIONAL_SKIN_ID = "fenda_dimensional"
        private const val AMORE_HOLOGRAFICA_SKIN_ID = "amore_holografica"
        private const val HAGALEL_SKIN_ID = "hagalel"
        private const val IRIS_HOLOGRAFICA_SKIN_ID = "iris_holografica"
        private const val MAYA_HOLOGRAFICA_SKIN_ID = "maya_holografica"
        private const val LUNA_HOLOGRAFICA_SKIN_ID = "luna_holografica"
        private const val RELIQUIA_ASTRAL_SKIN_ID = "reliquia_astral"
        private const val ESFERA_PRIMORDIAL_SKIN_ID = "esfera_primordial"
        private const val RUNA_CIBERNETICA_SKIN_ID = "runa_cibernetica"
        private val EMBEDDED_BUILTIN_SKIN_IDS = setOf(
            REATOR_SOLAR_SKIN_ID,
            LUMEN_SOLAR_SKIN_ID,
            DRAGAO_PLASMA_SKIN_ID,
            VORTICE_NEBULOSA_SKIN_ID,
            SINGULARIDADE_ABISSAL_SKIN_ID,
            KITSUNE_ASTRAL_SKIN_ID,
            CIDADELA_ORBITAL_SKIN_ID,
            FENDA_DIMENSIONAL_SKIN_ID,
            AMORE_HOLOGRAFICA_SKIN_ID,
            HAGALEL_SKIN_ID,
            IRIS_HOLOGRAFICA_SKIN_ID,
            MAYA_HOLOGRAFICA_SKIN_ID,
            LUNA_HOLOGRAFICA_SKIN_ID,
            RELIQUIA_ASTRAL_SKIN_ID,
            ESFERA_PRIMORDIAL_SKIN_ID,
            RUNA_CIBERNETICA_SKIN_ID
        )

        private fun isEmbeddedBuiltInSkin(skinId: String): Boolean {
            return skinId in EMBEDDED_BUILTIN_SKIN_IDS
        }
    }
}
