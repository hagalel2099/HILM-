package com.nossouniverso.launcher.ui.settings

import android.content.Context
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import com.nossouniverso.launcher.NossoUniversoApp
import com.nossouniverso.launcher.R
import com.nossouniverso.launcher.data.ShortcutStorage
import com.nossouniverso.launcher.i18n.withHilmLocale
import com.nossouniverso.launcher.model.CoreSkinAvailabilityState
import com.nossouniverso.launcher.model.CoreSkinCatalogEntry
import com.nossouniverso.launcher.model.CoreSkinHudColorMode
import com.nossouniverso.launcher.model.CoreSkinSpec
import com.nossouniverso.launcher.model.CoreSkinTier
import com.nossouniverso.launcher.ui.views.HilmCoreView
import com.nossouniverso.launcher.ui.views.HilmTransitionAnimator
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
    private lateinit var previewHilmCoreView: HilmCoreView
    private lateinit var progressBar: ProgressBar
    private lateinit var txtPreviewSkinName: TextView
    private lateinit var txtPreviewSkinMeta: TextView
    private lateinit var txtPreviewSkinDescription: TextView
    private lateinit var txtPreviewError: TextView
    private lateinit var switchPreviewHarmonizeHud: SwitchCompat
    private lateinit var switchPreviewTelemetry: SwitchCompat
    private lateinit var btnPreviewAcquire: Button
    private lateinit var btnPreviewInstall: Button
    private lateinit var btnPreviewApply: Button
    private lateinit var btnPreviewRemove: Button

    private val ioExecutor = Executors.newSingleThreadExecutor()
    private var targetSkinId: String = ""
    private var currentEntry: CoreSkinCatalogEntry? = null
    private var basePreviewSpec: CoreSkinSpec? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_core_skin_preview)
        app = application as NossoUniversoApp

        targetSkinId = intent.getStringExtra(EXTRA_SKIN_ID).orEmpty().trim()
        if (targetSkinId.isEmpty()) {
            finish()
            return
        }

        previewHilmCoreView = findViewById(R.id.previewHilmCoreView)
        progressBar = findViewById(R.id.progressCoreSkinPreview)
        txtPreviewSkinName = findViewById(R.id.txtPreviewSkinName)
        txtPreviewSkinMeta = findViewById(R.id.txtPreviewSkinMeta)
        txtPreviewSkinDescription = findViewById(R.id.txtPreviewSkinDescription)
        txtPreviewError = findViewById(R.id.txtPreviewError)
        switchPreviewHarmonizeHud = findViewById(R.id.switchPreviewHarmonizeHud)
        switchPreviewTelemetry = findViewById(R.id.switchPreviewTelemetry)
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
    }

    override fun onPause() {
        previewHilmCoreView.setHostResumed(false)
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
                    bindEntryMetadata(prepared.entry)
                    applySpecToPreviewView()
                    refreshActionButtons()
                }.onFailure { err ->
                    val fallbackEntry = app.coreSkinManager.findEntry(targetSkinId)
                    if (fallbackEntry != null) {
                        currentEntry = fallbackEntry
                        bindEntryMetadata(fallbackEntry)
                    }
                    txtPreviewError.visibility = View.VISIBLE
                    txtPreviewError.text = err.message ?: getString(R.string.core_skin_preview_load_error)
                    refreshActionButtons()
                }
            }
        }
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
        previewHilmCoreView.applyCoreSkin(effectiveSpec)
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
        if (isEmbeddedBuiltInSkin(refreshed.skinId)) {
            btnPreviewAcquire.visibility = View.GONE
            btnPreviewInstall.visibility = View.GONE
            btnPreviewRemove.visibility = View.GONE
            if (refreshed.isCompatible) {
                btnPreviewApply.visibility = View.VISIBLE
                val isActive = state == CoreSkinAvailabilityState.ACTIVE
                btnPreviewApply.isEnabled = !isActive
                btnPreviewApply.text = if (isActive) {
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

        if (state == CoreSkinAvailabilityState.INSTALLED || state == CoreSkinAvailabilityState.ACTIVE) {
            btnPreviewApply.visibility = View.VISIBLE
            btnPreviewApply.isEnabled = state != CoreSkinAvailabilityState.ACTIVE
            btnPreviewApply.text = if (state == CoreSkinAvailabilityState.ACTIVE) {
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
        if (app.coreSkinManager.applySkin(entry.skinId)) {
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
        private const val BATIMENTO_CARDIACO_SKIN_ID = "batimento_cardiaco"
        private const val CIDADELA_ORBITAL_SKIN_ID = "cidadela_orbital"
        private const val FENDA_DIMENSIONAL_SKIN_ID = "fenda_dimensional"
        private val EMBEDDED_BUILTIN_SKIN_IDS = setOf(
            REATOR_SOLAR_SKIN_ID,
            LUMEN_SOLAR_SKIN_ID,
            DRAGAO_PLASMA_SKIN_ID,
            VORTICE_NEBULOSA_SKIN_ID,
            SINGULARIDADE_ABISSAL_SKIN_ID,
            KITSUNE_ASTRAL_SKIN_ID,
            BATIMENTO_CARDIACO_SKIN_ID,
            CIDADELA_ORBITAL_SKIN_ID,
            FENDA_DIMENSIONAL_SKIN_ID
        )

        private fun isEmbeddedBuiltInSkin(skinId: String): Boolean {
            return skinId in EMBEDDED_BUILTIN_SKIN_IDS
        }
    }
}
