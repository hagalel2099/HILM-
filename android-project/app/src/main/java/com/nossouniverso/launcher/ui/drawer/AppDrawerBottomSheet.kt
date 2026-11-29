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
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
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
import com.nossouniverso.launcher.R
import com.nossouniverso.launcher.data.HilmCommandActionId
import com.nossouniverso.launcher.data.HilmCommandContract
import com.nossouniverso.launcher.data.HilmCommandEngine
import com.nossouniverso.launcher.data.HilmCommandEntry
import com.nossouniverso.launcher.data.HilmEvaluationResult
import com.nossouniverso.launcher.data.KeyboardTargetChip
import com.nossouniverso.launcher.data.ShortcutStorage
import com.nossouniverso.launcher.model.AppInfo
import com.nossouniverso.launcher.model.HilmTransitionConfig
import com.nossouniverso.launcher.ui.views.HilmPortalOverlayView
import com.nossouniverso.launcher.ui.views.HilmTransitionAnimator

class AppDrawerBottomSheet(
    private val title: String,
    private val apps: List<AppInfo>,
    private val recentApps: List<AppInfo> = emptyList(),
    private val isLaunchMode: Boolean = false,
    private val focusCommandBar: Boolean = false,
    private val transitionConfig: HilmTransitionConfig = HilmTransitionConfig(),
    private val onSelectApp: (AppInfo, View) -> Unit,
    private val onPinShortcut: ((AppInfo) -> Unit)? = null,
    private val onCommandAction: ((HilmCommandActionId) -> Unit)? = null
) : BottomSheetDialogFragment() {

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
                val overlay = HilmPortalOverlayView(requireContext()).apply {
                    elevation = 32f * resources.displayMetrics.density
                    lunaThemeMode = activeTheme == ShortcutStorage.THEME_LUNA
                    mayaThemeMode = activeTheme == ShortcutStorage.THEME_MAYA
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

        if (focusCommandBar) {
            HilmTransitionAnimator.cancelRunning(view)
            view.alpha = 0f
            view.animate().alpha(1f).setDuration(140L).start()
        } else {
            HilmTransitionAnimator.animatePanelVisibility(
                panel = view,
                show = true,
                config = transitionConfig,
                fromTop = false
            )
        }

        storage = ShortcutStorage(requireContext())
        userAliases = storage.getAppAliases()
        learnedMatches = storage.getLearnedSearchMatches()
        timeScores = storage.getTimeBucketScores()
        recentPackages = recentApps.map { it.packageName }

        val rootLayout = view.findViewById<LinearLayout>(R.id.drawerRootLayout)
        val titleView = view.findViewById<TextView>(R.id.txtDrawerTitle)
        val lockedBadge = view.findViewById<TextView>(R.id.txtTargetLockedBadge)
        val searchEdit = view.findViewById<HilmCommandEditText>(R.id.editSearchApps)
        val commandPrompt = view.findViewById<TextView>(R.id.txtCommandPrompt)
        val btnClear = view.findViewById<TextView>(R.id.btnClearCommand)
        val btnExecute = view.findViewById<TextView>(R.id.btnExecuteCommand)
        val commandBarContainer = view.findViewById<LinearLayout>(R.id.commandBarContainer)
        val commandCardsContainer = view.findViewById<LinearLayout>(R.id.commandCardsContainer)
        val emptyResultsView = view.findViewById<TextView>(R.id.txtEmptyResults)
        val recentHeader = view.findViewById<TextView>(R.id.txtRecentHeader)
        val recentRecycler = view.findViewById<RecyclerView>(R.id.recyclerRecentApps)
        val recycler = view.findViewById<RecyclerView>(R.id.recyclerApps)

        val density = resources.displayMetrics.density
        val activeTheme = storage.getLauncherTheme()
        val isLuna = activeTheme == ShortcutStorage.THEME_LUNA
        val isMaya = activeTheme == ShortcutStorage.THEME_MAYA

        val primaryAccent = when {
            isLuna -> ContextCompat.getColor(requireContext(), R.color.luna_cyan)
            isMaya -> ContextCompat.getColor(requireContext(), R.color.maya_gold_honey)
            else -> ContextCompat.getColor(requireContext(), R.color.hud_cyan)
        }
        val secondaryAccent = when {
            isLuna -> Color.parseColor("#8B5CF6")
            isMaya -> ContextCompat.getColor(requireContext(), R.color.maya_copper)
            else -> ContextCompat.getColor(requireContext(), R.color.hud_amber)
        }
        val primaryTextColor = when {
            isLuna -> ContextCompat.getColor(requireContext(), R.color.luna_white_blue)
            isMaya -> ContextCompat.getColor(requireContext(), R.color.maya_gold_light)
            else -> ContextCompat.getColor(requireContext(), R.color.hud_text_primary)
        }
        val cardSurfaceColor = when {
            isLuna -> Color.parseColor("#CC0A1424")
            isMaya -> Color.parseColor("#E6141923")
            else -> Color.parseColor("#E60B121F")
        }

        when {
            isLuna -> view.setBackgroundColor(Color.parseColor("#F205070B"))
            isMaya -> view.setBackgroundColor(Color.parseColor("#F20B0E14"))
            else -> view.setBackgroundColor(Color.parseColor("#F0070B12"))
        }

        titleView.text = title
        titleView.setTextColor(primaryAccent)
        recentHeader.setTextColor(secondaryAccent)
        commandPrompt.setTextColor(primaryAccent)
        btnExecute.setTextColor(primaryAccent)
        lockedBadge.setTextColor(secondaryAccent)

        val strokePx = density.toInt().coerceAtLeast(1)
        commandBarContainer.background = GradientDrawable().apply {
            setColor(cardSurfaceColor)
            cornerRadius = 11f * density
            setStroke(strokePx, withAlpha(primaryAccent, 128))
        }
        searchEdit.setTextColor(primaryTextColor)
        searchEdit.setHintTextColor(withAlpha(primaryTextColor, 136))

        btnExecute.background = GradientDrawable().apply {
            setColor(withAlpha(primaryAccent, 38))
            cornerRadius = 8f * density
            setStroke(strokePx, withAlpha(primaryAccent, 160))
        }
        lockedBadge.background = GradientDrawable().apply {
            setColor(withAlpha(secondaryAccent, 32))
            cornerRadius = 7f * density
            setStroke(strokePx, withAlpha(secondaryAccent, 140))
        }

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

        val hasRecents = recentApps.isNotEmpty()
        recentHeader.visibility = if (hasRecents) View.VISIBLE else View.GONE
        recentRecycler.visibility = if (hasRecents) View.VISIBLE else View.GONE

        if (hasRecents) {
            val recentAdapter = AppAdapter(
                onAppClick = { app, anchorView -> handleAppSelection(app, anchorView) },
                onAppLongClick = { app -> showAppContextMenu(app) },
                itemLayoutResId = R.layout.item_app_drawer_recent,
                transitionConfig = transitionConfig
            )
            recentRecycler.layoutManager =
                LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false)
            recentRecycler.adapter = recentAdapter
            recentAdapter.submitList(recentApps)
        }

        val adapter = AppAdapter(
            onAppClick = { app, anchorView -> handleAppSelection(app, anchorView) },
            onAppLongClick = { app -> showAppContextMenu(app) },
            transitionConfig = transitionConfig
        )
        adapter.setAccentColor(primaryAccent)
        recycler.layoutManager = GridLayoutManager(requireContext(), 4)
        recycler.adapter = adapter
        adapter.submitList(apps)

        val basePadH = (14f * density).toInt()
        val basePadTop = (14f * density).toInt()
        val basePadBottom = (10f * density).toInt()
        rootLayout.setPadding(basePadH, basePadTop, basePadH, basePadBottom)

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
                        cornerRadius = 10f * density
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
                        cornerRadius = 6f * density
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
                        badge = "CALC",
                        badgeColor = secondaryAccent,
                        cardTitle = "= ${calc.formattedResult}",
                        cardSub = "${calc.expression} · toque para copiar",
                        actionText = "COPIAR",
                        emphasized = result.lockedTarget?.id == calc.id,
                        onTap = { copyCalcResult(calc) }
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
                        actionText = "ABRIR",
                        emphasized = result.lockedTarget?.id == action.id,
                        onTap = { executeQuickAction(action.actionId) }
                    )
                )
            }

            val topApp = result.lockedTarget as? HilmCommandEntry.AppMatch
            if (topApp != null) {
                val hintPart = topApp.matchedHint?.let { " · $it" }.orEmpty()
                commandCardsContainer.addView(
                    makeCard(
                        badge = "ALVO #1",
                        badgeColor = primaryAccent,
                        cardTitle = topApp.app.label,
                        cardSub = "Toque ou pressione EXECUTAR no teclado$hintPart",
                        actionText = "ABRIR",
                        emphasized = true,
                        onTap = { handleAppSelection(topApp.app, searchEdit) }
                    )
                )
            }

            commandCardsContainer.visibility =
                if (commandCardsContainer.childCount > 0) View.VISIBLE else View.GONE
        }

        fun evaluateAndRender(rawQuery: String) {
            currentQuery = rawQuery
            val result = HilmCommandEngine.evaluate(
                rawQuery = rawQuery,
                apps = apps,
                recentPackages = recentPackages,
                userAliases = userAliases,
                learnedMatches = learnedMatches,
                timeScores = timeScores,
                timeBucket = storage.getCurrentTimeBucket()
            )
            latestEval = result

            val lockedAppPkg = if (isLaunchMode && rawQuery.isNotBlank()) {
                (result.lockedTarget as? HilmCommandEntry.AppMatch)?.app?.packageName
            } else {
                null
            }
            adapter.submitFiltered(result.rankedApps, highlightPackage = lockedAppPkg)
            recycler.scrollToPosition(0)

            val showRecentsNow = hasRecents && rawQuery.isBlank()
            recentHeader.visibility = if (showRecentsNow) View.VISIBLE else View.GONE
            recentRecycler.visibility = if (showRecentsNow) View.VISIBLE else View.GONE

            btnClear.visibility = if (rawQuery.isNotEmpty()) View.VISIBLE else View.GONE

            if (isLaunchMode) {
                val locked = result.lockedTarget
                if (rawQuery.isNotBlank() && locked != null) {
                    val lockedLabel = when (locked) {
                        is HilmCommandEntry.CalcResult -> "= ${locked.formattedResult}"
                        is HilmCommandEntry.QuickAction -> locked.title
                        is HilmCommandEntry.AppMatch -> locked.app.label
                    }
                    lockedBadge.text = "ALVO: $lockedLabel"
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
                    result.quickActions.isEmpty()
            recycler.visibility = if (result.rankedApps.isEmpty()) View.GONE else View.VISIBLE
            emptyResultsView.visibility = if (nothingFound) View.VISIBLE else View.GONE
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
                evaluateAndRender(s?.toString().orEmpty())
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })

        // Initial evaluation
        evaluateAndRender("")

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

    private fun copyCalcResult(calc: HilmCommandEntry.CalcResult) {
        val ctx = context ?: return
        val clipboard = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("HILM Cálculo", calc.copyValue))
        Toast.makeText(ctx, "Resultado copiado: ${calc.copyValue}", Toast.LENGTH_SHORT).show()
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
            Toast.makeText(requireContext(), "Ação indisponível neste dispositivo.", Toast.LENGTH_SHORT).show()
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
            onSelectApp(app, anchorView)
            dismiss()
            return
        }
        if (isLaunching) return
        isLaunching = true

        val overlay = portalOverlay
        val ctx = context
        if (overlay == null || ctx == null || !HilmTransitionAnimator.shouldAnimate(ctx, transitionConfig)) {
            onSelectApp(app, anchorView)
            dismissAllowingStateLoss()
            return
        }

        overlay.playLaunchTransition(
            originView = anchorView,
            iconDrawable = app.icon,
            config = transitionConfig,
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

    override fun onDismiss(dialog: DialogInterface) {
        cleanupPortalOverlay()
        super.onDismiss(dialog)
    }

    override fun onDestroyView() {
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
        val options = mutableListOf<String>()
        if (onPinShortcut != null) {
            options.add("Fixar na tela inicial")
        }
        options.add("Definir apelido HUD (busca)")
        options.add("Informações do aplicativo")
        options.add("Desinstalar")

        AlertDialog.Builder(requireContext())
            .setTitle(app.label)
            .setItems(options.toTypedArray()) { _, which ->
                when (options[which]) {
                    "Fixar na tela inicial" -> {
                        onPinShortcut?.invoke(app)
                        dismiss()
                    }
                    "Definir apelido HUD (busca)" -> showAliasDialog(app)
                    "Informações do aplicativo" -> {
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
                                "Não foi possível abrir as informações do aplicativo.",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                    "Desinstalar" -> {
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
                                "Não foi possível iniciar a desinstalação.",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                }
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
            hint = "Ex.: banco, pix, zap (separados por vírgula)"
            setText(existing)
            setSelection(text.length)
            val pad = (18 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 2, pad, pad / 2)
        }

        AlertDialog.Builder(requireContext())
            .setTitle("Apelidos HUD · ${app.label}")
            .setMessage("Digite palavras-chave curtas para abrir este app rapidamente pela busca.")
            .setView(input)
            .setPositiveButton("Salvar") { _, _ ->
                if (::storage.isInitialized) {
                    userAliases = storage.setAliasesForPackage(app.packageName, input.text.toString())
                    val searchField = view?.findViewById<HilmCommandEditText>(R.id.editSearchApps)
                    val cur = searchField?.text?.toString().orEmpty()
                    searchField?.setText(cur)
                    searchField?.setSelection(cur.length)
                    Toast.makeText(requireContext(), "Apelido salvo.", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun withAlpha(color: Int, alpha: Int): Int {
        return (color and 0x00FFFFFF) or (alpha.coerceIn(0, 255) shl 24)
    }
}
