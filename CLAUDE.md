# hcboard — notes for Claude

An Android keyboard (input method) written in Kotlin with Jetpack Compose: Material 3 look,
iPhone-style feel, a developer mode with latching Ctrl/Alt/Shift/Fn/Meta, a 60% board on wide
windows, and inline-autofill hosting for password managers. One Gradle module, `app`, package
`net.matasar.keyboard`. It only runs as a system input method: install it, enable it in Android
settings, select it, then type into any app. There is no standalone entry point.

## Commands

| What | Command |
|---|---|
| Install | none: Gradle resolves dependencies on first build |
| Test | `./gradlew :app:testDebugUnitTest` |
| Test (one class) | `./gradlew :app:testDebugUnitTest --tests net.matasar.keyboard.ime.DeveloperModeTest` |
| Instrumented | `./gradlew :app:connectedDebugAndroidTest` (emulator or device attached) |
| Lint | `./gradlew :app:lintDebug` (must stay at 0 errors; the build fails otherwise) |
| Build | `./gradlew :app:assembleDebug` |
| Run | `scripts/enable-ime.sh` after a build: installs the APK, enables and selects the keyboard |

Everything runs on the host. Gradle needs JDK 17: `export JAVA_HOME=$(/usr/libexec/java_home -v 17)`.
The Android SDK lives in `~/Library/Android/sdk` (pointed to by the ignored `local.properties`);
platforms 36 and 37 and an `android-36 google_apis arm64` emulator image are installed. The
emulator profile is `medium_phone`; boot it headless with
`emulator -avd medium_phone -no-window -no-audio -gpu swiftshader_indirect`.

## This project specifically

- **Versions are pinned in `gradle/libs.versions.toml`:** AGP 9.4 with built-in Kotlin (no
  `org.jetbrains.kotlin.android` plugin), the Compose compiler plugin at 2.3.x which sets the
  Kotlin version, compileSdk 37, targetSdk 36, minSdk 26. The current AndroidX artifacts refuse
  compileSdk 36, so do not lower it.
- **Where things live:** `ime/` service and controller; `layout/` key data and the layers
  (`Layers.kt` phone, `SixtyPercentLayout.kt` wide, `DeveloperStrip.kt`); `input/` the editor
  port, dispatcher, latch and modifier state, key codes; `ui/` composables; `settings/` DataStore
  prefs and the settings screen (and the Languages and Custom words screens and Backup section); `backup/` the
  backup file, its codec and passphrase box; `nlp/` word lists, candidates and
  custom words; `autofill/` inline suggestions and the manager sheet; `macro/` macros (model, JSON,
  runner, store, the block editor screen).
- **`input/EditorPort.kt` is the only code that touches `InputConnection`.** Everything else goes
  through `InputDispatcher`, so unit tests use `FakeEditorPort`. Keep it that way. Edits that
  belong together (a word and its replacement, a correction and its separator) go in one
  `EditorPort.batch`, so the app sees one change.
- **Pure logic is unit-tested on the JVM** (`app/src/test`); `android.jar` stubs return defaults,
  so tests may use `KeyEvent` constants and `android.R.id` values but not framework behaviour.
- **The IME window hosts Compose** via `KeyboardService`, which owns the lifecycle, view-model
  store and saved-state registry. The owners must be set on the window's decor view as well as
  the `ComposeView`, or Compose crashes resolving its recomposer. A rebuilt input view (a fold, a
  rotation) disposes the old view's composition first. The keyboard never goes fullscreen
  (`onEvaluateFullscreenMode` is false). It is not direct-boot aware, on purpose: settings,
  custom words, macros and Keystore secrets live in credential-encrypted storage, so before the
  first unlock Android's own keyboard types. Android 16 ignores the theme's edge-to-edge opt-out
  at this target: the keys clear the bottom bar by `measureBottomBarOverlap`, not by the decor.
  The whole composition runs under `LayoutDirection.Ltr`: the keyboard types left-to-right
  languages only, and under an Arabic or Hebrew system language every row would otherwise come
  out mirrored (the app declares `supportsRtl`). A right-to-left layout would need its own
  direction for its rows, not the system's.
  The room beside a narrowed board is `ui/SideRoom.kt`'s alone: the toolbar, the rows and every
  sheet take its left and right with `absolutePadding`, never start and end, because the side
  setting names a physical edge. The phone board puts it where `Settings.phoneBoardSide` says
  (against the left or right edge, or split); the 60% board always splits it, and has a width of
  its own only under `Settings.wideWidthOwn`, following the phone's otherwise.
