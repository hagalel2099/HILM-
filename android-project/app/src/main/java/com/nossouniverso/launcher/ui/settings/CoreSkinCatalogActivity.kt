package com.nossouniverso.launcher.ui.settings

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.util.LruCache
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.nossouniverso.launcher.NossoUniversoApp
import com.nossouniverso.launcher.R
import com.nossouniverso.launcher.data.ShortcutStorage
import com.nossouniverso.launcher.i18n.withHilmLocale
import com.nossouniverso.launcher.model.CoreSkinAvailabilityState
import com.nossouniverso.launcher.model.CoreSkinCatalogEntry
import com.nossouniverso.launcher.model.CoreSkinCommerceInfo
import com.nossouniverso.launcher.model.CoreSkinCompatibility
import com.nossouniverso.launcher.model.CoreSkinInstallSource
import com.nossouniverso.launcher.model.CoreSkinTier
import com.nossouniverso.launcher.ui.views.HilmTransitionAnimator
import java.util.concurrent.Executors

class CoreSkinCatalogActivity : AppCompatActivity() {

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase.withHilmLocale(ShortcutStorage(newBase)))
    }

    private lateinit var app: NossoUniversoApp
    private lateinit var txtActiveCoreSkinSummary: TextView
    private lateinit var txtLunaCoreSkinNotice: TextView
    private lateinit var btnImportCoreSkinPackage: Button
    private lateinit var btnRestoreAutoCoreSkin: Button
    private lateinit var recyclerCoreSkins: RecyclerView
    private lateinit var adapter: CoreSkinAdapter

    private val ioExecutor = Executors.newSingleThreadExecutor()
    private val coverCache = LruCache<String, Bitmap>(16)
    private var applyingSkinId: String? = null

    private val pickExternalPackageLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            importExternalPackageUri(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_core_skin_catalog)
        app = application as NossoUniversoApp

        txtActiveCoreSkinSummary = findViewById(R.id.txtActiveCoreSkinSummary)
        txtLunaCoreSkinNotice = findViewById(R.id.txtLunaCoreSkinNotice)
        btnImportCoreSkinPackage = findViewById(R.id.btnImportCoreSkinPackage)
        btnRestoreAutoCoreSkin = findViewById(R.id.btnRestoreAutoCoreSkin)
        recyclerCoreSkins = findViewById(R.id.recyclerCoreSkins)

        findViewById<Button>(R.id.btnBackFromCoreSkins).setOnClickListener {
            finish()
        }

        btnImportCoreSkinPackage.setOnClickListener {
            pickExternalPackageLauncher.launch(
                arrayOf(
                    "application/zip",
                    "application/x-zip-compressed",
                    "application/octet-stream",
                    "*/*"
                )
            )
        }

        btnRestoreAutoCoreSkin.setOnClickListener {
            applyAutoMode()
        }

        adapter = CoreSkinAdapter(
            onPreview = { entry -> openPreview(entry) },
            onAcquire = { entry -> confirmAcquire(entry) },
            onInstall = { entry -> installCatalogSkin(entry) },
            onApply = { entry -> applySkin(entry) },
            onRemove = { entry -> confirmRemove(entry) }
        )
        recyclerCoreSkins.layoutManager = LinearLayoutManager(this)
        recyclerCoreSkins.adapter = adapter

        refreshCatalog()
    }

    override fun onResume() {
        super.onResume()
        refreshCatalog()
    }

    override fun onDestroy() {
        coverCache.evictAll()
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

    private fun buildAutoEntry(selectedId: String): CoreSkinCatalogEntry {
        val isApplied = selectedId == ShortcutStorage.CORE_SKIN_AUTO
        return CoreSkinCatalogEntry(
            skinId = ShortcutStorage.CORE_SKIN_AUTO,
            name = getString(R.string.core_skin_auto_title),
            description = getString(R.string.core_skin_auto_description),
            author = getString(R.string.icon_pack_author_studio),
            version = "1.0",
            versionCode = 1,
            source = CoreSkinInstallSource.AUTO_THEME,
            commerce = CoreSkinCommerceInfo(tier = CoreSkinTier.FREE),
            compatibility = CoreSkinCompatibility(),
            isCompatible = true,
            isOwned = true,
            isInstalled = true,
            isApplied = isApplied,
            coverImageFilePath = null
        )
    }

    private fun refreshCatalog() {
        val selectedId = app.shortcutStorage.getSelectedCoreSkinId()
        val activeTheme = app.shortcutStorage.getLauncherTheme()
        val isLuna = activeTheme == ShortcutStorage.THEME_LUNA
        val isHagalel = activeTheme == ShortcutStorage.THEME_HAGALEL
        val isMainCoreVisible = app.shortcutStorage.isMainCoreVisible()
        when {
            isLuna -> {
                txtLunaCoreSkinNotice.visibility = View.VISIBLE
                txtLunaCoreSkinNotice.text = getString(R.string.core_skin_luna_preserved_notice)
                txtLunaCoreSkinNotice.setTextColor(ContextCompat.getColor(this, R.color.luna_white_blue))
            }
            isHagalel -> {
                txtLunaCoreSkinNotice.visibility = View.VISIBLE
                txtLunaCoreSkinNotice.text = getString(R.string.core_skin_hagalel_preserved_notice)
                txtLunaCoreSkinNotice.setTextColor(ContextCompat.getColor(this, R.color.hagalel_ember_orange))
            }
            !isMainCoreVisible -> {
                txtLunaCoreSkinNotice.visibility = View.VISIBLE
                txtLunaCoreSkinNotice.text = getString(R.string.core_skin_hidden_core_notice)
                txtLunaCoreSkinNotice.setTextColor(ContextCompat.getColor(this, R.color.hud_amber))
            }
            else -> {
                txtLunaCoreSkinNotice.visibility = View.GONE
            }
        }

        val externalEntries = app.coreSkinManager.getCatalogEntries()
        val activeExternal = externalEntries.firstOrNull { it.isApplied }
        txtActiveCoreSkinSummary.text = if (activeExternal != null) {
            when {
                isLuna -> getString(R.string.core_skin_summary_selected_luna_paused, activeExternal.name)
                isHagalel -> getString(R.string.core_skin_summary_selected_hagalel_paused, activeExternal.name)
                !isMainCoreVisible -> getString(R.string.core_skin_summary_selected_core_hidden, activeExternal.name)
                else -> getString(R.string.core_skin_summary_selected_format, activeExternal.name)
            }
        } else {
            getString(R.string.core_skin_summary_auto)
        }

        btnRestoreAutoCoreSkin.isEnabled = selectedId != ShortcutStorage.CORE_SKIN_AUTO

        val allCards = listOf(buildAutoEntry(selectedId)) + externalEntries
        adapter.submit(allCards)
    }

    private fun openPreview(entry: CoreSkinCatalogEntry) {
        if (!entry.isCompatible) {
            Toast.makeText(this, R.string.core_skin_incompatible_toast, Toast.LENGTH_SHORT).show()
            return
        }
        val intent = Intent(this, CoreSkinPreviewActivity::class.java).apply {
            putExtra(CoreSkinPreviewActivity.EXTRA_SKIN_ID, entry.skinId)
        }
        startActivity(intent)
        HilmTransitionAnimator.applyActivityEnterTransition(
            this,
            app.shortcutStorage.getTransitionConfig()
        )
    }

    private fun confirmAcquire(entry: CoreSkinCatalogEntry) {
        if (isEmbeddedBuiltInSkin(entry.skinId)) return
        val priceLabel = entry.commerce.priceLabel.ifBlank { getString(R.string.core_skin_tier_commercial) }
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.core_skin_acquire_dialog_title, entry.name))
            .setMessage(getString(R.string.core_skin_acquire_dialog_msg, entry.name, priceLabel, entry.commerce.sku))
            .setPositiveButton(R.string.core_skin_action_acquire) { _, _ ->
                app.coreSkinManager.acquireSkin(entry.skinId).onSuccess {
                    refreshCatalog()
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

    private fun installCatalogSkin(entry: CoreSkinCatalogEntry) {
        Toast.makeText(this, R.string.core_skin_installing_short, Toast.LENGTH_SHORT).show()
        ioExecutor.execute {
            val res = app.coreSkinManager.installCatalogSkin(entry.skinId)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                res.onSuccess {
                    coverCache.evictAll()
                    refreshCatalog()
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

    private fun importExternalPackageUri(uri: Uri) {
        btnImportCoreSkinPackage.isEnabled = false
        btnImportCoreSkinPackage.text = getString(R.string.core_skin_importing_package)

        ioExecutor.execute {
            val result = app.coreSkinManager.importExternalPackage(uri)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                btnImportCoreSkinPackage.isEnabled = true
                btnImportCoreSkinPackage.text = getString(R.string.core_skin_import_package)

                result.onSuccess { imported ->
                    coverCache.evictAll()
                    refreshCatalog()
                    AlertDialog.Builder(this)
                        .setTitle(R.string.core_skin_import_dialog_title)
                        .setMessage(getString(R.string.core_skin_import_dialog_msg, imported.name, imported.version))
                        .setPositiveButton(R.string.core_skin_action_apply) { _, _ ->
                            applySkin(imported)
                        }
                        .setNegativeButton(R.string.close_label, null)
                        .show()
                }.onFailure { err ->
                    Toast.makeText(
                        this,
                        err.message ?: getString(R.string.core_skin_import_error),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    private fun applyAutoMode() {
        app.coreSkinManager.applySkin(ShortcutStorage.CORE_SKIN_AUTO)
        refreshCatalog()
        Toast.makeText(this, R.string.core_skin_auto_applied_toast, Toast.LENGTH_SHORT).show()
    }

    private fun applySkin(entry: CoreSkinCatalogEntry) {
        if (entry.skinId == ShortcutStorage.CORE_SKIN_AUTO) {
            applyAutoMode()
            return
        }
        if (isEmbeddedBuiltInSkin(entry.skinId) && !entry.isInstalled) {
            if (applyingSkinId == entry.skinId) return
            applyingSkinId = entry.skinId
            adapter.notifyDataSetChanged()
            ioExecutor.execute {
                val installResult = app.coreSkinManager.installCatalogSkin(entry.skinId)
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    applyingSkinId = null
                    installResult.onSuccess {
                        coverCache.evictAll()
                        applyInstalledSkinNow(entry)
                    }.onFailure { err ->
                        refreshCatalog()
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
            refreshCatalog()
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
            refreshCatalog()
            Toast.makeText(this, R.string.core_skin_operation_error, Toast.LENGTH_SHORT).show()
        }
    }

    private fun confirmRemove(entry: CoreSkinCatalogEntry) {
        AlertDialog.Builder(this)
            .setTitle(R.string.core_skin_remove_dialog_title)
            .setMessage(getString(R.string.core_skin_remove_dialog_msg, entry.name))
            .setPositiveButton(R.string.core_skin_action_remove) { _, _ ->
                if (app.coreSkinManager.uninstallSkin(entry.skinId)) {
                    coverCache.evictAll()
                    refreshCatalog()
                    Toast.makeText(this, R.string.core_skin_removed_toast, Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton(R.string.cancel_btn, null)
            .show()
    }

    private inner class CoreSkinAdapter(
        private val onPreview: (CoreSkinCatalogEntry) -> Unit,
        private val onAcquire: (CoreSkinCatalogEntry) -> Unit,
        private val onInstall: (CoreSkinCatalogEntry) -> Unit,
        private val onApply: (CoreSkinCatalogEntry) -> Unit,
        private val onRemove: (CoreSkinCatalogEntry) -> Unit
    ) : RecyclerView.Adapter<CoreSkinAdapter.SkinHolder>() {

        private var items: List<CoreSkinCatalogEntry> = emptyList()

        fun submit(newItems: List<CoreSkinCatalogEntry>) {
            items = newItems
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): SkinHolder {
            val v = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_core_skin_card, parent, false)
            return SkinHolder(v)
        }

        override fun onBindViewHolder(holder: SkinHolder, position: Int) {
            holder.bind(items[position])
        }

        override fun getItemCount(): Int = items.size

        inner class SkinHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
            private val root: LinearLayout = itemView.findViewById(R.id.coreSkinCardRoot)
            private val imgCover: ImageView = itemView.findViewById(R.id.imgCoreSkinCover)
            private val txtTitle: TextView = itemView.findViewById(R.id.txtCoreSkinTitle)
            private val txtBadge: TextView = itemView.findViewById(R.id.txtCoreSkinStatusBadge)
            private val txtMeta: TextView = itemView.findViewById(R.id.txtCoreSkinMeta)
            private val txtCommercial: TextView = itemView.findViewById(R.id.txtCoreSkinCommercial)
            private val txtDescription: TextView = itemView.findViewById(R.id.txtCoreSkinDescription)
            private val btnPreview: Button = itemView.findViewById(R.id.btnCoreSkinPreview)
            private val btnAcquire: Button = itemView.findViewById(R.id.btnCoreSkinAcquire)
            private val btnInstall: Button = itemView.findViewById(R.id.btnCoreSkinInstall)
            private val btnApply: Button = itemView.findViewById(R.id.btnCoreSkinApply)
            private val btnRemove: Button = itemView.findViewById(R.id.btnCoreSkinRemove)

            fun bind(entry: CoreSkinCatalogEntry) {
                val state = entry.availabilityState
                val isAuto = entry.source == CoreSkinInstallSource.AUTO_THEME
                val isBuiltInCatalogSkin = isEmbeddedBuiltInSkin(entry.skinId)

                root.setBackgroundResource(
                    if (state == CoreSkinAvailabilityState.ACTIVE) {
                        R.drawable.bg_icon_pack_card_active
                    } else {
                        R.drawable.bg_icon_pack_card
                    }
                )

                txtTitle.text = entry.name
                txtDescription.text = entry.description

                if (isAuto) {
                    imgCover.setImageResource(R.drawable.nucleo_hilm_core)
                    txtMeta.text = getString(R.string.core_skin_auto_meta)
                    txtCommercial.text = getString(R.string.core_skin_tier_native)
                    txtCommercial.setTextColor(ContextCompat.getColor(itemView.context, R.color.hud_cyan))
                } else {
                    val key = "${entry.skinId}_${entry.versionCode}_${entry.coverImageFilePath.orEmpty()}"
                    val cached = coverCache.get(key)
                    if (cached != null && !cached.isRecycled) {
                        imgCover.setImageBitmap(cached)
                    } else {
                        val decoded = app.coreSkinManager.loadCoverBitmap(entry, 240)
                        if (decoded != null) {
                            coverCache.put(key, decoded)
                            imgCover.setImageBitmap(decoded)
                        } else {
                            imgCover.setImageResource(R.drawable.nucleo_hilm_core)
                        }
                    }

                    val sourceTag = if (entry.source == CoreSkinInstallSource.IMPORTED_EXTERNAL) {
                        getString(R.string.core_skin_source_imported)
                    } else {
                        getString(R.string.core_skin_source_catalog)
                    }
                    txtMeta.text = getString(R.string.core_skin_card_meta_format, entry.author, entry.version, sourceTag)

                    if (!isBuiltInCatalogSkin && entry.commerce.tier == CoreSkinTier.COMMERCIAL) {
                        val price = entry.commerce.priceLabel.ifBlank { getString(R.string.core_skin_tier_commercial) }
                        txtCommercial.text = if (entry.isOwned) {
                            getString(R.string.core_skin_commercial_owned_format, price)
                        } else {
                            getString(R.string.core_skin_commercial_price_format, price)
                        }
                        txtCommercial.setTextColor(ContextCompat.getColor(itemView.context, R.color.hud_amber))
                    } else {
                        txtCommercial.text = getString(R.string.core_skin_tier_free)
                        txtCommercial.setTextColor(ContextCompat.getColor(itemView.context, R.color.hud_cyan))
                    }
                }

                if (isBuiltInCatalogSkin) {
                    txtBadge.text = when {
                        !entry.isCompatible -> getString(R.string.core_skin_status_incompatible)
                        state == CoreSkinAvailabilityState.ACTIVE -> getString(R.string.core_skin_status_applied)
                        entry.isInstalled -> getString(R.string.core_skin_status_installed)
                        else -> getString(R.string.core_skin_status_available)
                    }
                    txtBadge.setTextColor(
                        ContextCompat.getColor(
                            itemView.context,
                            when {
                                !entry.isCompatible -> R.color.iris_copper_light
                                state == CoreSkinAvailabilityState.ACTIVE -> R.color.hud_cyan
                                else -> R.color.hud_text_secondary
                            }
                        )
                    )

                    btnPreview.visibility = View.VISIBLE
                    btnPreview.isEnabled = entry.isCompatible
                    btnPreview.setOnClickListener { onPreview(entry) }

                    btnAcquire.visibility = View.GONE
                    btnInstall.visibility = View.GONE
                    btnRemove.visibility = View.GONE

                    btnApply.visibility = if (entry.isCompatible) View.VISIBLE else View.GONE
                    btnApply.isEnabled = state != CoreSkinAvailabilityState.ACTIVE && applyingSkinId != entry.skinId
                    btnApply.text = if (state == CoreSkinAvailabilityState.ACTIVE) {
                        getString(R.string.core_skin_status_applied)
                    } else {
                        getString(R.string.core_skin_action_apply)
                    }
                    btnApply.setOnClickListener { onApply(entry) }
                    return
                }

                txtBadge.text = when (state) {
                    CoreSkinAvailabilityState.ACTIVE -> getString(R.string.core_skin_status_applied)
                    CoreSkinAvailabilityState.INSTALLED -> getString(R.string.core_skin_status_installed)
                    CoreSkinAvailabilityState.ACQUIRED_NOT_INSTALLED -> getString(R.string.core_skin_status_acquired)
                    CoreSkinAvailabilityState.AVAILABLE_COMMERCIAL -> getString(R.string.core_skin_status_commercial)
                    CoreSkinAvailabilityState.AVAILABLE_FREE -> getString(R.string.core_skin_status_available)
                    CoreSkinAvailabilityState.INCOMPATIBLE -> getString(R.string.core_skin_status_incompatible)
                }
                txtBadge.setTextColor(
                    ContextCompat.getColor(
                        itemView.context,
                        when (state) {
                            CoreSkinAvailabilityState.ACTIVE -> R.color.hud_cyan
                            CoreSkinAvailabilityState.AVAILABLE_COMMERCIAL -> R.color.hud_amber
                            CoreSkinAvailabilityState.INCOMPATIBLE -> R.color.iris_copper_light
                            else -> R.color.hud_text_secondary
                        }
                    )
                )

                btnPreview.visibility = if (isAuto) View.GONE else View.VISIBLE
                btnPreview.isEnabled = entry.isCompatible
                btnPreview.setOnClickListener { onPreview(entry) }

                btnAcquire.visibility = if (!isAuto && state == CoreSkinAvailabilityState.AVAILABLE_COMMERCIAL) {
                    View.VISIBLE
                } else {
                    View.GONE
                }
                btnAcquire.setOnClickListener { onAcquire(entry) }

                btnInstall.visibility = if (
                    !isAuto && (
                        state == CoreSkinAvailabilityState.ACQUIRED_NOT_INSTALLED ||
                            state == CoreSkinAvailabilityState.AVAILABLE_FREE
                        )
                ) {
                    View.VISIBLE
                } else {
                    View.GONE
                }
                btnInstall.setOnClickListener { onInstall(entry) }

                val showApply = isAuto ||
                    state == CoreSkinAvailabilityState.INSTALLED ||
                    state == CoreSkinAvailabilityState.ACTIVE
                btnApply.visibility = if (showApply) View.VISIBLE else View.GONE
                btnApply.isEnabled = state != CoreSkinAvailabilityState.ACTIVE
                btnApply.text = if (state == CoreSkinAvailabilityState.ACTIVE) {
                    getString(R.string.core_skin_status_applied)
                } else {
                    getString(R.string.core_skin_action_apply)
                }
                btnApply.setOnClickListener { onApply(entry) }

                btnRemove.visibility = if (!isAuto && entry.isInstalled) View.VISIBLE else View.GONE
                btnRemove.setOnClickListener { onRemove(entry) }
            }
        }
    }

    companion object {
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
