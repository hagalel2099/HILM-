package com.nossouniverso.launcher.ui.drawer

import android.annotation.SuppressLint
import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.DialogInterface
import android.content.Intent
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.AlarmClock
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.view.animation.PathInterpolator
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.nossouniverso.launcher.NossoUniversoApp
import com.nossouniverso.launcher.R
import com.nossouniverso.launcher.data.AppShortcutItem
import com.nossouniverso.launcher.data.HilmCommandActionId
import com.nossouniverso.launcher.data.HilmCommandContract
import com.nossouniverso.launcher.data.HilmCommandEngine
import com.nossouniverso.launcher.data.HilmCommandEntry
import com.nossouniverso.launcher.i18n.HilmLocaleManager
import com.nossouniverso.launcher.data.HilmEvaluationResult
import com.nossouniverso.launcher.data.KeyboardTargetChip
import com.nossouniverso.launcher.data.ShortcutStorage
import com.nossouniverso.launcher.model.AppCategory
import com.nossouniverso.launcher.model.AppInfo
import com.nossouniverso.launcher.model.HilmTransitionConfig
import com.nossouniverso.launcher.model.IconPackInfo
import com.nossouniverso.launcher.notifications.HilmNotificationHub
import com.nossouniverso.launcher.system.StealthPowerState
import com.nossouniverso.launcher.ui.views.ElectricIconTouchFrame
import com.nossouniverso.launcher.ui.views.HilmPortalOverlayView
import com.nossouniverso.launcher.ui.views.HilmTransitionAnimator
import com.nossouniverso.launcher.ui.views.LaserSearchBarContainer
import com.nossouniverso.launcher.ui.views.StealthVisualPalette