- **Popups draw in a 68 dp transparent overhang** above the toolbar; `onComputeInsets` hands that
  strip back to the app. Do not use Compose `Popup` windows inside the IME.
- **Clocks:** pointer and key-event timestamps are `SystemClock.uptimeMillis()`. Never compare
  them with `System.currentTimeMillis()`; that bug has been made twice.
- **Modifier semantics** (`input/ModifierState.kt`, `ime/KeyboardController.kt`): tap arms for one
  key, double tap or long press locks, holding and tapping another key chords; modifiers persist
  across layer switches and reset only on a new field. Ctrl+A/C/V/X in ordinary text fields use
  `performContextMenuAction`; in `TYPE_NULL` fields (terminals) they stay key events.
  A `TYPE_NULL` field (`InputDispatcher.terminal`: a terminal, Parsec) usually keeps no text, so
  Backspace and Fn+Backspace are key events there too, and `sendKey` presses Ctrl, Alt, Shift and
  Meta themselves around the key: a remote desktop does not read the meta state. One armed for a
  key goes up after it; one held or locked (`heldMeta`, set wherever `modifiers` changes) goes down
  with the first key that uses it and up when it is let go, so Alt+Tab, Tab works. Text, a key
  without it, a finish, a restart and the keyboard hiding all lift it first
  (`liftModifiers`), or it stays pressed on the other computer. Android cuts an app off before it
  tells the keyboard (another app, the screen off), so `fieldLeft` remembers those ups per app and
  `fieldEntered` sends them again when the user is back. Meta there is pressed by itself on a tap
  (the Start menu; with Ctrl, Alt or Shift on it joins them), and a long press arms it for one key
  (`KeyboardController.pressedAlone`). Ordinary text fields never get a modifier key on its own, because
  Android's text fields take one for a sticky Alt or Shift. The wide
  board has one of each: Fn on the left, Alt and Ctrl on the right; Meta is its own key only
  without the globe, and otherwise Fn+Alt (`KeyboardController.modifierFor`: a press resolves it
  once by key id, and Fn is spent on it, unless locked).
- **Macros** (`macro/`): a stack of blocks (text, key or combination by name, random keys, repeat,
  wait, paste, copy field) kept as JSON (kotlinx.serialization) in their own DataStore, `macros`, apart from
  the settings. `MacroRunner` plays them through `InputDispatcher` only: repeats are unrolled and
  counted first (over 2 000 steps plays nothing), Repeat is capped at 100 and Wait at 10 s where
  the block is read, and a run stops when the field finishes. Key blocks follow the typed-combo rule
  (Ctrl+A/C/V/X are editor actions outside terminals). Random keys go out as key events from a
  fresh `SecureRandom` per run and are never stored or logged; after them the strip reads nothing
  back, as after a filled password. A text block may be `secret`: plain in memory, masked in every
  summary and in the editor, and sealed by `KeystoreSecretBox` (AES-GCM, Android Keystore) in
  `MacroStore`'s one `encode`, so it is never plain on disk or in a backup; one that does not open
  loads empty with `keptSealed` and is written back unchanged. After a secret, too, nothing is read
  back. Copy field reads the whole field through `EditorPort.fieldText`, never in a password field,
  and the service marks the clip `EXTRA_IS_SENSITIVE` when the macro has a secret or random keys.
  The editor is `MacrosActivity`; the keyboard only plays, from `ui/MacroSheet.kt`.
