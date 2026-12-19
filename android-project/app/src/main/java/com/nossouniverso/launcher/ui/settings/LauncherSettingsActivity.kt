package com.nossouniverso.launcher.ui.settings

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.text.TextUtils
import android.transition.AutoTransition
import android.transition.TransitionManager
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.AppCompatButton
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat
import androidx.core.widget.TextViewCompat
import com.nossouniverso.launcher.BuildConfig
import com.nossouniverso.launcher.NossoUniversoApp
import com.nossouniverso.launcher.R
import com.nossouniverso.launcher.data.HilmKeyboardSnippet
import com.nossouniverso.launcher.data.ShortcutStorage
import com.nossouniverso.launcher.data.ThemeWallpaperManager
import com.nossouniverso.launcher.data.WallpaperCatalog
import com.nossouniverso.launcher.i18n.HilmLanguageId
import com.nossouniverso.launcher.i18n.HilmLocaleManager
import com.nossouniverso.launcher.i18n.withHilmLocale
import com.nossouniverso.launcher.ime.HilmInputMethodService
import com.nossouniverso.launcher.model.CoreSkinHudColorMode
import com.nossouniverso.launcher.model.HilmTransitionConfig
import com.nossouniverso.launcher.model.HilmTransitionEffect
import com.nossouniverso.launcher.model.IconPackInfo
import com.nossouniverso.launcher.model.IconPackKind
import com.nossouniverso.launcher.notifications.HilmNotificationHub
import com.nossouniverso.launcher.system.HilmAccessibilityService
import com.nossouniverso.launcher.ui.home.HomeActivity
import com.nossouniverso.launcher.ui.views.HilmTransitionAnimator
import com.nossouniverso.launcher.ui.views.TransitionPreviewView
import java.io.File
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

