# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Build Commands

```bash
# Build debug APK
./gradlew assembleDebug

# Build release APK
./gradlew assembleRelease

# Install on connected device
./gradlew installDebug

# Run tests
./gradlew test

# Run a single test class (JVM unit tests live in app/src/test)
./gradlew testDebugUnitTest --tests "com.example.antarakeyboard.data.ScriptMapperTest"

# Clean build
./gradlew clean
```

## Project Overview

AntaraKeyboard is a privacy-focused Android custom keyboard (InputMethodService) with extensive customization options. It supports multiple key shapes (hex, triangle, circle, cube), gesture input (swipe delete/restore, swipe for capitals), and configurable layouts.

## Features & Options (functional spec)

This section is the authoritative description of intended behavior. When changing code, preserve these rules.

### Global keyboard options

| Option                                     | Values                                                                       | Where it is chosen                                                                                                                                                                                                      |
|--------------------------------------------|------------------------------------------------------------------------------|-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Row count                                  | 3, 4 or 5 rows (fixed for the classic shapes, the dropdown is then disabled) | Main app – **Keyboard rows** dropdown (next to Key shape)                                                                                                                                                               |
| Key shape                                  | Hexagon, Triangle, Circle, Cube, Classic-1 (default on a new install), Classic-2 | Main app – **Key shape** dropdown (with live preview)                                                                                                                                                                   |
| Key height (portrait / landscape)          | 60 %–150 % (5 % steps, default 100 %), each orientation its own              | Main app – **Key height** and **Key height (landscape)** sliders, or on the keyboard – drag the **height handle** at its top (saves the orientation in use)                                                             |
| Row spacing                                | −8 dp … +16 dp (1 dp steps, default 0)                                       | Main app – **Row spacing** slider                                                                                                                                                                                       |
| Language (and with it the keyboard script) | System default or any of the 35 languages                                    | Main app – **Language** dropdown, or on the keyboard – **hold BOTH space keys for 4 seconds** (classic shapes: the one space key) → the same language list; Android 13+ also system Settings → Apps → Antara → Language |
| Vibration feedback                         | On / Off                                                                     | Main app – **Vibration** switch                                                                                                                                                                                         |
| Word suggestions                           | On / Off (default Off)                                                       | Main app – **Word suggestions** switch                                                                                                                                                                                  |
| Double space for period                    | On / Off (default Off)                                                       | Main app – **Double space for period** switch                                                                                                                                                                           |

Everything that depends on layout (Set layout editors, long-press bindings, side buttons, numeric layout) automatically adapts to the currently selected row count and key shape.

**Language → script:** `AppLanguageSettings` is the one app-language setting (main app, keyboard picker, Android 13+ settings). The keyboard script follows it (`AppLanguages.scriptPresetFor`): Serbian (Cyrillic), Macedonian, Russian, Ukrainian, Bulgarian, Belarusian → their Cyrillic (Belarusian = Russian layout with і on i), Greek → Greek, Serbian Latin and all other languages → Latin. `ensureDefaultLongPress()` re-syncs the script when the language changed elsewhere (e.g. Android settings).

**How the script works:** the letter layout itself stays Latin. Choosing a Cyrillic or Greek script maps each Latin key to a letter of that script for both the label and the typed text (`data/ScriptMapper.kt`; q/w/x/y map to script-specific letters such as љ/њ/џ; Greek follows the standard Greek layout: u → θ, w → ς, q → `;`). The selected script is stored as `selected_long_press_preset` (`system`/`latin` = Latin keyboard).

**Default long-press letters** (`data/LongPressPresets.kt`, `defaultsFor(preset, language)`):
- **Latin keyboard** – the special letters of the app/device language on their base letter (`KeyboardPrefs.languageTag()`; e.g. hr/bs/sr c → č ć, d → đ, s → š, z → ž; de a → ä, s → ß; …, ~30 languages). English and unknown languages get common accents (no symbols). `system` is also Latin, even on a Serbian device.
- **Cyrillic keyboard** – only that script's special letters on the matching key (Serbian c → ч ћ, d → ђ џ, s → ш, z → ж, l → љ, n → њ; Macedonian, Russian, Ukrainian, Bulgarian, Belarusian likewise). Plain letters are never bound – the key already types them.
- **Per-language list:** the comment above `object LongPressPresets` lists every language's default long-press letters (count and letters per key, without user binds); update it when the defaults change.
- **Every language reaches its whole alphabet** through keys + default long press (`LongPressPresetsTest.scriptKeyboardsReachTheirWholeAlphabet`; every translated Latin language has its own list).
- **Greek keyboard** – the accented vowels on their vowel key (a → ά, e → έ, h → ή, i → ί ϊ ΐ, o → ό, y → ύ ϋ ΰ, v → ώ).
- **Each script gives only its own letters:** the popup hides single letters of the other scripts – Latin, Cyrillic, Greek (`LongPressPresets.visibleFor`); custom text, emoji and symbols show in all.
- **User binds survive:** switching script, a language change, or an app update with new defaults only swaps the default letters (`LongPressPresets.mergeDefaults`); everything the user added stays after them. `KeyboardPrefs.ensureDefaultLongPress()` (on every keyboard open) does the defaults-version migration (v5 removed the old per-letter Cyrillic twins and the big Latin lists, see `LegacyLongPressPresets`; v6 fuller lists + Belarusian script) and re-syncs when the language changes (`long_press_defaults_language`).
- **Global binds are the only truth:** `GlobalLongPressStorage` (`global_lp_prefs`) decides every key's binds; the `longPressBindings` stored inside saved layouts are only a snapshot and are overwritten on load; **one map for every page:** the letters, the numeric layout and all symbols pages share the binds per key label, so a key on several of them (`?`, `.`, the digits of a classic number row) has the same binds everywhere (`global_alphabet_binds` – the name is historical; the old separate `global_numeric_binds` of the numeric keys is merged into it on load, `GlobalLongPressStorage.mergeBinds`: both lists, nothing lost, also after importing an older backup); a key missing from the global binds gets the **factory** binds of the default layouts of its layout id (letters + numeric + symbols, the first key of that label with any, e.g. `" , : ;` on `.`; `LayoutStorage.bindsForLabel` for one label, used when a symbol is picked into an empty slot), a key stored with an empty list stays empty (user cleared it). Saving an editor merges its keys into the global binds (other row counts' keys stay). Never extract binds back from a stored layout. The main app also calls `ensureDefaultLongPress()` in `onResume`, so the editors show the current language's letters.

**Key shape note:** with 3 rows, `HEX` is drawn as `HEX_TALL` (`effectiveShape()`).

**Classic shapes** – **Classic-1** (`KeyShape.CLASSIC_NUMBERS`, Samsung-like, the **default shape of a new install**) and **Classic-2** (`KeyShape.CLASSIC`, iPhone-like); the enum names stay because they are stored (`key_shape`, saved layouts, backups); the dropdown lists Classic-1 first. `data/ClassicLayouts.kt`, pure, unit-tested: a phone-style keyboard (QWERTZ rows, `⇧ … ⌫`; bottom row of both `123 ? space . ↵` – `?` with `!` on swipe up, emoji on 123's swipe up), keys drawn as the cube's rounded square (`KeyShape.drawShape`) in full-width centered rows. **The space is four keys** (`ClassicLayouts.SPACE_PIECES`, each `" "`, shown as ␣ in the editors like every space key): pieces next to each other are drawn as one space key (`ClassicLayouts.mergedKeys`, keyboard and saved-layout preview), so a piece moved among the letters is a one-letter space of its own and the others stay one wide space. **A width belongs to the place, not the key:** every key is as wide as the default layout's key in its place (`ClassicLayouts.slotLabels`, used by the keyboard, the editors and the saved-layout preview), so a space piece swapped into a letter row is one letter wide and the letter in the piece's place takes the piece's width – rows never get wider than the keyboard; a row whose key count differs from the default keeps its own labels. Widths per label (`ClassicLayouts.keyWidths`): letter = 1 unit, ⇧ ⌫ 1.5, the page switch 1.5 (Classic-2: 1, Shift is a side button beside it), side button 1; the widest row – at least 10 units – sets the key size and the space pieces share what is left of every row (`layoutWidths`). Built by `service/ClassicLayoutBuilder` in both orientations (no landscape split / island), from screen edge to screen edge (the keyboard's 8 dp side padding is dropped, `applySidePadding`); key height 50 dp portrait / 40 dp landscape × the Key height of that orientation, Row spacing adds between rows. **Every symbols page has the alphabet's shape:** as many keys per row as the alphabet's row in the same place (Classic-2: Shift and ⌫ are side buttons, so its page switch row holds 7 keys like y … m; `ClassicLayoutsTest.symbolsPagesHaveTheAlphabetsShape`); what does not fit is on the next page. **Every page is as tall as the alphabet** (`ClassicLayouts.pageKeyHeight`): a page with fewer rows (Classic-2 with the number row on) gets taller keys. Everything else stays: layouts, all symbols pages and side buttons are stored under their own **layout id** (`KeyboardPrefs.getLayoutId`: 3 / 4 / 5 or `LAYOUT_CLASSIC` / `LAYOUT_CLASSIC_NUMBERS`, keys `*_classic` / `*_classic_numbers`), so switching shapes never touches the 3/4/5-row layouts; `getRowCount` stays the other shapes' row count, `getVisibleRowCount` is what the alphabet shows. **Number row:** both alphabets have 5 rows, the first is the number row (`ClassicLayouts.ALPHABET_ROWS`); the main-screen **Number row** switch (shown for both classic shapes, under the shape preview) shows or hides it, separately per shape (`KeyboardPrefs.isNumberRowEnabled(shape)`: `classic_number_row` for Classic-1, on by default; `classic2_number_row` for Classic-2, off by default; `hidesNumberRow`, `ClassicLayouts.visibleAlphabet`); the editors always show the row. **The numeric page always has the digits on top** and nothing is folded into long press; a page with more rows than the shown alphabet (Classic-1 with the number row off: 5 rows under 4) is shown as several pages of the alphabet's height (`NumericPages.visibleRows`, unit-tested): a further symbols page first leaves out a top row of digits (its number row, like the alphabet), otherwise the page keeps its top row and its last two rows on every part and its middle rows are shared out – the rows nearest the page switch on the first part, the rows right under the top row on the next (Classic-1 off: `1/3` digits + `! @ # …`, `2/3` digits + `+ × ÷ …`, `3/3` the second page without its digits); the editors show the pages as stored. Stored layouts are brought up to date whenever they load (`ClassicLayouts.normalizeAlphabet`: a 4-row Classic-2 alphabet gets the number row; `?` takes the place of the old 😊 key; one space key gets its other three pieces – `withSpacePieces`, in the old space place of a 5-key bottom row, so a space moved among the letters stays one piece; numeric and symbols pages get the pieces too, `NumericPages.upgradeNumeric` / `upgradeSymbols`). **Classic-2** has 6 side buttons (left + right on each letter row, default Shift / ⌫ beside row 3; below a shown number row they move down with their rows, `ClassicLayouts.sideSlotRow(index, rowOffset)`) at the ends of their row, looking and acting like every other side button (`EdgeOverlayManager.createRowSideButton`: icon, fill only with custom side colors; the row makes room); **Classic-1** has none (Set layout hides Side buttons; Horizontal is hidden for both). A ⇧ / ⌫ key inside a classic row is drawn in the side button colors with a 1 px outline in the icon color (`EdgeOverlayManager.sideButtonColors`, `KeyView.customStrokeColor`); so is Classic-1's page switch, which sits in Shift's place. The language picker opens by holding any space key 4 s.
**Default shape:** a new install gets Classic-1 (`KeyboardPrefs.getShape`; an install that has run before – it has `long_press_defaults_version` – keeps the hexagons it always had); `ensureDefaultLongPress()` stores the shape in use (`pinShape`) before it writes the defaults version.

