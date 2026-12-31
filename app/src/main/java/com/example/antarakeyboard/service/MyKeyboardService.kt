package com.example.antarakeyboard.service

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Color
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.ResultReceiver
import android.os.SystemClock
import android.text.TextUtils
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.InputMethodSubtype
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.drawable.toDrawable
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isEmpty
import com.example.antarakeyboard.R
import com.example.antarakeyboard.data.AppLanguageSettings
import com.example.antarakeyboard.data.ClassicLayouts
import com.example.antarakeyboard.data.EdgeSlotsStorage
import com.example.antarakeyboard.data.KeyboardPrefs
import com.example.antarakeyboard.data.LayoutStorage
import com.example.antarakeyboard.data.NumericPages
import com.example.antarakeyboard.data.PrefsManager
import com.example.antarakeyboard.data.ScriptMapper
import com.example.antarakeyboard.extensions.dp
import com.example.antarakeyboard.model.EdgeActionType
import com.example.antarakeyboard.model.EdgeSlot
import com.example.antarakeyboard.model.KeyConfig
import com.example.antarakeyboard.model.KeyMarkers
import com.example.antarakeyboard.model.KeyShape
import com.example.antarakeyboard.model.KeyboardConfig
import com.example.antarakeyboard.model.ensureSpaceMarkers
import com.example.antarakeyboard.model.hasSpaceMarker
import com.example.antarakeyboard.model.isSpaceLeftMarked
import com.example.antarakeyboard.model.isSpaceRightMarked
import com.example.antarakeyboard.service.input.KeyInputController
import com.example.antarakeyboard.ui.KeyView
import com.example.antarakeyboard.ui.defaultKeyboardLayout
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MyKeyboardService : InputMethodService() {

    /* ───────── STATE ───────── */

    private var isShifted = false
    /**
     * Auto-capitalization: the field asks for a capital at the cursor (a sentence start, a name …),
     * so the next letter is one. Ends with that letter, a tap on Shift or a cursor move.
     */
    private var autoShifted = false
    /** Auto-capitalization is switched on and this field may get it ([InputTypes.allowsAutoCaps]). */
    private var autoCapsField = false
    /** The field's caps mode at the cursor as last asked (`TextUtils.CAP_MODE_*`). */
    private var autoCapsMode = 0
    private var isDrawing = false
    // A redraw requested while one is in progress runs right after it instead of being dropped
    private var pendingRedraw = false
    private var isPasswordInput = false
    /** Double space → period is possible in this field (written text); the setting is read per space. */
    private var doubleSpaceField = false

    // Word suggestions: strip above the keys; the dictionary survives input view recreation
    private val suggestionStrip by lazy { SuggestionStrip(this, serviceScope, SuggestionStripHost()) }
    private var lastBottomInsetPx: Int = 0

    private var currentKeyboardConfig: KeyboardConfig = defaultKeyboardLayout
    private var currentShape: KeyShape = KeyShape.HEX

    /** Which page the keys show: the letters or one of the symbols pages ([symbolPage]). */
    private enum class Page { ALPHABET, SYMBOLS }
    private var page = Page.ALPHABET

    /** A symbols page as shown: its keys and the default page whose keys give the classic widths. */
    private class ShownPage(page: KeyboardConfig, default: KeyboardConfig) {
        val config = page.ensureSpaceMarkers()
        /** Only a default with the page's rows tells the widths of its places. */
        val slots = default.takeIf { it.rows.size == page.rows.size }
    }
    /** The numeric layout and the further symbols pages as shown, loaded when 123 opens them. */
    private var symbolPages: List<ShownPage> = emptyList()
    private var symbolPage = 0

    // Coroutine scope for the service lifecycle
    private val serviceJob = SupervisorJob()
    private val serviceScope = CoroutineScope(Dispatchers.Main + serviceJob)

    private lateinit var rootView: View
    private lateinit var keyboardContainer: LinearLayout
    private lateinit var overlayLayer: FrameLayout
    private lateinit var themedCtx: Context

    // Extracted managers
    private lateinit var deleteRestoreManager: DeleteRestoreManager
    private lateinit var edgeKeyManager: EdgeKeyManager
    private lateinit var longPressPopupManager: LongPressPopupManager
    private lateinit var edgeOverlayManager: EdgeOverlayManager
    private lateinit var hapticManager: HapticManager
    private lateinit var keyPreviewManager: KeyPreviewManager
    private lateinit var heightHandle: KeyboardHeightHandle
    /** Key height of the redraw in progress, then of the last finished one and the height it gave. */
    private var drawingKeyScale = KeyScale.DEFAULT
    private var drawnKeyScale = KeyScale.DEFAULT
    private var drawnHeightPx = 0

    /**
     * The numeric layout and every further symbols page, digits on top; a classic shape has its
     * own pages with and without the number row, each as tall as its alphabet ([KeyboardPrefs.getPagesId]).
     */
    private fun shownSymbolPages(): List<ShownPage> {
        val id = KeyboardPrefs.getPagesId(this)
        val numeric = ShownPage(LayoutStorage.loadNumericWithBinds(this, id), LayoutStorage.defaultNumeric(id))
        return listOf(numeric) + LayoutStorage.loadSymbolPagesWithBinds(this, id).mapIndexed { i, page ->
            ShownPage(page, LayoutStorage.defaultSymbols(id, i))
        }
    }

    /** Shows symbols page [index] (wrapping around); [reload] reads the pages again (123 pressed). */
    private fun showSymbolPage(index: Int, reload: Boolean = false) {
        if (reload || symbolPages.isEmpty()) symbolPages = shownSymbolPages()
        symbolPage = index.mod(symbolPages.size)
        currentKeyboardConfig = edgeKeyManager.applyEdgeKeys(symbolPages[symbolPage].config)
        page = Page.SYMBOLS
    }

    /** The page switch: the next symbols page ([step] 1), or the one before (-1, swipe up). */
    private fun switchSymbolPage(step: Int) {
        if (page != Page.SYMBOLS) return
        showSymbolPage(symbolPage + step)
        redrawKeyboard()
    }

    private var lastIsDark: Boolean? = null
    private var lastAppLanguage: String? = null
    private var targetKeyboardHeightPx: Int = 0
    /** Side paddings of the keyboard from its layout (classic shapes use none, see [applySidePadding]). */
    private var overlayBasePadL = 0
    private var overlayBasePadR = 0

    private lateinit var inputController: KeyInputController
    private val landscapeBuilder by lazy { LandscapeLayoutBuilder(this, LandscapeHost()) }
    private val classicBuilder by lazy { ClassicLayoutBuilder(this, ClassicHost()) }
    private val portraitBuilder by lazy { PortraitLayoutBuilder(this, PortraitHost()) }

    /** The letter and Shift keys as drawn: a new case only changes their labels ([showLetterCase]). */
    private val caseKeys = ArrayList<Pair<KeyView, String>>()

    private lateinit var emojiPickerManager: EmojiPickerManager

    private val languagePicker by lazy { LanguagePickerPopup(this, LanguagePickerHost()) }

    private var leftSpaceHeld = false
    private var rightSpaceHeld = false
    private var dualSpaceHoldJob: Job? = null
    private var dualSpacePickerWasShown = false

    private companion object {
        const val DUAL_SPACE_HOLD_MS = 4000L
        /** A hide this soon after an input started is the app restarting (rotation), not the user. */
        const val INPUT_RESTART_HIDE_MS = 500L
        /**
         * A hide or input restart this close to a rotation (before or after it) belongs to the
         * rotation: the app may hide while its old window goes away, before the new config arrives.
         */
        const val ROTATION_WINDOW_MS = 1500L
    }

    /**
     * Text field the user left the emoji panel open in (null = closed). It stays open there through
     * rotations and input restarts until its X button or another text field closes it.
     */
    private var emojiOpenInEditor: String? = null
    /** When the current input connection started (see hideSoftInput). */
    private var inputStartedAt = 0L
    /** When the last configuration change (rotation) arrived. */
    private var configChangedAt = -ROTATION_WINDOW_MS
    /** A hide that may still turn out to be part of a rotation; it closes the panel if none follows. */
    private var pendingEmojiCloseJob: Job? = null

    // RGB animation
    private val rgbAnimator by lazy { RgbBackgroundAnimator(this, serviceScope, ::applyRgbFrame) }
    /* ───────── LIFECYCLE ───────── */

    // The IME root view has no parent to inflate into; BackgroundSwipeListener calls performClick
    @SuppressLint("InflateParams", "ClickableViewAccessibility")
    override fun onCreateInputView(): View {
        // Recreate (theme / configuration change): stop work bound to the old views
        releaseInputViewResources()

        KeyboardPrefs.ensureDefaultLongPress(this)
        val isDark = PrefsManager.isDarkMode(this)

        val themeRes = if (isDark) {
            R.style.Theme_AntaraKeyboard_Dark
        } else {
            R.style.Theme_AntaraKeyboard_Light
        }

        themedCtx = ContextThemeWrapper(localizedContext(), themeRes)
        lastIsDark = isDark
        lastAppLanguage = PrefsManager.getAppLanguage(this)

        rootView = layoutInflater.cloneInContext(themedCtx)
            .inflate(R.layout.keyboard_view, null)

        overlayLayer = rootView.findViewById(R.id.keyboardRoot)
        keyboardContainer = rootView.findViewById(R.id.keyboardContainer)

        lastBottomInsetPx = 0

        // Initial background (the RGB animation is started in onStartInputView)
        if (!KeyboardPrefs.isAnyRgbModeEnabled(this)) {
            applyBackground(KeyboardPrefs.resolveKeyboardBackground(this, lastIsDark == true))
        }

        overlayLayer.clipChildren = false
        overlayLayer.clipToPadding = false
        keyboardContainer.clipChildren = false
        keyboardContainer.clipToPadding = false

        rootView.isFocusable = false
        rootView.isFocusableInTouchMode = false
        rootView.isLongClickable = false

        overlayLayer.isFocusable = false
        overlayLayer.isFocusableInTouchMode = false
        overlayLayer.isLongClickable = false
        overlayLayer.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS

        keyboardContainer.isFocusable = false
        keyboardContainer.isFocusableInTouchMode = false
        keyboardContainer.isLongClickable = false
        keyboardContainer.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS

        keyboardContainer.gravity = Gravity.CENTER_HORIZONTAL

        keyboardContainer.layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM
        )

        // Suggestion strip sits above the rows, outside keyboardContainer (whose children
        // must all be key rows – the side-button overlay relies on that)
        overlayLayer.addView(
            suggestionStrip.createView(),
            0,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                suggestionStrip.heightPx,
                Gravity.TOP
            ).apply { topMargin = handleStripPx() }
        )
        suggestionStrip.update()

        // Height handle: in the top padding and a thin strip above the suggestions and keys
        heightHandle = KeyboardHeightHandle(themedCtx, HeightHandleHost())
        overlayLayer.addView(
            heightHandle,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                KeyboardHeightHandle.STRIP_DP.dp(this),
                Gravity.TOP
            ).apply { topMargin = -overlayLayer.paddingTop }
        )

        inputController = KeyInputController(InputHost())

        // Swipe left/right to delete/restore also works on the background between keys
        overlayLayer.setOnTouchListener(BackgroundSwipeListener())

        // Initialize managers
        // A view recreated in a password field (theme change, rotation without an input restart)
        // keeps nothing deleted there either
        deleteRestoreManager = DeleteRestoreManager(this, serviceScope, DeleteRestoreHost())
            .apply { keepsDeletedText = !isPasswordInput }

        edgeKeyManager = EdgeKeyManager(this)
        longPressPopupManager = LongPressPopupManager(this, LongPressHost())
        edgeOverlayManager = EdgeOverlayManager(this, EdgeOverlayHost())
        // Localized context: category names follow the app language
        emojiPickerManager = EmojiPickerManager(themedCtx, serviceScope, EmojiPanelHost())

        hapticManager = HapticManager(this)
        applyVibrationPrefs()
        keyPreviewManager = KeyPreviewManager(this, KeyPreviewHost()).apply { setEnabled(!isPasswordInput) }

        overlayBasePadL = overlayLayer.paddingLeft
        overlayBasePadR = overlayLayer.paddingRight
        val basePadT = overlayLayer.paddingTop
        val basePadB = overlayLayer.paddingBottom

        ViewCompat.setOnApplyWindowInsetsListener(overlayLayer) { v, insets ->
            val navInset = insets.getInsetsIgnoringVisibility(
                WindowInsetsCompat.Type.navigationBars()
            ).bottom

            val tappableInset = insets.getInsetsIgnoringVisibility(
                WindowInsetsCompat.Type.tappableElement()
            ).bottom

            val gestureInset = insets.getInsetsIgnoringVisibility(
                WindowInsetsCompat.Type.systemGestures()
            ).bottom

            val bottomInset = maxOf(navInset, tappableInset, gestureInset)
            val insetChanged = lastBottomInsetPx != bottomInset

            lastBottomInsetPx = bottomInset
            v.setPadding(sidePaddingLeft(), basePadT, sidePaddingRight(), basePadB + bottomInset)

            v.post {
                if (insetChanged) {
                    targetKeyboardHeightPx = computeTargetKeyboardHeight()
                    redrawKeyboard()
                } else {
                    syncOverlayHeightToContent()
                }
            }

            insets
        }

        ViewCompat.requestApplyInsets(overlayLayer)

        targetKeyboardHeightPx = computeTargetKeyboardHeight()
        currentShape = KeyboardPrefs.getShape(this)

        showAlphabet()

        overlayLayer.post { redrawKeyboard() }
        return rootView
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        isExtractViewShown = false

        // Password fields: no key preview, so typed characters never appear on screen, and
        // nothing deleted there is kept for a swipe right
        isPasswordInput = InputTypes.isPassword(info)
        doubleSpaceField = InputTypes.allowsDoubleSpacePeriod(info)
        keyPreviewManager.setEnabled(!isPasswordInput)
        deleteRestoreManager.keepsDeletedText = !isPasswordInput

        // A capital where the field asks for one (main app switch); before the keys are drawn
        autoCapsField = KeyboardPrefs.isAutoCapsEnabled(this) && InputTypes.allowsAutoCaps(info)
        updateAutoCaps()

        // First: a language changed elsewhere switches the script, which the dictionary follows
        KeyboardPrefs.ensureDefaultLongPress(this)

        // Word suggestions (main app switch); nothing in passwords, numbers, e-mails or URLs
        suggestionStrip.startInput(info)

        // Refresh vibration preferences
        applyVibrationPrefs()

        val isDarkNow = PrefsManager.isDarkMode(this)

        val languageChanged = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU &&
            lastAppLanguage != null && lastAppLanguage != PrefsManager.getAppLanguage(this)

        if ((lastIsDark != null && lastIsDark != isDarkNow) || languageChanged) {
            lastIsDark = isDarkNow
            // New themed / localized views; the rest of this method then configures them
            recreateInputView()
        }
        lastIsDark = isDarkNow

        // Background color from KeyboardPrefs, or the RGB animation
        if (KeyboardPrefs.isAnyRgbModeEnabled(this)) {
            startRgbAnimation()
        } else {
            stopRgbAnimation()
            applyBackground(KeyboardPrefs.resolveKeyboardBackground(this, isDarkNow))
        }

        // Do NOT write theme colors into KeyboardPrefs here: the theme is only a fallback
        // while drawing, otherwise reset/start would overwrite the custom colors.

        currentShape = KeyboardPrefs.getShape(this)
        showAlphabet()

        // Number / phone / date fields open on the numeric layout
        if (InputTypes.prefersNumeric(info)) showSymbolPage(0, reload = true)

        targetKeyboardHeightPx = computeTargetKeyboardHeight()
        overlayLayer.post { redrawKeyboard() }
        // Another text field closes the emoji panel; in the same one it comes back. Right after a
        // rotation the app's recreated field may report another id, so the same app is enough
        val key = editorKey(info)
        if (emojiOpenInEditor != key) {
            val sameAppAfterRotation = recentlyRotated() &&
                emojiOpenInEditor?.substringBefore('/') == info?.packageName
            emojiOpenInEditor = if (sameAppAfterRotation) key else null
        }
        restoreEmojiPanel()
        // Android learns the language typed in (spell checker …); a language changed elsewhere too
        syncImeSubtype()
    }

    /**
     * Reports the app language in use as the keyboard's language: Android's current subtype of
     * Antara becomes the one of that language ([ImeSubtypes]); nothing happens when it already is.
     */
    private fun syncImeSubtype() {
        val imm = getSystemService(InputMethodManager::class.java) ?: return
        val id = ImeSubtypes.imeId(this)
        // The subtypes come from method.xml: read once per service
        val subtypes = imeSubtypes ?: imm.inputMethodList.firstOrNull { it.id == id }
            ?.let { info -> (0 until info.subtypeCount).map { info.getSubtypeAt(it) } }
            ?.also { imeSubtypes = it } ?: return
        val index = ImeSubtypes.subtypeIndex(subtypes.map { it.languageTag }, AppLanguageSettings.selectedTag(this))
        val subtype = subtypes.getOrNull(index) ?: return
        if (imm.currentInputMethodSubtype?.hashCode() == subtype.hashCode()) return
        runCatching {
            // Android 14+: only this one is on, so the keyboard picker names its language
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                imm.setExplicitlyEnabledInputMethodSubtypes(
                    id, if (ImeSubtypes.isDeviceLanguage(subtype.languageTag)) intArrayOf() else intArrayOf(subtype.hashCode())
                )
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                switchInputMethod(id, subtype)
            } else {
                val token = window?.window?.attributes?.token ?: return
                // The way before Android 9 (switchInputMethod with a subtype came in API 28)
                @Suppress("DEPRECATION")
                imm.setInputMethodAndSubtype(token, id, subtype)
            }
        }
    }

    /** Antara's IME subtypes (one per app language, [ImeSubtypes]), once read. */
    private var imeSubtypes: List<InputMethodSubtype>? = null

    /** The main app's Vibration switch and strength slider. */
    private fun applyVibrationPrefs() {
        hapticManager.setEnabled(KeyboardPrefs.isVibrationEnabled(this))
        hapticManager.setStrength(KeyboardPrefs.getVibrationStrength(this))
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        resetTransientState()
        suggestionStrip.clear()
    }

    override fun onUpdateSelection(
        oldSelStart: Int,
        oldSelEnd: Int,
        newSelStart: Int,
        newSelEnd: Int,
        candidatesStart: Int,
        candidatesEnd: Int
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        // Every typed key, delete, suggestion and cursor move ends up here
        suggestionStrip.refresh()
        // Only a moved cursor asks again, so a tap on Shift against an auto capital lasts until then
        if (newSelStart != oldSelStart || newSelEnd != oldSelEnd) updateAutoCaps()
    }

    /** The suggestion strip's view of this service. */
    private inner class SuggestionStripHost : SuggestionStrip.Host {
        override val themedContext: Context get() = themedCtx
        override val inputConnection: InputConnection? get() = currentInputConnection
        override fun textColor() = emojiPickerColors().text
        override fun keyFeedback() = hapticManager.onKeyDown()
        override fun onSuggestionApplied() = deleteRestoreManager.clearRestoreBuffer()
    }

    override fun onWindowHidden() {
        super.onWindowHidden()
        resetTransientState()
        stopRgbAnimation()
    }

    override fun onEvaluateFullscreenMode() = false
    override fun onCreateExtractTextView(): View? = null

    override fun onDestroy() {
        // Popups and manager jobs (no-op if the input view was never created)
        releaseInputViewResources()

        // Cancel all coroutines
        serviceScope.cancel()
        super.onDestroy()
    }

    /**
     * Context whose resources use the app language. Android 13+ applies per-app locales to the
     * whole process (and calls onConfigurationChanged), so only older versions need the override.
     */
    // Language splits are disabled in build.gradle.kts (bundle.language.enableSplit), so every
    // translation is installed and no Play Core download is needed
    @SuppressLint("AppBundleLocaleChanges")
    private fun localizedContext(): Context {
        val tag = PrefsManager.getAppLanguage(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU || tag.isEmpty()) return this
        val config = Configuration(resources.configuration)
        config.setLocale(Locale.forLanguageTag(tag))
        return createConfigurationContext(config)
    }

    /** Dismisses popups and stops jobs owned by the current input view, if one exists. */
    private fun releaseInputViewResources() {
        stopRgbAnimation()
        languagePicker.hide()
        if (::emojiPickerManager.isInitialized) emojiPickerManager.hide()
        if (::longPressPopupManager.isInitialized) longPressPopupManager.hideLongPressPopup()
        if (::keyPreviewManager.isInitialized) keyPreviewManager.hide()
        if (::deleteRestoreManager.isInitialized) deleteRestoreManager.resetState()
        cancelDualSpaceHoldTimer()
        isDrawing = false
        pendingRedraw = false
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        configChangedAt = SystemClock.uptimeMillis()
        // A hide that came just before the rotation was the app's old window going away
        pendingEmojiCloseJob?.cancel()

        // Recreate (onCreateInputView releases popups and jobs of the old view) keyboard view to adapt to new configuration
        recreateInputView()
        restoreEmojiPanel()
    }

    private fun resetTransientState() {
        isShifted = false
        autoShifted = false

        if (::deleteRestoreManager.isInitialized) deleteRestoreManager.resetState()
        if (::emojiPickerManager.isInitialized) hideEmojiPopup()
        if (::longPressPopupManager.isInitialized) hideLongPressPopup()
        if (::keyPreviewManager.isInitialized) keyPreviewManager.hide()
        languagePicker.hide()
        resetDualSpaceHoldState()
    }

    private fun recreateInputView() {
        setInputView(onCreateInputView())
    }

    /* ───────── HELPERS ───────── */

    private fun mapForSelectedScript(text: String): String =
        ScriptMapper.map(KeyboardPrefs.getSelectedLongPressPreset(this), text)

    private fun handleDualSpaceDown(key: KeyConfig) {
        if (!key.hasSpaceMarker()) return

        if (key.isSpaceLeftMarked()) {
            leftSpaceHeld = true
        }

        if (key.isSpaceRightMarked()) {
            rightSpaceHeld = true
        }

        if (
            languageHoldSpacesHeld() &&
            dualSpaceHoldJob == null &&
            !languagePicker.isShowing
        ) {
            dualSpacePickerWasShown = false

            dualSpaceHoldJob = serviceScope.launch {
                delay(DUAL_SPACE_HOLD_MS.milliseconds)
                dualSpaceHoldJob = null

                if (languageHoldSpacesHeld()) {
                    dualSpacePickerWasShown = true
                    languagePicker.show()
                }
            }
        }
    }

    private fun handleDualSpaceUpOrCancel(key: KeyConfig): Boolean {
        if (!key.hasSpaceMarker()) return false

        val shouldConsumeSpace =
            dualSpacePickerWasShown || languagePicker.isShowing

        if (key.isSpaceLeftMarked()) {
            leftSpaceHeld = false
        }

        if (key.isSpaceRightMarked()) {
            rightSpaceHeld = false
        }

        if (!languageHoldSpacesHeld()) {
            cancelDualSpaceHoldTimer()
        }

        if (!leftSpaceHeld && !rightSpaceHeld && !languagePicker.isShowing) {
            dualSpacePickerWasShown = false
        }

        return shouldConsumeSpace
    }

    /**
     * The language picker opens after holding both space keys, or the only one (classic layouts:
     * any space key, its pieces are one key unless the user moved them apart). Space keys next to
     * each other are one key with both markers ([com.example.antarakeyboard.model.SpaceKeys.merged]), so holding it is enough.
     */
    private fun languageHoldSpacesHeld(): Boolean {
        val spaces = currentKeyboardConfig.rows.sumOf { row -> row.keys.count { it.label == " " } }
        return if (spaces < 2 || currentShape.isClassic) leftSpaceHeld || rightSpaceHeld
        else leftSpaceHeld && rightSpaceHeld
    }

    private fun cancelDualSpaceHoldTimer() {
        dualSpaceHoldJob?.cancel()
        dualSpaceHoldJob = null
    }

    private fun resetDualSpaceHoldState() {
        leftSpaceHeld = false
        rightSpaceHeld = false
        dualSpacePickerWasShown = false
        cancelDualSpaceHoldTimer()
    }
    /** The shape the keys are drawn with: 3-row hexagons are tall ones (both orientations). */
    private fun effectiveShape(): KeyShape {
        val savedRowCount = KeyboardPrefs.getRowCount(this)
        return if (
            savedRowCount == 3 &&
            currentShape == KeyShape.HEX
        ) {
            KeyShape.HEX_TALL
        } else {
            currentShape.drawShape
        }
    }

    private fun activeAlphabetBaseLayout(): KeyboardConfig {
        val layout = LayoutStorage.loadAlphabetWithBinds(this, KeyboardPrefs.getLayoutId(this))
        // A classic shape with its number row switched off: the first row is left out
        ClassicLayouts.visibleAlphabet(layout, numberRow = !KeyboardPrefs.hidesNumberRow(this))
        return layout.ensureSpaceMarkers()
    }

    /** Shows the letters as stored (drawn in capitals while they type capitals); the caller redraws. */
    private fun showAlphabet() {
        currentKeyboardConfig = edgeKeyManager.applyEdgeKeys(activeAlphabetBaseLayout())
        page = Page.ALPHABET
    }

    /** Letters type (and show) capitals: Shift, or an auto capital on the letters page. */
    private fun capitals(): Boolean = isShifted || (autoShifted && page == Page.ALPHABET)

    /** What a letter key shows: its letter in the case it types, in the selected script. */
    private fun letterLabel(label: String): String = mapForSelectedScript(
        if (capitals()) label.uppercase(Locale.ROOT) else label.lowercase(Locale.ROOT)
    )

    private fun shiftMarker(): String = if (capitals()) KeyMarkers.SHIFT_ON else KeyMarkers.SHIFT_OFF

    /**
     * Shows the case the letters type now (Shift, an auto capital) on the keys as drawn. Only the
     * labels change: rebuilding the keys would cancel the touch of a key under a finger, and an auto
     * capital comes and goes while the user types.
     */
    private fun showLetterCase() {
        for ((kv, label) in caseKeys) {
            kv.text = if (label == "⇧") shiftMarker() else letterLabel(label)
        }
        if (::edgeOverlayManager.isInitialized) edgeOverlayManager.refreshShiftButtons()
    }

    /**
     * Auto-capitalization: asks the field whether the letter at the cursor starts with a capital
     * (Android's own rule, `TextUtils.getCapsMode`, for what the field asks: sentences, words, all).
     */
    private fun updateAutoCaps() {
        autoCapsMode = if (autoCapsField) {
            currentInputConnection?.getCursorCapsMode(currentInputEditorInfo?.inputType ?: 0) ?: 0
        } else {
            0
        }
        val on = autoCapsMode != 0
        if (on == autoShifted) return
        autoShifted = on
        showLetterCase()
    }

    /**
     * [text] was typed: after a letter or digit no capital is due any more (unless the field asks for
     * all capitals), so the auto capital ends at once, before the app reports the new cursor.
     */
    private fun endAutoCapital(text: String) {
        val last = text.lastOrNull() ?: return
        if (!autoShifted || !last.isLetterOrDigit()) return
        if (autoCapsMode and TextUtils.CAP_MODE_CHARACTERS != 0) return
        autoShifted = false
        showLetterCase()
    }

    // The page is known; the keys can't tell (a symbol like µ is a letter too)
    private fun isAlphabetLayoutActive(): Boolean = page == Page.ALPHABET

    private fun hideEmojiPopup() {
        emojiPickerManager.hide()
    }

    /** The language picker's view of this service. */
    private inner class LanguagePickerHost : LanguagePickerPopup.Host {
        override val themedContext: Context get() = themedCtx
        override val rootView: View get() = this@MyKeyboardService.rootView
        override fun colors() = emojiPickerColors()
        override fun onShow() {
            hideLongPressPopup()
            hideEmojiPopup()
            cancelDualSpaceHoldTimer()
            dualSpacePickerWasShown = true
        }
        override fun onDismissed() {
            if (!leftSpaceHeld && !rightSpaceHeld) {
                dualSpacePickerWasShown = false
            }
        }
        override fun onLanguagePicked(tag: String) = applyLanguageFromPicker(tag)
    }

    /** Language chosen on the keyboard: same effect as the main app's Language dropdown. */
    private fun applyLanguageFromPicker(tag: String) {
        AppLanguageSettings.select(this, tag)
        syncImeSubtype()
        applyLongPressPresetAndRefresh(KeyboardPrefs.getSelectedLongPressPreset(this))
        // New language for the keyboard's own texts (Android 13+ also sends a configuration change)
        overlayLayer.post { recreateInputView() }
    }

    private fun applyLongPressPresetAndRefresh(presetId: String) {
        KeyboardPrefs.applyLongPressPreset(this, presetId)
        showAlphabet()

        resetDualSpaceHoldState()
        languagePicker.hide()
        // Another script types another language: switch the suggestion dictionary too
        suggestionStrip.onScriptChanged()
        redrawKeyboard()
    }

    // Back hides the keyboard as usual and forgets an open emoji panel, so the keyboard comes back
    // without it (rotations and input restarts never send Back, so they keep the panel)
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK && emojiOpenInEditor != null) closeEmojiPicker()
        return super.onKeyDown(keyCode, event)
    }

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        inputStartedAt = SystemClock.uptimeMillis()
    }

    /**
     * The field is left (another field or app gets the input; a restart of the same field does not
     * finish it): deleted text belongs to the field it was deleted in, it is never restored elsewhere.
     */
    override fun onFinishInput() {
        super.onFinishInput()
        if (::deleteRestoreManager.isInitialized) deleteRestoreManager.clearRestoreBuffer()
    }

    override fun onWindowShown() {
        super.onWindowShown()
        restoreEmojiPanel()
    }

    /**
     * The keyboard hidden on purpose (the navigation bar's hide button, or the app) forgets an open
     * emoji panel like Back does, so it comes back with the letters. Some apps (Google search) also
     * hide it while they restart after a rotation – right after the new input started
     * ([onStartInput]), or even before the new configuration reaches the keyboard
     * ([onConfigurationChanged]); such a hide keeps the panel. A hide with no rotation around it
     * closes the panel once [ROTATION_WINDOW_MS] has passed without one. This is not a limit on how
     * long the panel stays open: a rotation keeps it however long it has been open.
     */
    // Deprecated, but the only hook for a deliberate hide; there is no replacement.
    @Suppress("OVERRIDE_DEPRECATION")
    override fun onCreateInputMethodInterface(): AbstractInputMethodImpl = object : InputMethodImpl() {
        override fun hideSoftInput(flags: Int, resultReceiver: ResultReceiver?) {
            if (emojiOpenInEditor != null && !partOfRotation()) {
                pendingEmojiCloseJob?.cancel()
                pendingEmojiCloseJob = serviceScope.launch {
                    delay(ROTATION_WINDOW_MS.milliseconds)
                    closeEmojiPicker()
                }
            }
            super.hideSoftInput(flags, resultReceiver)
        }
    }

    private fun recentlyRotated() = SystemClock.uptimeMillis() - configChangedAt < ROTATION_WINDOW_MS

    /** An app restarting after a rotation hides right after its new input started, or around the rotation. */
    private fun partOfRotation() =
        SystemClock.uptimeMillis() - inputStartedAt < INPUT_RESTART_HIDE_MS || recentlyRotated()

    private fun showEmojiPicker() {
        // A delete/restore swipe must never keep running behind the picker
        stopSwipeGestures()
        hideLongPressPopup()
        hideEmojiPopup()

        pendingEmojiCloseJob?.cancel()
        emojiPickerManager.show()
        emojiOpenInEditor = editorKey(currentInputEditorInfo)
    }

    private fun closeEmojiPicker() {
        pendingEmojiCloseJob?.cancel()
        emojiOpenInEditor = null
        hideEmojiPopup()
    }

    private fun editorKey(info: EditorInfo?): String = "${info?.packageName}/${info?.fieldId}"

    /**
     * Shows the emoji panel again on the current input view if the user left it open. Rotating
     * recreates the view, and some apps (e.g. Google search) also restart the input a moment later,
     * so this runs after each of those steps; a panel already showing is left alone.
     */
    private fun restoreEmojiPanel() {
        if (emojiOpenInEditor == null) return
        overlayLayer.post {
            if (emojiOpenInEditor != null && ::emojiPickerManager.isInitialized && !emojiPickerManager.isShowing) {
                showEmojiPicker()
            }
        }
    }

    private fun isPortrait() =
        resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT

    private fun isLandscape() =
        resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    private fun computeTargetKeyboardHeight(): Int {
        val screenH = resources.displayMetrics.heightPixels
        val savedRowCount = KeyboardPrefs.getRowCount(this)

        return if (isPortrait()) {
            portraitKeyboardHeight(screenH)
        } else {
            val ratio = when (savedRowCount) {
                3 -> 0.28f
                4 -> 0.38f
                5 -> 0.52f
                else -> 0.36f
            }

            val minH = when (savedRowCount) {
                3 -> 120.dp(this)
                4 -> 160.dp(this)
                5 -> 175.dp(this)
                else -> 120.dp(this)
            }

            (screenH * ratio).roundToInt().coerceAtLeast(minH)
        }
    }

    /** Room the height handle takes above the suggestions and keys, beyond the top padding. */
    private fun handleStripPx(): Int =
        (KeyboardHeightHandle.STRIP_DP.dp(this) - overlayLayer.paddingTop).coerceAtLeast(0)

    private fun portraitKeyboardHeight(screenH: Int): Int =
        (screenH * 0.36f).roundToInt().coerceAtLeast(230.dp(this))

    private fun totalVisibleRows(): Int {
        var rows = currentKeyboardConfig.rows.size
        if (currentKeyboardConfig.specialLeft.isNotEmpty()) rows += 1
        if (currentKeyboardConfig.specialRight.isNotEmpty()) rows += 1
        return rows.coerceAtLeast(1)
    }

    private fun keyHeight(): Int {
        val containerH = (targetKeyboardHeightPx + lastBottomInsetPx).takeIf { it > 0 }
            ?: computeTargetKeyboardHeight()

        val usableH = (containerH - overlayLayer.paddingTop - overlayLayer.paddingBottom)
            .coerceAtLeast(120.dp(this))

        return KeySizing.keyHeight(sizingSpec(), totalVisibleRows(), usableH)
    }

    private fun sizingSpec() = KeySizing.Spec(
        rowCount = KeyboardPrefs.getRowCount(this),
        shape = currentShape.drawShape,
        landscape = isLandscape(),
        density = resources.displayMetrics.density
    )

    /** Classic shapes reach from edge to edge (their side buttons sit at the screen edge). */
    private fun sidePaddingLeft() = if (currentShape.isClassic) 0 else overlayBasePadL
    private fun sidePaddingRight() = if (currentShape.isClassic) 0 else overlayBasePadR

    private fun applySidePadding() {
        val l = sidePaddingLeft()
        val r = sidePaddingRight()
        if (overlayLayer.paddingLeft != l || overlayLayer.paddingRight != r) {
            overlayLayer.setPadding(l, overlayLayer.paddingTop, r, overlayLayer.paddingBottom)
        }
    }

    private fun availableKeyboardWidthPx(): Int {
        val w = overlayLayer.width
        val base = if (w > 0) w else resources.displayMetrics.widthPixels
        return (base - overlayLayer.paddingLeft - overlayLayer.paddingRight).coerceAtLeast(200.dp(this))
    }

    private fun syncOverlayHeightToContent() {
        if (!::overlayLayer.isInitialized || !::keyboardContainer.isInitialized) return
        if (overlayLayer.width <= 0 || keyboardContainer.isEmpty()) return

        /*
         * Important: keyboardContainer.height can be clipped by the overlay's current
         * height, so it is measured again with an UNSPECIFIED height to get the real
         * height of all rows.
         */
        val contentWidth = (
                overlayLayer.width -
                        overlayLayer.paddingLeft -
                        overlayLayer.paddingRight
                ).coerceAtLeast(200.dp(this))

        keyboardContainer.measure(
            View.MeasureSpec.makeMeasureSpec(
                contentWidth,
                View.MeasureSpec.EXACTLY
            ),
            View.MeasureSpec.makeMeasureSpec(
                0,
                View.MeasureSpec.UNSPECIFIED
            )
        )

        val contentH = keyboardContainer.measuredHeight
        if (contentH <= 0) return

        /*
         * paddingBottom already contains the navigation/system inset. No artificial
         * minTarget or extraBottomSafety is added: they left empty space at the top.
         */
        val stripH = if (suggestionStrip.isVisible) {
            suggestionStrip.heightPx
        } else {
            0
        }
        val desiredHeight =
            contentH +
                    stripH +
                    handleStripPx() +
                    overlayLayer.paddingTop +
                    overlayLayer.paddingBottom

        /*
         * Only a guard against a completely wrong measurement, not the normal
         * keyboard limit.
         */
        val screenH = resources.displayMetrics.heightPixels

        val screenLimit = if (isLandscape()) {
            (screenH * 0.85f).roundToInt()
        } else {
            (screenH * 0.70f).roundToInt()
        }.coerceAtLeast(120.dp(this))

        val newHeight = desiredHeight.coerceIn(
            1.dp(this),
            screenLimit
        )

        // Remove a minimum height that may be left over from earlier.
        overlayLayer.minimumHeight = 0

        val lp = overlayLayer.layoutParams ?: ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            newHeight
        )

        if (lp.height != newHeight) {
            lp.height = newHeight
            overlayLayer.layoutParams = lp
            overlayLayer.requestLayout()
        }
    }

    /* ───────── DELETE / RESTORE (DeleteRestoreManager) ───────── */

    /**
     * Delete/restore swipe on the keyboard background (gaps between keys, around the rows),
     * with the same thresholds as on keys. Touches that start on a key are handled by the key.
     */
    private inner class BackgroundSwipeListener : View.OnTouchListener {
        private var downX = 0f
        private var downY = 0f
        private var mode = SwipeMode.NONE

        override fun onTouch(v: View, e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX
                    downY = e.rawY
                    mode = SwipeMode.NONE
                    hideLongPressPopup()
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX
                    val absDx = abs(dx)
                    val absDy = abs(e.rawY - downY)
                    if (KeyInputController.isSidewaysSwipe(absDx, absDy, resources)) {
                        if (dx < 0f) {
                            if (mode != SwipeMode.DELETE) {
                                mode = SwipeMode.DELETE
                                deleteRestoreManager.startSwipeDelete(absDx)
                            } else {
                                deleteRestoreManager.updateSwipeDelete(absDx)
                            }
                        } else {
                            if (mode != SwipeMode.RESTORE) {
                                mode = SwipeMode.RESTORE
                                deleteRestoreManager.startSwipeRestore(absDx)
                            } else {
                                deleteRestoreManager.updateSwipeRestore(absDx)
                            }
                        }
                    }
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    stopSwipeGestures()
                    mode = SwipeMode.NONE
                    if (e.actionMasked == MotionEvent.ACTION_UP) v.performClick()
                }

                else -> return false
            }
            return true
        }
    }

    private enum class SwipeMode { NONE, DELETE, RESTORE }

    /** Stops every running delete/restore swipe and backspace hold. */
    private fun stopSwipeGestures() {
        if (!::deleteRestoreManager.isInitialized) return
        deleteRestoreManager.stopSwipeDelete()
        deleteRestoreManager.stopSwipeRestore()
        deleteRestoreManager.stopBackspaceHold()
        if (::inputController.isInitialized) inputController.reset()
    }

    /**
     * Types [text] exactly as it is. Every text the keyboard types ends the swipe-restore buffer
     * (also [commitText] and the double-space period), so nothing deleted earlier comes back after it.
     */
    private fun commitExactText(text: String) {
        deleteRestoreManager.clearRestoreBuffer()
        currentInputConnection?.commitText(text, 1)
        endAutoCapital(text)
    }

    /** The capital of the letter key [label] (a swipe up on it) in the selected script. */
    private fun commitCapital(label: String) = commitExactText(mapForSelectedScript(label.uppercase(Locale.ROOT)))

    /* ───────── INPUT API for Controller ───────── */

    private fun backspaceOnce() {
        deleteRestoreManager.backspaceOnce()
    }

    /**
     * Enter follows the editor: runs its action (Search, Send, Go, Done…) unless the field asks
     * for plain Enter (no action / IME_FLAG_NO_ENTER_ACTION), in which case a newline is sent.
     */
    private fun sendEnter() {
        deleteRestoreManager.clearRestoreBuffer()
        sendKeyChar('\n')
    }

    /**
     * Shift: capitals on until tapped again, or off – an auto capital too (a tap on Shift at a
     * sentence start types that letter small). The long-press letters follow on the letters page
     * ([KeyTouchHost.lettersInCapitals]; it has a 123 key too, so the page decides, not its keys).
     */
    private fun toggleShift() {
        if (capitals()) {
            isShifted = false
            autoShifted = false
        } else {
            isShifted = true
        }
        showLetterCase()
    }

    private fun commitText(text: String) {
        if (text !in KeyMarkers.PAGE_KEYS) {
            deleteRestoreManager.clearRestoreBuffer()
        }

        // The page switches (1/2 …) are handled by their key itself (KeyTouchListener)
        when (text) {
            "123" -> {
                showSymbolPage(0, reload = true)
                redrawKeyboard()
                return
            }

            "ABC", "abc" -> {
                showAlphabet()
                redrawKeyboard()
                return
            }
        }

        val out = if (text.length == 1 && text[0].isLetter()) letterLabel(text) else mapForSelectedScript(text)

        if (out == " ") {
            commitSpace()
        } else {
            currentInputConnection?.commitText(out, 1)
            endAutoCapital(out)
        }
    }

    /** A space; right after "word " it turns that space into ". " (double space → period). */
    private fun commitSpace() {
        val ic = currentInputConnection ?: return
        // Read now: the switch may change while the keyboard stays open in this field
        if (doubleSpaceField && KeyboardPrefs.isDoubleSpacePeriodEnabled(this) &&
            DoubleSpacePeriod.shouldReplace(ic.getTextBeforeCursor(2, 0))
        ) {
            ic.beginBatchEdit()
            ic.deleteSurroundingText(1, 0)
            ic.commitText(". ", 1)
            ic.endBatchEdit()
        } else {
            ic.commitText(" ", 1)
        }
    }

    /* ───────── LONG PRESS POPUP (LongPressPopupManager) ───────── */

    /**
     * Popup follows the active theme / Colors settings: keyboard background as surface,
     * the long-pressed key's own colors for cells, Enter colors for the selected cell.
     */
    private fun longPressPopupColors(anchor: View): LongPressPopupManager.Colors {
        // Under RGB the rgbBackgroundProvider supplies the live surface; this is the fallback
        val popupBg = popupSurfaceColor()

        val (keyBg, keyText) = pressedKeyColors(anchor)
        return LongPressPopupManager.Colors(
            popupBg = popupBg,
            keyBg = keyBg,
            keyText = keyText,
            activeBg = KeyboardPrefs.getEnterBg(this),
            activeText = KeyboardPrefs.getEnterIcon(this)
        )
    }

    /**
     * Opaque surface for keyboard popups: the keyboard background, or the theme background
     * when the keyboard is animated (RGB) or (nearly) transparent.
     */
    private fun popupSurfaceColor(): Int {
        val themeBg = KeyboardPrefs.getThemeDefaultsForMode(this, lastIsDark == true).keyboardBg
        if (KeyboardPrefs.isAnyRgbModeEnabled(this)) return themeBg
        val bg = KeyboardPrefs.resolveKeyboardBackground(this, lastIsDark == true)
        return if (Color.alpha(bg) < 0xC0) themeBg else bg
    }

    /** Emoji picker follows the keyboard: background as surface, regular key colors for buttons. */
    private fun emojiPickerColors(): EmojiPickerManager.Colors {
        val background = popupSurfaceColor()
        val (button, text) = keyColors()

        return EmojiPickerManager.Colors(
            background = background,
            panel = ColorUtils.blendARGB(background, button, 0.35f),
            button = button,
            text = text,
            hint = ColorUtils.setAlphaComponent(text, 0x99)
        )
    }

    /** (background, text) of a key as drawn — custom Colors setting or theme default. */
    private fun pressedKeyColors(anchor: View): Pair<Int, Int> {
        val themeColors = KeyboardPrefs.getThemeDefaultsForMode(this, lastIsDark == true)
        val kv = anchor as? KeyView
        return Pair(
            kv?.customBgColor ?: themeColors.keyFill,
            kv?.currentTextColor ?: themeColors.keyText
        )
    }

    private fun hideLongPressPopup() {
        longPressPopupManager.hideLongPressPopup()
    }

    /* ───────── LAYOUT ───────── */

    /**
     * Row sizing with the key height slider applied (see [KeySizing.baseRowSizing] for the tuned defaults).
     * The keys themselves grow ([KeyView.heightStretch]); sizes and row spacing stay as tuned.
     * Only the honeycomb overlap grows with the hexagon tips so the rows stay interlocked.
     */
    private fun computeRowSizing(count: Int, availW: Int): KeySizing.RowSizing {
        val base = KeySizing.baseRowSizing(sizingSpec(), count, availW, ::keyHeight)
        val f = keyHeightStretch()
        if (f == 1f || base.overlapPx == 0) return base

        val shape = effectiveShape()
        val hexHeight = when (shape) {
            KeyShape.HEX -> minOf(base.keyW, base.keyH) * 0.96f
            KeyShape.HEX_TALL -> base.keyH * 0.96f
            else -> return base
        }
        return base.copy(overlapPx = KeyScale.honeycombOverlap(base.overlapPx, hexHeight, f))
    }

    /** Key height factor of the orientation in use (main app sliders / height handle, 1 = tuned default). */
    private fun keyHeightFactor(): Float = KeyScale.clamp(KeyboardPrefs.getKeyScale(this, isLandscape()))

    /** Height stretch the keys are drawn with (portrait or landscape). */
    private fun keyHeightStretch(): Float =
        if (isLandscape()) landscapeKeyHeightStretch() else portraitKeyHeightStretch()

    /**
     * Portrait: the slider factor times the layout's own default (in landscape: the landscape
     * slider's, see [landscapeKeyHeightStretch]).
     * 3-row portrait triangles are taller by default (what used to be 150 % on the slider).
     */
    private fun portraitKeyHeightStretch(): Float {
        val threeRows = KeyboardPrefs.getRowCount(this) == 3
        val layoutDefault = when {
            threeRows && currentShape == KeyShape.TRIANGLE -> KeyScale.THREE_ROW_TRIANGLE_DEFAULT
            threeRows && currentShape == KeyShape.CUBE -> KeyScale.THREE_ROW_CUBE_DEFAULT
            else -> 1f
        }
        return keyHeightFactor() * layoutDefault
    }

    /**
     * Landscape keys are drawn exactly as tall as the portrait keys would be at the landscape key
     * height: the stretch turns the shape height of the square landscape key into that one.
     */
    private fun landscapeKeyHeightStretch(): Float {
        var w = landscapeBuilder.keySizePx().toFloat()
        var h = landscapeBuilder.keyBoxHeightPx().toFloat()
        if (keysForcedSquare(landscape = true) && effectiveShape() != KeyShape.HEX_TALL) {
            w = minOf(w, h)
            h = w
        }
        val base = KeyView.shapeHeight(effectiveShape(), w, h)
        if (base <= 0f) return keyHeightFactor()
        return portraitKeyShapeHeightPx() / base
    }

    /**
     * Row sizing of the widest portrait row, computed the way portrait builds its rows
     * (screen sides swapped), so it is the same whichever orientation asks.
     */
    private fun portraitRowSizing(): KeySizing.RowSizing {
        val dm = resources.displayMetrics
        // Same width as availableKeyboardWidthPx() in portrait (the side paddings do not rotate)
        val portraitW = (minOf(dm.widthPixels, dm.heightPixels) -
            overlayLayer.paddingLeft - overlayLayer.paddingRight).coerceAtLeast(200.dp(this))
        val portraitH = maxOf(dm.widthPixels, dm.heightPixels)
        val spec = sizingSpec().copy(landscape = false)
        val keyH = KeySizing.keyHeight(spec, totalVisibleRows(), portraitKeyboardHeight(portraitH))
        val widestRow = currentKeyboardConfig.rows.maxOfOrNull { row ->
            row.keys.count { !it.longPressBindings.contains(KeyMarkers.EDGE_GHOST) }
        }?.coerceAtLeast(1) ?: 1
        return KeySizing.baseRowSizing(spec, widestRow, portraitW) { keyH }
    }

    /** Drawn shape height of the portrait keys at 100 % on the key height slider (px). */
    private fun portraitBaseShapeHeightPx(): Float {
        val sizing = portraitRowSizing()
        val shape = effectiveShape()
        var w = sizing.keyW.toFloat()
        var h = sizing.keyH.toFloat()
        if (keysForcedSquare(landscape = false) && shape != KeyShape.HEX_TALL) {
            w = minOf(w, h)
            h = w
        }
        return KeyView.shapeHeight(shape, w, h)
    }

    /** Drawn key height of the portrait layout (px), with the key height of the orientation in use. */
    private fun portraitKeyShapeHeightPx(): Float =
        portraitBaseShapeHeightPx() * portraitKeyHeightStretch()

    /** Extra vertical space between rows from the row spacing slider (px, may be negative). */
    private fun rowSpacingPx(): Int =
        KeyScale.clampRowSpacing(KeyboardPrefs.getRowSpacingDp(this)).dp(this)

    /**
     * Whether keys are drawn square (KeyView.forceSquare). Only portrait triangles
     * and the 3-row portrait cube use their own height; HEX_TALL is never squared.
     */
    private fun keysForcedSquare(landscape: Boolean = isLandscape()): Boolean {
        val shape = effectiveShape()
        if (shape == KeyShape.HEX_TALL) return false
        val rows = KeyboardPrefs.getRowCount(this)
        val allowNonSquare = if (landscape) {
            // Landscape triangles get a box just as tall as the triangle (LandscapeLayoutBuilder)
            shape == KeyShape.TRIANGLE
        } else {
            shape == KeyShape.TRIANGLE || (rows == 3 && shape == KeyShape.CUBE)
        }
        return !allowNonSquare
    }

    private fun redrawKeyboard() {
        if (!::keyboardContainer.isInitialized) return
        if (!::overlayLayer.isInitialized) return
        if (isDrawing) {
            pendingRedraw = true
            return
        }

        isDrawing = true
        drawingKeyScale = keyHeightFactor()

        serviceScope.launch {
            keyboardContainer.removeAllViews()
            caseKeys.clear()
            applySidePadding()
            // After the padding: the key sizes depend on the width it leaves
            keyLook = null
            if (currentShape.isClassic) {
                // Side buttons are keys inside the rows (ClassicLayoutBuilder)
                edgeOverlayManager.clearEdgeSlots()
                classicBuilder.build()
                keyboardContainer.post {
                    syncOverlayHeightToContent()
                    finishRedraw()
                }
                return@launch
            }
            if (isLandscape()) {
                landscapeBuilder.build()

                keyboardContainer.post {
                    syncOverlayHeightToContent()
                    edgeOverlayManager.clearEdgeSlots()
                    edgeOverlayManager.drawLandscapeSideSlots()
                    finishRedraw()
                }
                return@launch
            }

            portraitBuilder.build()

            keyboardContainer.post {
                syncOverlayHeightToContent()
                overlayLayer.post {
                    edgeOverlayManager.drawEdgeSlots()
                    finishRedraw()
                }
            }
        }
    }

    private fun finishRedraw() {
        isDrawing = false
        drawnKeyScale = drawingKeyScale
        drawnHeightPx = overlayLayer.layoutParams?.height ?: 0
        // Colors may have changed (Colors popup) without a new input view
        heightHandle.invalidate()
        if (pendingRedraw) {
            pendingRedraw = false
            redrawKeyboard()
        }
    }

    /* ───────── MANAGER HOSTS ───────── */

    /** The delete / restore manager's view of this service. */
    private inner class DeleteRestoreHost : DeleteRestoreManager.Host {
        override val inputConnection: InputConnection? get() = currentInputConnection
    }

    /** The long-press popup's view of this service. */
    private inner class LongPressHost : LongPressPopupManager.Host {
        override val overlayLayer: FrameLayout get() = this@MyKeyboardService.overlayLayer
        override val themedContext: Context get() = themedCtx
        override val currentShape: KeyShape get() = this@MyKeyboardService.currentShape
        override fun keyHeightFactor() = this@MyKeyboardService.keyHeightFactor()
        override fun rowSpacingPx() = this@MyKeyboardService.rowSpacingPx()
        override fun colors(anchor: View) = longPressPopupColors(anchor)
        override fun rgbBackground() = if (rgbAnimator.isRunning) rgbAnimator.newDrawable() else null
    }

    /** The key preview's view of this service. */
    private inner class KeyPreviewHost : KeyPreviewManager.Host {
        override val overlayLayer: FrameLayout get() = this@MyKeyboardService.overlayLayer
        override fun keyColors(anchor: View) = pressedKeyColors(anchor)
    }

    /** The side buttons' view of this service. */
    private inner class EdgeOverlayHost : EdgeOverlayManager.Host {
        override val overlayLayer: FrameLayout get() = this@MyKeyboardService.overlayLayer
        override val keyboardContainer: LinearLayout get() = this@MyKeyboardService.keyboardContainer
        override val themedContext: Context get() = themedCtx
        override fun landscapeKeySizePx() = landscapeBuilder.sideButtonSizePx()
        override fun availableKeyboardWidthPx() = this@MyKeyboardService.availableKeyboardWidthPx()
        override fun computeRowSizing(count: Int, availW: Int) = this@MyKeyboardService.computeRowSizing(count, availW)
        override fun onToggleShift() = toggleShift()
        override fun onBackspaceOnce() = backspaceOnce()
        override fun onSendEnter() = sendEnter()
        override fun onCommitSpace() {
            deleteRestoreManager.clearRestoreBuffer()
            commitSpace()
        }
        override fun onCommitChar(char: String) = commitExactText(char)
        override fun onShowEmojiPicker() = showEmojiPicker()
        override fun onSideButtonDown() = hapticManager.onKeyDown()
        override fun onScheduleBackspaceHold() = deleteRestoreManager.scheduleBackspaceHold()
        override fun onCancelPendingBackspaceHold() = deleteRestoreManager.cancelPendingBackspaceHold()
        override fun isBackspaceHoldRunning() = deleteRestoreManager.isBackspaceHoldRunning()
        override fun onStopBackspaceHold() = deleteRestoreManager.stopBackspaceHold()
        override fun isShifted() = capitals()
    }

    /** The emoji panel's view of this service. */
    private inner class EmojiPanelHost : EmojiPickerManager.Host {
        override val overlayLayer: FrameLayout get() = this@MyKeyboardService.overlayLayer
        override fun colors() = emojiPickerColors()
        override fun onEmojiSelected(emoji: String) = commitExactText(emoji)
        override fun onBackspace() = backspaceOnce()
        override fun onBackspaceDown() = deleteRestoreManager.scheduleBackspaceHold()
        override fun onBackspaceRelease(): Boolean {
            deleteRestoreManager.cancelPendingBackspaceHold()
            val held = deleteRestoreManager.isBackspaceHoldRunning()
            if (held) deleteRestoreManager.stopBackspaceHold()
            return held
        }
        // No double space → period in the emoji panel
        override fun onSpace() = commitExactText(" ")
        override fun onClose() = closeEmojiPicker()
        override fun onButtonDown() = hapticManager.onKeyDown()
        // Incognito fields (the app asks for no learning) don't add to the recent emojis
        override fun remembersRecent() = !InputTypes.isIncognito(currentInputEditorInfo)
    }

    /* ───────── KEY VIEW ───────── */
    private val keyTouchHost by lazy { KeyTouchHost() }

    /** The key touch handler's view of this service. */
    private inner class KeyTouchHost : KeyTouchListener.Host {
        override val serviceScope get() = this@MyKeyboardService.serviceScope
        override val inputController get() = this@MyKeyboardService.inputController
        override val hapticManager get() = this@MyKeyboardService.hapticManager
        override val keyPreviewManager get() = this@MyKeyboardService.keyPreviewManager
        override val longPressPopupManager get() = this@MyKeyboardService.longPressPopupManager
        override val bothSpacesHeld get() = leftSpaceHeld && rightSpaceHeld
        override fun lettersInCapitals() = page == Page.ALPHABET && capitals()
        override fun hideLongPressPopup() = this@MyKeyboardService.hideLongPressPopup()
        override fun hideEmojiPopup() = this@MyKeyboardService.hideEmojiPopup()
        override fun showLongPressPopup(anchor: View, chars: List<String>, capitals: Boolean) =
            longPressPopupManager.showLongPressPopup(anchor, chars, capitals)
        override fun moveLpSelection(dx: Int, dy: Int) = longPressPopupManager.moveLpSelection(dx, dy)
        override fun showEmojiPicker() = this@MyKeyboardService.showEmojiPicker()
        override fun handleDualSpaceDown(key: KeyConfig) = this@MyKeyboardService.handleDualSpaceDown(key)
        override fun handleDualSpaceUpOrCancel(key: KeyConfig) =
            this@MyKeyboardService.handleDualSpaceUpOrCancel(key)
        override fun stopSwipeGestures() = this@MyKeyboardService.stopSwipeGestures()
        override fun toggleShift() = this@MyKeyboardService.toggleShift()
        override fun switchSymbolPage(step: Int) = this@MyKeyboardService.switchSymbolPage(step)
        override fun cancelLanguageHold() = cancelDualSpaceHoldTimer()
        override fun commitText(text: String) = commitExactText(text)
    }

    /** The key input controller's view of this service. */
    private inner class InputHost : KeyInputController.Host {
        override val resources: Resources get() = this@MyKeyboardService.resources
        override fun scheduleBackspaceHold() = deleteRestoreManager.scheduleBackspaceHold()
        override fun cancelPendingBackspaceHold() = deleteRestoreManager.cancelPendingBackspaceHold()
        override fun stopBackspaceHold() = deleteRestoreManager.stopBackspaceHold()
        override fun isBackspaceHoldRunning() = deleteRestoreManager.isBackspaceHoldRunning()
        override fun backspaceOnce() = this@MyKeyboardService.backspaceOnce()
        override fun startSwipeDelete(absDx: Float) = deleteRestoreManager.startSwipeDelete(absDx)
        override fun updateSwipeDelete(absDx: Float) = deleteRestoreManager.updateSwipeDelete(absDx)
        override fun stopSwipeDelete() = deleteRestoreManager.stopSwipeDelete()
        override fun startSwipeRestore(absDx: Float) = deleteRestoreManager.startSwipeRestore(absDx)
        override fun updateSwipeRestore(absDx: Float) = deleteRestoreManager.updateSwipeRestore(absDx)
        override fun stopSwipeRestore() = deleteRestoreManager.stopSwipeRestore()
        override fun toggleShift() = this@MyKeyboardService.toggleShift()
        override fun sendEnter() = this@MyKeyboardService.sendEnter()
        override fun commitText(label: String) = this@MyKeyboardService.commitText(label)
        override fun commitExactText(text: String) = this@MyKeyboardService.commitExactText(text)
        override fun commitCapital(label: String) = this@MyKeyboardService.commitCapital(label)
    }

    /** The height handle's view of this service. */
    private inner class HeightHandleHost : KeyboardHeightHandle.Host {
        override fun applyKeyScale(scale: Float) {
            KeyboardPrefs.setKeyScale(this@MyKeyboardService, isLandscape(), scale)
            redrawKeyboard()
        }
        override fun drawnHeight() = drawnKeyScale to drawnHeightPx
        override fun rowsHeightPx() = keyboardContainer.height
        override fun label(percent: Int): String = themedCtx.getString(
            if (isLandscape()) R.string.main_key_height_landscape else R.string.main_key_height, percent
        )
        // Like the side button icons: the key text color if it stands out on the background
        override fun color() =
            KeyboardPrefs.themeSideIconColor(this@MyKeyboardService, lastIsDark == true, keyColors().second)
        override fun onDragStart() {
            stopSwipeGestures()
            hideLongPressPopup()
            keyPreviewManager.hide()
        }
        override fun onStep() = hapticManager.onTick()
    }

    /** The landscape builder's view of this service. */
    private inner class LandscapeHost : LandscapeLayoutBuilder.Host {
        override val keyboardContainer get() = this@MyKeyboardService.keyboardContainer
        override val themedContext: Context get() = themedCtx
        override val currentShape get() = this@MyKeyboardService.currentShape
        override val currentRows get() = currentKeyboardConfig.rows
        override fun effectiveShape() = this@MyKeyboardService.effectiveShape()
        override fun keyHeightStretch() = this@MyKeyboardService.keyHeightStretch()
        override fun portraitRowSizing() = this@MyKeyboardService.portraitRowSizing()
        override fun portraitBaseShapeHeightPx() = this@MyKeyboardService.portraitBaseShapeHeightPx()
        override fun rowSpacingPx() = this@MyKeyboardService.rowSpacingPx()
        override fun createKey(key: KeyConfig) = this@MyKeyboardService.createKey(key)
        override fun keyColors(label: String?) = this@MyKeyboardService.keyColors(label)
        override fun applySpecialKeyColors(kv: KeyView, key: KeyConfig, spaceIndex: Int) =
            this@MyKeyboardService.applySpecialKeyColors(kv, key, spaceIndex)
        override fun hidePopups() {
            hideLongPressPopup()
            hideEmojiPopup()
        }
        override fun keyFeedback() = hapticManager.onKeyDown()
        override fun quietFill() = KeyboardPrefs.resolveQuietFill(this@MyKeyboardService, lastIsDark == true)
        override fun commitText(text: String) = commitExactText(text)
    }

    /** The portrait builder's view of this service. */
    private inner class PortraitHost : PortraitLayoutBuilder.Host {
        override val keyboardContainer get() = this@MyKeyboardService.keyboardContainer
        override val currentShape get() = this@MyKeyboardService.currentShape
        override val currentConfig get() = currentKeyboardConfig
        override val rowCount get() = KeyboardPrefs.getRowCount(this@MyKeyboardService)
        override fun availableWidthPx() = availableKeyboardWidthPx()
        override fun computeRowSizing(count: Int, availW: Int) = this@MyKeyboardService.computeRowSizing(count, availW)
        override fun rowSpacingPx() = this@MyKeyboardService.rowSpacingPx()
        override fun createKey(key: KeyConfig) = this@MyKeyboardService.createKey(key)
        override fun applySpecialKeyColors(kv: KeyView, key: KeyConfig, spaceIndex: Int) =
            this@MyKeyboardService.applySpecialKeyColors(kv, key, spaceIndex)
    }

    /** The classic layout builder's view of this service. */
    private inner class ClassicHost : ClassicLayoutBuilder.Host {
        override val keyboardContainer get() = this@MyKeyboardService.keyboardContainer
        override val currentShape get() = this@MyKeyboardService.currentShape
        override val currentRows get() = currentKeyboardConfig.rows
        override val landscape get() = isLandscape()
        override fun availableWidthPx() = availableKeyboardWidthPx()
        override fun keyHeightFactor() = this@MyKeyboardService.keyHeightFactor()
        override fun rowSpacingPx() = this@MyKeyboardService.rowSpacingPx()
        override fun sideSlots() = EdgeSlotsStorage.load(this@MyKeyboardService)
            .filter { it.type != EdgeActionType.NONE }
        override fun slotLayout(): KeyboardConfig? = when (page) {
            Page.ALPHABET -> ClassicLayouts.visibleAlphabet(
                LayoutStorage.defaultAlphabet(KeyboardPrefs.getLayoutId(this@MyKeyboardService)),
                numberRow = !KeyboardPrefs.hidesNumberRow(this@MyKeyboardService)
            )
            Page.SYMBOLS -> symbolPages.getOrNull(symbolPage)?.slots
        }
        override fun alphabetRowCount() = KeyboardPrefs.getVisibleRowCount(this@MyKeyboardService)
        override fun createKey(key: KeyConfig) = this@MyKeyboardService.createKey(key)
        override fun applySpecialKeyColors(kv: KeyView, key: KeyConfig, spaceIndex: Int) =
            this@MyKeyboardService.applySpecialKeyColors(kv, key, spaceIndex)
        override fun styleAsSideButton(kv: KeyView) {
            // A key of the row: with the theme colors on the quiet fill (the side buttons have none)
            val (fill, icon) = if (KeyboardPrefs.getSideButtonsUseThemeBg(this@MyKeyboardService)) {
                KeyboardPrefs.resolveQuietFill(this@MyKeyboardService, lastIsDark == true) to
                    edgeOverlayManager.themeSideIconColor()
            } else {
                edgeOverlayManager.sideButtonColors()
            }
            kv.customBgColor = fill
            kv.setTextColor(icon)
            // Without a fill a thin outline in the icon color shows the key
            if ((fill ushr 24) == 0) {
                kv.customStrokeColor = icon
                kv.customStrokeWidthPx = 1f
            }
        }
        override fun createSideButton(slot: EdgeSlot) =
            edgeOverlayManager.createRowSideButton(slot, isLandscape())
    }

    /** What every key of one drawing shares: worked out once per redraw, not once per key. */
    private class KeyLook(
        val shape: KeyShape,
        val forceSquare: Boolean,
        val heightStretch: Float,
        val visibleRows: Int
    )

    /** The current drawing's [KeyLook]; [redrawKeyboard] forgets it, so each drawing works it out anew. */
    private var keyLook: KeyLook? = null

    private fun keyLook(): KeyLook = keyLook ?: KeyLook(
        shape = effectiveShape(),
        forceSquare = keysForcedSquare(),
        heightStretch = keyHeightStretch(),
        visibleRows = KeyboardPrefs.getVisibleRowCount(this)
    ).also { keyLook = it }

    private fun createKey(keyConfig: KeyConfig): KeyView = KeyView(themedCtx).apply {
        val look = keyLook()
        val activeShape = look.shape
        val label = keyConfig.label
        setTextIsSelectable(false)
        highlightColor = Color.TRANSPARENT
        isFocusable = false
        isFocusableInTouchMode = false
        isSelected = false

        if (label.isEmpty()) {
            val isEdgeGhost = keyConfig.longPressBindings.contains(KeyMarkers.EDGE_GHOST)
            val isUserEmpty = keyConfig.longPressBindings.contains(KeyMarkers.USER_EMPTY)

            text = ""
            isAllCaps = false
            shape = activeShape
            gravity = Gravity.CENTER
            isClickable = false
            isFocusable = false

            // An empty place the user chose shows a faint key; a ghost (Shift / ⌫ on a side button) nothing
            if (isUserEmpty && !isEdgeGhost) {
                hideCompletely = false
                alpha = 0.65f
                customBgColor = keyColors().first
            } else {
                hideCompletely = true
                alpha = 0f
            }

            return@apply
        }

        hideCompletely = false

        val isLetter = label.length == 1 && label[0].isLetter()
        val display = if (isLetter) letterLabel(label) else mapForSelectedScript(label)
        if (isLetter || label == "⇧") caseKeys += this to label

        if (label in NumericPages.PAGE_SWITCH) {
            // The page switch shows where it is: 2/3 …
            text = NumericPages.pageLabel(symbolPage, symbolPages.size.coerceAtLeast(1))
            contentDescription = getString(R.string.a11y_more_symbols)
        } else {
            text = display
        }

        useSplitLabels = false
        mainLabel = ""
        swipeUpLabel = null

        val rowCount = look.visibleRows

        when (label) {
            "." -> {
                useSplitLabels = true
                mainLabel = "."
                swipeUpLabel = ","
            }

            "?" -> {
                useSplitLabels = true
                mainLabel = "?"
                swipeUpLabel = "!"
            }

            "123" -> {
                // Emoji on a swipe up, unless the layout has its own 😊 key (3 rows)
                if (isAlphabetLayoutActive() && rowCount >= 4 && !hasEmojiKey()) {
                    useSplitLabels = true
                    mainLabel = "123"
                    swipeUpLabel = "😊"
                }
            }

            "abc", "ABC" -> {
                // Classic symbols pages: emoji on a swipe up too (their bottom row is the alphabet's)
                if (!isAlphabetLayoutActive() && currentShape.isClassic && !hasEmojiKey()) {
                    useSplitLabels = true
                    mainLabel = label
                    swipeUpLabel = "😊"
                }
            }
        }

        // Page switches (123, abc, 1/2 …) are tinted like the keys with a swipe up
        tinted = label in KeyMarkers.PAGE_KEYS && !useSplitLabels
        // A space key as small as a letter shows a quiet ␣ (classic shapes have a wide space key)
        spaceMark = label == " " && !currentShape.isClassic

        isAllCaps = false
        shape = activeShape

        forceSquare = look.forceSquare
        // Key height slider: the key draws its shape taller/shorter and grows by that much
        heightStretch = look.heightStretch

        isSpecial = (label == "↵")
        gravity = Gravity.CENTER
        includeFontPadding = false
        setPadding(0, 0, 0, 0)
        // Label sizes and the Shift / ⌫ / Enter icons are KeyView's own (drawDefaultLabel)

        // Final key colors (incl. Shift's active look) are set by applySpecialKeyColors()
        setTextColor(keyColors(label).second)

        isLongClickable = true
        setOnTouchListener(KeyTouchListener(this@MyKeyboardService, this, keyConfig, keyTouchHost))
    }

    private fun hasEmojiKey(): Boolean = currentKeyboardConfig.rows.any { row -> row.keys.any { it.label == "😊" } }

    /** Regular key colors as drawn (shared rule in [KeyboardPrefs.resolveKeyColors]). */
    private fun keyColors(label: String? = null): Pair<Int, Int> =
        KeyboardPrefs.resolveKeyColors(this, lastIsDark == true, label)

    /**
     * Final colors of every key: space, Enter and Shift have their own colors, every other key
     * (letters, symbols, ⌫, 😊, 123/ABC) uses the regular key colors. All colors come from the
     * same resolvers the main app, saved layouts and popups use.
     */
    private fun applySpecialKeyColors(kv: KeyView, key: KeyConfig, spaceIndex: Int): Int {
        when (key.label) {
            " " -> {
                val (left, right) = KeyboardPrefs.resolveSpaceColors(this, lastIsDark == true)
                kv.customBgColor = when {
                    key.isSpaceLeftMarked() -> left
                    key.isSpaceRightMarked() -> right
                    spaceIndex == 0 -> left
                    else -> right
                }
                return spaceIndex + 1
            }

            "↵" -> {
                kv.customBgColor = KeyboardPrefs.getEnterBg(this)
                kv.setTextColor(KeyboardPrefs.getEnterIcon(this))
            }

            "⇧" -> {
                // Same colors as every key; an active Shift shows a filled arrow
                kv.text = shiftMarker()
                val (fill, text) = keyColors(key.label)
                kv.customBgColor = fill
                kv.setTextColor(text)
            }

            else -> {
                val (fill, text) = keyColors(key.label)
                kv.customBgColor = fill
                kv.setTextColor(text)
            }
        }
        return spaceIndex
    }

    /* ───────── RGB ANIMATION (RgbBackgroundAnimator) ───────── */

    /** One RGB frame: every surface (and an open long-press popup) gets a fresh drawable. */
    private fun applyRgbFrame() {
        rootView.background = rgbAnimator.newDrawable()
        overlayLayer.background = rgbAnimator.newDrawable()
        keyboardContainer.background = rgbAnimator.newDrawable()
        window?.window?.setBackgroundDrawable(rgbAnimator.newDrawable())
        if (longPressPopupManager.isPopupShowing) {
            longPressPopupManager.updateRgbBackground(rgbAnimator.newDrawable())
        }
    }

    private fun stopRgbAnimation() = rgbAnimator.stop()

    private fun restoreNormalBackground() {
        stopRgbAnimation()
        applyBackground(KeyboardPrefs.resolveKeyboardBackground(this, lastIsDark == true))
    }

    /** The keyboard background [bg] on every surface (and the window behind them). */
    private fun applyBackground(bg: Int) {
        rootView.setBackgroundColor(bg)
        overlayLayer.setBackgroundColor(bg)
        keyboardContainer.setBackgroundColor(bg)
        window?.window?.setBackgroundDrawable(bg.toDrawable())
    }

    private fun startRgbAnimation() {
        if (!rgbAnimator.start()) restoreNormalBackground()
    }
}