- **Glide typing:** `input/glide/GlideClassifier.kt` is an approved Apache-2.0 copy of FlorisBoard's
  classifier with its header kept; do not "clean it up". Word lists live in `assets/dictionaries/`;
  how they are built, overlaid and rebuilt (regenerate, never hand-edit) is in `docs/wordlists.md`;
  Russian and Ukrainian IT and chat words are lemmas expanded into every form
  (`scripts/expand-paradigms.py`), and `ChatVocabularyTest` holds the words ru, uk and en must keep.
  The same lists feed `nlp/Candidates.kt` (prefix completions and one-edit corrections for the word
  before the cursor, read through `InputDispatcher.wordBeforeCursor`): there is no composing region
  on purpose, words are replaced with delete-and-commit in one batch, and nothing is read in a
  field where `suggestionsAllowed` says no. A word is letters with apostrophes between them
  (`nlp/Apostrophes.kt`): `'` `’` `ʼ` are one character to the lists, which store `'`, and a
  candidate is shown with the one the user typed. A word typed without its apostrophe (whats,
  розвязок) is restored first and past both autocorrect gates, as a ё is; a real word with an
  apostrophe twin (its, cant) is kept and the twin offered; a word ending in an apostrophe is never
  corrected (it may close a quote). Glide gets letter keys only, so an apostrophe key is never a
  stop. An app that asks for no suggestions is obeyed until the
  user says otherwise in the gear sheet ("Suggest in this app", offered only where
  `noSuggestionsOverridable` holds): the package joins `Settings.suggestInPackages`, and from then
  on that one flag is advisory there — never the password, e-mail or URI variations, which decide
  as they always did. Per app, remembered and restored per field, exactly as `developerModePackages`
  is. A word picked from the strip or glided owes a phantom space (`phantomEnd`,
  `leavePhantomSpace`, as AOSP LatinIME's `SpaceState.PHANTOM`): nothing is typed, so the field never
  ends with a space the user did not type. The next letter or digit types it first; `. , ! ? ; : …`
  and `) ] }` land against the word and keep it owed; an apostrophe goes on with the word; Space
  types one space; anything else, a moved cursor or a new field settles it. It is checked against
  the field at the next key, never by reading the field in `onSelectionChanged` (a lagging app copy
  would drop it), and the capital after a full stop counts it (`capitalAtCursor(spaceAfter)`). A
  cursor update is sorted by position instead: `InputDispatcher` tracks where its own edits leave
  the cursor (`ExpectedCursor`, AOSP's belated-update rule), and only a move away from there is the
  user's, which drops the owed space and a glide's alternatives; an unclear update counts as ours. A correction undone with Backspace (or the typed word tapped) is `declined` for the
  rest of the field, in memory only: only a new field forgets it, never a read of the field, because
  some apps answer from a copy that lags our own edits. The grid's letter-bounds registry is rebuilt per layout
  and the glide listener is keyed on it, or a language switch classifies against the old alphabet.
  The trail is drawn from the root's draw pass: a sized canvas grows the IME window mid-gesture and
  shifts every later pointer position.
- **Custom words** (`nlp/CustomWords.kt`, `CustomWordStore`, DataStore `words`): language tag →
  word → frequency, 230 when added, 0 when blocked; letters with apostrophes between them
  (stored as `'`), at most 48, case kept. They are
  applied when a list loads (`WordList.withOverrides`, 0 removes the word), keyed by the language
  tag so `ru` words reach `ru_bg` too, never written into the assets. The service clears its
  engine cache and reloads the current language when they change; a version counter drops a
  list that was still loading with the old words. A word is added on the screen, or from the strip:
  tapping the typed word when the list lacks it offers `Add “word”` (`KeyboardController.wordToAdd`)
  until the next key, only from that tap and only where candidates show. The screen searches a
  language's words once it has more than `CustomWord.SEARCH_FROM`.
- **Backup** (`backup/`, UI in `settings/BackupSection.kt`): one JSON file (`"format":
  "hcboard-backup"`, version 1) with `Settings` (serializable; `Settings.sanitized()` clamps a
  restored one), custom words and macros, through the system file picker only. Secret texts are
  sealed with `PassphraseSecretBox` (PBKDF2-SHA256 210 000 rounds, AES-GCM, JDK classes so the JVM
  tests run it) behind a sealed check value, so a wrong passphrase refuses the import before
  anything is written; `keptSealed` never crosses between the Keystore and the passphrase (such a
  secret travels empty). Import is capped at 5 MB and at 10 000 000 KDF rounds, replaces all three
  after a confirmation, and writes macros first (the only write that can refuse), then words, then
  settings. The passphrase and opened secrets live in `remember`, never `rememberSaveable`, and the
  passphrase is a `CharArray` wiped after use.
- **Languages** are data in `layout/Languages.kt`: rows, accents, native name. The phone board
  follows the iPhone's geometry in the Material look: `Language.phoneRows` are the iPhone's rows
  (Russian 11/11/9 with ъ on a long press, Ukrainian 12/12/9 with `'`, ґ on a long press) and
  may differ from `rows`, which the 60% board fills; a layer sizes itself to its widest phone
  row, Shift and backspace take 1 to 1.5 units and a short row opens a gap beside them
  (`Row.innerGapUnits`). On the phone board a key of w units spans w units and the gaps
  between them (`KeyRow`'s `onGrid`, `keySpan`), so rows of equal units share their edges
  whatever their key counts; the wide board keeps its keys shared out by units alone. The
  bottom row, the same on every page and in every language (widths are shares of the board,
  scaled from ten units), is ?123 (or ABC, or #+= beside a number row) as wide as English's
  Shift, the globe, comma (`@` or `/` in address fields, `FieldMarks`) by the space bar, space,
  period and a return as wide as English's backspace (the globe sits between the period and
  return instead under `Settings.globeSide`, phone only); a quick double space after a word types ". "
  (`KeyboardController.periodShortcut`, prose fields only, the `doubleSpacePeriod` setting); the
  symbol pages are the iPhone's 123 and #+= (`LayerId.CODE`).
  Bulgarian has two boards, Phonetic (default) and Standard/БДС (`Settings.bulgarianLayout`,
  `Languages.resolve`): one language, tag and subtype, so the Standard copy is not in
  `Languages.all`, and the layout caches key on the resolved language. Portuguese (`pt`) has two
  spellings, Portugal (default, `pt_PT.txt`) and Brazil (`pt_BR.txt`), picked by
  `Settings.portugueseSpelling`: a word list, not a layout, chosen with Russian's Bulgarian vocabulary
  in `Languages.assetFor`. It was `pt_BR` before; `Languages.migrateTag` carries stored settings,
  custom words and backups over. The globe key exists only with two or more languages enabled
  (`Settings.globeKey`: `BOTH` by default, `PHONE_ONLY` to give the 60% board back its Meta key, or
  `OFF` to rely on Android's own switcher; gated to API 34+ where `pushEnabledSubtypes` populates
  Android's switcher; the space bar still names the active language whenever
  two or more are enabled); a
  first tap goes back to `Settings.previousLanguage` (`GlobeTap.LAST_USED`, the default, as on an
  iPhone; `setCurrentLanguage` stores the language it replaces) and taps in a row after it go on
  through `Languages.next`, all the way round, until another key or a new field ends the run; with
  `NEXT` (as on Gboard) every tap goes on. All three globe choices live on the Languages screen,
  always shown so switching a language on never moves the rows (greyed out below two languages,
  Globe position when off on phone, Globe key tap below three or when off). The persisted
  current language is authoritative and the service follows changes to it. The enabled set is the
  keyboard's own, and Android mirrors it: `method.xml` declares a subtype per language (native-name
  label, fixed `subtypeId` = `Language.subtypeId` = its hash code; `MethodXmlTest` pins both, run it
  with `--rerun` after editing only `res/`, which is not a unit-test input), because Android's
  keyboard list shows the enabled subtypes' names under the keyboard's name. `ime/SystemSubtypes.kt`
  pushes the enabled set with `setExplicitlyEnabledInputMethodSubtypes` (API 34+; the service,
  the Settings screen and the Languages screen all push) and never reads Android's set back; the
  globe reports the current subtype, and a pick in Android's switcher is followed only for an
  enabled language. Only English
  overrides the implicitly enabled subtypes, so below API 34 the list reads "English" and never
  the phone's languages. The first-run default is English only; additional languages are added by
  the user in settings (`Languages.defaultEnabled`).
  English is always on and not toggleable in settings. The phone letters page can start with a
  number row (`Language.lettersLayer(numberRow)`, ten keys sharing the page's width), switched from
  the gear sheet or Settings (`Settings.numberRow`) and always shown in a password or number field
  (`KeyboardController.numberRowShown`); every field opens on the letters page.
  With it, the page key reads `#+=` and opens `symbolsBesideDigitsLayer`, one symbols page with no
  digit row. The 60% board is
  built from the same data (`layout/SixtyPercentLayout.kt`): letters fill the ANSI slots of
  `AnsiSlots.rows` left to right, a letter on a punctuation slot carries that punctuation on Fn,
  and the board is shaped for thumbs: the bottom row is the phone's (Fn where it has 123, the
  globe or Meta, comma, space, period, Alt, Ctrl), the Shift row is ``Shift \| letters / `~ Shift``
  (`\|` where ISO boards have a key; slim side keys on a `WIDE_UNITS` = 14.25 board; the two
  Shifts share what their row leaves, equally), the top row ends with `€±`, which opens `sixtyPercentSymbolsLayer` (the same geometry,
  symbols the board has no key for, `ABC` to come back), and Esc is only Esc. Ukrainian and Russian fill
  all twelve top-row slots (ї, ъ), while Bulgarian fills eleven (ч on `[`), so `[` and `]` are Fn or punctuation keys. Every
  letter key carries `Key.slot`, the US character of its slot: modifier combinations send the slot
  (Ctrl+С is Ctrl+C) and `displayLabel` shows it while Ctrl, Alt or Meta is active.
  The wide board splits (`layout/SplitLayout.kt`), each page on its own (`KeyboardLayout.splits`),
  by cutting it after its sixth key per row (the seventh on the digits, so 6 is on the left; on
  the Shift row the six end at V, so B is under the right hand) and the bottom row at its space
  bar, every key at its full-board width but each row's outer one (Esc, Tab, Caps, Shift;
  Backspace, €±, Enter, Shift), which takes what brings its row to the half's width, so both edges
  of a half are straight; `` `~ `` is a full key on the right half, from its Shift (one unit on a
  nine-letter row);
  `ui/SplitGeometry.kt` decides when (Off/Auto/Always; Auto = a separating vertical hinge from
  androidx.window, or a landscape window under 480 dp high) and sizes the unit so no key lands on
  a hinge.
- **TalkBack** (`ui/KeySpeech.kt`, `docs/talkback-matrix.md`): every key is one accessibility node,
  named for what it types now (or Space, Shift, the arrows…), with a latching key's state and a
  click that types it. TalkBack's lift-to-type and double-tap both use that click; never add a
  hover handler of our own, or a key types twice. What a long press holds — a letter's accents,
  the cursor trackpad on Space, the language picker on the globe — is also an accessibility
  action on the key (`ui/KeyActions.kt`), built only while touch exploration is on, because a
  long press never reaches the keys through it.
- **Colours** (`ui/theme/KeyboardTheme.kt`): the Material scheme is the phone's (dynamic, API 31+)
  or a fixed blue below that; `Settings.accent` (`AccentColour`, swatches in
  `settings/AccentSwatches.kt`) replaces only its four accent roles (and the secondary container,
  for Material's selected chips) with a tonal palette from
  `ui/theme/Accents.kt`, generated from each seed with material-color-utilities and kept as
  numbers (regenerate, never hand-tune one role; `AccentsTest` checks 4.5:1). Neutral has no hue
  to show "on", so in dark it takes tones 90/10/70/10 of its grey palette, held to 3:1 against
  the board. The dark and Black
  surfaces never come from the accent, and Black keeps Enter grey. `KeyboardThemeFor(theme,
  accent)` is the one place the choices become colours, for the keyboard and every screen.
- **A key is a legend line and a glyph** (`ui/KeyButton.kt`), never a stack of paddings: the
  shifted symbol sits top-left, the Fn meaning top-right only when it is a symbol, both of the pair
  (`[{`, `,<`; `printedFnLegend`), each in at most half the key's width and shrinking rather than
  overlapping (a glyph on a key under one unit fits its width too) — named meanings (F1, arrows, Home, Del) show as the glyph
  while Fn is active — and the glyph fills what is left.
  Nothing is dropped on a short key — both zones are sized from the key's own height by the
  functions in `ui/Dimens.kt`, because the height setting starts at 80% (a 36.8 dp key) and a
  landscape window squeezes it further. The glyph is always **what the key would type now**:
  `KeyboardController.displayLabel` follows Shift, Fn and Fn+Shift. While Fn is on, every key it
  gives a meaning (`fnLive`: F1–F12, Del, Home, the arrows, Meta, `[` on х) takes the armed fill
  without the ring (`visualFor`), its legend in `onArmed`; the shifted legend is not drawn while it
  is the glyph or Fn has taken the key (`KeyboardController.shiftedLegend`); and an icon steps
  aside for an Fn meaning that has a name (backspace reads `Del`).
- **Privacy rules:** no `INTERNET` permission, ever; never log typed text or anything from a
  password field; never read or cache the content of inline autofill suggestions, only host the
  views the manager draws. The one exception is the fill screen (`autofill/FillActivity.kt`): a
  password the user picked there goes through `PendingFill` to the package it was requested for,
  once and within 30 s, and is wiped after; it is never shown by the keyboard (not even in the
  strip), logged, stored, or put in an `Intent` or `Bundle`.
- **Emulator quirks:** it reports a hardware keyboard, so set
  `adb shell settings put secure show_ime_with_hard_keyboard 1` or the keyboard never shows;
  `am force-stop` on the package while it is the current IME makes Android fall back to Gboard;
  `connectedDebugAndroidTest` uninstalls the app afterwards, so run `scripts/enable-ime.sh`
  again; `uiautomator dump` does not include the IME window, so the connected tests tap a key at
  its accessibility node's bounds (`UiAutomation` windows), never at a position worked out from
  the layout: the bars the keyboard pads for differ by device.
- **Generated, never hand-edited:** `app/build/`, `.gradle/`.
  `app/src/main/res/raw/dependencies.txt` is committed but written by
  `./gradlew :app:generateDependencyLicences` (see Licence below).
- **Device checks still open:** `docs/combo-matrix.md` (Termux, Chrome, a code editor),
  `docs/autofill-matrix.md` (Enpass, Google Password Manager) and `docs/talkback-matrix.md` are
  templates to fill on a phone.
- **Licence:** Apache-2.0 (`LICENSE`). Third-party Apache code and data are listed in `NOTICE`; a
  copied file keeps its original header and says what changed. No GPL sources, ever. The app
  carries `LICENSE`, `NOTICE` and `licences/BSD-3-Clause.txt` as `res/raw` (the build copies
  them) and shows them under Settings → About → Open-source licences, with the libraries it is
  built on: `res/raw/dependencies.txt` is generated from the dependencies' POMs by
  `./gradlew :app:generateDependencyLicences` and committed, the way the word lists are.
  `checkDependencyLicences` (in CI) fails when it drifts, and the task itself fails on a licence
  the screen has no text for — add the text under `licences/` and to `KNOWN_LICENCES` first.
- **Branching:** `main` is the base; work lands through pull requests from feature branches.
