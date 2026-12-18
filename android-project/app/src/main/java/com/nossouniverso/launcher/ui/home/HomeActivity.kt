package com.nossouniverso.launcher.ui.home

import android.Manifest
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import android.text.InputType
import android.text.TextUtils
import android.view.DragEvent
import android.view.GestureDetector
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.WindowManager
import android.view.animation.LinearInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.TooltipCompat
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.constraintlayout.widget.ConstraintSet
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import com.nossouniverso.launcher.NossoUniversoApp
import com.nossouniverso.launcher.R
import com.nossouniverso.launcher.data.HilmCommandActionId
import com.nossouniverso.launcher.data.ShortcutStorage
import com.nossouniverso.launcher.data.ThemeWallpaperConfig
import com.nossouniverso.launcher.data.ThemeWallpaperManager
import com.nossouniverso.launcher.data.WallpaperCatalog
import com.nossouniverso.launcher.i18n.HilmLanguageId
import com.nossouniverso.launcher.i18n.HilmLocaleManager
import com.nossouniverso.launcher.i18n.withHilmLocale
import com.nossouniverso.launcher.model.AppInfo
import com.nossouniverso.launcher.model.CoreRendererIds
import com.nossouniverso.launcher.model.CoreSizeMode
import com.nossouniverso.launcher.model.CoreSkinCatalogEntry
import com.nossouniverso.launcher.model.HilmTransitionConfig
import com.nossouniverso.launcher.model.IconPackInfo
import com.nossouniverso.launcher.model.ShortcutSlot
import com.nossouniverso.launcher.model.SlotPosition
import com.nossouniverso.launcher.notifications.HilmNotificationHub
import com.nossouniverso.launcher.notifications.HilmNotificationListenerService
import com.nossouniverso.launcher.system.HilmAccessibilityService
import com.nossouniverso.launcher.system.HudTelemetryCollector
import com.nossouniverso.launcher.system.HudTelemetrySnapshot
import com.nossouniverso.launcher.system.StealthPowerState
import com.nossouniverso.launcher.ui.drawer.AppDrawerBottomSheet
import com.nossouniverso.launcher.ui.settings.IconPackManagerActivity
import com.nossouniverso.launcher.ui.settings.LauncherSettingsActivity
import com.nossouniverso.launcher.ui.settings.WallpaperGalleryActivity
import com.nossouniverso.launcher.voice.IriunayaVoiceCommandRouter
import com.nossouniverso.launcher.voice.IriunayaVoiceManager
import com.nossouniverso.launcher.ui.views.ElectricIconTouchFrame
import com.nossouniverso.launcher.ui.views.HilmCoreView
import com.nossouniverso.launcher.ui.views.HilmPortalDrawerButton
import com.nossouniverso.launcher.ui.views.HilmPortalOverlayView
import com.nossouniverso.launcher.ui.views.HilmTransitionAnimator
import com.nossouniverso.launcher.ui.views.HudBatteryWidgetView
import com.nossouniverso.launcher.ui.views.HudClockWidgetView
import com.nossouniverso.launcher.ui.views.HudDockSlotView
import com.nossouniverso.launcher.ui.views.HudFrameView
import com.nossouniverso.launcher.ui.views.HudMediaWidgetView
import com.nossouniverso.launcher.ui.views.IconTouchPalette
import com.nossouniverso.launcher.ui.views.IrisHologramAmbientView
import com.nossouniverso.launcher.ui.views.IriunayaHudOverlayView
import com.nossouniverso.launcher.ui.views.StealthVisualPalette
import com.nossouniverso.launcher.updater.ApkDownloadResult
import com.nossouniverso.launcher.updater.LauncherUpdateManager
import com.nossouniverso.launcher.updater.UpdateCheckResult
import com.nossouniverso.launcher.updater.UpdateInstallHostActivity
import com.nossouniverso.launcher.updater.UpdateInstallReceiver
import java.io.File
import java.lang.ref.WeakReference
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.pow

class HomeActivity : AppCompatActivity() {

    private lateinit var app: NossoUniversoApp
    private lateinit var homeOuterRoot: View
    private lateinit var homeRoot: View
    private lateinit var imgThemeWallpaper: ImageView
    private lateinit var imgCuratedWallpaper: ImageView
    private lateinit var irisHologramAmbient: IrisHologramAmbientView
    private lateinit var scrimLunaTop: View
    private lateinit var scrimLunaBottom: View
    private lateinit var txtHomeStealthBadge: TextView
    private lateinit var btnLunaOrbitalCore: ImageButton
    private lateinit var hudFrameView: HudFrameView
    private lateinit var iriunayaHudOverlay: IriunayaHudOverlayView
    private lateinit var hilmCoreView: HilmCoreView
    private val iriunayaCoreBoundsScratch = RectF()
    private lateinit var editModeBar: LinearLayout
    private lateinit var btnFinishEdit: TextView

    private lateinit var btnTopDrawerHandle: View
    private lateinit var btnLeftDrawerHandle: View
    private lateinit var btnRightDrawerHandle: View
    private lateinit var topSideDrawer: LinearLayout
    private lateinit var leftSideDrawer: LinearLayout
    private lateinit var rightSideDrawer: LinearLayout
    private lateinit var hudTopWidgetsRow: LinearLayout
    private lateinit var hudClockWidget: HudClockWidgetView
    private lateinit var hudBatteryWidget: HudBatteryWidgetView
    private lateinit var hudMediaWidget: HudMediaWidgetView
    private lateinit var btnVoiceCommand: ImageButton
    private lateinit var txtVoiceStatusPill: TextView
    private lateinit var voiceManager: IriunayaVoiceManager
    private val voiceCommandRouter = IriunayaVoiceCommandRouter()
    private var voiceMicBackground: GradientDrawable? = null
    private var voicePulseAnimator: ValueAnimator? = null
    private val voiceClearRunnable = Runnable { clearVoiceStatus() }

    private lateinit var coreUpdatePopover: LinearLayout
    private lateinit var btnCloseUpdatePopover: TextView
    private lateinit var tvUpdateMessage: TextView
    private lateinit var progressUpdateDownload: ProgressBar
    private lateinit var btnUpdateAction: Button
    private lateinit var coreDashboardPanel: LinearLayout
    private lateinit var txtDashboardTitle: TextView
    private lateinit var txtDashboardLiveBadge: TextView
    private lateinit var btnCloseDashboard: TextView
    private lateinit var txtDashRamValue: TextView
    private lateinit var progressDashRam: ProgressBar
    private lateinit var txtDashStorageValue: TextView
    private lateinit var progressDashStorage: ProgressBar
    private lateinit var txtDashCpuClockValue: TextView
    private lateinit var txtDashThermalValue: TextView
    private lateinit var progressDashCpuClock: ProgressBar
    private lateinit var txtDashBatteryValue: TextView
    private lateinit var txtDashBatteryDetail: TextView
    private lateinit var txtDashNetworkValue: TextView
    private lateinit var txtDashTrafficValue: TextView
    private lateinit var txtDashSystemValue: TextView
    private lateinit var txtDashDeviceModel: TextView
    private lateinit var telemetryCollector: HudTelemetryCollector
    private lateinit var updateManager: LauncherUpdateManager
    private lateinit var hilmPortalOverlay: HilmPortalOverlayView

    private val dashboardHandler = Handler(Looper.getMainLooper())
    private var isDashboardPolling = false
    private val dashboardPollRunnable = object : Runnable {
        override fun run() {
            if (!isDashboardPolling || isFinishing || isDestroyed) return
            if (!::coreDashboardPanel.isInitialized || coreDashboardPanel.visibility != View.VISIBLE) {
                isDashboardPolling = false
                return
            }
            refreshDashboardSample()
            dashboardHandler.postDelayed(this, 2000L)
        }
    }

    private val dockViews = mutableMapOf<SlotPosition, HudDockSlotView>()
    private lateinit var dockCenterDrawer: HilmPortalDrawerButton
    private val singularityIconLocScratch = IntArray(2)
    private var singularityIconsResetRequired = false

    private var installedApps: List<AppInfo> = emptyList()
    private var slots: Map<SlotPosition, ShortcutSlot> = emptyMap()
    private var isEditMode = false
    private var isTopDrawerOpen = false
    private var isLeftDrawerOpen = false
    private var isRightDrawerOpen = false
    private var hudButtonPulseAnimator: ValueAnimator? = null
    private var lunaOrbitalDrawable: GradientDrawable? = null
    private var lunaTopDrawerHaloDrawable: GradientDrawable? = null
    private var lunaTopDrawerPanelDrawable: GradientDrawable? = null
    private var isPortalLaunching = false
    private var lastTransitionConfig: HilmTransitionConfig? = null
    private var pendingIconTransitionReplay = false
    private var homePowerUpPreDrawListener: ViewTreeObserver.OnPreDrawListener? = null
    private val homePowerUpOvershoot = OvershootInterpolator(1.05f)
    private var isStealthLowPowerMode = false
    private var stealthObserver: ((StealthPowerState) -> Unit)? = null
    private var coreSkinObserver: (() -> Unit)? = null
    private var pendingSwapSource: SlotPosition? = null
    private var pendingCustomIconTarget: SlotPosition? = null
    private var activeCustomWallpaperConfig: ThemeWallpaperConfig? = null
    private var loadedWallpaperKey: String? = null
    private var loadedWallpaperBitmap: Bitmap? = null
    private var loadedCuratedWallpaperId: String? = null
    private var loadedCuratedWallpaperBitmap: Bitmap? = null
    private val curatedWallpaperSeq = AtomicInteger(0)
    private var packageReceiver: BroadcastReceiver? = null
    private var installUiReceiver: BroadcastReceiver? = null
    private var batteryReceiver: BroadcastReceiver? = null
    private var isTorchEnabled: Boolean = false
    private var torchCallback: CameraManager.TorchCallback? = null
    private var notificationListener: (() -> Unit)? = null
    private var mediaSessionManager: MediaSessionManager? = null
    private var activeMediaController: MediaController? = null
    private var activeMediaCallback: MediaController.Callback? = null
    private var activeSessionsListener: MediaSessionManager.OnActiveSessionsChangedListener? = null

    private val bgExecutor = Executors.newSingleThreadExecutor()
    private val reloadSeq = AtomicInteger(0)

    private var gestureStartX = 0f
    private var gestureStartY = 0f
    private var gestureTriggered = false
    private var touchSlopPx = 24f
    private lateinit var emptySpaceGestureDetector: GestureDetector

    private var updateState: UpdateUiState = UpdateUiState.IDLE
    private var availableUpdate: UpdateCheckResult.UpdateAvailable? = null
    private var downloadedApkFile: File? = null
    @Volatile
    private var isResumedForInstallConfirm: Boolean = false
    @Volatile
    private var pendingInstallConfirmIntent: Intent? = null
    private var appliedLanguage: HilmLanguageId? = null

    private enum class UpdateUiState {
        IDLE,
        CHECKING,
        UP_TO_DATE,
        UPDATE_AVAILABLE,
        DOWNLOADING,
        PERMISSION_REQUIRED,
        READY_TO_INSTALL,
        INSTALLED_SUCCESS,
        ERROR
    }

