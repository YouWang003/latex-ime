package com.latexime.ime

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.drawable.ColorDrawable
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.TypedValue
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.WebView
import android.widget.GridView
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.util.Locale
import kotlin.math.abs

/**
 * LaTeX 专用输入法主服务。
 *
 * 所有按键先写入内部缓冲区 [LatexBuffer]，实时通过离线 KaTeX 渲染预览，
 * 支持一键输出 LaTeX 源码（行内/行间/纯源码三态）或高清裁边转图复制到剪贴板/系统分享。
 */
class LaTeXImeService : InputMethodService() {

    private enum class ShiftState { OFF, ONCE, LOCKED }

    companion object {
        private const val DOUBLE_TAP_WINDOW_MS = 400L

        private val MATH_LONG_PRESS_MAP = mapOf(
            "{" to "(",
            "}" to ")",
            "," to "<",
            "." to ">",
            "\\" to "/",
            "^" to "_{${LatexBuffer.ANCHOR}}^{}",
            "_" to "_{${LatexBuffer.ANCHOR}}^{}",
            "=" to """\neq """,
            "+" to """\pm """,
            "-" to """\cdot """
        )

        private val MATRIX_PICKER_REGEX = Regex("""^\\begin\{([a-zA-Z]+)\}""")
    }

    // ---- 视图 ----
    private var root: View? = null
    private var previewFrame: PreviewContainerView? = null
    private var placeholder: TextView? = null
    private var btnCloseCompletion: TextView? = null
    private var btnOutput: TextView? = null
    private var btnImage: ImageView? = null
    private var btnShare: ImageView? = null
    private var btnUndo: ImageView? = null
    private var btnNextSlot: ImageView? = null
    private var btnClear: ImageView? = null
    private var btnShift: TextView? = null
    private var btnBackspace: TextView? = null
    private var btnNumpadBackspace: TextView? = null
    private var btnSymbolBackspace: TextView? = null
    private var btnBottomBackspace: TextView? = null
    private var btnNumpadToggle: TextView? = null
    private var btnEnter: TextView? = null
    private var tabLetters: TextView? = null
    private var tabSymbols: TextView? = null
    private var tabHistory: TextView? = null
    private var panelLetters: View? = null
    private var panelNumpad: View? = null
    private var panelSymbols: View? = null
    private var panelHistory: View? = null

    private val letterKeys = ArrayList<TextView>(26)
    private val keyButtons = ArrayList<KeyButtonView>(16)

    // ---- 状态与控制器 ----
    private val buffer = LatexBuffer()
    private val handler = Handler(Looper.getMainLooper())
    private val repeatController = RepeatController(handler)
    private val exporter = FormulaExporter()
    private val panelState = PanelStateController()

    private var renderer: FormulaRenderer? = null
    private var keyPopupController: KeyPopupController? = null
    private var contextBarController: ContextBarController? = null
    private var completionController: CompletionBarController? = null
    private var hintBarController: HintBarController? = null
    private var symbolController: SymbolPanelController? = null
    private var historyController: HistoryPanelController? = null

    private var shiftState = ShiftState.OFF
    private var lastShiftTapMs = 0L
    private var savedHistoryFavOnly = false
    private var lastNightMode: Boolean? = null
    private var lastOrientation: Int? = null
    private var uiContext: Context = this
    private var lastLanguageTag: String? = null
    private var deadDeleteCount = 0

    private val vibrator: Vibrator? by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (getSystemService(VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(VIBRATOR_SERVICE) as? Vibrator
        }
    }

    // =====================================================================
    // 生命周期
    // =====================================================================

    override fun onCreateInputView(): View {
        repeatController.stop()
        hintBarController?.clearCallbacks()
        keyPopupController?.destroy()
        previewFrame?.onWindowVisibilityChangedListener = null
        renderer?.destroy()
        renderer = null
        letterKeys.clear()
        keyButtons.clear()

        val view = layoutInflater.inflate(R.layout.input_view, null)
        root = view
        lastNightMode = isNightMode()
        lastOrientation = resources.configuration.orientation
        uiContext = LocaleHelper.wrapContext(this)
        lastLanguageTag = currentLanguageKey()
        applyDisplayCutoutInsets(view)

        keyPopupController = KeyPopupController(this)
        bindViews(view)
        initRenderer(view)
        initAssistControllers(view)
        bindKeyboard(view)
        initPanels(view)
        applyModeUi(panelState.mode)
        applyTheme()
        applyLocalizedTexts()
        updateOutputButtonLabel()
        refreshAll()
        return view
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        deadDeleteCount = 0
        contextBarController?.clearPendingMatrixPicker()
        window?.window?.apply {
            setBackgroundDrawable(ColorDrawable(android.graphics.Color.TRANSPARENT))
        }
        syncLocaleIfNeeded(forceRender = false)
        renderer?.setDisplayMode(Prefs.displayModePreview(this))
        completionController?.dismiss()
        updateOutputButtonLabel()
        updateEnterKeyUi()
        applyTheme()
        if (panelState.mode == PanelStateController.PanelMode.HISTORY) {
            historyController?.refresh(resetScroll = false)
        }
        refreshAll()
        renderer?.onHostShown(buffer.text, buffer.cursor)
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        repeatController.stop()
        hintBarController?.clearCallbacks()
        keyPopupController?.dismiss()
        renderer?.onHostHidden()
        super.onFinishInputView(finishingInput)
    }