class LauncherSettingsActivity : AppCompatActivity() {

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase.withHilmLocale(ShortcutStorage(newBase)))
    }

    private lateinit var app: NossoUniversoApp
    private lateinit var txtDefaultStatus: TextView
    private lateinit var btnSetDefaultLauncher: Button
    private lateinit var txtKeyboardStatus: TextView
    private lateinit var radioKeyboardStyle: RadioGroup
    private lateinit var radioKeyboardKeyShape: RadioGroup
    private lateinit var btnEnableKeyboard: Button
    private lateinit var btnSelectKeyboard: Button
    private lateinit var switchKeyboardAutocorrect: SwitchCompat
    private lateinit var switchKeyboardPressEffect: SwitchCompat
    private lateinit var switchKeyboardDedicatedCedilla: SwitchCompat
    private lateinit var txtSettingsActivePack: TextView
    private lateinit var btnOpenIconPackManager: Button
    private lateinit var radioLauncherTheme: RadioGroup
    private lateinit var imgThemeWallpaperThumb: ImageView
    private lateinit var txtThemeWallpaperTitle: TextView
    private lateinit var txtThemeWallpaperStatus: TextView
    private lateinit var btnChangeThemeWallpaper: Button
    private lateinit var btnRestoreThemeWallpaper: Button
    private lateinit var txtCuratedWallpaperStatus: TextView
    private lateinit var btnOpenWallpaperGallery: Button
    private lateinit var switchShowMainCore: SwitchCompat
    private lateinit var txtShowMainCoreNote: TextView
    private lateinit var txtCoreSkinActiveStatus: TextView
    private lateinit var txtCoreSkinActiveNote: TextView
    private lateinit var radioCoreSkinHudMode: RadioGroup
    private lateinit var switchIriunayaEntityHud: SwitchCompat
    private lateinit var btnOpenCoreSkinCatalog: Button
    private lateinit var radioIconPacks: RadioGroup
    private lateinit var seekOpacity: SeekBar

    private lateinit var txtTransitionAccessibilityNote: TextView
    private lateinit var switchTransitionsEnabled: SwitchCompat
    private lateinit var radioTransitionEffects: RadioGroup
    private lateinit var txtTransitionDurationValue: TextView
    private lateinit var seekTransitionDuration: SeekBar
    private lateinit var transitionPreviewStage: TransitionPreviewView
    private lateinit var txtTransitionPreviewStatus: TextView
    private lateinit var btnPreviewTransition: Button
    private lateinit var btnApplyTransition: Button

    private lateinit var switchKeyboardNightAdaptive: SwitchCompat
    private lateinit var btnKeyboardNightStyle: Button
    private lateinit var btnAddKeyboardAppRule: Button
    private lateinit var containerKeyboardAppRules: LinearLayout
    private lateinit var btnAddKeyboardSnippet: Button
    private lateinit var containerKeyboardSnippets: LinearLayout

    private lateinit var switchHudCustomAccent: SwitchCompat
    private lateinit var containerHudPresetRow: LinearLayout
    private lateinit var btnHudPrimaryColor: Button
    private lateinit var btnHudSecondaryColor: Button
    private lateinit var txtHudGlowValue: TextView
    private lateinit var seekHudGlow: SeekBar

    private lateinit var btnGestureSwipeUp: Button
    private lateinit var btnGestureSwipeDown: Button
    private lateinit var btnGestureDoubleTap: Button
    private lateinit var btnGestureCoreLongPress: Button
    private lateinit var btnAccessibilityLockAccess: Button

    private lateinit var switchNotificationBadges: SwitchCompat
    private lateinit var btnNotificationAccess: Button
    private lateinit var switchHudWidgetClock: SwitchCompat
    private lateinit var switchHudWidgetBattery: SwitchCompat
    private lateinit var switchHudWidgetMedia: SwitchCompat

    private lateinit var settingsContentContainer: LinearLayout
    private lateinit var folderSummaryLanguage: TextView
    private lateinit var radioAppLanguage: RadioGroup
    private lateinit var switchCommandPtFallback: SwitchCompat
    private lateinit var folderSummaryKeyboard: TextView
    private lateinit var folderSummaryAppearance: TextView
    private lateinit var folderSummaryAdaptive: TextView
    private lateinit var folderSummarySnippets: TextView
    private lateinit var folderSummaryIcons: TextView
    private lateinit var folderSummaryPrivacy: TextView
    private lateinit var btnClearClipboardHistory: Button
    private lateinit var btnOpenAppPrivacySettings: Button
    private lateinit var btnManageHiddenApps: Button

    private data class FolderUi(
        val key: String,
        val header: View,
        val body: View,
        val chevron: ImageView,
        val summary: TextView,
        var expanded: Boolean
    )

    private var folderEntries: List<FolderUi> = emptyList()

    private var savedTransitionConfig: HilmTransitionConfig = HilmTransitionConfig()
    private var draftTransitionConfig: HilmTransitionConfig = HilmTransitionConfig()
    private var isUpdatingTransitionUi = false
    private val wallpaperBgExecutor = Executors.newSingleThreadExecutor()
    private var pendingWallpaperThemeId: String? = null
    private var activeWallpaperThumbBitmap: Bitmap? = null

    private val exportBackupLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        try {
            val payload = app.shortcutStorage.exportBackupJson()
            contentResolver.openOutputStream(uri)?.use { out ->
                out.write(payload.toByteArray(StandardCharsets.UTF_8))
            } ?: error("Output stream unavailable")
            Toast.makeText(this, R.string.settings_backup_exported_toast, Toast.LENGTH_SHORT).show()
        } catch (_: Exception) {
            Toast.makeText(this, R.string.settings_backup_export_error, Toast.LENGTH_SHORT).show()
        }
    }

    private val importBackupLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        try {
            val raw = contentResolver.openInputStream(uri)?.use { input ->
                input.readBytes().toString(StandardCharsets.UTF_8)
            }.orEmpty()
            val ok = raw.isNotBlank() && app.shortcutStorage.importBackupJson(raw)
            if (ok) {
                app.iconPackManager.clearCache()
                app.coreSkinManager.clearSpecCache()
                setupLanguageSelector()
                setupThemeSelector()
                setupMainCoreVisibilitySection()
                setupCoreSkinSection()
                setupKeyboardStyleSelector()
                setupKeyboardKeyShapeSelector()
                switchKeyboardAutocorrect.isChecked = app.shortcutStorage.isKeyboardAutocorrectEnabled()
                switchKeyboardPressEffect.isChecked = app.shortcutStorage.isKeyboardPressEffectEnabled()
                switchKeyboardDedicatedCedilla.isChecked = app.shortcutStorage.isKeyboardDedicatedCedillaEnabled()
                setupIconPacks()
                seekOpacity.progress = (app.shortcutStorage.getPanelOpacityPercent() - 25).coerceIn(0, 70)
                setupAdaptiveKeyboardSection()
                setupHudBuilderSection()
                setupNotificationBadgesSection()
                setupOptionalHudWidgetsSection()
                setupGesturesSection()
                setupHiddenAppsManager()
                loadTransitionsSection(replayPreview = true)
                refreshFolderSummaries()
                Toast.makeText(this, R.string.settings_backup_imported_success, Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, R.string.settings_backup_invalid_short, Toast.LENGTH_SHORT).show()
            }
        } catch (_: Exception) {
            Toast.makeText(this, R.string.settings_backup_import_error, Toast.LENGTH_SHORT).show()
        }
    }

    private val previewWallpaperLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val targetTheme = pendingWallpaperThemeId ?: app.shortcutStorage.getLauncherTheme()
        pendingWallpaperThemeId = null
        refreshThemeWallpaperSection()
        if (result.resultCode == RESULT_OK) {
            Toast.makeText(
                this,
                getString(
                    R.string.theme_wallpaper_applied_toast,
                    ThemeWallpaperManager.getThemeDisplayName(this, targetTheme)
                ),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private val pickThemeWallpaperLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri == null) {
            pendingWallpaperThemeId = null
            return@registerForActivityResult
        }
        val targetTheme = pendingWallpaperThemeId ?: app.shortcutStorage.getLauncherTheme()
        pendingWallpaperThemeId = targetTheme
        btnChangeThemeWallpaper.isEnabled = false
        wallpaperBgExecutor.execute {
            val previewFile = ThemeWallpaperManager.importImageToTempPreview(applicationContext, uri)
            runOnUiThread {
                if (isFinishing || isDestroyed) {
                    previewFile?.delete()
                    return@runOnUiThread
                }
                btnChangeThemeWallpaper.isEnabled = true
                if (previewFile == null) {
                    pendingWallpaperThemeId = null
                    Toast.makeText(this, R.string.theme_wallpaper_load_error, Toast.LENGTH_SHORT).show()
                    return@runOnUiThread
                }
                val previewIntent = Intent(this, ThemeWallpaperPreviewActivity::class.java).apply {
                    putExtra(ThemeWallpaperPreviewActivity.EXTRA_THEME_ID, targetTheme)
                    putExtra(
                        ThemeWallpaperPreviewActivity.EXTRA_PREVIEW_FILE_PATH,
                        previewFile.absolutePath
                    )
                }
                previewWallpaperLauncher.launch(previewIntent)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        app = application as NossoUniversoApp

        settingsContentContainer = findViewById(R.id.settingsContentContainer)
        folderSummaryLanguage = findViewById(R.id.folderSummaryLanguage)
        radioAppLanguage = findViewById(R.id.radioAppLanguage)
        switchCommandPtFallback = findViewById(R.id.switchCommandPtFallback)
        folderSummaryKeyboard = findViewById(R.id.folderSummaryKeyboard)
        folderSummaryAppearance = findViewById(R.id.folderSummaryAppearance)
        folderSummaryAdaptive = findViewById(R.id.folderSummaryAdaptive)
        folderSummarySnippets = findViewById(R.id.folderSummarySnippets)
        folderSummaryIcons = findViewById(R.id.folderSummaryIcons)
        folderSummaryPrivacy = findViewById(R.id.folderSummaryPrivacy)
        btnClearClipboardHistory = findViewById(R.id.btnClearClipboardHistory)
        btnOpenAppPrivacySettings = findViewById(R.id.btnOpenAppPrivacySettings)
        btnManageHiddenApps = findViewById(R.id.btnManageHiddenApps)

        txtDefaultStatus = findViewById(R.id.txtDefaultStatus)
        btnSetDefaultLauncher = findViewById(R.id.btnSetDefaultLauncher)
        txtKeyboardStatus = findViewById(R.id.txtKeyboardStatus)
        radioKeyboardStyle = findViewById(R.id.radioKeyboardStyle)
        radioKeyboardKeyShape = findViewById(R.id.radioKeyboardKeyShape)
        btnEnableKeyboard = findViewById(R.id.btnEnableKeyboard)
        btnSelectKeyboard = findViewById(R.id.btnSelectKeyboard)
        switchKeyboardAutocorrect = findViewById(R.id.switchKeyboardAutocorrect)
        switchKeyboardPressEffect = findViewById(R.id.switchKeyboardPressEffect)
        switchKeyboardDedicatedCedilla = findViewById(R.id.switchKeyboardDedicatedCedilla)
        txtSettingsActivePack = findViewById(R.id.txtSettingsActivePack)
        btnOpenIconPackManager = findViewById(R.id.btnOpenIconPackManager)
        radioLauncherTheme = findViewById(R.id.radioLauncherTheme)
        imgThemeWallpaperThumb = findViewById(R.id.imgThemeWallpaperThumb)
        txtThemeWallpaperTitle = findViewById(R.id.txtThemeWallpaperTitle)
        txtThemeWallpaperStatus = findViewById(R.id.txtThemeWallpaperStatus)
        btnChangeThemeWallpaper = findViewById(R.id.btnChangeThemeWallpaper)
        btnRestoreThemeWallpaper = findViewById(R.id.btnRestoreThemeWallpaper)
        txtCuratedWallpaperStatus = findViewById(R.id.txtCuratedWallpaperStatus)
        btnOpenWallpaperGallery = findViewById(R.id.btnOpenWallpaperGallery)
        switchShowMainCore = findViewById(R.id.switchShowMainCore)
        txtShowMainCoreNote = findViewById(R.id.txtShowMainCoreNote)
        txtCoreSkinActiveStatus = findViewById(R.id.txtCoreSkinActiveStatus)
        txtCoreSkinActiveNote = findViewById(R.id.txtCoreSkinActiveNote)
        radioCoreSkinHudMode = findViewById(R.id.radioCoreSkinHudMode)
        switchIriunayaEntityHud = findViewById(R.id.switchIriunayaEntityHud)
        btnOpenCoreSkinCatalog = findViewById(R.id.btnOpenCoreSkinCatalog)
        radioIconPacks = findViewById(R.id.radioIconPacks)
        seekOpacity = findViewById(R.id.seekOpacity)
        pendingWallpaperThemeId = savedInstanceState?.getString("pending_wallpaper_theme_id")

        txtTransitionAccessibilityNote = findViewById(R.id.txtTransitionAccessibilityNote)
        switchTransitionsEnabled = findViewById(R.id.switchTransitionsEnabled)
        radioTransitionEffects = findViewById(R.id.radioTransitionEffects)
        txtTransitionDurationValue = findViewById(R.id.txtTransitionDurationValue)
        seekTransitionDuration = findViewById(R.id.seekTransitionDuration)
        transitionPreviewStage = findViewById(R.id.transitionPreviewStage)
        txtTransitionPreviewStatus = findViewById(R.id.txtTransitionPreviewStatus)
        btnPreviewTransition = findViewById(R.id.btnPreviewTransition)
        btnApplyTransition = findViewById(R.id.btnApplyTransition)

        switchKeyboardNightAdaptive = findViewById(R.id.switchKeyboardNightAdaptive)
        btnKeyboardNightStyle = findViewById(R.id.btnKeyboardNightStyle)
        btnAddKeyboardAppRule = findViewById(R.id.btnAddKeyboardAppRule)
        containerKeyboardAppRules = findViewById(R.id.containerKeyboardAppRules)
        btnAddKeyboardSnippet = findViewById(R.id.btnAddKeyboardSnippet)
        containerKeyboardSnippets = findViewById(R.id.containerKeyboardSnippets)

        switchHudCustomAccent = findViewById(R.id.switchHudCustomAccent)
        containerHudPresetRow = findViewById(R.id.containerHudPresetRow)
        btnHudPrimaryColor = findViewById(R.id.btnHudPrimaryColor)
        btnHudSecondaryColor = findViewById(R.id.btnHudSecondaryColor)
        txtHudGlowValue = findViewById(R.id.txtHudGlowValue)
        seekHudGlow = findViewById(R.id.seekHudGlow)

        btnGestureSwipeUp = findViewById(R.id.btnGestureSwipeUp)
        btnGestureSwipeDown = findViewById(R.id.btnGestureSwipeDown)
        btnGestureDoubleTap = findViewById(R.id.btnGestureDoubleTap)
        btnGestureCoreLongPress = findViewById(R.id.btnGestureCoreLongPress)
        btnAccessibilityLockAccess = findViewById(R.id.btnAccessibilityLockAccess)

        switchNotificationBadges = findViewById(R.id.switchNotificationBadges)
        btnNotificationAccess = findViewById(R.id.btnNotificationAccess)
        switchHudWidgetClock = findViewById(R.id.switchHudWidgetClock)
        switchHudWidgetBattery = findViewById(R.id.switchHudWidgetBattery)
        switchHudWidgetMedia = findViewById(R.id.switchHudWidgetMedia)

        setupFolderAccordions(savedInstanceState)

        btnSetDefaultLauncher.setOnClickListener {
            startActivity(app.appRepository.createDefaultLauncherIntent())
        }

        btnEnableKeyboard.setOnClickListener {
            try {
                startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
            } catch (_: Exception) {
                Toast.makeText(this, R.string.settings_enable_kb_fallback, Toast.LENGTH_LONG).show()
            }
        }

        btnSelectKeyboard.setOnClickListener {
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            if (imm == null) {
                Toast.makeText(this, R.string.settings_kb_picker_unavailable, Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (!isHilmKeyboardEnabled(imm)) {
                Toast.makeText(this, R.string.settings_enable_kb_first, Toast.LENGTH_SHORT).show()
                try {
                    startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
                } catch (_: Exception) {
                    // Ignored
                }
                return@setOnClickListener
            }
            imm.showInputMethodPicker()
        }

        switchKeyboardAutocorrect.isChecked = app.shortcutStorage.isKeyboardAutocorrectEnabled()
        switchKeyboardAutocorrect.setOnCheckedChangeListener { _, isChecked ->
            app.shortcutStorage.setKeyboardAutocorrectEnabled(isChecked)
            refreshFolderSummaries()
        }

        switchKeyboardPressEffect.isChecked = app.shortcutStorage.isKeyboardPressEffectEnabled()
        switchKeyboardPressEffect.setOnCheckedChangeListener { _, isChecked ->
            app.shortcutStorage.setKeyboardPressEffectEnabled(isChecked)
            refreshFolderSummaries()
        }

        switchKeyboardDedicatedCedilla.isChecked = app.shortcutStorage.isKeyboardDedicatedCedillaEnabled()
        switchKeyboardDedicatedCedilla.setOnCheckedChangeListener { _, isChecked ->
            app.shortcutStorage.setKeyboardDedicatedCedillaEnabled(isChecked)
            refreshFolderSummaries()
        }

        btnOpenIconPackManager.setOnClickListener {
            startActivity(Intent(this, IconPackManagerActivity::class.java))
            HilmTransitionAnimator.applyActivityEnterTransition(
                this,
                app.shortcutStorage.getTransitionConfig()
            )
        }

        btnOpenWallpaperGallery.setOnClickListener {
            startActivity(Intent(this, WallpaperGalleryActivity::class.java))
            HilmTransitionAnimator.applyActivityEnterTransition(
                this,
                app.shortcutStorage.getTransitionConfig()
            )
        }

        btnOpenCoreSkinCatalog.setOnClickListener {
            startActivity(Intent(this, CoreSkinCatalogActivity::class.java))
            HilmTransitionAnimator.applyActivityEnterTransition(
                this,
                app.shortcutStorage.getTransitionConfig()
            )
        }

        btnClearClipboardHistory.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle(R.string.settings_clear_clipboard_title)
                .setMessage(R.string.settings_clear_clipboard_message)
                .setPositiveButton(R.string.clear_btn) { _, _ ->
                    app.shortcutStorage.saveClipboardHistoryJson("[]")
                    Toast.makeText(this, R.string.settings_clipboard_cleared, Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton(R.string.cancel_btn, null)
                .show()
        }

        btnOpenAppPrivacySettings.setOnClickListener {
            try {
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", packageName, null)
                }
                startActivity(intent)
            } catch (_: Exception) {
                Toast.makeText(this, R.string.settings_app_details_error, Toast.LENGTH_SHORT).show()
            }
        }

        findViewById<Button>(R.id.btnExportBackup).setOnClickListener {
            val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
            exportBackupLauncher.launch("nosso-universo-backup-$stamp.json")
        }

        findViewById<Button>(R.id.btnImportBackup).setOnClickListener {
            importBackupLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
        }

        findViewById<TextView>(R.id.txtSystemUpdateSummary).text =
            "Versão ${BuildConfig.VERSION_NAME} · Toque para verificar"
        findViewById<View>(R.id.cardSystemUpdate).setOnClickListener {
            val intent = Intent(this, HomeActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra(HomeActivity.EXTRA_TRIGGER_UPDATE_CHECK, true)
            }
            startActivity(intent)
            finish()
        }

        findViewById<Button>(R.id.btnResetShortcuts).setOnClickListener {
            app.shortcutStorage.clearAllSlots()
            Toast.makeText(this, R.string.settings_reset_shortcuts_short, Toast.LENGTH_SHORT).show()
            finish()
        }

        btnChangeThemeWallpaper.setOnClickListener {
            pendingWallpaperThemeId = app.shortcutStorage.getLauncherTheme()
            try {
                pickThemeWallpaperLauncher.launch("image/*")
            } catch (_: Exception) {
                pendingWallpaperThemeId = null
                Toast.makeText(this, R.string.theme_wallpaper_load_error, Toast.LENGTH_SHORT).show()
            }
        }

        btnRestoreThemeWallpaper.setOnClickListener {
            val activeTheme = app.shortcutStorage.getLauncherTheme()
            ThemeWallpaperManager.restoreDefaultWallpaper(this, app.shortcutStorage, activeTheme)
            refreshThemeWallpaperSection()
            Toast.makeText(
                this,
                getString(
                    R.string.theme_wallpaper_restored_toast,
                    ThemeWallpaperManager.getThemeDisplayName(this, activeTheme)
                ),
                Toast.LENGTH_SHORT
            ).show()
        }

        setupLanguageSelector()
        setupThemeSelector()
        setupMainCoreVisibilitySection()
        setupCoreSkinSection()
        setupKeyboardStyleSelector()
        setupKeyboardKeyShapeSelector()
        setupAdaptiveKeyboardSection()
        setupIconPacks()
        setupOpacitySlider()
        setupHudBuilderSection()
        setupNotificationBadgesSection()
        setupOptionalHudWidgetsSection()
        setupGesturesSection()
        setupHiddenAppsManager()
        setupTransitionsSection()
        refreshFolderSummaries()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        pendingWallpaperThemeId?.let { outState.putString("pending_wallpaper_theme_id", it) }
        folderEntries.forEach { entry ->
            outState.putBoolean("folder_${entry.key}", entry.expanded)
        }
    }

    override fun onDestroy() {
        wallpaperBgExecutor.shutdownNow()
        if (::imgThemeWallpaperThumb.isInitialized) {
            imgThemeWallpaperThumb.setImageDrawable(null)
        }
        activeWallpaperThumbBitmap?.let { bmp ->
            if (!bmp.isRecycled) bmp.recycle()
        }
        activeWallpaperThumbBitmap = null
        super.onDestroy()
    }

    private fun setupFolderAccordions(savedInstanceState: Bundle?) {
        val initialEntries = listOf(
            FolderUi(
                key = "appearance",
                header = findViewById(R.id.folderHeaderAppearance),
                body = findViewById(R.id.folderBodyAppearance),
                chevron = findViewById(R.id.folderChevronAppearance),
                summary = folderSummaryAppearance,
                expanded = savedInstanceState?.getBoolean("folder_appearance", false) ?: false
            ),
            FolderUi(
                key = "icons",
                header = findViewById(R.id.folderHeaderIcons),
                body = findViewById(R.id.folderBodyIcons),
                chevron = findViewById(R.id.folderChevronIcons),
                summary = folderSummaryIcons,
                expanded = savedInstanceState?.getBoolean("folder_icons", false) ?: false
            ),
            FolderUi(
                key = "keyboard",
                header = findViewById(R.id.folderHeaderKeyboard),
                body = findViewById(R.id.folderBodyKeyboard),
                chevron = findViewById(R.id.folderChevronKeyboard),
                summary = folderSummaryKeyboard,
                expanded = savedInstanceState?.getBoolean("folder_keyboard", false) ?: false
            ),
            FolderUi(
                key = "adaptive",
                header = findViewById(R.id.folderHeaderAdaptive),
                body = findViewById(R.id.folderBodyAdaptive),
                chevron = findViewById(R.id.folderChevronAdaptive),
                summary = folderSummaryAdaptive,
                expanded = savedInstanceState?.getBoolean("folder_adaptive", false) ?: false
            ),
            FolderUi(
                key = "snippets",
                header = findViewById(R.id.folderHeaderSnippets),
                body = findViewById(R.id.folderBodySnippets),
                chevron = findViewById(R.id.folderChevronSnippets),
                summary = folderSummarySnippets,
                expanded = savedInstanceState?.getBoolean("folder_snippets", false) ?: false
            ),
            FolderUi(
                key = "language",
                header = findViewById(R.id.folderHeaderLanguage),
                body = findViewById(R.id.folderBodyLanguage),
                chevron = findViewById(R.id.folderChevronLanguage),
                summary = folderSummaryLanguage,
                expanded = savedInstanceState?.getBoolean("folder_language", false) ?: false
            ),
            FolderUi(
                key = "privacy",
                header = findViewById(R.id.folderHeaderPrivacy),
                body = findViewById(R.id.folderBodyPrivacy),
                chevron = findViewById(R.id.folderChevronPrivacy),
                summary = folderSummaryPrivacy,
                expanded = savedInstanceState?.getBoolean("folder_privacy", false) ?: false
            )
        )
        folderEntries = initialEntries

        initialEntries.forEach { entry ->
            applyFolderState(entry, animate = false)
            entry.header.setOnClickListener {
                entry.expanded = !entry.expanded
                applyFolderState(entry, animate = true)
            }
        }
    }

    private fun applyFolderState(entry: FolderUi, animate: Boolean) {
        if (animate) {
            TransitionManager.beginDelayedTransition(
                settingsContentContainer,
                AutoTransition().setDuration(180)
            )
        }
        entry.body.visibility = if (entry.expanded) View.VISIBLE else View.GONE
        val targetRotation = if (entry.expanded) 180f else 0f
        if (animate) {
            entry.chevron.animate().rotation(targetRotation).setDuration(180).start()
        } else {
            entry.chevron.rotation = targetRotation
        }
        entry.summary.setTextColor(
            ContextCompat.getColor(
                this,
                if (entry.expanded) R.color.hud_cyan else R.color.hud_text_secondary
            )
        )
    }

    private fun refreshFolderSummaries() {
        val configuredLang = app.shortcutStorage.getAppLanguage()
        val effectiveLang = HilmLocaleManager.resolveEffectiveLanguage(configuredLang)
        val effectiveName = getString(
            when (effectiveLang) {
                HilmLanguageId.PT_BR -> R.string.language_pt_br
                HilmLanguageId.EN_US -> R.string.language_en_us
                HilmLanguageId.ES -> R.string.language_es
                HilmLanguageId.SYSTEM -> R.string.language_en_us
            }
        )
        val langBase = if (configuredLang == HilmLanguageId.SYSTEM) {
            getString(R.string.settings_summary_language_system_format, effectiveName)
        } else {
            effectiveName
        }
        val fallbackTag = if (app.shortcutStorage.isCommandPtFallbackEnabled() &&
            effectiveLang != HilmLanguageId.PT_BR
        ) {
            getString(R.string.settings_summary_language_fallback_on)
        } else {
            ""
        }
        folderSummaryLanguage.text = langBase + fallbackTag

        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        val isEnabled = imm != null && isHilmKeyboardEnabled(imm)
        val isSelected = isEnabled && isHilmKeyboardSelected()
        val autocorrectLabel = getString(
            if (app.shortcutStorage.isKeyboardAutocorrectEnabled()) {
                R.string.settings_summary_autocorrect_on
            } else {
                R.string.settings_summary_autocorrect_off
            }
        )
        val kbStatusShort = getString(
            when {
                isSelected -> R.string.settings_summary_kb_selected
                isEnabled -> R.string.settings_summary_kb_enabled
                else -> R.string.settings_summary_kb_disabled
            }
        )
        folderSummaryKeyboard.text = getString(R.string.settings_summary_pair_format, kbStatusShort, autocorrectLabel)

        val kbStyleRaw = app.shortcutStorage.getKeyboardStyle()
        val kbStyleLabel = if (kbStyleRaw == ShortcutStorage.KEYBOARD_STYLE_AUTO) {
            getString(
                R.string.settings_summary_style_auto_format,
                styleTitleForId(app.shortcutStorage.getEffectiveKeyboardTheme())
            )
        } else {
            styleTitleForId(kbStyleRaw)
        }
        val transitionCfg = app.shortcutStorage.getTransitionConfig()
        val transitionLabel = if (transitionCfg.enabled) {
            getString(transitionCfg.effect.titleRes)
        } else {
            getString(R.string.settings_summary_transitions_off)
        }
        val notifState = getString(
            if (app.shortcutStorage.isNotificationBadgesEnabled()) {
                if (HilmNotificationHub.isNotificationAccessEnabled(this)) {
                    R.string.settings_summary_notif_active
                } else {
                    R.string.settings_summary_notif_pending
                }
            } else {
                R.string.settings_summary_notif_hidden
            }
        )
        val widgetCount = listOf(
            app.shortcutStorage.isHudClockWidgetEnabled(),
            app.shortcutStorage.isHudBatteryWidgetEnabled(),
            app.shortcutStorage.isHudMediaWidgetEnabled()
        ).count { it }
        val widgetsTag = if (widgetCount > 0) {
            getString(R.string.settings_summary_widgets_tag_format, widgetCount)
        } else {
            ""
        }
        folderSummaryAppearance.text = getString(
            R.string.settings_summary_appearance_format,
            kbStyleLabel,
            transitionLabel,
            notifState,
            widgetsTag
        )

        val nightActive = getString(
            if (app.shortcutStorage.isKeyboardNightAdaptiveEnabled()) {
                R.string.settings_summary_night_on
            } else {
                R.string.settings_summary_night_off
            }
        )
        val rulesCount = app.shortcutStorage.getKeyboardAppRules().size
        folderSummaryAdaptive.text = getString(R.string.settings_summary_adaptive_format, nightActive, rulesCount)

        val snippetsCount = app.shortcutStorage.getKeyboardSnippets().size
        folderSummarySnippets.text = getString(R.string.settings_summary_snippets_format, snippetsCount)

        val packs = app.iconPackManager.getAvailableIconPacks()
        val currentPackId = app.shortcutStorage.getSelectedIconPackId()
        val packTitle = packs.firstOrNull { it.id == currentPackId }?.title
            ?: getString(R.string.icon_pack_fallback_3d_short)
        folderSummaryIcons.text = getString(R.string.settings_summary_icons_format, packTitle)

        val hiddenCount = app.shortcutStorage.getHiddenPackages().size
        folderSummaryPrivacy.text = if (hiddenCount > 0) {
            getString(R.string.settings_summary_privacy_hidden_format, hiddenCount)
        } else {
            getString(R.string.folder_privacy_summary)
        }
    }

    override fun onResume() {
        super.onResume()
        refreshDefaultStatus()
        refreshKeyboardStatus()
        setupLanguageSelector()
        setupThemeSelector()
        refreshCuratedWallpaperSection()
        setupMainCoreVisibilitySection()
        setupCoreSkinSection()
        setupKeyboardStyleSelector()
        setupKeyboardKeyShapeSelector()
        switchKeyboardAutocorrect.setOnCheckedChangeListener(null)
        switchKeyboardAutocorrect.isChecked = app.shortcutStorage.isKeyboardAutocorrectEnabled()
        switchKeyboardAutocorrect.setOnCheckedChangeListener { _, isChecked ->
            app.shortcutStorage.setKeyboardAutocorrectEnabled(isChecked)
            refreshFolderSummaries()
        }
        switchKeyboardPressEffect.setOnCheckedChangeListener(null)
        switchKeyboardPressEffect.isChecked = app.shortcutStorage.isKeyboardPressEffectEnabled()
        switchKeyboardPressEffect.setOnCheckedChangeListener { _, isChecked ->
            app.shortcutStorage.setKeyboardPressEffectEnabled(isChecked)
            refreshFolderSummaries()
        }
        switchKeyboardDedicatedCedilla.setOnCheckedChangeListener(null)
        switchKeyboardDedicatedCedilla.isChecked = app.shortcutStorage.isKeyboardDedicatedCedillaEnabled()
        switchKeyboardDedicatedCedilla.setOnCheckedChangeListener { _, isChecked ->
            app.shortcutStorage.setKeyboardDedicatedCedillaEnabled(isChecked)
            refreshFolderSummaries()
        }
        setupAdaptiveKeyboardSection()
        setupIconPacks()
        setupHudBuilderSection()
        refreshNotificationBadgesControls()
        setupOptionalHudWidgetsSection()
        setupGesturesSection()
        refreshHiddenAppsButton()
        updateAccessibilityBanner()
        refreshFolderSummaries()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            refreshKeyboardStatus()
            refreshNotificationBadgesControls()
            refreshAccessibilityLockStatus()
            refreshFolderSummaries()
        }
    }

    private fun setupLanguageSelector() {
        radioAppLanguage.setOnCheckedChangeListener(null)
        val currentLanguage = app.shortcutStorage.getAppLanguage()
        radioAppLanguage.check(
            when (currentLanguage) {
                HilmLanguageId.PT_BR -> R.id.rbLangPtBr
                HilmLanguageId.EN_US -> R.id.rbLangEnUs
                HilmLanguageId.ES -> R.id.rbLangEs
                HilmLanguageId.SYSTEM -> R.id.rbLangSystem
            }
        )
        radioAppLanguage.setOnCheckedChangeListener { _, checkedId ->
            val targetLanguage = when (checkedId) {
                R.id.rbLangPtBr -> HilmLanguageId.PT_BR
                R.id.rbLangEnUs -> HilmLanguageId.EN_US
                R.id.rbLangEs -> HilmLanguageId.ES
                else -> HilmLanguageId.SYSTEM
            }
            if (targetLanguage == app.shortcutStorage.getAppLanguage()) return@setOnCheckedChangeListener
            HilmLocaleManager.applyGlobalLocale(app.shortcutStorage, targetLanguage)
            app.iconPackManager.clearCache()
            Toast.makeText(this, R.string.language_applied_toast, Toast.LENGTH_SHORT).show()
            recreate()
        }

        switchCommandPtFallback.setOnCheckedChangeListener(null)
        switchCommandPtFallback.isChecked = app.shortcutStorage.isCommandPtFallbackEnabled()
        switchCommandPtFallback.setOnCheckedChangeListener { _, isChecked ->
            app.shortcutStorage.setCommandPtFallbackEnabled(isChecked)
            refreshFolderSummaries()
        }
    }

    private fun setupKeyboardStyleSelector() {
        radioKeyboardStyle.setOnCheckedChangeListener(null)
        val currentStyle = app.shortcutStorage.getKeyboardStyle()
        radioKeyboardStyle.check(
            when (currentStyle) {
                ShortcutStorage.THEME_DEFAULT -> R.id.rbKeyboardDefault
                ShortcutStorage.THEME_LUNA -> R.id.rbKeyboardLuna
                ShortcutStorage.THEME_MAYA -> R.id.rbKeyboardMaya
                ShortcutStorage.THEME_HAGALEL -> R.id.rbKeyboardHagalel
                ShortcutStorage.THEME_AURA_QUARTZ -> R.id.rbKeyboardAuraQuartz
                ShortcutStorage.THEME_FLORA_ETEREA -> R.id.rbKeyboardFloraEterea
                ShortcutStorage.THEME_KINTSUGI_LUNAR -> R.id.rbKeyboardKintsugiLunar
                ShortcutStorage.THEME_RELOJOARIA_ASTRAL -> R.id.rbKeyboardRelojoariaAstral
                ShortcutStorage.KEYBOARD_STYLE_IRIS_LUMEN -> R.id.rbKeyboardIrisLumen
                ShortcutStorage.KEYBOARD_STYLE_IRIS -> R.id.rbKeyboardIris
                ShortcutStorage.KEYBOARD_STYLE_OBSIDIAN -> R.id.rbKeyboardObsidian
                ShortcutStorage.KEYBOARD_STYLE_TRON -> R.id.rbKeyboardTron
                ShortcutStorage.KEYBOARD_STYLE_TITANIUM -> R.id.rbKeyboardTitanium
                ShortcutStorage.KEYBOARD_STYLE_TERMINAL -> R.id.rbKeyboardTerminal
                ShortcutStorage.KEYBOARD_STYLE_HEX_HIVE -> R.id.rbKeyboardHexHive
                ShortcutStorage.KEYBOARD_STYLE_PIXEL_8BIT -> R.id.rbKeyboardPixel8Bit
                else -> R.id.rbKeyboardAuto
            }
        )
        radioKeyboardStyle.setOnCheckedChangeListener { _, checkedId ->
            val targetStyle = when (checkedId) {
                R.id.rbKeyboardDefault -> ShortcutStorage.THEME_DEFAULT
                R.id.rbKeyboardLuna -> ShortcutStorage.THEME_LUNA
                R.id.rbKeyboardMaya -> ShortcutStorage.THEME_MAYA
                R.id.rbKeyboardHagalel -> ShortcutStorage.THEME_HAGALEL
                R.id.rbKeyboardAuraQuartz -> ShortcutStorage.THEME_AURA_QUARTZ
                R.id.rbKeyboardFloraEterea -> ShortcutStorage.THEME_FLORA_ETEREA
                R.id.rbKeyboardKintsugiLunar -> ShortcutStorage.THEME_KINTSUGI_LUNAR
                R.id.rbKeyboardRelojoariaAstral -> ShortcutStorage.THEME_RELOJOARIA_ASTRAL
                R.id.rbKeyboardIrisLumen -> ShortcutStorage.KEYBOARD_STYLE_IRIS_LUMEN
                R.id.rbKeyboardIris -> ShortcutStorage.KEYBOARD_STYLE_IRIS
                R.id.rbKeyboardObsidian -> ShortcutStorage.KEYBOARD_STYLE_OBSIDIAN
                R.id.rbKeyboardTron -> ShortcutStorage.KEYBOARD_STYLE_TRON
                R.id.rbKeyboardTitanium -> ShortcutStorage.KEYBOARD_STYLE_TITANIUM
                R.id.rbKeyboardTerminal -> ShortcutStorage.KEYBOARD_STYLE_TERMINAL
                R.id.rbKeyboardHexHive -> ShortcutStorage.KEYBOARD_STYLE_HEX_HIVE
                R.id.rbKeyboardPixel8Bit -> ShortcutStorage.KEYBOARD_STYLE_PIXEL_8BIT
                else -> ShortcutStorage.KEYBOARD_STYLE_AUTO
            }
            if (targetStyle != app.shortcutStorage.getKeyboardStyle()) {
                app.shortcutStorage.setKeyboardStyle(targetStyle)
                refreshFolderSummaries()
            }
        }
    }

    private fun setupKeyboardKeyShapeSelector() {
        radioKeyboardKeyShape.setOnCheckedChangeListener(null)
        val currentShape = app.shortcutStorage.getKeyboardKeyShape()
        radioKeyboardKeyShape.check(
            when (currentShape) {
                ShortcutStorage.KEY_SHAPE_ROUNDED -> R.id.rbKeyShapeRounded
                ShortcutStorage.KEY_SHAPE_CHAMFERED -> R.id.rbKeyShapeChamfered
                ShortcutStorage.KEY_SHAPE_PILL -> R.id.rbKeyShapePill
                ShortcutStorage.KEY_SHAPE_SQUARE -> R.id.rbKeyShapeSquare
                ShortcutStorage.KEY_SHAPE_UNDERLINE -> R.id.rbKeyShapeUnderline
                ShortcutStorage.KEY_SHAPE_HEXAGON -> R.id.rbKeyShapeHexagon
                ShortcutStorage.KEY_SHAPE_PIXEL -> R.id.rbKeyShapePixel
                else -> R.id.rbKeyShapeAuto
            }
        )
        radioKeyboardKeyShape.setOnCheckedChangeListener { _, checkedId ->
            val targetShape = when (checkedId) {
                R.id.rbKeyShapeRounded -> ShortcutStorage.KEY_SHAPE_ROUNDED
                R.id.rbKeyShapeChamfered -> ShortcutStorage.KEY_SHAPE_CHAMFERED
                R.id.rbKeyShapePill -> ShortcutStorage.KEY_SHAPE_PILL
                R.id.rbKeyShapeSquare -> ShortcutStorage.KEY_SHAPE_SQUARE
                R.id.rbKeyShapeUnderline -> ShortcutStorage.KEY_SHAPE_UNDERLINE
                R.id.rbKeyShapeHexagon -> ShortcutStorage.KEY_SHAPE_HEXAGON
                R.id.rbKeyShapePixel -> ShortcutStorage.KEY_SHAPE_PIXEL
                else -> ShortcutStorage.KEY_SHAPE_AUTO
            }
            if (targetShape != app.shortcutStorage.getKeyboardKeyShape()) {
                app.shortcutStorage.setKeyboardKeyShape(targetShape)
            }
        }
    }

    private fun setupThemeSelector() {
        radioLauncherTheme.setOnCheckedChangeListener(null)
        val currentTheme = app.shortcutStorage.getLauncherTheme()
        radioLauncherTheme.check(
            when (currentTheme) {
                ShortcutStorage.THEME_LUNA -> R.id.rbThemeLuna
                ShortcutStorage.THEME_MAYA -> R.id.rbThemeMaya
                ShortcutStorage.THEME_IRIS -> R.id.rbThemeIris
                ShortcutStorage.THEME_HAGALEL -> R.id.rbThemeHagalel
                ShortcutStorage.THEME_AURA_QUARTZ -> R.id.rbThemeAuraQuartz
                ShortcutStorage.THEME_FLORA_ETEREA -> R.id.rbThemeFloraEterea
                ShortcutStorage.THEME_KINTSUGI_LUNAR -> R.id.rbThemeKintsugiLunar
                ShortcutStorage.THEME_RELOJOARIA_ASTRAL -> R.id.rbThemeRelojoariaAstral
                else -> R.id.rbThemeDefault
            }
        )
        radioLauncherTheme.setOnCheckedChangeListener { _, checkedId ->
            val targetTheme = when (checkedId) {
                R.id.rbThemeLuna -> ShortcutStorage.THEME_LUNA
                R.id.rbThemeMaya -> ShortcutStorage.THEME_MAYA
                R.id.rbThemeIris -> ShortcutStorage.THEME_IRIS
                R.id.rbThemeHagalel -> ShortcutStorage.THEME_HAGALEL
                R.id.rbThemeAuraQuartz -> ShortcutStorage.THEME_AURA_QUARTZ
                R.id.rbThemeFloraEterea -> ShortcutStorage.THEME_FLORA_ETEREA
                R.id.rbThemeKintsugiLunar -> ShortcutStorage.THEME_KINTSUGI_LUNAR
                R.id.rbThemeRelojoariaAstral -> ShortcutStorage.THEME_RELOJOARIA_ASTRAL
                else -> ShortcutStorage.THEME_DEFAULT
            }
            if (targetTheme == app.shortcutStorage.getLauncherTheme()) return@setOnCheckedChangeListener

            app.shortcutStorage.setLauncherTheme(targetTheme)
            app.shortcutStorage.setActiveWallpaperId(null)
            app.shortcutStorage.setUseSystemWallpaper(false)
            when (targetTheme) {
                ShortcutStorage.THEME_LUNA -> {
                    if (app.shortcutStorage.getPanelOpacityPercent() > 50) {
                        app.shortcutStorage.setPanelOpacityPercent(40)
                        seekOpacity.progress = 15
                    }
                }
                ShortcutStorage.THEME_MAYA -> {
                    app.shortcutStorage.setPanelOpacityPercent(62)
                    seekOpacity.progress = 37
                }
                ShortcutStorage.THEME_IRIS -> {
                    app.shortcutStorage.setPanelOpacityPercent(44)
                    seekOpacity.progress = 19
                }
                ShortcutStorage.THEME_HAGALEL -> {
                    app.shortcutStorage.setPanelOpacityPercent(85)
                    seekOpacity.progress = 60
                }
                ShortcutStorage.THEME_AURA_QUARTZ -> {
                    app.shortcutStorage.setPanelOpacityPercent(62)
                    seekOpacity.progress = 37
                }
                ShortcutStorage.THEME_FLORA_ETEREA -> {
                    app.shortcutStorage.setPanelOpacityPercent(58)
                    seekOpacity.progress = 33
                }
                ShortcutStorage.THEME_KINTSUGI_LUNAR -> {
                    app.shortcutStorage.setPanelOpacityPercent(78)
                    seekOpacity.progress = 53
                }
                ShortcutStorage.THEME_RELOJOARIA_ASTRAL -> {
                    app.shortcutStorage.setPanelOpacityPercent(78)
                    seekOpacity.progress = 53
                }
                else -> {
                    if (app.shortcutStorage.getPanelOpacityPercent() <= 45) {
                        app.shortcutStorage.setPanelOpacityPercent(78)
                        seekOpacity.progress = 53
                    }
                }
            }
            app.iconPackManager.clearCache()
            setupIconPacks()
            refreshThemeWallpaperSection()
            refreshCuratedWallpaperSection()
            refreshMainCoreVisibilitySection()
            refreshCoreSkinSection()
            refreshFolderSummaries()
        }
        refreshThemeWallpaperSection()
        refreshCuratedWallpaperSection()
        refreshMainCoreVisibilitySection()
    }

    private fun refreshCuratedWallpaperSection() {
        if (!::txtCuratedWallpaperStatus.isInitialized) return
        val activeSpec = WallpaperCatalog.findById(app.shortcutStorage.getActiveWallpaperId())
        val useSystem = app.shortcutStorage.isUseSystemWallpaper()
        txtCuratedWallpaperStatus.text = when {
            activeSpec != null -> getString(R.string.wallpaper_gallery_status_active_format, activeSpec.title)
            useSystem -> getString(R.string.wallpaper_gallery_status_system)
            else -> getString(R.string.wallpaper_gallery_status_theme)
        }
        txtCuratedWallpaperStatus.setTextColor(
            ContextCompat.getColor(
                this,
                if (activeSpec != null || useSystem) R.color.hud_cyan else R.color.hud_text_primary
            )
        )
    }

    private fun setupMainCoreVisibilitySection() {
        switchShowMainCore.setOnCheckedChangeListener(null)
        switchShowMainCore.isChecked = app.shortcutStorage.isMainCoreVisible()
        switchShowMainCore.setOnCheckedChangeListener { _, isChecked ->
            app.shortcutStorage.setMainCoreVisible(isChecked)
            refreshMainCoreVisibilitySection()
            refreshCoreSkinSection()
        }
        refreshMainCoreVisibilitySection()
    }

    private fun refreshMainCoreVisibilitySection() {
        if (!::switchShowMainCore.isInitialized || !::txtShowMainCoreNote.isInitialized) return
        val activeTheme = app.shortcutStorage.getLauncherTheme()
        val isLuna = activeTheme == ShortcutStorage.THEME_LUNA
        val isHagalel = activeTheme == ShortcutStorage.THEME_HAGALEL
        if (switchShowMainCore.isChecked != app.shortcutStorage.isMainCoreVisible()) {
            switchShowMainCore.isChecked = app.shortcutStorage.isMainCoreVisible()
        }
        txtShowMainCoreNote.text = getString(
            when {
                isHagalel -> R.string.core_visibility_hagalel_note
                isLuna -> R.string.core_visibility_luna_note
                else -> R.string.core_visibility_switch_desc
            }
        )
        txtShowMainCoreNote.setTextColor(
            ContextCompat.getColor(
                this,
                when {
                    isHagalel -> R.color.hagalel_ember_orange
                    isLuna -> R.color.luna_white_blue
                    else -> R.color.hud_text_secondary
                }
            )
        )
    }

    private fun setupCoreSkinSection() {
        radioCoreSkinHudMode.setOnCheckedChangeListener(null)
        val currentMode = app.shortcutStorage.getCoreSkinHudColorMode()
        radioCoreSkinHudMode.check(
            if (currentMode == CoreSkinHudColorMode.HARMONIZE_HUD) {
                R.id.rbCoreSkinColorHarmonizeHud
            } else {
                R.id.rbCoreSkinColorOriginal
            }
        )
        radioCoreSkinHudMode.setOnCheckedChangeListener { _, checkedId ->
            val targetMode = if (checkedId == R.id.rbCoreSkinColorHarmonizeHud) {
                CoreSkinHudColorMode.HARMONIZE_HUD
            } else {
                CoreSkinHudColorMode.ORIGINAL
            }
            if (targetMode != app.shortcutStorage.getCoreSkinHudColorMode()) {
                app.shortcutStorage.setCoreSkinHudColorMode(targetMode)
                refreshCoreSkinSection()
            }
        }
        switchIriunayaEntityHud.setOnCheckedChangeListener(null)
        switchIriunayaEntityHud.isChecked = app.shortcutStorage.isIriunayaEntityHudEnabled()
        switchIriunayaEntityHud.setOnCheckedChangeListener { _, isChecked ->
            app.shortcutStorage.setIriunayaEntityHudEnabled(isChecked)
        }
        refreshCoreSkinSection()
    }

    private fun refreshCoreSkinSection() {
        if (::switchIriunayaEntityHud.isInitialized &&
            switchIriunayaEntityHud.isChecked != app.shortcutStorage.isIriunayaEntityHudEnabled()
        ) {
            switchIriunayaEntityHud.isChecked = app.shortcutStorage.isIriunayaEntityHudEnabled()
        }
        val selectedId = app.shortcutStorage.getSelectedCoreSkinId()
        val activeTheme = app.shortcutStorage.getLauncherTheme()
        val isLuna = activeTheme == ShortcutStorage.THEME_LUNA
        val isHagalel = activeTheme == ShortcutStorage.THEME_HAGALEL
        val skinName = app.coreSkinManager.getSelectedSkinDisplayName()
        val isAuto = selectedId == ShortcutStorage.CORE_SKIN_AUTO || skinName == null

        txtCoreSkinActiveStatus.text = if (isAuto) {
            getString(R.string.core_skin_settings_status_auto)
        } else {
            getString(R.string.core_skin_settings_status_selected_format, skinName)
        }

        val hudEnabled = app.shortcutStorage.isHudCustomAccentEnabled()
        val hudMode = app.shortcutStorage.getCoreSkinHudColorMode()
        val isMainCoreVisible = app.shortcutStorage.isMainCoreVisible()
        txtCoreSkinActiveNote.text = when {
            isHagalel && !isAuto -> getString(R.string.core_skin_hagalel_preserved_notice)
            isLuna && !isAuto -> getString(R.string.core_skin_luna_preserved_notice)
            !isLuna && !isHagalel && !isMainCoreVisible -> getString(R.string.core_skin_hidden_core_notice)
            hudMode == CoreSkinHudColorMode.HARMONIZE_HUD && !hudEnabled ->
                getString(R.string.core_skin_hud_harmonize_needs_accent)
            isAuto -> getString(R.string.core_skin_auto_description)
            else -> getString(R.string.core_skin_settings_compatible_note)
        }
        txtCoreSkinActiveNote.setTextColor(
            ContextCompat.getColor(
                this,
                when {
                    isHagalel && !isAuto -> R.color.hagalel_ember_orange
                    isLuna && !isAuto -> R.color.luna_white_blue
                    !isLuna && !isHagalel && !isMainCoreVisible -> R.color.hud_amber
                    else -> R.color.hud_text_secondary
                }
            )
        )
    }

    private fun refreshThemeWallpaperSection() {
        val activeTheme = app.shortcutStorage.getLauncherTheme()
        val themeName = ThemeWallpaperManager.getThemeDisplayName(this, activeTheme)
        val customConfig = app.shortcutStorage.getThemeWallpaperConfig(activeTheme)
        val hasCustom = customConfig != null && File(customConfig.filePath).exists()

        txtThemeWallpaperTitle.text = getString(R.string.settings_wallpaper_dialog_title, themeName)
        txtThemeWallpaperStatus.text = getString(
            if (hasCustom) R.string.theme_wallpaper_status_custom
            else R.string.theme_wallpaper_status_default
        )
        txtThemeWallpaperStatus.setTextColor(
            ContextCompat.getColor(
                this,
                if (hasCustom) R.color.hud_cyan else R.color.hud_text_secondary
            )
        )

        btnRestoreThemeWallpaper.isEnabled = hasCustom
        btnRestoreThemeWallpaper.alpha = if (hasCustom) 1f else 0.45f

        val oldThumb = activeWallpaperThumbBitmap
        if (hasCustom && customConfig != null) {
            val thumbBmp = ThemeWallpaperManager.decodeWallpaperBitmap(customConfig.filePath, 320)
            if (thumbBmp != null) {
                activeWallpaperThumbBitmap = thumbBmp
                imgThemeWallpaperThumb.setImageBitmap(thumbBmp)
            } else {
                activeWallpaperThumbBitmap = null
                imgThemeWallpaperThumb.setImageResource(defaultWallpaperResForTheme(activeTheme))
            }
        } else {
            activeWallpaperThumbBitmap = null
            imgThemeWallpaperThumb.setImageResource(defaultWallpaperResForTheme(activeTheme))
        }
        if (oldThumb != null && oldThumb !== activeWallpaperThumbBitmap && !oldThumb.isRecycled) {
            oldThumb.recycle()
        }
    }

    private fun defaultWallpaperResForTheme(themeId: String): Int {
        return when (themeId) {
            ShortcutStorage.THEME_LUNA -> R.drawable.wallpaper_luna_hilm
            ShortcutStorage.THEME_MAYA -> R.drawable.wallpaper_maya_holographic_presence
            ShortcutStorage.THEME_IRIS -> R.drawable.wallpaper_iris_lumen
            ShortcutStorage.THEME_HAGALEL -> R.drawable.wallpaper_hagalel_tactical
            ShortcutStorage.THEME_AURA_QUARTZ -> R.drawable.wallpaper_aura_quartz
            ShortcutStorage.THEME_FLORA_ETEREA -> R.drawable.wallpaper_flora_eterea
            ShortcutStorage.THEME_KINTSUGI_LUNAR -> R.drawable.wallpaper_kintsugi_lunar
            ShortcutStorage.THEME_RELOJOARIA_ASTRAL -> R.drawable.wallpaper_relojoaria_astral
            else -> R.drawable.wallpaper_hilm_command_core
        }
    }

    override fun finish() {
        super.finish()
        HilmTransitionAnimator.applyActivityExitTransition(
            this,
            app.shortcutStorage.getTransitionConfig()
        )
    }

    private fun refreshDefaultStatus() {
        val isDefault = app.appRepository.isDefaultLauncher()
        txtDefaultStatus.text = getString(
            if (isDefault) R.string.default_launcher_active
            else R.string.settings_default_launcher_inactive
        )
        btnSetDefaultLauncher.isEnabled = !isDefault
    }

    private fun isHilmKeyboardEnabled(imm: InputMethodManager): Boolean {
        val targetComponent = ComponentName(this, HilmInputMethodService::class.java)
        return imm.enabledInputMethodList.any { info ->
            info.component == targetComponent ||
                (info.packageName == packageName && info.serviceName == HilmInputMethodService::class.java.name)
        }
    }

    private fun isHilmKeyboardSelected(): Boolean {
        val currentDefault = try {
            Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
        } catch (_: Exception) {
            null
        } ?: return false
        val expected = ComponentName(this, HilmInputMethodService::class.java)
        val parsed = ComponentName.unflattenFromString(currentDefault)
        return parsed == expected || currentDefault == expected.flattenToShortString()
    }

    private fun refreshKeyboardStatus() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        val isEnabled = imm != null && isHilmKeyboardEnabled(imm)
        val isSelected = isEnabled && isHilmKeyboardSelected()

        txtKeyboardStatus.text = when {
            isSelected -> getString(R.string.keyboard_status_active)
            isEnabled -> getString(R.string.keyboard_status_enabled_not_selected)
            else -> getString(R.string.keyboard_status_disabled)
        }
        txtKeyboardStatus.setTextColor(
            ContextCompat.getColor(
                this,
                when {
                    isSelected -> R.color.hud_cyan
                    isEnabled -> R.color.hud_amber
                    else -> R.color.hud_text_secondary
                }
            )
        )
        btnSelectKeyboard.isEnabled = isEnabled
        btnSelectKeyboard.alpha = if (isEnabled) 1f else 0.55f
    }

    private fun setupIconPacks() {
        val packs = app.iconPackManager.getAvailableIconPacks()
        val currentId = app.shortcutStorage.getSelectedIconPackId()
        val activePack = packs.firstOrNull { it.id == currentId }
        val activeTitle = activePack?.title ?: getString(R.string.icon_pack_fallback_3d_title)
        val activeTheme = app.shortcutStorage.getLauncherTheme()
        txtSettingsActivePack.text = when (activeTheme) {
            ShortcutStorage.THEME_LUNA ->
                getString(R.string.theme_active_icons_luna_format, activeTitle)
            ShortcutStorage.THEME_MAYA ->
                getString(R.string.theme_active_icons_maya_format, activeTitle)
            ShortcutStorage.THEME_IRIS ->
                getString(R.string.theme_active_icons_iris_format, activeTitle)
            ShortcutStorage.THEME_HAGALEL ->
                getString(R.string.theme_active_icons_hagalel_format, activeTitle)
            ShortcutStorage.THEME_AURA_QUARTZ ->
                getString(R.string.theme_active_icons_aura_quartz_format, activeTitle)
            ShortcutStorage.THEME_FLORA_ETEREA ->
                getString(R.string.theme_active_icons_flora_eterea_format, activeTitle)
            ShortcutStorage.THEME_KINTSUGI_LUNAR ->
                getString(R.string.theme_active_icons_kintsugi_lunar_format, activeTitle)
            ShortcutStorage.THEME_RELOJOARIA_ASTRAL ->
                getString(R.string.theme_active_icons_relojoaria_astral_format, activeTitle)
            else -> getString(R.string.active_icon_pack_format, activeTitle)
        }

        radioIconPacks.setOnCheckedChangeListener(null)
        radioIconPacks.removeAllViews()

        packs.forEachIndexed { index, pack ->
            val rb = RadioButton(this).apply {
                id = 1000 + index
                text = pack.title
                setTextColor(ContextCompat.getColor(context, R.color.hud_text_primary))
                setPadding(12, 18, 12, 18)
                tag = pack.id
                isChecked = pack.id == currentId
            }
            radioIconPacks.addView(rb)
        }

        radioIconPacks.setOnCheckedChangeListener { group, checkedId ->
            val selected = group.findViewById<RadioButton>(checkedId)?.tag as? String ?: return@setOnCheckedChangeListener
            val previousId = app.shortcutStorage.getSelectedIconPackId()
            app.shortcutStorage.setSelectedIconPackId(selected)
            app.iconPackManager.clearCache()
            val selectedPack = packs.firstOrNull { it.id == selected }
            val updatedTitle = selectedPack?.title ?: selected
            txtSettingsActivePack.text = when (app.shortcutStorage.getLauncherTheme()) {
                ShortcutStorage.THEME_LUNA ->
                    getString(R.string.theme_active_icons_luna_format, updatedTitle)
                ShortcutStorage.THEME_MAYA ->
                    getString(R.string.theme_active_icons_maya_format, updatedTitle)
                ShortcutStorage.THEME_IRIS ->
                    getString(R.string.theme_active_icons_iris_format, updatedTitle)
                ShortcutStorage.THEME_HAGALEL ->
                    getString(R.string.theme_active_icons_hagalel_format, updatedTitle)
                ShortcutStorage.THEME_AURA_QUARTZ ->
                    getString(R.string.theme_active_icons_aura_quartz_format, updatedTitle)
                ShortcutStorage.THEME_FLORA_ETEREA ->
                    getString(R.string.theme_active_icons_flora_eterea_format, updatedTitle)
                ShortcutStorage.THEME_KINTSUGI_LUNAR ->
                    getString(R.string.theme_active_icons_kintsugi_lunar_format, updatedTitle)
                ShortcutStorage.THEME_RELOJOARIA_ASTRAL ->
                    getString(R.string.theme_active_icons_relojoaria_astral_format, updatedTitle)
                else -> getString(R.string.active_icon_pack_format, updatedTitle)
            }
            refreshFolderSummaries()

            if (selected != previousId &&
                selectedPack != null &&
                selectedPack.kind != IconPackKind.SYSTEM_DEFAULT &&
                selectedPack.kind != IconPackKind.EXTERNAL_APK &&
                selectedPack.kind != IconPackKind.IMPORTED_PACK
            ) {
                val recommendedPalette = app.iconPackManager.getPendingHudAccentSyncPalette(selectedPack.id)
                if (recommendedPalette != null && !isFinishing && !isDestroyed) {
                    AlertDialog.Builder(this)
                        .setTitle(R.string.hud_accent_sync_dialog_title)
                        .setMessage(getString(R.string.hud_accent_sync_dialog_msg, selectedPack.title))
                        .setPositiveButton(R.string.hud_accent_sync_positive) { _, _ ->
                            app.shortcutStorage.setHudCustomAccentEnabled(true)
                            app.shortcutStorage.setHudPrimaryAccentHex(recommendedPalette.primaryHex)
                            app.shortcutStorage.setHudSecondaryAccentHex(recommendedPalette.secondaryHex)
                            switchHudCustomAccent.isChecked = true
                            refreshHudBuilderControls()
                            refreshCoreSkinSection()
                            Toast.makeText(
                                this,
                                getString(R.string.hud_accent_synced_toast, selectedPack.title),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                        .setNegativeButton(R.string.hud_accent_sync_negative, null)
                        .show()
                }
            }
        }
    }

    private fun setupOpacitySlider() {
        val current = app.shortcutStorage.getPanelOpacityPercent()
        seekOpacity.progress = (current - 25).coerceIn(0, 70)
        seekOpacity.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) {
                    app.shortcutStorage.setPanelOpacityPercent(progress + 25)
                }
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })
    }

    private fun setupTransitionsSection() {
        radioTransitionEffects.removeAllViews()
        HilmTransitionEffect.values().forEachIndexed { index, effect ->
            val rb = RadioButton(this).apply {
                id = 2000 + index
                text = "${getString(effect.titleRes)}\n${getString(effect.descriptionRes)}"
                setTextColor(ContextCompat.getColor(context, R.color.hud_text_primary))
                textSize = 13f
                setPadding(12, 16, 12, 16)
                tag = effect.id
            }
            radioTransitionEffects.addView(rb)
        }

        switchTransitionsEnabled.setOnCheckedChangeListener { _, isChecked ->
            if (isUpdatingTransitionUi) return@setOnCheckedChangeListener
            draftTransitionConfig = draftTransitionConfig.copy(enabled = isChecked)
            refreshTransitionDraftUi(replayPreview = true)
        }

        radioTransitionEffects.setOnCheckedChangeListener { group, checkedId ->
            if (isUpdatingTransitionUi) return@setOnCheckedChangeListener
            val rawId = group.findViewById<RadioButton>(checkedId)?.tag as? String ?: return@setOnCheckedChangeListener
            val chosen = HilmTransitionEffect.fromId(rawId)
            draftTransitionConfig = draftTransitionConfig.copy(effect = chosen)
            refreshTransitionDraftUi(replayPreview = true)
        }

        seekTransitionDuration.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (!fromUser || isUpdatingTransitionUi) return
                val ms = (HilmTransitionConfig.MIN_DURATION_MS + progress * 10)
                    .coerceIn(HilmTransitionConfig.MIN_DURATION_MS, HilmTransitionConfig.MAX_DURATION_MS)
                draftTransitionConfig = draftTransitionConfig.copy(durationMs = ms)
                refreshTransitionDraftUi(replayPreview = false)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit

            override fun onStopTrackingTouch(seekBar: SeekBar?) {
                transitionPreviewStage.playPreview(draftTransitionConfig)
            }
        })

        btnPreviewTransition.setOnClickListener {
            transitionPreviewStage.playPreview(draftTransitionConfig)
        }

        btnApplyTransition.setOnClickListener {
            val clean = draftTransitionConfig.sanitized()
            app.shortcutStorage.saveTransitionConfig(clean)
            savedTransitionConfig = clean
            draftTransitionConfig = clean
            refreshTransitionDraftUi(replayPreview = true)
            refreshFolderSummaries()
            Toast.makeText(this, getString(R.string.transitions_applied_toast), Toast.LENGTH_SHORT).show()
        }

        loadTransitionsSection(replayPreview = false)
    }

    private fun loadTransitionsSection(replayPreview: Boolean) {
        savedTransitionConfig = app.shortcutStorage.getTransitionConfig()
        draftTransitionConfig = savedTransitionConfig
        refreshTransitionDraftUi(replayPreview = replayPreview)
        updateAccessibilityBanner()
    }

    private fun updateAccessibilityBanner() {
        val sysReduced = HilmTransitionAnimator.isSystemReducedMotionEnabled(this)
        txtTransitionAccessibilityNote.visibility = if (sysReduced) View.VISIBLE else View.GONE
    }

    private fun refreshTransitionDraftUi(replayPreview: Boolean) {
        isUpdatingTransitionUi = true
        try {
            switchTransitionsEnabled.isChecked = draftTransitionConfig.enabled
            val targetRadioId = 2000 + HilmTransitionEffect.values().indexOf(draftTransitionConfig.effect)
            if (targetRadioId >= 2000 && radioTransitionEffects.checkedRadioButtonId != targetRadioId) {
                radioTransitionEffects.check(targetRadioId)
            }

            val progress = ((draftTransitionConfig.durationMs - HilmTransitionConfig.MIN_DURATION_MS) / 10)
                .coerceIn(0, 42)
            seekTransitionDuration.progress = progress
            seekTransitionDuration.isEnabled = draftTransitionConfig.enabled

            for (i in 0 until radioTransitionEffects.childCount) {
                val child = radioTransitionEffects.getChildAt(i)
                child.isEnabled = draftTransitionConfig.enabled
                child.alpha = if (draftTransitionConfig.enabled) 1f else 0.5f
            }

            txtTransitionDurationValue.text = getString(
                R.string.transitions_duration_format,
                draftTransitionConfig.durationMs
            )

            val hasPendingChanges = draftTransitionConfig != savedTransitionConfig
            txtTransitionPreviewStatus.text = if (hasPendingChanges) {
                getString(
                    R.string.settings_transition_preview_pending,
                    getString(draftTransitionConfig.effect.titleRes)
                )
            } else if (!savedTransitionConfig.enabled) {
                getString(R.string.settings_transition_applied_disabled)
            } else {
                getString(
                    R.string.settings_transition_applied_format,
                    getString(savedTransitionConfig.effect.titleRes),
                    savedTransitionConfig.durationMs
                )
            }
            txtTransitionPreviewStatus.setTextColor(
                ContextCompat.getColor(
                    this,
                    if (hasPendingChanges) R.color.hud_amber else R.color.hud_text_secondary
                )
            )
            btnApplyTransition.isEnabled = hasPendingChanges
            btnApplyTransition.alpha = if (hasPendingChanges) 1f else 0.55f
        } finally {
            isUpdatingTransitionUi = false
        }

        if (replayPreview) {
            transitionPreviewStage.playPreview(draftTransitionConfig)
        }
    }

    private fun keyboardStyleDisplayOptions(): List<Pair<String, String>> = listOf(
        ShortcutStorage.THEME_DEFAULT to getString(R.string.keyboard_style_short_default),
        ShortcutStorage.THEME_LUNA to getString(R.string.keyboard_style_short_luna),
        ShortcutStorage.THEME_MAYA to getString(R.string.keyboard_style_short_maya),
        ShortcutStorage.THEME_HAGALEL to getString(R.string.keyboard_style_short_hagalel),
        ShortcutStorage.THEME_AURA_QUARTZ to getString(R.string.keyboard_style_short_aura_quartz),
        ShortcutStorage.THEME_FLORA_ETEREA to getString(R.string.keyboard_style_short_flora_eterea),
        ShortcutStorage.THEME_KINTSUGI_LUNAR to getString(R.string.keyboard_style_short_kintsugi_lunar),
        ShortcutStorage.THEME_RELOJOARIA_ASTRAL to getString(R.string.keyboard_style_short_relojoaria_astral),
        ShortcutStorage.KEYBOARD_STYLE_IRIS_LUMEN to getString(R.string.keyboard_style_short_iris_lumen),
        ShortcutStorage.KEYBOARD_STYLE_IRIS to getString(R.string.keyboard_style_short_iris),
        ShortcutStorage.KEYBOARD_STYLE_OBSIDIAN to getString(R.string.keyboard_style_short_obsidian),
        ShortcutStorage.KEYBOARD_STYLE_TRON to getString(R.string.keyboard_style_short_tron),
        ShortcutStorage.KEYBOARD_STYLE_TITANIUM to getString(R.string.keyboard_style_short_titanium),
        ShortcutStorage.KEYBOARD_STYLE_TERMINAL to getString(R.string.keyboard_style_short_terminal),
        ShortcutStorage.KEYBOARD_STYLE_HEX_HIVE to getString(R.string.keyboard_style_short_hex_hive),
        ShortcutStorage.KEYBOARD_STYLE_PIXEL_8BIT to getString(R.string.keyboard_style_short_pixel_8bit)
    )

    private fun styleTitleForId(styleId: String): String {
        return keyboardStyleDisplayOptions().firstOrNull { it.first == styleId }?.second ?: styleId
    }

    private fun setupAdaptiveKeyboardSection() {
        switchKeyboardNightAdaptive.setOnCheckedChangeListener(null)
        switchKeyboardNightAdaptive.isChecked = app.shortcutStorage.isKeyboardNightAdaptiveEnabled()
        switchKeyboardNightAdaptive.setOnCheckedChangeListener { _, isChecked ->
            app.shortcutStorage.setKeyboardNightAdaptiveEnabled(isChecked)
            btnKeyboardNightStyle.alpha = if (isChecked) 1f else 0.55f
            refreshFolderSummaries()
        }

        val currentNightStyle = app.shortcutStorage.getKeyboardNightStyle()
        btnKeyboardNightStyle.text = getString(
            R.string.keyboard_night_style_prefix,
            styleTitleForId(currentNightStyle)
        )
        btnKeyboardNightStyle.alpha = if (switchKeyboardNightAdaptive.isChecked) 1f else 0.55f
        btnKeyboardNightStyle.setOnClickListener {
            val options = keyboardStyleDisplayOptions()
            val labels = options.map { it.second }.toTypedArray()
            val activeIdx = options.indexOfFirst { it.first == app.shortcutStorage.getKeyboardNightStyle() }
            AlertDialog.Builder(this)
                .setTitle(R.string.settings_night_style_dialog_title)
                .setSingleChoiceItems(labels, activeIdx) { dialog, which ->
                    app.shortcutStorage.setKeyboardNightStyle(options[which].first)
                    setupAdaptiveKeyboardSection()
                    refreshFolderSummaries()
                    dialog.dismiss()
                }
                .setNegativeButton(R.string.cancel_btn, null)
                .show()
        }

        btnAddKeyboardAppRule.setOnClickListener { showAddAppRuleDialog() }
        btnAddKeyboardSnippet.setOnClickListener { showEditSnippetDialog(null) }

        renderKeyboardAppRules()
        renderKeyboardSnippets()
        refreshFolderSummaries()
    }

    private fun renderKeyboardAppRules() {
        containerKeyboardAppRules.removeAllViews()
        val rules = app.shortcutStorage.getKeyboardAppRules()
        val installedByPkg = app.appRepository.loadInstalledApps().associateBy { it.packageName }
        if (rules.isEmpty()) {
            val emptyTv = TextView(this).apply {
                text = getString(R.string.settings_app_rules_empty_detail)
                setTextColor(ContextCompat.getColor(context, R.color.hud_text_secondary))
                textSize = 12f
                setPadding(4, 6, 4, 6)
            }
            containerKeyboardAppRules.addView(emptyTv)
            return
        }

        val density = resources.displayMetrics.density
        rules.forEach { (pkg, styleId) ->
            val appName = installedByPkg[pkg]?.label ?: pkg
            val row = Button(this).apply {
                text = getString(R.string.settings_app_rule_item_format, appName, pkg, styleTitleForId(styleId))
                isAllCaps = false
                gravity = Gravity.CENTER_VERTICAL or Gravity.START
                setTextColor(ContextCompat.getColor(context, R.color.hud_text_primary))
                textSize = 12f
                backgroundTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#13233A"))
                minHeight = (40 * density).toInt()
                setOnClickListener {
                    AlertDialog.Builder(this@LauncherSettingsActivity)
                        .setTitle(appName)
                        .setItems(
                            arrayOf(
                                getString(R.string.settings_app_rule_action_change),
                                getString(R.string.settings_app_rule_action_remove)
                            )
                        ) { _, idx ->
                            if (idx == 0) {
                                pickStyleForPackage(pkg, appName)
                            } else {
                                app.shortcutStorage.removeKeyboardAppRule(pkg)
                                renderKeyboardAppRules()
                                refreshFolderSummaries()
                            }
                        }
                        .show()
                }
            }
            containerKeyboardAppRules.addView(row)
        }
    }

    private fun showAddAppRuleDialog() {
        val apps = app.appRepository.loadInstalledApps().distinctBy { it.packageName }
        if (apps.isEmpty()) {
            Toast.makeText(this, R.string.settings_no_apps_toast, Toast.LENGTH_SHORT).show()
            return
        }
        val labels = apps.map { "${it.label} (${it.packageName})" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(R.string.settings_pick_app_title)
            .setItems(labels) { _, idx ->
                val chosen = apps[idx]
                pickStyleForPackage(chosen.packageName, chosen.label)
            }
            .setNegativeButton(R.string.cancel_btn, null)
            .show()
    }

    private fun pickStyleForPackage(packageName: String, appLabel: String) {
        val options = keyboardStyleDisplayOptions()
        val labels = options.map { it.second }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.settings_choose_style_for_app_format, appLabel))
            .setItems(labels) { _, idx ->
                app.shortcutStorage.setKeyboardAppRule(packageName, options[idx].first)
                renderKeyboardAppRules()
                refreshFolderSummaries()
            }
            .setNegativeButton(R.string.cancel_btn, null)
            .show()
    }

    private fun renderKeyboardSnippets() {
        containerKeyboardSnippets.removeAllViews()
        val snippets = app.shortcutStorage.getKeyboardSnippets()
        if (snippets.isEmpty()) {
            val emptyTv = TextView(this).apply {
                text = getString(R.string.settings_snippets_empty_detail)
                setTextColor(ContextCompat.getColor(context, R.color.hud_text_secondary))
                textSize = 12f
                setPadding(4, 6, 4, 6)
            }
            containerKeyboardSnippets.addView(emptyTv)
            return
        }
        val density = resources.displayMetrics.density
        snippets.forEach { snip ->
            val preview = if (snip.text.length > 42) "${snip.text.take(42)}…" else snip.text
            val btn = Button(this).apply {
                text = getString(R.string.settings_snippet_item_format, snip.trigger, preview)
                isAllCaps = false
                gravity = Gravity.CENTER_VERTICAL or Gravity.START
                setTextColor(ContextCompat.getColor(context, R.color.hud_text_primary))
                textSize = 12f
                backgroundTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#13233A"))
                minHeight = (40 * density).toInt()
                setOnClickListener { showEditSnippetDialog(snip) }
            }
            containerKeyboardSnippets.addView(btn)
        }
    }

    private fun showEditSnippetDialog(existing: HilmKeyboardSnippet?) {
        val density = resources.displayMetrics.density
        val pad = (16 * density).toInt()
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, pad / 2)
        }
        val inputTrigger = EditText(this).apply {
            hint = getString(R.string.settings_snippet_trigger_input_hint)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            setText(existing?.trigger.orEmpty())
        }
        val inputText = EditText(this).apply {
            hint = getString(R.string.settings_snippet_text_input_hint)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 2
            setText(existing?.text.orEmpty())
        }
        container.addView(inputTrigger)
        container.addView(inputText)

        val builder = AlertDialog.Builder(this)
            .setTitle(
                if (existing == null) getString(R.string.settings_snippet_new_title)
                else getString(R.string.settings_snippet_edit_trigger_title, existing.trigger)
            )
            .setView(container)
            .setPositiveButton(R.string.save_btn) { _, _ ->
                val trigger = app.shortcutStorage.sanitizeSnippetTrigger(inputTrigger.text.toString())
                val body = inputText.text.toString().trim()
                if (trigger.isEmpty() || body.isEmpty()) {
                    Toast.makeText(this, R.string.settings_snippet_fill_short_toast, Toast.LENGTH_SHORT).show()
                } else {
                    app.shortcutStorage.upsertKeyboardSnippet(trigger, body, existing?.id)
                    renderKeyboardSnippets()
                    refreshFolderSummaries()
                }
            }
            .setNegativeButton(R.string.cancel_btn, null)
        if (existing != null) {
            builder.setNeutralButton(R.string.delete_pack) { _, _ ->
                app.shortcutStorage.deleteKeyboardSnippet(existing.id)
                renderKeyboardSnippets()
                refreshFolderSummaries()
            }
        }
        builder.show()
    }

    private fun setupHudBuilderSection() {
        switchHudCustomAccent.setOnCheckedChangeListener(null)
        val enabled = app.shortcutStorage.isHudCustomAccentEnabled()
        switchHudCustomAccent.isChecked = enabled
        switchHudCustomAccent.setOnCheckedChangeListener { _, isChecked ->
            app.shortcutStorage.setHudCustomAccentEnabled(isChecked)
            refreshHudBuilderControls()
            refreshCoreSkinSection()
        }

        val presets = listOf(
            Triple("IRIUNAYA", "#22D3EE", "#F59E0B"),
            Triple("Luna", "#00E5FF", "#8B5CF6"),
            Triple("Maya", "#F5B942", "#38BDF8"),
            Triple("Tron", "#34D399", "#0EA5E9"),
            Triple("Íris", "#FB923C", "#F43F5E")
        )
        containerHudPresetRow.removeAllViews()
        val density = resources.displayMetrics.density
        val padH = (5 * density).toInt()
        val padV = (4 * density).toInt()
        val btnHeight = (38 * density).toInt()
        val gapEnd = (4 * density).toInt()
        presets.forEachIndexed { index, (label, pri, sec) ->
            val btn = AppCompatButton(this).apply {
                text = label
                isAllCaps = false
                maxLines = 1
                isSingleLine = true
                ellipsize = TextUtils.TruncateAt.END
                gravity = Gravity.CENTER
                includeFontPadding = false
                minWidth = 0
                minimumWidth = 0
                minHeight = btnHeight
                minimumHeight = btnHeight
                setPaddingRelative(padH, padV, padH, padV)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
                    this,
                    9,
                    11,
                    1,
                    TypedValue.COMPLEX_UNIT_SP
                )
                setTextColor(Color.parseColor(pri))
                backgroundTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#13233A"))
                layoutParams = LinearLayout.LayoutParams(0, btnHeight, 1f).apply {
                    marginEnd = if (index < presets.lastIndex) gapEnd else 0
                }
                setOnClickListener {
                    app.shortcutStorage.setHudCustomAccentEnabled(true)
                    app.shortcutStorage.setHudPrimaryAccentHex(pri)
                    app.shortcutStorage.setHudSecondaryAccentHex(sec)
                    switchHudCustomAccent.isChecked = true
                    refreshHudBuilderControls()
                }
            }
            containerHudPresetRow.addView(btn)
        }

        btnHudPrimaryColor.setOnClickListener { showHexColorDialog(isPrimary = true) }
        btnHudSecondaryColor.setOnClickListener { showHexColorDialog(isPrimary = false) }

        seekHudGlow.setOnSeekBarChangeListener(null)
        seekHudGlow.progress = app.shortcutStorage.getHudGlowIntensity()
        seekHudGlow.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) {
                    app.shortcutStorage.setHudGlowIntensity(progress)
                    txtHudGlowValue.text = getString(R.string.hud_glow_format, progress)
                }
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })

        refreshHudBuilderControls()
    }

    private fun refreshHudBuilderControls() {
        val enabled = app.shortcutStorage.isHudCustomAccentEnabled()
        val primary = app.shortcutStorage.getHudPrimaryAccentHex()
        val secondary = app.shortcutStorage.getHudSecondaryAccentHex()
        val glow = app.shortcutStorage.getHudGlowIntensity()

        btnHudPrimaryColor.text = getString(R.string.settings_hud_primary_btn_format, primary)
        btnHudSecondaryColor.text = getString(R.string.settings_hud_secondary_btn_format, secondary)
        btnHudPrimaryColor.setTextColor(app.shortcutStorage.parseColorSafe(primary, Color.CYAN))
        btnHudSecondaryColor.setTextColor(app.shortcutStorage.parseColorSafe(secondary, Color.YELLOW))
        txtHudGlowValue.text = getString(R.string.hud_glow_format, glow)

        val alpha = if (enabled) 1f else 0.55f
        containerHudPresetRow.alpha = alpha
        btnHudPrimaryColor.alpha = alpha
        btnHudSecondaryColor.alpha = alpha
        seekHudGlow.isEnabled = enabled
        seekHudGlow.alpha = alpha
    }

    private fun showHexColorDialog(isPrimary: Boolean) {
        val currentHex = if (isPrimary) {
            app.shortcutStorage.getHudPrimaryAccentHex()
        } else {
            app.shortcutStorage.getHudSecondaryAccentHex()
        }
        val input = EditText(this).apply {
            hint = getString(R.string.settings_hex_hint)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            setText(currentHex)
            setSelection(text.length)
            val pad = (16 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 2, pad, pad / 2)
        }
        AlertDialog.Builder(this)
            .setTitle(
                if (isPrimary) R.string.settings_hex_dialog_primary_title
                else R.string.settings_hex_dialog_secondary_title
            )
            .setView(input)
            .setPositiveButton(R.string.apply_label) { _, _ ->
                val clean = app.shortcutStorage.normalizeHexColor(input.text.toString(), "")
                if (clean.isEmpty()) {
                    Toast.makeText(this, R.string.settings_hex_invalid_length, Toast.LENGTH_SHORT).show()
                } else {
                    app.shortcutStorage.setHudCustomAccentEnabled(true)
                    if (isPrimary) {
                        app.shortcutStorage.setHudPrimaryAccentHex(clean)
                    } else {
                        app.shortcutStorage.setHudSecondaryAccentHex(clean)
                    }
                    switchHudCustomAccent.isChecked = true
                    refreshHudBuilderControls()
                }
            }
            .setNegativeButton(R.string.cancel_btn, null)
            .show()
    }

    private fun gestureActionOptions(): List<Pair<String, String>> = listOf(
        ShortcutStorage.ACTION_COMMAND_HUD to getString(R.string.gesture_label_command_hud),
        ShortcutStorage.ACTION_APP_DRAWER to getString(R.string.gesture_label_app_drawer),
        ShortcutStorage.ACTION_NOTIFICATIONS to getString(R.string.gesture_label_notifications),
        ShortcutStorage.ACTION_LOCK_SCREEN to getString(R.string.gesture_label_lock_screen),
        ShortcutStorage.ACTION_EDIT_MODE to getString(R.string.gesture_label_edit_mode),
        ShortcutStorage.ACTION_SETTINGS to getString(R.string.gesture_label_settings),
        ShortcutStorage.ACTION_TOP_DRAWER to getString(R.string.gesture_label_top_drawer),
        ShortcutStorage.ACTION_CAMERA to getString(R.string.gesture_label_camera),
        ShortcutStorage.ACTION_NONE to getString(R.string.gesture_label_none)
    )

    private fun actionLabel(actionId: String): String {
        return gestureActionOptions().firstOrNull { it.first == actionId }?.second ?: actionId
    }

    private fun setupGesturesSection() {
        val bindings = listOf(
            Triple(btnGestureSwipeUp, ShortcutStorage.GESTURE_SWIPE_UP, getString(R.string.gesture_short_swipe_up)),
            Triple(btnGestureSwipeDown, ShortcutStorage.GESTURE_SWIPE_DOWN, getString(R.string.gesture_short_swipe_down)),
            Triple(btnGestureDoubleTap, ShortcutStorage.GESTURE_DOUBLE_TAP, getString(R.string.gesture_short_double_tap)),
            Triple(btnGestureCoreLongPress, ShortcutStorage.GESTURE_CORE_LONG_PRESS, getString(R.string.gesture_short_core_long))
        )
        val options = gestureActionOptions()
        val labels = options.map { it.second }.toTypedArray()
        bindings.forEach { (btn, trigger, title) ->
            val current = app.shortcutStorage.getGestureAction(trigger)
            btn.text = getString(R.string.settings_gesture_btn_format, title, actionLabel(current))
            btn.setOnClickListener {
                val activeIdx = options.indexOfFirst { it.first == app.shortcutStorage.getGestureAction(trigger) }
                AlertDialog.Builder(this)
                    .setTitle(title)
                    .setSingleChoiceItems(labels, activeIdx) { dialog, which ->
                        val chosenAction = options[which].first
                        app.shortcutStorage.setGestureAction(trigger, chosenAction)
                        setupGesturesSection()
                        dialog.dismiss()
                        if (chosenAction == ShortcutStorage.ACTION_LOCK_SCREEN &&
                            !HilmAccessibilityService.isServiceEnabled(this)
                        ) {
                            Toast.makeText(
                                this,
                                R.string.settings_lock_enable_toast,
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                    .setNegativeButton(R.string.cancel_btn, null)
                    .show()
            }
        }
        btnAccessibilityLockAccess.setOnClickListener {
            if (!HilmAccessibilityService.openAccessibilitySettings(this)) {
                Toast.makeText(this, R.string.settings_accessibility_open_fallback, Toast.LENGTH_LONG).show()
            }
        }
        refreshAccessibilityLockStatus()
    }

    private fun refreshAccessibilityLockStatus() {
        val active = HilmAccessibilityService.isServiceEnabled(this)
        btnAccessibilityLockAccess.text = getString(
            if (active) R.string.accessibility_lock_status_active
            else R.string.accessibility_lock_status_inactive
        )
        btnAccessibilityLockAccess.setTextColor(
            ContextCompat.getColor(
                this,
                if (active) R.color.hud_cyan else R.color.hud_amber
            )
        )
    }

    private fun setupNotificationBadgesSection() {
        switchNotificationBadges.setOnCheckedChangeListener(null)
        switchNotificationBadges.isChecked = app.shortcutStorage.isNotificationBadgesEnabled()
        switchNotificationBadges.setOnCheckedChangeListener { _, isChecked ->
            app.shortcutStorage.setNotificationBadgesEnabled(isChecked)
            refreshNotificationBadgesControls()
            refreshFolderSummaries()
            if (isChecked && !HilmNotificationHub.isNotificationAccessEnabled(this)) {
                Toast.makeText(
                    this,
                    R.string.settings_notif_enable_toast,
                    Toast.LENGTH_LONG
                ).show()
            }
        }
        btnNotificationAccess.setOnClickListener {
            if (!HilmNotificationHub.openNotificationAccessSettings(this)) {
                Toast.makeText(
                    this,
                    R.string.settings_notif_open_fallback,
                    Toast.LENGTH_LONG
                ).show()
            }
        }
        refreshNotificationBadgesControls()
    }

    private fun refreshNotificationBadgesControls() {
        switchNotificationBadges.setOnCheckedChangeListener(null)
        switchNotificationBadges.isChecked = app.shortcutStorage.isNotificationBadgesEnabled()
        switchNotificationBadges.setOnCheckedChangeListener { _, isChecked ->
            app.shortcutStorage.setNotificationBadgesEnabled(isChecked)
            refreshNotificationBadgesControls()
            refreshFolderSummaries()
        }
        val granted = HilmNotificationHub.isNotificationAccessEnabled(this)
        btnNotificationAccess.text = getString(
            if (granted) R.string.hud_notification_access_active
            else R.string.hud_notification_access_inactive
        )
        btnNotificationAccess.setTextColor(
            ContextCompat.getColor(
                this,
                if (granted) R.color.hud_cyan else R.color.hud_amber
            )
        )
    }

    private fun setupOptionalHudWidgetsSection() {
        switchHudWidgetClock.setOnCheckedChangeListener(null)
        switchHudWidgetBattery.setOnCheckedChangeListener(null)
        switchHudWidgetMedia.setOnCheckedChangeListener(null)

        switchHudWidgetClock.isChecked = app.shortcutStorage.isHudClockWidgetEnabled()
        switchHudWidgetBattery.isChecked = app.shortcutStorage.isHudBatteryWidgetEnabled()
        switchHudWidgetMedia.isChecked = app.shortcutStorage.isHudMediaWidgetEnabled()

        switchHudWidgetClock.setOnCheckedChangeListener { _, isChecked ->
            app.shortcutStorage.setHudClockWidgetEnabled(isChecked)
            refreshFolderSummaries()
        }
        switchHudWidgetBattery.setOnCheckedChangeListener { _, isChecked ->
            app.shortcutStorage.setHudBatteryWidgetEnabled(isChecked)
            refreshFolderSummaries()
        }
        switchHudWidgetMedia.setOnCheckedChangeListener { _, isChecked ->
            app.shortcutStorage.setHudMediaWidgetEnabled(isChecked)
            refreshFolderSummaries()
            if (isChecked && !HilmNotificationHub.isNotificationAccessEnabled(this)) {
                Toast.makeText(
                    this,
                    R.string.settings_media_notif_toast,
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun setupHiddenAppsManager() {
        btnManageHiddenApps.setOnClickListener { showManageHiddenAppsDialog() }
        refreshHiddenAppsButton()
    }

    private fun refreshHiddenAppsButton() {
        val count = app.shortcutStorage.getHiddenPackages().size
        btnManageHiddenApps.text = getString(R.string.manage_hidden_apps_format, count)
        btnManageHiddenApps.setTextColor(
            ContextCompat.getColor(
                this,
                if (count > 0) R.color.hud_amber else R.color.hud_text_primary
            )
        )
    }

    private fun showManageHiddenAppsDialog() {
        val allApps = app.appRepository.loadInstalledApps()
        val installedByPkg = allApps.associateBy { it.packageName }
        val hiddenPkgs = app.shortcutStorage.getHiddenPackages().sortedBy { pkg ->
            installedByPkg[pkg]?.label?.lowercase(Locale.getDefault()) ?: pkg
        }

        if (hiddenPkgs.isEmpty()) {
            showPickAppsToHideDialog(allApps)
            return
        }

        val labels = hiddenPkgs.map { pkg ->
            val name = installedByPkg[pkg]?.label ?: pkg
            getString(R.string.settings_hidden_unhide_prefix_format, name)
        }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle(getString(R.string.settings_hidden_apps_dialog_title, hiddenPkgs.size))
            .setItems(labels) { _, which ->
                val target = hiddenPkgs[which]
                app.shortcutStorage.unhideApp(target)
                refreshHiddenAppsButton()
                refreshFolderSummaries()
                val label = installedByPkg[target]?.label ?: target
                Toast.makeText(
                    this,
                    getString(R.string.drawer_app_returned_short, label),
                    Toast.LENGTH_SHORT
                ).show()
            }
            .setPositiveButton(R.string.settings_hidden_add_btn) { _, _ ->
                showPickAppsToHideDialog(allApps)
            }
            .setNeutralButton(R.string.settings_hidden_apps_restore_all) { _, _ ->
                app.shortcutStorage.setHiddenPackages(emptySet())
                refreshHiddenAppsButton()
                refreshFolderSummaries()
                Toast.makeText(this, R.string.settings_hidden_apps_restored_all, Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(R.string.close_label, null)
            .show()
    }

    private fun showPickAppsToHideDialog(allApps: List<com.nossouniverso.launcher.model.AppInfo>) {
        val hidden = app.shortcutStorage.getHiddenPackages()
        val visibleApps = allApps.filter { it.packageName !in hidden }
        if (visibleApps.isEmpty()) {
            Toast.makeText(this, R.string.settings_hidden_all_hidden_toast, Toast.LENGTH_SHORT).show()
            return
        }
        val labels = visibleApps.map { it.label }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(R.string.settings_hide_app_dialog_title)
            .setItems(labels) { _, which ->
                val chosen = visibleApps[which]
                app.shortcutStorage.hideApp(chosen.packageName)
                refreshHiddenAppsButton()
                refreshFolderSummaries()
                Toast.makeText(
                    this,
                    getString(R.string.drawer_app_hidden_short, chosen.label),
                    Toast.LENGTH_SHORT
                ).show()
            }
            .setNegativeButton(R.string.cancel_btn, null)
            .show()
    }
}