**Key height:** the sliders change **only the height of the drawn keys** – never key widths or any spacing between keys or rows. **Portrait and landscape have their own value** (`KeyboardPrefs.getKeyScale(context, landscape)`: `key_scale` / `key_scale_landscape` in `keyboard_prefs`; landscape uses the portrait value until it has its own – both shared `key_scale` before – and keeps it when portrait is first changed). **Height handle** (`service/KeyboardHeightHandle`): a small rounded outline with two dots centered in a 16 dp strip at the top of the keyboard (in the top padding, above the suggestion strip, every shape and orientation, under the emoji panel); dragging it up or down sets the key height of the orientation in use in the sliders' 5 % steps, saved and redrawn while the finger moves, so the keyboard's top edge follows the finger (`KeyScale.handleScale` / `pxPerScale`, unit-tested: the height grows linearly with the key height, measured from the redraws, with a little hysteresis); meanwhile it shows the slider label ("Key height: 115%"), with a haptic tick per step. Only touches near the grip are taken. The main screen's sliders follow it live (`KeyboardPrefs.KEY_SCALE_KEYS` listener between `onStart` and `onStop`). `KeyView.heightStretch` does the work: the view keeps its tuned box, builds the shape at 100 % and stretches it vertically (hexagons and triangles via a matrix; circle and cube simply fill the taller box), and grows by exactly the shape's growth, so the space around every shape stays the same. The only spacing value that changes is the honeycomb overlap of hexagon rows, which grows by the tip growth (`KeyScale.honeycombOverlap`) so rows stay interlocked with the same gap; triangle/cube/circle row margins are untouched. **Landscape keys are drawn exactly as tall as the portrait keys would be at the landscape key height** with the same mechanism: `landscapeKeyHeightStretch()` turns the landscape key's shape height into `portraitKeyShapeHeightPx()` (portrait sizing computed with the screen sides swapped, widest row – `portraitRowSizing()`, `KeyView.shapeHeight`). Landscape widths (`LandscapeLayoutBuilder.keySizePx()`) keep the portrait proportions: circles are as wide as the portrait key is tall (round, never an ellipse), 4/5-row cubes get a square front, triangles (all row counts) copy the portrait width, horizontal tip overlap (`triOverlapX`) and up/down alternation in a box only as tall as the triangle (`TRIANGLE_HEIGHT_RATIO`), rows 3 dp apart, so no space is lost above, between or below the rows; hexagons and 3-row cubes keep the tuned sizes. Side buttons keep the tuned size (`sideButtonSizePx()`). The keyboard height follows (measured from content). 3-row triangles are drawn 1.5× taller (`KeyScale.THREE_ROW_TRIANGLE_DEFAULT`) and 3-row cubes 1.2× taller (`THREE_ROW_CUBE_DEFAULT`) at 100 %, in both orientations (`portraitKeyHeightStretch()`).

**Row spacing:** adds `row_spacing_dp` (in `keyboard_prefs`) to the vertical gap between rows – the top margin of every row after the first in portrait (`buildRow`), and through `LandscapeLayoutBuilder.rowOverlapScaled()` in landscape. It changes nothing else (key sizes, honeycomb overlap and horizontal spacing stay).

### Main app buttons

In screen order (`res/layout/activity_main.xml`). The controls sit in titled groups, each on a rounded card (`@style/MainSectionTitle` + `@style/MainCard`, `drawable/main_card`, `main_section_*` strings): **Keyboard** (Enable, Choose), **Layout** (Set layout, Saved layouts), **Shape and size** (shape, rows, preview, Number row, the three sliders), **Customize** (Bind long press, Reset, Export / Import, Side button positions, Colors), **Language and theme** (and RGB settings), **Typing** (the switches); About under the last card. A new control goes into the group it belongs to:

1. **Help (?)** – round question-mark button at the end of the title row (`ui/HelpDialog`, built by `MainActivity.showHelp()`): an FAQ-style popup (90 % of the usable screen width, centered, near the top: 16 dp below the status bar, ending at least 72 dp above the navigation bar – 24 dp in landscape, which is short; around it a scrim lighter than the popup in dark mode, `help_scrim`, covering the whole screen including cutout and navigation bar, plus a blur on Android 12+, marks where a tap closes it; closed by its **X**, a tap outside or Back) listing every function with a short answer (`help_*` strings), grouped Keyboard / Set layout / Bind long press / Colors / App, plus **Gestures on the keyboard** (answer only). **A tap** opens / closes the answer (accordion, chevron turns); under the answer an **Open** button is the speed link: it closes the popup and goes there – popups open directly, popups with a section dropdown open on that section (`show(initialSection)`, `SECTION_*` constants in `LayoutEditorDialog`, `LongPressEditorDialog`, `ColorsDialog`); controls on the main screen (dropdowns, sliders, switches) are smooth-scrolled into view and flash an accent outline twice (`ui/Highlight.kt` `flashHighlight()`), dropdowns also open. Saved layouts and RGB settings are listed only while their buttons are shown. **A new main-screen function gets an entry (title, answer, link) here too.** At the very bottom a **Show the tutorial** button starts the tutorial again (see [Tutorial](#tutorial)).
2. **Enable** – opens Android system settings so the user can enable the keyboard (IME). The other way round, Antara in Android's keyboard settings (and the keyboard picker's settings) opens this main screen (`res/xml/method.xml` → `settingsActivity`).
3. **Choose** – opens the system input-method picker popup to select the active keyboard.
4. **Set Layout** – opens the layout-editing popup (tabs below). Contents and bindings automatically follow the selected row count and shape.
   Right under it **Saved layouts** (whenever a saved layout or "Last custom colors" exists, **whatever the theme**) opens the Saved layouts popup (see [Themes](#themes)).
5. **Key shape** and **Keyboard rows** (3 / 4 / 5) dropdowns side by side in one row, the shape preview under them (a classic shape shows a small keyboard and disables the rows dropdown; the **Number row** switch under it is shown for both classic shapes and holds the setting of the one in use).
6. **Key height**, **Key height (landscape)** and **Row spacing** sliders.
7. **Bind LongPress** button and **Reset…** dropdown (same row) – long-press binding popup (tabs below); Reset colors / Reset layout / Reset all, see [Reset](#reset).
8. **Export settings** / **Import settings** (same row) – JSON backup file, see [Settings export / import](#settings-export--import).
9. **Side button positions** and **Colors** (same row) – popup with four sliders that shift the side buttons, see [Side buttons](#side-buttons-edge-slots); popup for coloring every part of the keyboard (sections below).
10. **Language** and **Theme** dropdowns side by side. Language: System default + every translation, each named in its own language (`data/AppLanguages.kt`).
    Theme: Light / Dark, Transparent, Custom (saved layouts), RGB Smooth / RGB Wild (see [Themes](#themes)). Below it **RGB settings** (only while an RGB theme is active; `updateThemeSettingsButton` also shows/hides Saved layouts).
11. **Vibration**, **Word suggestions** and **Double space for period** switches (on / off).
12. **About** – popup with app name, version, privacy statement and **open-source licenses** (tap an entry for the full license text).

**Dropdowns** use `@style/MainSpinner` (chevron arrow at the right edge, `drawable/spinner_background.xml` with `paddingMode="stack"`) and `layout/main_spinner_item.xml` (one line, auto-shrinks to fit half width); the open list is a rounded surface exactly as wide as the dropdown (`drawable/spinner_popup_background.xml`, whose start/end padding must equal MainSpinner's paddingStart/End) with `layout/main_spinner_dropdown_item.xml` entries. In a side-by-side row of buttons, give one `wrap_content` height and the other `match_parent` (both `match_parent` collapses the row).

**All popups share a uniform look** (same styling, section dropdown, spacing). **Every popup is framed like the tutorial card** (app background, 2 dp accent `special_fill` outline, 16 dp corners) over a dimmed screen (blurred on Android 12+): set once for all `Dialog`s and `AlertDialog`s by the activity theme (`android:dialogTheme` / `alertDialogTheme` → `AntaraPopup` / `AntaraAlertPopup` in `values/styles_popup.xml`, blur in `values-v31`, frame `drawable/popup_frame.xml`); popups with their own transparent window (Help, the character picker) draw the same frame on their card. Never give a dialog window a plain background. Popup height fits its content (wrap content), scrolling only when the screen is too short — no fixed heights. New dialogs must follow the same style.

**Popup width and controls** (`ui/Popups.kt`): every popup is `POPUP_WIDTH_FRACTION` (0.92) of the **usable** screen width – the window minus system bars and display cutout (`Activity.usableScreenWidthPx`, `Dialog.fitPopupWidth`). Never size a popup from `displayMetrics.widthPixels`: in landscape the three-button navigation bar sits at a side and a dialog window is laid out next to it, so a full-screen-width popup ends up under the bar. Dropdowns and buttons built in code use `Context.mainSpinner` / `mainSpinnerAdapter` (the `MainSpinner` look, `main_spinner_item` layouts) and `Context.mainButton` (`MainRoundedButton`); color buttons draw their color inside the main button's rounded border (`swatchBackground`), so dark colors stay visible on a dark popup. Plain `Button(...)` / `Spinner(...)` / `simple_spinner_item` are not used in the app's own screens.

**Popups survive a rotation:** a plain `Dialog` dies with its activity, so `MainActivity` tracks the open popup (`track(id, OpenPopup)` – every dialog's `show()` returns its `Dialog` / `OpenPopup` with the section it shows), saves its id and section in `onSaveInstanceState`, closes it quietly in `onDestroy` (no "saved" toast; the pending autosave section is kept) and reopens it on the same section once the recreated screen is laid out (`reopenPopup`). Nested popups (character picker, color picker, saved-layout preview) are not brought back. New dialogs opened from the main screen must be tracked the same way.

**Edge to edge:** the main screen, the tutorial, the spotlight card and the Help card pad themselves by the system bars **and the display cutout on every side** (`WindowInsetsCompat.Type.systemBars() or displayCutout()`), so nothing sits under the navigation bar in landscape. The bars' icons follow the app's own Light / Dark setting, not the system's (`Activity.matchSystemBarIcons()`, main screen and tutorial), so they never disappear on the light theme.

### Tutorial
Starts on the first launch (`data/TutorialPrefs`, `tutorial_prefs` → `tutorial_done`; device state, deliberately **not** in `SettingsBackup.FILES`) and again from Help → **Show the tutorial**. **Skip tutorial** is on every screen of it.
1. **Setup guide** on the main screen (`ui/tutorial/SetupGuide`, `SpotlightOverlay`) – **always on, not only in the tutorial**: whenever the main screen is visible and the keyboard is not enabled the **Enable** button is spotlighted (dimmed screen with a hole, pulsing ring, card with the instruction), while it is not the active keyboard the **Choose** button; once both are done the spotlight disappears. Only the hole lets taps through. `KeyboardStatusWatcher` runs from `onStart` to `onStop` (checks at once on every start, then observes `Settings.Secure.ENABLED_INPUT_METHODS` / `DEFAULT_INPUT_METHOD` – no polling, no battery cost – plus a re-check when the window gets the focus back from the picker), so the guide moves on by itself. Skip hides the spotlight while the user stays on the screen (kept over a rotation, shown again when the status changes or the app is left and reopened) and ends the tutorial. While the tutorial is pending (first launch or Help → Show the tutorial) a ready keyboard opens the practice.
2. **Practice** (`ui/tutorial/TutorialActivity`, opened once the keyboard is enabled and active; opening it marks the tutorial done): one step per gesture – capitals (swipe up), Shift (it is really caps lock; any 5 capitals count, typed with Shift or swipe up), `,` / `!` (swipe up on `.` / `?`; two of them in any mix, other characters in between are ignored), swipe delete / restore (type one letter or symbol, delete it, bring it back – 3 rounds, counted from the text changes by `RestoreCounter`, shown as 1 / 3), long press, emoji. The app only sees text, so each step is recognized from the practice field (`TutorialChecks`, pure, unit-tested) and moves on after "Well done!"; **Skip step** always works. While Antara is not the active keyboard the screen offers Enable / Choose. **Landscape** (`layout-land/activity_tutorial.xml`, its root `tutorialScroll` – a different id from the portrait `tutorialRoot`, since a view state must never be restored into a view of another class): the texts, the field and the buttons in a column on the left, the demo beside the field on the right; the whole page scrolls because the keyboard can take more than half of the height; when the keyboard opens the page scrolls so the field is above it, plus as much as fits of the demo (its top first) and of the Skip step / Next row – a landscape keyboard can leave little more than the field's height (`scrollInputIntoView`, computed by hand because `requestRectangleOnScreen` ignores the ScrollView's bottom padding that makes room for the keyboard).
3. **Feature demos** (same activity, **one page**, information only): deleting a whole word with a swipe (`tutorial_sample_text` = Antara in the language's script), Set layout swap, emoji on long press, themes / background, each with its demo, then the note that Help (?) shows the tutorial again and **Done**.

Every demo is an animated `ui/tutorial/TutorialDemoView` drawn in code (no GIFs): keys in the keyboard's colors, shape and script (`ScriptMapper`), a finger that taps / swipes / holds and a text field with the result; the long-press step lists **every** default long-press key of the language (`LongPressPresets.defaultsFor`, e.g. c → č ć   d → đ   s → š   z → ž; any long-press letter completes it), its demo shows the first one. **Each practice demo shows exactly what the step asks for** (the counts come from `TutorialChecks`): capitals – one swipe up per needed capital on keys next to each other ("A", then "AS"); Shift – a tap on ⇧, the needed capitals typed one after the other, ⇧ again; punctuation – `.` then `?`; restore – one round per cycle (tap a key, swipe left over the keys while the letter slides out of the field, swipe right while it slides back) with one dot per needed round at the end of the field, filled as the rounds pass. Swipe trails carry an arrowhead showing the direction. The keys scale with the view's height (`keyR`), so the same demo fits the 164 dp portrait box, the feature page and the landscape column.

### Set layout popup

All tabs autosave; there is no Save button. A single "<Section> saved" toast is shown when the user switches to another tab, closes the popup, or leaves the app — only if something changed in that tab (never per individual edit).

There is no Swap button and no saved-layouts dropdown in this popup (saved layouts have their own button on the main screen).

**Swap** (letters, numbers, horizontal): tap a key to select it, tap another key to swap the two at once (tap the selected key again to deselect); **drag and drop** one key onto another also swaps them.

#### Letters and numbers (opened by default)
- One page with the letter layout, the numeric layout and the symbols pages under it ("Alphabet layout" / "Numeric layout" / "Symbols pages" titles, scrolls only when the screen is too short). The symbols pages are shown one at a time: `ui/SymbolPagesBar` browses them (`‹ 2/3 ›`, the numeric layout counts as page 1) and has **Add page** / **Delete page** (asks first; the last page stays).
- **Preset** dropdown above the letters: *Custom layout*, QWERTZ, QWERTY, AZERTY, Dvorak, Colemak, Neo2, Workman (`data/LayoutPresets.kt`, unit-tested). A preset relabels the **default** layout of the current row count: every QWERTZ letter's key gets the preset's letter from the same physical key, so our shape (honeycomb, 4/5 rows) stays; letters a preset has where QWERTZ has punctuation (Dvorak s, Colemak o …) fill the leftover keys in reading order. On 3 rows QWERTY/QWERTZ/AZERTY/Colemak/Workman are exact. Neo2's ä ö ü ß go on long press of a o u s (`LayoutStorage.alphabetWithPreset`). The dropdown shows the preset the layout matches (`LayoutPresets.detect`); any manual swap turns it to *Custom layout*, and picking *Custom layout* brings back the last hand-made arrangement of this popup session.
- Letters: arranges the letter keys across rows.
- Numbers: the rules of the Numeric section below; the symbols pages follow the same rules.
- Autosave.

#### Emoji (last section)
- Configures the emoji picker's **category slider position**: top / bottom / left / right.
- Three **fixed buttons**: **X** (close), **Backspace**, **Space**. The user chooses their **order** and whether they appear on the **left or right** side of the screen.
- Autosave.

#### Side buttons
- Number of side (edge) buttons depends on row count:
  - 5 rows → 6 side buttons
  - 4 rows → 4 side buttons
  - 3 rows → 3 side buttons
- **Drag and drop** reorders side buttons.
- **Tap** a side button → popup with the actions and special characters to assign; picking one closes it.
- Autosave.

#### Numeric (part of the Letters and numbers page)
- Shows the numeric layout matching the selected row count (and symbols chosen in the main app); here the numeric layout is fully configured.
- **Protected keys** – must ALWAYS be present; only their position may change, never removed:
  `ABC (back to letters)`, `0`, `1`, `2`, `3`, `4`, `5`, `6`, `7`, `8`, `9`, `Enter`, the page switch (`1/2`) – `NumericPages.PROTECTED_NUMERIC`.
- **Symbols pages** – on **every shape and row count** the numeric layout (page 1) has a page switch (`KeyMarkers.PAGE_1`), and so has every further symbols page (`PAGE_2`); it opens the next page (the last one goes back to the numeric layout) and is drawn as where it is – `1/2`, `2/3` … (`NumericPages.pageLabel`, keyboard and editors). `abc` returns to the letters from every page. At most **20 pages** (`NumericPages.MAX_PAGES`, the numeric layout included). The further pages are stored as one JSON list `symbol_pages_<id>` (`LayoutStorage.loadSymbolPages` / `saveSymbolPageWithBinds` / `addSymbolPage` / `removeSymbolPage`, at least one page), defaults in `ui/DefaultLayout.kt` (`default…SymbolsLayout`: the same keys per row as page 1, `2/2`, spaces, `abc` and `↵` in page 1's places, only symbols page 1 doesn't have) and `ClassicLayouts.defaultSymbols` (Classic-1 keeps the digit row on top). **Add page** shapes the new page like the last one: page switch, `abc`, Enter, spaces, Shift, ⌫, 😊, `.` and a top row of digits stay, every other place gets the next symbol no page has yet from `SpecialChars.SYMBOL_POOL`, then empty slots (`NumericPages.newPage`). All pages and the letters share the global long-press binds per key label (factory binds = the default letters, numeric and second page, `LayoutStorage.factoryLayout`). Protected on the further pages: `abc`, `Enter`, the page switch (`NumericPages.PROTECTED_SYMBOLS`). Default places: hexagon/triangle/circle/cube 4 and 3 rows – `1/2` in place of `~` (now on page 2), 5 rows – bottom left (`&` moved to the top left); classic – Shift's place in the row with ⌫ (Classic-1 `1/2 - ' " : ; , $ ⌫`, Classic-2 `1/2 . ? ' " + % ⌫`). Stored numeric layouts are brought up to date when they load (`NumericPages.upgradeNumeric`, unit-tested): an untouched old default becomes the new one (`LEGACY_NUMERIC`), otherwise a layout without the page switch gets it (`withPageSwitch`) in the place of the old Shift key, of `~`, of an empty slot or of the first free symbol of the last row.
- All other symbols can be removed or replaced with any symbol from the special characters list.
- **Drag and drop** only changes positions.
- **Tap** removes the symbol (if it is not protected) and immediately opens the symbol picker; the picker includes an **"empty"** option to leave the slot blank.
- Autosave.

#### Horizontal
- Edits the symbols shown in **landscape mode** as a floating "island" between the two key halves.
- **No key is protected** – every slot can be changed and the user may turn all of them off.
- **Drag and drop** moves symbols.
- **Tap** removes the current binding and opens the symbol picker popup, which also offers leaving the slot **empty**.
- Autosave.

### Bind long press popup

Lets the user bind any special letter or emoji to a key's long press.

- Section is chosen from a **dropdown** (same style as Set layout):
  - **Alphabet** – long-press bindings for letter keys.
  - **Numeric** – same rules as Alphabet; the symbols pages are shown under the numeric layout, one at a time with the pages bar (every page and the letters share the binds per key label, so a change on one is taken over by the others, `LongPressEditorBinder.syncBinds`).
  - **My binds** – list of every key (alphabet, numeric, every symbols page – a key on several pages has the same binds and is listed once, on its first) that has at least one binding, with its bound characters; tapping one opens the character picker to edit it.
  - **Custom text** – choose Letters, Numbers or Symbols (and with the pages bar which page), tap a key on the same keyboard preview, type any text (no length limit, e.g. an e-mail address or a whole message) and **Add** it to that key's long press. Below the field, everything bound to the key is listed with ✕ to remove. Uses the same binders as Alphabet / Numeric (`LongPressEditorBinder.renderKeyChooser` / `addBinding` / `removeBinding`), so all sections stay in sync.
- Keyboard preview is rendered exactly like the Set layout editor (shared `ui/EditorKeyboardRenderer.kt`); a small badge shows how many characters are bound to each key.
- Tapping a key opens an **emoji-picker-style character picker**: category tabs (special-character groups, all Latin / Cyrillic / Greek letters from `LongPressPresets`, extra symbols from the default layouts, emoji categories), a grid where tapping toggles a binding, and a strip of currently bound characters (tap to remove). Both special characters and **emoji** can be bound.
- **Protected keys – nothing can be bound** on: either **Space**, **123** / **abc** / the symbols page switch (`KeyMarkers.PAGE_KEYS`), **Enter**.
- **At most 46 bindings per key** (exactly seven honeycomb rows: 7+6+7+6+7+6+7) (`MAX_LONG_PRESS_BINDINGS` in `model/KeyboardConfig.kt`): the character picker and Custom text refuse more with a toast (`lp_max_bindings`); keys bound before the limit show only the first 46 in the keyboard popup (nothing stored is removed).
- **Custom text is inserted exactly as typed**: Shift only changes single-character bindings (`shiftedBinding()` in `model/KeyboardConfig.kt`). In the keyboard's long-press popup long text is shrunk/ellipsized in its cell (`KeyView` label fitting) and shown in the preview line above the grid (at most 3 lines, ellipsized). Previews in the editor (bound list, My binds) are shortened the same way; the bound text itself is never cut.
- Autosave (no Save button); one "<Section> saved" toast on section switch, closing the popup, or leaving the app.

### Reset
Dropdown with three options; each first saves the current state as a "Backup <time>" in Saved layouts.
- **Theme default colors are never backed up:** when the keyboard shows plain theme colors (`KeyboardPrefs.colorsAreThemeDefaults`: keys, space, side buttons use the theme, background by theme, default Enter), the backup is **layout only** (`SavedLayout.hasColors = false`), Reset colors makes no backup at all and does not overwrite "Last custom colors".
- **Reset colors** – default colors of the currently selected Light/Dark theme (the app's own setting, not the OS theme); turns RGB themes off; every key's own colors are cleared, on all pages and layouts (`KeyboardPrefs.clearAllKeyIndividualColors`). Custom pre-reset colors are also kept as "Last custom colors".
- **Reset layout** – default letter positions, numeric and horizontal layouts, the symbols pages back to the one default page, default side buttons, and the **key height (portrait and landscape) / row spacing / side button position sliders back to default**.
- **Reset all** – both of the above.
- **Preserved** (never reset): long-press bindings and the selected key shape.
- Reset layout only touches the **current row count**.
- Saved layouts keep at most **5** entries (`SavedLayoutStorage.MAX_SAVED_LAYOUTS`); the oldest is dropped, so repeated resets can push out user-saved layouts.

### Colors popup
Same structure as Bind long press (`res/layout/dialog_colors.xml`): a section dropdown and a page. Every change is saved immediately; one "<Section> saved" toast on section switch, closing the popup, or leaving the app.

| Section            | Options                                                                                                                                                                                                                                               |
|--------------------|-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| **Space**          | "Use theme colors" (theme space fill), or each space key colored separately / both the same color (`space_use_theme`, independent of the Keys setting)                                                                                                |
| **Enter**          | Background color + icon color                                                                                                                                                                                                                         |
| **Side buttons**   | "Use theme colors" (the quiet fill – `KeyboardPrefs.resolveQuietFill`, the keys' color sunk into the background – and the theme icon color, turned dark on a light keyboard background and light on a dark one – `KeyboardPrefs.themeSideIconColor`), or a custom icon color with a custom background or **No background** (transparent: the bare icon) |
| **Keys**           | "Use theme colors"; otherwise "All keys same color" (one background + text color) or per-key colors (tap a key → small popup; stored as `key_individual_<label>_bg/_text`, letters lowercased; "Use default for this key" clears it)                  |
| **Background**     | Default by theme / Dark / Light / Custom color (`KeyboardPrefs.BackgroundMode`, resolved by `resolveKeyboardBackground`). Dark and Light use the theme-default backgrounds. Transparent is chosen in the Theme dropdown, not here                     |
| **Theme defaults** | Edits the Light and Dark default palettes (key fill, key text, space fill, keyboard background) that "use theme" options fall back to. Factory values are in `KeyboardPrefs.FactoryDefaults`                                                          |

**Color resolution – one rule everywhere:** `KeyboardPrefs.resolveKeyColors()` (regular keys: theme defaults / "all same" / per-key with theme fallback) and `KeyboardPrefs.resolveSpaceColors()` are the only place these rules live. The keyboard (`applySpecialKeyColors`, also ⌫, 😊, empty slots and the landscape island), the emoji/script pickers, saved layouts, "Last custom colors" and the Colors pages all use them. Enter uses the Enter colors; Shift uses the regular key colors (active = filled arrow). **Saved layouts and "Last custom colors" store the colors as drawn** (resolved), so restoring looks the same. Colors pages start from the drawn colors when a "use theme" switch is turned off or Background → Custom is chosen, so nothing jumps to an old stored value. Never read `getKeysBg`/`getSpace1Bg`/… directly to draw something.

### Themes
- Main-app dropdown offers **Light** and **Dark** mode. This is the app's own setting (`theme_prefs` → `dark_mode`, default dark), independent of the OS theme. It switches both the main app and the keyboard (`Theme.AntaraKeyboard.Light/Dark`). The keyboard recreates its view when the mode changes. Light: white keys on a light gray keyboard (#E5E6EA), so the keys stand out; dark: gray keys on black (`KeyboardPrefs.FactoryDefaults`, the `*_light` / `*_dark` colors and the tutorial use the same values).
- **Transparent** makes the keyboard background see-through (`BackgroundMode.TRANSPARENT`); keys keep the current Light/Dark colors and popups use the theme background as their surface. Choosing any other theme, or a background in Colors → Background, brings the theme background back.
- **Custom** appears when there are saved layouts (or saved custom colors). Selecting it opens a **Saved layouts** popup listing every saved layout (plus "Last custom colors"); tapping one gives Preview / Restore / Rename / Delete. **Layout and colors restore separately:** Restore offers *Layout and colors* / *Layout only* / *Colors only* (each confirmed); an entry saved without colors (`includesColors` false) offers only its layout, and its preview draws it in the current colors without color editing or Apply Colors. Layout only never changes the theme. A saved layout also stores the key heights, row spacing, side button positions and the symbols pages (`SavedLayout.keyScale` / `keyScaleLandscape` – null in older entries, which restore `keyScale` for both – / `rowSpacingDp` / `sideOffset*Dp` / `symbolPagesJson`, a JSON list, nullable for layouts saved before they existed; `LayoutStorage.restoreSymbolPagesJson` also takes a single page) and restores them with the layout. A classic preview shows the number row as its switch is set now. Preview draws real keys with the saved shape, row count, key height, row spacing and colors, plus the saved side buttons on their rows shifted by the saved portrait side button positions (same row rules as the keyboard, `EdgeOverlayManager.edgeBindings` / `sideButtonKeyRows`; only 3- and 4-row hexagon layouts shift every second row), shows a "Transparent background" note at the top when the saved background is transparent, and lets the user edit the saved colors and then **Apply Colors** (colors only, also saved back into that entry) or **Restore Layout** (layout + colors). Restoring or applying colors makes Custom the active theme; closing the popup without applying anything reverts the dropdown to the previous theme. Picking **Custom** in the dropdown again while it is active, or the **Saved layouts** button below it (shown in every theme), opens the popup (the dropdown is a `ui/ReselectSpinner`, which reports re-picking the selected item).
- **RGB Smooth** and **RGB Wild** (animated rainbow background) are also themes in this dropdown. Selecting one activates it immediately (no separate enable toggle) and opens its settings popup (`ui/RgbSettingsDialog`: speed / saturation / brightness, autosaved, one "<theme> saved" toast on close; its live preview runs the keyboard's own `RgbBackgroundAnimator`). Selecting any other theme turns RGB off. While an RGB theme is active, picking it again or the **RGB settings** button below the dropdown reopens that popup.

### Keyboard gestures (on the keyboard)
- Swipe up on a letter → capital letter.
- **Capitals of long-press letters** (Č, Ć …): with Shift on the popup shows and types capitals (the alphabet's upper config; `toggleShift` follows the explicit page, `Page.ALPHABET` – the letters page has a `123` key too, so its keys can't tell); swipe up and then hold opens the popup in capitals (`KeyTouchListener.popupCapitals`), and sliding the finger above an open popup turns it to capitals until the finger is back on it (`LongPressPopupManager.setCapitals` / `isAbovePopup`). Custom text stays as written (`shiftedBinding`).
- The page switch (`1/2`, `2/3` …) → the next symbols page (the last back to the numeric layout), **swipe up on it → the page before**; handled by the key itself in `KeyTouchListener` (its label is never typed). The service keeps the shown page in `page` (alphabet / symbols) and `symbolPage`; 123 loads the pages as shown (`shownSymbolPages`). **Page keys (`123`, `abc`, the page switch) are tinted** like the top half of a split key (`KeyView.tinted`), except Classic-1's page switch (Shift look).
- Swipe up on `.` → `,` and on `?` → `!` (shown as a small second label on the key; thin marks `.` `,` `!` are drawn larger (`!` also bold), `123` smaller with a bigger 😊 – `KeyView.SPLIT_LABEL_SCALES`).
- Swipe up on `123` → emoji picker, wherever the key shows 😊 (alphabet layout, 4 and 5 rows, no 😊 key of its own). The `😊` key also opens it.
- Swipe left → delete text; swipe right → restore deleted text – on keys **and on the background between/around keys** (`BackgroundSwipeListener` on `overlayLayer`). Speed grows with swipe distance. The restore buffer is cleared when any other text is typed – **every text the keyboard types goes through `MyKeyboardService.commitText` (a key's label: case, script, 123 / abc, double-space period) or `commitExactText` (exactly as given: long-press character, `,` / `!` on a swipe up, capitals, emoji, side-button character, landscape island)**, and both clear it; nothing commits to the input connection on its own (the suggestion strip clears it through its host). **Deleted text belongs to its field:** leaving the field (another field or app, `onFinishInput`; a restart of the same field keeps it) forgets it, and in password fields nothing deleted is kept (`DeleteRestoreManager.keepsDeletedText`), so a swipe right never types it anywhere else; hiding and showing the keyboard keeps it with the restore position (nothing is typed twice). A running swipe blocks the swipe-up shortcuts (`.`, `?`, `123`→emoji), and opening the emoji picker or any early end of a key gesture stops it (`stopSwipeGestures()`), so deletion can never run on unattended.
- **Vibration** (`service/HapticManager`, the main app's Vibration switch): one click when anything that types or acts is touched – keys, side buttons, the landscape island, emojis and the panel's buttons, suggestions – a heavier one when the long-press popup opens, a tick per step of the height handle; all through the vibrator (Android 10+ predefined effects), so every key feels the same (Android files it as touch feedback, its touch-vibration setting applies on top).
- Hold backspace → repeated delete after the system long-press timeout. Deleted text can be restored with swipe right.
- Long press → popup grid with bound characters. Slide the finger to choose; lifting commits the highlighted character.
- Drag the height handle at the top of the keyboard up / down → taller / shorter keys for the orientation in use (see Key height).
- Hold both spaces for 4 s (classic shapes: the space key) → language picker (same list and setting as the main app's Language dropdown). Swipes are ignored while both spaces are held; a delete / restore swipe started on the one held space key ends its hold (`cancelLanguageHold`), so the picker never opens after a swipe.
- Shift is a one-tap toggle: outlined arrow `⇧` when off, filled arrow `⬆` when on (`KeyMarkers.SHIFT_OFF/ON`), always in the regular key colors (also on a side button). It resets when the keyboard closes.
- **Function-key icons** (`ui/KeyIcons`): Shift (outline off / filled on), ⌫, Enter, ␣ and ✕ are vector icons drawn in code on a 24-unit grid – on the keys of every shape, the side buttons, the editors' previews, the emoji panel's buttons and the tutorial demos (`KeyIcons.kindOf` maps the labels; side buttons with an icon carry its accessibility label). A key's icon follows its drawn shape (`keyIconSize`: 52 % of the shape's height, at most 60 % of the key's width and 24 dp), so Shift, ⌫ and Enter of a row match whatever their widths, also a classic side button; a side button beside the rows draws it at 80 % of its box (at most 20 dp). Other labels are sized by `KeyView.drawDefaultLabel` itself (letters 15 sp, 14 sp on triangles, page keys 13 sp); a key's `TextView.textSize` is not used.
- **Pressed keys** (`ui/KeyTints`, unit-tested): while the finger is on a key it is drawn in its own color a shade lighter (darker on a light key; a side button without background gets a rounded veil of its icon color) – also Shift, space, ⌫, Enter, 123 and the side buttons, which have no key preview. The top half of a split key and the page keys use the same rule for their tint (lighter, darker on a light key).
- **Space keys of the small shapes** (hexagon, triangle, circle, cube) show a quiet ␣ in a shade of their own fill (`KeyView.spaceMark`, `KeyTints.mark`), so they never look like empty keys; the classic shapes' wide space key has none. The editors show ␣ on every space key (`editorLabel`), the saved-layout preview marks them like the keyboard.

### Keyboard popups
All keyboard popups (except the emoji panel, see below) are `PopupWindow`s anchored to `overlayLayer`. They use `isClippingEnabled = false` so they can extend above the keyboard's top edge (needed for the top row).
- **Key preview** (`KeyPreviewManager`) – shown above the pressed key, with what the key shows (its letter in the selected script, a capital while Shift is on). Uses that key's background and text color. Not shown for special keys (space, shift, backspace, enter, 123/ABC, the page switch), and **never in password fields**.
- **Long-press popup** (`LongPressPopupManager`) – surface = keyboard background (`popupSurfaceColor()`; theme background when the keyboard is transparent; under an RGB theme it animates with the keyboard). Cells use the pressed key's colors. The selected cell uses the Enter colors. Cells are square and as wide as one column of a 7-column popup, whatever the number of characters (2 letters → narrow popup, not two wide flat cells). With hexagon keys the cells form a honeycomb like the keyboard: every second row is indented by half a cell and holds one cell less, rows interlock by the hexagon tip (`LongPressPopupManager.rowSizes`, unit-tested). The cells follow the **Key height** of the orientation in use (`KeyView.heightStretch`) and the **Row spacing** slider is added between the popup rows, as on the keyboard. The preview line is styled (size, 3 lines, ellipsized) before the popup is measured, so long custom text keeps the popup right above the key.
- **Language picker** – opened by the dual-space hold. System default + every translation in its own language (same as the main app); picking one sets the app language and the matching keyboard script immediately. Uses the emoji picker's palette.
- **Emoji picker** (`EmojiPickerManager`) – **not a popup**: a panel added to `overlayLayer` that covers the whole keyboard (keys, side buttons, suggestion strip; drawn above them with `translationZ`, takes every touch), so nothing reaches above the keyboard over the text; stays open in that text field until its **X** button, the system **Back** (button or gesture, `onKeyDown`) or any deliberate hide (navigation bar ∨ button or the app: `hideSoftInput` in `onCreateInputMethodInterface`) – the keyboard hides as usual and comes back with the letters. Google search hides the keyboard by itself while it restarts after a rotation, 15–30 ms after the new input starts; a hide within `INPUT_RESTART_HIDE_MS` (500 ms) of `onStartInput` or within `ROTATION_WINDOW_MS` (1.5 s) of `onConfigurationChanged` is that restart and keeps the panel; any other hide closes it only if no rotation follows within `ROTATION_WINDOW_MS` (the app may hide before the new configuration reaches the keyboard). Another text field closes it too (`emojiOpenInEditor`, package + field id; right after a rotation the same app is enough: Google search reports field id 0, then -1 again while it restarts): rotations and apps that restart the input bring it back however long it has been open (`restoreEmojiPanel()` from `onStartInputView`, `onWindowShown`, `onConfigurationChanged`). Categories plus Recent (last 30, `EmojiPickerStorage`); **Recent opens first once it holds 10 or more emojis** (`RECENT_FIRST_MIN`), otherwise Smileys. Only emojis the device can draw are listed (`EmojiCategory.drawableEmojis`, `Paint.hasGlyph`: older Android shows newer emojis as empty boxes), also in the Bind long press character picker. **Incognito fields** (the app sets `IME_FLAG_NO_PERSONALIZED_LEARNING`, `InputTypes.isIncognito`) don't add to Recent. Columns follow the panel width (at least 5, ~64 dp per emoji), so landscape shows more per row. Its ⌫ deletes once on a tap and keeps deleting while held, like the keyboard's ⌫ (`onBackspaceDown` / `onBackspaceRelease`). Layout from the Set layout → Emoji tab. Colors follow the keyboard (`emojiPickerColors()`: surface + regular key colors).

### Text input behavior
- **Enter** uses `sendKeyChar('\n')`: runs the editor's action (Search, Send, Go, Done…) unless the field has no action or sets `IME_FLAG_NO_ENTER_ACTION`, then inserts a newline.
- **Backspace / swipe delete** remove the selection if there is one, otherwise one grapheme cluster (`android.icu.text.BreakIterator`), so emoji, flags and combining marks are never split. Swipe restore re-inserts whole graphemes. Editors that expose no text get a `KEYCODE_DEL` key event.
- **Double space for period** (`double_space_period` in `keyboard_prefs`): a space typed right after "word " (letter, digit or a closing mark like `)` `"` before the space, `DoubleSpacePeriod`, pure, unit-tested) replaces that space with ". " – on space keys and a side-button Space, not in the emoji panel. Only in written text (`InputTypes.allowsDoubleSpacePeriod`: no passwords, numbers, e-mail addresses, URLs).
- **Field type** (`service/InputTypes.kt`): number / phone / date fields open on the numeric layout; password fields disable the key preview.

### Strings and translations
- Every user-visible text is a resource. English in `res/values/strings.xml` is the default; Android picks the language from the device settings.
- Translations (34): bg, be, bs, ca, cs, da, de, el, es, et, fi, fr, ga, hr, hu, is, it, lt, lv, mk, mt, nb, nl, pl, pt, ro, ru, sk, sl, sq, sr (Cyrillic), `b+sr+Latn` (Serbian Latin, a transliteration of `sr`), sv, uk.
- `app_name` is translated too and written in the language's own script (e.g. "Антара клавиатура", "Πληκτρολόγιο Αντάρα"); it is the launcher label, the IME name in system settings and the main screen title.
- **App language** (per-app locale): the Language dropdown calls `AppCompatDelegate.setApplicationLocales` and stores the tag in `PrefsManager.getAppLanguage` (`theme_prefs` → `app_language`, "" = device). Android 13+ applies it system-wide (also to the keyboard service) and lists the languages in system settings via `generateLocaleConfig` (`res/resources.properties` sets the default `en`). Below 13, AppCompat stores it for activities (`AppLocalesMetadataHolderService` in the manifest) and `MyKeyboardService.localizedContext()` applies it to the keyboard, recreating the input view when it changes.
- **Adding a language:** create `values-<tag>/strings.xml`, add the tag to `AppLanguages.TAGS` (`AppLanguagesTest` fails if they differ). Language splits are disabled in `bundle { language { enableSplit = false } }` so every translation ships for the in-app picker.
- Never hard-code UI text. A new string goes into **every** `values-*/strings.xml` (lint reports `MissingTranslation`); keep format arguments identical to English.
- Use format arguments (`%1$s`, `%1$d`) instead of concatenation, and `R.plurals` for counts (`rows_count`). Each language lists its own CLDR quantities (e.g. ru/uk/pl/cs one/few/many/other, sl adds two, lv has zero).
- Internal ids stay untranslated constants and are shown through a label function (theme ids → `themeLabel()`, key shapes → `shapeLabel()`); enums carry a `@StringRes` (`EmojiCategory.nameRes`, `EmojiPickerStorage.TabsPosition.labelRes`).
- Letters, symbols, sample alphabets and color/value formats (`rgb(...)`, hex) are not translated.
- Dates use the device locale (`SavedLayoutStorage.formatTimestamp`). Key accessibility labels (`KeyView.getAccessibleDescription`) are translated too.

### Side buttons (edge slots)
Actions available per slot (`EdgeActionType`): Shift, Backspace, Enter, Space, Char (any special character), Emoji picker, None. When Shift or Backspace is placed on a side button, that key is hidden from the main layout (replaced by an `__EDGE_GHOST__` placeholder in `EdgeKeyManager`). Enter stays in both places. The side (left/right) of each slot is fixed per row count (`EdgeSlotsStorage.fixedSideForIndex`). Slots are stored per row count; changing Keyboard rows keeps every row count's side buttons (a row count without stored slots gets the defaults, `EdgeSlotsStorage.load`).

**Look:** a side button with a fill (the theme's quiet fill or a custom background) is drawn in the keys' shape (`ui/KeyShapeDrawable`: hexagons, circles, rounded squares for cubes and triangles, the classic key in a classic row) and is bigger than the bare icon's box, around the same center (`sideFillGrow`: hexagons 1.6×, cubes 1.3×, circles 1.2×, triangles 1.15× – what the row ends leave), with its icon inside (60 % of the box); without a fill the bare icon (80 %). Pressed: a shade of the fill, or a rounded veil of the icon color (`KeyTints.pressed`). A ⇧ / ⌫ key inside a classic row with a fill gets no outline. Portrait and landscape buttons are placed by one loop over `edgeBindings` for every row count, with the tunings per row count and side (`portraitSideButtonTuning` / `landscapeSideButtonTuning`); while the keys have no size yet the buttons are drawn once the overlay is laid out (`drawAfterNextLayout`, no busy retry).

**Side button positions** (main app, `ui/SideOffsetsDialog`): four sliders – left, left landscape, right, right landscape – shift all side buttons of that side horizontally by −12…+12 dp (1 dp steps, default 0 shown as ◊, positive = to the right), e.g. away from a rounded screen edge. Stored as `side_offset_<left|right>[_landscape]_dp` in `keyboard_prefs` (`KeyboardPrefs.getSideOffsetDp`), independent of row count. Saved layouts store them (`SavedLayout.sideOffset*Dp`, nullable for older entries), show them in Preview and restore them with the layout (also *Layout only*); Reset layout / Reset all set them back to ◊. `EdgeOverlayManager` adds the offset after its position clamp, so it always moves the buttons. Autosaved, one "<Section> saved" toast on close.

### Landscape
Letter rows split into left and right halves with the Horizontal "island" in the middle (`service/LandscapeLayoutBuilder.kt`, which reaches the service through its `Host` interface). The split points per row are hard-coded per row count (`LandscapeSplit.leftKeys` / `rightKeys`, pure and unit-tested). With 5 rows the 7-key rows 2 and 4 are split 4 + 4, so their middle letters (g, n) appear on both halves. **This duplication is intentional** (either thumb reaches them, easier typing) – do not remove it. Both halves are built by one function (`halfRow`); triangles alternate up and down by the key's place in the whole row (`LandscapeSplit.rightStart` for the right half). **The island's symbols** sit on quiet rounded cells (`KeyboardPrefs.resolveQuietFill`), pressed and vibrating like keys.

### Settings export / import
- **Export** writes one JSON file through the system "save as" picker (`ActivityResultContracts.CreateDocument`, no storage permission). **Import** reads it through `OpenDocument`, asks for confirmation, saves the current state as a "Backup" in Saved layouts, applies the file, re-applies theme and language, and recreates the screen.
- Format (`data/SettingsBackup.kt`): `{"format": "antara-keyboard-settings", "version": 1, "exportedAt": …, "data": {"<prefs file>": {"<key>": {"type": "int|long|float|boolean|string|string_set", "value": …}}}}`. It contains **no package or class names**, so backups move between any builds – this is the migration path when the applicationId changes from `com.example…` before release (a new applicationId is a new app with empty settings).
- Included prefs files: `SettingsBackup.FILES` (keyboard_prefs, theme_prefs, custom_theme_prefs, edge_slots, global_lp_prefs, emoji_picker_prefs, saved_layouts_prefs). **Recent emojis are excluded** (privacy) and are never overwritten by an import.
- Import replaces each included file completely; files missing from the backup are left alone. The main screen's pref-backed widgets (sliders, dropdowns, switches) have `android:saveEnabled="false"`, so after the import's `recreate()` they show the imported values, not the old widget state. Wrong `format`, broken JSON or files over 2 MB are rejected; a higher `version` asks the user to update; unknown files/types are skipped.
- **When adding a new SharedPreferences file, add it to `SettingsBackup.FILES`** (only exception: `tutorial_prefs`, device state). If a stored key or value changes meaning, bump `SettingsBackup.VERSION` and migrate older files in `decode()`.

### Word suggestions
- Only a **preview strip** of up to 3 words above the keys (`service/SuggestionStrip.kt`; its view is a child of `overlayLayer` above `keyboardContainer` – keyboardContainer's children must stay key rows only, the side-button overlay indexes them). Tapping a word replaces the word being typed and adds a space. **No autocorrect and no learning**: nothing typed is stored.
- Engine (`service/suggest/`): `WordSuggester` = completions by prefix from the frequency list + spelling corrections via **SymSpellKt** (`com.darkrockstudios:symspellkt`, MIT; edit distance 2, prefix length 5 ≈ 18 MB per 50k words; distance 1 for words ≤ 4 letters, no corrections below 3 letters). Suggestions keep the typed capitalization. `SuggestionStrip` decides when it shows and which dictionary it uses; `SuggestionController` loads one dictionary at a time in the background; `SuggestionDictionaries.forKeyboard()` picks it: Serbian Cyrillic script → `sr_cyrl`, Russian → `ru`, Greek → `el`, Bulgarian/Ukrainian/Macedonian/Belarusian → none; the Latin keyboard follows the app/device language (hr, sr → `sr_latn`, bs, de, otherwise `en`).
- SymSpellKt declares minSdk 26 but is pure Kotlin, so the manifest overrides it (`tools:overrideLibrary`) to keep minSdk 24.
- Refreshed from `onUpdateSelection`. The app's request is respected: in passwords, numbers, e-mail/URL fields and fields with `TYPE_TEXT_FLAG_NO_SUGGESTIONS` (e.g. Chrome's address bar, the Google search widget) the strip is **not shown at all** (`InputTypes.allowsSuggestions`), so the keyboard is shorter there.
- Dictionaries: `app/src/main/assets/dictionaries/*.txt` ("word count", most frequent first), generated by `tools/build_dictionaries.py` from FrequencyWords (OpenSubtitles 2018, **CC BY-SA 4.0** – attribution in `assets/dictionaries/NOTICE.txt`; shown in About → Open-source licenses). To add a language: add it to the script, regenerate, map it in `SuggestionDictionaries`.

### About & licenses
- `ui/AboutDialog` lists `data/OpenSourceLicenses.ENTRIES`; each entry opens its license text from `app/src/main/assets/licenses/` (Apache 2.0 full text, the MIT texts with their copyright notices, the CC BY-SA 4.0 notice for the dictionaries).
- **When adding a runtime dependency, add an entry (and its license text if new)** – check with `./gradlew :app:dependencies --configuration releaseRuntimeClasspath`. `OpenSourceLicensesTest` fails if a referenced license file is missing.

### App icon
- Logo: a fractal "A" – every A holds two joined A's under its crossbar (the twins' inner leg edges continue the parent's inner leg edges, they meet in the middle and touch the crossbar), white on a deep purple radial gradient. Figma master: "Antara logo – master 1024" and the launcher / Play Store frames next to it.
- Adaptive icon (`mipmap-anydpi-v26/ic_launcher*.xml`): `drawable/ic_launcher_background.xml` (gradient) and `drawable/ic_launcher_foreground.xml` (one vector path, 4 levels; also the monochrome layer). The 50dp mark sits so apex and feet stay inside the 66dp safe zone.
- Legacy PNGs `mipmap-<density>/ic_launcher(_round).png` for Android 7; Play Store icon (512×512) in `app/src/main/ic_launcher-playstore.png` (uploaded in Play Console, not packaged).

### Privacy
- No `INTERNET` permission; only `VIBRATE`.
- No cloud backup (`allowBackup="false"`, `res/xml/backup_rules.xml` and `data_extraction_rules.xml` exclude everything from cloud backup). Direct device-to-device transfer keeps settings.
- Nothing typed is stored. The only text kept is the in-memory swipe-restore buffer (only for the field it was deleted in, never from a password field) and the recent-emoji list (which is left out of settings exports, and not updated in incognito fields). Word suggestions read the word before the cursor and never store it.

### Known gaps (code vs spec)
Places where the current code does not yet match the spec above. Fix toward the spec, then remove the line here.
- Set layout → Numeric / Horizontal: the code removes a symbol with its small **×** badge and opens the picker on a tap of the **empty** slot; a tap on a symbol selects it for a tap-to-swap. The spec above says a tap removes the symbol and opens the picker at once.

**Target SDK**: 37 | **Min SDK**: 24 | **Language**: Kotlin | **Java Version**: 11

## Architecture

### Service-Centric Design

The app follows a configuration-driven architecture where `MyKeyboardService` orchestrates all keyboard functionality:

```
MyKeyboardService (InputMethodService)
├── Keyboard Rendering (redrawKeyboard, createKey; sizes in KeySizing; rows built by PortraitLayoutBuilder / LandscapeLayoutBuilder / ClassicLayoutBuilder)
├── Input Processing (KeyTouchListener per key → KeyInputController)
├── Configuration State (KeyboardConfig, KeyShape, isShifted)
├── DeleteRestoreManager (swipe delete/restore, backspace hold)
├── LongPressPopupManager (character selection popup)
├── EdgeOverlayManager (side buttons/edge overlay)
├── EdgeKeyManager (edge key configuration)
├── EmojiPickerManager (emoji picker panel)
├── HapticManager (vibration: one click per touch, long press, handle tick)
├── KeyPreviewManager (key press preview popup)
├── LanguagePickerPopup (dual-space language list)
├── SuggestionStrip (word suggestions above the keys)
├── KeyboardHeightHandle (key height grip at the top)
└── RgbBackgroundAnimator (RGB Smooth / Wild)
        ↑
        │ loads/saves
        ↓
Persistence Layer (SharedPreferences + Gson JSON)
├── KeyboardPrefs        (keyboard_prefs: key height, shape, rows, colors, background mode, theme defaults, RGB, switches, long-press defaults sync)
├── LayoutStorage        (keyboard_prefs: the layouts per layout id – letters, numeric, symbols pages, island – and the same with the global binds)
├── PrefsManager         (theme_prefs: dark_mode, use_custom_theme)
├── GlobalLongPressStorage (global_lp_prefs: binds per key label, one map for every page)
├── EdgeSlotsStorage     (edge_slots: org.json, per row count)
├── EmojiPickerStorage   (emoji_picker_prefs)
├── SavedLayoutStorage   (saved_layouts_prefs: max 5 snapshots of layout + colors)
└── LongPressPresets     (static per-script binding sets)
```

`custom_theme_prefs` ("Last custom colors") is written by `data/LastCustomColors.kt`.

The extracted classes reach their owner (service or activity) through a small `Host` interface implemented by a private inner class there (e.g. `PortraitHost`, `LandscapeHost`, `KeyTouchHost`, `InputHost`, `SavedLayoutsHost`); new extractions follow the same pattern.

### Key Components

| Component                                 | Location                              | Purpose                                                                                                                                                        |
|-------------------------------------------|---------------------------------------|----------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `MyKeyboardService`                       | `service/MyKeyboardService.kt`        | Core IME service (~1900 lines) - lifecycle, page state, key creation, text submission (one path, `commitExactText` / `commitText`), popup colors, dual-space hold                                                          |
| `KeyInputController`                      | `service/input/KeyInputController.kt` | Tap / swipe / backspace-hold handling by the key's layout label (never the text it shows); long press and swipe-up on the move are in `KeyTouchListener`      |
| `DeleteRestoreManager`                    | `service/DeleteRestoreManager.kt`     | Swipe delete/restore gestures, backspace hold                                                                                                                  |
| `LongPressPopupManager`                   | `service/LongPressPopupManager.kt`    | Long press character selection popup                                                                                                                           |
| `EdgeOverlayManager`                      | `service/EdgeOverlayManager.kt`       | Side buttons/edge overlay rendering                                                                                                                            |
| `EdgeKeyManager`                          | `service/EdgeKeyManager.kt`           | Edge key configuration for layout                                                                                                                              |
| `EmojiPickerManager`                      | `service/EmojiPickerManager.kt`       | Emoji picker panel (replaces the keyboard while open) with categories and lazy loading                                                                         |
| `HapticManager`                           | `service/HapticManager.kt`            | Vibration: a click per touch, heavier for long press, tick per height step                                                                                     |
| `KeyPreviewManager`                       | `service/KeyPreviewManager.kt`        | Key press preview popup above finger                                                                                                                           |
| `KeyTouchListener`                        | `service/KeyTouchListener.kt`         | Touch listener of every key: long press popup, swipe up, dual-space hold, Shift / emoji                                                                        |
| `KeySizing`                               | `service/KeySizing.kt`                | Pure key height and row sizing formulas (tuned per shape / row count / orientation), unit-tested                                                               |
| `LandscapeLayoutBuilder`                  | `service/LandscapeLayoutBuilder.kt`   | Landscape halves + island (`LandscapeSplit` pure, unit-tested)                                                                                                 |
| `PortraitLayoutBuilder`                   | `service/PortraitLayoutBuilder.kt`    | Portrait rows of hexagon / triangle / circle / cube (honeycomb shift, tuned row shifts and overlaps)                                                           |
| `ClassicLayoutBuilder` / `ClassicLayouts` | `service/`, `data/`                   | Classic shapes: full-width rows with keys of different widths and in-row side buttons; their default layouts, widths and layout ids                            |
| `LanguagePickerPopup`                     | `service/LanguagePickerPopup.kt`      | Dual-space language list                                                                                                                                       |
| `SuggestionStrip`                         | `service/SuggestionStrip.kt`          | Word suggestion strip (view, dictionary, on/allowed state)                                                                                                     |
| `KeyboardHeightHandle`                    | `service/KeyboardHeightHandle.kt`     | The grip at the top of the keyboard that drags the key height of the orientation in use                                                                        |
| `RgbBackgroundAnimator`                   | `service/RgbBackgroundAnimator.kt`    | RGB Smooth / Wild animation (`RgbSettings`, pure `RainbowMath`), used by the keyboard and the settings preview                                                 |
| `InputTypes`                              | `service/InputTypes.kt`               | Password / numeric field detection from `EditorInfo.inputType`                                                                                                 |
| `ScriptMapper`                            | `data/ScriptMapper.kt`                | Latin → Cyrillic / Greek key mapping per script preset                                                                                                         |
| `KeyboardConfig`                          | `model/KeyboardConfig.kt`             | Data model: rows → keys → labels + long-press bindings                                                                                                         |
| `KeyView`                                 | `ui/KeyView.kt`                       | Custom view for rendering keys in various shapes                                                                                                               |
| `KeyIcons` / `KeyTints` / `KeyShapeDrawable`| `ui/`                                 | Function-key icons (⇧ ⌫ ↵ ␣ ✕), pressed / tinted / mark shades (unit-tested), a key's shape as a drawable (side buttons)                                       |
| `DefaultLayout`                           | `ui/DefaultLayout.kt`                 | Predefined keyboard layouts (3/4/5-row, numeric, landscape)                                                                                                    |
| `MainActivity`                            | `MainActivity.kt`                     | Main screen (~1200 lines): dropdowns, sliders, reset, export/import, Help; opens the dialogs below and keeps the autosave toast state                         |
| `LayoutEditorDialog` / `SideButtonsPage`  | `ui/`                                 | Set layout popup and its Side buttons page                                                                                                                     |
| `LongPressEditorDialog`                   | `ui/LongPressEditorDialog.kt`         | Bind long press popup                                                                                                                                          |
| `ColorsDialog` / `ColorPickerDialog`      | `ui/`                                 | Colors popup; `Context.showAdvancedColorPicker` (wheel, brightness, hex/HSL/RGB)                                                                               |
| `SavedLayoutsDialog`                      | `ui/SavedLayoutsDialog.kt`            | Saved layouts list, actions menu and preview                                                                                                                   |
| `RgbSettingsDialog`                       | `ui/RgbSettingsDialog.kt`             | RGB theme settings with live preview                                                                                                                           |
| `HelpDialog`                              | `ui/HelpDialog.kt`                    | Help / FAQ popup: accordion entries (tap = answer + Open speed link) built by `MainActivity.showHelp()`; `ui/Highlight.kt` flashes the control a link jumps to |
| `SetupGuide` / `TutorialActivity`         | `ui/tutorial/`                        | Tutorial: Enable / Choose spotlight (`SpotlightOverlay`, `KeyboardStatusWatcher`), gesture practice (`TutorialChecks`) and animated demos (`TutorialDemoView`) |
| `SideOffsetsDialog`                       | `ui/SideOffsetsDialog.kt`             | Side button positions (offset sliders); sliders from `ui/DialogSliders.kt`                                                                                     |
| `EditorKeyboardRenderer`                  | `ui/EditorKeyboardRenderer.kt`        | Shared keyboard preview for the Set layout and Bind long press editors                                                                                         |
| `SavedLayoutStorage`                      | `data/SavedLayoutStorage.kt`          | Backups / saved layouts (Theme → Custom)                                                                                                                       |
| `LayoutStorage`                           | `data/LayoutStorage.kt`               | Default and stored layouts per layout id (letters, numeric, symbols pages, island), with the global long-press binds                                          |
| `AboutDialog`                             | `ui/AboutDialog.kt`                   | About popup and the open-source license texts                                                                                                                  |

The keyboard re-reads all prefs in `onStartInputView`, so the main app never needs to signal it after a change.

**Release build:** R8 minify and resource shrinking are on. Settings are Gson JSON and enum names, so `app/proguard-rules.pro` keeps `model/**`, `SavedLayout`, `EdgePos` and all enum constants. Any new class that is serialized, or enum stored by name, must be added there.

**Tests:** JVM unit tests in `app/src/test` cover `ScriptMapper`, `InputTypes` (incl. incognito fields), `KeyboardConfig` helpers, `EdgeSlotsStorage` defaults, the protected keys of the default layouts, `AppLanguages`, `SettingsBackup` (round trip, privacy exclusion, rejection of foreign/newer files), `LongPressPresets`, `GlobalLongPressStorage` (incl. merging the old numeric binds, the same factory binds on every page), `KeyScale` (incl. the height handle), `RainbowMath`, `LandscapeSplit`, `KeySizing`, the long-press popup rows (`LongPressRowsTest`), the side icon contrast rule (`SideIconColorTest`), the layout presets (`LayoutPresetsTest`) and the side button row rules (`EdgeBindingsTest`) the tutorial step checks (`TutorialChecksTest`) and double space → period (`DoubleSpacePeriodTest`) and the classic layouts (`ClassicLayoutsTest`: widths by place, space pieces, the alphabet's shape on every page, page heights, stored-layout updates) and the symbols pages (`NumericPagesTest`: page switch, split pages, new pages, stored-layout updates) and the pressed / tinted key shades (`KeyTintsTest`); `LandscapeSplitTest` also checks where the right half starts (`rightStart`). Keep pure logic out of Android classes so it stays testable.

### Data Models

```text
KeyboardConfig
├── rows: List<RowConfig>
│   └── keys: List<KeyConfig> (label + longPressBindings)
├── specialLeft: List<KeyConfig>  // Left edge keys
└── specialRight: List<KeyConfig> // Right edge keys

KeyShape: HEX, HEX_TALL, HEX_HALF_LEFT, HEX_HALF_RIGHT, TRIANGLE, CIRCLE, CUBE

EdgeSlot: (index, side, type, value) for configurable side buttons
```

### Gesture Detection

Split between `KeyTouchListener` (set on every key by `createKey()`) and `KeyInputController.handleTouch()`:
- Horizontal swipe: `absDx > dp(20) && absDx > absDy * 1.05f` → delete/restore text (`KeyInputController`, `SWIPE_SIDEWAYS_DP`)
- One swipe-up distance everywhere, `KeyInputController.SWIPE_UP_DP` (24 dp): during the move on `.`, `?`, `123` and the page switch (`KeyTouchListener`), and on release for a quick flick – `,` / `!` on `.` / `?`, capital on letters (`KeyInputController`)
- Long press: coroutine started on DOWN with `ViewConfiguration.getLongPressTimeout()`; shows the popup and takes over MOVE/UP (`KeyTouchListener`)

### Persistence

All configuration stored in SharedPreferences with Gson serialization:
- `alphabet_layout_*`, `numeric_layout_*`, `symbol_pages_*` (the further symbols pages, a JSON list), `horizontal_center_layout_*` (per layout id: 3, 4, 5, classic, classic_numbers)
- `key_shape`, `row_count`, `selected_long_press_preset`, `classic_number_row` / `classic2_number_row`, `key_scale` / `key_scale_landscape`
- Colors (`space*`, `enter_*`, `keys_*`, `key_individual_*`, `side_buttons_*`, `background_mode` / `background_color`), theme defaults, RGB settings, edge slot configuration
- Emoji picker: recent emojis, button order, tabs position, buttons side

### UI Binders

Customization dialogs in `ui/`:
- `LayoutEditorBinder` - Drag-and-drop key arrangement
- `LongPressEditorBinder` - Configure character bindings per key
- `ColorWheelView` - HSV color picker
- `ShapePreviewView` - Key shape visualization

### Special Markers

`KeyMarkers` object defines sentinel strings:
- `__EDGE_GHOST__`, `__USER_EMPTY__`, `__SPACE_LEFT__`, `__SPACE_RIGHT__`
- `PAGE_1` / `PAGE_2` (`1/2`, `2/2`: the symbols page switch on the numeric layout / the further pages, drawn as `2/3` …; `isPageLabel`), `PAGE_KEYS` (every key that switches pages)

## Key Data Flow

```
Touch → KeyTouchListener (long press, swipe-up on . ? 123 and the page switch, next page) → KeyInputController.handleTouch()
    ↓
├── Tap → MyKeyboardService.commitText(char)
├── Long press → showLongPressPopup() (capitals after a swipe up / above the popup) → selection → commitText()
├── Swipe horizontal → startSwipeDelete/Restore()
└── Swipe up → capital letter or special char
```

## Language Support

`LongPressPresets` provides language-specific character sets:
- Latin (default)
- Serbian, Bulgarian, Russian, Ukrainian, Macedonian Cyrillic
- Greek
- The script follows the app language (`AppLanguages.scriptPresetFor`)