class AppDrawerBottomSheet(
    private val title: String,
    private val apps: List<AppInfo>,
    private val recentApps: List<AppInfo> = emptyList(),
    private val isLaunchMode: Boolean = false,
    private val focusCommandBar: Boolean = false,
    private val transitionConfig: HilmTransitionConfig = HilmTransitionConfig(),
    private val onSelectApp: (AppInfo, View) -> Unit,
    private val onPinShortcut: ((AppInfo) -> Unit)? = null,
    private val onCommandAction: ((HilmCommandActionId) -> Unit)? = null,
    private val initialShowHiddenOnly: Boolean = false,
    private val onExecuteDynamicCommand: ((String) -> Unit)? = null,
    private val onHiddenAppsChanged: (() -> Unit)? = null,
    private val onDrawerClosed: (() -> Unit)? = null
) : BottomSheetDialogFragment() {

    private var hasNotifiedDrawerClosed: Boolean = false
    private var portalOverlay: HilmPortalOverlayView? = null
    private var isLaunching: Boolean = false
    private var latestEval: HilmEvaluationResult? = null
    private var currentQuery: String = ""
    private var viewportLayoutListener: ViewTreeObserver.OnGlobalLayoutListener? = null
    private var lastAppliedSheetHeight: Int = -1
    private var lastAppliedPaddingBottom: Int = -1

    private lateinit var storage: ShortcutStorage
    private var userAliases: Map<String, List<String>> = emptyMap()
    private var learnedMatches: Map<String, String> = emptyMap()
    private var timeScores: Map<String, Int> = emptyMap()
    private var recentPackages: List<String> = emptyList()
    private var hiddenPackages: Set<String> = emptySet()
    private var selectedCategory: AppCategory = AppCategory.ALL
    private var showingHiddenTab: Boolean = initialShowHiddenOnly
    private var mainAdapter: AppAdapter? = null
    private var recentAppsAdapter: AppAdapter? = null
    private var notificationObserver: (() -> Unit)? = null
    private var refreshFilterCallback: (() -> Unit)? = null
    private var drawerAppsRecycler: RecyclerView? = null
    private var drawerRecentRecycler: RecyclerView? = null
    private var drawerCategoryChipsScroll: HorizontalScrollView? = null
    private var drawerCommandBarContainer: LaserSearchBarContainer? = null
    private var drawerSearchEdit: HilmCommandEditText? = null
    private var drawerEcoBadgeView: TextView? = null
    private var isStealthMode: Boolean = false
    private var stealthObserver: ((StealthPowerState) -> Unit)? = null
    private var wasImeVisible: Boolean = false
    private var powerUpPreDrawListener: ViewTreeObserver.OnPreDrawListener? = null
    private var powerUpPreDrawTarget: View? = null
    private val powerUpOvershoot = OvershootInterpolator(1.05f)
    private val fastOutSlowIn = PathInterpolator(0.4f, 0f, 0.2f, 1f)
    private val fastStealthDecelerate = DecelerateInterpolator()

    override fun getTheme(): Int = R.style.Theme_NossoUniverso_BottomSheetDialog

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val dialog = super.onCreateDialog(savedInstanceState)
        dialog.window?.setSoftInputMode(
            if (isLaunchMode && focusCommandBar) {
                WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE or
                    WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            } else {
                WindowManager.LayoutParams.SOFT_INPUT_STATE_UNCHANGED or
                    WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            }
        )
        return dialog
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        hasNotifiedDrawerClosed = false
        return inflater.inflate(R.layout.bottom_sheet_app_drawer, container, false)
    }

    override fun onStart() {
        super.onStart()
        val bottomSheetDialog = dialog as? BottomSheetDialog ?: return
        bottomSheetDialog.window?.setSoftInputMode(
            if (isLaunchMode && focusCommandBar) {
                WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE or
                    WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            } else {
                WindowManager.LayoutParams.SOFT_INPUT_STATE_UNCHANGED or
                    WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            }
        )

        val bottomSheet = bottomSheetDialog.findViewById<View>(
            com.google.android.material.R.id.design_bottom_sheet
        ) ?: return
        bottomSheet.setBackgroundColor(Color.TRANSPARENT)

        val fallbackHeight = (resources.displayMetrics.heightPixels * 0.90f).toInt()
        if (lastAppliedSheetHeight <= 0) {
            bottomSheet.layoutParams = bottomSheet.layoutParams.apply {
                height = fallbackHeight
            }
            bottomSheet.requestLayout()
            val behavior = BottomSheetBehavior.from(bottomSheet)
            behavior.peekHeight = fallbackHeight
            behavior.isFitToContents = true
            behavior.skipCollapsed = true
            behavior.state = BottomSheetBehavior.STATE_EXPANDED
        }

        val decor = bottomSheetDialog.window?.decorView
        if (decor != null) {
            ViewCompat.setOnApplyWindowInsetsListener(decor) { _, insets ->
                decor.post { updateSheetGeometryForViewport() }
                insets
            }
            if (viewportLayoutListener == null) {
                val listener = ViewTreeObserver.OnGlobalLayoutListener {
                    updateSheetGeometryForViewport()
                }
                viewportLayoutListener = listener
                decor.viewTreeObserver.addOnGlobalLayoutListener(listener)
            }
            decor.post { updateSheetGeometryForViewport() }
        }

        if (isLaunchMode && portalOverlay == null) {
            val decorGroup = decor as? ViewGroup
            if (decorGroup != null) {
                val activeTheme = ShortcutStorage(requireContext()).getLauncherTheme()
                val appStealth = (activity?.application as? NossoUniversoApp)
                    ?.stealthPowerManager
                    ?.currentState
                    ?.isStealthActive ?: isStealthMode
                isStealthMode = appStealth
                val overlay = HilmPortalOverlayView(requireContext()).apply {
                    elevation = 32f * resources.displayMetrics.density
                    lunaThemeMode = activeTheme == ShortcutStorage.THEME_LUNA
                    mayaThemeMode = activeTheme == ShortcutStorage.THEME_MAYA
                    irisThemeMode = activeTheme == ShortcutStorage.THEME_IRIS
                    hagalelThemeMode = activeTheme == ShortcutStorage.THEME_HAGALEL
                    auraQuartzThemeMode = activeTheme == ShortcutStorage.THEME_AURA_QUARTZ
                    floraEtereaThemeMode = activeTheme == ShortcutStorage.THEME_FLORA_ETEREA
                    kintsugiLunarThemeMode = activeTheme == ShortcutStorage.THEME_KINTSUGI_LUNAR
                    relojoariaAstralThemeMode = activeTheme == ShortcutStorage.THEME_RELOJOARIA_ASTRAL
                    stealthLowPowerMode = false
                }
                decorGroup.addView(
                    overlay,
                    FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                )
                portalOverlay = overlay
            }
        }
    }

    private fun updateSheetGeometryForViewport() {
        if (!isAdded) return
        val bottomSheetDialog = dialog as? BottomSheetDialog ?: return
        val decor = bottomSheetDialog.window?.decorView ?: return
        val bottomSheet = bottomSheetDialog.findViewById<View>(
            com.google.android.material.R.id.design_bottom_sheet
        ) ?: return
        val parentView = bottomSheet.parent as? View ?: return
        val rootLayout = view?.findViewById<LinearLayout>(R.id.drawerRootLayout) ?: return

        val parentHeight = parentView.height
        if (parentHeight <= 0) return

        val visibleFrame = Rect()
        decor.getWindowVisibleDisplayFrame(visibleFrame)
        val visibleHeight = visibleFrame.height()
        if (visibleHeight <= 0) return

        val density = resources.displayMetrics.density
        val rootInsets = ViewCompat.getRootWindowInsets(decor)
        val imeBottom = rootInsets?.getInsets(WindowInsetsCompat.Type.ime())?.bottom ?: 0
        val isImeVisible =
            (rootInsets?.isVisible(WindowInsetsCompat.Type.ime()) == true) ||
                imeBottom > (80f * density) ||
                visibleHeight < (resources.displayMetrics.heightPixels * 0.78f)
        if (wasImeVisible && !isImeVisible) {
            drawerSearchEdit?.clearFocus()
            drawerCommandBarContainer?.retractToRest()
        }
        wasImeVisible = isImeVisible

        val parentLoc = IntArray(2)
        parentView.getLocationOnScreen(parentLoc)
        val parentBottomOnScreen = parentLoc[1] + parentHeight
        val obscuredBottomPx = (parentBottomOnScreen - visibleFrame.bottom).coerceAtLeast(0)

        val targetVisibleHeight = if (isImeVisible) {
            (visibleHeight * 0.96f).toInt()
        } else {
            (visibleHeight * 0.90f).toInt()
        }
        val minSheetHeight = (220f * density).toInt().coerceAtMost(parentHeight)
        val desiredSheetHeight = (targetVisibleHeight + obscuredBottomPx).coerceIn(minSheetHeight, parentHeight)

        val basePadH = (14f * density).toInt()
        val basePadTop = (14f * density).toInt()
        val basePadBottom = (10f * density).toInt()
        val targetPadBottom = basePadBottom + obscuredBottomPx

        if (kotlin.math.abs(lastAppliedPaddingBottom - targetPadBottom) >= 2 ||
            rootLayout.paddingBottom != targetPadBottom
        ) {
            lastAppliedPaddingBottom = targetPadBottom
            rootLayout.setPadding(basePadH, basePadTop, basePadH, targetPadBottom)
        }
        if (rootLayout.scrollY != 0) {
            rootLayout.scrollTo(0, 0)
        }

        if (kotlin.math.abs(lastAppliedSheetHeight - desiredSheetHeight) >= 2 ||
            bottomSheet.layoutParams.height != desiredSheetHeight
        ) {
            lastAppliedSheetHeight = desiredSheetHeight
            bottomSheet.layoutParams = bottomSheet.layoutParams.apply {
                height = desiredSheetHeight
            }
            bottomSheet.requestLayout()

            val behavior = BottomSheetBehavior.from(bottomSheet)
            behavior.peekHeight = desiredSheetHeight
            behavior.isFitToContents = true
            behavior.skipCollapsed = true
            behavior.state = BottomSheetBehavior.STATE_EXPANDED
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        HilmTransitionAnimator.cancelRunning(view)
        view.alpha = 0f
        view.animate().alpha(1f).setDuration(110L).start()

        storage = ShortcutStorage(requireContext())
        userAliases = storage.getAppAliases()
        learnedMatches = storage.getLearnedSearchMatches()
        timeScores = storage.getTimeBucketScores()
        hiddenPackages = storage.getHiddenPackages()
        recentPackages = recentApps.map { it.packageName }.filterNot { it in hiddenPackages }

        val rootLayout = view.findViewById<LinearLayout>(R.id.drawerRootLayout)
        val titleView = view.findViewById<TextView>(R.id.txtDrawerTitle)
        val stealthEcoBadge = view.findViewById<TextView>(R.id.txtStealthEcoBadge)
        val lockedBadge = view.findViewById<TextView>(R.id.txtTargetLockedBadge)
        val searchEdit = view.findViewById<HilmCommandEditText>(R.id.editSearchApps)
        val commandPrompt = view.findViewById<TextView>(R.id.txtCommandPrompt)
        val btnClear = view.findViewById<TextView>(R.id.btnClearCommand)
        val btnExecute = view.findViewById<TextView>(R.id.btnExecuteCommand)
        val commandBarContainer = view.findViewById<LaserSearchBarContainer>(R.id.commandBarContainer)
        val categoryChipsScroll = view.findViewById<HorizontalScrollView>(R.id.categoryChipsScroll)
        val categoryChipsContainer = view.findViewById<LinearLayout>(R.id.categoryChipsContainer)
        val commandCardsContainer = view.findViewById<LinearLayout>(R.id.commandCardsContainer)
        val emptyResultsView = view.findViewById<TextView>(R.id.txtEmptyResults)
        val recentHeader = view.findViewById<TextView>(R.id.txtRecentHeader)
        val recentRecycler = view.findViewById<RecyclerView>(R.id.recyclerRecentApps)
        val recycler = view.findViewById<RecyclerView>(R.id.recyclerApps)

        drawerAppsRecycler = recycler
        drawerRecentRecycler = recentRecycler
        drawerCategoryChipsScroll = categoryChipsScroll
        drawerCommandBarContainer = commandBarContainer
        drawerSearchEdit = searchEdit
        drawerEcoBadgeView = stealthEcoBadge

        val density = resources.displayMetrics.density
        val activeTheme = storage.getLauncherTheme()
        val effectiveIconPackId = when (activeTheme) {
            ShortcutStorage.THEME_DEFAULT -> storage.getSelectedIconPackId()
            ShortcutStorage.THEME_HAGALEL -> IconPackInfo.STYLE_HAGALEL_CARBON_STENCIL
            ShortcutStorage.THEME_AURA_QUARTZ -> IconPackInfo.STYLE_AURA_QUARTZ
            ShortcutStorage.THEME_FLORA_ETEREA -> IconPackInfo.STYLE_FLORA_BIOLUMINESCENT
            ShortcutStorage.THEME_KINTSUGI_LUNAR -> IconPackInfo.STYLE_KINTSUGI_LUNAR
            ShortcutStorage.THEME_RELOJOARIA_ASTRAL -> IconPackInfo.STYLE_ASTRAL_HOROLOGY
            else -> ""
        }
        val isLuna = activeTheme == ShortcutStorage.THEME_LUNA
        val isMaya = activeTheme == ShortcutStorage.THEME_MAYA
        val isIris = activeTheme == ShortcutStorage.THEME_IRIS
        val isHagalel = activeTheme == ShortcutStorage.THEME_HAGALEL
        val isAuraQuartz = activeTheme == ShortcutStorage.THEME_AURA_QUARTZ
        val isFloraEterea = activeTheme == ShortcutStorage.THEME_FLORA_ETEREA
        val isKintsugiLunar = activeTheme == ShortcutStorage.THEME_KINTSUGI_LUNAR
        val isRelojoariaAstral = activeTheme == ShortcutStorage.THEME_RELOJOARIA_ASTRAL

        val themePrimaryAccent = when {
            isLuna -> ContextCompat.getColor(requireContext(), R.color.luna_cyan)
            isMaya -> ContextCompat.getColor(requireContext(), R.color.maya_gold_honey)
            isIris -> ContextCompat.getColor(requireContext(), R.color.iris_cyan)
            isHagalel -> ContextCompat.getColor(requireContext(), R.color.hagalel_ember_orange)
            isAuraQuartz -> ContextCompat.getColor(requireContext(), R.color.aura_quartz_rose_gold)
            isFloraEterea -> ContextCompat.getColor(requireContext(), R.color.flora_emerald_glow)
            isKintsugiLunar -> ContextCompat.getColor(requireContext(), R.color.kintsugi_liquid_gold)
            isRelojoariaAstral -> ContextCompat.getColor(requireContext(), R.color.relojoaria_champagne_gold)
            else -> ContextCompat.getColor(requireContext(), R.color.hud_cyan)
        }
        val themeSecondaryAccent = when {
            isLuna -> Color.parseColor("#8B5CF6")
            isMaya -> ContextCompat.getColor(requireContext(), R.color.maya_copper)
            isIris -> ContextCompat.getColor(requireContext(), R.color.iris_copper)
            isHagalel -> ContextCompat.getColor(requireContext(), R.color.hagalel_tactical_red)
            isAuraQuartz -> ContextCompat.getColor(requireContext(), R.color.aura_quartz_lavender)
            isFloraEterea -> ContextCompat.getColor(requireContext(), R.color.flora_coral_glow)
            isKintsugiLunar -> ContextCompat.getColor(requireContext(), R.color.kintsugi_ivory_lunar)
            isRelojoariaAstral -> ContextCompat.getColor(requireContext(), R.color.relojoaria_lunar_silver)
            else -> ContextCompat.getColor(requireContext(), R.color.hud_amber)
        }
        val themePrimaryTextColor = when {
            isLuna -> ContextCompat.getColor(requireContext(), R.color.luna_white_blue)
            isMaya -> ContextCompat.getColor(requireContext(), R.color.maya_gold_light)
            isIris -> ContextCompat.getColor(requireContext(), R.color.iris_text_light)
            isHagalel -> ContextCompat.getColor(requireContext(), R.color.hagalel_titanium_white)
            isAuraQuartz -> ContextCompat.getColor(requireContext(), R.color.aura_quartz_pearl_white)
            isFloraEterea -> ContextCompat.getColor(requireContext(), R.color.flora_ivory_petal)
            isKintsugiLunar -> ContextCompat.getColor(requireContext(), R.color.kintsugi_ivory_lunar)
            isRelojoariaAstral -> ContextCompat.getColor(requireContext(), R.color.relojoaria_lunar_silver)
            else -> ContextCompat.getColor(requireContext(), R.color.hud_text_primary)
        }
        val themeCardSurfaceColor = when {
            isLuna -> Color.parseColor("#CC0A1424")
            isMaya -> Color.parseColor("#E6141923")
            isIris -> Color.parseColor("#CC071226")
            isHagalel -> Color.parseColor("#E6161922")
            isAuraQuartz -> Color.parseColor("#D6211325")
            isFloraEterea -> Color.parseColor("#D60D221B")
            isKintsugiLunar -> Color.parseColor("#EB18181D")
            isRelojoariaAstral -> Color.parseColor("#EB121D3D")
            else -> Color.parseColor("#E60B121F")
        }
        val themeSheetBgColor = when {
            isLuna -> Color.parseColor("#F205070B")
            isMaya -> Color.parseColor("#F20B0E14")
            isIris -> Color.parseColor("#EE040814")
            isHagalel -> Color.parseColor("#F50D0E12")
            isAuraQuartz -> Color.parseColor("#ED160D18")
            isFloraEterea -> Color.parseColor("#ED071410")
            isKintsugiLunar -> Color.parseColor("#F5111114")
            isRelojoariaAstral -> Color.parseColor("#F50B132B")
            else -> Color.parseColor("#F0070B12")
        }

        val initialStealthState = (activity?.application as? NossoUniversoApp)
            ?.stealthPowerManager
            ?.currentState
            ?: StealthPowerState()
        isStealthMode = initialStealthState.isStealthActive

        val primaryAccent = themePrimaryAccent
        val secondaryAccent = themeSecondaryAccent
        val primaryTextColor = themePrimaryTextColor
        val cardSurfaceColor = themeCardSurfaceColor

        val strokePx = density.toInt().coerceAtLeast(1)

        view.setBackgroundColor(themeSheetBgColor)
        titleView.text = title
        titleView.setTextColor(primaryAccent)
        recentHeader.setTextColor(secondaryAccent)
        commandPrompt.setTextColor(primaryAccent)
        btnExecute.setTextColor(primaryAccent)
        lockedBadge.setTextColor(secondaryAccent)

        commandBarContainer.stealthLowPowerMode = false
        commandBarContainer.configureStyle(
            surfaceColor = cardSurfaceColor,
            restingStrokeColor = withAlpha(primaryAccent, 128),
            cornerRadiusDp = when {
                isHagalel -> 4f
                isKintsugiLunar -> 6f
                isRelojoariaAstral -> 8f
                isFloraEterea -> 14f
                else -> 11f
            },
            promptView = commandPrompt,
            restingPromptColor = primaryAccent,
            activePrimaryColor = primaryAccent,
            activeSecondaryColor = secondaryAccent,
            activeCoreColor = primaryTextColor,
            tacticalNoGlow = isHagalel || isKintsugiLunar || isRelojoariaAstral
        )
        searchEdit.stealthLowPowerMode = false
        searchEdit.setTextColor(primaryTextColor)
        searchEdit.setHintTextColor(withAlpha(primaryTextColor, 136))
        portalOverlay?.stealthLowPowerMode = false

        btnExecute.background = GradientDrawable().apply {
            setColor(withAlpha(primaryAccent, 38))
            cornerRadius = (when {
                isHagalel -> 4f
                isKintsugiLunar -> 6f
                isRelojoariaAstral -> 8f
                isFloraEterea -> 10f
                else -> 8f
            }) * density
            setStroke(strokePx, withAlpha(primaryAccent, 160))
        }
        lockedBadge.background = GradientDrawable().apply {
            setColor(withAlpha(secondaryAccent, 32))
            cornerRadius = (when {
                isHagalel -> 4f
                isKintsugiLunar -> 5f
                isRelojoariaAstral -> 6f
                isFloraEterea -> 9f
                else -> 7f
            }) * density
            setStroke(strokePx, withAlpha(secondaryAccent, 140))
        }

        fun applyDrawerStealthVisuals(state: StealthPowerState) {
            val stealth = state.isStealthActive
            isStealthMode = stealth

            if (stealth) {
                stealthEcoBadge.text = getString(R.string.stealth_eco_badge_format, state.batteryPercent)
                stealthEcoBadge.setTextColor(StealthVisualPalette.COLOR_STEALTH_CYAN)
                stealthEcoBadge.background = GradientDrawable().apply {
                    setColor(StealthVisualPalette.COLOR_OLED_BLACK)
                    cornerRadius = 6f * density
                    setStroke(strokePx, StealthVisualPalette.COLOR_STEALTH_CYAN_DIM)
                }
                stealthEcoBadge.visibility = View.VISIBLE
            } else {
                stealthEcoBadge.visibility = View.GONE
            }

            recentAppsAdapter?.setAccentColor(primaryAccent)
            recentAppsAdapter?.setStealthLowPowerMode(stealth)
            mainAdapter?.setAccentColor(primaryAccent)
            mainAdapter?.setStealthLowPowerMode(stealth)
        }

        applyDrawerStealthVisuals(initialStealthState)

        if (!isLaunchMode) {
            commandPrompt.visibility = View.GONE
            btnExecute.visibility = View.GONE
            searchEdit.hint = getString(R.string.drawer_search_hint)
        } else {
            commandPrompt.visibility = View.VISIBLE
            searchEdit.hint = getString(R.string.command_hud_hint)
        }

        ViewCompat.setNestedScrollingEnabled(recentRecycler, false)
        ViewCompat.setNestedScrollingEnabled(recycler, true)

        val visibleRecentApps = recentApps.filterNot { it.packageName in hiddenPackages }
        val hasRecents = visibleRecentApps.isNotEmpty()
        recentHeader.visibility = if (hasRecents && !showingHiddenTab) View.VISIBLE else View.GONE
        recentRecycler.visibility = if (hasRecents && !showingHiddenTab) View.VISIBLE else View.GONE

        if (visibleRecentApps.isNotEmpty()) {
            val recentAdapter = AppAdapter(
                onAppClick = { app, anchorView -> handleAppSelection(app, anchorView) },
                onAppLongClick = { app -> showAppContextMenu(app) },
                itemLayoutResId = R.layout.item_app_drawer_recent,
                transitionConfig = transitionConfig
            )
            recentAdapter.setAccentColor(primaryAccent)
            recentAdapter.setIconPackStyle(effectiveIconPackId)
            recentAdapter.setStealthLowPowerMode(isStealthMode)
            recentAppsAdapter = recentAdapter
            recentRecycler.layoutManager =
                LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false)
            recentRecycler.adapter = recentAdapter
            recentAdapter.submitList(visibleRecentApps)
        }

        val adapter = AppAdapter(
            onAppClick = { app, anchorView -> handleAppSelection(app, anchorView) },
            onAppLongClick = { app -> showAppContextMenu(app) },
            transitionConfig = transitionConfig
        )
        adapter.setAccentColor(primaryAccent)
        adapter.setIconPackStyle(effectiveIconPackId)
        adapter.setStealthLowPowerMode(isStealthMode)
        mainAdapter = adapter
        recycler.layoutManager = GridLayoutManager(requireContext(), 4)
        recycler.adapter = adapter
        adapter.submitList(apps)

        val pushNotifBadges = {
            if (isAdded && ::storage.isInitialized) {
                val counts: Map<String, Int> = if (storage.isNotificationBadgesEnabled()) {
                    (apps.asSequence() + visibleRecentApps.asSequence())
                        .map { it.packageName }
                        .distinct()
                        .mapNotNull { pkg ->
                            val count = HilmNotificationHub.getCountForPackage(pkg)
                            if (count > 0) pkg to count else null
                        }
                        .toMap()
                } else {
                    emptyMap()
                }
                mainAdapter?.updateNotificationCounts(counts)
                recentAppsAdapter?.updateNotificationCounts(counts)
            }
        }
        pushNotifBadges()
        val notifListener = {
            if (isAdded) {
                view.post { pushNotifBadges() }
            }
            Unit
        }
        notificationObserver = notifListener
        HilmNotificationHub.addListener(notifListener)

        val basePadH = (14f * density).toInt()
        val basePadTop = (14f * density).toInt()
        val basePadBottom = (10f * density).toInt()
        rootLayout.setPadding(basePadH, basePadTop, basePadH, basePadBottom)

        val scrollSnapListener = object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                if (newState == RecyclerView.SCROLL_STATE_DRAGGING) {
                    snapPowerUpGridImmediately()
                }
            }
        }
        recycler.addOnScrollListener(scrollSnapListener)
        recentRecycler.addOnScrollListener(scrollSnapListener)

        categoryChipsScroll.setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                snapPowerUpBottomControlsImmediately()
            }
            false
        }
        commandBarContainer.setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                snapPowerUpBottomControlsImmediately()
            }
            false
        }
        commandBarContainer.setOnClickListener {
            snapPowerUpBottomControlsImmediately()
            if (!searchEdit.hasFocus()) {
                searchEdit.requestFocus()
            }
            val imm = context?.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.showSoftInput(searchEdit, InputMethodManager.SHOW_IMPLICIT)
        }
        searchEdit.setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                snapPowerUpBottomControlsImmediately()
            }
            false
        }
        searchEdit.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus) {
                snapPowerUpBottomControlsImmediately()
            }
            commandBarContainer.setSearchFocused(hasFocus)
        }
        searchEdit.onCharacterTypedListener = {
            commandBarContainer.onTypingActivity()
        }
        searchEdit.onTextStartedListener = {
            if (searchEdit.hasFocus()) {
                commandBarContainer.ensureFocusedLaserActive()
            }
        }
        searchEdit.onClearedToEmptyListener = {
            commandBarContainer.retractToRest()
        }

        var touchDownY = 0f
        recycler.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    touchDownY = event.y
                    if (v.canScrollVertically(-1) || v.canScrollVertically(1)) {
                        v.parent?.requestDisallowInterceptTouchEvent(true)
                    }
                }
                MotionEvent.ACTION_MOVE -> {
                    val dy = event.y - touchDownY
                    val shouldRecyclerHandle =
                        v.canScrollVertically(-1) || (dy < 0f && v.canScrollVertically(1))
                    v.parent?.requestDisallowInterceptTouchEvent(shouldRecyclerHandle)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.parent?.requestDisallowInterceptTouchEvent(false)
                }
            }
            false
        }

        fun pushTargetsToKeyboard(chips: List<KeyboardTargetChip>) {
            if (!isLaunchMode || !isAdded) return
            val imm = context?.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager ?: return
            val labels = ArrayList<String>(chips.size)
            val ids = ArrayList<String>(chips.size)
            val kinds = ArrayList<String>(chips.size)
            chips.take(3).forEach { chip ->
                labels.add(chip.chipLabel)
                ids.add(chip.id)
                kinds.add(chip.kind)
            }
            val bundle = Bundle().apply {
                putStringArrayList(HilmCommandContract.EXTRA_LABELS, labels)
                putStringArrayList(HilmCommandContract.EXTRA_IDS, ids)
                putStringArrayList(HilmCommandContract.EXTRA_KINDS, kinds)
            }
            imm.sendAppPrivateCommand(searchEdit, HilmCommandContract.ACTION_HUD_TARGETS, bundle)
        }

        fun renderCommandCards(result: HilmEvaluationResult) {
            commandCardsContainer.removeAllViews()
            if (!isLaunchMode || result.query.isBlank()) {
                commandCardsContainer.visibility = View.GONE
                return
            }

            fun makeCard(
                badge: String,
                badgeColor: Int,
                cardTitle: String,
                cardSub: String?,
                actionText: String,
                emphasized: Boolean,
                onTap: () -> Unit
            ): View {
                val card = LinearLayout(requireContext()).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = android.view.Gravity.CENTER_VERTICAL
                    val padH = (11f * density).toInt()
                    val padV = (9f * density).toInt()
                    setPadding(padH, padV, padH, padV)
                    background = GradientDrawable().apply {
                        setColor(if (emphasized) withAlpha(primaryAccent, 30) else cardSurfaceColor)
                        cornerRadius = (when {
                            isHagalel -> 4f
                            isKintsugiLunar -> 6f
                            isRelojoariaAstral -> 8f
                            else -> 10f
                        }) * density
                        setStroke(
                            strokePx,
                            if (emphasized) primaryAccent else withAlpha(primaryAccent, 72)
                        )
                    }
                    val lp = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                    lp.bottomMargin = (5f * density).toInt()
                    layoutParams = lp
                    setOnClickListener { onTap() }
                }

                val badgeTv = TextView(requireContext()).apply {
                    text = badge
                    textSize = 10f
                    setTypeface(null, android.graphics.Typeface.BOLD)
                    setTextColor(badgeColor)
                    setPadding((6f * density).toInt(), (2f * density).toInt(), (6f * density).toInt(), (2f * density).toInt())
                    background = GradientDrawable().apply {
                        setColor(withAlpha(badgeColor, 34))
                        cornerRadius = (when {
                            isHagalel -> 3f
                            isKintsugiLunar -> 4f
                            isRelojoariaAstral -> 5f
                            else -> 6f
                        }) * density
                        setStroke(strokePx, withAlpha(badgeColor, 120))
                    }
                }
                card.addView(badgeTv)

                val textCol = LinearLayout(requireContext()).apply {
                    orientation = LinearLayout.VERTICAL
                    val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    lp.marginStart = (9f * density).toInt()
                    lp.marginEnd = (8f * density).toInt()
                    layoutParams = lp
                }
                val titleTv = TextView(requireContext()).apply {
                    text = cardTitle
                    textSize = 13f
                    setTypeface(null, android.graphics.Typeface.BOLD)
                    setTextColor(primaryTextColor)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                }
                textCol.addView(titleTv)
                if (!cardSub.isNullOrBlank()) {
                    val subTv = TextView(requireContext()).apply {
                        text = cardSub
                        textSize = 11f
                        setTextColor(withAlpha(primaryTextColor, 175))
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                    }
                    textCol.addView(subTv)
                }
                card.addView(textCol)

                val actionTv = TextView(requireContext()).apply {
                    text = actionText
                    textSize = 10.5f
                    setTypeface(null, android.graphics.Typeface.BOLD)
                    setTextColor(primaryAccent)
                }
                card.addView(actionTv)
                return card
            }

            result.calcResult?.let { calc ->
                commandCardsContainer.addView(
                    makeCard(
                        badge = getString(R.string.drawer_cmd_badge_math),
                        badgeColor = secondaryAccent,
                        cardTitle = "= ${calc.formattedResult}",
                        cardSub = getString(R.string.drawer_cmd_calc_sub_format, calc.expression),
                        actionText = getString(R.string.drawer_cmd_action_copy),
                        emphasized = result.lockedTarget?.id == calc.id,
                        onTap = { copyCalcResult(calc) }
                    )
                )
            }

            result.dynamicCommands.forEach { dyn ->
                commandCardsContainer.addView(
                    makeCard(
                        badge = dyn.badge,
                        badgeColor = secondaryAccent,
                        cardTitle = dyn.title,
                        cardSub = dyn.subtitle,
                        actionText = getString(R.string.drawer_cmd_action_execute),
                        emphasized = result.lockedTarget?.id == dyn.id,
                        onTap = { executeDynamicCommand(dyn.payload) }
                    )
                )
            }

            result.quickActions.forEach { action ->
                commandCardsContainer.addView(
                    makeCard(
                        badge = action.badge,
                        badgeColor = primaryAccent,
                        cardTitle = action.title,
                        cardSub = action.subtitle,
                        actionText = getString(R.string.drawer_cmd_action_open),
                        emphasized = result.lockedTarget?.id == action.id,
                        onTap = { executeQuickAction(action.actionId) }
                    )
                )
            }

            val topApp = result.lockedTarget as? HilmCommandEntry.AppMatch
            if (topApp != null) {
                val hint = topApp.matchedHint
                commandCardsContainer.addView(
                    makeCard(
                        badge = getString(R.string.drawer_cmd_target_one_badge),
                        badgeColor = primaryAccent,
                        cardTitle = topApp.app.label,
                        cardSub = if (hint != null) {
                            getString(R.string.drawer_cmd_top_app_sub_hint, hint)
                        } else {
                            getString(R.string.drawer_cmd_top_app_sub)
                        },
                        actionText = getString(R.string.drawer_cmd_action_open),
                        emphasized = true,
                        onTap = { handleAppSelection(topApp.app, searchEdit) }
                    )
                )
            }

            commandCardsContainer.visibility =
                if (commandCardsContainer.childCount > 0) View.VISIBLE else View.GONE
        }

        fun getAppsForActiveFilter(): List<AppInfo> {
            return if (showingHiddenTab) {
                apps.filter { it.packageName in hiddenPackages }
            } else {
                val visible = apps.filterNot { it.packageName in hiddenPackages }
                if (selectedCategory == AppCategory.ALL) {
                    visible
                } else {
                    visible.filter { it.category == selectedCategory }
                }
            }
        }

        fun renderCategoryChips(onChipSelected: () -> Unit) {
            categoryChipsContainer.removeAllViews()
            val chipPadH = (11f * density).toInt()
            val chipPadV = (5f * density).toInt()
            val chipMarginEnd = (6f * density).toInt()

            fun addChip(label: String, selected: Boolean, accentTint: Int, onClick: () -> Unit) {
                val tv = TextView(requireContext()).apply {
                    text = label
                    textSize = 11.5f
                    setTypeface(null, if (selected) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
                    setTextColor(if (selected) accentTint else withAlpha(primaryTextColor, 185))
                    setPadding(chipPadH, chipPadV, chipPadH, chipPadV)
                    background = GradientDrawable().apply {
                        setColor(if (selected) withAlpha(accentTint, 40) else cardSurfaceColor)
                        cornerRadius = (when {
                            isHagalel -> 4f
                            isKintsugiLunar -> 6f
                            isRelojoariaAstral -> 7f
                            else -> 8f
                        }) * density
                        setStroke(
                            strokePx,
                            if (selected) accentTint else withAlpha(primaryTextColor, 54)
                        )
                    }
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply {
                        marginEnd = chipMarginEnd
                    }
                    setOnClickListener {
                        snapPowerUpBottomControlsImmediately()
                        onClick()
                    }
                }
                categoryChipsContainer.addView(tv)
            }

            AppCategory.values().forEach { cat ->
                val active = !showingHiddenTab && selectedCategory == cat
                addChip(getString(cat.labelRes), active, primaryAccent) {
                    showingHiddenTab = false
                    selectedCategory = cat
                    onChipSelected()
                }
            }

            if (hiddenPackages.isNotEmpty() || initialShowHiddenOnly) {
                addChip(
                    getString(R.string.drawer_hidden_toggle_show, hiddenPackages.size),
                    showingHiddenTab,
                    secondaryAccent
                ) {
                    showingHiddenTab = true
                    onChipSelected()
                }
            }
        }

        fun evaluateAndRender(rawQuery: String) {
            currentQuery = rawQuery
            val scopedApps = getAppsForActiveFilter()
            val activeLanguage = HilmLocaleManager.resolveEffectiveLanguage(storage)
            val result = HilmCommandEngine.evaluate(
                rawQuery = rawQuery,
                apps = scopedApps,
                recentPackages = recentPackages,
                userAliases = userAliases,
                learnedMatches = learnedMatches,
                timeScores = timeScores,
                timeBucket = storage.getCurrentTimeBucket(),
                language = activeLanguage,
                ptFallbackEnabled = storage.isCommandPtFallbackEnabled(),
                context = requireContext()
            )
            latestEval = result

            val lockedAppPkg = if (isLaunchMode && rawQuery.isNotBlank()) {
                (result.lockedTarget as? HilmCommandEntry.AppMatch)?.app?.packageName
            } else {
                null
            }
            adapter.submitFiltered(result.rankedApps, highlightPackage = lockedAppPkg)
            recycler.scrollToPosition(0)

            val showRecentsNow =
                hasRecents && rawQuery.isBlank() && !showingHiddenTab && selectedCategory == AppCategory.ALL
            recentHeader.visibility = if (showRecentsNow) View.VISIBLE else View.GONE
            recentRecycler.visibility = if (showRecentsNow) View.VISIBLE else View.GONE

            btnClear.visibility = if (rawQuery.isNotEmpty()) View.VISIBLE else View.GONE

            if (isLaunchMode) {
                val locked = result.lockedTarget
                if (rawQuery.isNotBlank() && locked != null) {
                    val lockedLabel = when (locked) {
                        is HilmCommandEntry.CalcResult -> "= ${locked.formattedResult}"
                        is HilmCommandEntry.DynamicCommand -> locked.title
                        is HilmCommandEntry.QuickAction -> locked.title
                        is HilmCommandEntry.AppMatch -> locked.app.label
                    }
                    lockedBadge.text = getString(R.string.drawer_cmd_locked_format, lockedLabel)
                    lockedBadge.visibility = View.VISIBLE
                    btnExecute.visibility = View.VISIBLE
                } else {
                    lockedBadge.visibility = View.GONE
                    btnExecute.visibility = View.GONE
                }
                renderCommandCards(result)
                pushTargetsToKeyboard(result.topKeyboardTargets)
            } else {
                lockedBadge.visibility = View.GONE
                btnExecute.visibility = View.GONE
                commandCardsContainer.visibility = View.GONE
            }

            val nothingFound =
                result.rankedApps.isEmpty() &&
                    result.calcResult == null &&
                    result.dynamicCommands.isEmpty() &&
                    result.quickActions.isEmpty()
            recycler.visibility = if (result.rankedApps.isEmpty()) View.GONE else View.VISIBLE
            emptyResultsView.visibility = if (nothingFound) View.VISIBLE else View.GONE
            if (nothingFound) {
                emptyResultsView.text = if (showingHiddenTab && rawQuery.isBlank()) {
                    getString(R.string.drawer_hidden_empty_short)
                } else {
                    getString(R.string.command_hud_empty)
                }
            }
        }

        val rebuildChipsAndEvaluate = {
            hiddenPackages = storage.getHiddenPackages()
            recentPackages = recentApps.map { it.packageName }.filterNot { it in hiddenPackages }
            recentAppsAdapter?.submitList(recentApps.filterNot { it.packageName in hiddenPackages })
            lateinit var renderChipsFn: () -> Unit
            renderChipsFn = {
                renderCategoryChips {
                    renderChipsFn()
                    evaluateAndRender(currentQuery)
                }
            }
            renderChipsFn()
            evaluateAndRender(currentQuery)
        }
        refreshFilterCallback = rebuildChipsAndEvaluate
        rebuildChipsAndEvaluate()

        val stealthManager = (activity?.application as? NossoUniversoApp)?.stealthPowerManager
        if (stealthManager != null) {
            val listener: (StealthPowerState) -> Unit = { state ->
                if (isAdded) {
                    applyDrawerStealthVisuals(state)
                }
            }
            stealthObserver = listener
            stealthManager.addListener(notifyImmediately = false, listener = listener)
        }

        fun executeLockedTarget(): Boolean {
            val eval = latestEval
            val locked = eval?.lockedTarget
            if (locked != null) {
                return executeEntry(locked, searchEdit)
            }
            val firstApp = adapter.getFirstFilteredApp() ?: return false
            handleAppSelection(firstApp, searchEdit)
            return true
        }

        btnClear.setOnClickListener {
            searchEdit.setText("")
            commandBarContainer.retractToRest()
        }

        btnExecute.setOnClickListener {
            executeLockedTarget()
        }

        searchEdit.onPrivateCommandListener = { action, data ->
            if (action == HilmCommandContract.ACTION_HUD_EXECUTE_TARGET && data != null) {
                val id = data.getString(HilmCommandContract.EXTRA_ID).orEmpty()
                val kind = data.getString(HilmCommandContract.EXTRA_KIND).orEmpty()
                executeByTargetId(id, kind, searchEdit)
                true
            } else {
                false
            }
        }

        searchEdit.setOnEditorActionListener { _, actionId, event ->
            val isSearchOrEnter =
                actionId == EditorInfo.IME_ACTION_SEARCH ||
                    actionId == EditorInfo.IME_ACTION_GO ||
                    actionId == EditorInfo.IME_ACTION_DONE ||
                    (event != null &&
                        event.keyCode == KeyEvent.KEYCODE_ENTER &&
                        event.action == KeyEvent.ACTION_DOWN)
            if (isSearchOrEnter) {
                executeLockedTarget()
            } else {
                false
            }
        }

        searchEdit.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                if (!s.isNullOrEmpty()) {
                    snapPowerUpBottomControlsImmediately()
                }
                evaluateAndRender(s?.toString().orEmpty())
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })

        // Initial evaluation already executed in rebuildChipsAndEvaluate()

        if (isLaunchMode && focusCommandBar) {
            searchEdit.post {
                if (!isAdded) return@post
                searchEdit.requestFocus()
                val imm = context?.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                imm?.showSoftInput(searchEdit, InputMethodManager.SHOW_IMPLICIT)
            }
            searchEdit.postDelayed({
                if (!isAdded) return@postDelayed
                latestEval?.let { pushTargetsToKeyboard(it.topKeyboardTargets) }
            }, 180L)
        }
    }

    private fun executeByTargetId(id: String, kind: String, anchorView: View): Boolean {
        when (kind) {
            HilmCommandContract.KIND_CALC -> {
                val calc = latestEval?.calcResult ?: return false
                copyCalcResult(calc)
                return true
            }
            HilmCommandContract.KIND_DYNAMIC -> {
                executeDynamicCommand(id)
                return true
            }
            HilmCommandContract.KIND_ACTION -> {
                val actionId = HilmCommandActionId.fromId(id) ?: return false
                executeQuickAction(actionId)
                return true
            }
            HilmCommandContract.KIND_APP -> {
                val app = apps.firstOrNull { it.packageName == id } ?: return false
                handleAppSelection(app, anchorView)
                return true
            }
        }
        return false
    }

    private fun executeEntry(entry: HilmCommandEntry, anchorView: View): Boolean {
        return when (entry) {
            is HilmCommandEntry.CalcResult -> {
                copyCalcResult(entry)
                true
            }
            is HilmCommandEntry.DynamicCommand -> {
                executeDynamicCommand(entry.payload)
                true
            }
            is HilmCommandEntry.QuickAction -> {
                executeQuickAction(entry.actionId)
                true
            }
            is HilmCommandEntry.AppMatch -> {
                handleAppSelection(entry.app, anchorView)
                true
            }
        }
    }

    private fun executeDynamicCommand(payload: String) {
        val ctx = context ?: return
        when {
            payload.startsWith("timer:") -> {
                val seconds = payload.removePrefix("timer:").toIntOrNull() ?: return
                val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
                    putExtra(AlarmClock.EXTRA_LENGTH, seconds)
                    putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                try {
                    ctx.startActivity(intent)
                    dismissAllowingStateLoss()
                } catch (_: Exception) {
                    Toast.makeText(ctx, R.string.drawer_cmd_timer_unavailable_short, Toast.LENGTH_SHORT).show()
                }
            }
            payload.startsWith("alarm:") -> {
                val parts = payload.removePrefix("alarm:").split(":")
                val hour = parts.getOrNull(0)?.toIntOrNull() ?: return
                val minute = parts.getOrNull(1)?.toIntOrNull() ?: 0
                val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                    putExtra(AlarmClock.EXTRA_HOUR, hour)
                    putExtra(AlarmClock.EXTRA_MINUTES, minute)
                    putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                try {
                    ctx.startActivity(intent)
                    dismissAllowingStateLoss()
                } catch (_: Exception) {
                    Toast.makeText(ctx, R.string.drawer_cmd_alarm_unavailable_short, Toast.LENGTH_SHORT).show()
                }
            }
            payload.startsWith("dial:") -> {
                val num = payload.removePrefix("dial:").trim()
                val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(num)}")).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                try {
                    ctx.startActivity(intent)
                    dismissAllowingStateLoss()
                } catch (_: Exception) {
                    Toast.makeText(ctx, R.string.drawer_cmd_dial_unavailable_short, Toast.LENGTH_SHORT).show()
                }
            }
            payload.startsWith("web:") -> {
                val q = payload.removePrefix("web:").trim()
                val url = "https://www.google.com/search?q=${Uri.encode(q)}"
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                try {
                    ctx.startActivity(intent)
                    dismissAllowingStateLoss()
                } catch (_: Exception) {
                    Toast.makeText(ctx, R.string.drawer_cmd_web_unavailable_short, Toast.LENGTH_SHORT).show()
                }
            }
            else -> {
                onExecuteDynamicCommand?.invoke(payload)
            }
        }
    }

    private fun copyCalcResult(calc: HilmCommandEntry.CalcResult) {
        val ctx = context ?: return
        val clipboard = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText(ctx.getString(R.string.drawer_cmd_calc_clip_label), calc.copyValue))
        Toast.makeText(ctx, ctx.getString(R.string.drawer_cmd_copied_format, calc.copyValue), Toast.LENGTH_SHORT).show()
    }

    private fun executeQuickAction(actionId: HilmCommandActionId) {
        if (onCommandAction != null) {
            dismissAllowingStateLoss()
            onCommandAction.invoke(actionId)
            return
        }
        val intentAction = when (actionId) {
            HilmCommandActionId.WIFI -> Settings.ACTION_WIFI_SETTINGS
            HilmCommandActionId.BLUETOOTH -> Settings.ACTION_BLUETOOTH_SETTINGS
            HilmCommandActionId.DISPLAY -> Settings.ACTION_DISPLAY_SETTINGS
            HilmCommandActionId.SOUND -> Settings.ACTION_SOUND_SETTINGS
            HilmCommandActionId.BATTERY -> Intent.ACTION_POWER_USAGE_SUMMARY
            else -> Settings.ACTION_SETTINGS
        }
        try {
            startActivity(Intent(intentAction).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            dismissAllowingStateLoss()
        } catch (_: Exception) {
            Toast.makeText(requireContext(), R.string.drawer_cmd_action_unavailable, Toast.LENGTH_SHORT).show()
        }
    }

    private fun handleAppSelection(app: AppInfo, anchorView: View) {
        if (isLaunchMode && ::storage.isInitialized) {
            storage.recordTimeLaunch(app.packageName)
            if (currentQuery.isNotBlank()) {
                storage.recordSearchSelection(currentQuery, app.packageName)
            }
        }
        if (!isLaunchMode) {
            (anchorView as? ElectricIconTouchFrame)?.resetImmediate()
            onSelectApp(app, anchorView)
            dismiss()
            return
        }
        if (isLaunching) return
        isLaunching = true

        val ctx = context
        if (anchorView is ElectricIconTouchFrame) {
            if (ctx == null || HilmTransitionAnimator.isSystemReducedMotionEnabled(ctx)) {
                anchorView.resetImmediate()
                onSelectApp(app, anchorView)
                isLaunching = false
                dismissAllowingStateLoss()
                return
            }
            val delayMs = if (isStealthMode) 70L else 120L
            anchorView.triggerOverloadLaunch(launchDelayMs = delayMs) {
                if (isAdded) {
                    onSelectApp(app, anchorView)
                }
                anchorView.postDelayed({
                    isLaunching = false
                    if (isAdded) {
                        dismissAllowingStateLoss()
                    }
                }, 45L)
            }
            return
        }

        val overlay = portalOverlay
        if (overlay == null || ctx == null || !HilmTransitionAnimator.shouldAnimate(ctx, transitionConfig)) {
            onSelectApp(app, anchorView)
            isLaunching = false
            dismissAllowingStateLoss()
            return
        }

        overlay.stealthLowPowerMode = false
        val cappedConfig = transitionConfig.copy(
            durationMs = transitionConfig.durationMs.coerceAtMost(175)
        )
        overlay.playLaunchTransition(
            originView = anchorView,
            iconDrawable = app.icon,
            config = cappedConfig,
            onLaunch = {
                if (isAdded) {
                    onSelectApp(app, anchorView)
                }
            },
            onFinished = {
                isLaunching = false
                if (isAdded) {
                    dismissAllowingStateLoss()
                }
            }
        )
    }

    override fun onResume() {
        super.onResume()
        (activity?.application as? NossoUniversoApp)?.stealthPowerManager?.refreshState()
        schedulePowerUpCascade()
    }

    override fun onPause() {
        clearPendingPowerUpPreDraw()
        snapAllPowerUpImmediately()
        super.onPause()
    }

    private fun schedulePowerUpCascade() {
        clearPendingPowerUpPreDraw()
        val root = view ?: return
        val ctx = context ?: return
        if (HilmTransitionAnimator.isSystemReducedMotionEnabled(ctx)) {
            snapAllPowerUpImmediately()
            return
        }

        val density = resources.displayMetrics.density
        val slideOffsetPx = 24f * density
        drawerCategoryChipsScroll?.apply {
            animate().cancel()
            translationY = slideOffsetPx
            alpha = 0f
        }
        drawerCommandBarContainer?.apply {
            animate().cancel()
            translationY = slideOffsetPx
            alpha = 0f
        }

        val vto = root.viewTreeObserver
        if (!vto.isAlive) {
            snapAllPowerUpImmediately()
            return
        }

        var layoutAttempts = 0
        val listener = object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                if (!isAdded || view == null) {
                    clearPendingPowerUpPreDraw()
                    return true
                }
                val appsRecycler = drawerAppsRecycler
                val recentRecycler = drawerRecentRecycler
                val waitingForApps =
                    (mainAdapter?.itemCount ?: 0) > 0 &&
                        appsRecycler?.visibility == View.VISIBLE &&
                        (appsRecycler.childCount == 0)
                val waitingForRecent =
                    (recentAppsAdapter?.itemCount ?: 0) > 0 &&
                        recentRecycler?.visibility == View.VISIBLE &&
                        (recentRecycler.childCount == 0)

                if ((waitingForApps || waitingForRecent) && layoutAttempts < 2) {
                    layoutAttempts++
                    return true
                }

                clearPendingPowerUpPreDraw()
                runPowerUpCascadeOnVisibleChildren()
                return true
            }
        }
        powerUpPreDrawTarget = root
        powerUpPreDrawListener = listener
        vto.addOnPreDrawListener(listener)
    }

    private fun runPowerUpCascadeOnVisibleChildren() {
        val density = resources.displayMetrics.density
        val initialShiftPx = 20f * density
        val rowTolerancePx = (12f * density).toInt().coerceAtLeast(4)
        val location = IntArray(2)

        data class GridEntry(val view: View, val topY: Int, val leftX: Int)

        val entries = mutableListOf<GridEntry>()
        drawerRecentRecycler?.takeIf { it.visibility == View.VISIBLE }?.let { rv ->
            for (i in 0 until rv.childCount) {
                val child = rv.getChildAt(i)
                if (child.visibility == View.VISIBLE) {
                    child.getLocationOnScreen(location)
                    entries.add(GridEntry(child, location[1], location[0]))
                }
            }
        }
        drawerAppsRecycler?.takeIf { it.visibility == View.VISIBLE }?.let { rv ->
            for (i in 0 until rv.childCount) {
                val child = rv.getChildAt(i)
                if (child.visibility == View.VISIBLE) {
                    child.getLocationOnScreen(location)
                    entries.add(GridEntry(child, location[1], location[0]))
                }
            }
        }

        entries.sortWith(compareBy<GridEntry> { it.topY }.thenBy { it.leftX })

        val rows = mutableListOf<MutableList<View>>()
        var currentRowY = Int.MIN_VALUE
        for (entry in entries) {
            if (rows.isEmpty() || kotlin.math.abs(entry.topY - currentRowY) > rowTolerancePx) {
                rows.add(mutableListOf(entry.view))
                currentRowY = entry.topY
            } else {
                rows.last().add(entry.view)
            }
        }

        if (isStealthMode) {
            rows.forEach { rowViews ->
                rowViews.forEach { child ->
                    child.animate().cancel()
                    child.scaleX = 0.96f
                    child.scaleY = 0.96f
                    child.translationY = 0f
                    child.alpha = 0f
                    child.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .alpha(1f)
                        .setStartDelay(0L)
                        .setDuration(110L)
                        .setInterpolator(fastStealthDecelerate)
                        .start()
                    child.findViewById<ElectricIconTouchFrame?>(R.id.electricIconFrame)?.cancelIgnitionPulse()
                }
            }
        } else {
            rows.forEachIndexed { rowIndex, rowViews ->
                val rowDelay = rowIndex * 25L
                rowViews.forEach { child ->
                    child.animate().cancel()
                    child.scaleX = 0.85f
                    child.scaleY = 0.85f
                    child.translationY = initialShiftPx
                    child.alpha = 0f
                    child.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .translationY(0f)
                        .alpha(1f)
                        .setStartDelay(rowDelay)
                        .setDuration(220L)
                        .setInterpolator(powerUpOvershoot)
                        .start()

                    val electricFrame = child.findViewById<ElectricIconTouchFrame?>(R.id.electricIconFrame)
                    electricFrame?.triggerIgnitionPulse(startDelayMs = rowDelay + 145L)
                }
            }
        }

        val lastRowDelay = if (isStealthMode || rows.isEmpty()) 0L else (rows.size - 1) * 25L
        val bottomBaseDelay = if (isStealthMode || rows.isEmpty()) 0L else lastRowDelay + 25L
        val slideOffsetPx = 24f * density

        drawerCategoryChipsScroll?.let { chipsScroll ->
            chipsScroll.animate().cancel()
            chipsScroll.translationY = slideOffsetPx
            chipsScroll.alpha = 0f
            chipsScroll.animate()
                .translationY(0f)
                .alpha(1f)
                .setStartDelay(bottomBaseDelay)
                .setDuration(220L)
                .setInterpolator(fastOutSlowIn)
                .start()
        }
        drawerCommandBarContainer?.let { commandBar ->
            commandBar.animate().cancel()
            commandBar.translationY = slideOffsetPx
            commandBar.alpha = 0f
            commandBar.animate()
                .translationY(0f)
                .alpha(1f)
                .setStartDelay(bottomBaseDelay + 20L)
                .setDuration(220L)
                .setInterpolator(fastOutSlowIn)
                .start()
        }
    }

    private fun snapPowerUpGridImmediately() {
        clearPendingPowerUpPreDraw()
        listOfNotNull(drawerRecentRecycler, drawerAppsRecycler).forEach { rv ->
            for (i in 0 until rv.childCount) {
                val child = rv.getChildAt(i)
                child.animate().cancel()
                child.scaleX = 1f
                child.scaleY = 1f
                child.translationY = 0f
                child.alpha = 1f
                child.findViewById<ElectricIconTouchFrame?>(R.id.electricIconFrame)?.cancelIgnitionPulse()
            }
        }
    }

    private fun snapPowerUpBottomControlsImmediately() {
        drawerCategoryChipsScroll?.let {
            it.animate().cancel()
            it.translationY = 0f
            it.alpha = 1f
        }
        drawerCommandBarContainer?.let {
            it.animate().cancel()
            it.translationY = 0f
            it.alpha = 1f
        }
    }

    private fun snapAllPowerUpImmediately() {
        snapPowerUpGridImmediately()
        snapPowerUpBottomControlsImmediately()
    }

    private fun clearPendingPowerUpPreDraw() {
        val listener = powerUpPreDrawListener ?: return
        val target = powerUpPreDrawTarget
        if (target != null && target.viewTreeObserver.isAlive) {
            target.viewTreeObserver.removeOnPreDrawListener(listener)
        }
        powerUpPreDrawListener = null
        powerUpPreDrawTarget = null
    }

    private fun notifyDrawerClosedIfNeeded() {
        if (!hasNotifiedDrawerClosed) {
            hasNotifiedDrawerClosed = true
            onDrawerClosed?.invoke()
        }
    }

    override fun onDismiss(dialog: DialogInterface) {
        wasImeVisible = false
        clearPendingPowerUpPreDraw()
        cleanupPortalOverlay()
        notifyDrawerClosedIfNeeded()
        super.onDismiss(dialog)
    }

    override fun onDestroyView() {
        wasImeVisible = false
        clearPendingPowerUpPreDraw()
        snapAllPowerUpImmediately()
        drawerCommandBarContainer?.cancelAnimations()
        drawerAppsRecycler = null
        drawerRecentRecycler = null
        drawerCategoryChipsScroll = null
        drawerCommandBarContainer = null
        drawerSearchEdit = null
        drawerEcoBadgeView = null
        stealthObserver?.let { observer ->
            (activity?.application as? NossoUniversoApp)?.stealthPowerManager?.removeListener(observer)
        }
        stealthObserver = null
        notificationObserver?.let { HilmNotificationHub.removeListener(it) }
        notificationObserver = null
        refreshFilterCallback = null
        val decor = dialog?.window?.decorView
        viewportLayoutListener?.let { listener ->
            if (decor != null && decor.viewTreeObserver.isAlive) {
                decor.viewTreeObserver.removeOnGlobalLayoutListener(listener)
            }
        }
        viewportLayoutListener = null
        if (decor != null) {
            ViewCompat.setOnApplyWindowInsetsListener(decor, null)
        }
        lastAppliedSheetHeight = -1
        lastAppliedPaddingBottom = -1
        cleanupPortalOverlay()
        notifyDrawerClosedIfNeeded()
        super.onDestroyView()
    }

    private fun cleanupPortalOverlay() {
        isLaunching = false
        val overlay = portalOverlay ?: return
        portalOverlay = null
        overlay.cancelPortal()
        (overlay.parent as? ViewGroup)?.removeView(overlay)
    }

    private fun showAppContextMenu(app: AppInfo) {
        val launcherApp = requireActivity().application as? NossoUniversoApp
        val shortcuts: List<AppShortcutItem> =
            launcherApp?.appRepository?.loadAppShortcuts(app.packageName).orEmpty()
        val activeNotifs = if (::storage.isInitialized && storage.isNotificationBadgesEnabled()) {
            HilmNotificationHub.getNotificationsForPackage(app.packageName).take(2)
        } else {
            emptyList()
        }
        val isHidden = ::storage.isInitialized && app.packageName in storage.getHiddenPackages()

        val labels = mutableListOf<String>()
        val actions = mutableListOf<() -> Unit>()

        activeNotifs.forEach { notif ->
            val preview = buildString {
                if (notif.title.isNotBlank()) append(notif.title)
                if (notif.text.isNotBlank()) {
                    if (isNotEmpty()) append(": ")
                    append(notif.text)
                }
            }.ifBlank { getString(R.string.notification_active_fallback) }.let {
                if (it.length > 44) "${it.take(44)}…" else it
            }
            labels.add("🔔 $preview")
            actions.add {
                try {
                    if (notif.contentIntent != null) {
                        notif.contentIntent.send()
                    } else {
                        launcherApp?.appRepository?.launchApp(app.packageName, app.activityName)
                    }
                    dismissAllowingStateLoss()
                } catch (_: Exception) {
                    launcherApp?.appRepository?.launchApp(app.packageName, app.activityName)
                    dismissAllowingStateLoss()
                }
            }
        }
        if (activeNotifs.isNotEmpty()) {
            labels.add(getString(R.string.drawer_ctx_clear_notifs_format, app.label))
            actions.add {
                HilmNotificationHub.dismissPackageNotifications(app.packageName)
            }
        }

        shortcuts.forEach { sc ->
            labels.add("⚡ ${sc.shortLabel}")
            actions.add {
                val ok = launcherApp?.appRepository?.launchAppShortcut(sc) == true
                if (ok) {
                    dismissAllowingStateLoss()
                } else {
                    Toast.makeText(requireContext(), R.string.shortcut_unavailable_toast, Toast.LENGTH_SHORT).show()
                }
            }
        }

        if (onPinShortcut != null) {
            labels.add(getString(R.string.drawer_pin_action))
            actions.add {
                onPinShortcut.invoke(app)
                dismiss()
            }
        }
        labels.add(getString(R.string.drawer_ctx_define_alias))
        actions.add { showAliasDialog(app) }

        if (::storage.isInitialized) {
            labels.add(getString(if (isHidden) R.string.drawer_unhide_action else R.string.drawer_hide_action))
            actions.add {
                if (isHidden) {
                    storage.unhideApp(app.packageName)
                    Toast.makeText(
                        requireContext(),
                        getString(R.string.drawer_app_returned_short, app.label),
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    storage.hideApp(app.packageName)
                    Toast.makeText(
                        requireContext(),
                        getString(R.string.drawer_app_hidden_short, app.label),
                        Toast.LENGTH_SHORT
                    ).show()
                }
                hiddenPackages = storage.getHiddenPackages()
                onHiddenAppsChanged?.invoke()
                refreshFilterCallback?.invoke()
            }
        }

        labels.add(getString(R.string.drawer_ctx_app_info))
        actions.add {
            try {
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.parse("package:${app.packageName}")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                startActivity(intent)
                dismiss()
            } catch (_: Exception) {
                Toast.makeText(
                    requireContext(),
                    R.string.drawer_ctx_app_info_error,
                    Toast.LENGTH_SHORT
                ).show()
            }
        }

        labels.add(getString(R.string.drawer_ctx_uninstall))
        actions.add {
            try {
                val intent = Intent(Intent.ACTION_DELETE).apply {
                    data = Uri.parse("package:${app.packageName}")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                startActivity(intent)
                dismiss()
            } catch (_: Exception) {
                Toast.makeText(
                    requireContext(),
                    R.string.drawer_ctx_uninstall_error,
                    Toast.LENGTH_SHORT
                ).show()
            }
        }

        AlertDialog.Builder(requireContext())
            .setTitle(app.label)
            .setItems(labels.toTypedArray()) { _, which ->
                actions.getOrNull(which)?.invoke()
            }
            .show()
    }

    private fun showAliasDialog(app: AppInfo) {
        val existing = if (::storage.isInitialized) {
            storage.getAliasesForPackage(app.packageName).joinToString(", ")
        } else {
            ""
        }
        val input = EditText(requireContext()).apply {
            inputType = InputType.TYPE_CLASS_TEXT
            hint = getString(R.string.drawer_aliases_hint)
            setText(existing)
            setSelection(text.length)
            val pad = (18 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 2, pad, pad / 2)
        }

        AlertDialog.Builder(requireContext())
            .setTitle(getString(R.string.drawer_ctx_aliases_title_format, app.label))
            .setMessage(R.string.drawer_alias_dialog_msg)
            .setView(input)
            .setPositiveButton(R.string.save_btn) { _, _ ->
                if (::storage.isInitialized) {
                    userAliases = storage.setAliasesForPackage(app.packageName, input.text.toString())
                    val searchField = view?.findViewById<HilmCommandEditText>(R.id.editSearchApps)
                    val cur = searchField?.text?.toString().orEmpty()
                    searchField?.setText(cur)
                    searchField?.setSelection(cur.length)
                    Toast.makeText(requireContext(), R.string.drawer_alias_saved_short, Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton(R.string.cancel_btn, null)
            .show()
    }

    private fun withAlpha(color: Int, alpha: Int): Int {
        return (color and 0x00FFFFFF) or (alpha.coerceIn(0, 255) shl 24)
    }
}
