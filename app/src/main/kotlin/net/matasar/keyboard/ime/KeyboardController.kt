package net.matasar.keyboard.ime

import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import net.matasar.keyboard.input.EditingAction
import net.matasar.keyboard.input.InputDispatcher
import net.matasar.keyboard.input.KeyStroke
import net.matasar.keyboard.input.Latch
import net.matasar.keyboard.input.LatchState
import net.matasar.keyboard.input.Modifiers
import net.matasar.keyboard.input.TrackpadGesture
import net.matasar.keyboard.input.glide.GlideEngine
import net.matasar.keyboard.input.glide.GlideKey
import net.matasar.keyboard.input.glide.GlidePoint
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext
import net.matasar.keyboard.input.keyStrokeFor
import net.matasar.keyboard.layout.BulgarianLayout
import net.matasar.keyboard.layout.Emoticons
import net.matasar.keyboard.layout.FieldMarks
import net.matasar.keyboard.layout.GlobeSide
import net.matasar.keyboard.layout.Key
import net.matasar.keyboard.layout.KeyAction
import net.matasar.keyboard.layout.KeyIcon
import net.matasar.keyboard.layout.KeyboardLayout
import net.matasar.keyboard.layout.Language
import net.matasar.keyboard.layout.Languages
import net.matasar.keyboard.layout.phoneLayout
import net.matasar.keyboard.layout.LayerId
import net.matasar.keyboard.layout.ModifierKey
import net.matasar.keyboard.layout.PhoneLayout
import net.matasar.keyboard.layout.wideLayout
import net.matasar.keyboard.macro.Macro
import net.matasar.keyboard.macro.MacroField
import net.matasar.keyboard.macro.MacroRunner
import net.matasar.keyboard.macro.MacroTooLong
import net.matasar.keyboard.macro.typesSecrets
import java.security.SecureRandom
import kotlin.random.Random
import kotlin.random.asKotlinRandom
import net.matasar.keyboard.nlp.Apostrophes
import net.matasar.keyboard.nlp.Candidates
import net.matasar.keyboard.nlp.CustomWord
import net.matasar.keyboard.nlp.WordCandidates
import net.matasar.keyboard.settings.GlobeKey
import net.matasar.keyboard.settings.GlobeTap
import net.matasar.keyboard.settings.ToolbarButtonId
import net.matasar.keyboard.settings.ToolbarLayout

/** The two things a key can ask of the service rather than the editor. */
interface SystemActions {
    fun hideKeyboard()
    fun switchToNextInputMethod()
}

/**
 * Keyboard state and the meaning of every key tap. Pure Kotlin over Compose snapshot state, so
 * the UI observes it and the tests drive it without a device.
 */