    override fun onWindowShown() {
        super.onWindowShown()
        renderer?.onHostShown(buffer.text, buffer.cursor)
    }

    override fun onWindowHidden() {
        renderer?.onHostHidden()
        super.onWindowHidden()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val nightNow = (newConfig.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val nightChanged = lastNightMode != null && nightNow != lastNightMode
        val orientationChanged = lastOrientation != null && newConfig.orientation != lastOrientation
        if (root != null && (nightChanged || orientationChanged)) {
            savedHistoryFavOnly = historyController?.showFavoritesOnly ?: savedHistoryFavOnly
            setInputView(onCreateInputView())
            if (isInputViewShown) {
                renderer?.onHostShown(buffer.text, buffer.cursor)
            }
            return
        }
        if (syncLocaleIfNeeded()) {
            updateOutputButtonLabel()
        }
        applyTheme()
        refreshAll()
    }

    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onDestroy() {
        repeatController.stop()
        hintBarController?.clearCallbacks()
        keyPopupController?.destroy()
        keyPopupController = null
        previewFrame?.onWindowVisibilityChangedListener = null
        exporter.shutdown()
        handler.removeCallbacksAndMessages(null)
        renderer?.destroy()
        renderer = null
        previewFrame = null
        letterKeys.clear()
        keyButtons.clear()
        super.onDestroy()
    }

    // =====================================================================
    // 视图绑定与控制器初始化
    // =====================================================================

    private fun bindViews(view: View) {
        previewFrame = view.findViewById(R.id.previewFrame)
        placeholder = view.findViewById(R.id.previewPlaceholder)
        btnCloseCompletion = view.findViewById(R.id.btnCloseCompletion)
        btnOutput = view.findViewById(R.id.btnOutput)
        btnImage = view.findViewById(R.id.btnImage)
        btnShare = view.findViewById(R.id.btnShare)
        btnUndo = view.findViewById(R.id.btnUndo)
        btnNextSlot = view.findViewById(R.id.btnNextSlot)
        btnClear = view.findViewById(R.id.btnClear)
        btnShift = view.findViewById(R.id.btnShift)
        btnBackspace = view.findViewById(R.id.btnBackspace)
        btnNumpadBackspace = view.findViewById(R.id.btnNumpadBackspace)
        btnSymbolBackspace = view.findViewById(R.id.btnSymbolBackspace)
        btnBottomBackspace = view.findViewById(R.id.btnBottomBackspace)
        btnNumpadToggle = view.findViewById(R.id.btnNumpadToggle)
        btnEnter = view.findViewById(R.id.btnEnter)
        tabLetters = view.findViewById(R.id.tabLetters)
        tabSymbols = view.findViewById(R.id.tabSymbols)
        tabHistory = view.findViewById(R.id.tabHistory)
        panelLetters = view.findViewById(R.id.panelLetters)
        panelNumpad = view.findViewById(R.id.panelNumpad)
        panelSymbols = view.findViewById(R.id.panelSymbols)
        panelHistory = view.findViewById(R.id.panelHistory)
    }

    private fun initRenderer(view: View) {
        val preview = view.findViewById<WebView>(R.id.previewWebView) ?: return
        val host = previewFrame ?: return
        preview.isFocusable = false
        preview.isFocusableInTouchMode = false
        val r = FormulaRenderer(preview, host)
        host.onWindowVisibilityChangedListener = { vis ->
            r.onWindowVisibilityChanged(vis)
        }
        r.setDisplayMode(Prefs.displayModePreview(this))
        r.setEnglishUi(LocaleHelper.isEnglish(uiContext))
        r.onReady = { updatePreview() }
        r.onCursorPicked = { pos ->
            contextBarController?.clearPendingMatrixPicker()
            completionController?.dismiss()
            if (buffer.setCursor(pos)) {
                haptic()
                refreshAll()
            }
        }
        renderer = r
        applyRendererTheme()
        r.attach()
    }

    private fun initAssistControllers(view: View) {
        val contextBarScroll = view.findViewById<HorizontalScrollView>(R.id.contextBarScroll)
        val contextBar = view.findViewById<LinearLayout>(R.id.contextBar)
        if (contextBarScroll != null && contextBar != null) {
            contextBarController = ContextBarController(
                context = uiContext,
                inflater = layoutInflater,
                scroll = contextBarScroll,
                bar = contextBar,
                onHaptic = ::haptic,
                onRequestRefresh = ::refreshAll,
                onDismissCompletion = { completionController?.dismiss() ?: false }
            )
        }

        val completionRow = view.findViewById<View>(R.id.completionRow)
        val completionScroll = view.findViewById<HorizontalScrollView>(R.id.completionScroll)
        val completionBar = view.findViewById<LinearLayout>(R.id.completionBar)
        if (completionRow != null && completionScroll != null && completionBar != null) {
            completionController = CompletionBarController(
                context = uiContext,
                inflater = layoutInflater,
                row = completionRow,
                scroll = completionScroll,
                bar = completionBar,
                onHaptic = ::haptic,
                onPickItem = { item, cmdRange ->
                    val replacement = LatexCompleter.resolveInsertTemplate(item, buffer.text, cmdRange)
                    buffer.replaceRange(cmdRange.first, cmdRange.last + 1, replacement)
                    refreshAll()
                }
            )
        }

        val hintText = view.findViewById<TextView>(R.id.hintText)
        val hintScroll = view.findViewById<MaxHeightScrollView>(R.id.hintScroll)?.apply {
            maxHeightPx = resources.getDimensionPixelSize(R.dimen.hint_max_height)
        }
        if (hintText != null && hintScroll != null) {
            hintBarController = HintBarController(uiContext, hintText, hintScroll).apply {
                bindCursorTouch(
                    buffer = buffer,
                    onHaptic = ::haptic,
                    onCursorChanged = {
                        completionController?.dismiss()
                        refreshAll()
                    },
                    onCompletionDismissed = {
                        completionController?.dismiss()
                    }
                )
            }
        }
    }

    private fun initPanels(view: View) {
        val categoryScroll = view.findViewById<ScrollView>(R.id.symbolCategoryScroll)
        val categoryBar = view.findViewById<LinearLayout>(R.id.categoryBar)
        val symbolGridView = view.findViewById<GridView>(R.id.symbolGridView)
        val btnSymbolLock = view.findViewById<ImageView>(R.id.btnSymbolLock)
        val btnSymbolReturn = view.findViewById<TextView>(R.id.btnSymbolReturn)
        if (categoryScroll != null && categoryBar != null && symbolGridView != null &&
            btnSymbolLock != null && btnSymbolReturn != null
        ) {
            symbolController = SymbolPanelController(
                context = uiContext,
                inflater = layoutInflater,
                categoryScroll = categoryScroll,
                categoryBar = categoryBar,
                symbolGridView = symbolGridView,
                btnLock = btnSymbolLock,
                btnReturn = btnSymbolReturn,
                onCategoryChanged = { idx ->
                    panelState.selectSymbolCategory(idx, LatexSymbols.categories.size)
                },
                onToggleLock = {
                    val locked = panelState.toggleSymbolLock()
                    symbolController?.updateLockState(locked)
                },
                onReturn = {
                    val next = panelState.onReturnFromSymbols()
                    applyModeUi(next)
                },
                onHaptic = ::haptic,
                onSymbolSelected = { key ->
                    contextBarController?.clearPendingMatrixPicker()
                    completionController?.dismiss()
                    val normalized = LatexSymbols.normalizeForInsert(key.insert)
                    val wrapped = LatexStructureHelper.tryWrapTemplate(
                        buffer.text,
                        buffer.cursor,
                        normalized
                    )
                    if (wrapped != null) {
                        buffer.set(wrapped.text, wrapped.cursor, recordUndo = true)
                    } else {
                        buffer.insertTemplate(normalized)
                    }
                    val prevMode = panelState.mode
                    val nextMode = panelState.onSymbolInserted()
                    if (nextMode != prevMode) {
                        applyModeUi(nextMode)
                    }
                    refreshAll()
                },
                onSymbolLongPressed = { key ->
                    val env = MATRIX_PICKER_REGEX.find(key.insert)?.groupValues?.getOrNull(1)
                    if (env != null) {
                        contextBarController?.openMatrixPicker(env, buffer)
                        true
                    } else {
                        false
                    }
                }
            ).also { it.build(panelState.selectedSymbolCategory, panelState.symbolLocked) }
        }

        val btnAll = view.findViewById<TextView>(R.id.btnHistoryAll)
        val btnFav = view.findViewById<TextView>(R.id.btnHistoryFav)
        val btnHistoryClear = view.findViewById<TextView>(R.id.btnHistoryClear)
        val btnHistoryLock = view.findViewById<ImageView>(R.id.btnHistoryLock)
        val historyListView = view.findViewById<ListView>(R.id.historyListView)
        val historyEmpty = view.findViewById<TextView>(R.id.historyEmpty)
        if (btnAll != null && btnFav != null && btnHistoryClear != null && btnHistoryLock != null &&
            historyListView != null && historyEmpty != null
        ) {
            historyController = HistoryPanelController(
                context = uiContext,
                inflater = layoutInflater,
                btnAll = btnAll,
                btnFav = btnFav,
                btnClear = btnHistoryClear,
                btnLock = btnHistoryLock,
                historyListView = historyListView,
                historyEmpty = historyEmpty,
                onToggleLock = {
                    val locked = panelState.toggleHistoryLock()
                    historyController?.updateLockState(locked)
                },
                onHaptic = ::haptic,
                onFormulaPicked = { formula ->
                    completionController?.dismiss()
                    buffer.set(formula)
                    val prevMode = panelState.mode
                    val nextMode = panelState.onHistoryFormulaPicked()
                    if (nextMode != prevMode) {
                        applyModeUi(nextMode)
                    }
                    refreshAll()
                }
            ).also { it.bind(savedHistoryFavOnly, panelState.historyLocked) }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun bindKeyboard(view: View) {
        val lettersRoot = panelLetters
        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop.toFloat()
        walk(view) { v ->
            if (v is KeyButtonView) {
                keyButtons.add(v)
            }
            val tag = v.tag as? String ?: return@walk
            if (!tag.startsWith("i:")) return@walk

            val payload = tag.substring(2)
            if (lettersRoot != null && v is TextView &&
                payload.length == 1 && payload[0].isLetter() &&
                isDescendantOf(v, lettersRoot)
            ) {
                letterKeys.add(v)
            }

            v.setOnClickListener {
                haptic()
                onCharKey(v)
            }
            v.setOnTouchListener { viewTouch, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        val label = (viewTouch as? TextView)?.text?.toString()
                            ?.takeIf { it.isNotEmpty() } ?: payload
                        keyPopupController?.show(viewTouch, label)
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (event.x < -touchSlop || event.x > viewTouch.width + touchSlop ||
                            event.y < -touchSlop || event.y > viewTouch.height + touchSlop
                        ) {
                            keyPopupController?.dismiss()
                        }
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> keyPopupController?.dismiss()
                }
                false
            }
            val altInsert = (v as? KeyButtonView)?.longInsert?.takeIf { it.isNotEmpty() }
                ?: MATH_LONG_PRESS_MAP[payload]
            if (altInsert != null) {
                v.setOnLongClickListener {
                    haptic()
                    contextBarController?.clearPendingMatrixPicker()
                    completionController?.dismiss()
                    val previewLabel = (v as? KeyButtonView)?.subLabel?.takeIf { it.isNotEmpty() }
                        ?: altInsert.trim()
                    keyPopupController?.updateLabelIfShowing(previewLabel)
                    if (altInsert.length == 1) {
                        buffer.insert(altInsert)
                    } else {
                        buffer.insertTemplate(altInsert)
                    }
                    refreshAll()
                    true
                }
            }
        }

        btnCloseCompletion?.setOnClickListener {
            haptic()
            completionController?.dismiss()
        }

        btnShift?.setOnClickListener {
            haptic()
            handleShiftTap()
        }

        btnBackspace?.let { repeatController.attach(it, ::haptic, ::doBackspace) }
        btnNumpadBackspace?.let { repeatController.attach(it, ::haptic, ::doBackspace) }
        btnSymbolBackspace?.let { repeatController.attach(it, ::haptic, ::doBackspace) }
        btnBottomBackspace?.let { repeatController.attach(it, ::haptic, ::doBackspace) }

        btnNumpadToggle?.setOnClickListener {
            haptic()
            setMode(
                if (panelState.mode == PanelStateController.PanelMode.NUMPAD) {
                    PanelStateController.PanelMode.LETTERS
                } else {
                    PanelStateController.PanelMode.NUMPAD
                }
            )
        }

        view.findViewById<TextView>(R.id.btnCursorLeft)?.let {
            repeatController.attach(it, ::haptic) {
                completionController?.dismiss()
                val moved = buffer.moveCursor(-1)
                if (moved) refreshAll()
                moved
            }
        }

        view.findViewById<TextView>(R.id.btnCursorRight)?.let {
            repeatController.attach(it, ::haptic) {
                completionController?.dismiss()
                val moved = buffer.moveCursor(1)
                if (moved) refreshAll()
                moved
            }
        }

        view.findViewById<TextView>(R.id.btnSpace)?.let { bindSpaceGlideTouch(it) }

        btnEnter?.setOnClickListener {
            haptic()
            handleEnter()
        }

        view.findViewById<TextView>(R.id.btnSwitchIme)?.setOnClickListener {
            haptic()
            switchToNextIme()
        }

        tabLetters?.setOnClickListener { haptic(); setMode(PanelStateController.PanelMode.LETTERS) }
        tabSymbols?.setOnClickListener { haptic(); setMode(PanelStateController.PanelMode.SYMBOLS) }
        tabHistory?.setOnClickListener { haptic(); setMode(PanelStateController.PanelMode.HISTORY) }

        btnOutput?.apply {
            setOnClickListener { haptic(); commitBuffer() }
            setOnLongClickListener {
                haptic()
                val next = Prefs.delimiterMode(this@LaTeXImeService).next()
                Prefs.setDelimiterMode(this@LaTeXImeService, next)
                updateOutputButtonLabel()
                toast(
                    s(
                        when (next) {
                            Prefs.DelimiterMode.INLINE -> R.string.toast_delimiter_inline
                            Prefs.DelimiterMode.DISPLAY -> R.string.toast_delimiter_display
                            Prefs.DelimiterMode.RAW -> R.string.toast_delimiter_raw
                        }
                    )
                )
                true
            }
        }

        btnImage?.apply {
            setOnClickListener { haptic(); exportImage(FormulaExporter.ExportAction.CLIPBOARD) }
            setOnLongClickListener {
                haptic()
                val next = !Prefs.transparentBackground(this@LaTeXImeService)
                Prefs.setTransparentBackground(this@LaTeXImeService, next)
                toast(
                    s(
                        if (next) R.string.toast_bg_transparent else R.string.toast_bg_white
                    )
                )
                true
            }
        }

        btnShare?.setOnClickListener {
            haptic()
            exportImage(FormulaExporter.ExportAction.SHARE)
        }

        btnUndo?.setOnClickListener {
            haptic()
            completionController?.dismiss()
            if (buffer.undo()) {
                refreshAll()
            }
        }
        btnUndo?.setOnLongClickListener {
            haptic()
            completionController?.dismiss()
            if (buffer.redo()) {
                refreshAll()
                toast(s(R.string.toast_redone))
            }
            true
        }

        btnNextSlot?.setOnClickListener {
            haptic()
            completionController?.dismiss()
            if (buffer.jumpToNextSlot()) {
                refreshAll()
            }
        }

        btnClear?.setOnClickListener {
            haptic()
            completionController?.dismiss()
            if (buffer.isNotEmpty) {
                buffer.clear()
                refreshAll()
                toast(s(R.string.toast_cleared))
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun bindSpaceGlideTouch(spaceView: TextView) {
        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        val stepPx = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            14f,
            resources.displayMetrics
        ).coerceAtLeast(18f)
        var downX = 0f
        var lastStepX = 0f
        var sliding = false

        spaceView.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.x
                    lastStepX = downX
                    sliding = false
                    v.isPressed = true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!sliding && abs(event.x - downX) > touchSlop) {
                        sliding = true
                    }
                    if (sliding) {
                        val stepDx = event.x - lastStepX
                        if (abs(stepDx) >= stepPx) {
                            val steps = (stepDx / stepPx).toInt()
                            if (steps != 0) {
                                moveCursorBySpaceGlide(steps)
                                lastStepX += steps * stepPx
                            }
                        }
                    }
                }
                MotionEvent.ACTION_UP -> {
                    v.isPressed = false
                    if (!sliding) {
                        haptic()
                        completionController?.dismiss()
                        buffer.insert(" ")
                        refreshAll()
                    }
                }
                MotionEvent.ACTION_CANCEL -> {
                    v.isPressed = false
                }
            }
            true
        }
    }