    private val recordAudioPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            if (::voiceManager.isInitialized) {
                voiceManager.startListening()
            }
        } else {
            showVoiceStatus("Permissão de microfone negada.", autoClearMs = 2600L)
        }
    }

    private val requestInstallPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        val apkFile = downloadedApkFile
        if (apkFile != null && apkFile.exists()) {
            if (updateManager.canInstallPackages()) {
                launchApkInstaller(apkFile)
            } else {
                updateState = UpdateUiState.PERMISSION_REQUIRED
                renderUpdatePopover(
                    message = getString(R.string.update_permission_denied_toast),
                    actionLabel = getString(R.string.update_action_authorize),
                    actionEnabled = true
                )
            }
        }
    }

    private val installApkLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        when (result.resultCode) {
            Activity.RESULT_OK -> {
                updateState = UpdateUiState.INSTALLED_SUCCESS
                renderUpdatePopover(
                    message = getString(R.string.update_installed_success),
                    actionLabel = getString(R.string.update_action_close),
                    actionEnabled = true
                )
            }
            Activity.RESULT_CANCELED -> {
                updateState = UpdateUiState.READY_TO_INSTALL
                renderUpdatePopover(
                    message = getString(R.string.update_install_canceled),
                    actionLabel = getString(R.string.update_action_install_now),
                    actionEnabled = true
                )
            }
            else -> {
                updateState = UpdateUiState.READY_TO_INSTALL
                renderUpdatePopover(
                    message = getString(R.string.update_install_failed),
                    actionLabel = getString(R.string.update_action_retry_install),
                    actionEnabled = true
                )
            }
        }
    }

    private val pickCustomIconLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        val target = pendingCustomIconTarget ?: return@registerForActivityResult
        pendingCustomIconTarget = null
        if (uri != null) {
            try {
                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: SecurityException) {
                // Provider may not grant persistable permission
            }
            val current = slots[target] ?: return@registerForActivityResult
            if (!current.isEmpty && current.packageName != null && current.activityName != null) {
                slots = app.shortcutStorage.assignSlot(
                    position = target,
                    packageName = current.packageName,
                    activityName = current.activityName,
                    customLabel = current.customLabel,
                    customIconUri = uri.toString()
                )
                renderAllSlots()
            }
        }
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase.withHilmLocale(ShortcutStorage(newBase)))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
        setContentView(R.layout.activity_home)
        homeOuterRoot = findViewById(R.id.homeOuterRoot)
        homeRoot = findViewById(R.id.homeRoot)
        homeRoot.setBackgroundColor(Color.TRANSPARENT)
        ViewCompat.setOnApplyWindowInsetsListener(homeRoot) { v, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        androidx.core.view.WindowInsetsControllerCompat(window, homeOuterRoot).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        ViewCompat.requestApplyInsets(homeOuterRoot)

        touchSlopPx = ViewConfiguration.get(this).scaledTouchSlop.toFloat()

        app = application as NossoUniversoApp
        appliedLanguage = HilmLocaleManager.resolveEffectiveLanguage(app.shortcutStorage)
        telemetryCollector = HudTelemetryCollector(this)
        updateManager = LauncherUpdateManager(this)
        bindViews()
        setupListeners()
        setupVoiceCommands()
        preventHomeBackExit()
        registerInstallUiReceiver()
        registerBatteryReceiver()
        val powerObserver: (StealthPowerState) -> Unit = { state ->
            if (!isFinishing && !isDestroyed) {
                applyStealthPowerState(state)
            }
        }
        stealthObserver = powerObserver
        app.stealthPowerManager.addListener(notifyImmediately = true, listener = powerObserver)
        val skinObserver: () -> Unit = {
            runOnUiThread {
                if (!isFinishing && !isDestroyed && ::hilmCoreView.isInitialized) {
                    applyLauncherTheme()
                }
            }
        }
        coreSkinObserver = skinObserver
        app.coreSkinManager.addSkinAppearanceListener(skinObserver)
        handleIncomingUpdateIntent(intent)

        packageReceiver = app.appRepository.registerPackageReceiver {
            runOnUiThread {
                app.iconPackManager.clearCache()
                reloadAppsAndRender()
            }
        }
        registerTorchStateCallback()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingUpdateIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        val currentLanguage = HilmLocaleManager.resolveEffectiveLanguage(app.shortcutStorage)
        if (appliedLanguage != null && appliedLanguage != currentLanguage) {
            recreate()
            return
        }
        isResumedForInstallConfirm = true
        activeForegroundRef = WeakReference(this)
        isPortalLaunching = false
        if (::hilmPortalOverlay.isInitialized) {
            hilmPortalOverlay.cancelPortal()
        }
        val currentTransitionConfig = app.shortcutStorage.getTransitionConfig()
        if (lastTransitionConfig != null && lastTransitionConfig != currentTransitionConfig) {
            pendingIconTransitionReplay = true
        }
        lastTransitionConfig = currentTransitionConfig

        val opacityPercent = app.shortcutStorage.getPanelOpacityPercent()
        hudFrameView.panelOpacityPercent = opacityPercent
        dockViews.values.forEach { it.panelOpacityPercent = opacityPercent }
        hudClockWidget.panelOpacityPercent = opacityPercent
        hudBatteryWidget.panelOpacityPercent = opacityPercent
        hudMediaWidget.panelOpacityPercent = opacityPercent
        app.stealthPowerManager.refreshState()
        applyLauncherTheme()
        syncOptionalHudWidgets()
        if (::hilmCoreView.isInitialized) {
            hilmCoreView.setHostResumed(true)
        }
        if (::irisHologramAmbient.isInitialized) {
            irisHologramAmbient.setHostResumed(true)
        }
        if (::iriunayaHudOverlay.isInitialized) {
            iriunayaHudOverlay.setHostResumed(true)
        }
        if (notificationListener == null) {
            val listener = {
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        renderNotificationTelemetry()
                    }
                }
            }
            notificationListener = listener
            HilmNotificationHub.addListener(listener)
        }
        renderNotificationTelemetry()
        reloadAppsAndRender()
        scheduleHomePowerUpCascade()
        if (::coreDashboardPanel.isInitialized && coreDashboardPanel.visibility == View.VISIBLE) {
            startDashboardPolling()
        }
        dispatchPendingInstallConfirmIfReady()
    }

    override fun onPause() {
        clearPendingHomePowerUpPreDraw()
        snapHomePowerUpViewsImmediately()
        resetSingularityIconAttraction()
        isResumedForInstallConfirm = false
        stopDashboardPolling()
        pauseOptionalHudWidgets()
        notificationListener?.let { HilmNotificationHub.removeListener(it) }
        notificationListener = null
        if (::hilmCoreView.isInitialized) {
            hilmCoreView.setHostResumed(false)
        }
        if (::irisHologramAmbient.isInitialized) {
            irisHologramAmbient.setHostResumed(false)
        }
        if (::iriunayaHudOverlay.isInitialized) {
            iriunayaHudOverlay.setHostResumed(false)
        }
        cancelVoiceSessionForBackground()
        super.onPause()
    }

    override fun onStop() {
        clearPendingHomePowerUpPreDraw()
        snapHomePowerUpViewsImmediately()
        stopDashboardPolling()
        isPortalLaunching = false
        hudButtonPulseAnimator?.cancel()
        hudButtonPulseAnimator = null
        if (::hilmPortalOverlay.isInitialized) {
            hilmPortalOverlay.cancelPortal()
        }
        if (::topSideDrawer.isInitialized) HilmTransitionAnimator.cancelRunning(topSideDrawer)
        listOf(
            SlotPosition.TOP_1,
            SlotPosition.TOP_2,
            SlotPosition.TOP_3,
            SlotPosition.TOP_4,
            SlotPosition.TOP_5
        ).forEach { pos ->
            dockViews[pos]?.getPortalOriginView()?.let { HilmTransitionAnimator.cancelRunning(it) }
        }
        if (::leftSideDrawer.isInitialized) HilmTransitionAnimator.cancelRunning(leftSideDrawer)
        if (::rightSideDrawer.isInitialized) HilmTransitionAnimator.cancelRunning(rightSideDrawer)
        if (::coreUpdatePopover.isInitialized) HilmTransitionAnimator.cancelRunning(coreUpdatePopover)
        if (::coreDashboardPanel.isInitialized) HilmTransitionAnimator.cancelRunning(coreDashboardPanel)
        if (::editModeBar.isInitialized) HilmTransitionAnimator.cancelRunning(editModeBar)
        super.onStop()
    }

    override fun onDestroy() {
        clearPendingHomePowerUpPreDraw()
        stopDashboardPolling()
        pauseOptionalHudWidgets()
        hudButtonPulseAnimator?.cancel()
        hudButtonPulseAnimator = null
        notificationListener?.let { HilmNotificationHub.removeListener(it) }
        notificationListener = null
        stealthObserver?.let { app.stealthPowerManager.removeListener(it) }
        stealthObserver = null
        coreSkinObserver?.let { app.coreSkinManager.removeSkinAppearanceListener(it) }
        coreSkinObserver = null
        unregisterTorchStateCallback()
        teardownVoiceCommands()
        reloadSeq.incrementAndGet()
        bgExecutor.shutdownNow()
        updateManager.shutdown()
        packageReceiver?.let { unregisterReceiver(it) }
        installUiReceiver?.let { unregisterReceiver(it) }
        batteryReceiver?.let { unregisterReceiver(it) }
        curatedWallpaperSeq.incrementAndGet()
        if (::imgThemeWallpaper.isInitialized) {
            imgThemeWallpaper.setImageDrawable(null)
        }
        loadedWallpaperBitmap?.let { bmp ->
            if (!bmp.isRecycled) bmp.recycle()
        }
        loadedWallpaperBitmap = null
        loadedWallpaperKey = null
        if (::imgCuratedWallpaper.isInitialized) {
            imgCuratedWallpaper.setImageDrawable(null)
        }
        loadedCuratedWallpaperBitmap?.let { bmp ->
            if (!bmp.isRecycled) bmp.recycle()
        }
        loadedCuratedWallpaperBitmap = null
        loadedCuratedWallpaperId = null
        if (activeForegroundRef?.get() === this) {
            activeForegroundRef = null
        }
        super.onDestroy()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                gestureStartX = ev.rawX
                gestureStartY = ev.rawY
                gestureTriggered = false
            }
            MotionEvent.ACTION_MOVE -> {
                if (!isEditMode && !gestureTriggered && ev.pointerCount == 1 &&
                    coreUpdatePopover.visibility != View.VISIBLE &&
                    coreDashboardPanel.visibility != View.VISIBLE
                ) {
                    val dx = ev.rawX - gestureStartX
                    val dy = ev.rawY - gestureStartY
                    val absDx = abs(dx)
                    val absDy = abs(dy)
                    val density = resources.displayMetrics.density
                    val rootW = max(homeRoot.width, resources.displayMetrics.widthPixels).toFloat()
                    val rootH = max(homeRoot.height, resources.displayMetrics.heightPixels).toFloat()
                    val edgeZone = 56f * density
                    val horizThresh = max(touchSlopPx * 2.4f, 42f * density)
                    val vertThresh = max(touchSlopPx * 3.0f, 68f * density)

                    val fired = when {
                        gestureStartX <= edgeZone && dx > horizThresh && absDx > absDy * 1.3f && !isLeftDrawerOpen -> {
                            setSideDrawerOpen(isLeft = true, open = true)
                            true
                        }
                        isLeftDrawerOpen && gestureStartX <= 160f * density && dx < -horizThresh && absDx > absDy * 1.3f -> {
                            setSideDrawerOpen(isLeft = true, open = false)
                            true
                        }
                        gestureStartX >= rootW - edgeZone && dx < -horizThresh && absDx > absDy * 1.3f && !isRightDrawerOpen -> {
                            setSideDrawerOpen(isLeft = false, open = true)
                            true
                        }
                        isRightDrawerOpen && gestureStartX >= rootW - 160f * density && dx > horizThresh && absDx > absDy * 1.3f -> {
                            setSideDrawerOpen(isLeft = false, open = false)
                            true
                        }
                        dy < -vertThresh && absDy > absDx * 1.45f && gestureStartY < rootH * 0.90f -> {
                            val action = app.shortcutStorage.getGestureAction(ShortcutStorage.GESTURE_SWIPE_UP)
                            if (action != ShortcutStorage.ACTION_NONE) {
                                executeGestureAction(action)
                                true
                            } else {
                                false
                            }
                        }
                        dy > vertThresh && absDy > absDx * 1.45f && gestureStartY > 36f * density -> {
                            val action = app.shortcutStorage.getGestureAction(ShortcutStorage.GESTURE_SWIPE_DOWN)
                            if (action != ShortcutStorage.ACTION_NONE) {
                                executeGestureAction(action)
                                true
                            } else {
                                false
                            }
                        }
                        else -> false
                    }

                    if (fired) {
                        gestureTriggered = true
                        val cancel = MotionEvent.obtain(ev).apply {
                            action = MotionEvent.ACTION_CANCEL
                        }
                        super.dispatchTouchEvent(cancel)
                        cancel.recycle()
                        return true
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (gestureTriggered) {
                    gestureTriggered = false
                    return true
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun bindViews() {
        imgThemeWallpaper = findViewById(R.id.imgThemeWallpaper)
        imgCuratedWallpaper = findViewById(R.id.imgCuratedWallpaper)
        irisHologramAmbient = findViewById(R.id.irisHologramAmbient)
        scrimLunaTop = findViewById(R.id.scrimLunaTop)
        scrimLunaBottom = findViewById(R.id.scrimLunaBottom)
        txtHomeStealthBadge = findViewById(R.id.txtHomeStealthBadge)
        btnLunaOrbitalCore = findViewById(R.id.btnLunaOrbitalCore)

        scrimLunaTop.background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.parseColor("#9905070B"), Color.parseColor("#3305070B"), Color.TRANSPARENT)
        )
        scrimLunaBottom.background = GradientDrawable(
            GradientDrawable.Orientation.BOTTOM_TOP,
            intArrayOf(Color.parseColor("#EB05070B"), Color.parseColor("#990A1424"), Color.TRANSPARENT)
        )
        val density = resources.displayMetrics.density
        val orbitalDrawable = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.parseColor("#990A1424"))
            setStroke((1.2f * density).toInt().coerceAtLeast(1), Color.parseColor("#8800E5FF"))
        }
        lunaOrbitalDrawable = orbitalDrawable
        btnLunaOrbitalCore.background = orbitalDrawable

        hudFrameView = findViewById(R.id.hudFrameView)
        iriunayaHudOverlay = findViewById(R.id.iriunayaHudOverlay)
        btnVoiceCommand = findViewById(R.id.btnVoiceCommand)
        txtVoiceStatusPill = findViewById(R.id.txtVoiceStatusPill)
        hilmCoreView = findViewById(R.id.hilmCoreView)
        hilmCoreView.onRenderBoundsChanged = { rect ->
            syncIriunayaHudCoreBounds(rect)
        }
        hilmCoreView.onVoiceAmplitudeChanged = { amp ->
            if (::iriunayaHudOverlay.isInitialized) {
                iriunayaHudOverlay.setVoiceAmplitude(amp)
            }
        }
        iriunayaHudOverlay.onEntitySelected = { targetSkinId ->
            switchEntitySkinFromHud(targetSkinId)
        }
        iriunayaHudOverlay.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            syncIriunayaHudCoreBounds()
        }
        hilmCoreView.onSingularityDistortionChanged = { active, threatLevel, shockwave, horizonWinX, horizonWinY ->
            applySingularityIconGravitationalPull(
                active = active,
                threatLevel = threatLevel,
                shockwave = shockwave,
                horizonWinX = horizonWinX,
                horizonWinY = horizonWinY
            )
        }
        val syncIrisPalmCore = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            if (activeCustomWallpaperConfig != null) {
                applyCustomWallpaperMatrix()
            }
            val entityHudVisible = ::iriunayaHudOverlay.isInitialized &&
                iriunayaHudOverlay.visibility == View.VISIBLE
            if (!entityHudVisible &&
                ::app.isInitialized &&
                app.shortcutStorage.isMainCoreVisible() &&
                app.shortcutStorage.getActiveWallpaperId() == null &&
                !app.shortcutStorage.isUseSystemWallpaper()
            ) {
                when (app.shortcutStorage.getLauncherTheme()) {
                    ShortcutStorage.THEME_IRIS -> positionHilmCoreOverIrisPalm()
                    ShortcutStorage.THEME_FLORA_ETEREA -> positionHilmCoreOverFloraRing()
                    ShortcutStorage.THEME_KINTSUGI_LUNAR -> positionHilmCoreOverKintsugiMoon()
                    ShortcutStorage.THEME_RELOJOARIA_ASTRAL -> positionHilmCoreOverAstrolabe()
                }
            }
            syncIriunayaHudCoreBounds()
        }
        imgThemeWallpaper.addOnLayoutChangeListener(syncIrisPalmCore)
        hilmCoreView.addOnLayoutChangeListener(syncIrisPalmCore)
        homeOuterRoot.addOnLayoutChangeListener { _, _, top, _, bottom, _, _, oldTop, oldBottom ->
            if ((bottom - top) != (oldBottom - oldTop) && ::app.isInitialized) {
                val activeTheme = app.shortcutStorage.getLauncherTheme()
                if (activeTheme == ShortcutStorage.THEME_HAGALEL ||
                    activeTheme == ShortcutStorage.THEME_AURA_QUARTZ ||
                    activeTheme == ShortcutStorage.THEME_FLORA_ETEREA ||
                    activeTheme == ShortcutStorage.THEME_KINTSUGI_LUNAR ||
                    activeTheme == ShortcutStorage.THEME_RELOJOARIA_ASTRAL
                ) {
                    updateThemeScrimHeights(
                        isHagalel = activeTheme == ShortcutStorage.THEME_HAGALEL,
                        isAuraQuartz = activeTheme == ShortcutStorage.THEME_AURA_QUARTZ,
                        isFloraEterea = activeTheme == ShortcutStorage.THEME_FLORA_ETEREA,
                        isKintsugiLunar = activeTheme == ShortcutStorage.THEME_KINTSUGI_LUNAR,
                        isRelojoariaAstral = activeTheme == ShortcutStorage.THEME_RELOJOARIA_ASTRAL
                    )
                }
            }
        }
        editModeBar = findViewById(R.id.editModeBar)
        btnFinishEdit = findViewById(R.id.btnFinishEdit)

        btnTopDrawerHandle = findViewById(R.id.btnTopDrawerHandle)
        btnLeftDrawerHandle = findViewById(R.id.btnLeftDrawerHandle)
        btnRightDrawerHandle = findViewById(R.id.btnRightDrawerHandle)
        topSideDrawer = findViewById(R.id.topSideDrawer)
        leftSideDrawer = findViewById(R.id.leftSideDrawer)
        rightSideDrawer = findViewById(R.id.rightSideDrawer)
        hudTopWidgetsRow = findViewById(R.id.hudTopWidgetsRow)
        hudClockWidget = findViewById(R.id.hudClockWidget)
        hudBatteryWidget = findViewById(R.id.hudBatteryWidget)
        hudMediaWidget = findViewById(R.id.hudMediaWidget)

        coreUpdatePopover = findViewById(R.id.coreUpdatePopover)
        btnCloseUpdatePopover = findViewById(R.id.btnCloseUpdatePopover)
        tvUpdateMessage = findViewById(R.id.tvUpdateMessage)
        progressUpdateDownload = findViewById(R.id.progressUpdateDownload)
        btnUpdateAction = findViewById(R.id.btnUpdateAction)
        coreDashboardPanel = findViewById(R.id.coreDashboardPanel)
        txtDashboardTitle = findViewById(R.id.txtDashboardTitle)
        txtDashboardLiveBadge = findViewById(R.id.txtDashboardLiveBadge)
        btnCloseDashboard = findViewById(R.id.btnCloseDashboard)
        txtDashRamValue = findViewById(R.id.txtDashRamValue)
        progressDashRam = findViewById(R.id.progressDashRam)
        txtDashStorageValue = findViewById(R.id.txtDashStorageValue)
        progressDashStorage = findViewById(R.id.progressDashStorage)
        txtDashCpuClockValue = findViewById(R.id.txtDashCpuClockValue)
        txtDashThermalValue = findViewById(R.id.txtDashThermalValue)
        progressDashCpuClock = findViewById(R.id.progressDashCpuClock)
        txtDashBatteryValue = findViewById(R.id.txtDashBatteryValue)
        txtDashBatteryDetail = findViewById(R.id.txtDashBatteryDetail)
        txtDashNetworkValue = findViewById(R.id.txtDashNetworkValue)
        txtDashTrafficValue = findViewById(R.id.txtDashTrafficValue)
        txtDashSystemValue = findViewById(R.id.txtDashSystemValue)
        txtDashDeviceModel = findViewById(R.id.txtDashDeviceModel)
        hilmPortalOverlay = findViewById(R.id.hilmPortalOverlay)

        dockViews[SlotPosition.DOCK_1] = findViewById<HudDockSlotView>(R.id.dock1).apply {
            floatingDockMode = true
            pulsePhaseOffsetFraction = 0.20f
        }
        dockViews[SlotPosition.DOCK_2] = findViewById<HudDockSlotView>(R.id.dock2).apply {
            floatingDockMode = true
            pulsePhaseOffsetFraction = 0.10f
        }
        dockCenterDrawer = findViewById<HilmPortalDrawerButton>(R.id.dockCenterDrawer).apply {
            pulsePhaseOffsetFraction = 0f
        }
        dockViews[SlotPosition.DOCK_4] = findViewById<HudDockSlotView>(R.id.dock4).apply {
            floatingDockMode = true
            pulsePhaseOffsetFraction = 0.10f
        }
        dockViews[SlotPosition.DOCK_5] = findViewById<HudDockSlotView>(R.id.dock5).apply {
            floatingDockMode = true
            pulsePhaseOffsetFraction = 0.20f
        }

        val topWingSlots = listOf(
            SlotPosition.TOP_1 to R.id.topSlot1,
            SlotPosition.TOP_2 to R.id.topSlot2,
            SlotPosition.TOP_3 to R.id.topSlot3,
            SlotPosition.TOP_4 to R.id.topSlot4,
            SlotPosition.TOP_5 to R.id.topSlot5
        )
        topWingSlots.forEachIndexed { idx, (pos, viewId) ->
            val slotView = findViewById<HudDockSlotView>(viewId)
            slotView.transparentHudMode = false
            slotView.floatingDockMode = true
            slotView.drawerSlotCleanMode = true
            slotView.pulsePhaseOffsetFraction = idx * 0.14f
            dockViews[pos] = slotView
        }

        val leftWingSlots = listOf(
            SlotPosition.LEFT_1 to R.id.leftSlot1,
            SlotPosition.LEFT_2 to R.id.leftSlot2,
            SlotPosition.LEFT_3 to R.id.leftSlot3,
            SlotPosition.LEFT_4 to R.id.leftSlot4,
            SlotPosition.LEFT_5 to R.id.leftSlot5
        )
        leftWingSlots.forEach { (pos, viewId) ->
            val slotView = findViewById<HudDockSlotView>(viewId)
            slotView.transparentHudMode = false
            slotView.floatingDockMode = true
            slotView.drawerSlotCleanMode = true
            slotView.pulsePhaseOffsetFraction = 0.16f
            dockViews[pos] = slotView
        }

        val rightWingSlots = listOf(
            SlotPosition.RIGHT_1 to R.id.rightSlot1,
            SlotPosition.RIGHT_2 to R.id.rightSlot2,
            SlotPosition.RIGHT_3 to R.id.rightSlot3,
            SlotPosition.RIGHT_4 to R.id.rightSlot4,
            SlotPosition.RIGHT_5 to R.id.rightSlot5
        )
        rightWingSlots.forEach { (pos, viewId) ->
            val slotView = findViewById<HudDockSlotView>(viewId)
            slotView.transparentHudMode = false
            slotView.floatingDockMode = true
            slotView.drawerSlotCleanMode = true
            slotView.pulsePhaseOffsetFraction = 0.16f
            dockViews[pos] = slotView
        }

        dockCenterDrawer.contentDescription = getString(R.string.center_drawer_open_desc)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupListeners() {
        emptySpaceGestureDetector = GestureDetector(
            this,
            object : GestureDetector.SimpleOnGestureListener() {
                override fun onDown(e: MotionEvent): Boolean = true
                override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                    if (coreDashboardPanel.visibility == View.VISIBLE) {
                        hideCoreDashboard()
                        return true
                    }
                    return false
                }
                override fun onDoubleTap(e: MotionEvent): Boolean {
                    if (!isEditMode &&
                        coreUpdatePopover.visibility != View.VISIBLE &&
                        coreDashboardPanel.visibility != View.VISIBLE
                    ) {
                        val action = app.shortcutStorage.getGestureAction(ShortcutStorage.GESTURE_DOUBLE_TAP)
                        if (action != ShortcutStorage.ACTION_NONE) {
                            hideUpdatePopover()
                            executeGestureAction(action)
                            return true
                        }
                    }
                    return false
                }
            }
        )
        hudFrameView.isClickable = true
        hudFrameView.setOnTouchListener { _, event ->
            emptySpaceGestureDetector.onTouchEvent(event)
            true
        }

        btnTopDrawerHandle.setOnClickListener {
            hideUpdatePopover()
            hideCoreDashboard()
            setTopDrawerOpen(open = !isTopDrawerOpen)
        }

        btnLeftDrawerHandle.setOnClickListener {
            hideUpdatePopover()
            hideCoreDashboard()
            setSideDrawerOpen(isLeft = true, open = !isLeftDrawerOpen)
        }

        btnRightDrawerHandle.setOnClickListener {
            hideUpdatePopover()
            hideCoreDashboard()
            setSideDrawerOpen(isLeft = false, open = !isRightDrawerOpen)
        }

        dockCenterDrawer.setOnClickListener {
            hideUpdatePopover()
            hideCoreDashboard()
            openAppDrawer(targetSlot = null, focusCommandBar = false)
        }

        dockCenterDrawer.setOnLongClickListener {
            hideCoreDashboard()
            openSettingsScreen()
            true
        }

        btnFinishEdit.setOnClickListener {
            toggleEditMode(false)
        }

        attachCoreTouchDetector(hilmCoreView)
        attachCoreTouchDetector(btnLunaOrbitalCore)

        btnCloseUpdatePopover.setOnClickListener {
            hideUpdatePopover()
        }

        btnUpdateAction.setOnClickListener {
            handleUpdateActionTap()
        }

        btnCloseDashboard.setOnClickListener {
            hideCoreDashboard()
        }

        hudClockWidget.setOnClickListener {
            openClockAlarmScreen()
        }

        hudBatteryWidget.setOnClickListener {
            launchSystemSettings(Intent.ACTION_POWER_USAGE_SUMMARY)
        }

        hudMediaWidget.onPrevious = {
            activeMediaController?.transportControls?.skipToPrevious()
        }

        hudMediaWidget.onPlayPause = {
            val controller = activeMediaController
            val state = controller?.playbackState?.state
            if (state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_BUFFERING) {
                controller.transportControls.pause()
            } else {
                controller?.transportControls?.play()
            }
        }

        hudMediaWidget.onNext = {
            activeMediaController?.transportControls?.skipToNext()
        }

        hudMediaWidget.onOpenPlayer = {
            openActiveMediaApp()
        }

        val allSlotViews: Map<SlotPosition, View> = dockViews
        allSlotViews.forEach { (position, view) ->
            view.setOnClickListener { handleSlotTap(position) }
            view.setOnLongClickListener {
                if (isEditMode) {
                    val clip = ClipData.newPlainText("slot", position.id)
                    view.startDragAndDrop(clip, View.DragShadowBuilder(view), position, 0)
                } else {
                    showSlotOptionsDialog(position)
                }
                true
            }
            view.setOnDragListener { _, event -> handleSlotDrag(position, event) }
        }
    }

    private fun applyStealthPowerState(state: StealthPowerState) {
        val density = resources.displayMetrics.density
        if (::txtHomeStealthBadge.isInitialized) {
            if (state.isStealthActive) {
                txtHomeStealthBadge.text = getString(R.string.stealth_eco_badge_format, state.batteryPercent)
                txtHomeStealthBadge.setTextColor(StealthVisualPalette.COLOR_STEALTH_CYAN)
                txtHomeStealthBadge.background = GradientDrawable().apply {
                    setColor(StealthVisualPalette.COLOR_OLED_BLACK)
                    cornerRadius = 6f * density
                    setStroke(density.toInt().coerceAtLeast(1), StealthVisualPalette.COLOR_STEALTH_CYAN_DIM)
                }
                txtHomeStealthBadge.visibility = View.VISIBLE
            } else {
                txtHomeStealthBadge.visibility = View.GONE
            }
        }
        isStealthLowPowerMode = state.isStealthActive
        if (::iriunayaHudOverlay.isInitialized) {
            iriunayaHudOverlay.stealthLowPowerMode = state.isStealthActive
        }
        if (state.isStealthActive) {
            resetSingularityIconAttraction()
        }
    }

    private fun applyLauncherTheme() {
        val activeTheme = app.shortcutStorage.getLauncherTheme()
        val isLuna = activeTheme == ShortcutStorage.THEME_LUNA
        val isMaya = activeTheme == ShortcutStorage.THEME_MAYA
        val isIris = activeTheme == ShortcutStorage.THEME_IRIS
        val isHagalel = activeTheme == ShortcutStorage.THEME_HAGALEL
        val isAuraQuartz = activeTheme == ShortcutStorage.THEME_AURA_QUARTZ
        val isFloraEterea = activeTheme == ShortcutStorage.THEME_FLORA_ETEREA
        val isKintsugiLunar = activeTheme == ShortcutStorage.THEME_KINTSUGI_LUNAR
        val isRelojoariaAstral = activeTheme == ShortcutStorage.THEME_RELOJOARIA_ASTRAL
        val showMainCore = app.shortcutStorage.isMainCoreVisible()
        val showCentralCore = !isLuna && !isHagalel && showMainCore
        val usesCornerOrbitalButton = isLuna || isHagalel || !showMainCore
        val usesBottomAnchoredPopovers = !showCentralCore || isIris || isFloraEterea

        val curatedSpec = WallpaperCatalog.findById(app.shortcutStorage.getActiveWallpaperId())
        val useSystemWallpaper = curatedSpec == null && app.shortcutStorage.isUseSystemWallpaper()

        irisHologramAmbient.stealthLowPowerMode = false
        if (curatedSpec != null) {
            homeOuterRoot.setBackgroundColor(Color.TRANSPARENT)
            activeCustomWallpaperConfig = null
            loadedWallpaperKey = null
            loadedWallpaperBitmap?.let { bmp -> if (!bmp.isRecycled) bmp.recycle() }
            loadedWallpaperBitmap = null
            imgThemeWallpaper.setImageDrawable(null)
            imgThemeWallpaper.visibility = View.GONE
            irisHologramAmbient.visibility = View.GONE

            imgCuratedWallpaper.visibility = View.VISIBLE
            if (loadedCuratedWallpaperId == curatedSpec.id &&
                loadedCuratedWallpaperBitmap != null &&
                loadedCuratedWallpaperBitmap?.isRecycled == false
            ) {
                imgCuratedWallpaper.setImageBitmap(loadedCuratedWallpaperBitmap)
            } else {
                val seq = curatedWallpaperSeq.incrementAndGet()
                val dm = resources.displayMetrics
                val reqW = dm.widthPixels.coerceIn(720, 1440)
                val reqH = dm.heightPixels.coerceIn(1280, 2560)
                val targetId = curatedSpec.id
                val targetRes = curatedSpec.drawableResId
                bgExecutor.execute {
                    val decoded = WallpaperCatalog.decodeSampledBitmap(
                        resources = resources,
                        resId = targetRes,
                        reqWidth = reqW,
                        reqHeight = reqH,
                        preferRgb565 = false
                    )
                    runOnUiThread {
                        if (isFinishing || isDestroyed ||
                            seq != curatedWallpaperSeq.get() ||
                            app.shortcutStorage.getActiveWallpaperId() != targetId
                        ) {
                            if (decoded != null && !decoded.isRecycled) decoded.recycle()
                            return@runOnUiThread
                        }
                        val oldCurated = loadedCuratedWallpaperBitmap
                        loadedCuratedWallpaperBitmap = decoded
                        loadedCuratedWallpaperId = targetId
                        if (decoded != null) {
                            imgCuratedWallpaper.setImageBitmap(decoded)
                        } else {
                            imgCuratedWallpaper.setImageResource(targetRes)
                        }
                        if (oldCurated != null && oldCurated !== decoded && !oldCurated.isRecycled) {
                            oldCurated.recycle()
                        }
                    }
                }
            }

            updateThemeScrimHeights(isHagalel = false)
            scrimLunaTop.background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.parseColor("#6605070B"), Color.parseColor("#2205070B"), Color.TRANSPARENT)
            )
            scrimLunaBottom.background = GradientDrawable(
                GradientDrawable.Orientation.BOTTOM_TOP,
                intArrayOf(Color.parseColor("#A605070B"), Color.parseColor("#5205070B"), Color.TRANSPARENT)
            )
            scrimLunaTop.visibility = View.VISIBLE
            scrimLunaBottom.visibility = View.VISIBLE
        } else if (useSystemWallpaper) {
            curatedWallpaperSeq.incrementAndGet()
            imgCuratedWallpaper.setImageDrawable(null)
            imgCuratedWallpaper.visibility = View.GONE
            loadedCuratedWallpaperBitmap?.let { bmp -> if (!bmp.isRecycled) bmp.recycle() }
            loadedCuratedWallpaperBitmap = null
            loadedCuratedWallpaperId = null

            homeOuterRoot.setBackgroundColor(Color.TRANSPARENT)
            activeCustomWallpaperConfig = null
            loadedWallpaperKey = null
            loadedWallpaperBitmap?.let { bmp -> if (!bmp.isRecycled) bmp.recycle() }
            loadedWallpaperBitmap = null
            imgThemeWallpaper.setImageDrawable(null)
            imgThemeWallpaper.visibility = View.GONE
            irisHologramAmbient.visibility = View.GONE
            scrimLunaTop.visibility = View.GONE
            scrimLunaBottom.visibility = View.GONE
        } else {
            curatedWallpaperSeq.incrementAndGet()
            imgCuratedWallpaper.setImageDrawable(null)
            imgCuratedWallpaper.visibility = View.GONE
            loadedCuratedWallpaperBitmap?.let { bmp -> if (!bmp.isRecycled) bmp.recycle() }
            loadedCuratedWallpaperBitmap = null
            loadedCuratedWallpaperId = null

            homeOuterRoot.setBackgroundColor(
                when {
                    isLuna -> Color.parseColor("#05070B")
                    isMaya -> Color.parseColor("#0B0E14")
                    isIris -> Color.parseColor("#040814")
                    isHagalel -> Color.parseColor("#0D0E12")
                    isAuraQuartz -> Color.parseColor("#160D18")
                    isFloraEterea -> Color.parseColor("#071410")
                    isKintsugiLunar -> Color.parseColor("#111114")
                    isRelojoariaAstral -> Color.parseColor("#0B132B")
                    else -> Color.parseColor("#080A10")
                }
            )
            val wallpaperBackdropColor = when {
                isHagalel -> Color.parseColor("#0D0E12")
                isAuraQuartz -> Color.parseColor("#160D18")
                isFloraEterea -> Color.parseColor("#071410")
                isKintsugiLunar -> Color.parseColor("#111114")
                isRelojoariaAstral -> Color.parseColor("#0B132B")
                else -> Color.parseColor("#080A10")
            }
            val useCenteredProportionWallpaper =
                isHagalel || isAuraQuartz || isFloraEterea || isKintsugiLunar || isRelojoariaAstral
            val customWp = app.shortcutStorage.getThemeWallpaperConfig(activeTheme)
            activeCustomWallpaperConfig = customWp
            if (customWp != null) {
                val file = File(customWp.filePath)
                val cacheKey = "${customWp.themeId}|${customWp.filePath}|${file.lastModified()}|${file.length()}"
                if (loadedWallpaperKey != cacheKey || loadedWallpaperBitmap == null || loadedWallpaperBitmap?.isRecycled == true) {
                    val oldBmp = loadedWallpaperBitmap
                    val decoded = ThemeWallpaperManager.decodeWallpaperBitmap(customWp.filePath, 2560)
                    if (decoded != null) {
                        loadedWallpaperBitmap = decoded
                        loadedWallpaperKey = cacheKey
                        imgThemeWallpaper.setBackgroundColor(wallpaperBackdropColor)
                        imgThemeWallpaper.scaleType = ImageView.ScaleType.MATRIX
                        imgThemeWallpaper.setImageBitmap(decoded)
                        if (oldBmp != null && oldBmp !== decoded && !oldBmp.isRecycled) {
                            oldBmp.recycle()
                        }
                        applyCustomWallpaperMatrix()
                    } else {
                        activeCustomWallpaperConfig = null
                        loadedWallpaperKey = null
                        loadedWallpaperBitmap = null
                        imgThemeWallpaper.setBackgroundColor(wallpaperBackdropColor)
                        imgThemeWallpaper.scaleType = if (useCenteredProportionWallpaper) {
                            ImageView.ScaleType.FIT_CENTER
                        } else {
                            ImageView.ScaleType.CENTER_CROP
                        }
                        imgThemeWallpaper.imageMatrix = Matrix()
                        imgThemeWallpaper.setImageResource(defaultWallpaperResForTheme(activeTheme))
                        if (oldBmp != null && !oldBmp.isRecycled) {
                            oldBmp.recycle()
                        }
                    }
                } else {
                    imgThemeWallpaper.setBackgroundColor(wallpaperBackdropColor)
                    imgThemeWallpaper.scaleType = ImageView.ScaleType.MATRIX
                    imgThemeWallpaper.setImageBitmap(loadedWallpaperBitmap)
                    applyCustomWallpaperMatrix()
                }
            } else {
                val oldBmp = loadedWallpaperBitmap
                loadedWallpaperKey = null
                loadedWallpaperBitmap = null
                imgThemeWallpaper.setBackgroundColor(wallpaperBackdropColor)
                imgThemeWallpaper.scaleType = if (useCenteredProportionWallpaper) {
                    ImageView.ScaleType.FIT_CENTER
                } else {
                    ImageView.ScaleType.CENTER_CROP
                }
                imgThemeWallpaper.imageMatrix = Matrix()
                imgThemeWallpaper.setImageResource(defaultWallpaperResForTheme(activeTheme))
                if (oldBmp != null && !oldBmp.isRecycled) {
                    oldBmp.recycle()
                }
            }
            imgThemeWallpaper.visibility = View.VISIBLE
            irisHologramAmbient.visibility = if (isIris) View.VISIBLE else View.GONE
            updateThemeScrimHeights(
                isHagalel = isHagalel,
                isAuraQuartz = isAuraQuartz,
                isFloraEterea = isFloraEterea,
                isKintsugiLunar = isKintsugiLunar,
                isRelojoariaAstral = isRelojoariaAstral
            )
            scrimLunaTop.background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                when {
                    isHagalel -> intArrayOf(
                        Color.parseColor("#E00D0E12"),
                        Color.parseColor("#6E0D0E12"),
                        Color.TRANSPARENT
                    )
                    isAuraQuartz -> intArrayOf(
                        Color.parseColor("#D9160D18"),
                        Color.parseColor("#5C160D18"),
                        Color.TRANSPARENT
                    )
                    isFloraEterea -> intArrayOf(
                        Color.parseColor("#D6071410"),
                        Color.parseColor("#59071410"),
                        Color.TRANSPARENT
                    )
                    isKintsugiLunar -> intArrayOf(
                        Color.parseColor("#DB111114"),
                        Color.parseColor("#59111114"),
                        Color.TRANSPARENT
                    )
                    isRelojoariaAstral -> intArrayOf(
                        Color.parseColor("#DB0B132B"),
                        Color.parseColor("#590B132B"),
                        Color.TRANSPARENT
                    )
                    isIris -> intArrayOf(
                        Color.parseColor("#A8040814"),
                        Color.parseColor("#3D071022"),
                        Color.TRANSPARENT
                    )
                    else -> intArrayOf(
                        Color.parseColor("#9905070B"),
                        Color.parseColor("#3305070B"),
                        Color.TRANSPARENT
                    )
                }
            )
            scrimLunaBottom.background = GradientDrawable(
                GradientDrawable.Orientation.BOTTOM_TOP,
                when {
                    isHagalel -> intArrayOf(
                        Color.parseColor("#ED0D0E12"),
                        Color.parseColor("#8A0D0E12"),
                        Color.TRANSPARENT
                    )
                    isAuraQuartz -> intArrayOf(
                        Color.parseColor("#ED160D18"),
                        Color.parseColor("#8C160D18"),
                        Color.TRANSPARENT
                    )
                    isFloraEterea -> intArrayOf(
                        Color.parseColor("#ED071410"),
                        Color.parseColor("#8C071410"),
                        Color.TRANSPARENT
                    )
                    isKintsugiLunar -> intArrayOf(
                        Color.parseColor("#EE111114"),
                        Color.parseColor("#8A111114"),
                        Color.TRANSPARENT
                    )
                    isRelojoariaAstral -> intArrayOf(
                        Color.parseColor("#EE0B132B"),
                        Color.parseColor("#8A0B132B"),
                        Color.TRANSPARENT
                    )
                    isIris -> intArrayOf(
                        Color.parseColor("#EC040814"),
                        Color.parseColor("#9E071022"),
                        Color.TRANSPARENT
                    )
                    else -> intArrayOf(
                        Color.parseColor("#EB05070B"),
                        Color.parseColor("#990A1424"),
                        Color.TRANSPARENT
                    )
                }
            )
            scrimLunaTop.visibility = View.VISIBLE
            scrimLunaBottom.visibility = View.VISIBLE
        }
        btnLunaOrbitalCore.visibility = if (usesCornerOrbitalButton) View.VISIBLE else View.GONE

        val customAccentEnabled = app.shortcutStorage.isHudCustomAccentEnabled()
        val primaryAccentColor = app.shortcutStorage.parseColorSafe(
            app.shortcutStorage.getHudPrimaryAccentHex(),
            Color.parseColor(ShortcutStorage.DEFAULT_PRIMARY_ACCENT_HEX)
        )
        val secondaryAccentColor = app.shortcutStorage.parseColorSafe(
            app.shortcutStorage.getHudSecondaryAccentHex(),
            Color.parseColor(ShortcutStorage.DEFAULT_SECONDARY_ACCENT_HEX)
        )
        val glowIntensity = app.shortcutStorage.getHudGlowIntensity()

        // Keep hilmCoreView INVISIBLE in Luna/Hagalel modes or when the user hides the main core
        hilmCoreView.visibility = if (showCentralCore) View.VISIBLE else View.INVISIBLE
        hilmCoreView.isClickable = showCentralCore
        hilmCoreView.isFocusable = showCentralCore
        hilmCoreView.mayaThemeMode = isMaya
        hilmCoreView.auraQuartzThemeMode = isAuraQuartz
        hilmCoreView.floraEtereaThemeMode = isFloraEterea
        hilmCoreView.kintsugiLunarThemeMode = isKintsugiLunar
        hilmCoreView.relojoariaAstralThemeMode = isRelojoariaAstral
        hilmCoreView.customAccentEnabled = customAccentEnabled
        hilmCoreView.customPrimaryColor = primaryAccentColor
        hilmCoreView.customSecondaryColor = secondaryAccentColor
        hilmCoreView.glowIntensityPercent = glowIntensity
        hilmCoreView.stealthLowPowerMode = false
        val resolvedCoreSkin = if (showCentralCore) {
            app.coreSkinManager.resolveActiveCoreSkinSpec(
                launcherTheme = activeTheme,
                primaryAccentColor = primaryAccentColor,
                secondaryAccentColor = secondaryAccentColor,
                glowIntensityPercent = glowIntensity,
                customAccentEnabled = customAccentEnabled
            )
        } else {
            null
        }
        val activeSizeMode = if (showCentralCore) {
            app.coreSkinManager.getActiveSizeMode(resolvedCoreSkin)
        } else {
            CoreSizeMode.COMPACT
        }
        hilmCoreView.applyCoreSkin(resolvedCoreSkin, activeSizeMode)
        val entityHudEnabled = app.shortcutStorage.isIriunayaEntityHudEnabled()
        val entityHudSpec = if (showCentralCore && resolvedCoreSkin?.hasIriunayaEntityHud == true && entityHudEnabled) {
            resolvedCoreSkin
        } else {
            null
        }
        if (entityHudSpec != null) {
            homeOuterRoot.setBackgroundColor(Color.parseColor("#02050B"))
            imgThemeWallpaper.visibility = View.GONE
            imgCuratedWallpaper.visibility = View.GONE
            irisHologramAmbient.visibility = View.GONE
            scrimLunaTop.visibility = View.GONE
            scrimLunaBottom.visibility = View.GONE
        }
        if (::iriunayaHudOverlay.isInitialized) {
            iriunayaHudOverlay.stealthLowPowerMode = false
            iriunayaHudOverlay.setAvailableEntitySkins(
                setOf(
                    IriunayaHudOverlayView.SKIN_ID_HAGALEL,
                    IriunayaHudOverlayView.SKIN_ID_LUNA,
                    IriunayaHudOverlayView.SKIN_ID_IRIS,
                    IriunayaHudOverlayView.SKIN_ID_MAYA
                )
            )
            iriunayaHudOverlay.updateActiveSkin(entityHudSpec, entityHudEnabled)
            iriunayaHudOverlay.setVoiceAmplitude(hilmCoreView.getVoiceAmplitude())
            hilmCoreView.post { syncIriunayaHudCoreBounds() }
        }
        val isSingularityActive = showCentralCore &&
            resolvedCoreSkin?.resolveRendererId() == CoreRendererIds.SINGULARIDADE_ABISSAL_ENTITY
        if (!isSingularityActive) {
            resetSingularityIconAttraction()
        }

        val usingThemeBackdrop = curatedSpec == null && !useSystemWallpaper && entityHudSpec == null
        if (showCentralCore && usingThemeBackdrop && isIris) {
            positionHilmCoreOverIrisPalm()
            hilmCoreView.post {
                if (app.shortcutStorage.getLauncherTheme() == ShortcutStorage.THEME_IRIS &&
                    app.shortcutStorage.isMainCoreVisible() &&
                    app.shortcutStorage.getActiveWallpaperId() == null &&
                    !app.shortcutStorage.isUseSystemWallpaper() &&
                    (!::iriunayaHudOverlay.isInitialized || iriunayaHudOverlay.visibility != View.VISIBLE)
                ) {
                    positionHilmCoreOverIrisPalm()
                }
            }
        } else if (showCentralCore && usingThemeBackdrop && isFloraEterea) {
            positionHilmCoreOverFloraRing()
            hilmCoreView.post {
                if (app.shortcutStorage.getLauncherTheme() == ShortcutStorage.THEME_FLORA_ETEREA &&
                    app.shortcutStorage.isMainCoreVisible() &&
                    app.shortcutStorage.getActiveWallpaperId() == null &&
                    !app.shortcutStorage.isUseSystemWallpaper() &&
                    (!::iriunayaHudOverlay.isInitialized || iriunayaHudOverlay.visibility != View.VISIBLE)
                ) {
                    positionHilmCoreOverFloraRing()
                }
            }
        } else if (showCentralCore && usingThemeBackdrop && isKintsugiLunar) {
            positionHilmCoreOverKintsugiMoon()
            hilmCoreView.post {
                if (app.shortcutStorage.getLauncherTheme() == ShortcutStorage.THEME_KINTSUGI_LUNAR &&
                    app.shortcutStorage.isMainCoreVisible() &&
                    app.shortcutStorage.getActiveWallpaperId() == null &&
                    !app.shortcutStorage.isUseSystemWallpaper() &&
                    (!::iriunayaHudOverlay.isInitialized || iriunayaHudOverlay.visibility != View.VISIBLE)
                ) {
                    positionHilmCoreOverKintsugiMoon()
                }
            }
        } else if (showCentralCore && usingThemeBackdrop && isRelojoariaAstral) {
            positionHilmCoreOverAstrolabe()
            hilmCoreView.post {
                if (app.shortcutStorage.getLauncherTheme() == ShortcutStorage.THEME_RELOJOARIA_ASTRAL &&
                    app.shortcutStorage.isMainCoreVisible() &&
                    app.shortcutStorage.getActiveWallpaperId() == null &&
                    !app.shortcutStorage.isUseSystemWallpaper() &&
                    (!::iriunayaHudOverlay.isInitialized || iriunayaHudOverlay.visibility != View.VISIBLE)
                ) {
                    positionHilmCoreOverAstrolabe()
                }
            }
        } else {
            resetHilmCoreDefaultPlacement()
        }
        syncIriunayaHudCoreBounds()

        hudFrameView.lunaThemeMode = isLuna
        hudFrameView.mayaThemeMode = isMaya
        hudFrameView.irisThemeMode = isIris
        hudFrameView.hagalelThemeMode = isHagalel
        hudFrameView.auraQuartzThemeMode = isAuraQuartz
        hudFrameView.floraEtereaThemeMode = isFloraEterea
        hudFrameView.kintsugiLunarThemeMode = isKintsugiLunar
        hudFrameView.relojoariaAstralThemeMode = isRelojoariaAstral
        hudFrameView.customAccentEnabled = customAccentEnabled
        hudFrameView.customPrimaryColor = primaryAccentColor
        hudFrameView.customSecondaryColor = secondaryAccentColor
        hudFrameView.glowIntensityPercent = glowIntensity
        hudFrameView.stealthLowPowerMode = false

        hilmPortalOverlay.lunaThemeMode = isLuna
        hilmPortalOverlay.mayaThemeMode = isMaya
        hilmPortalOverlay.irisThemeMode = isIris
        hilmPortalOverlay.hagalelThemeMode = isHagalel
        hilmPortalOverlay.auraQuartzThemeMode = isAuraQuartz
        hilmPortalOverlay.floraEtereaThemeMode = isFloraEterea
        hilmPortalOverlay.kintsugiLunarThemeMode = isKintsugiLunar
        hilmPortalOverlay.relojoariaAstralThemeMode = isRelojoariaAstral
        hilmPortalOverlay.stealthLowPowerMode = false
        dockViews.values.forEach {
            it.lunaThemeMode = isLuna
            it.mayaThemeMode = isMaya
            it.irisThemeMode = isIris
            it.hagalelThemeMode = isHagalel
            it.auraQuartzThemeMode = isAuraQuartz
            it.floraEtereaThemeMode = isFloraEterea
            it.kintsugiLunarThemeMode = isKintsugiLunar
            it.relojoariaAstralThemeMode = isRelojoariaAstral
            it.customAccentEnabled = customAccentEnabled
            it.customPrimaryColor = primaryAccentColor
            it.customSecondaryColor = secondaryAccentColor
            it.glowIntensityPercent = glowIntensity
            it.stealthLowPowerMode = false
        }
        dockCenterDrawer.lunaThemeMode = isLuna
        dockCenterDrawer.mayaThemeMode = isMaya
        dockCenterDrawer.irisThemeMode = isIris
        dockCenterDrawer.hagalelThemeMode = isHagalel
        dockCenterDrawer.auraQuartzThemeMode = isAuraQuartz
        dockCenterDrawer.floraEtereaThemeMode = isFloraEterea
        dockCenterDrawer.kintsugiLunarThemeMode = isKintsugiLunar
        dockCenterDrawer.relojoariaAstralThemeMode = isRelojoariaAstral
        dockCenterDrawer.customAccentEnabled = customAccentEnabled
        dockCenterDrawer.customPrimaryColor = primaryAccentColor
        dockCenterDrawer.customSecondaryColor = secondaryAccentColor
        dockCenterDrawer.glowIntensityPercent = glowIntensity
        dockCenterDrawer.stealthLowPowerMode = false

        listOf(hudClockWidget, hudBatteryWidget, hudMediaWidget).forEach { widget ->
            when (widget) {
                is HudClockWidgetView -> {
                    widget.lunaThemeMode = isLuna
                    widget.mayaThemeMode = isMaya
                    widget.irisThemeMode = isIris
                    widget.hagalelThemeMode = isHagalel
                    widget.auraQuartzThemeMode = isAuraQuartz
                    widget.floraEtereaThemeMode = isFloraEterea
                    widget.kintsugiLunarThemeMode = isKintsugiLunar
                    widget.relojoariaAstralThemeMode = isRelojoariaAstral
                    widget.customAccentEnabled = customAccentEnabled
                    widget.customPrimaryColor = primaryAccentColor
                    widget.customSecondaryColor = secondaryAccentColor
                    widget.glowIntensityPercent = glowIntensity
                    widget.stealthLowPowerMode = false
                }
                is HudBatteryWidgetView -> {
                    widget.lunaThemeMode = isLuna
                    widget.mayaThemeMode = isMaya
                    widget.irisThemeMode = isIris
                    widget.hagalelThemeMode = isHagalel
                    widget.auraQuartzThemeMode = isAuraQuartz
                    widget.floraEtereaThemeMode = isFloraEterea
                    widget.kintsugiLunarThemeMode = isKintsugiLunar
                    widget.relojoariaAstralThemeMode = isRelojoariaAstral
                    widget.customAccentEnabled = customAccentEnabled
                    widget.customPrimaryColor = primaryAccentColor
                    widget.customSecondaryColor = secondaryAccentColor
                    widget.glowIntensityPercent = glowIntensity
                    widget.stealthLowPowerMode = false
                }
                is HudMediaWidgetView -> {
                    widget.lunaThemeMode = isLuna
                    widget.mayaThemeMode = isMaya
                    widget.irisThemeMode = isIris
                    widget.hagalelThemeMode = isHagalel
                    widget.auraQuartzThemeMode = isAuraQuartz
                    widget.floraEtereaThemeMode = isFloraEterea
                    widget.kintsugiLunarThemeMode = isKintsugiLunar
                    widget.relojoariaAstralThemeMode = isRelojoariaAstral
                    widget.customAccentEnabled = customAccentEnabled
                    widget.customPrimaryColor = primaryAccentColor
                    widget.customSecondaryColor = secondaryAccentColor
                    widget.glowIntensityPercent = glowIntensity
                    widget.stealthLowPowerMode = false
                }
            }
        }

        if (usesCornerOrbitalButton) {
            val density = resources.displayMetrics.density
            if (isHagalel) {
                val reticleStrokeColor = if (customAccentEnabled) {
                    primaryAccentColor
                } else {
                    Color.parseColor("#FF6B00")
                }
                val strokePx = (1.25f * density).toInt().coerceAtLeast(1)
                lunaOrbitalDrawable?.shape = GradientDrawable.RECTANGLE
                lunaOrbitalDrawable?.cornerRadius = 3f * density
                lunaOrbitalDrawable?.setColor(Color.parseColor("#CC0D0E12"))
                lunaOrbitalDrawable?.setStroke(strokePx, reticleStrokeColor)
                btnLunaOrbitalCore.setImageResource(R.drawable.ic_hagalel_tactical_reticle)
                btnLunaOrbitalCore.clearColorFilter()
                btnLunaOrbitalCore.contentDescription = getString(R.string.hagalel_reticle_core_desc)
            } else {
                val orbFillColor = when {
                    isLuna -> Color.parseColor("#990A1424")
                    isMaya -> Color.parseColor("#99141923")
                    isIris -> Color.parseColor("#99071022")
                    isAuraQuartz -> Color.parseColor("#AD160D18")
                    isFloraEterea -> Color.parseColor("#AD071410")
                    isKintsugiLunar -> Color.parseColor("#CC111114")
                    isRelojoariaAstral -> Color.parseColor("#CC0B132B")
                    else -> Color.parseColor("#9909101A")
                }
                val orbTintColor = when {
                    customAccentEnabled -> primaryAccentColor
                    isLuna -> Color.parseColor("#00E5FF")
                    isMaya -> Color.parseColor("#F5B942")
                    isAuraQuartz -> Color.parseColor("#F4A2B8")
                    isFloraEterea -> Color.parseColor("#00F59B")
                    isKintsugiLunar -> Color.parseColor("#E6B85C")
                    isRelojoariaAstral -> Color.parseColor("#F2D0A9")
                    else -> Color.parseColor("#22D3EE")
                }
                val strokePx = (1.2f * density).toInt().coerceAtLeast(1)
                lunaOrbitalDrawable?.shape = GradientDrawable.OVAL
                lunaOrbitalDrawable?.cornerRadius = 0f
                lunaOrbitalDrawable?.setColor(orbFillColor)
                lunaOrbitalDrawable?.setStroke(
                    strokePx,
                    Color.argb(
                        if (isKintsugiLunar || isRelojoariaAstral) 200 else 136,
                        Color.red(orbTintColor),
                        Color.green(orbTintColor),
                        Color.blue(orbTintColor)
                    )
                )
                btnLunaOrbitalCore.setImageResource(R.drawable.ic_launcher_foreground)
                btnLunaOrbitalCore.setColorFilter(orbTintColor)
                btnLunaOrbitalCore.contentDescription = getString(R.string.luna_orbital_core_desc)
            }
        }
        updateThemeButtonPulse(
            isLuna = isLuna,
            isIris = isIris,
            isMaya = isMaya,
            isHagalel = isHagalel,
            isAuraQuartz = isAuraQuartz,
            isFloraEterea = isFloraEterea,
            isKintsugiLunar = isKintsugiLunar,
            isRelojoariaAstral = isRelojoariaAstral,
            usesCornerOrbitalButton = usesCornerOrbitalButton,
            customAccentEnabled = customAccentEnabled,
            primaryAccentColor = primaryAccentColor,
            secondaryAccentColor = secondaryAccentColor
        )
        applyLunaSideDrawerBackdrop(
            isLuna = isLuna,
            isMaya = isMaya,
            isIris = isIris,
            isHagalel = isHagalel,
            isAuraQuartz = isAuraQuartz,
            isFloraEterea = isFloraEterea,
            isKintsugiLunar = isKintsugiLunar,
            isRelojoariaAstral = isRelojoariaAstral,
            customAccentEnabled = customAccentEnabled,
            primaryAccentColor = primaryAccentColor,
            secondaryAccentColor = secondaryAccentColor,
            panelOpacityPercent = app.shortcutStorage.getPanelOpacityPercent()
        )

        val rootLayout = homeRoot as? ConstraintLayout ?: return
        val marginPx = (if (usesBottomAnchoredPopovers) 14f else 4f) * resources.displayMetrics.density
        val constraints = ConstraintSet()
        constraints.clone(rootLayout)
        constraints.clear(R.id.coreUpdatePopover, ConstraintSet.TOP)
        constraints.clear(R.id.coreUpdatePopover, ConstraintSet.BOTTOM)
        constraints.clear(R.id.coreDashboardPanel, ConstraintSet.TOP)
        constraints.clear(R.id.coreDashboardPanel, ConstraintSet.BOTTOM)
        if (usesBottomAnchoredPopovers) {
            constraints.connect(
                R.id.coreUpdatePopover,
                ConstraintSet.BOTTOM,
                R.id.dockContainer,
                ConstraintSet.TOP,
                marginPx.toInt()
            )
            constraints.connect(
                R.id.coreDashboardPanel,
                ConstraintSet.TOP,
                R.id.btnLunaOrbitalCore,
                ConstraintSet.BOTTOM,
                marginPx.toInt()
            )
            constraints.connect(
                R.id.coreDashboardPanel,
                ConstraintSet.BOTTOM,
                R.id.dockContainer,
                ConstraintSet.TOP,
                marginPx.toInt()
            )
            constraints.setVerticalBias(R.id.coreDashboardPanel, 1.0f)
        } else {
            constraints.connect(
                R.id.coreUpdatePopover,
                ConstraintSet.TOP,
                R.id.hilmCoreView,
                ConstraintSet.BOTTOM,
                marginPx.toInt()
            )
            constraints.connect(
                R.id.coreDashboardPanel,
                ConstraintSet.TOP,
                R.id.hilmCoreView,
                ConstraintSet.BOTTOM,
                marginPx.toInt()
            )
            constraints.connect(
                R.id.coreDashboardPanel,
                ConstraintSet.BOTTOM,
                R.id.dockContainer,
                ConstraintSet.TOP,
                (10f * resources.displayMetrics.density).toInt()
            )
            constraints.setVerticalBias(R.id.coreDashboardPanel, 0.0f)
        }
        constraints.applyTo(rootLayout)
        applyDashboardTheme(
            isLuna = isLuna,
            isMaya = isMaya,
            isIris = isIris,
            isHagalel = isHagalel,
            isAuraQuartz = isAuraQuartz,
            isFloraEterea = isFloraEterea,
            isKintsugiLunar = isKintsugiLunar,
            isRelojoariaAstral = isRelojoariaAstral,
            customAccentEnabled = customAccentEnabled,
            primaryAccentColor = primaryAccentColor,
            secondaryAccentColor = secondaryAccentColor
        )
    }

    private fun updateThemeScrimHeights(
        isHagalel: Boolean,
        isAuraQuartz: Boolean = false,
        isFloraEterea: Boolean = false,
        isKintsugiLunar: Boolean = false,
        isRelojoariaAstral: Boolean = false
    ) {
        if (!::scrimLunaTop.isInitialized || !::scrimLunaBottom.isInitialized) return
        val density = resources.displayMetrics.density
        val containerH = if (::homeOuterRoot.isInitialized && homeOuterRoot.height > 0) {
            homeOuterRoot.height
        } else {
            resources.displayMetrics.heightPixels
        }
        val topTargetH = when {
            isHagalel || isKintsugiLunar || isRelojoariaAstral -> (containerH * 0.10f).toInt().coerceAtLeast(1)
            isAuraQuartz || isFloraEterea -> (containerH * 0.11f).toInt().coerceAtLeast(1)
            else -> (140f * density).toInt()
        }
        val bottomTargetH = when {
            isHagalel || isKintsugiLunar || isRelojoariaAstral -> (containerH * 0.14f).toInt().coerceAtLeast(1)
            isAuraQuartz -> (containerH * 0.16f).toInt().coerceAtLeast(1)
            isFloraEterea -> (containerH * 0.15f).toInt().coerceAtLeast(1)
            else -> (290f * density).toInt()
        }
        scrimLunaTop.layoutParams?.let { lp ->
            if (lp.height != topTargetH) {
                lp.height = topTargetH
                scrimLunaTop.layoutParams = lp
            }
        }
        scrimLunaBottom.layoutParams?.let { lp ->
            if (lp.height != bottomTargetH) {
                lp.height = bottomTargetH
                scrimLunaBottom.layoutParams = lp
            }
        }
    }

    private fun positionHilmCoreOverIrisPalm() {
        if (!::imgThemeWallpaper.isInitialized || !::hilmCoreView.isInitialized) return
        val iw = imgThemeWallpaper.width
        val ih = imgThemeWallpaper.height
        if (iw <= 0 || ih <= 0) return

        val useReferenceIrisDimensions = activeCustomWallpaperConfig != null
        val dWidth = if (useReferenceIrisDimensions) {
            768
        } else {
            imgThemeWallpaper.drawable?.intrinsicWidth?.takeIf { it > 0 } ?: 768
        }
        val dHeight = if (useReferenceIrisDimensions) {
            1376
        } else {
            imgThemeWallpaper.drawable?.intrinsicHeight?.takeIf { it > 0 } ?: 1376
        }
        if (::irisHologramAmbient.isInitialized) {
            irisHologramAmbient.setWallpaperIntrinsicSize(dWidth, dHeight)
        }
        val density = resources.displayMetrics.density
        val scale = max(iw.toFloat() / dWidth, ih.toFloat() / dHeight)
        val dx = (iw - dWidth * scale) * 0.5f
        val dy = (ih - dHeight * scale) * 0.5f

        val targetCenterX = dx + (0.3099f * dWidth) * scale
        val targetCenterY = dy + (0.2987f * dHeight) * scale
        val targetSizePx = (0.295f * dWidth * scale).toInt()
            .coerceIn((120f * density).toInt(), (188f * density).toInt())

        val lp = hilmCoreView.layoutParams
        if (lp.width != targetSizePx || lp.height != targetSizePx) {
            lp.width = targetSizePx
            lp.height = targetSizePx
            hilmCoreView.layoutParams = lp
        }

        if (hilmCoreView.width <= 0 || hilmCoreView.height <= 0) return
        val layoutCenterX = hilmCoreView.left + hilmCoreView.width * 0.5f
        val layoutCenterY = hilmCoreView.top + hilmCoreView.height * 0.5f
        hilmCoreView.translationX = targetCenterX - layoutCenterX
        hilmCoreView.translationY = targetCenterY - layoutCenterY
    }

    private fun positionHilmCoreOverFloraRing() {
        if (!::imgThemeWallpaper.isInitialized || !::hilmCoreView.isInitialized) return
        if (activeCustomWallpaperConfig != null) {
            resetHilmCoreDefaultPlacement()
            return
        }
        val iw = imgThemeWallpaper.width
        val ih = imgThemeWallpaper.height
        if (iw <= 0 || ih <= 0) return

        val dWidth = imgThemeWallpaper.drawable?.intrinsicWidth?.takeIf { it > 0 } ?: 756
        val dHeight = imgThemeWallpaper.drawable?.intrinsicHeight?.takeIf { it > 0 } ?: 1344
        val density = resources.displayMetrics.density
        val scale = kotlin.math.min(iw.toFloat() / dWidth, ih.toFloat() / dHeight)
        val dx = (iw - dWidth * scale) * 0.5f
        val dy = (ih - dHeight * scale) * 0.5f

        val targetCenterX = dx + (0.4987f * dWidth) * scale
        val targetCenterY = dy + (0.3616f * dHeight) * scale
        val targetSizePx = (0.385f * dWidth * scale).toInt()
            .coerceIn((136f * density).toInt(), (215f * density).toInt())

        val lp = hilmCoreView.layoutParams
        if (lp.width != targetSizePx || lp.height != targetSizePx) {
            lp.width = targetSizePx
            lp.height = targetSizePx
            hilmCoreView.layoutParams = lp
        }

        if (hilmCoreView.width <= 0 || hilmCoreView.height <= 0) return
        val layoutCenterX = hilmCoreView.left + hilmCoreView.width * 0.5f
        val layoutCenterY = hilmCoreView.top + hilmCoreView.height * 0.5f
        hilmCoreView.translationX = targetCenterX - layoutCenterX
        hilmCoreView.translationY = targetCenterY - layoutCenterY
    }

    private fun positionHilmCoreOverKintsugiMoon() {
        if (!::imgThemeWallpaper.isInitialized || !::hilmCoreView.isInitialized) return
        if (activeCustomWallpaperConfig != null) {
            resetHilmCoreDefaultPlacement()
            return
        }
        val iw = imgThemeWallpaper.width
        val ih = imgThemeWallpaper.height
        if (iw <= 0 || ih <= 0) return

        val dWidth = imgThemeWallpaper.drawable?.intrinsicWidth?.takeIf { it > 0 } ?: 864
        val dHeight = imgThemeWallpaper.drawable?.intrinsicHeight?.takeIf { it > 0 } ?: 1152
        val density = resources.displayMetrics.density
        val scale = kotlin.math.min(iw.toFloat() / dWidth, ih.toFloat() / dHeight)
        val dx = (iw - dWidth * scale) * 0.5f
        val dy = (ih - dHeight * scale) * 0.5f

        val targetCenterX = dx + (0.4959f * dWidth) * scale
        val targetCenterY = dy + (0.5030f * dHeight) * scale
        val targetSizePx = (0.375f * dWidth * scale).toInt()
            .coerceIn((132f * density).toInt(), (208f * density).toInt())

        val lp = hilmCoreView.layoutParams
        if (lp.width != targetSizePx || lp.height != targetSizePx) {
            lp.width = targetSizePx
            lp.height = targetSizePx
            hilmCoreView.layoutParams = lp
        }

        if (hilmCoreView.width <= 0 || hilmCoreView.height <= 0) return
        val layoutCenterX = hilmCoreView.left + hilmCoreView.width * 0.5f
        val layoutCenterY = hilmCoreView.top + hilmCoreView.height * 0.5f
        hilmCoreView.translationX = targetCenterX - layoutCenterX
        hilmCoreView.translationY = targetCenterY - layoutCenterY
    }

    private fun positionHilmCoreOverAstrolabe() {
        if (!::imgThemeWallpaper.isInitialized || !::hilmCoreView.isInitialized) return
        if (activeCustomWallpaperConfig != null) {
            resetHilmCoreDefaultPlacement()
            return
        }
        val iw = imgThemeWallpaper.width
        val ih = imgThemeWallpaper.height
        if (iw <= 0 || ih <= 0) return

        val dWidth = imgThemeWallpaper.drawable?.intrinsicWidth?.takeIf { it > 0 } ?: 756
        val dHeight = imgThemeWallpaper.drawable?.intrinsicHeight?.takeIf { it > 0 } ?: 1344
        val density = resources.displayMetrics.density
        val scale = kotlin.math.min(iw.toFloat() / dWidth, ih.toFloat() / dHeight)
        val dx = (iw - dWidth * scale) * 0.5f
        val dy = (ih - dHeight * scale) * 0.5f

        val targetCenterX = dx + (0.4987f * dWidth) * scale
        val targetCenterY = dy + (0.4598f * dHeight) * scale
        val targetSizePx = (0.360f * dWidth * scale).toInt()
            .coerceIn((128f * density).toInt(), (204f * density).toInt())

        val lp = hilmCoreView.layoutParams
        if (lp.width != targetSizePx || lp.height != targetSizePx) {
            lp.width = targetSizePx
            lp.height = targetSizePx
            hilmCoreView.layoutParams = lp
        }

        if (hilmCoreView.width <= 0 || hilmCoreView.height <= 0) return
        val layoutCenterX = hilmCoreView.left + hilmCoreView.width * 0.5f
        val layoutCenterY = hilmCoreView.top + hilmCoreView.height * 0.5f
        hilmCoreView.translationX = targetCenterX - layoutCenterX
        hilmCoreView.translationY = targetCenterY - layoutCenterY
    }

    private fun resetHilmCoreDefaultPlacement() {
        if (!::hilmCoreView.isInitialized) return
        val defaultSizePx = (220f * resources.displayMetrics.density).toInt()
        val lp = hilmCoreView.layoutParams
        if (lp.width != defaultSizePx || lp.height != defaultSizePx) {
            lp.width = defaultSizePx
            lp.height = defaultSizePx
            hilmCoreView.layoutParams = lp
        }
        hilmCoreView.translationX = 0f
        hilmCoreView.translationY = 0f
    }

    private fun syncIriunayaHudCoreBounds(bounds: RectF? = null) {
        if (!::iriunayaHudOverlay.isInitialized || !::hilmCoreView.isInitialized) return
        if (iriunayaHudOverlay.visibility != View.VISIBLE) return
        val rect = bounds ?: iriunayaCoreBoundsScratch.also { hilmCoreView.getRenderBounds(it) }
        if (rect.isEmpty || hilmCoreView.width <= 0 || hilmCoreView.height <= 0) return
        val centerX = hilmCoreView.left + hilmCoreView.translationX + rect.centerX() - iriunayaHudOverlay.left
        val bottomY = hilmCoreView.top + hilmCoreView.translationY + rect.bottom - iriunayaHudOverlay.top
        iriunayaHudOverlay.syncCoreBounds(centerX, bottomY, rect.width())
    }

    private fun switchEntitySkinFromHud(targetSkinId: String) {
        val cleanId = targetSkinId.trim().lowercase(Locale.US)
        if (cleanId !in setOf(
                IriunayaHudOverlayView.SKIN_ID_HAGALEL,
                IriunayaHudOverlayView.SKIN_ID_LUNA,
                IriunayaHudOverlayView.SKIN_ID_IRIS,
                IriunayaHudOverlayView.SKIN_ID_MAYA
            )
        ) {
            return
        }
        if (app.shortcutStorage.getSelectedCoreSkinId().equals(cleanId, ignoreCase = true)) {
            return
        }
        val entry = app.coreSkinManager.findEntry(cleanId) ?: return
        if (!entry.isCompatible) return
        if (entry.isInstalled) {
            app.coreSkinManager.applySkin(cleanId)
            return
        }
        bgExecutor.execute {
            val installRes = app.coreSkinManager.installCatalogSkin(cleanId)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                installRes.onSuccess {
                    app.coreSkinManager.applySkin(cleanId)
                }
            }
        }
    }

    private fun setupVoiceCommands() {
        val density = resources.displayMetrics.density
        voiceMicBackground = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.argb(148, 4, 16, 30))
            setStroke((1.2f * density).toInt().coerceAtLeast(1), Color.argb(185, 0, 216, 255))
        }
        btnVoiceCommand.background = voiceMicBackground
        btnVoiceCommand.setColorFilter(Color.parseColor("#D8F5FF"))

        txtVoiceStatusPill.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 16f * density
            setColor(Color.argb(196, 4, 14, 28))
            setStroke((1f * density).toInt().coerceAtLeast(1), Color.argb(180, 0, 216, 255))
        }

        voiceManager = IriunayaVoiceManager(this).apply {
            onStateChanged = { state ->
                updateVoiceMicAppearance(state)
                if (::hilmCoreView.isInitialized) {
                    hilmCoreView.setVoiceListening(state == IriunayaVoiceManager.VoiceState.LISTENING)
                }
                when (state) {
                    IriunayaVoiceManager.VoiceState.LISTENING -> showVoiceStatus("Ouvindo...")
                    IriunayaVoiceManager.VoiceState.PROCESSING -> showVoiceStatus("Processando...")
                    IriunayaVoiceManager.VoiceState.IDLE -> Unit
                    IriunayaVoiceManager.VoiceState.RESULT,
                    IriunayaVoiceManager.VoiceState.ERROR -> Unit
                }
            }
            onAmplitudeChanged = { amp ->
                if (::hilmCoreView.isInitialized) {
                    hilmCoreView.updateVoiceAmplitude(amp)
                }
            }
            onPartialText = { partial ->
                if (partial.isNotBlank()) {
                    showVoiceStatus("\"$partial\"")
                }
            }
            onFinalCommand = { commandText ->
                handleVoiceCommand(commandText)
            }
            onError = { message ->
                showVoiceStatus(message, autoClearMs = 2400L)
            }
        }

        btnVoiceCommand.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
            toggleVoiceCommand()
        }
    }

    private fun toggleVoiceCommand() {
        if (!::voiceManager.isInitialized) return
        if (voiceManager.isActiveSession()) {
            voiceManager.stopListening()
            return
        }
        cancelVoicePulseAnimator()
        if (!voiceManager.hasAudioPermission()) {
            recordAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        hideUpdatePopover()
        hideCoreDashboard()
        voiceManager.startListening()
    }

    private fun handleVoiceCommand(rawText: String) {
        val action = voiceCommandRouter.route(
            rawText = rawText,
            catalogEntries = app.coreSkinManager.getCatalogEntries(),
            installedApps = installedApps
        )
        showVoiceStatus(action.feedback, autoClearMs = 2600L)
        triggerVoiceConfirmationPulse()

        when (action) {
            is IriunayaVoiceCommandRouter.VoiceAction.SwitchSkin -> applySkinFromVoice(action.entry)
            is IriunayaVoiceCommandRouter.VoiceAction.SetCoreSizeMode -> {
                val activeSkinId = app.shortcutStorage.getSelectedCoreSkinId()
                val primaryAccentColor = app.shortcutStorage.parseColorSafe(
                    app.shortcutStorage.getHudPrimaryAccentHex(),
                    Color.parseColor(ShortcutStorage.DEFAULT_PRIMARY_ACCENT_HEX)
                )
                val secondaryAccentColor = app.shortcutStorage.parseColorSafe(
                    app.shortcutStorage.getHudSecondaryAccentHex(),
                    Color.parseColor(ShortcutStorage.DEFAULT_SECONDARY_ACCENT_HEX)
                )
                val activeSpec = app.coreSkinManager.resolveActiveCoreSkinSpec(
                    launcherTheme = app.shortcutStorage.getLauncherTheme(),
                    primaryAccentColor = primaryAccentColor,
                    secondaryAccentColor = secondaryAccentColor,
                    glowIntensityPercent = app.shortcutStorage.getHudGlowIntensity(),
                    customAccentEnabled = app.shortcutStorage.isHudCustomAccentEnabled()
                )
                app.coreSkinManager.setSizeModeForSkin(
                    skinId = activeSpec?.skinId ?: activeSkinId,
                    mode = action.mode,
                    dimensionSpec = activeSpec?.dimensionSpec
                )
            }
            is IriunayaVoiceCommandRouter.VoiceAction.SetTorch -> {
                val ok = setTorchEnabled(action.enabled)
                if (!ok) {
                    showVoiceStatus("Lanterna indisponível.", autoClearMs = 2400L)
                }
            }
            is IriunayaVoiceCommandRouter.VoiceAction.OpenWallpapers -> {
                startActivity(Intent(this, WallpaperGalleryActivity::class.java))
            }
            is IriunayaVoiceCommandRouter.VoiceAction.OpenSettings -> openSettingsScreen()
            is IriunayaVoiceCommandRouter.VoiceAction.OpenTelemetry -> showCoreDashboard()
            is IriunayaVoiceCommandRouter.VoiceAction.LaunchApp -> {
                app.appRepository.launchApp(action.app.packageName, action.app.activityName)
            }
            is IriunayaVoiceCommandRouter.VoiceAction.NotFound,
            is IriunayaVoiceCommandRouter.VoiceAction.Unknown -> Unit
        }
    }

    private fun applySkinFromVoice(entry: CoreSkinCatalogEntry) {
        if (!entry.isCompatible) {
            showVoiceStatus("Skin incompatível.", autoClearMs = 2400L)
            return
        }
        if (entry.isInstalled) {
            app.coreSkinManager.applySkin(entry.skinId)
            return
        }
        bgExecutor.execute {
            val installRes = app.coreSkinManager.installCatalogSkin(entry.skinId)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                installRes.onSuccess {
                    app.coreSkinManager.applySkin(entry.skinId)
                }.onFailure {
                    showVoiceStatus("Não foi possível instalar ${entry.name}.", autoClearMs = 2600L)
                }
            }
        }
    }

    private fun setTorchEnabled(enabled: Boolean): Boolean {
        val cm = getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return false
        return try {
            val cameraId = cm.cameraIdList.firstOrNull { id ->
                val chars = cm.getCameraCharacteristics(id)
                chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                    chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
            } ?: cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return false
            cm.setTorchMode(cameraId, enabled)
            isTorchEnabled = enabled
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun updateVoiceMicAppearance(state: IriunayaVoiceManager.VoiceState) {
        if (!::btnVoiceCommand.isInitialized) return
        val density = resources.displayMetrics.density
        val strokePx = (1.35f * density).toInt().coerceAtLeast(1)
        when (state) {
            IriunayaVoiceManager.VoiceState.LISTENING -> {
                voiceMicBackground?.setColor(Color.argb(200, 32, 18, 4))
                voiceMicBackground?.setStroke(strokePx, Color.argb(245, 255, 158, 44))
                btnVoiceCommand.setColorFilter(Color.parseColor("#FFBE6B"))
                btnVoiceCommand.animate().scaleX(1.08f).scaleY(1.08f).setDuration(140L).start()
            }
            IriunayaVoiceManager.VoiceState.PROCESSING -> {
                voiceMicBackground?.setColor(Color.argb(185, 4, 24, 42))
                voiceMicBackground?.setStroke(strokePx, Color.argb(235, 0, 216, 255))
                btnVoiceCommand.setColorFilter(Color.parseColor("#7FEAFF"))
                btnVoiceCommand.animate().scaleX(1.0f).scaleY(1.0f).setDuration(140L).start()
            }
            else -> {
                voiceMicBackground?.setColor(Color.argb(148, 4, 16, 30))
                voiceMicBackground?.setStroke((1.2f * density).toInt().coerceAtLeast(1), Color.argb(185, 0, 216, 255))
                btnVoiceCommand.setColorFilter(Color.parseColor("#D8F5FF"))
                btnVoiceCommand.animate().scaleX(1.0f).scaleY(1.0f).setDuration(140L).start()
            }
        }
    }

    private fun showVoiceStatus(message: String, autoClearMs: Long? = null) {
        dashboardHandler.removeCallbacks(voiceClearRunnable)
        val useHudOverlay = ::iriunayaHudOverlay.isInitialized &&
            iriunayaHudOverlay.visibility == View.VISIBLE
        if (useHudOverlay) {
            iriunayaHudOverlay.setVoiceStatusText(message)
            if (::txtVoiceStatusPill.isInitialized) {
                txtVoiceStatusPill.visibility = View.GONE
            }
        } else {
            if (::iriunayaHudOverlay.isInitialized) {
                iriunayaHudOverlay.setVoiceStatusText(null)
            }
            if (::txtVoiceStatusPill.isInitialized) {
                txtVoiceStatusPill.text = message
                txtVoiceStatusPill.visibility = View.VISIBLE
            }
        }
        if (autoClearMs != null && autoClearMs > 0L) {
            dashboardHandler.postDelayed(voiceClearRunnable, autoClearMs)
        }
    }

    private fun clearVoiceStatus() {
        dashboardHandler.removeCallbacks(voiceClearRunnable)
        if (::iriunayaHudOverlay.isInitialized) {
            iriunayaHudOverlay.setVoiceStatusText(null)
        }
        if (::txtVoiceStatusPill.isInitialized) {
            txtVoiceStatusPill.visibility = View.GONE
        }
        if (::voiceManager.isInitialized &&
            (voiceManager.state == IriunayaVoiceManager.VoiceState.RESULT ||
                voiceManager.state == IriunayaVoiceManager.VoiceState.ERROR)
        ) {
            voiceManager.resetToIdle()
        }
    }

    private fun triggerVoiceConfirmationPulse() {
        cancelVoicePulseAnimator()
        if (!::hilmCoreView.isInitialized || isStealthLowPowerMode) return
        voicePulseAnimator = ValueAnimator.ofFloat(0.88f, 0f).apply {
            duration = 1200L
            interpolator = LinearInterpolator()
            addUpdateListener { anim ->
                val raw = (anim.animatedValue as Float).coerceIn(0f, 1f)
                val ripple = (0.72f + 0.28f * kotlin.math.sin(raw * PI.toFloat() * 3.5f)) * raw
                if (::hilmCoreView.isInitialized) {
                    hilmCoreView.updateVoiceAmplitude(ripple.coerceIn(0f, 1f))
                }
            }
            start()
        }
    }

    private fun cancelVoicePulseAnimator() {
        voicePulseAnimator?.cancel()
        voicePulseAnimator = null
    }

    private fun cancelVoiceSessionForBackground() {
        dashboardHandler.removeCallbacks(voiceClearRunnable)
        cancelVoicePulseAnimator()
        if (::voiceManager.isInitialized) {
            voiceManager.cancel()
        }
        if (::hilmCoreView.isInitialized) {
            hilmCoreView.setVoiceListening(false)
            hilmCoreView.updateVoiceAmplitude(0f)
        }
        clearVoiceStatus()
    }

    private fun teardownVoiceCommands() {
        dashboardHandler.removeCallbacks(voiceClearRunnable)
        cancelVoicePulseAnimator()
        if (::voiceManager.isInitialized) {
            voiceManager.destroy()
        }
    }

    private fun defaultWallpaperResForTheme(themeId: String): Int {
        return when (themeId) {
            ShortcutStorage.THEME_MAYA -> R.drawable.wallpaper_maya_holographic_presence
            ShortcutStorage.THEME_LUNA -> R.drawable.wallpaper_luna_hilm
            ShortcutStorage.THEME_IRIS -> R.drawable.wallpaper_iris_lumen
            ShortcutStorage.THEME_HAGALEL -> R.drawable.wallpaper_hagalel_tactical
            ShortcutStorage.THEME_AURA_QUARTZ -> R.drawable.wallpaper_aura_quartz
            ShortcutStorage.THEME_FLORA_ETEREA -> R.drawable.wallpaper_flora_eterea
            ShortcutStorage.THEME_KINTSUGI_LUNAR -> R.drawable.wallpaper_kintsugi_lunar
            ShortcutStorage.THEME_RELOJOARIA_ASTRAL -> R.drawable.wallpaper_relojoaria_astral
            else -> R.drawable.wallpaper_hilm_command_core
        }
    }

    private fun applyCustomWallpaperMatrix() {
        val cfg = activeCustomWallpaperConfig ?: return
        val bmp = loadedWallpaperBitmap ?: return
        if (bmp.isRecycled || !::imgThemeWallpaper.isInitialized) return
        val vw = imgThemeWallpaper.width.toFloat()
        val vh = imgThemeWallpaper.height.toFloat()
        if (vw <= 0f || vh <= 0f) return
        imgThemeWallpaper.imageMatrix = ThemeWallpaperManager.computeCoverMatrix(
            viewW = vw,
            viewH = vh,
            bmpW = bmp.width.toFloat(),
            bmpH = bmp.height.toFloat(),
            zoom = cfg.zoom,
            panX = cfg.panX,
            panY = cfg.panY
        )
    }

    private fun withAlpha(color: Int, alpha: Int): Int {
        return Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))
    }

    private fun buildDefaultDrawerBackdropDrawable(
        density: Float,
        customAccentEnabled: Boolean = false,
        primaryAccentColor: Int = Color.parseColor("#22D3EE"),
        secondaryAccentColor: Int = Color.parseColor("#38BDF8"),
        panelOpacityPercent: Int = 78
    ): LayerDrawable {
        val ratio = (panelOpacityPercent.coerceIn(25, 95) / 100f)
        val topAlpha = (118 + ratio * 66f).toInt().coerceIn(115, 200)
        val bottomAlpha = (138 + ratio * 68f).toInt().coerceIn(135, 218)
        val haloColor = if (customAccentEnabled) secondaryAccentColor else Color.parseColor("#38BDF8")
        val borderColor = if (customAccentEnabled) primaryAccentColor else Color.parseColor("#22D3EE")
        val outerHalo = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 22f * density
            setColor(Color.TRANSPARENT)
            setStroke((2.0f * density).toInt().coerceAtLeast(1), withAlpha(haloColor, 44))
        }
        val panel = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                Color.argb(topAlpha, 12, 22, 38),
                Color.argb(bottomAlpha, 7, 13, 24)
            )
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 20.5f * density
            setStroke((1.15f * density).toInt().coerceAtLeast(1), withAlpha(borderColor, 132))
        }
        return LayerDrawable(arrayOf(outerHalo, panel)).apply {
            val inset = (1.5f * density).toInt().coerceAtLeast(1)
            setLayerInset(1, inset, inset, inset, inset)
        }
    }

    private fun buildMayaDrawerBackdropDrawable(
        density: Float,
        customAccentEnabled: Boolean = false,
        primaryAccentColor: Int = Color.parseColor("#F5B942"),
        secondaryAccentColor: Int = Color.parseColor("#38BDF8")
    ): LayerDrawable {
        val borderColor = if (customAccentEnabled) primaryAccentColor else Color.parseColor("#F5B942")
        val haloColor = if (customAccentEnabled) secondaryAccentColor else Color.parseColor("#38BDF8")
        val outerHalo = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 19.5f * density
            setColor(Color.TRANSPARENT)
            setStroke((2.1f * density).toInt().coerceAtLeast(1), withAlpha(haloColor, 56))
        }
        val panel = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                Color.argb(176, 23, 29, 40),
                Color.argb(196, 14, 18, 26)
            )
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 18f * density
            setStroke((1.2f * density).toInt().coerceAtLeast(1), withAlpha(borderColor, 178))
        }
        return LayerDrawable(arrayOf(outerHalo, panel)).apply {
            val inset = (1.5f * density).toInt().coerceAtLeast(1)
            setLayerInset(1, inset, inset, inset, inset)
        }
    }

    private fun buildLunaDrawerBackdropDrawable(
        density: Float,
        isIris: Boolean = false,
        customAccentEnabled: Boolean = false,
        primaryAccentColor: Int = Color.parseColor("#00E5FF"),
        secondaryAccentColor: Int = Color.parseColor("#8B5CF6")
    ): LayerDrawable {
        val haloColor = if (customAccentEnabled) secondaryAccentColor else Color.parseColor("#8B5CF6")
        val borderColor = when {
            customAccentEnabled -> primaryAccentColor
            isIris -> Color.parseColor("#22D3EE")
            else -> Color.parseColor("#00E5FF")
        }
        val outerHalo = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 23f * density
            setColor(Color.TRANSPARENT)
            setStroke((2.4f * density).toInt().coerceAtLeast(1), withAlpha(haloColor, 46))
        }
        val panel = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            if (isIris) {
                intArrayOf(
                    Color.argb(150, 7, 20, 43),
                    Color.argb(168, 4, 8, 20)
                )
            } else {
                intArrayOf(
                    Color.argb(144, 16, 26, 46),
                    Color.argb(164, 10, 17, 31)
                )
            }
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 21.5f * density
            setStroke(
                (1.15f * density).toInt().coerceAtLeast(1),
                withAlpha(borderColor, if (isIris) 132 else 122)
            )
        }
        return LayerDrawable(arrayOf(outerHalo, panel)).apply {
            val inset = (1.5f * density).toInt().coerceAtLeast(1)
            setLayerInset(1, inset, inset, inset, inset)
        }
    }

    private fun buildHagalelDrawerBackdropDrawable(
        density: Float,
        customAccentEnabled: Boolean = false,
        primaryAccentColor: Int = Color.parseColor("#FF6B00")
    ): GradientDrawable {
        val borderColor = if (customAccentEnabled) primaryAccentColor else Color.parseColor("#FF6B00")
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 4f * density
            setColor(Color.parseColor("#E60D0E12"))
            setStroke((1.2f * density).toInt().coerceAtLeast(1), borderColor)
        }
    }

    private fun buildAuraQuartzDrawerBackdropDrawable(
        density: Float,
        customAccentEnabled: Boolean = false,
        primaryAccentColor: Int = Color.parseColor("#F4A2B8"),
        secondaryAccentColor: Int = Color.parseColor("#E0AAFF")
    ): LayerDrawable {
        val borderColor = if (customAccentEnabled) primaryAccentColor else Color.parseColor("#F4A2B8")
        val haloColor = if (customAccentEnabled) secondaryAccentColor else Color.parseColor("#E0AAFF")
        val outerHalo = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 17.5f * density
            setColor(Color.TRANSPARENT)
            setStroke((2.0f * density).toInt().coerceAtLeast(1), withAlpha(haloColor, 62))
        }
        val panel = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                Color.argb(182, 33, 19, 37),
                Color.argb(198, 22, 13, 24)
            )
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 16f * density
            setStroke((1.15f * density).toInt().coerceAtLeast(1), withAlpha(borderColor, 176))
        }
        return LayerDrawable(arrayOf(outerHalo, panel)).apply {
            val inset = (1.5f * density).toInt().coerceAtLeast(1)
            setLayerInset(1, inset, inset, inset, inset)
        }
    }

    private fun buildFloraEtereaDrawerBackdropDrawable(
        density: Float,
        customAccentEnabled: Boolean = false,
        primaryAccentColor: Int = Color.parseColor("#00F59B"),
        secondaryAccentColor: Int = Color.parseColor("#FF8A7A")
    ): LayerDrawable {
        val borderColor = if (customAccentEnabled) primaryAccentColor else Color.parseColor("#00F59B")
        val haloColor = if (customAccentEnabled) secondaryAccentColor else Color.parseColor("#FF8A7A")
        val outerHalo = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 23f * density
            setColor(Color.TRANSPARENT)
            setStroke((2.0f * density).toInt().coerceAtLeast(1), withAlpha(haloColor, 68))
        }
        val panel = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                Color.argb(186, 13, 34, 27),
                Color.argb(202, 7, 20, 16)
            )
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 21.5f * density
            setStroke((1.15f * density).toInt().coerceAtLeast(1), withAlpha(borderColor, 182))
        }
        return LayerDrawable(arrayOf(outerHalo, panel)).apply {
            val inset = (1.5f * density).toInt().coerceAtLeast(1)
            setLayerInset(1, inset, inset, inset, inset)
        }
    }

    private fun buildKintsugiLunarDrawerBackdropDrawable(
        density: Float,
        customAccentEnabled: Boolean = false,
        primaryAccentColor: Int = Color.parseColor("#E6B85C"),
        secondaryAccentColor: Int = Color.parseColor("#F5F2EB")
    ): GradientDrawable {
        val cornerPx = 5f * density
        val strokePx = (1.1f * density).toInt().coerceAtLeast(1)
        val borderColor = if (customAccentEnabled) primaryAccentColor else Color.parseColor("#E6B85C")
        val cornerAccent = if (customAccentEnabled) secondaryAccentColor else Color.parseColor("#F5F2EB")
        val cornerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = cornerAccent
            style = Paint.Style.STROKE
            strokeWidth = 1.15f * density
            strokeCap = Paint.Cap.SQUARE
        }
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = borderColor
            style = Paint.Style.FILL
        }
        return object : GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                Color.parseColor("#EB16161B"),
                Color.parseColor("#F2111114")
            )
        ) {
            override fun draw(canvas: Canvas) {
                super.draw(canvas)
                val b = bounds
                if (b.width() <= 0 || b.height() <= 0) return
                val inset = 2.6f * density
                val arm = 6.5f * density
                val l = b.left + inset
                val t = b.top + inset
                val r = b.right - inset
                val bt = b.bottom - inset
                canvas.drawLine(l, t + arm, l, t, cornerPaint)
                canvas.drawLine(l, t, l + arm, t, cornerPaint)
                canvas.drawLine(r - arm, t, r, t, cornerPaint)
                canvas.drawLine(r, t, r, t + arm, cornerPaint)
                canvas.drawLine(l, bt - arm, l, bt, cornerPaint)
                canvas.drawLine(l, bt, l + arm, bt, cornerPaint)
                canvas.drawLine(r - arm, bt, r, bt, cornerPaint)
                canvas.drawLine(r, bt, r, bt - arm, cornerPaint)
                val dotR = 1.15f * density
                canvas.drawCircle(l + arm + 2.2f * density, t, dotR, dotPaint)
                canvas.drawCircle(r - arm - 2.2f * density, t, dotR, dotPaint)
                canvas.drawCircle(l + arm + 2.2f * density, bt, dotR, dotPaint)
                canvas.drawCircle(r - arm - 2.2f * density, bt, dotR, dotPaint)
            }
        }.apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = cornerPx
            setStroke(strokePx, borderColor)
        }
    }

    private fun buildRelojoariaAstralDrawerBackdropDrawable(
        density: Float,
        customAccentEnabled: Boolean = false,
        primaryAccentColor: Int = Color.parseColor("#F2D0A9"),
        secondaryAccentColor: Int = Color.parseColor("#D8E2DC")
    ): GradientDrawable {
        val cornerPx = 8f * density
        val strokePx = (1.0f * density).toInt().coerceAtLeast(1)
        val borderColor = if (customAccentEnabled) primaryAccentColor else Color.parseColor("#F2D0A9")
        val tickAccent = if (customAccentEnabled) secondaryAccentColor else Color.parseColor("#D8E2DC")
        val goldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = borderColor
            style = Paint.Style.STROKE
            strokeWidth = 0.95f * density
            strokeCap = Paint.Cap.SQUARE
        }
        val silverPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = tickAccent
            style = Paint.Style.STROKE
            strokeWidth = 0.85f * density
            strokeCap = Paint.Cap.SQUARE
        }
        return object : GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                Color.parseColor("#EB0B132B"),
                Color.parseColor("#F2091024")
            )
        ) {
            override fun draw(canvas: Canvas) {
                super.draw(canvas)
                val b = bounds
                if (b.width() <= 0 || b.height() <= 0) return
                val inset = 2.8f * density
                val arm = 6.5f * density
                val l = b.left + inset
                val t = b.top + inset
                val r = b.right - inset
                val bt = b.bottom - inset
                canvas.drawLine(l, t + arm, l, t, goldPaint)
                canvas.drawLine(l, t, l + arm, t, goldPaint)
                canvas.drawLine(r - arm, t, r, t, goldPaint)
                canvas.drawLine(r, t, r, t + arm, goldPaint)
                canvas.drawLine(l, bt - arm, l, bt, goldPaint)
                canvas.drawLine(l, bt, l + arm, bt, goldPaint)
                canvas.drawLine(r - arm, bt, r, bt, goldPaint)
                canvas.drawLine(r, bt, r, bt - arm, goldPaint)

                // Precision astronomical degree graduation ticks on corners
                for (i in 1..3) {
                    val off = arm + i * 3.4f * density
                    val tickLen = if (i == 2) 2.8f * density else 1.8f * density
                    if (l + off < r - off) {
                        canvas.drawLine(l + off, t, l + off, t + tickLen, silverPaint)
                        canvas.drawLine(r - off, t, r - off, t + tickLen, silverPaint)
                        canvas.drawLine(l + off, bt - tickLen, l + off, bt, silverPaint)
                        canvas.drawLine(r - off, bt - tickLen, r - off, bt, silverPaint)
                    }
                }
            }
        }.apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = cornerPx
            setStroke(strokePx, borderColor)
        }
    }

    private fun applyLunaSideDrawerBackdrop(
        isLuna: Boolean,
        isMaya: Boolean = false,
        isIris: Boolean = false,
        isHagalel: Boolean = false,
        isAuraQuartz: Boolean = false,
        isFloraEterea: Boolean = false,
        isKintsugiLunar: Boolean = false,
        isRelojoariaAstral: Boolean = false,
        customAccentEnabled: Boolean = false,
        primaryAccentColor: Int = Color.parseColor("#22D3EE"),
        secondaryAccentColor: Int = Color.parseColor("#F59E0B"),
        panelOpacityPercent: Int = 78
    ) {
        val usesGlassBackdrop = isLuna || isIris
        val density = resources.displayMetrics.density
        val padH = (6f * density).toInt()
        val padV = (8f * density).toInt()
        val marginPx = (36f * density).toInt()

        val drawers = listOf(leftSideDrawer to true, rightSideDrawer to false)
        for ((drawer, isLeft) in drawers) {
            when {
                isHagalel -> {
                    drawer.background = buildHagalelDrawerBackdropDrawable(
                        density = density,
                        customAccentEnabled = customAccentEnabled,
                        primaryAccentColor = primaryAccentColor
                    )
                }
                isAuraQuartz -> {
                    drawer.background = buildAuraQuartzDrawerBackdropDrawable(
                        density = density,
                        customAccentEnabled = customAccentEnabled,
                        primaryAccentColor = primaryAccentColor,
                        secondaryAccentColor = secondaryAccentColor
                    )
                }
                isFloraEterea -> {
                    drawer.background = buildFloraEtereaDrawerBackdropDrawable(
                        density = density,
                        customAccentEnabled = customAccentEnabled,
                        primaryAccentColor = primaryAccentColor,
                        secondaryAccentColor = secondaryAccentColor
                    )
                }
                isKintsugiLunar -> {
                    drawer.background = buildKintsugiLunarDrawerBackdropDrawable(
                        density = density,
                        customAccentEnabled = customAccentEnabled,
                        primaryAccentColor = primaryAccentColor,
                        secondaryAccentColor = secondaryAccentColor
                    )
                }
                isRelojoariaAstral -> {
                    drawer.background = buildRelojoariaAstralDrawerBackdropDrawable(
                        density = density,
                        customAccentEnabled = customAccentEnabled,
                        primaryAccentColor = primaryAccentColor,
                        secondaryAccentColor = secondaryAccentColor
                    )
                }
                isMaya -> {
                    drawer.background = buildMayaDrawerBackdropDrawable(
                        density = density,
                        customAccentEnabled = customAccentEnabled,
                        primaryAccentColor = primaryAccentColor,
                        secondaryAccentColor = secondaryAccentColor
                    )
                }
                usesGlassBackdrop -> {
                    drawer.background = buildLunaDrawerBackdropDrawable(
                        density = density,
                        isIris = isIris,
                        customAccentEnabled = customAccentEnabled,
                        primaryAccentColor = primaryAccentColor,
                        secondaryAccentColor = secondaryAccentColor
                    )
                }
                else -> {
                    drawer.background = buildDefaultDrawerBackdropDrawable(
                        density = density,
                        customAccentEnabled = customAccentEnabled,
                        primaryAccentColor = primaryAccentColor,
                        secondaryAccentColor = secondaryAccentColor,
                        panelOpacityPercent = panelOpacityPercent
                    )
                }
            }
            drawer.setPadding(padH, padV, padH, padV)

            val lp = drawer.layoutParams as? ConstraintLayout.LayoutParams
            if (lp != null) {
                if (isLeft) {
                    lp.marginStart = marginPx
                } else {
                    lp.marginEnd = marginPx
                }
                drawer.layoutParams = lp
            }
        }

        if (isHagalel) {
            lunaTopDrawerHaloDrawable = null
            lunaTopDrawerPanelDrawable = null
            topSideDrawer.background = buildHagalelDrawerBackdropDrawable(
                density = density,
                customAccentEnabled = customAccentEnabled,
                primaryAccentColor = primaryAccentColor
            )
            topSideDrawer.setPadding(padV, padH, padV, padH)
        } else if (isKintsugiLunar) {
            lunaTopDrawerHaloDrawable = null
            lunaTopDrawerPanelDrawable = null
            topSideDrawer.background = buildKintsugiLunarDrawerBackdropDrawable(
                density = density,
                customAccentEnabled = customAccentEnabled,
                primaryAccentColor = primaryAccentColor,
                secondaryAccentColor = secondaryAccentColor
            )
            topSideDrawer.setPadding(padV, padH, padV, padH)
        } else if (isRelojoariaAstral) {
            lunaTopDrawerHaloDrawable = null
            lunaTopDrawerPanelDrawable = null
            topSideDrawer.background = buildRelojoariaAstralDrawerBackdropDrawable(
                density = density,
                customAccentEnabled = customAccentEnabled,
                primaryAccentColor = primaryAccentColor,
                secondaryAccentColor = secondaryAccentColor
            )
            topSideDrawer.setPadding(padV, padH, padV, padH)
        } else if (isAuraQuartz) {
            val layered = buildAuraQuartzDrawerBackdropDrawable(
                density = density,
                customAccentEnabled = customAccentEnabled,
                primaryAccentColor = primaryAccentColor,
                secondaryAccentColor = secondaryAccentColor
            )
            lunaTopDrawerHaloDrawable = layered.getDrawable(0) as? GradientDrawable
            lunaTopDrawerPanelDrawable = layered.getDrawable(1) as? GradientDrawable
            topSideDrawer.background = layered
            topSideDrawer.setPadding(padV, padH, padV, padH)
        } else if (isFloraEterea) {
            val layered = buildFloraEtereaDrawerBackdropDrawable(
                density = density,
                customAccentEnabled = customAccentEnabled,
                primaryAccentColor = primaryAccentColor,
                secondaryAccentColor = secondaryAccentColor
            )
            lunaTopDrawerHaloDrawable = layered.getDrawable(0) as? GradientDrawable
            lunaTopDrawerPanelDrawable = layered.getDrawable(1) as? GradientDrawable
            topSideDrawer.background = layered
            topSideDrawer.setPadding(padV, padH, padV, padH)
        } else if (isMaya) {
            val layered = buildMayaDrawerBackdropDrawable(
                density = density,
                customAccentEnabled = customAccentEnabled,
                primaryAccentColor = primaryAccentColor,
                secondaryAccentColor = secondaryAccentColor
            )
            lunaTopDrawerHaloDrawable = layered.getDrawable(0) as? GradientDrawable
            lunaTopDrawerPanelDrawable = layered.getDrawable(1) as? GradientDrawable
            topSideDrawer.background = layered
            topSideDrawer.setPadding(padV, padH, padV, padH)
        } else if (usesGlassBackdrop) {
            val layered = buildLunaDrawerBackdropDrawable(
                density = density,
                isIris = isIris,
                customAccentEnabled = customAccentEnabled,
                primaryAccentColor = primaryAccentColor,
                secondaryAccentColor = secondaryAccentColor
            )
            lunaTopDrawerHaloDrawable = layered.getDrawable(0) as? GradientDrawable
            lunaTopDrawerPanelDrawable = layered.getDrawable(1) as? GradientDrawable
            topSideDrawer.background = layered
            topSideDrawer.setPadding(padV, padH, padV, padH)
        } else {
            lunaTopDrawerHaloDrawable = null
            lunaTopDrawerPanelDrawable = null
            topSideDrawer.background = buildDefaultDrawerBackdropDrawable(
                density = density,
                customAccentEnabled = customAccentEnabled,
                primaryAccentColor = primaryAccentColor,
                secondaryAccentColor = secondaryAccentColor,
                panelOpacityPercent = panelOpacityPercent
            )
            topSideDrawer.setPadding(padV, padH, padV, padH)
        }
    }

    private fun updateThemeButtonPulse(
        isLuna: Boolean,
        isIris: Boolean = false,
        isMaya: Boolean = false,
        isHagalel: Boolean = false,
        isAuraQuartz: Boolean = false,
        isFloraEterea: Boolean = false,
        isKintsugiLunar: Boolean = false,
        isRelojoariaAstral: Boolean = false,
        usesCornerOrbitalButton: Boolean = isLuna,
        customAccentEnabled: Boolean = false,
        primaryAccentColor: Int = Color.parseColor("#22D3EE"),
        secondaryAccentColor: Int = Color.parseColor("#F59E0B")
    ) {
        val animScale = try {
            Settings.Global.getFloat(
                contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            )
        } catch (_: Exception) {
            1f
        }
        val sysAnimatorsEnabled = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ValueAnimator.areAnimatorsEnabled()
        } else {
            true
        }
        val reducedMotion = animScale <= 0f || !sysAnimatorsEnabled

        hudButtonPulseAnimator?.cancel()
        hudButtonPulseAnimator = null

        btnLunaOrbitalCore.scaleX = 1f
        btnLunaOrbitalCore.scaleY = 1f
        btnLunaOrbitalCore.alpha = 1f

        if (isHagalel || isKintsugiLunar || isRelojoariaAstral || (!usesCornerOrbitalButton && !isIris && !isMaya && !isAuraQuartz && !isFloraEterea) || reducedMotion) {
            return
        }

        val density = resources.displayMetrics.density
        val strokePx = (1.2f * density).toInt().coerceAtLeast(1)
        val haloStrokePx = (2.4f * density).toInt().coerceAtLeast(1)
        val periodMs = 5400L

        val orbBaseColor = when {
            customAccentEnabled -> primaryAccentColor
            isLuna -> Color.parseColor("#00E5FF")
            isMaya -> Color.parseColor("#F5B942")
            isAuraQuartz -> Color.parseColor("#F4A2B8")
            isFloraEterea -> Color.parseColor("#00F59B")
            else -> Color.parseColor("#22D3EE")
        }
        val orbSweepColor = when {
            customAccentEnabled -> secondaryAccentColor
            isLuna -> Color.parseColor("#8B5CF6")
            isMaya -> Color.parseColor("#38BDF8")
            isIris -> Color.parseColor("#8B5CF6")
            isAuraQuartz -> Color.parseColor("#E0AAFF")
            isFloraEterea -> Color.parseColor("#FF8A7A")
            else -> Color.parseColor("#F59E0B")
        }

        hudButtonPulseAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = periodMs
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.RESTART
            interpolator = LinearInterpolator()
            addUpdateListener { anim ->
                val phase = anim.animatedValue as Float
                val wave = 0.5f - 0.5f * cos(phase * (2f * PI.toFloat()))
                val strokeAlpha = (110 + (95 * wave).toInt()).coerceIn(0, 255)
                val baseR = Color.red(orbBaseColor)
                val baseG = Color.green(orbBaseColor)
                val baseB = Color.blue(orbBaseColor)
                val sweepR = Color.red(orbSweepColor)
                val sweepG = Color.green(orbSweepColor)
                val sweepB = Color.blue(orbSweepColor)
                val r = (baseR + ((sweepR - baseR) * wave * 0.65f)).toInt()
                val g = (baseG + ((sweepG - baseG) * wave * 0.65f)).toInt()
                val b = (baseB + ((sweepB - baseB) * wave * 0.65f)).toInt()

                if (usesCornerOrbitalButton) {
                    val orbScale = 0.985f + 0.039f * wave
                    btnLunaOrbitalCore.scaleX = orbScale
                    btnLunaOrbitalCore.scaleY = orbScale
                    btnLunaOrbitalCore.alpha = 0.80f + 0.20f * wave
                    lunaOrbitalDrawable?.setStroke(strokePx, Color.argb(strokeAlpha, r, g, b))
                }

                if (isTopDrawerOpen) {
                    val panelStrokeAlpha = (92 + (84 * wave).toInt()).coerceIn(0, 255)
                    val haloAlpha = (36 + (48 * wave).toInt()).coerceIn(0, 255)
                    lunaTopDrawerPanelDrawable?.setStroke(strokePx, Color.argb(panelStrokeAlpha, r, g, b))
                    lunaTopDrawerHaloDrawable?.setStroke(haloStrokePx, Color.argb(haloAlpha, sweepR, sweepG, sweepB))
                }
            }
            start()
        }
    }

    private fun openSettingsScreen() {
        hideCoreDashboard()
        startActivity(Intent(this, LauncherSettingsActivity::class.java))
        HilmTransitionAnimator.applyActivityEnterTransition(
            this,
            app.shortcutStorage.getTransitionConfig()
        )
    }

    private fun executeGestureAction(action: String) {
        when (app.shortcutStorage.normalizeGestureAction(action)) {
            ShortcutStorage.ACTION_COMMAND_HUD -> openAppDrawer(targetSlot = null, focusCommandBar = true)
            ShortcutStorage.ACTION_APP_DRAWER -> openAppDrawer(targetSlot = null, focusCommandBar = false)
            ShortcutStorage.ACTION_NOTIFICATIONS -> expandNotificationShade()
            ShortcutStorage.ACTION_EDIT_MODE -> toggleEditMode(!isEditMode)
            ShortcutStorage.ACTION_SETTINGS -> openSettingsScreen()
            ShortcutStorage.ACTION_TOP_DRAWER -> setTopDrawerOpen(open = !isTopDrawerOpen)
            ShortcutStorage.ACTION_CAMERA -> openCameraShortcut()
            ShortcutStorage.ACTION_LOCK_SCREEN -> lockScreenWithAccessibility()
            ShortcutStorage.ACTION_NONE -> Unit
        }
    }

    private fun openCameraShortcut() {
        val candidates = listOf(
            Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA),
            Intent(MediaStore.ACTION_IMAGE_CAPTURE)
        )
        for (candidate in candidates) {
            try {
                if (candidate.resolveActivity(packageManager) != null) {
                    startActivity(candidate)
                    return
                }
            } catch (_: Exception) {
                // Ignore & try next intent
            }
        }
        Toast.makeText(this, R.string.camera_unavailable_toast, Toast.LENGTH_SHORT).show()
    }

    private fun setTopDrawerOpen(open: Boolean, animate: Boolean = true) {
        isTopDrawerOpen = open
        val baseConfig = app.shortcutStorage.getTransitionConfig()
        val effectiveConfig = if (animate) baseConfig else baseConfig.copy(enabled = false)
        val topPositions = listOf(
            SlotPosition.TOP_1,
            SlotPosition.TOP_2,
            SlotPosition.TOP_3,
            SlotPosition.TOP_4,
            SlotPosition.TOP_5
        )
        HilmTransitionAnimator.animateTopDrawer(
            drawer = topSideDrawer,
            open = open,
            config = effectiveConfig
        )
        if (open && animate) {
            topPositions.forEachIndexed { idx, pos ->
                dockViews[pos]?.getPortalOriginView()?.let { iconView ->
                    HilmTransitionAnimator.animateIconEntrance(iconView, idx, effectiveConfig)
                }
            }
        } else if (!open) {
            topPositions.forEach { pos ->
                dockViews[pos]?.getPortalOriginView()?.let { iconView ->
                    HilmTransitionAnimator.cancelRunning(iconView)
                    iconView.alpha = 1f
                    iconView.scaleX = 1f
                    iconView.scaleY = 1f
                    iconView.translationX = 0f
                    iconView.translationY = 0f
                    iconView.rotation = 0f
                    iconView.clipBounds = null
                }
            }
        }
    }

    private fun setSideDrawerOpen(isLeft: Boolean, open: Boolean, animate: Boolean = true) {
        if (isLeft) isLeftDrawerOpen = open else isRightDrawerOpen = open
        val drawer = if (isLeft) leftSideDrawer else rightSideDrawer
        val baseConfig = app.shortcutStorage.getTransitionConfig()
        val effectiveConfig = if (animate) baseConfig else baseConfig.copy(enabled = false)
        HilmTransitionAnimator.animateSideDrawer(
            drawer = drawer,
            isLeft = isLeft,
            open = open,
            config = effectiveConfig
        )
        if (open && animate) {
            val wingPositions = if (isLeft) {
                listOf(
                    SlotPosition.LEFT_1,
                    SlotPosition.LEFT_2,
                    SlotPosition.LEFT_3,
                    SlotPosition.LEFT_4,
                    SlotPosition.LEFT_5
                )
            } else {
                listOf(
                    SlotPosition.RIGHT_1,
                    SlotPosition.RIGHT_2,
                    SlotPosition.RIGHT_3,
                    SlotPosition.RIGHT_4,
                    SlotPosition.RIGHT_5
                )
            }
            wingPositions.forEachIndexed { idx, pos ->
                dockViews[pos]?.getPortalOriginView()?.let { iconView ->
                    HilmTransitionAnimator.animateIconEntrance(iconView, idx, effectiveConfig)
                }
            }
        }
    }

    @SuppressLint("WrongConstant")
    private fun expandNotificationShade() {
        try {
            val statusBarService = getSystemService("statusbar") ?: return
            val statusBarManager = Class.forName("android.app.StatusBarManager")
            val method = statusBarManager.getMethod("expandNotificationsPanel")
            method.invoke(statusBarService)
        } catch (_: Exception) {
            // Some OEMs restrict programmatic expansion on non-system signatures
        }
    }

    private fun handleSlotDrag(targetPosition: SlotPosition, event: DragEvent): Boolean {
        return when (event.action) {
            DragEvent.ACTION_DRAG_STARTED -> event.localState is SlotPosition
            DragEvent.ACTION_DROP -> {
                val sourcePosition = event.localState as? SlotPosition ?: return false
                if (sourcePosition != targetPosition) {
                    slots = app.shortcutStorage.swapSlots(sourcePosition, targetPosition)
                    renderAllSlots()
                }
                true
            }
            else -> true
        }
    }

    private fun handleSlotTap(position: SlotPosition) {
        if (isEditMode) {
            val pending = pendingSwapSource
            if (pending == null) {
                pendingSwapSource = position
                Toast.makeText(
                    this,
                    R.string.edit_mode_tap_another_slot,
                    Toast.LENGTH_SHORT
                ).show()
            } else if (pending == position) {
                pendingSwapSource = null
                showSlotOptionsDialog(position)
            } else {
                slots = app.shortcutStorage.swapSlots(pending, position)
                pendingSwapSource = null
                renderAllSlots()
            }
            return
        }

        val slot = slots[position]
        if (slot != null && slot.isFolder) {
            openFolderModal(position, slot)
            return
        }
        if (slot == null || slot.isEmpty || slot.packageName == null) {
            openAppDrawer(targetSlot = position)
            return
        }

        launchAppWithPortal(
            packageName = slot.packageName,
            activityName = slot.activityName,
            dockView = dockViews[position],
            customIconUri = slot.customIconUri
        )
    }

    private fun launchAppWithPortal(
        packageName: String,
        activityName: String?,
        dockView: HudDockSlotView?,
        customIconUri: String? = null
    ) {
        if (isPortalLaunching) return
        isPortalLaunching = true

        val originView: View? = dockView?.getPortalOriginView()
        val originDrawable = dockView?.getPortalIconDrawable()
            ?: app.iconPackManager.resolveCustomUriDrawable(customIconUri)

        val transitionConfig = app.shortcutStorage.getTransitionConfig()
        dockView?.triggerPortalLaunchReaction(transitionConfig)
        hilmPortalOverlay.playLaunchTransition(
            originView = originView,
            iconDrawable = originDrawable,
            config = transitionConfig,
            onLaunch = {
                val options = HilmPortalOverlayView.buildLaunchActivityOptions(
                    this,
                    originView,
                    transitionConfig
                )
                val launched = app.appRepository.launchApp(
                    packageName = packageName,
                    activityName = activityName,
                    launchOptions = options,
                    callerContext = this
                )
                if (launched) {
                    app.shortcutStorage.recordRecentPackage(packageName)
                    app.shortcutStorage.recordTimeLaunch(packageName)
                } else {
                    isPortalLaunching = false
                    Toast.makeText(this, R.string.app_not_found_toast, Toast.LENGTH_SHORT).show()
                }
            },
            onFinished = {
                isPortalLaunching = false
            }
        )
    }

    private fun openFolderModal(position: SlotPosition, slot: ShortcutSlot) {
        val density = resources.displayMetrics.density
        val appByComponent = installedApps.associateBy { "${it.packageName}/${it.activityName}" }
        val appByPackage = installedApps.associateBy { it.packageName }
        val resolvedApps = slot.folderItems.mapNotNull { item ->
            val key = "${item.packageName}/${item.activityName.orEmpty()}"
            appByComponent[key] ?: appByPackage[item.packageName]
        }
        if (resolvedApps.isEmpty()) {
            slots = app.shortcutStorage.clearSlot(position)
            renderAllSlots()
            return
        }

        val folderTitle = slot.customLabel?.takeIf { it.isNotBlank() }
            ?: getString(R.string.folder_default_name)
        val stealth = isStealthLowPowerMode
        val activeTheme = app.shortcutStorage.getLauncherTheme()
        val isHagalelFolder = activeTheme == ShortcutStorage.THEME_HAGALEL
        val primaryAccent = when {
            app.shortcutStorage.isHudCustomAccentEnabled() -> app.shortcutStorage.parseColorSafe(
                app.shortcutStorage.getHudPrimaryAccentHex(),
                Color.parseColor("#22D3EE")
            )
            activeTheme == ShortcutStorage.THEME_LUNA -> ContextCompat.getColor(this, R.color.luna_cyan)
            activeTheme == ShortcutStorage.THEME_MAYA -> ContextCompat.getColor(this, R.color.maya_gold_honey)
            activeTheme == ShortcutStorage.THEME_IRIS -> ContextCompat.getColor(this, R.color.iris_cyan)
            isHagalelFolder -> ContextCompat.getColor(this, R.color.hagalel_ember_orange)
            activeTheme == ShortcutStorage.THEME_AURA_QUARTZ -> ContextCompat.getColor(this, R.color.aura_quartz_rose_gold)
            activeTheme == ShortcutStorage.THEME_FLORA_ETEREA -> ContextCompat.getColor(this, R.color.flora_emerald_glow)
            activeTheme == ShortcutStorage.THEME_KINTSUGI_LUNAR -> ContextCompat.getColor(this, R.color.kintsugi_liquid_gold)
            activeTheme == ShortcutStorage.THEME_RELOJOARIA_ASTRAL -> ContextCompat.getColor(this, R.color.relojoaria_champagne_gold)
            else -> ContextCompat.getColor(this, R.color.hud_cyan)
        }
        val badgesEnabled = app.shortcutStorage.isNotificationBadgesEnabled()
        val counts: Map<String, Int> = if (badgesEnabled) {
            resolvedApps.asSequence()
                .map { it.packageName }
                .distinct()
                .associateWith { pkg -> HilmNotificationHub.getCountForPackage(pkg) }
        } else {
            emptyMap()
        }

        lateinit var dialog: AlertDialog
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (16f * density).toInt()
            setPadding(pad, pad, pad, pad)
            background = GradientDrawable().apply {
                setColor(
                    when (activeTheme) {
                        ShortcutStorage.THEME_IRIS -> Color.parseColor("#EB050C1D")
                        ShortcutStorage.THEME_HAGALEL -> Color.parseColor("#F20D0E12")
                        ShortcutStorage.THEME_AURA_QUARTZ -> Color.parseColor("#EE160D18")
                        ShortcutStorage.THEME_FLORA_ETEREA -> Color.parseColor("#EE071410")
                        ShortcutStorage.THEME_KINTSUGI_LUNAR -> Color.parseColor("#F2111114")
                        ShortcutStorage.THEME_RELOJOARIA_ASTRAL -> Color.parseColor("#F20B132B")
                        else -> Color.parseColor("#F00A111D")
                    }
                )
                cornerRadius = when (activeTheme) {
                    ShortcutStorage.THEME_HAGALEL -> 4f * density
                    ShortcutStorage.THEME_KINTSUGI_LUNAR -> 6f * density
                    ShortcutStorage.THEME_RELOJOARIA_ASTRAL -> 8f * density
                    ShortcutStorage.THEME_FLORA_ETEREA -> 20f * density
                    else -> 18f * density
                }
                setStroke((1.3f * density).toInt().coerceAtLeast(1), primaryAccent)
            }
        }

        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titleTv = TextView(this).apply {
            text = folderTitle
            textSize = 16f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(primaryAccent)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val countTv = TextView(this).apply {
            text = getString(R.string.folder_count_format, resolvedApps.size)
            textSize = 11.5f
            setTextColor(Color.parseColor("#94A3B8"))
        }
        headerRow.addView(titleTv)
        headerRow.addView(countTv)
        root.addView(headerRow)

        val grid = GridLayout(this).apply {
            columnCount = 3
            clipChildren = false
            clipToPadding = false
            val lp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            lp.topMargin = (12f * density).toInt()
            layoutParams = lp
        }

        val folderTouchSlop = ViewConfiguration.get(this).scaledTouchSlop.toFloat()
        val folderTransitionConfig = app.shortcutStorage.getTransitionConfig()
        val folderEffectivePackId = when (activeTheme) {
            ShortcutStorage.THEME_DEFAULT -> app.shortcutStorage.getSelectedIconPackId()
            ShortcutStorage.THEME_HAGALEL -> IconPackInfo.STYLE_HAGALEL_CARBON_STENCIL
            ShortcutStorage.THEME_AURA_QUARTZ -> IconPackInfo.STYLE_AURA_QUARTZ
            ShortcutStorage.THEME_FLORA_ETEREA -> IconPackInfo.STYLE_FLORA_BIOLUMINESCENT
            ShortcutStorage.THEME_KINTSUGI_LUNAR -> IconPackInfo.STYLE_KINTSUGI_LUNAR
            ShortcutStorage.THEME_RELOJOARIA_ASTRAL -> IconPackInfo.STYLE_ASTRAL_HOROLOGY
            else -> ""
        }
        var folderLaunchTriggered = false

        resolvedApps.forEach { folderApp ->
            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                clipChildren = false
                clipToPadding = false
                val pad = (8f * density).toInt()
                setPadding(pad, pad, pad, pad)
                layoutParams = GridLayout.LayoutParams().apply {
                    width = 0
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                }
            }
            val iconFrame = ElectricIconTouchFrame(this).apply {
                val box = (52f * density).toInt()
                layoutParams = LinearLayout.LayoutParams(box, box)
                setTouchPaletteForIconPack(folderEffectivePackId)
                stealthLowPowerMode = stealth
            }
            val iv = ImageView(this).apply {
                val sz = (46f * density).toInt()
                layoutParams = FrameLayout.LayoutParams(sz, sz, Gravity.CENTER)
                setImageDrawable(folderApp.icon)
            }
            iconFrame.addView(iv)
            iconFrame.setIconTarget(iv)
            val appBadgeCount = counts[folderApp.packageName] ?: 0
            if (appBadgeCount > 0) {
                val badgeTv = TextView(this).apply {
                    text = if (appBadgeCount > 99) "99+" else appBadgeCount.toString()
                    textSize = 9.5f
                    setTypeface(null, android.graphics.Typeface.BOLD)
                    setTextColor(Color.WHITE)
                    gravity = Gravity.CENTER
                    setPadding((4f * density).toInt(), 0, (4f * density).toInt(), 0)
                    background = GradientDrawable().apply {
                        setColor(if (stealth) StealthVisualPalette.COLOR_OLED_BLACK else Color.rgb(10, 18, 32))
                        cornerRadius = 8f * density
                        setStroke(
                            density.toInt().coerceAtLeast(1),
                            if (stealth) StealthVisualPalette.COLOR_STEALTH_CYAN else primaryAccent
                        )
                    }
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        (16f * density).toInt(),
                        Gravity.TOP or Gravity.END
                    )
                }
                iconFrame.addView(badgeTv)
            }
            val lbl = TextView(this).apply {
                text = folderApp.label
                textSize = 11.5f
                setTextColor(if (stealth) Color.parseColor("#CBD5E1") else Color.parseColor("#F1F5F9"))
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                val lp = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
                lp.topMargin = (5f * density).toInt()
                layoutParams = lp
            }
            cell.addView(iconFrame)
            cell.addView(lbl)

            cell.setOnTouchListener { v, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                        iconFrame.startPressCharge()
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (iconFrame.isPressCharging &&
                            (event.x < -folderTouchSlop || event.x > v.width + folderTouchSlop ||
                                event.y < -folderTouchSlop || event.y > v.height + folderTouchSlop)
                        ) {
                            iconFrame.cancelPressSmoothly()
                        }
                    }
                    MotionEvent.ACTION_CANCEL -> {
                        iconFrame.cancelPressSmoothly()
                    }
                    MotionEvent.ACTION_UP -> {
                        v.post {
                            if (!iconFrame.isOverloading && iconFrame.isPressCharging) {
                                iconFrame.cancelPressSmoothly()
                            }
                        }
                    }
                }
                false
            }
            cell.setOnClickListener {
                if (folderLaunchTriggered) return@setOnClickListener
                folderLaunchTriggered = true
                val folderDelayMs = if (stealth) 70L else 120L
                iconFrame.triggerOverloadLaunch(launchDelayMs = folderDelayMs) {
                    val options = HilmPortalOverlayView.buildGridPortalLaunchOptions(
                        this,
                        iconFrame,
                        folderTransitionConfig,
                        stealth
                    )
                    val ok = app.appRepository.launchApp(
                        packageName = folderApp.packageName,
                        activityName = folderApp.activityName,
                        launchOptions = options,
                        callerContext = this
                    )
                    if (ok) {
                        app.shortcutStorage.recordRecentPackage(folderApp.packageName)
                        app.shortcutStorage.recordTimeLaunch(folderApp.packageName)
                    } else {
                        Toast.makeText(this, R.string.app_not_found_toast, Toast.LENGTH_SHORT).show()
                    }
                    iconFrame.postDelayed({
                        if (dialog.isShowing) {
                            dialog.dismiss()
                        }
                    }, 45L)
                }
            }
            cell.setOnLongClickListener {
                iconFrame.cancelPressSmoothly()
                dialog.dismiss()
                slots = app.shortcutStorage.removeAppFromFolder(
                    position = position,
                    packageName = folderApp.packageName,
                    activityName = folderApp.activityName
                )
                renderAllSlots()
                Toast.makeText(
                    this,
                    getString(R.string.folder_app_removed_format, folderApp.label),
                    Toast.LENGTH_SHORT
                ).show()
                true
            }
            grid.addView(cell)
        }

        val scroll = ScrollView(this).apply {
            addView(grid)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        root.addView(scroll)

        val footerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            val lp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            lp.topMargin = (14f * density).toInt()
            layoutParams = lp
        }
        fun addFooterBtn(label: String, tint: Int, onClick: () -> Unit) {
            val btn = Button(this).apply {
                text = label
                isAllCaps = false
                textSize = 11.5f
                setTextColor(tint)
                backgroundTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#13233A"))
                minHeight = (38f * density).toInt()
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = (4f * density).toInt()
                }
                setOnClickListener { onClick() }
            }
            footerRow.addView(btn)
        }
        addFooterBtn(getString(R.string.folder_add_app_btn), primaryAccent) {
            dialog.dismiss()
            openAppDrawer(targetSlot = null, folderAddTarget = position)
        }
        addFooterBtn(getString(R.string.rename_btn), Color.parseColor("#F1F5F9")) {
            dialog.dismiss()
            showRenameSlotDialog(position, folderTitle)
        }
        addFooterBtn(getString(R.string.options_btn), Color.parseColor("#F59E0B")) {
            dialog.dismiss()
            showSlotOptionsDialog(position)
        }
        root.addView(footerRow)

        dialog = AlertDialog.Builder(this)
            .setView(root)
            .create()
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.show()
    }

    private fun showSlotOptionsDialog(position: SlotPosition) {
        val slot = slots[position]
        val isFolder = slot != null && slot.isFolder
        val hasSingleApp = slot != null && !slot.isEmpty && !isFolder && !slot.packageName.isNullOrBlank()

        val labels = mutableListOf<String>()
        val actions = mutableListOf<() -> Unit>()

        if (isFolder && slot != null) {
            labels.add(getString(R.string.folder_open_count_format, slot.folderItems.size))
            actions.add { openFolderModal(position, slot) }
            labels.add(getString(R.string.folder_add_app_action))
            actions.add { openAppDrawer(targetSlot = null, folderAddTarget = position) }
            labels.add(getString(R.string.folder_rename_action))
            actions.add { showRenameSlotDialog(position, slot.customLabel.orEmpty()) }
            labels.add(getString(R.string.folder_dissolve_action))
            actions.add {
                slots = app.shortcutStorage.dissolveFolder(position)
                renderAllSlots()
            }
            labels.add(getString(R.string.folder_remove_home_action))
            actions.add {
                slots = app.shortcutStorage.clearSlot(position)
                renderAllSlots()
            }
        } else {
            if (hasSingleApp && slot != null && slot.packageName != null) {
                if (app.shortcutStorage.isNotificationBadgesEnabled()) {
                    val activeNotifs = HilmNotificationHub.getNotificationsForPackage(slot.packageName).take(2)
                    activeNotifs.forEach { notif ->
                        val preview = buildString {
                            if (notif.title.isNotBlank()) append(notif.title)
                            if (notif.text.isNotBlank()) {
                                if (isNotEmpty()) append(": ")
                                append(notif.text)
                            }
                        }.ifBlank { getString(R.string.notification_active_fallback) }.let {
                            if (it.length > 42) "${it.take(42)}…" else it
                        }
                        labels.add("🔔 $preview")
                        actions.add {
                            try {
                                if (notif.contentIntent != null) {
                                    notif.contentIntent.send()
                                } else {
                                    app.appRepository.launchApp(slot.packageName, slot.activityName)
                                }
                            } catch (_: Exception) {
                                app.appRepository.launchApp(slot.packageName, slot.activityName)
                            }
                        }
                    }
                    if (activeNotifs.isNotEmpty()) {
                        labels.add(getString(R.string.slot_clear_notifications_action))
                        actions.add {
                            HilmNotificationHub.dismissPackageNotifications(slot.packageName)
                        }
                    }
                }

                val appShortcuts = app.appRepository.loadAppShortcuts(slot.packageName)
                appShortcuts.forEach { sc ->
                    labels.add("⚡ ${sc.shortLabel}")
                    actions.add {
                        if (!app.appRepository.launchAppShortcut(sc)) {
                            Toast.makeText(this, R.string.shortcut_unavailable_toast, Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }

            labels.add(getString(R.string.slot_select_app_action))
            actions.add { openAppDrawer(targetSlot = position) }

            if (hasSingleApp) {
                labels.add(getString(R.string.folder_convert_action))
                actions.add { openAppDrawer(targetSlot = null, folderAddTarget = position) }
                labels.add(getString(R.string.slot_rename_action))
                actions.add { showRenameSlotDialog(position, slot?.customLabel.orEmpty()) }
                labels.add(getString(R.string.slot_custom_icon_action))
                actions.add {
                    pendingCustomIconTarget = position
                    pickCustomIconLauncher.launch(arrayOf("image/*"))
                }
                labels.add(getString(R.string.slot_remove_home_action))
                actions.add {
                    slots = app.shortcutStorage.clearSlot(position)
                    renderAllSlots()
                }
            } else {
                labels.add(getString(R.string.folder_create_action))
                actions.add { openAppDrawer(targetSlot = null, folderAddTarget = position) }
            }
        }

        labels.add(
            getString(
                if (isEditMode) R.string.edit_mode_exit_action else R.string.edit_mode_reorganize_action
            )
        )
        actions.add { toggleEditMode(!isEditMode) }
        labels.add(getString(R.string.manage_icon_packs_action))
        actions.add {
            startActivity(Intent(this, IconPackManagerActivity::class.java))
            HilmTransitionAnimator.applyActivityEnterTransition(
                this,
                app.shortcutStorage.getTransitionConfig()
            )
        }

        AlertDialog.Builder(this)
            .setTitle(
                if (isFolder) {
                    slot?.customLabel ?: getString(R.string.folder_default_name)
                } else {
                    getString(R.string.slot_manage_title)
                }
            )
            .setItems(labels.toTypedArray()) { _, which ->
                actions.getOrNull(which)?.invoke()
            }
            .show()
    }

    private fun showRenameSlotDialog(position: SlotPosition, currentLabel: String) {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
            hint = getString(R.string.rename_slot_hint)
            setText(currentLabel)
            setSelection(text.length)
            val pad = (18 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 2, pad, pad / 2)
        }

        AlertDialog.Builder(this)
            .setTitle(R.string.rename_slot_title)
            .setView(input)
            .setPositiveButton(R.string.save_btn) { _, _ ->
                slots = app.shortcutStorage.renameSlot(position, input.text.toString())
                renderAllSlots()
            }
            .setNegativeButton(R.string.cancel_btn, null)
            .show()
    }

    private fun openAppDrawer(
        targetSlot: SlotPosition?,
        focusCommandBar: Boolean = false,
        folderAddTarget: SlotPosition? = null,
        initialShowHiddenOnly: Boolean = false
    ) {
        hideCoreDashboard()
        val title = when {
            folderAddTarget != null -> getString(R.string.drawer_title_add_to_folder)
            targetSlot != null -> getString(R.string.drawer_title_choose_for_slot)
            else -> getString(R.string.command_hud_title)
        }

        val byPkg = installedApps.associateBy { it.packageName }
        val recentApps = app.shortcutStorage.getRecentPackages().mapNotNull { byPkg[it] }

        val transitionConfig = app.shortcutStorage.getTransitionConfig()
        val isPickMode = targetSlot != null || folderAddTarget != null
        if (::dockCenterDrawer.isInitialized && !isPickMode) {
            dockCenterDrawer.animatePortalOpen()
        }
        val sheet = AppDrawerBottomSheet(
            title = title,
            apps = installedApps,
            recentApps = recentApps,
            isLaunchMode = !isPickMode,
            focusCommandBar = focusCommandBar && !isPickMode,
            transitionConfig = transitionConfig,
            onSelectApp = { selectedApp, anchorView ->
                when {
                    folderAddTarget != null -> {
                        slots = app.shortcutStorage.addAppToFolder(
                            position = folderAddTarget,
                            packageName = selectedApp.packageName,
                            activityName = selectedApp.activityName
                        )
                        renderAllSlots()
                    }
                    targetSlot != null -> {
                        slots = app.shortcutStorage.assignSlot(
                            position = targetSlot,
                            packageName = selectedApp.packageName,
                            activityName = selectedApp.activityName
                        )
                        renderAllSlots()
                    }
                    else -> {
                        val options = HilmPortalOverlayView.buildGridPortalLaunchOptions(
                            this,
                            anchorView,
                            transitionConfig,
                            isStealthLowPowerMode
                        )
                        if (app.appRepository.launchApp(
                                packageName = selectedApp.packageName,
                                activityName = selectedApp.activityName,
                                launchOptions = options,
                                callerContext = this
                            )
                        ) {
                            app.shortcutStorage.recordRecentPackage(selectedApp.packageName)
                        } else {
                            Toast.makeText(this, R.string.app_not_found_toast, Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            },
            onPinShortcut = { selectedApp ->
                val firstEmpty = SlotPosition.values().firstOrNull { pos ->
                    !pos.isPlate && (slots[pos]?.isEmpty != false)
                }
                if (firstEmpty != null) {
                    slots = app.shortcutStorage.assignSlot(
                        position = firstEmpty,
                        packageName = selectedApp.packageName,
                        activityName = selectedApp.activityName
                    )
                    renderAllSlots()
                    if (firstEmpty.isTopDrawer) setTopDrawerOpen(open = true)
                    if (firstEmpty.isLeftDrawer) setSideDrawerOpen(isLeft = true, open = true)
                    if (firstEmpty.isRightDrawer) setSideDrawerOpen(isLeft = false, open = true)
                } else {
                    Toast.makeText(
                        this,
                        R.string.all_slots_occupied_toast,
                        Toast.LENGTH_SHORT
                    ).show()
                }
            },
            onCommandAction = { actionId ->
                executeCommandAction(actionId)
            },
            initialShowHiddenOnly = initialShowHiddenOnly,
            onHiddenAppsChanged = {
                renderNotificationTelemetry()
            },
            onDrawerClosed = {
                if (!isPickMode && ::dockCenterDrawer.isInitialized) {
                    dockCenterDrawer.animatePortalClose()
                }
            }
        )
        sheet.show(supportFragmentManager, "AppDrawerBottomSheet")
    }

    private fun executeCommandAction(actionId: HilmCommandActionId) {
        when (actionId) {
            HilmCommandActionId.LAUNCHER_SETTINGS,
            HilmCommandActionId.LAUNCHER_THEMES,
            HilmCommandActionId.LAUNCHER_KEYBOARD -> openSettingsScreen()
            HilmCommandActionId.ICON_PACKS -> {
                startActivity(Intent(this, IconPackManagerActivity::class.java))
                HilmTransitionAnimator.applyActivityEnterTransition(
                    this,
                    app.shortcutStorage.getTransitionConfig()
                )
            }
            HilmCommandActionId.EDIT_MODE -> toggleEditMode(!isEditMode)
            HilmCommandActionId.TORCH -> toggleTorch()
            HilmCommandActionId.LOCK_SCREEN -> lockScreenWithAccessibility()
            HilmCommandActionId.NOTIFICATIONS_SHADE -> expandNotificationShade()
            HilmCommandActionId.HIDDEN_APPS -> openAppDrawer(
                targetSlot = null,
                focusCommandBar = false,
                initialShowHiddenOnly = true
            )
            HilmCommandActionId.WIFI -> launchSystemSettings(Settings.ACTION_WIFI_SETTINGS)
            HilmCommandActionId.BLUETOOTH -> launchSystemSettings(Settings.ACTION_BLUETOOTH_SETTINGS)
            HilmCommandActionId.DISPLAY -> launchSystemSettings(Settings.ACTION_DISPLAY_SETTINGS)
            HilmCommandActionId.SOUND -> launchSystemSettings(Settings.ACTION_SOUND_SETTINGS)
            HilmCommandActionId.BATTERY -> launchSystemSettings(Intent.ACTION_POWER_USAGE_SUMMARY)
        }
    }

    private fun registerTorchStateCallback() {
        val cm = getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return
        val cb = object : CameraManager.TorchCallback() {
            override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                isTorchEnabled = enabled
            }
        }
        torchCallback = cb
        try {
            cm.registerTorchCallback(cb, null)
        } catch (_: Exception) {
            // Ignored on devices without flash camera
        }
    }

    private fun unregisterTorchStateCallback() {
        val cm = getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return
        torchCallback?.let {
            try {
                cm.unregisterTorchCallback(it)
            } catch (_: Exception) {
                // Ignored
            }
        }
        torchCallback = null
    }

    private fun toggleTorch() {
        val cm = getSystemService(Context.CAMERA_SERVICE) as? CameraManager
        if (cm == null) {
            Toast.makeText(this, R.string.torch_unavailable_toast, Toast.LENGTH_SHORT).show()
            return
        }
        try {
            val cameraId = cm.cameraIdList.firstOrNull { id ->
                val chars = cm.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val isBack = chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
                hasFlash && isBack
            } ?: cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
            if (cameraId == null) {
                Toast.makeText(this, R.string.torch_no_flash_toast, Toast.LENGTH_SHORT).show()
                return
            }
            val nextState = !isTorchEnabled
            cm.setTorchMode(cameraId, nextState)
            isTorchEnabled = nextState
            Toast.makeText(
                this,
                if (nextState) R.string.torch_on_toast else R.string.torch_off_toast,
                Toast.LENGTH_SHORT
            ).show()
        } catch (_: Exception) {
            Toast.makeText(this, R.string.torch_toggle_error_toast, Toast.LENGTH_SHORT).show()
        }
    }

    private fun lockScreenWithAccessibility() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            Toast.makeText(
                this,
                R.string.lock_android9_required_toast,
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        when (HilmAccessibilityService.requestLockScreen(this)) {
            HilmAccessibilityService.LockResult.LOCKED -> Unit
            HilmAccessibilityService.LockResult.NEEDS_PERMISSION -> {
                AlertDialog.Builder(this)
                    .setTitle(R.string.lock_enable_dialog_title)
                    .setMessage(R.string.lock_enable_dialog_message)
                    .setPositiveButton(R.string.lock_open_accessibility_btn) { _, _ ->
                        HilmAccessibilityService.openAccessibilitySettings(this)
                    }
                    .setNegativeButton(R.string.cancel_btn, null)
                    .show()
            }
            HilmAccessibilityService.LockResult.UNSUPPORTED -> {
                Toast.makeText(
                    this,
                    R.string.lock_error_toast,
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private fun launchSystemSettings(action: String) {
        try {
            startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            try {
                startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Exception) {
                Toast.makeText(this, R.string.system_settings_error_toast, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun toggleEditMode(active: Boolean) {
        isEditMode = active
        pendingSwapSource = null
        HilmTransitionAnimator.animatePanelVisibility(
            panel = editModeBar,
            show = active,
            config = app.shortcutStorage.getTransitionConfig(),
            fromTop = true
        )
        dockViews.values.forEach { it.isEditModeActive = active }
    }

    private fun reloadAppsAndRender() {
        val seq = reloadSeq.incrementAndGet()
        bgExecutor.execute {
            val loadedApps = app.appRepository.loadInstalledApps()
            val loadedSlots = app.shortcutStorage.loadSlots()
            runOnUiThread {
                if (isFinishing || isDestroyed || seq != reloadSeq.get()) return@runOnUiThread
                installedApps = loadedApps
                slots = loadedSlots
                renderAllSlots()
                pendingIconTransitionReplay = false
            }
        }
    }

    private fun scheduleHomePowerUpCascade() {
        clearPendingHomePowerUpPreDraw()
        if (!::homeRoot.isInitialized) return
        if (HilmTransitionAnimator.isSystemReducedMotionEnabled(this)) {
            snapHomePowerUpViewsImmediately()
            return
        }
        val vto = homeRoot.viewTreeObserver
        if (!vto.isAlive) {
            snapHomePowerUpViewsImmediately()
            return
        }
        val listener = object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                clearPendingHomePowerUpPreDraw()
                if (isFinishing || isDestroyed) return true
                runHomePowerUpCascade()
                return true
            }
        }
        homePowerUpPreDrawListener = listener
        vto.addOnPreDrawListener(listener)
    }

    private fun runHomePowerUpCascade() {
        val density = resources.displayMetrics.density
        val initialShiftPx = 20f * density
        val rowTolerancePx = (14f * density).toInt().coerceAtLeast(4)
        val location = IntArray(2)

        data class HomeCascadeEntry(val view: View, val topY: Int, val leftX: Int)

        val candidates = mutableListOf<View>()
        if (::hudClockWidget.isInitialized && hudClockWidget.isShown) {
            candidates.add(hudClockWidget)
        }
        if (::hudBatteryWidget.isInitialized && hudBatteryWidget.isShown) {
            candidates.add(hudBatteryWidget)
        }
        if (::hudMediaWidget.isInitialized && hudMediaWidget.isShown) {
            candidates.add(hudMediaWidget)
        }
        dockViews.values.forEach { slotView ->
            if (slotView.isShown) candidates.add(slotView)
        }
        if (::dockCenterDrawer.isInitialized && dockCenterDrawer.isShown) {
            candidates.add(dockCenterDrawer)
        }

        val entries = candidates.distinct().map { v ->
            v.getLocationOnScreen(location)
            HomeCascadeEntry(v, location[1], location[0])
        }.sortedWith(compareBy<HomeCascadeEntry> { it.topY }.thenBy { it.leftX })

        val rows = mutableListOf<MutableList<View>>()
        var currentRowY = Int.MIN_VALUE
        for (entry in entries) {
            if (rows.isEmpty() || abs(entry.topY - currentRowY) > rowTolerancePx) {
                rows.add(mutableListOf(entry.view))
                currentRowY = entry.topY
            } else {
                rows.last().add(entry.view)
            }
        }

        rows.forEachIndexed { rowIndex, rowViews ->
            val rowDelay = rowIndex * 25L
            rowViews.forEach { target ->
                target.animate().cancel()
                target.scaleX = 0.85f
                target.scaleY = 0.85f
                target.translationY = initialShiftPx
                target.alpha = 0f
                target.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .translationY(0f)
                    .alpha(1f)
                    .setStartDelay(rowDelay)
                    .setDuration(220L)
                    .setInterpolator(homePowerUpOvershoot)
                    .start()

                when (target) {
                    is HudDockSlotView -> target.triggerIgnitionPulse(startDelayMs = rowDelay + 145L)
                    is HilmPortalDrawerButton -> target.triggerIgnitionPulse(startDelayMs = rowDelay + 145L)
                }
            }
        }
    }

    private fun snapHomePowerUpViewsImmediately() {
        val viewsToReset = buildList<View> {
            if (::hudClockWidget.isInitialized) add(hudClockWidget)
            if (::hudBatteryWidget.isInitialized) add(hudBatteryWidget)
            if (::hudMediaWidget.isInitialized) add(hudMediaWidget)
            addAll(dockViews.values)
            if (::dockCenterDrawer.isInitialized) add(dockCenterDrawer)
        }
        viewsToReset.forEach { target ->
            target.animate().cancel()
            target.scaleX = 1f
            target.scaleY = 1f
            target.translationX = 0f
            target.translationY = 0f
            target.rotation = 0f
            target.alpha = 1f
            when (target) {
                is HudDockSlotView -> target.cancelIgnitionPulse()
                is HilmPortalDrawerButton -> target.cancelIgnitionPulse()
            }
        }
        singularityIconsResetRequired = false
    }

    private fun applySingularityIconGravitationalPull(
        active: Boolean,
        threatLevel: Float,
        shockwave: Float,
        horizonWinX: Float,
        horizonWinY: Float
    ) {
        if (!active ||
            isStealthLowPowerMode ||
            isEditMode ||
            (threatLevel <= 0.004f && shockwave <= 0.004f)
        ) {
            resetSingularityIconAttraction()
            return
        }

        val density = resources.displayMetrics.density
        val maxPullDist = max(
            resources.displayMetrics.widthPixels,
            resources.displayMetrics.heightPixels
        ) * 0.68f
        val pullStrength = (threatLevel * 0.80f + shockwave * 0.55f).coerceIn(0f, 1.25f)
        val maxPullPx = 10.5f * density
        singularityIconsResetRequired = true

        dockViews.values.forEach { slotView ->
            applyGravityPullToView(
                target = slotView,
                horizonWinX = horizonWinX,
                horizonWinY = horizonWinY,
                maxPullDist = maxPullDist,
                maxPullPx = maxPullPx,
                pullStrength = pullStrength
            )
        }
        if (::dockCenterDrawer.isInitialized) {
            applyGravityPullToView(
                target = dockCenterDrawer,
                horizonWinX = horizonWinX,
                horizonWinY = horizonWinY,
                maxPullDist = maxPullDist,
                maxPullPx = maxPullPx,
                pullStrength = pullStrength
            )
        }
    }

    private fun applyGravityPullToView(
        target: View,
        horizonWinX: Float,
        horizonWinY: Float,
        maxPullDist: Float,
        maxPullPx: Float,
        pullStrength: Float
    ) {
        if (!target.isShown || target.width <= 0 || target.height <= 0 || target.alpha < 0.99f) return
        target.getLocationInWindow(singularityIconLocScratch)
        val restCx = singularityIconLocScratch[0] - target.translationX + target.width * 0.5f
        val restCy = singularityIconLocScratch[1] - target.translationY + target.height * 0.5f
        val dx = horizonWinX - restCx
        val dy = horizonWinY - restCy
        val dist = hypot(dx, dy).coerceAtLeast(1f)
        val proximity = (1f - (dist / maxPullDist)).coerceIn(0f, 1f).pow(1.4f)
        val pullPx = maxPullPx * proximity * pullStrength
        target.translationX = (dx / dist) * pullPx
        target.translationY = (dy / dist) * pullPx
        target.rotation = (dx / dist) * 5.2f * proximity * pullStrength
    }

    private fun resetSingularityIconAttraction() {
        if (!singularityIconsResetRequired) return
        singularityIconsResetRequired = false
        dockViews.values.forEach { slotView ->
            if (slotView.translationX != 0f) slotView.translationX = 0f
            if (slotView.translationY != 0f) slotView.translationY = 0f
            if (slotView.rotation != 0f) slotView.rotation = 0f
        }
        if (::dockCenterDrawer.isInitialized) {
            if (dockCenterDrawer.translationX != 0f) dockCenterDrawer.translationX = 0f
            if (dockCenterDrawer.translationY != 0f) dockCenterDrawer.translationY = 0f
            if (dockCenterDrawer.rotation != 0f) dockCenterDrawer.rotation = 0f
        }
    }

    private fun clearPendingHomePowerUpPreDraw() {
        val listener = homePowerUpPreDrawListener ?: return
        if (::homeRoot.isInitialized && homeRoot.viewTreeObserver.isAlive) {
            homeRoot.viewTreeObserver.removeOnPreDrawListener(listener)
        }
        homePowerUpPreDrawListener = null
    }

    private fun renderAllSlots() {
        val appByComponent = installedApps.associateBy { "${it.packageName}/${it.activityName}" }
        val appByPackage = installedApps.associateBy { it.packageName }
        val effectiveDockPackId = when (app.shortcutStorage.getLauncherTheme()) {
            ShortcutStorage.THEME_DEFAULT -> app.shortcutStorage.getSelectedIconPackId()
            ShortcutStorage.THEME_HAGALEL -> IconPackInfo.STYLE_HAGALEL_CARBON_STENCIL
            ShortcutStorage.THEME_AURA_QUARTZ -> IconPackInfo.STYLE_AURA_QUARTZ
            ShortcutStorage.THEME_FLORA_ETEREA -> IconPackInfo.STYLE_FLORA_BIOLUMINESCENT
            ShortcutStorage.THEME_KINTSUGI_LUNAR -> IconPackInfo.STYLE_KINTSUGI_LUNAR
            ShortcutStorage.THEME_RELOJOARIA_ASTRAL -> IconPackInfo.STYLE_ASTRAL_HOROLOGY
            else -> ""
        }
        val activeDockPalette = IconTouchPalette.forIconPack(effectiveDockPackId)
        if (::dockCenterDrawer.isInitialized) {
            dockCenterDrawer.iconTouchPalette = activeDockPalette
        }

        dockViews.forEach { (position, view) ->
            view.iconTouchPalette = activeDockPalette
            val slot = slots[position]
            if (slot != null && slot.isFolder) {
                val icons = slot.folderItems.mapNotNull { item ->
                    val key = "${item.packageName}/${item.activityName.orEmpty()}"
                    (appByComponent[key] ?: appByPackage[item.packageName])?.icon
                }
                val folderTitle = slot.customLabel?.takeIf { it.isNotBlank() }
                    ?: getString(R.string.folder_default_name)
                if (icons.isNotEmpty()) {
                    view.bindFolder(
                        icons,
                        getString(R.string.folder_title_count_format, folderTitle, slot.folderItems.size)
                    )
                    TooltipCompat.setTooltipText(view, folderTitle)
                } else {
                    val emptyText = getString(R.string.slot_empty)
                    view.bindIcon(null, emptyText)
                    TooltipCompat.setTooltipText(view, emptyText)
                }
            } else {
                val resolved = resolveAppForSlot(slot, appByComponent, appByPackage)
                if (slot != null && resolved != null) {
                    val customDrawable = app.iconPackManager.resolveCustomUriDrawable(slot.customIconUri)
                    val displayLabel = slot.customLabel ?: resolved.label
                    view.bindIcon(customDrawable ?: resolved.icon, displayLabel)
                    TooltipCompat.setTooltipText(view, displayLabel)
                } else {
                    val emptyText = getString(R.string.slot_empty)
                    view.bindIcon(null, emptyText)
                    TooltipCompat.setTooltipText(view, emptyText)
                }
            }
        }
        renderNotificationTelemetry()
    }

    private fun renderNotificationTelemetry() {
        if (!::hilmCoreView.isInitialized) return
        val enabled = app.shortcutStorage.isNotificationBadgesEnabled()
        if (!enabled) {
            dockViews.values.forEach { it.notificationCount = 0 }
            hilmCoreView.updateNotificationTelemetry(0)
            return
        }
        dockViews.forEach { (position, view) ->
            val slot = slots[position]
            val slotCount = when {
                slot == null || slot.isEmpty -> 0
                slot.isFolder -> HilmNotificationHub.getCountForPackages(
                    slot.folderItems.map { it.packageName }
                )
                !slot.packageName.isNullOrBlank() -> HilmNotificationHub.getCountForPackage(slot.packageName)
                else -> 0
            }
            view.notificationCount = slotCount
        }
        hilmCoreView.updateNotificationTelemetry(HilmNotificationHub.getTotalCount())
    }

    private fun resolveAppForSlot(
        slot: ShortcutSlot?,
        byComponent: Map<String, AppInfo>,
        byPackage: Map<String, AppInfo>
    ): AppInfo? {
        if (slot == null || slot.packageName.isNullOrBlank()) return null
        val key = "${slot.packageName}/${slot.activityName.orEmpty()}"
        return byComponent[key] ?: byPackage[slot.packageName]
    }

    private fun registerBatteryReceiver() {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                applyBatteryIntent(intent)
            }
        }
        batteryReceiver = receiver
        val sticky = registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        if (sticky != null) {
            applyBatteryIntent(sticky)
        }
    }

    private fun applyBatteryIntent(intent: Intent) {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        val pct = if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt() else 100
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val tempTenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1)
        val tempC = if (tempTenths > 0) tempTenths / 10f else null
        hilmCoreView.updateBatteryTelemetry(pct, charging)
        if (::hudBatteryWidget.isInitialized) {
            hudBatteryWidget.updateTelemetry(pct, charging, tempC)
        }
    }

    private fun syncOptionalHudWidgets() {
        if (!::hudTopWidgetsRow.isInitialized) return
        val showClock = app.shortcutStorage.isHudClockWidgetEnabled()
        val showBattery = app.shortcutStorage.isHudBatteryWidgetEnabled()
        val showMedia = app.shortcutStorage.isHudMediaWidgetEnabled()

        hudClockWidget.visibility = if (showClock) View.VISIBLE else View.GONE
        hudBatteryWidget.visibility = if (showBattery) View.VISIBLE else View.GONE
        hudTopWidgetsRow.visibility = if (showClock || showBattery) View.VISIBLE else View.GONE

        val batteryLp = hudBatteryWidget.layoutParams as? LinearLayout.LayoutParams
        if (batteryLp != null) {
            val desiredMarginStart = if (showClock) (8f * resources.displayMetrics.density).toInt() else 0
            if (batteryLp.marginStart != desiredMarginStart) {
                batteryLp.marginStart = desiredMarginStart
                hudBatteryWidget.layoutParams = batteryLp
            }
        }

        if (showClock) {
            hudClockWidget.refreshLocale()
        }
        hudClockWidget.setActive(showClock)
        if (showBattery) {
            refreshBatteryWidgetFromSticky()
        }

        if (showMedia) {
            attachMediaSessionTracking()
        } else {
            detachMediaSessionTracking()
            hudMediaWidget.visibility = View.GONE
        }
    }

    private fun pauseOptionalHudWidgets() {
        if (::hudClockWidget.isInitialized) {
            hudClockWidget.setActive(false)
        }
        detachMediaSessionTracking()
    }

    private fun refreshBatteryWidgetFromSticky() {
        val sticky = try {
            registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        } catch (_: Exception) {
            null
        }
        if (sticky != null) {
            applyBatteryIntent(sticky)
        }
    }

    private fun openClockAlarmScreen() {
        val alarmIntent = Intent(AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            startActivity(alarmIntent)
        } catch (_: Exception) {
            launchSystemSettings(Settings.ACTION_DATE_SETTINGS)
        }
    }

    private fun attachMediaSessionTracking() {
        if (!HilmNotificationHub.isNotificationAccessEnabled(this)) {
            detachMediaSessionTracking()
            hudMediaWidget.visibility = View.GONE
            return
        }
        val msm = getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
        if (msm == null) {
            hudMediaWidget.visibility = View.GONE
            return
        }
        mediaSessionManager = msm
        val component = ComponentName(this, HilmNotificationListenerService::class.java)
        if (activeSessionsListener == null) {
            val listener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        refreshActiveMediaSession(controllers.orEmpty())
                    }
                }
            }
            activeSessionsListener = listener
            try {
                msm.addOnActiveSessionsChangedListener(listener, component, Handler(Looper.getMainLooper()))
            } catch (_: SecurityException) {
                hudMediaWidget.visibility = View.GONE
                return
            } catch (_: Exception) {
                hudMediaWidget.visibility = View.GONE
                return
            }
        }
        try {
            val current = msm.getActiveSessions(component)
            refreshActiveMediaSession(current)
        } catch (_: SecurityException) {
            hudMediaWidget.visibility = View.GONE
        } catch (_: Exception) {
            hudMediaWidget.visibility = View.GONE
        }
    }

    private fun detachMediaSessionTracking() {
        unregisterActiveMediaControllerCallback()
        val msm = mediaSessionManager
        val listener = activeSessionsListener
        if (msm != null && listener != null) {
            try {
                msm.removeOnActiveSessionsChangedListener(listener)
            } catch (_: Exception) {
                // Ignored
            }
        }
        activeSessionsListener = null
    }

    private fun unregisterActiveMediaControllerCallback() {
        val controller = activeMediaController
        val callback = activeMediaCallback
        if (controller != null && callback != null) {
            try {
                controller.unregisterCallback(callback)
            } catch (_: Exception) {
                // Ignored
            }
        }
        activeMediaController = null
        activeMediaCallback = null
    }

    private fun refreshActiveMediaSession(controllers: List<MediaController>) {
        if (!app.shortcutStorage.isHudMediaWidgetEnabled()) {
            unregisterActiveMediaControllerCallback()
            hudMediaWidget.visibility = View.GONE
            return
        }
        val candidates = controllers.filter { c ->
            val st = c.playbackState?.state
            val meta = c.metadata
            val hasTitle = !meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE).isNullOrBlank() ||
                !meta?.getString(MediaMetadata.METADATA_KEY_TITLE).isNullOrBlank()
            val aliveState = st == PlaybackState.STATE_PLAYING ||
                st == PlaybackState.STATE_BUFFERING ||
                st == PlaybackState.STATE_PAUSED
            aliveState || (hasTitle && st != PlaybackState.STATE_NONE && st != PlaybackState.STATE_STOPPED)
        }
        val picked = candidates.firstOrNull { c ->
            val st = c.playbackState?.state
            st == PlaybackState.STATE_PLAYING || st == PlaybackState.STATE_BUFFERING
        } ?: candidates.firstOrNull()

        if (picked == null) {
            unregisterActiveMediaControllerCallback()
            hudMediaWidget.visibility = View.GONE
            return
        }

        if (activeMediaController?.sessionToken != picked.sessionToken) {
            unregisterActiveMediaControllerCallback()
            val callback = object : MediaController.Callback() {
                override fun onPlaybackStateChanged(state: PlaybackState?) {
                    renderControllerToMediaWidget(picked)
                }

                override fun onMetadataChanged(metadata: MediaMetadata?) {
                    renderControllerToMediaWidget(picked)
                }

                override fun onSessionDestroyed() {
                    unregisterActiveMediaControllerCallback()
                    hudMediaWidget.visibility = View.GONE
                }
            }
            activeMediaController = picked
            activeMediaCallback = callback
            picked.registerCallback(callback, Handler(Looper.getMainLooper()))
        }
        renderControllerToMediaWidget(picked)
    }

    private fun renderControllerToMediaWidget(controller: MediaController) {
        if (!app.shortcutStorage.isHudMediaWidgetEnabled()) {
            hudMediaWidget.visibility = View.GONE
            return
        }
        val state = controller.playbackState?.state
        val playing = state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_BUFFERING
        val metadata = controller.metadata
        val title = metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
            ?.takeIf { it.isNotBlank() }
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
                ?.takeIf { it.isNotBlank() }
            ?: ""
        if (title.isBlank() && !playing && state != PlaybackState.STATE_PAUSED) {
            hudMediaWidget.visibility = View.GONE
            return
        }
        val artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?.takeIf { it.isNotBlank() }
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
                ?.takeIf { it.isNotBlank() }
            ?: ""
        val artwork = metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_ART)
        val pkg = controller.packageName
        val appLabel = try {
            val ai = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(ai).toString()
        } catch (_: Exception) {
            pkg
        }
        val appIcon = if (artwork == null) {
            try {
                packageManager.getApplicationIcon(pkg)
            } catch (_: Exception) {
                null
            }
        } else {
            null
        }

        hudMediaWidget.bindMedia(
            title = title,
            artist = artist,
            sourceName = appLabel,
            playing = playing,
            artwork = artwork,
            appFallbackIcon = appIcon
        )
        hudMediaWidget.visibility = View.VISIBLE
    }

    private fun openActiveMediaApp() {
        val controller = activeMediaController ?: return
        val sessionIntent = controller.sessionActivity
        if (sessionIntent != null) {
            try {
                sessionIntent.send()
                return
            } catch (_: Exception) {
                // Fall back to package launch
            }
        }
        val pkg = controller.packageName
        val launchIntent = packageManager.getLaunchIntentForPackage(pkg)
        if (launchIntent != null) {
            try {
                startActivity(launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Exception) {
                Toast.makeText(this, R.string.media_open_error_toast, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun toggleCoreUpdatePopover() {
        hideCoreDashboard()
        if (coreUpdatePopover.visibility == View.VISIBLE) {
            if (updateState != UpdateUiState.CHECKING && updateState != UpdateUiState.DOWNLOADING) {
                hideUpdatePopover()
            }
            return
        }

        if (updateState == UpdateUiState.UP_TO_DATE ||
            updateState == UpdateUiState.ERROR ||
            updateState == UpdateUiState.INSTALLED_SUCCESS
        ) {
            updateState = UpdateUiState.IDLE
        }

        when (updateState) {
            UpdateUiState.IDLE -> {
                val (installedVersion, _) = updateManager.getInstalledVersionInfo()
                renderUpdatePopover(
                    message = getString(R.string.update_installed_version_format, installedVersion),
                    actionLabel = getString(R.string.update_action_check),
                    actionEnabled = true
                )
            }
            UpdateUiState.UPDATE_AVAILABLE -> {
                val update = availableUpdate
                if (update != null) {
                    renderUpdatePopover(
                        message = getString(
                            R.string.update_available_pair_format,
                            update.installedVersion,
                            update.latestVersion
                        ),
                        actionLabel = getString(R.string.update_action_install_now),
                        actionEnabled = true
                    )
                } else {
                    updateState = UpdateUiState.IDLE
                    val (installedVersion, _) = updateManager.getInstalledVersionInfo()
                    renderUpdatePopover(
                        message = getString(R.string.update_installed_version_format, installedVersion),
                        actionLabel = getString(R.string.update_action_check),
                        actionEnabled = true
                    )
                }
            }
            else -> {
                // Keep active state visible as-is
            }
        }

        HilmTransitionAnimator.animatePanelVisibility(
            panel = coreUpdatePopover,
            show = true,
            config = app.shortcutStorage.getTransitionConfig(),
            fromTop = true
        )
    }

    private fun hideUpdatePopover() {
        HilmTransitionAnimator.animatePanelVisibility(
            panel = coreUpdatePopover,
            show = false,
            config = app.shortcutStorage.getTransitionConfig(),
            fromTop = true
        )
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachCoreTouchDetector(targetView: View) {
        val detector = GestureDetector(
            this,
            object : GestureDetector.SimpleOnGestureListener() {
                override fun onDown(e: MotionEvent): Boolean = true

                override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                    if (isEditMode) {
                        toggleEditMode(false)
                    } else if (coreDashboardPanel.visibility == View.VISIBLE) {
                        hideCoreDashboard()
                    } else {
                        toggleCoreUpdatePopover()
                    }
                    return true
                }

                override fun onDoubleTap(e: MotionEvent): Boolean {
                    targetView.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    if (isEditMode) {
                        toggleEditMode(false)
                    }
                    toggleCoreDashboard()
                    return true
                }

                override fun onLongPress(e: MotionEvent) {
                    targetView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    val action = app.shortcutStorage.getGestureAction(ShortcutStorage.GESTURE_CORE_LONG_PRESS)
                    executeGestureAction(action)
                }
            }
        )
        targetView.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> v.isPressed = true
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.isPressed = false
            }
            detector.onTouchEvent(event)
            true
        }
    }

    private fun toggleCoreDashboard() {
        if (coreDashboardPanel.visibility == View.VISIBLE) {
            hideCoreDashboard()
        } else {
            showCoreDashboard()
        }
    }

    private fun showCoreDashboard() {
        hideUpdatePopover()
        telemetryCollector.resetTrafficBaseline()
        refreshDashboardSample()
        HilmTransitionAnimator.animatePanelVisibility(
            panel = coreDashboardPanel,
            show = true,
            config = app.shortcutStorage.getTransitionConfig(),
            fromTop = true
        )
        startDashboardPolling()
    }

    private fun hideCoreDashboard() {
        stopDashboardPolling()
        if (::coreDashboardPanel.isInitialized && coreDashboardPanel.visibility == View.VISIBLE) {
            HilmTransitionAnimator.animatePanelVisibility(
                panel = coreDashboardPanel,
                show = false,
                config = app.shortcutStorage.getTransitionConfig(),
                fromTop = true
            )
        }
    }

    private fun startDashboardPolling() {
        if (isDashboardPolling) return
        isDashboardPolling = true
        dashboardHandler.removeCallbacks(dashboardPollRunnable)
        dashboardHandler.postDelayed(dashboardPollRunnable, 2000L)
    }

    private fun stopDashboardPolling() {
        isDashboardPolling = false
        dashboardHandler.removeCallbacks(dashboardPollRunnable)
    }

    private fun refreshDashboardSample() {
        bgExecutor.execute {
            val snapshot = telemetryCollector.collect()
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                renderDashboardSnapshot(snapshot)
            }
        }
    }

    private fun renderDashboardSnapshot(s: HudTelemetrySnapshot) {
        val ramUsedGb = HudTelemetryCollector.formatGigabytes(s.ramUsedBytes)
        val ramTotalGb = HudTelemetryCollector.formatGigabytes(s.ramTotalBytes)
        val ramBase = getString(R.string.dashboard_ram_value_format, ramUsedGb, ramTotalGb, s.ramPercent)
        txtDashRamValue.text = if (s.lowMemory) {
            ramBase + getString(R.string.dashboard_ram_low_suffix)
        } else {
            ramBase
        }
        progressDashRam.progress = s.ramPercent

        val stUsedGb = HudTelemetryCollector.formatGigabytes(s.storageUsedBytes)
        val stTotalGb = HudTelemetryCollector.formatGigabytes(s.storageTotalBytes)
        txtDashStorageValue.text = getString(R.string.dashboard_ram_value_format, stUsedGb, stTotalGb, s.storagePercent)
        progressDashStorage.progress = s.storagePercent

        if (s.cpuAvgFreqMhz != null) {
            val maxSuffix = if (s.cpuMaxFreqMhz != null) "/${s.cpuMaxFreqMhz}" else ""
            txtDashCpuClockValue.text = getString(
                R.string.dashboard_cpu_cores_freq_format,
                s.cpuCores,
                s.cpuAvgFreqMhz,
                maxSuffix
            )
            if (s.cpuClockPercent != null) {
                progressDashCpuClock.visibility = View.VISIBLE
                progressDashCpuClock.progress = s.cpuClockPercent
            } else {
                progressDashCpuClock.visibility = View.GONE
            }
        } else {
            txtDashCpuClockValue.text = getString(R.string.dashboard_cpu_cores_restricted_format, s.cpuCores)
            progressDashCpuClock.visibility = View.GONE
        }
        val thermalLabel = getString(s.thermalState.labelRes)
        txtDashThermalValue.text = getString(R.string.dashboard_thermal_format, thermalLabel)
        txtDashThermalValue.setTextColor(
            ContextCompat.getColor(
                this,
                if (s.thermalElevated) R.color.hud_amber else R.color.hud_cyan
            )
        )

        val plugLabel = getString(s.batteryPlugSource.labelRes)
        txtDashBatteryValue.text = if (s.batteryCharging) {
            getString(R.string.dashboard_battery_charging_format, s.batteryPercent, plugLabel)
        } else {
            getString(R.string.dashboard_battery_discharging_format, s.batteryPercent, plugLabel)
        }
        val batDetails = buildList {
            if (s.batteryTempC != null) {
                add(getString(R.string.dashboard_battery_temp_format, s.batteryTempC))
            }
            if (s.batteryVoltageMv != null) {
                add(getString(R.string.dashboard_battery_voltage_format, s.batteryVoltageMv))
            }
            if (s.batteryCurrentMa != null) {
                add(getString(R.string.dashboard_battery_current_format, s.batteryCurrentMa))
            }
        }.joinToString(" · ").ifEmpty { getString(R.string.dashboard_battery_no_extra) }
        txtDashBatteryDetail.text = batDetails

        val networkLabel = getString(s.networkType.labelRes)
        txtDashNetworkValue.text = if (s.downstreamMbps != null) {
            getString(R.string.dashboard_network_down_format, networkLabel, s.downstreamMbps)
        } else {
            networkLabel
        }
        txtDashTrafficValue.text = when {
            s.rxBytesPerSec != null && s.txBytesPerSec != null -> getString(
                R.string.dashboard_traffic_rate_format,
                HudTelemetryCollector.formatRate(s.rxBytesPerSec),
                HudTelemetryCollector.formatRate(s.txBytesPerSec)
            )
            s.totalRxBytes != null && s.totalTxBytes != null -> getString(
                R.string.dashboard_traffic_rate_format,
                HudTelemetryCollector.formatBytes(s.totalRxBytes),
                HudTelemetryCollector.formatBytes(s.totalTxBytes)
            )
            else -> getString(R.string.dashboard_traffic_unavailable)
        }

        txtDashSystemValue.text = getString(
            R.string.dashboard_system_uptime_format,
            s.refreshRateHz,
            HudTelemetryCollector.formatUptime(s.uptimeMs)
        )
        txtDashDeviceModel.text = getString(
            R.string.dashboard_android_version_format,
            s.deviceModel,
            s.androidRelease
        )
    }

    private fun applyDashboardTheme(
        isLuna: Boolean,
        isMaya: Boolean,
        isIris: Boolean,
        isHagalel: Boolean = false,
        isAuraQuartz: Boolean = false,
        isFloraEterea: Boolean = false,
        isKintsugiLunar: Boolean = false,
        isRelojoariaAstral: Boolean = false,
        customAccentEnabled: Boolean,
        primaryAccentColor: Int,
        secondaryAccentColor: Int
    ) {
        if (!::coreDashboardPanel.isInitialized) return
        val accentPrimary = when {
            customAccentEnabled -> primaryAccentColor
            isLuna -> ContextCompat.getColor(this, R.color.luna_cyan)
            isMaya -> ContextCompat.getColor(this, R.color.maya_gold_honey)
            isIris -> ContextCompat.getColor(this, R.color.iris_cyan)
            isHagalel -> ContextCompat.getColor(this, R.color.hagalel_ember_orange)
            isAuraQuartz -> ContextCompat.getColor(this, R.color.aura_quartz_rose_gold)
            isFloraEterea -> ContextCompat.getColor(this, R.color.flora_emerald_glow)
            isKintsugiLunar -> ContextCompat.getColor(this, R.color.kintsugi_liquid_gold)
            isRelojoariaAstral -> ContextCompat.getColor(this, R.color.relojoaria_champagne_gold)
            else -> ContextCompat.getColor(this, R.color.hud_cyan)
        }
        val accentSecondary = when {
            customAccentEnabled -> secondaryAccentColor
            isLuna -> ContextCompat.getColor(this, R.color.hilm_violet)
            isMaya -> ContextCompat.getColor(this, R.color.maya_cyan_holo)
            isIris -> ContextCompat.getColor(this, R.color.iris_copper)
            isHagalel -> ContextCompat.getColor(this, R.color.hagalel_tactical_red)
            isAuraQuartz -> ContextCompat.getColor(this, R.color.aura_quartz_lavender)
            isFloraEterea -> ContextCompat.getColor(this, R.color.flora_coral_glow)
            isKintsugiLunar -> ContextCompat.getColor(this, R.color.kintsugi_ivory_lunar)
            isRelojoariaAstral -> ContextCompat.getColor(this, R.color.relojoaria_lunar_silver)
            else -> ContextCompat.getColor(this, R.color.hud_amber)
        }

        val density = resources.displayMetrics.density
        val opacityPct = app.shortcutStorage.getPanelOpacityPercent().coerceIn(25, 95)
        val fillAlpha = ((opacityPct / 100f) * 242f).toInt().coerceIn(135, 245)
        val fillColor = when {
            isMaya -> Color.argb(fillAlpha, 14, 18, 28)
            isLuna -> Color.argb(fillAlpha, 8, 13, 24)
            isIris -> Color.argb(fillAlpha, 6, 13, 28)
            isHagalel -> Color.argb(fillAlpha.coerceAtLeast(215), 13, 14, 18)
            isAuraQuartz -> Color.argb(fillAlpha.coerceAtLeast(188), 22, 13, 24)
            isFloraEterea -> Color.argb(fillAlpha.coerceAtLeast(188), 7, 20, 16)
            isKintsugiLunar -> Color.argb(fillAlpha.coerceAtLeast(212), 17, 17, 20)
            isRelojoariaAstral -> Color.argb(fillAlpha.coerceAtLeast(212), 11, 19, 43)
            else -> Color.argb(fillAlpha, 7, 12, 21)
        }
        val panelCornerRadius = when {
            isHagalel -> 4f * density
            isKintsugiLunar -> 6f * density
            isRelojoariaAstral -> 8f * density
            isFloraEterea -> 18f * density
            else -> 14f * density
        }
        coreDashboardPanel.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = panelCornerRadius
            setColor(fillColor)
            setStroke((1.2f * density).toInt().coerceAtLeast(1), accentPrimary)
        }

        txtDashboardTitle.setTextColor(accentPrimary)
        txtDashboardLiveBadge.setTextColor(accentSecondary)
        progressDashRam.progressTintList = android.content.res.ColorStateList.valueOf(accentPrimary)
        progressDashCpuClock.progressTintList = android.content.res.ColorStateList.valueOf(accentPrimary)
        progressDashStorage.progressTintList = android.content.res.ColorStateList.valueOf(accentSecondary)

        if (::coreUpdatePopover.isInitialized) {
            if (isHagalel) {
                coreUpdatePopover.background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 4f * density
                    setColor(fillColor)
                    setStroke((1.2f * density).toInt().coerceAtLeast(1), accentPrimary)
                }
                findViewById<TextView?>(R.id.tvUpdateTitle)?.setTextColor(accentPrimary)
                progressUpdateDownload.progressTintList =
                    android.content.res.ColorStateList.valueOf(accentPrimary)
                btnUpdateAction.backgroundTintList =
                    android.content.res.ColorStateList.valueOf(Color.parseColor("#161922"))
                btnUpdateAction.setTextColor(ContextCompat.getColor(this, R.color.hagalel_titanium_white))
            } else if (isAuraQuartz) {
                coreUpdatePopover.background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 15f * density
                    setColor(fillColor)
                    setStroke((1.2f * density).toInt().coerceAtLeast(1), accentPrimary)
                }
                findViewById<TextView?>(R.id.tvUpdateTitle)?.setTextColor(accentPrimary)
                progressUpdateDownload.progressTintList =
                    android.content.res.ColorStateList.valueOf(accentPrimary)
                btnUpdateAction.backgroundTintList =
                    android.content.res.ColorStateList.valueOf(Color.parseColor("#2D1836"))
                btnUpdateAction.setTextColor(ContextCompat.getColor(this, R.color.aura_quartz_pearl_white))
            } else if (isFloraEterea) {
                coreUpdatePopover.background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 18f * density
                    setColor(fillColor)
                    setStroke((1.2f * density).toInt().coerceAtLeast(1), accentPrimary)
                }
                findViewById<TextView?>(R.id.tvUpdateTitle)?.setTextColor(accentPrimary)
                progressUpdateDownload.progressTintList =
                    android.content.res.ColorStateList.valueOf(accentPrimary)
                btnUpdateAction.backgroundTintList =
                    android.content.res.ColorStateList.valueOf(Color.parseColor("#0D221B"))
                btnUpdateAction.setTextColor(ContextCompat.getColor(this, R.color.flora_ivory_petal))
            } else if (isKintsugiLunar) {
                coreUpdatePopover.background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 6f * density
                    setColor(fillColor)
                    setStroke((1.15f * density).toInt().coerceAtLeast(1), accentPrimary)
                }
                findViewById<TextView?>(R.id.tvUpdateTitle)?.setTextColor(accentPrimary)
                progressUpdateDownload.progressTintList =
                    android.content.res.ColorStateList.valueOf(accentPrimary)
                btnUpdateAction.backgroundTintList =
                    android.content.res.ColorStateList.valueOf(Color.parseColor("#18181D"))
                btnUpdateAction.setTextColor(ContextCompat.getColor(this, R.color.kintsugi_ivory_lunar))
            } else if (isRelojoariaAstral) {
                coreUpdatePopover.background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 8f * density
                    setColor(fillColor)
                    setStroke((1.1f * density).toInt().coerceAtLeast(1), accentPrimary)
                }
                findViewById<TextView?>(R.id.tvUpdateTitle)?.setTextColor(accentPrimary)
                progressUpdateDownload.progressTintList =
                    android.content.res.ColorStateList.valueOf(accentPrimary)
                btnUpdateAction.backgroundTintList =
                    android.content.res.ColorStateList.valueOf(Color.parseColor("#121D3D"))
                btnUpdateAction.setTextColor(ContextCompat.getColor(this, R.color.relojoaria_lunar_silver))
            } else {
                coreUpdatePopover.setBackgroundResource(R.drawable.bg_hud_popover)
                findViewById<TextView?>(R.id.tvUpdateTitle)
                    ?.setTextColor(ContextCompat.getColor(this, R.color.hud_cyan))
                progressUpdateDownload.progressTintList =
                    android.content.res.ColorStateList.valueOf(ContextCompat.getColor(this, R.color.hud_cyan))
                btnUpdateAction.backgroundTintList =
                    android.content.res.ColorStateList.valueOf(Color.parseColor("#164E63"))
                btnUpdateAction.setTextColor(ContextCompat.getColor(this, R.color.hud_text_primary))
            }
        }
    }

    private fun handleUpdateActionTap() {
        when (updateState) {
            UpdateUiState.IDLE,
            UpdateUiState.UP_TO_DATE,
            UpdateUiState.ERROR -> startUpdateCheck()
            UpdateUiState.UPDATE_AVAILABLE -> startUpdateDownload()
            UpdateUiState.PERMISSION_REQUIRED -> {
                try {
                    requestInstallPermissionLauncher.launch(updateManager.createInstallPermissionIntent())
                } catch (_: Exception) {
                    updateState = UpdateUiState.ERROR
                    renderUpdatePopover(
                        message = getString(R.string.update_permission_open_failed),
                        actionLabel = getString(R.string.update_action_retry),
                        actionEnabled = true
                    )
                }
            }
            UpdateUiState.READY_TO_INSTALL -> {
                val file = downloadedApkFile
                if (file != null && file.exists()) {
                    proceedToInstallApk(file)
                } else {
                    updateState = UpdateUiState.IDLE
                    startUpdateCheck()
                }
            }
            UpdateUiState.INSTALLED_SUCCESS -> hideUpdatePopover()
            UpdateUiState.CHECKING,
            UpdateUiState.DOWNLOADING -> Unit
        }
    }

    private fun startUpdateCheck() {
        updateState = UpdateUiState.CHECKING
        availableUpdate = null
        downloadedApkFile = null
        renderUpdatePopover(
            message = getString(R.string.update_checking),
            actionLabel = getString(R.string.update_status_checking_btn),
            actionEnabled = false
        )

        updateManager.checkForUpdates { result ->
            when (result) {
                is UpdateCheckResult.UpToDate -> {
                    updateState = UpdateUiState.UP_TO_DATE
                    renderUpdatePopover(
                        message = getString(R.string.update_up_to_date_format, result.installedVersion),
                        actionLabel = getString(R.string.update_action_check_again),
                        actionEnabled = true
                    )
                }
                is UpdateCheckResult.UpdateAvailable -> {
                    updateState = UpdateUiState.UPDATE_AVAILABLE
                    availableUpdate = result
                    renderUpdatePopover(
                        message = getString(
                            R.string.update_available_multiline_format,
                            result.installedVersion,
                            result.latestVersion
                        ),
                        actionLabel = getString(R.string.update_action_install_now),
                        actionEnabled = true
                    )
                }
                is UpdateCheckResult.NoApkAsset -> {
                    updateState = UpdateUiState.ERROR
                    renderUpdatePopover(
                        message = getString(R.string.update_no_apk_format, result.latestVersion),
                        actionLabel = getString(R.string.update_action_retry),
                        actionEnabled = true
                    )
                }
                is UpdateCheckResult.Failure -> {
                    updateState = UpdateUiState.ERROR
                    renderUpdatePopover(
                        message = result.message,
                        actionLabel = getString(R.string.update_action_retry),
                        actionEnabled = true
                    )
                }
            }
        }
    }

    private fun startUpdateDownload() {
        val update = availableUpdate ?: return
        updateState = UpdateUiState.DOWNLOADING
        renderUpdatePopover(
            message = getString(R.string.update_downloading_format, update.latestVersion),
            actionLabel = getString(R.string.update_downloading_btn),
            actionEnabled = false,
            showProgress = true,
            progressPercent = 0
        )

        updateManager.downloadApk(
            update = update,
            onProgress = { downloaded, total ->
                val percent = if (total > 0L) ((downloaded * 100L) / total).toInt().coerceIn(0, 100) else 0
                val mbDone = String.format(Locale.US, "%.1f", downloaded / (1024f * 1024f))
                val msg = if (total > 0L) {
                    getString(R.string.update_downloading_percent_format, update.latestVersion, percent, mbDone)
                } else {
                    getString(R.string.update_downloading_bytes_format, update.latestVersion, mbDone)
                }
                renderUpdatePopover(
                    message = msg,
                    actionLabel = getString(R.string.update_downloading_btn),
                    actionEnabled = false,
                    showProgress = true,
                    progressPercent = percent
                )
            },
            onComplete = { downloadResult ->
                when (downloadResult) {
                    is ApkDownloadResult.Success -> {
                        downloadedApkFile = downloadResult.apkFile
                        proceedToInstallApk(downloadResult.apkFile)
                    }
                    is ApkDownloadResult.Failure -> {
                        updateState = UpdateUiState.ERROR
                        renderUpdatePopover(
                            message = downloadResult.message,
                            actionLabel = getString(R.string.update_action_retry),
                            actionEnabled = true
                        )
                    }
                }
            }
        )
    }

    private fun proceedToInstallApk(apkFile: File) {
        if (!updateManager.canInstallPackages()) {
            updateState = UpdateUiState.PERMISSION_REQUIRED
            renderUpdatePopover(
                message = getString(R.string.update_authorize_prompt),
                actionLabel = getString(R.string.update_action_authorize),
                actionEnabled = true
            )
            try {
                requestInstallPermissionLauncher.launch(updateManager.createInstallPermissionIntent())
            } catch (_: Exception) {
                // User can trigger from popover button
            }
            return
        }
        launchApkInstaller(apkFile)
    }

    private fun launchApkInstaller(apkFile: File) {
        updateState = UpdateUiState.READY_TO_INSTALL
        renderUpdatePopover(
            message = getString(R.string.update_opening_installer),
            actionLabel = getString(R.string.update_action_install_now),
            actionEnabled = true
        )
        try {
            startActivities(
                arrayOf(
                    UpdateInstallHostActivity.createHomeBaseIntent(this),
                    UpdateInstallHostActivity.createInstallFlowIntent(this, apkFile)
                )
            )
            disableUpdateTransitions()
            return
        } catch (_: Exception) {
            // Fall back to single launch or direct session commit if startActivities fails
        }
        try {
            startActivity(UpdateInstallHostActivity.createInstallFlowIntent(this, apkFile))
            disableUpdateTransitions()
            return
        } catch (_: Exception) {
            // Fall back to direct session commit if host activity could not launch
        }
        updateManager.installApkWithPackageInstaller(
            apkFile = apkFile,
            onFallbackLegacyIntent = { legacyIntent ->
                try {
                    installApkLauncher.launch(legacyIntent)
                    disableUpdateTransitions()
                } catch (e: Exception) {
                    UpdateInstallReceiver.markPendingUpdateRelaunch(this, false)
                    updateState = UpdateUiState.ERROR
                    renderUpdatePopover(
                        message = getString(
                            R.string.update_open_installer_error_format,
                            e.localizedMessage ?: getString(R.string.update_unknown_error)
                        ),
                        actionLabel = getString(R.string.update_action_retry),
                        actionEnabled = true
                    )
                }
            },
            onSessionError = { errorMsg ->
                UpdateInstallReceiver.markPendingUpdateRelaunch(this, false)
                updateState = UpdateUiState.ERROR
                renderUpdatePopover(
                    message = errorMsg,
                    actionLabel = getString(R.string.update_action_retry),
                    actionEnabled = true
                )
            }
        )
    }

    private fun registerInstallUiReceiver() {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.action != UpdateInstallReceiver.ACTION_INSTALL_UI_RESULT) return
                val status = intent.getIntExtra(
                    UpdateInstallReceiver.EXTRA_INSTALL_STATUS,
                    PackageInstaller.STATUS_FAILURE
                )
                val message = intent.getStringExtra(UpdateInstallReceiver.EXTRA_INSTALL_MESSAGE)
                    .orEmpty()

                when (status) {
                    PackageInstaller.STATUS_SUCCESS -> {
                        updateState = UpdateUiState.INSTALLED_SUCCESS
                        renderUpdatePopover(
                            message = message.ifBlank { getString(R.string.update_installed_success) },
                            actionLabel = getString(R.string.update_action_close),
                            actionEnabled = true
                        )
                    }
                    PackageInstaller.STATUS_FAILURE_ABORTED -> {
                        updateState = UpdateUiState.READY_TO_INSTALL
                        renderUpdatePopover(
                            message = message.ifBlank { getString(R.string.update_install_canceled) },
                            actionLabel = getString(R.string.update_action_install_now),
                            actionEnabled = true
                        )
                    }
                    else -> {
                        updateState = UpdateUiState.READY_TO_INSTALL
                        renderUpdatePopover(
                            message = message.ifBlank { getString(R.string.update_install_failed) },
                            actionLabel = getString(R.string.update_action_retry_install),
                            actionEnabled = true
                        )
                    }
                }
            }
        }
        installUiReceiver = receiver
        ContextCompat.registerReceiver(
            this,
            receiver,
            IntentFilter(UpdateInstallReceiver.ACTION_INSTALL_UI_RESULT),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    private fun handleIncomingUpdateIntent(incomingIntent: Intent?) {
        if (incomingIntent == null) return

        val forwardedLegacyIntent: Intent? =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                incomingIntent.getParcelableExtra(
                    UpdateInstallHostActivity.EXTRA_LEGACY_INSTALL_INTENT,
                    Intent::class.java
                )
            } else {
                @Suppress("DEPRECATION")
                incomingIntent.getParcelableExtra(UpdateInstallHostActivity.EXTRA_LEGACY_INSTALL_INTENT)
            }
        if (forwardedLegacyIntent != null) {
            incomingIntent.removeExtra(UpdateInstallHostActivity.EXTRA_LEGACY_INSTALL_INTENT)
            disableUpdateTransitions()
            try {
                installApkLauncher.launch(forwardedLegacyIntent)
                disableUpdateTransitions()
            } catch (e: Exception) {
                UpdateInstallReceiver.markPendingUpdateRelaunch(this, false)
                updateState = UpdateUiState.ERROR
                renderUpdatePopover(
                    message = getString(
                        R.string.update_open_installer_error_format,
                        e.localizedMessage ?: getString(R.string.update_unknown_error)
                    ),
                    actionLabel = getString(R.string.update_action_retry),
                    actionEnabled = true
                )
                ensureUpdatePopoverVisible()
            }
            return
        }

        val forwardedSessionError =
            incomingIntent.getStringExtra(UpdateInstallHostActivity.EXTRA_INSTALL_SESSION_ERROR)
        if (!forwardedSessionError.isNullOrBlank()) {
            incomingIntent.removeExtra(UpdateInstallHostActivity.EXTRA_INSTALL_SESSION_ERROR)
            disableUpdateTransitions()
            UpdateInstallReceiver.markPendingUpdateRelaunch(this, false)
            updateState = UpdateUiState.ERROR
            renderUpdatePopover(
                message = forwardedSessionError,
                actionLabel = getString(R.string.update_action_retry),
                actionEnabled = true
            )
            ensureUpdatePopoverVisible()
            return
        }

        if (incomingIntent.getBooleanExtra(UpdateInstallReceiver.EXTRA_PACKAGE_INSTALL_CALLBACK, false)) {
            incomingIntent.removeExtra(UpdateInstallReceiver.EXTRA_PACKAGE_INSTALL_CALLBACK)
            disableUpdateTransitions()
            val status = incomingIntent.getIntExtra(
                PackageInstaller.EXTRA_STATUS,
                PackageInstaller.STATUS_FAILURE
            )
            val message = incomingIntent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()

            when (status) {
                PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                    val confirmIntent: Intent? =
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            incomingIntent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                        } else {
                            @Suppress("DEPRECATION")
                            incomingIntent.getParcelableExtra(Intent.EXTRA_INTENT)
                        }
                    incomingIntent.removeExtra(Intent.EXTRA_INTENT)
                    if (confirmIntent != null) {
                        enqueueOrLaunchInstallConfirm(confirmIntent)
                    } else {
                        UpdateInstallReceiver.markPendingUpdateRelaunch(this, false)
                        updateState = UpdateUiState.READY_TO_INSTALL
                        renderUpdatePopover(
                            message = getString(R.string.updater_install_confirm_open_failed),
                            actionLabel = getString(R.string.update_action_retry_install),
                            actionEnabled = true
                        )
                        ensureUpdatePopoverVisible()
                    }
                }
                PackageInstaller.STATUS_SUCCESS -> {
                    incomingIntent.removeExtra(UpdateInstallReceiver.EXTRA_RELAUNCHED_AFTER_UPDATE)
                    UpdateInstallHostActivity.dismissIfActive()
                    showPostUpdateSuccessUi()
                }
                PackageInstaller.STATUS_FAILURE_ABORTED -> {
                    UpdateInstallHostActivity.dismissIfActive()
                    UpdateInstallReceiver.markPendingUpdateRelaunch(this, false)
                    updateState = UpdateUiState.READY_TO_INSTALL
                    renderUpdatePopover(
                        message = getString(R.string.update_install_canceled),
                        actionLabel = getString(R.string.update_action_install_now),
                        actionEnabled = true
                    )
                    ensureUpdatePopoverVisible()
                }
                else -> {
                    UpdateInstallHostActivity.dismissIfActive()
                    UpdateInstallReceiver.markPendingUpdateRelaunch(this, false)
                    val cleanMsg = if (message.isNotBlank()) {
                        getString(R.string.updater_install_failed_reason_format, message)
                    } else {
                        getString(R.string.update_install_failed)
                    }
                    updateState = UpdateUiState.READY_TO_INSTALL
                    renderUpdatePopover(
                        message = cleanMsg,
                        actionLabel = getString(R.string.update_action_retry_install),
                        actionEnabled = true
                    )
                    ensureUpdatePopoverVisible()
                }
            }
            return
        }

        if (incomingIntent.getBooleanExtra(UpdateInstallReceiver.EXTRA_RELAUNCHED_AFTER_UPDATE, false)) {
            incomingIntent.removeExtra(UpdateInstallReceiver.EXTRA_RELAUNCHED_AFTER_UPDATE)
            disableUpdateTransitions()
            showPostUpdateSuccessUi()
        }
    }

    private fun showPostUpdateSuccessUi() {
        UpdateInstallHostActivity.dismissIfActive()
        UpdateInstallReceiver.markUpdateRelaunchDelivered(this)
        val (installedVersion, _) = updateManager.getInstalledVersionInfo()
        updateState = UpdateUiState.INSTALLED_SUCCESS
        availableUpdate = null
        downloadedApkFile = null
        renderUpdatePopover(
            message = getString(R.string.update_relaunch_success_format, installedVersion),
            actionLabel = getString(R.string.update_action_close),
            actionEnabled = true
        )
        ensureUpdatePopoverVisible()
    }

    private fun ensureUpdatePopoverVisible() {
        if (::coreUpdatePopover.isInitialized && coreUpdatePopover.visibility != View.VISIBLE) {
            HilmTransitionAnimator.animatePanelVisibility(
                panel = coreUpdatePopover,
                show = true,
                config = app.shortcutStorage.getTransitionConfig(),
                fromTop = true
            )
        }
    }

    private fun enqueueOrLaunchInstallConfirm(confirmIntent: Intent) {
        pendingInstallConfirmIntent = Intent(confirmIntent)
        if (isResumedForInstallConfirm && !isFinishing && !isDestroyed) {
            dispatchPendingInstallConfirmIfReady()
        }
    }

    private fun dispatchPendingInstallConfirmIfReady() {
        if (!isResumedForInstallConfirm || isFinishing || isDestroyed) return
        val confirmIntent = pendingInstallConfirmIntent ?: return
        pendingInstallConfirmIntent = null

        try {
            startActivity(UpdateInstallHostActivity.createLaunchIntent(this, confirmIntent))
            disableUpdateTransitions()
            return
        } catch (_: Exception) {
            // Fall back to direct same-task launch if host activity could not be started
        }
        try {
            val sameTaskIntent = Intent(confirmIntent).apply {
                flags = flags and (
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_MULTIPLE_TASK or
                        Intent.FLAG_ACTIVITY_NEW_DOCUMENT
                    ).inv()
                addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)
            }
            startActivity(sameTaskIntent)
            disableUpdateTransitions()
            return
        } catch (_: Exception) {
            // Fall back to standard launch below only if same-task dispatch fails
        }
        try {
            startActivity(
                Intent(confirmIntent).addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION
                )
            )
            disableUpdateTransitions()
        } catch (_: Exception) {
            UpdateInstallReceiver.markPendingUpdateRelaunch(this, false)
            updateState = UpdateUiState.READY_TO_INSTALL
            renderUpdatePopover(
                message = getString(R.string.updater_install_confirm_open_failed),
                actionLabel = getString(R.string.update_action_retry_install),
                actionEnabled = true
            )
            ensureUpdatePopoverVisible()
        }
    }

    private fun disableUpdateTransitions() {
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

    private fun renderUpdatePopover(
        message: String,
        actionLabel: String,
        actionEnabled: Boolean,
        showProgress: Boolean = false,
        progressPercent: Int = 0
    ) {
        tvUpdateMessage.text = message
        btnUpdateAction.text = actionLabel
        btnUpdateAction.isEnabled = actionEnabled
        btnUpdateAction.alpha = if (actionEnabled) 1f else 0.55f
        progressUpdateDownload.visibility = if (showProgress) View.VISIBLE else View.GONE
        if (showProgress) {
            progressUpdateDownload.isIndeterminate = progressPercent <= 0
            progressUpdateDownload.progress = progressPercent
        }
    }

    private fun preventHomeBackExit() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (coreDashboardPanel.visibility == View.VISIBLE) {
                    hideCoreDashboard()
                } else if (coreUpdatePopover.visibility == View.VISIBLE &&
                    updateState != UpdateUiState.CHECKING &&
                    updateState != UpdateUiState.DOWNLOADING
                ) {
                    hideUpdatePopover()
                } else if (isLeftDrawerOpen || isRightDrawerOpen || isTopDrawerOpen) {
                    if (isLeftDrawerOpen) setSideDrawerOpen(isLeft = true, open = false)
                    if (isRightDrawerOpen) setSideDrawerOpen(isLeft = false, open = false)
                    if (isTopDrawerOpen) setTopDrawerOpen(open = false)
                } else if (isEditMode) {
                    toggleEditMode(false)
                }
            }
        })
    }

    companion object {
        @Volatile
        private var activeForegroundRef: WeakReference<HomeActivity>? = null

        fun tryLaunchInstallConfirmFromForeground(confirmIntent: Intent): Boolean {
            val activity = activeForegroundRef?.get() ?: return false
            if (activity.isFinishing ||
                activity.isDestroyed ||
                !activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
            ) {
                return false
            }
            activity.runOnUiThread {
                if (activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                activity.enqueueOrLaunchInstallConfirm(confirmIntent)
            }
            return true
        }
    }
}