class KeyboardController(
    private val dispatcher: InputDispatcher,
    val layout: KeyboardLayout = PhoneLayout,
    private val clock: () -> Long = System::currentTimeMillis,
    /** Where glide classification runs, and where its result comes back to (the main thread by default). */
    private val background: CoroutineDispatcher = Dispatchers.Default,
    private val main: CoroutineDispatcher? = null,
) {
    // Track intent without reading the editor or retaining typed characters.
    private var returnOnSpace = false

    var returnToLetters: Boolean = false
        set(value) {
            field = value
            if (!value) returnOnSpace = false
        }

    private fun canReturnOnSpace(): Boolean =
        returnToLetters && layer != LayerId.LETTERS && !terminalField && fieldKind != FieldKind.NUMBER &&
            fieldInputType?.and(InputType.TYPE_MASK_CLASS) != InputType.TYPE_CLASS_NUMBER &&
            !modifiers.anyMetaActive && !fnActive

    var layer: LayerId by mutableStateOf(LayerId.LETTERS)
        private set

    /** The language being typed; its letters layer, accents, space-bar name and word list. */
    var language: Language by mutableStateOf(Languages.english)
        private set

    /** Tags of the languages the user switched on; never empty. */
    var enabledLanguages: Set<String> by mutableStateOf(setOf(Languages.english.tag))

    /** Called when the language changes by a key, the picker or the system, so the service can persist and reload. */
    var onLanguageChanged: ((Language) -> Unit)? = null

    // These three are state because the globe's TalkBack name (globeTarget) reads them while
    // the keys compose: a key that ends a run of taps must rename the globe.

    /** Setting: what a globe tap does with three or more languages on. */
    var globeTap: GlobeTap by mutableStateOf(GlobeTap.LAST_USED)

    /** The language typed in before the current one, where [GlobeTap.LAST_USED] goes back to. */
    var previousLanguage: Language? by mutableStateOf(null)

    /** Whether the last key was the globe: taps in a row go on through the list rather than back. */
    private var globeTapsInARow by mutableStateOf(false)

    /** Whether the language picker sheet is open. */
    var languageSheetOpen: Boolean by mutableStateOf(false)

    /** Setting: which boards show the built-in globe key when two or more languages are on. */
    var globeKey: GlobeKey by mutableStateOf(GlobeKey.BOTH)

    /** Whether there is more than one language to tell apart or switch between. */
    val hasMultipleLanguages: Boolean get() = enabledLanguages.size > 1

    /** Whether the phone board shows the built-in globe key. */
    val phoneWithGlobe: Boolean get() = hasMultipleLanguages && globeKey.onPhone

    /** Whether the 60% board shows the built-in globe key; otherwise Meta takes its slot. */
    val wideWithGlobe: Boolean get() = hasMultipleLanguages && globeKey.onWide

    /** Whether at least one board shows the built-in globe key. */
    val withGlobe: Boolean get() = hasMultipleLanguages && globeKey != GlobeKey.OFF

    /** Setting: which side of the phone's bottom row the globe sits on. */
    var globeSide: GlobeSide by mutableStateOf(GlobeSide.LEFT)

    /** Setting: which board Bulgarian is typed on. */
    var bulgarianLayout: BulgarianLayout by mutableStateOf(BulgarianLayout.PHONETIC)

    /** The current language as its keys are laid out: Bulgarian's standard board when the setting asks for it. */
    private val keysLanguage: Language get() = Languages.resolve(language, bulgarianLayout)

    /** The marks the focused field keeps beside the space bar: `@` or `/` and `.` in an address field. */
    var fieldMarks: FieldMarks by mutableStateOf(FieldMarks.NONE)
        private set

    private data class PhoneLayoutKey(val language: Language, val withGlobe: Boolean, val numberRow: Boolean, val marks: FieldMarks, val globeSide: GlobeSide)

    private val layoutCache = HashMap<PhoneLayoutKey, KeyboardLayout>()
    private val wideLayoutCache = HashMap<Pair<Language, Boolean>, KeyboardLayout>()

    /** The phone layout for the current language, built once per language, layout, globe and its side, number row and field marks. */
    val phoneLayout: KeyboardLayout
        get() = PhoneLayoutKey(keysLanguage, phoneWithGlobe, numberRowShown, fieldMarks, globeSide).let { key ->
            layoutCache.getOrPut(key) { phoneLayout(key.language, key.withGlobe, key.numberRow, key.marks, key.globeSide) }
        }

    /** The 60% board for the current language, built the same way. */
    val wideLayout: KeyboardLayout
        get() = keysLanguage.let { keys -> wideLayoutCache.getOrPut(keys to wideWithGlobe) { wideLayout(keys, wideWithGlobe) } }

    /** The enabled languages in cycling order. */
    val enabledLanguageList: List<Language>
        get() = Languages.all.filter { it.tag in enabledLanguages }.ifEmpty { listOf(Languages.english) }

    fun switchLanguage(to: Language) {
        languageSheetOpen = false
        // Android echoes each switch back as a subtype change to the same language: that must not end a run of globe taps.
        if (to == language) return
        globeTapsInARow = false
        returnOnSpace = false
        previousLanguage = language
        language = to
        // The symbols and code pages are the same in every language, so a language picked there
        // is a request for its letters.
        layer = LayerId.LETTERS
        // A language change types nothing: a space owed after the last word is still owed, so a
        // word in the new language does not join it.
        val owed = phantomEnd
        clearCandidates()
        phantomEnd = owed
        onLanguageChanged?.invoke(to)
    }

    /** Sets the language without reporting it back: for restoring the persisted choice or a system subtype change. */
    fun restoreLanguage(to: Language) {
        language = to
    }

    /**
     * The globe tap. With Last used, as on an iPhone, a first tap goes back to the language used
     * before, and taps in a row after it go on through the list, all the way round; with Next
     * language, as on Gboard, every tap goes on. With no language to go back to (the first
     * switch, or it was switched off) a first tap goes on too.
     */
    fun nextLanguage() {
        switchLanguage(globeTarget())
        globeTapsInARow = true
    }

    /** Where a globe tap goes now, by [nextLanguage]'s rule; what TalkBack names the globe. */
    fun globeTarget(): Language =
        previousLanguage?.takeIf { globeTap == GlobeTap.LAST_USED && !globeTapsInARow && it.tag in enabledLanguages && it != language }
            ?: Languages.next(language, enabledLanguages)

    var shift: Latch by mutableStateOf(Latch())
        private set

    /**
     * The field wants a capital at the cursor (a sentence starts) and Shift is idle: the next
     * letter goes in uppercase. Letters only — never a digit's shifted symbol, a combination or an
     * Fn meaning — so it is kept apart from [shift] and [shiftActive].
     */
    var autoCapital: Boolean by mutableStateOf(false)
        private set

    /** Setting: a capital at the start of a sentence, in fields that ask for one. */
    var autoCapitalize: Boolean = true
        set(value) {
            if (field == value) return
            field = value
            refreshAutoCapital()
        }

    /** The capitalization the focused field asks for ([capsModesOf]); 0 asks for none. */
    private var capsModes = 0

    /**
     * When a Shift tap cancelled the automatic capital: a second quick tap locks caps, and until
     * the next key goes out the field is not asked again (the app's report of the previous key's
     * cursor move can arrive after the tap and would bring the capital back).
     */
    private var autoCancelledAtMs: Long? = null

    /** Ctrl, Alt, Shift, Meta, Fn: armed, locked or held. Survives layer switches. */
    var modifiers: Modifiers
        get() = modifierState
        private set(value) {
            modifierState = value
            // The one place they change, so a modifier let go anywhere goes up in the field too.
            dispatcher.heldMeta = value.heldMetaState()
        }
    private var modifierState by mutableStateOf(Modifiers())

    /** Whether the modifier strip shows above the layers. */
    var developerMode: Boolean by mutableStateOf(false)
        private set

    /** Setting: the digits across the top of the phone letters page. */
    var numberRow: Boolean by mutableStateOf(false)

    /**
     * The number row shows where it is switched on, and in every password and number field
     * regardless: a number, phone or date field opens on the letters page with the digits on top,
     * rather than on a page of its own.
     */
    val numberRowShown: Boolean get() = numberRow || passwordField || fieldKind == FieldKind.NUMBER

    /** The editor action Enter performs, or null when Enter should be a real key. */
    var editorActionId: Int? by mutableStateOf(null)
        private set

    /** True while space is held and the finger moves the cursor. Keys hide their labels. */
    var trackpad: Boolean by mutableStateOf(false)
        private set

    /** What kind of field has focus; drives the opening layer, previews and Enter's icon. */
    var fieldKind: FieldKind by mutableStateOf(FieldKind.TEXT)
        private set

    /** A field with no input type at all: a terminal. Ctrl+C there must stay a key event. */
    val terminalField: Boolean get() = fieldKind == FieldKind.TERMINAL

    /** Password fields get no press preview and no accent popups. */
    val passwordField: Boolean get() = fieldKind == FieldKind.PASSWORD

    val enterIcon: KeyIcon get() = enterIconFor(editorActionId)

    /** Setting: Ctrl+A/C/V/X become the editor's own actions in ordinary text fields. */
    var editingShortcutsInTextFields: Boolean = true

    private var trackpadGesture: TrackpadGesture? = null

    /** Hide and language switching belong to the service; it plugs in here. */
    var systemActions: SystemActions? = null

    /** The glide engine, once the service has loaded the word list; null until then. */
    var glideEngine: GlideEngine? by mutableStateOf(null)

    /** The scope classification runs in; the service's lifecycle scope. */
    var scope: CoroutineScope? = null

    /** Setting: glide typing on the letters layer. */
    var glideEnabled: Boolean by mutableStateOf(true)

    /**
     * Whether a finger on the letters may glide right now: in a plain text field only, as the
     * field report says. A number field opens on the letters too, and a word glided into a
     * phone number is never what was meant.
     */
    val glideAvailable: Boolean
        get() = glideEnabled && glideEngine != null && fieldKind == FieldKind.TEXT && !modifiers.anyActive && !trackpad

    /** Setting: which buttons sit on the left and right sides of the top toolbar. */
    var toolbar: ToolbarLayout by mutableStateOf(ToolbarLayout.DEFAULT)

    /** Whether an enabled keyboard offers a voice mode to hand off to; the service checks per field. */
    var voiceAvailable: Boolean by mutableStateOf(false)

    /** Whether the focused field may offer the mic: not a password, not an app that asked for none. */
    private var fieldAllowsMic: Boolean by mutableStateOf(true)

    /**
     * A restart: focus moved to another field of the same screen (or the app restarted input), and
     * onStartInput is skipped. Everything onStartInput reads from the field is read again here,
     * and the strip's words go: they were the last field's, and a password field reached from a
     * text field kept showing them. Only the words: an app can restart input without the user
     * leaving the field, and the correction's undo, the pick's space and the glide's undo each
     * check that the text still ends as they left it before they act.
     */
    fun onRestartInput(info: EditorInfo?) {
        // A shared Compose host may report an unknown field ID for multiple editors.
        if (info == null || info.fieldId <= 0 || info.fieldId != lastFieldId ||
            info.packageName != fieldPackage || info.inputType != fieldInputType ||
            !dispatcher.matchesCursor(info.initialSelStart, info.initialSelEnd)) returnOnSpace = false
        lastFieldId = info?.fieldId
        startsAndRestarts++
        dispatcher.liftModifiers()
        dispatcher.resetCursor(info?.initialSelStart ?: -1, info?.initialSelEnd ?: -1)
        updateFieldKind(info)
        updateFieldMic(info)
        updateFieldSuggestions(info)
        candidates = null
        candidatesCollapsed = false
        dispatcher.fieldEntered(fieldPackage)
    }

    /**
     * What kind of field this is, which decides the number row in a password field among other
     * things. A restart re-reads it too, or a text field reached from a password field on the
     * same screen keeps the password's digits. The page stays where the user left it.
     */
    fun updateFieldKind(info: EditorInfo?) {
        fieldKind = info?.let { fieldKindOf(it.inputType) } ?: FieldKind.TEXT
        dispatcher.terminal = terminalField
        fieldMarks = info?.let { fieldMarksOf(it.inputType) } ?: FieldMarks.NONE
    }

    /**
     * Reads whether [info]'s field may offer the mic. The service calls it on a restart too: moving
     * between fields of one Compose screen restarts input without a new start, and a password field
     * reached that way must not keep the text field's mic.
     */
    fun updateFieldMic(info: EditorInfo?) {
        fieldAllowsMic = info?.let { micAllowed(it.inputType, it.privateImeOptions) } ?: true
    }

    /** Whether the strip shows the mic now. */
    val showVoiceKey: Boolean
        get() = ToolbarButtonId.VOICE in toolbar && voiceAvailable && fieldAllowsMic

    /** The candidate engine for the current language, once the service has loaded its word list. */
    var candidateEngine: Candidates? by mutableStateOf(null)

    /** Setting: word candidates in the toolbar while typing. */
    var suggestionsEnabled: Boolean by mutableStateOf(true)

    /** Setting: a separator applies the strip's correction. */
    var autoCorrect: Boolean by mutableStateOf(true)

    /** Whether the field's input type lets candidates be read and shown. */
    private var fieldAllowsSuggestions = true

    /**
     * Whether the field lets the keyboard learn from what is typed in it: an incognito tab sets
     * IME_FLAG_NO_PERSONALIZED_LEARNING, and then the strip never offers to keep a word.
     */
    private var fieldAllowsLearning = true

    /** Setting: a quick second Space after a word types ". ", as on the iPhone. */
    var doubleSpacePeriod: Boolean = true

    /** When the last key, if it was Space, went out ([clock]); any other key clears it. */
    private var lastSpaceAt: Long? = null

    /**
     * The focused field's input type, kept so the rule can be applied again when the stored answer
     * for this app arrives — it is read asynchronously — and when the user flips the row mid-field.
     * Null is a field that gave no [EditorInfo], which has always been allowed to suggest.
     */
    private var fieldInputType: Int? = null

    /** Whether the user has allowed this app to suggest though its fields ask for none. */
    var suggestInApp: Boolean by mutableStateOf(false)
        private set

    /** Whether this field's app asked for no suggestions and nothing else is in the way. */
    private var fieldOverridable: Boolean by mutableStateOf(false)

    /**
     * Whether the gear sheet offers its row: allowing the app must change something here, and
     * suggestions must be on at all — with the setting off, the row would promise what the
     * keyboard would not then do.
     */
    val suggestInAppOffered: Boolean get() = fieldOverridable && suggestionsEnabled

    /** Whether the word before the cursor may be read and candidates shown right now. */
    val suggestionsAvailable: Boolean
        get() = suggestionsEnabled && candidateEngine != null && fieldAllowsSuggestions && !modifiers.anyMetaActive && !trackpad && !passwordTyped &&
            runningMacro == null

    /**
     * A filled password was just typed into this field: nothing is read back from it for the strip
     * until the user presses a key or leaves the field, whatever kind of field it is.
     */
    private var passwordTyped = false

    /** What the strip shows: candidates for the word being typed, or the alternatives of the last glide. */
    var candidates: WordCandidates? by mutableStateOf(null)
        private set

    /**
     * A word the user kept as typed by tapping it in the strip, which the list does not know: the
     * strip offers to add it to their words until the next key, glide or field. Only from that
     * tap, only where candidates may be shown (never a password field), and never in a field that
     * asks for no personalized learning (an incognito tab).
     * A word the user blocked is not in the list either, so it is offered too: tapping the offer
     * is the user taking the block back, as adding it on the Custom words screen would be.
     */
    var wordToAdd: String? by mutableStateOf(null)
        private set

    /**
     * Called with the current language's tag and [wordToAdd] when the user taps the offer; the
     * service stores it. The tag is the language the word was typed in: a language change drops
     * the offer.
     */
    var onAddWord: ((language: String, word: String) -> Unit)? = null

    /**
     * [word] as a word to keep: lowercase when only its first letter is a capital, which a field's
     * auto-capital or a sentence start puts there (AOSP's keyboard saves it so too), because a
     * capitalised custom word is known only when typed with its capital. Kubectl -> kubectl, but
     * GitHub and NASA stay as typed.
     */
    private fun asTyped(word: String): String {
        val rest = word.drop(1)
        return if (word.first().isUpperCase() && rest.none { it.isUpperCase() }) word.lowercase() else word
    }

    /** The strip's offer was tapped: add the word to the user's own words. */
    fun addWord() {
        val word = wordToAdd ?: return
        wordToAdd = null
        onAddWord?.invoke(language.tag, word)
    }

    /** The chevron folded the strip away; the next key brings it back. */
    var candidatesCollapsed: Boolean by mutableStateOf(false)
        private set

    /**
     * Whether the phone strip shows its settings, passwords and macros buttons rather than the
     * chevron that opens them. It opens on a tap and stays open across fields; hiding the keyboard
     * folds it again. The wide board ignores it and always shows them.
     */
    var toolbarExpanded: Boolean by mutableStateOf(false)
        private set

    /** Setting: whether the phone strip folds its buttons at all; off keeps them always in sight. */
    var foldToolbar: Boolean by mutableStateOf(true)

    /**
     * The same setting as the screens show it, "Always show toolbar buttons": on means no folding.
     * Both the settings screen and the gear sheet read it here, so the flip is written once.
     */
    val toolbarAlwaysShown: Boolean
        get() = !foldToolbar

    /** Whether the strip may fold its buttons: on the phone board, while the setting allows it. */
    fun toolbarFolds(wide: Boolean): Boolean = foldToolbar && !wide

    /** The strip's chevron: show its buttons until the keyboard hides. */
    fun expandToolbar() {
        toolbarExpanded = true
    }

    /** The keyboard went away: the next time it shows, the strip is folded and offers nothing to add. */
    fun onKeyboardHidden() {
        toolbarExpanded = false
        emojiBalloonOpen = false
        emoticonBalloonOpen = false
        returnOnSpace = false
        wordToAdd = null
        dispatcher.fieldLeft(fieldPackage)
    }

    private var lastGlideWord: String? = null
    private var lastGlideCommit: String? = null

    /** The correction the last separator applied, so one backspace right after can take it back. */
    private var lastAutocorrect: Autocorrect? = null

    private data class Autocorrect(val typed: String, val correction: String, val separator: String)

    /**
     * A phantom space after a picked or glided word, as AOSP's keyboard keeps one: owed, not
     * typed, so the field never ends with a space the user did not type. The next letter or digit
     * types it first; a mark that ends a word (`. , ! ? ; : … ) ] }`) lands against the word and
     * keeps it owed; an apostrophe goes on with the word (John's); Space, Enter, Backspace and any
     * other key settle it. The value is what the field ended with when the space was owed: once
     * the text no longer ends with it (the cursor moved), nothing is owed.
     */
    private var phantomEnd: String? = null

    /**
     * Words whose correction the user refused in this field (lowercased): an undone correction,
     * or the typed word tapped in the strip. Only a new field forgets them, never a read of the
     * field: some apps answer from a copy that lags our own edits, and a single stale read used
     * to drop the refusal so the next space corrected the word again. Memory only.
     */
    private val declined = LinkedHashSet<String>()

    private fun decline(word: String) {
        declined.remove(word.lowercase())
        declined.add(word.lowercase())
        if (declined.size > MAX_DECLINED) declined.remove(declined.first())
    }

    private fun isDeclined(word: String): Boolean = word.lowercase() in declined

    /** The password manager's chips for the current field, pinned first. */
    var suggestions: List<net.matasar.keyboard.autofill.SuggestionEntry> by mutableStateOf(emptyList())

    /** Whether the key button's sheet is open. */
    var managerSheetOpen: Boolean by mutableStateOf(false)

    /** Whether the macro sheet is open. */
    var macroSheetOpen: Boolean by mutableStateOf(false)

    /** Whether the gear's sheet (developer mode, settings) is open. */
    var settingsSheetOpen: Boolean by mutableStateOf(false)

    /** Whether the emoji balloon anchored to the toolbar's emoji button is open. */
    var emojiBalloonOpen: Boolean by mutableStateOf(false)

    /** Whether the plain-text smiles balloon anchored to the toolbar's text smiles button is open. */
    var emoticonBalloonOpen: Boolean by mutableStateOf(false)

    /** Last selected category in the plain-text smiles balloon, persisted in [Prefs]. */
    var emoticonCategory: String by mutableStateOf(Emoticons.DEFAULT_CATEGORY)

    /** The id of the macro playing now, for the sheet's Stop; null when none is. */
    var runningMacro: String? by mutableStateOf(null)
        private set

    private var macroJob: Job? = null

    /** The app the running macro was started in; a field in another app stops it. */
    private var macroPackage: String? = null

    /** Whether the running macro types random keys or a secret text, so a field it moves into is not read back either. */
    private var macroTypesSecrets = false

    /** The app of the focused field, as the last [onStartInput] reported it. */
    private var fieldPackage: String? = null
    private var lastFieldId: Int? = null

    /** Counts the fields started, so a macro can wait for the next one after a Tab. */
    private val fieldStarts = MutableStateFlow(0)

    /** Counts every start and restart of a field, so a key held into another field stops repeating. */
    private var startsAndRestarts = 0

    /** [startsAndRestarts] when the repeating key now held went down. */
    private var repeatField = 0

    /** The id of the held key that has repeated since it went down, until its finger lifts. */
    private var repeatedKey: String? = null

    /** A macro pressed Tab or Enter and is waiting for the app to move focus: the old field finishing is expected. */
    private var awaitingFocusMove = false

    /** The clipboard's text for a macro's paste block; the service plugs it in. */
    var clipboardText: () -> String? = { null }

    /** Puts a macro's copy on the clipboard, marked sensitive when asked; the service plugs it in. */
    var copyToClipboard: (text: String, sensitive: Boolean) -> Unit = { _, _ -> }

    /** Where a run's random keys come from: a fresh SecureRandom per run. Tests seed it. */
    internal var macroRandom: () -> Random = { SecureRandom().asKotlinRandom() }

    /** Modifiers whose hold was used by another key, so the release must not count as a tap. */
    private val usedHolds = mutableSetOf<ModifierKey>()

    /** Held modifiers whose long press wants to lock them; decided when the finger lifts. */
    private val pendingLocks = mutableSetOf<ModifierKey>()

    /**
     * Modifier keys pressed while Fn gave them another meaning (Alt as Meta), by key id: the
     * release and the tap that follow the press go to the same modifier, though Fn is spent by then.
     */
    private val pressedAs = mutableMapOf<String, ModifierKey>()

    /** Shift is on, by the latch or the strip's modifier: the key would type its shifted symbol. */
    val shiftActive: Boolean get() = shift.active || modifiers.isActive(ModifierKey.SHIFT)

    private val fnActive: Boolean get() = modifiers.isActive(ModifierKey.FN)

    /** A letter tapped now goes in uppercase: Shift, or the field's capital outside a combination. */
    private val letterUpper: Boolean get() = letterUpper(shiftActive)

    private fun letterUpper(shift: Boolean): Boolean = shift || (autoCapital && !modifiers.anyMetaActive)

    /**
     * What a key shows right now, which is always what it would type if it were tapped. Shift
     * shows the shifted symbol (`1` reads `!`), Fn the key's Fn meaning (`1` reads `F1`, `х` reads
     * `[`, backspace reads `Del`) and Fn+Shift the shifted one of those (`{`). While a combination
     * modifier is active (Ctrl, Alt, Meta, or the strip's Shift, which all send a key event) a
     * letter shows the US letter of its slot, so a Cyrillic board reads Q W E R T Y and Ctrl+С is
     * visibly Ctrl+C.
     */
    fun displayLabel(key: Key): String = labelFor(key, shiftActive, fnActive)

    /** Whether Fn is what makes this key's glyph what it is: the key is filled as Fn's (visualFor), unless its own modifier is active. */
    fun fnLive(key: Key): Boolean = fnActive && labelFor(key, shift = shiftActive, fn = false) != displayLabel(key)

    /**
     * The shifted symbol printed in the key's corner, or null while it is the glyph (the key would
     * show it twice) or Fn has given the key another meaning (F1 under Fn or Fn+Shift: the symbol
     * cannot be typed from it).
     */
    fun shiftedLegend(key: Key): String? = key.shiftedLabel.takeUnless { it == displayLabel(key) || fnLive(key) }

    private fun labelFor(key: Key, shift: Boolean, fn: Boolean): String {
        // With English alone there is nothing to tell apart, so space stays blank. The key keeps
        // its label, which is its id and what TalkBack reads.
        if (key.action == KeyAction.Space && !hasMultipleLanguages) return ""
        if (modifiers.anyMetaActive && key.action is KeyAction.Letter && key.slot != null) return key.slot.uppercase()
        fnLabel(key, shift, fn)?.let { return it }
        return when (val action = key.action) {
            is KeyAction.Letter -> if (letterUpper(shift)) action.upper else action.lower
            is KeyAction.Text -> if (shift && action.shifted != null) action.shifted else key.label
            else -> key.label
        }
    }

    /** What Fn makes of a key, or null when Fn leaves it alone. */
    private fun fnLabel(key: Key, shift: Boolean, fn: Boolean): String? {
        if (!fn) return null
        val action = key.fnAction
        if (action is KeyAction.Text) return if (shift && action.shifted != null) action.shifted else action.text
        return key.fnLegend
    }

    /** An icon steps aside while Fn is active and the key's Fn meaning has a name of its own. */
    fun showsIcon(key: Key): Boolean = fnLabel(key, shiftActive, fnActive) == null

    fun onStartInput(info: EditorInfo?) {
        returnOnSpace = false
        dispatcher.fieldLeft(fieldPackage)
        fieldPackage = info?.packageName
        lastFieldId = info?.fieldId
        // A macro follows its own Tab into the next field of the same app, never into another app.
        if (macroJob != null && fieldPackage != macroPackage) stopMacro()
        fieldStarts.value++
        startsAndRestarts++
        dispatcher.resetCursor(info?.initialSelStart ?: -1, info?.initialSelEnd ?: -1)
        updateFieldKind(info)
        layer = LayerId.LETTERS
        shift = Latch()
        lastSpaceAt = null
        globeTapsInARow = false
        modifiers = Modifiers()
        usedHolds.clear()
        pendingLocks.clear()
        pressedAs.clear()
        editorActionId = info?.let { editorActionFor(it.imeOptions, it.inputType) }
        // A new field, so the previous app's answer does not carry: the service restores this
        // one's a moment later, and until it does the app's own request stands.
        suggestInApp = false
        updateFieldSuggestions(info)
        updateFieldMic(info)
        capsModes = info?.let { capsModesOf(it.inputType) } ?: 0
        autoCancelledAtMs = null
        suggestions = emptyList()
        managerSheetOpen = false
        macroSheetOpen = false
        settingsSheetOpen = false
        emojiBalloonOpen = false
        emoticonBalloonOpen = false
        languageSheetOpen = false
        clearCandidates()
        declined.clear()
        refreshAutoCapital()
        if (macroJob != null && macroTypesSecrets) passwordTyped = true
        dispatcher.fieldEntered(fieldPackage)
    }

    fun onFinishInput() {
        returnOnSpace = false
        dispatcher.fieldLeft(fieldPackage)
        // A macro never plays on into another field, unless it moved there itself with Tab or Enter.
        if (!awaitingFocusMove) stopMacro()
        passwordTyped = false
        capsModes = 0
        autoCapital = false
        autoCancelledAtMs = null
        shift = Latch()
        modifiers = Modifiers()
        usedHolds.clear()
        pendingLocks.clear()
        pressedAs.clear()
        endTrackpad()
        suggestions = emptyList()
        managerSheetOpen = false
        macroSheetOpen = false
        settingsSheetOpen = false
        emojiBalloonOpen = false
        emoticonBalloonOpen = false
        // No field at all: TYPE_NULL, which no override reaches, so a stored answer landing late
        // cannot turn the strip back on after the field has gone.
        fieldInputType = InputType.TYPE_NULL
        suggestInApp = false
        fieldOverridable = false
        fieldAllowsSuggestions = false
        clearCandidates()
        declined.clear()
    }

    // The toolbar's three sheets share the space under it: opening one closes the others.

    fun toggleManagerSheet() {
        val open = !managerSheetOpen
        closeToolbarSheets()
        managerSheetOpen = open
    }

    fun toggleMacroSheet() {
        val open = !macroSheetOpen
        closeToolbarSheets()
        macroSheetOpen = open
    }

    fun toggleSettingsSheet() {
        val open = !settingsSheetOpen
        closeToolbarSheets()
        settingsSheetOpen = open
    }

    fun toggleEmojiBalloon() {
        val open = !emojiBalloonOpen
        closeToolbarSheets()
        emojiBalloonOpen = open
    }

    fun toggleEmoticonBalloon() {
        val open = !emoticonBalloonOpen
        closeToolbarSheets()
        emoticonBalloonOpen = open
    }

    private fun closeToolbarSheets() {
        managerSheetOpen = false
        macroSheetOpen = false
        settingsSheetOpen = false
        emojiBalloonOpen = false
        emoticonBalloonOpen = false
    }

    /**
     * Plays [macro] into the field; one at a time, a new one replaces a running one. What it types
     * feeds no candidates, and after random keys or a secret text nothing is read back, as after a filled password.
     */
    fun runMacro(macro: Macro) {
        val scope = scope ?: return
        stopMacro()
        macroSheetOpen = false
        clearCandidates()
        val runner = MacroRunner(dispatcher, clipboardText, macroRandom, awaitFocusMove = ::awaitFocusMove, copyToClipboard = copyToClipboard)
        runningMacro = macro.id
        macroPackage = fieldPackage
        macroTypesSecrets = macro.typesSecrets()
        if (macroTypesSecrets) passwordTyped = true
        val job = scope.launch(main ?: Dispatchers.Main.immediate) {
            try {
                runner.run(macro) { MacroField(terminal = terminalField, editingShortcuts = editingShortcutsInTextFields, password = passwordField) }
            } catch (_: MacroTooLong) {
                // The editor warns about it; the keyboard plays nothing.
            }
        }
        macroJob = job
        job.invokeOnCompletion {
            if (macroJob === job) {
                macroJob = null
                runningMacro = null
                refreshAutoCapital()
            }
        }
    }

    fun stopMacro() {
        macroJob?.cancel()
        macroJob = null
        runningMacro = null
        awaitingFocusMove = false
    }

    /** Waits until the app starts another field, or [FOCUS_MOVE_TIMEOUT_MS] pass when the key moved nothing. */
    private suspend fun awaitFocusMove() {
        val before = fieldStarts.value
        awaitingFocusMove = true
        try {
            withTimeoutOrNull(FOCUS_MOVE_TIMEOUT_MS) { fieldStarts.first { it != before } }
        } finally {
            awaitingFocusMove = false
        }
    }

    /** Flips developer mode from the gear's sheet and closes it, so the strip shows at once. */
    fun toggleDeveloperMode() {
        developerMode = !developerMode
        settingsSheetOpen = false
    }

    /** Restores the remembered developer mode for the app that just got focus. */
    fun restoreDeveloperMode(on: Boolean) {
        developerMode = on
    }

    /**
     * Re-reads what the field says about suggestions. Called for a new field and again when one
     * restarts, because a restart skips [onStartInput] and would otherwise leave this per-field
     * state describing the field before it.
     */
    fun updateFieldSuggestions(info: EditorInfo?) {
        fieldInputType = info?.inputType
        fieldAllowsLearning = info?.let { it.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING == 0 } ?: true
        fieldOverridable = info?.let { noSuggestionsOverridable(it.inputType) } ?: false
        applySuggestionRules()
    }

    /** Restores the remembered answer for the app that just got focus, as developer mode's is. */
    fun restoreSuggestInApp(on: Boolean) {
        suggestInApp = on
        applySuggestionRules()
    }

    /** The gear sheet's row: the digits come and go at once, and the sheet closes as Developer mode's does. */
    fun toggleNumberRow() {
        numberRow = !numberRow
        settingsSheetOpen = false
    }

    /**
     * The gear sheet's row: this app may suggest though it asked not to. It takes effect in the
     * field that is open, not only at the next one, and the sheet closes as Developer mode's does.
     */
    fun toggleSuggestInApp() {
        suggestInApp = !suggestInApp
        applySuggestionRules()
        // Turned off, the words already on the strip would stay there until the next key, in a
        // field whose app asked for none and where the user has just agreed.
        if (!fieldAllowsSuggestions) clearCandidates()
        settingsSheetOpen = false
    }

    private fun applySuggestionRules() {
        fieldAllowsSuggestions = fieldInputType?.let { suggestionsAllowed(it, suggestInApp) } ?: true
    }

    /** Setting: whether a second quick tap locks a modifier or shift. */
    var doubleTapLock: Boolean = true

    private val doubleTapWindowMs: Long get() = if (doubleTapLock) Latch.DOUBLE_TAP_WINDOW_MS else 0L

    fun onKey(key: Key) {
        if (key.action == KeyAction.Enter) returnOnSpace = false
        if (key.action == KeyAction.Backspace) returnOnSpace = canReturnOnSpace()
        if (key.action != KeyAction.SwitchLanguage) globeTapsInARow = false
        wordToAdd = null
        passwordTyped = false
        candidatesCollapsed = false
        val undo = lastAutocorrect
        lastAutocorrect = null
        // Read before anything clears it; checked against the field only now, at the key, because
        // some apps answer a read made right after our own commit from a copy that lags it.
        val owed = phantomEnd?.takeIf { !modifiers.anyActive && dispatcher.textEndsWith(it) }
        phantomEnd = null
        val glidedWord = lastGlideWord
        val glideCommit = lastGlideCommit
        if (glidedWord != null) clearCandidates()
        if (glidedWord != null && key.action == KeyAction.Backspace && !modifiers.anyActive) {
            undoGlide(glideCommit ?: glidedWord)
            refreshAutoCapital()
            return
        }
        if (undo != null && key.action == KeyAction.Backspace && !modifiers.anyActive) {
            undoAutocorrect(undo)
            refreshAutoCapital()
            return
        }
        if (key.action != KeyAction.Space) lastSpaceAt = null
        if (owed != null) {
            settlePhantomSpace(key, owed)
            return
        }
        val fnAction = key.fnAction
        val pressedModifier = pressedAs.remove(key.id)
        when {
            pressedModifier != null -> perform(key, KeyAction.Modifier(pressedModifier))
            modifiers.isActive(ModifierKey.FN) && fnAction is KeyAction.Modifier -> {
                // A click with no press before it (TalkBack): Fn is spent on the meaning here.
                spendFn()
                perform(key, fnAction)
            }
            modifiers.isActive(ModifierKey.FN) && fnAction != null -> perform(key, fnAction)
            else -> perform(key, key.action)
        }
        // A combination modifier or the trackpad takes the strip away; the chip has the toolbar then.
        if (modifiers.anyMetaActive || trackpad) candidates = null
    }

    private fun perform(key: Key, action: KeyAction) {
        when (action) {
            is KeyAction.Letter -> {
                val text = if (letterUpper) action.upper else action.lower
                if (modifiers.anyMetaActive) sendCombo(text, key) else { dispatcher.commitText(text); refreshCandidates() }
                afterKey()
            }
            is KeyAction.Text -> {
                val text = if (shiftActive && action.shifted != null) action.shifted else action.text
                returnOnSpace = canReturnOnSpace()
                when {
                    modifiers.anyMetaActive -> sendCombo(text, key)
                    text in SEPARATORS -> commitSeparator(text)
                    else -> { dispatcher.commitText(text); if (text.any { it.isLetter() }) refreshCandidates() else candidates = null }
                }
                afterKey()
            }
            KeyAction.CapsLock -> {
                shift = if (shift.state == LatchState.LOCKED) Latch() else shift.longPress()
                refreshAutoCapital()
            }
            KeyAction.Space -> {
                val previous = lastSpaceAt
                val shouldReturn = returnOnSpace
                lastSpaceAt = null
                returnOnSpace = false
                when {
                    modifiers.anyMetaActive -> sendCombo(" ", key)
                    periodShortcut(previous) -> { dispatcher.replaceWordBeforeCursor(" ", ". "); candidates = null }
                    else -> {
                        commitSeparator(" ")
                        lastSpaceAt = clock()
                        if (shouldReturn && canReturnOnSpace()) layer = LayerId.LETTERS
                    }
                }
                afterKey()
            }
            KeyAction.Backspace -> {
                when {
                    modifiers.isActive(ModifierKey.FN) -> dispatcher.forwardDelete()
                    modifiers.anyMetaActive -> dispatcher.sendKey(KeyEvent.KEYCODE_DEL, modifiers.metaState())
                    else -> { dispatcher.backspace(); refreshCandidates() }
                }
                afterKey()
            }
            KeyAction.Enter -> {
                if (modifiers.anyMetaActive) dispatcher.sendKey(KeyEvent.KEYCODE_ENTER, modifiers.metaState())
                else dispatcher.enter(editorActionId)
                candidates = null
                afterKey()
            }
            KeyAction.Shift -> onShiftTap()
            is KeyAction.SwitchLayer -> {
                returnOnSpace = false
                layer = action.layer
            }
            is KeyAction.KeyCode -> {
                returnOnSpace = false
                val code = if (modifiers.isActive(ModifierKey.FN) && action.fnKeyCode != null) action.fnKeyCode else action.keyCode
                dispatcher.sendKey(code, modifiers.metaState())
                candidates = null
                afterKey()
            }
            is KeyAction.Modifier -> onModifierTap(action.modifier)
            KeyAction.HideKeyboard -> systemActions?.hideKeyboard()
            // With two or more languages enabled, a switch always cycles our own languages; with one, it goes to the system switcher.
            KeyAction.SwitchLanguage -> {
                if (hasMultipleLanguages) nextLanguage() else systemActions?.switchToNextInputMethod()
                afterKey()
            }
        }
    }

    /**
     * A character with Ctrl/Alt/Shift/Meta active. Ctrl+A/C/V/X in an ordinary text field go
     * through the editor's own actions; everything else is a key event with meta state.
     */
    private fun sendCombo(text: String, key: Key) {
        returnOnSpace = false
        // A letter sends the key of the slot it sits in: Ctrl+С on a Cyrillic board is Ctrl+C.
        val physical = key.slot?.let { if (shiftActive) it.uppercase() else it.toString() } ?: text
        val onlyCtrl = modifiers.active.filter { it != ModifierKey.FN } == listOf(ModifierKey.CTRL)
        if (onlyCtrl && editingShortcutsInTextFields && !terminalField) {
            EditingAction.forLetter(physical)?.let { action ->
                if (dispatcher.sendEditingAction(action)) return
            }
        }
        val stroke: KeyStroke = keyStrokeFor(physical) ?: keyStrokeFor(text) ?: keyStrokeFor(key.label) ?: return
        // A letter on a punctuation slot (ї on `]`) has no shifted twin to look up; Shift+Ctrl+ї is still Shift+Ctrl+].
        val shiftedSlot = shiftActive && key.slot?.isLetter() == false
        val meta = if (shiftedSlot) modifiers.metaState() or KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON else modifiers.metaState()
        dispatcher.sendCombo(stroke, meta)
    }

    /** A key went out: one-shot shift and modifiers release; held ones remember they were used. */
    private fun afterKey() {
        if (modifiers.held.isNotEmpty()) usedHolds += modifiers.held
        shift = shift.consume()
        modifiers = modifiers.consume()
        autoCancelledAtMs = null
        refreshAutoCapital()
    }

    /**
     * Shift tapped. On an automatic capital the tap cancels it, as on a phone keyboard, and a
     * second quick tap locks caps the way a double tap does from idle.
     */
    private fun onShiftTap() {
        val now = clock()
        val cancelledAt = autoCancelledAtMs
        autoCancelledAtMs = null
        when {
            autoCapital -> {
                autoCapital = false
                autoCancelledAtMs = now
            }
            cancelledAt != null && shift.state == LatchState.IDLE && now - cancelledAt <= doubleTapWindowMs ->
                shift = Latch(LatchState.LOCKED, now)
            else -> shift = shift.tap(now, doubleTapWindowMs)
        }
    }

    /**
     * Asks the field whether the next letter should be a capital. Only when it could matter: the
     * setting is on, the field asks for capitals, Shift is idle and did not just cancel one, and no
     * combination or trackpad gesture is under way; otherwise the field is not asked at all.
     */
    private fun refreshAutoCapital() {
        autoCapital = autoCapitalize && capsModes != 0 && autoCancelledAtMs == null && shift.state == LatchState.IDLE &&
            !modifiers.anyMetaActive && !trackpad && dispatcher.capitalAtCursor(capsModes, spaceAfter = phantomEnd != null)
    }

    private fun onModifierTap(modifier: ModifierKey) {
        if (usedHolds.remove(modifier)) return
        when {
            !pressedAlone(modifier) -> modifiers = modifiers.tap(modifier, clock(), doubleTapWindowMs)
            modifiers.isActive(modifier) -> modifiers = modifiers.release(modifier)
            // With Ctrl, Alt or Shift on, Meta joins the combination being built.
            modifiers.anyMetaActive -> modifiers = modifiers.arm(modifier)
            else -> dispatcher.pressMetaAlone()
        }
        refreshAutoCapital()
    }

    /**
     * Whether a tap on [modifier] presses it by itself, so that only a long press turns it on, for
     * one key: Meta in a terminal field, where a remote desktop opens its Start menu with it.
     */
    private fun pressedAlone(modifier: ModifierKey): Boolean = modifier == ModifierKey.META && terminalField

    /** The modifier [key] stands for right now: its Fn meaning while Fn is active (Alt is Meta then), else its own. */
    fun modifierFor(key: Key): ModifierKey? {
        val viaFn = (key.fnAction as? KeyAction.Modifier)?.modifier?.takeIf { modifiers.isActive(ModifierKey.FN) }
        return viaFn ?: (key.action as? KeyAction.Modifier)?.modifier
    }

    /**
     * Fn went into a modifier's Fn meaning (Alt as Meta), so it is used up: a one-shot or held Fn
     * lets go, or the next key would take its Fn meaning too (Meta+F1 for Meta+1). A locked Fn
     * stays locked: that was asked for.
     */
    private fun spendFn() {
        if (ModifierKey.FN in modifiers.held) {
            modifiers = modifiers.releaseHold(ModifierKey.FN)
            usedHolds += ModifierKey.FN
        }
        modifiers = modifiers.consume(ModifierKey.FN)
    }

    /** A finger lands on a modifier: it is held until the finger lifts (chording). */
    fun onModifierPressStart(key: Key) {
        val modifier = modifierFor(key) ?: return
        if (modifier != (key.action as? KeyAction.Modifier)?.modifier) {
            pressedAs[key.id] = modifier
            spendFn()
        } else {
            pressedAs.remove(key.id)
        }
        modifiers = modifiers.hold(modifier)
        refreshAutoCapital()
    }

    /**
     * The finger lifts. After a short press the gesture's tap follows (ignored if another key
     * used the hold). After a long press no tap follows: lock now, unless the hold was a chord.
     */
    fun onModifierPressEnd(key: Key) {
        val modifier = pressedAs[key.id] ?: (key.action as? KeyAction.Modifier)?.modifier ?: return
        modifiers = modifiers.releaseHold(modifier)
        if (pendingLocks.remove(modifier)) {
            val chorded = usedHolds.remove(modifier)
            if (!chorded) modifiers = longPressed(modifier)
            // No tap follows a long press to take the key's Fn meaning off the books.
            pressedAs.remove(key.id)
        }
        refreshAutoCapital()
    }

    private fun longPressed(modifier: ModifierKey): Modifiers =
        if (pressedAlone(modifier)) modifiers.arm(modifier) else modifiers.longPress(modifier)

    /** Whether [key] repeats while held down in the current modifier state. */
    fun repeats(key: Key): Boolean {
        if (key.action == KeyAction.Backspace) return true
        val action = if (fnActive && key.fnAction != null) key.fnAction else key.action
        val code = if (fnActive && action is KeyAction.KeyCode && action.fnKeyCode != null) {
            action.fnKeyCode
        } else {
            (action as? KeyAction.KeyCode)?.keyCode
        }
        if (code != null && code.isDpadArrow()) return true
        return key.repeats && !fnActive
    }

    /** A key that [repeats] went down: what it repeats belongs to the field it went down in. */
    fun onRepeatPressStart() {
        repeatField = startsAndRestarts
        repeatedKey = null
    }

    /**
     * Backspace or arrow held down: repeat one step per tick. False, with nothing done, once a
     * field has started or restarted under the finger: the repeat stops there rather than
     * deleting into a field the user never pressed in. Any restart counts, even one an app makes
     * on the same field, unlike AOSP's keyboard, which goes on unless the input type changed: a
     * move between fields of one Compose screen is a restart with the same type, and a hold that
     * stops early costs a second press where one that carries on deletes in the wrong field.
     */
    fun onKeyRepeat(key: Key): Boolean {
        if (repeatField != startsAndRestarts) return false
        if (key.action == KeyAction.Backspace) returnOnSpace = canReturnOnSpace()
        // As a tap does: Ctrl+Backspace held deletes a word per tick. Fn is the forward delete below.
        if (key.action == KeyAction.Backspace && modifiers.anyMetaActive && !fnActive) {
            dispatcher.sendKey(KeyEvent.KEYCODE_DEL, modifiers.metaState())
            noteRepeat(key)
            return true
        }
        if (key.action == KeyAction.Backspace) {
            if (fnActive) dispatcher.forwardDelete() else dispatcher.backspace()
            noteRepeat(key)
            return true
        }
        val action = if (fnActive && key.fnAction != null) key.fnAction else key.action
        if (action is KeyAction.KeyCode) {
            val code = if (fnActive && action.fnKeyCode != null) action.fnKeyCode else action.keyCode
            if (code.isDpadArrow()) {
                returnOnSpace = false
                dispatcher.sendKey(code, modifiers.metaState())
                candidates = null
                noteRepeat(key)
            }
        }
        return true
    }

    /**
     * [key] went out while held, so the press is one key to the modifiers, however many repeats it
     * makes. The ones held with it are a chord at once: their finger may lift before this one does.
     */
    private fun noteRepeat(key: Key) {
        repeatedKey = key.id
        usedHolds += modifiers.held
    }

    /**
     * The finger lifted off [key]. A key that repeated gets no tap, so what a tap does to the
     * modifiers is done here, once: an armed one lets go, a locked one stays.
     */
    fun onRepeatPressEnd(key: Key) {
        if (repeatedKey != key.id) return
        repeatedKey = null
        afterKey()
    }

    fun onKeyLongPress(key: Key) {
        when (val action = key.action) {
            KeyAction.SwitchLanguage -> languageSheetOpen = hasMultipleLanguages
            KeyAction.Shift -> {
                shift = shift.longPress()
                autoCancelledAtMs = null
                refreshAutoCapital()
            }
            // A held modifier waits for the finger to lift: the hold may still be a chord.
            is KeyAction.Modifier -> {
                val modifier = pressedAs[key.id] ?: action.modifier
                if (modifier in modifiers.held) pendingLocks += modifier
                else {
                    modifiers = longPressed(modifier)
                    refreshAutoCapital()
                }
            }
            else -> Unit
        }
    }

    /** A glide ended over the letter keys [keys]: classify off the main thread, then commit the best word. */
    fun onGlideEnd(path: List<GlidePoint>, keys: List<GlideKey>) {
        globeTapsInARow = false
        wordToAdd = null
        val engine = glideEngine ?: return
        val scope = scope ?: return
        if (!glideAvailable || path.size < 2) return
        val capitalize = letterUpper
        scope.launch(background) {
            engine.setLayout(keys)
            val words = engine.classify(path)
            withContext(main ?: Dispatchers.Main.immediate) { commitGlide(words, capitalize) }
        }
    }

    /**
     * Commits the best word and keeps the rest as alternatives. A space goes in front when the
     * text already there ends a word (typed text, or the word before and its phantom space), and
     * after it a phantom space is owed, as after a picked word: the next letter types it, a comma
     * lands against the word. A word glided in front of another one gets a real space after it,
     * or the two would join.
     */
    internal fun commitGlide(words: List<String>, capitalize: Boolean) {
        if (words.isEmpty()) return
        // Classification is asynchronous, so the field can have become another one since the
        // gesture: a word must not land in a password field, nor its text be read there.
        if (passwordField || terminalField) return
        val cased = words.map { if (capitalize) it.replaceFirstChar(Char::uppercase) else it }
        // A phantom space owed by the word before ends in a letter or a mark, so this finds it too.
        val before = if (dispatcher.needsSpaceBefore()) " " else ""
        phantomEnd = null
        var after = ""
        dispatcher.batch {
            dispatcher.commitText(before + cased.first())
            after = leavePhantomSpace(cased.first())
        }
        val committed = before + cased.first() + after
        lastGlideWord = cased.first()
        lastGlideCommit = committed
        lastAutocorrect = null
        candidates = WordCandidates(cased.first(), cased.take(Candidates.MAX_WORDS))
        shift = shift.consume()
        refreshAutoCapital()
    }

    /**
     * The user tapped a word in the strip: after a glide it swaps the glided word (and the
     * alternatives stay, and the phantom space moves to the new word); while typing it replaces
     * the word being typed and owes a phantom space after it (see [leavePhantomSpace]). The typed
     * word itself is already in the field, so tapping it keeps it, and the field corrects it no
     * more.
     */
    fun pickCandidate(word: String) {
        val current = candidates ?: return
        val glided = lastGlideWord
        val glideCommit = lastGlideCommit
        if (glided != null) {
            if (word == glided) return
            dispatcher.replaceWordBeforeCursor(glided, word)
            if (phantomEnd == glided) phantomEnd = word
            lastGlideWord = word
            lastGlideCommit = when (glideCommit) {
                " $glided " -> " $word "
                " $glided" -> " $word"
                "$glided " -> "$word "
                glided -> word
                else -> word
            }
            refreshAutoCapital()
            return
        }
        // Keeping the word as typed: the next separator must not correct it after all, and a
        // word the list lacks may be added to the user's own.
        if (word == current.typed) {
            decline(word)
            if (suggestionsAvailable && fieldAllowsLearning && candidateEngine?.knows(word) == false) wordToAdd = CustomWord.normalize(asTyped(word))
        }
        // The field may have changed under the strip; replace only what is still there.
        if (dispatcher.textEndsWith(current.typed)) {
            // The word and its space are one change to the app.
            dispatcher.batch {
                if (word != current.typed) dispatcher.replaceWordBeforeCursor(current.typed, word)
                leavePhantomSpace(word)
            }
        }
        candidates = null
        refreshAutoCapital()
    }

    /**
     * A key while a phantom space is owed after [owed], what the field ends with. A letter, a digit
     * or any other text types the space first, in one change with the key; a mark that ends a word
     * lands against it and keeps the space owed for the next word; an apostrophe goes on with the
     * word. A key that types nothing keeps it owed: a page switch or Shift (on a phone ! and ) are
     * behind ?123), Caps Lock, the globe. Space, Enter, Backspace and the rest settle it by doing
     * what they always do.
     */
    private fun settlePhantomSpace(key: Key, owed: String) {
        val text = when (val action = key.action) {
            is KeyAction.Letter -> if (letterUpper) action.upper else action.lower
            is KeyAction.Text -> if (shiftActive && action.shifted != null) action.shifted else action.text
            is KeyAction.SwitchLayer, KeyAction.Shift, KeyAction.CapsLock, KeyAction.SwitchLanguage -> {
                perform(key, key.action)
                phantomEnd = owed
                return
            }
            else -> null
        }
        when {
            text == null || text.isEmpty() || Apostrophes.isApostrophe(text.first()) -> perform(key, key.action)
            text in SWAP_BEFORE_SPACE || text in CLOSE_ON_WORD -> {
                // Owed before the key, so the capital after a full stop sees the space coming.
                phantomEnd = owed + text
                perform(key, key.action)
            }
            else -> dispatcher.batch {
                dispatcher.commitText(" ")
                perform(key, key.action)
            }
        }
    }

    /**
     * After a word picked or glided at [word]: owe a phantom space, or type the space at once when
     * a letter follows the cursor (a phantom cannot part two words that already touch), or
     * nothing when whitespace or a mark that takes none follows. Returns what it typed.
     */
    private fun leavePhantomSpace(word: String): String = when {
        dispatcher.needsSpaceAfter() -> " ".also { dispatcher.commitText(it) }
        dispatcher.nextCharAvoidsSpace() -> ""
        else -> "".also { phantomEnd = word }
    }

    /**
     * Types a password the fill screen got from the manager. It is committed as it is, and the
     * strip never shows a word of it: the field decides whether the password is visible, not us.
     */
    fun typeFilledPassword(password: CharSequence) {
        dispatcher.commitText(password)
        passwordTyped = true
        clearCandidates()
    }

    /**
     * Types a username the fill screen got from the manager, the first half of a login. Like a
     * filled password, the strip never reads it back.
     */
    fun typeFilledUsername(username: CharSequence) {
        dispatcher.commitText(username)
        passwordTyped = true
        clearCandidates()
    }

    /** Moves on to the field this one says follows it, the password after a username. */
    fun goToNextField() {
        dispatcher.performEditorAction(EditorInfo.IME_ACTION_NEXT)
    }

    /** Whether the field has no text of its own, so a filled username overwrites nothing. */
    fun fieldIsEmpty(): Boolean = dispatcher.fieldIsEmpty()

    /** The chevron: fold the strip away so the toolbar's buttons show until the next key. */
    fun collapseCandidates() {
        candidatesCollapsed = true
    }

    /**
     * Re-derives the candidates from the word before the cursor. Reads nothing from the field
     * when candidates are unavailable there (a password, a terminal, a modifier armed).
     */
    private fun refreshCandidates() {
        val engine = candidateEngine
        if (engine == null || !suggestionsAvailable) {
            candidates = null
            return
        }
        lastGlideWord = null
        lastGlideCommit = null
        val word = dispatcher.wordBeforeCursor()
        val found = engine.forWord(word)
        candidates = if (found != null && isDeclined(word)) found.copy(correction = null) else found
    }

    /**
     * The cursor moved (the service's onUpdateSelection, with its positions; -1 when a caller has
     * none): the word under it may be another one. When the user moved it (not our own edit, even
     * answered late; see [InputDispatcher.cursorUpdate]), a space owed after a pick and a glide's
     * alternatives belong to where the cursor was, and go; the capital and the strip are worked
     * out for where it is now.
     */
    fun onSelectionChanged(oldStart: Int = -1, oldEnd: Int = -1, newStart: Int = -1, newEnd: Int = -1) {
        if (dispatcher.cursorUpdate(oldStart, oldEnd, newStart, newEnd)) {
            returnOnSpace = false
            phantomEnd = null
            lastGlideWord = null
            lastGlideCommit = null
            wordToAdd = null
        }
        refreshAutoCapital()
        // A glide's own commit moves the cursor too; its alternatives stay until the next key.
        if (lastGlideWord != null) return
        // So does a pick's: the word before the cursor is the pick itself, whose completions must
        // not come back. Until the next key, which settles the owed space, the strip stays empty.
        if (phantomEnd != null) return
        refreshCandidates()
    }

    /**
     * Whether this Space turns the one before it into ". ": it came within
     * [DOUBLE_SPACE_WINDOW_MS] of a Space typed after a letter or digit, in a field of prose.
     */
    private fun periodShortcut(previousSpaceAt: Long?): Boolean =
        doubleSpacePeriod && previousSpaceAt != null && clock() - previousSpaceAt <= DOUBLE_SPACE_WINDOW_MS &&
            (fieldInputType?.let(::periodShortcutAllowed) ?: true) && dispatcher.endsWithSpaceAfterWord()

    /** A separator: apply the strip's correction first when there is one, then the separator itself. */
    private fun commitSeparator(separator: String) {
        val current = candidates
        val correction = current?.correction
        // The correction and the separator after it are one change to the app.
        dispatcher.batch {
            if (autoCorrect && current != null && correction != null && lastGlideWord == null && !isDeclined(current.typed) &&
                dispatcher.textEndsWith(current.typed)
            ) {
                dispatcher.replaceWordBeforeCursor(current.typed, correction)
                lastAutocorrect = Autocorrect(current.typed, correction, separator)
            }
            dispatcher.commitText(separator)
        }
        candidates = null
    }

    /**
     * Backspace right after a correction puts the typed word back, without the separator, and
     * offers no correction for it again. If the text no longer ends with what was applied (the
     * cursor was moved), it is an ordinary backspace.
     */
    private fun undoAutocorrect(undo: Autocorrect) {
        val applied = undo.correction + undo.separator
        if (!dispatcher.textEndsWith(applied)) {
            dispatcher.backspace()
            refreshCandidates()
            return
        }
        dispatcher.replaceWordBeforeCursor(applied, undo.typed)
        decline(undo.typed)
        refreshCandidates()
    }

    /**
     * Backspace right after a glide removes the entire swiped word and any auto-inserted spaces
     * around it, so the effect is a full revert. If the text no longer ends with what was
     * committed (the cursor was moved), it is an ordinary backspace.
     */
    private fun undoGlide(committed: String) {
        if (!dispatcher.textEndsWith(committed)) {
            dispatcher.backspace()
            refreshCandidates()
            return
        }
        dispatcher.replaceWordBeforeCursor(committed, "")
    }

    private fun clearCandidates() {
        candidates = null
        wordToAdd = null
        candidatesCollapsed = false
        lastGlideWord = null
        lastGlideCommit = null
        lastAutocorrect = null
        phantomEnd = null
    }

    /** The accent candidates a long press on [key] offers, in the current case; none in passwords or on a key Fn has taken. */
    fun accentsFor(key: Key): List<String> = when {
        passwordField -> emptyList()
        // Under Fn the key means Home or F1, not its letter: a hold must not offer the letter's accents.
        fnLive(key) -> emptyList()
        letterUpper -> key.longPress.map { it.uppercase() }
        else -> key.longPress
    }

    /**
     * What a long press on [key] types: the shifted symbol printed on it, which is otherwise only
     * reachable through Shift. Caps Lock inverts it, because a tap there already gives the shifted
     * symbol. Null where the rule does not apply — a letter, a key with no shifted symbol, or any
     * key while Fn is active, which gives the key another meaning. Accents are not checked here:
     * the caller offers [accentsFor] first, so a key with accents reaches this only under Fn,
     * which has none to offer, and there this gives up as well.
     */
    fun longPressText(key: Key): String? {
        if (fnActive) return null
        val action = key.action as? KeyAction.Text ?: return null
        val shifted = action.shifted ?: return null
        return if (shift.state == LatchState.LOCKED) action.text else shifted
    }

    /**
     * Types what [longPressText] says, exactly as a tap on the shifted key would: separators
     * apply a pending correction, a held Ctrl or Alt still sends a combination. False when the
     * key has nothing to offer, which leaves the long press to whatever the caller does next.
     */
    fun onKeyLongPressShift(key: Key): Boolean {
        val text = longPressText(key) ?: return false
        perform(key, KeyAction.Text(text))
        return true
    }

    /**
     * The toolbar's paste: the clipboard's text goes in through the dispatcher like typed text,
     * and the strip and the automatic capital follow what is now before the cursor. It is not a
     * key, so a one-shot Shift or modifier stays armed; nothing when the clipboard holds no text.
     */
    fun paste() {
        val text = clipboardText()?.takeIf { it.isNotEmpty() } ?: return
        dispatcher.commitText(text)
        lastAutocorrect = null
        refreshCandidates()
        refreshAutoCapital()
    }

    /** A chosen accent goes in like a letter: it consumes a one-shot shift. */
    fun commitAccent(text: String) {
        returnOnSpace = canReturnOnSpace()
        lastSpaceAt = null
        dispatcher.commitText(text)
        lastAutocorrect = null
        refreshCandidates()
        afterKey()
    }

    /** Inserts an emoji picked from the balloon and closes the balloon immediately. */
    fun commitEmoji(emoji: String) = commitBalloonText(emoji)

    /** Inserts a plain-text smile or kaomoji picked from the balloon and closes it immediately. */
    fun commitEmoticon(emoticon: String) = commitBalloonText(emoticon)

    private fun commitBalloonText(text: String) {
        val owed = phantomEnd?.takeIf { !modifiers.anyActive && dispatcher.textEndsWith(it) }
        phantomEnd = null
        lastSpaceAt = null
        lastAutocorrect = null
        clearCandidates()
        dispatcher.commitText(if (owed != null) " $text" else text)
        afterKey()
        emojiBalloonOpen = false
        emoticonBalloonOpen = false
    }

    /**
     * Moves the cursor by [steps] characters, or words with [byWord], as the trackpad's slide
     * does: the accessibility action on Space, for a screen reader that never gets a long press.
     * By word is Ctrl and an arrow, which is how Android's own text fields move by word.
     */
    fun moveCursor(steps: Int, byWord: Boolean) {
        if (steps != 0) returnOnSpace = false
        if (byWord) {
            val key = if (steps < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
            repeat(kotlin.math.abs(steps)) { dispatcher.sendKey(key, KeyEvent.META_CTRL_ON) }
        } else {
            dispatcher.moveCursor(steps)
        }
    }

    fun startTrackpad(stepPx: Float) {
        trackpadGesture = TrackpadGesture(stepPx)
        trackpad = true
        autoCapital = false
        candidates = null
        lastAutocorrect = null
    }

    /** More horizontal travel while space is held. */
    fun trackpadMove(dxPx: Float) {
        val steps = trackpadGesture?.move(dxPx) ?: return
        if (steps != 0) moveCursor(steps, byWord = false)
    }

    fun endTrackpad() {
        trackpadGesture = null
        trackpad = false
        refreshAutoCapital()
    }

    companion object {
        /** How long a macro waits after its Tab or Enter for the app to start the next field. */
        const val FOCUS_MOVE_TIMEOUT_MS = 500L

        /** How soon a second Space has to follow the first to type ". ". */
        const val DOUBLE_SPACE_WINDOW_MS = 400L

        /** The characters that end a word and apply its correction. */
        private val SEPARATORS = setOf(" ", ".", ",", "!", "?", "…")

        /** Marks that follow a picked word before its space: "hello " and "!" make "hello! ". */
        private val SWAP_BEFORE_SPACE = setOf(".", ",", "!", "?", ";", ":", "…")

        /** Closing brackets, which replace a picked word's space: "hello " and ")" make "hello)". */
        private val CLOSE_ON_WORD = setOf(")", "]", "}")

        /** How many refused words a field remembers; the oldest goes first. */
        private const val MAX_DECLINED = 32

        /**
         * The action Enter should perform for a field: the field's own IME action when it has
         * one and allows it, otherwise null so a real Enter key goes through (newline in
         * multi-line fields, return in terminals).
         */
        fun editorActionFor(imeOptions: Int, inputType: Int): Int? {
            val multiLine = inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE != 0
            val noEnterAction = imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0
            val action = imeOptions and EditorInfo.IME_MASK_ACTION
            val hasAction = action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED
            return if (hasAction && !noEnterAction && !multiLine) action else null
        }
    }
}

private fun Int.isDpadArrow(): Boolean = when (this) {
    KeyEvent.KEYCODE_DPAD_UP,
    KeyEvent.KEYCODE_DPAD_DOWN,
    KeyEvent.KEYCODE_DPAD_LEFT,
    KeyEvent.KEYCODE_DPAD_RIGHT -> true
    else -> false
}