    private fun moveCursorBySpaceGlide(steps: Int) {
        if (buffer.isNotEmpty) {
            completionController?.dismiss()
            if (buffer.moveCursor(steps)) {
                hapticTick()
                refreshAll()
            }
        } else {
            val keyCode = if (steps > 0) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT
            repeat(abs(steps)) {
                sendDownUpKeyEvents(keyCode)
            }
            hapticTick()
        }
    }

    // =====================================================================
    // 输入处理
    // =====================================================================

    private fun onCharKey(v: View) {
        val tag = v.tag as? String ?: return
        if (!tag.startsWith("i:")) return
        val payload = tag.substring(2)
        if (payload.isEmpty()) return
        contextBarController?.clearPendingMatrixPicker()
        when (payload) {
            "^" -> buffer.insertTemplate("^{${LatexBuffer.ANCHOR}}")
            "_" -> buffer.insertTemplate("_{${LatexBuffer.ANCHOR}}")
            else -> buffer.insert(payload)
        }
        val isAsciiLetter = payload.length == 1 && (payload[0] in 'a'..'z' || payload[0] in 'A'..'Z')
        completionController?.isActive = isAsciiLetter && buffer.currentCommandRange() != null
        if (shiftState == ShiftState.ONCE && payload.length == 1 && payload[0].isLetter()) {
            shiftState = ShiftState.OFF
            applyShiftState()
        }
        refreshAll()
    }

    private fun handleShiftTap() {
        val now = System.currentTimeMillis()
        shiftState = when (shiftState) {
            ShiftState.OFF -> ShiftState.ONCE
            ShiftState.ONCE -> {
                if (now - lastShiftTapMs <= DOUBLE_TAP_WINDOW_MS) {
                    ShiftState.LOCKED
                } else {
                    ShiftState.OFF
                }
            }
            ShiftState.LOCKED -> ShiftState.OFF
        }
        lastShiftTapMs = now
        applyShiftState()
    }

    private fun handleEnter() {
        if (buffer.isNotEmpty) {
            completionController?.dismiss()
            buffer.insert("""\\ """)
            refreshAll()
            return
        }
        val ic = currentInputConnection ?: return
        val info = currentInputEditorInfo
        if (info != null) {
            val action = info.imeOptions and EditorInfo.IME_MASK_ACTION
            val noEnterAction = (info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0
            if (!noEnterAction && action != EditorInfo.IME_ACTION_NONE &&
                action != EditorInfo.IME_ACTION_UNSPECIFIED
            ) {
                ic.performEditorAction(action)
                return
            }
        }
        sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
    }

    /**
     * 退格：先删内部缓冲区；缓冲区空了再删宿主应用里已经输出的内容。
     *
     * 三条停止条件，保证连发删除在任何场景都能及时停止：
     * 1. 缓冲区有字且光标在开头 -> 返回 false 停机，绝不越界删宿主；
     * 2. 宿主光标前无内容 -> 返回 false 停机；
     * 3. 连续两次删不动 -> 返回 false 停机，避免边界空转。
     */
    private fun doBackspace(): Boolean {
        if (buffer.isNotEmpty) {
            val removed = buffer.backspace()
            if (removed) {
                deadDeleteCount = 0
                if (completionController?.isActive == true && buffer.currentCommandRange() == null) {
                    completionController?.dismiss()
                }
                refreshAll()
            }
            return removed
        }

        val ic = currentInputConnection ?: return false

        if (!ic.getSelectedText(0).isNullOrEmpty()) {
            ic.commitText("", 1)
            deadDeleteCount = 0
            return true
        }

        val before = ic.getTextBeforeCursor(2, 0)
        if (before.isNullOrEmpty()) {
            return false
        }

        if (ic.deleteSurroundingTextInCodePoints(1, 0)) {
            deadDeleteCount = 0
            return true
        }

        // 部分旧版自定义 InputConnection 对码点删除返回 false，回退为代理对安全的 UTF-16 删除
        val deleteChars = if (before.length >= 2 &&
            Character.isLowSurrogate(before[before.length - 1]) &&
            Character.isHighSurrogate(before[before.length - 2])
        ) 2 else 1
        if (ic.deleteSurroundingText(deleteChars, 0)) {
            deadDeleteCount = 0
            return true
        }

        // 少数宿主（如密码框）不响应 deleteSurroundingText，回退到发送 KEYCODE_DEL
        ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL))
        ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DEL))
        deadDeleteCount++
        return deadDeleteCount < 2
    }

    private fun applyShiftState() {
        val upper = shiftState != ShiftState.OFF
        for (i in letterKeys.indices) {
            val keyView = letterKeys[i]
            val tag = keyView.tag as? String ?: continue
            val body = tag.substring(2)
            val next = if (upper) body.uppercase(Locale.ROOT) else body.lowercase(Locale.ROOT)
            if (tag != "i:$next") {
                keyView.tag = "i:$next"
                keyView.text = next
            }
        }
        btnShift?.apply {
            when (shiftState) {
                ShiftState.OFF -> {
                    text = s(R.string.key_shift)
                    setTextColor(color(R.color.key_text_func))
                    setBackgroundResource(R.drawable.bg_key_pill)
                }
                ShiftState.ONCE -> {
                    text = s(R.string.key_shift)
                    setTextColor(color(R.color.chip_text))
                    setBackgroundResource(R.drawable.bg_chip)
                }
                ShiftState.LOCKED -> {
                    text = s(R.string.key_shift_locked)
                    setTextColor(color(R.color.key_text_accent))
                    setBackgroundResource(R.drawable.bg_key_pill_accent)
                }
            }
        }
    }

    // =====================================================================
    // 模式切换
    // =====================================================================

    private fun setMode(next: PanelStateController.PanelMode) {
        if (!panelState.selectMode(next)) return
        applyModeUi(next)
        if (next != PanelStateController.PanelMode.LETTERS) {
            completionController?.dismiss()
        }
        if (next == PanelStateController.PanelMode.HISTORY) {
            historyController?.refresh(resetScroll = true)
        }
    }

    private fun applyModeUi(current: PanelStateController.PanelMode) {
        panelLetters?.visibility =
            if (current == PanelStateController.PanelMode.LETTERS) View.VISIBLE else View.GONE
        panelNumpad?.visibility =
            if (current == PanelStateController.PanelMode.NUMPAD) View.VISIBLE else View.GONE
        panelSymbols?.visibility =
            if (current == PanelStateController.PanelMode.SYMBOLS) View.VISIBLE else View.GONE
        panelHistory?.visibility =
            if (current == PanelStateController.PanelMode.HISTORY) View.VISIBLE else View.GONE
        // 符号页已在右下角内置悬浮退格，底行退格仅在历史页补充显示
        btnBottomBackspace?.visibility =
            if (current == PanelStateController.PanelMode.HISTORY) View.VISIBLE else View.GONE

        btnNumpadToggle?.apply {
            if (current == PanelStateController.PanelMode.NUMPAD) {
                text = s(R.string.key_abc)
                setBackgroundResource(R.drawable.bg_tab_active)
                setTextColor(color(R.color.tab_active_text))
            } else {
                text = s(R.string.key_numpad)
                setBackgroundResource(R.drawable.bg_key_pill)
                setTextColor(color(R.color.key_text_func))
            }
        }

        styleTab(tabLetters, current == PanelStateController.PanelMode.LETTERS)
        styleTab(tabSymbols, current == PanelStateController.PanelMode.SYMBOLS)
        styleTab(tabHistory, current == PanelStateController.PanelMode.HISTORY)
    }

    private fun styleTab(tab: TextView?, active: Boolean) {
        tab ?: return
        tab.setBackgroundResource(
            if (active) R.drawable.bg_tab_active else R.drawable.bg_tab
        )
        tab.setTextColor(color(if (active) R.color.tab_active_text else R.color.tab_text))
        tab.typeface = if (active) UiHelpers.TYPEFACE_MEDIUM else UiHelpers.TYPEFACE_NORMAL
    }

    // =====================================================================
    // 视图刷新（上下文操作条 / 源码提示 / 命令补全 / 预览）
    // =====================================================================

    private fun refreshAll() {
        contextBarController?.update(buffer)
        hintBarController?.update(buffer)
        completionController?.update(panelState.mode, buffer)
        updatePreview()
        updateOutputAffordance()
        updateEnterKeyUi()
    }

    private fun updatePreview() {
        val ph = placeholder ?: return
        if (buffer.isEmpty) {
            ph.visibility = View.VISIBLE
            renderer?.clearImmediate()
        } else {
            ph.visibility = View.GONE
            renderer?.render(buffer.text, buffer.cursor)
        }
    }

    private fun updateOutputAffordance() {
        val hasText = buffer.isNotEmpty
        btnOutput?.alpha = if (hasText) 1f else 0.55f
        btnImage?.alpha = if (hasText) 1f else 0.55f
        btnShare?.alpha = if (hasText) 1f else 0.55f
        btnClear?.alpha = if (hasText) 1f else 0.45f
        btnNextSlot?.alpha = if (hasText) 1f else 0.45f

        val canUndo = buffer.canUndo
        val canRedo = buffer.canRedo
        btnUndo?.isEnabled = canUndo || canRedo
        btnUndo?.alpha = when {
            canUndo -> 1f
            canRedo -> 0.72f
            else -> 0.35f
        }
    }

    private fun updateEnterKeyUi() {
        val enter = btnEnter ?: return
        if (buffer.isNotEmpty) {
            enter.text = s(R.string.key_enter_newline)
            enter.setBackgroundResource(R.drawable.bg_key_pill)
            enter.setTextColor(color(R.color.key_text_func))
            return
        }
        val info = currentInputEditorInfo
        val action = info?.imeOptions?.and(EditorInfo.IME_MASK_ACTION) ?: EditorInfo.IME_ACTION_NONE
        val noAction = info != null &&
            (info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0
        val labelRes = if (noAction) {
            R.string.key_enter
        } else {
            when (action) {
                EditorInfo.IME_ACTION_SEND -> R.string.key_enter_send
                EditorInfo.IME_ACTION_SEARCH -> R.string.key_enter_search
                EditorInfo.IME_ACTION_GO -> R.string.key_enter_go
                EditorInfo.IME_ACTION_DONE -> R.string.key_enter_done
                EditorInfo.IME_ACTION_NEXT -> R.string.key_enter_next
                else -> R.string.key_enter
            }
        }
        enter.text = s(labelRes)
        enter.setBackgroundResource(R.drawable.bg_key_pill_accent)
        enter.setTextColor(color(R.color.key_text_accent))
    }

    private fun updateOutputButtonLabel() {
        val resId = when (Prefs.delimiterMode(this)) {
            Prefs.DelimiterMode.INLINE -> R.string.btn_output_inline
            Prefs.DelimiterMode.DISPLAY -> R.string.btn_output_display
            Prefs.DelimiterMode.RAW -> R.string.btn_output_raw
        }
        btnOutput?.text = s(resId)
    }

    private fun applyLocalizedTexts() {
        placeholder?.text = s(R.string.preview_placeholder)
        tabLetters?.text = s(R.string.tab_letters)
        tabSymbols?.text = s(R.string.tab_symbols)
        tabHistory?.text = s(R.string.tab_history)
        btnImage?.contentDescription = s(R.string.btn_image)
        btnShare?.contentDescription = s(R.string.btn_share)
        btnUndo?.contentDescription = s(R.string.btn_undo)
        btnNextSlot?.contentDescription = s(R.string.btn_next_slot)
        btnClear?.contentDescription = s(R.string.btn_clear)
        btnCloseCompletion?.contentDescription = s(R.string.btn_close_completion)
        applyModeUi(panelState.mode)
    }

    private fun applyDisplayCutoutInsets(view: View) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        val baseLeft = view.paddingLeft
        val baseTop = view.paddingTop
        val baseRight = view.paddingRight
        val baseBottom = view.paddingBottom
        view.setOnApplyWindowInsetsListener { v, insets ->
            val (cutLeft, cutRight) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val dc = insets.getInsets(WindowInsets.Type.displayCutout())
                dc.left to dc.right
            } else {
                @Suppress("DEPRECATION")
                val dc = insets.displayCutout
                (dc?.safeInsetLeft ?: 0) to (dc?.safeInsetRight ?: 0)
            }
            v.setPadding(baseLeft + cutLeft, baseTop, baseRight + cutRight, baseBottom)
            insets
        }
        view.requestApplyInsets()
    }

    private fun syncLocaleIfNeeded(forceRender: Boolean = true): Boolean {
        val langKey = currentLanguageKey()
        if (langKey == lastLanguageTag) return false
        lastLanguageTag = langKey
        uiContext = LocaleHelper.wrapContext(this)
        renderer?.setEnglishUi(LocaleHelper.isEnglish(uiContext))
        contextBarController?.updateLocale(uiContext)
        completionController?.updateLocale(uiContext)
        hintBarController?.updateLocale(uiContext)
        symbolController?.updateLocale(uiContext, panelState.symbolLocked)
        historyController?.updateLocale(uiContext, panelState.historyLocked)
        applyLocalizedTexts()
        if (forceRender && buffer.isNotEmpty) {
            renderer?.render(buffer.text, buffer.cursor, force = true)
        }
        return true
    }

    private fun currentLanguageKey(): String {
        val pref = Prefs.appLanguage(this)
        return "${pref.tag}:${LocaleHelper.resolveLocale(pref).language}"
    }

    private fun s(resId: Int, vararg args: Any): String =
        if (args.isEmpty()) uiContext.getString(resId) else uiContext.getString(resId, *args)

    // =====================================================================
    // 输出 / 转图 / 分享
    // =====================================================================

    private fun commitBuffer() {
        if (buffer.isEmpty) {
            toast(s(R.string.toast_output_empty))
            return
        }
        val ic = currentInputConnection
        if (ic == null) {
            toast(s(R.string.toast_output_no_target))
            return
        }
        val body = buffer.text
        val out = when (Prefs.delimiterMode(this)) {
            Prefs.DelimiterMode.INLINE -> "\$" + body + "\$"
            Prefs.DelimiterMode.DISPLAY -> "\$\$" + body + "\$\$"
            Prefs.DelimiterMode.RAW -> body
        }
        try {
            val committed = ic.commitText(out, 1)
            if (!committed) {
                toast(s(R.string.toast_output_failed))
                return
            }
        } catch (_: Throwable) {
            toast(s(R.string.toast_output_failed))
            return
        }

        FormulaHistoryStore.addRecent(this, body)
        completionController?.dismiss()
        buffer.clear()
        if (panelState.mode == PanelStateController.PanelMode.HISTORY) {
            historyController?.refresh(resetScroll = false)
        }
        refreshAll()
        toast(s(R.string.toast_output_done, out.length))
    }

    private fun exportImage(action: FormulaExporter.ExportAction) {
        if (buffer.isEmpty) {
            toast(s(R.string.toast_output_empty))
            return
        }
        val r = renderer ?: run {
            toast(s(R.string.toast_render_loading))
            return
        }
        val body = buffer.text
        val white = !Prefs.transparentBackground(this)
        val scale = Prefs.exportScale(this)

        exporter.export(this, r, body, scale, white, action) { result ->
            when (result) {
                FormulaExporter.Result.COPIED -> {
                    FormulaHistoryStore.addRecent(this, body)
                    if (panelState.mode == PanelStateController.PanelMode.HISTORY) {
                        historyController?.refresh(resetScroll = false)
                    }
                    toast(s(R.string.toast_image_copied))
                }
                FormulaExporter.Result.SHARED -> {
                    FormulaHistoryStore.addRecent(this, body)
                    if (panelState.mode == PanelStateController.PanelMode.HISTORY) {
                        historyController?.refresh(resetScroll = false)
                    }
                    toast(s(R.string.toast_image_shared))
                }
                FormulaExporter.Result.BUSY -> toast(s(R.string.toast_image_busy))
                FormulaExporter.Result.NO_SHARE_TARGET -> toast(s(R.string.toast_share_failed))
                FormulaExporter.Result.FAILED -> toast(s(R.string.toast_image_failed))
            }
        }
    }

    // =====================================================================
    // 主题 / 震动 / 工具
    // =====================================================================

    private fun applyTheme() {
        applyRendererTheme()
        root?.setBackgroundResource(R.drawable.bg_kb_root)
        val funcColor = color(R.color.key_text_func)
        val subColor = color(R.color.key_text_sub)
        btnImage?.setColorFilter(funcColor)
        btnShare?.setColorFilter(funcColor)
        btnUndo?.setColorFilter(funcColor)
        btnNextSlot?.setColorFilter(funcColor)
        btnClear?.setColorFilter(funcColor)
        btnCloseCompletion?.setTextColor(funcColor)
        keyPopupController?.applyTheme()
        for (i in keyButtons.indices) {
            keyButtons[i].applySubLabelColor(subColor)
        }
        applyShiftState()
        applyModeUi(panelState.mode)
        symbolController?.refreshTheme(panelState.symbolLocked)
        historyController?.refreshTheme(panelState.historyLocked)
        completionController?.refreshTheme()
        contextBarController?.update(buffer, force = true)
        updateEnterKeyUi()
    }

    private fun applyRendererTheme() {
        val dark = isNightMode()
        renderer?.setThemeColors(
            inkColor = if (dark) "#F2F2F2" else "#000000",
            cursorColor = "#3482FF",
            isDark = dark,
            backgroundColorInt = color(R.color.preview_bg)
        )
    }

    private fun isNightMode(): Boolean =
        (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

    private fun haptic() = vibrateOneShot(10L, 75)

    private fun hapticTick() = vibrateOneShot(7L, 50)

    private fun vibrateOneShot(durationMs: Long, amplitude: Int) {
        if (!Prefs.haptic(this)) return
        val v = vibrator
        if (v == null || !v.hasVibrator()) return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                v.vibrate(VibrationEffect.createOneShot(durationMs, amplitude))
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(durationMs)
            }
        } catch (_: Throwable) {
            // 设备禁用了震动
        }
    }

    private fun switchToNextIme() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                switchToNextInputMethod(false)
            } else {
                val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
                val token = window?.window?.attributes?.token
                if (token != null) {
                    @Suppress("DEPRECATION")
                    imm.switchToNextInputMethod(token, false)
                }
            }
        } catch (_: Throwable) {
            toast(s(R.string.settings_enable_hint))
        }
    }

    private fun isDescendantOf(child: View, ancestor: View): Boolean {
        var p = child.parent
        while (p is View) {
            if (p === ancestor) return true
            p = p.parent
        }
        return false
    }

    private fun walk(v: View, action: (View) -> Unit) {
        action(v)
        if (v is ViewGroup) {
            for (i in 0 until v.childCount) {
                walk(v.getChildAt(i), action)
            }
        }
    }

    private fun color(id: Int): Int = resources.getColor(id, theme)

    private fun toast(message: String) {
        try {
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
        } catch (_: Throwable) {
            // 窗口不可用时忽略
        }
    }
}
