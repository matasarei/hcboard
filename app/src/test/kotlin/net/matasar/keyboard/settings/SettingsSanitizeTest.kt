package net.matasar.keyboard.settings

import net.matasar.keyboard.layout.GlobeSide
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

class SettingsSanitizeTest {

    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }

    @Test
    fun `settings the screen could set pass unchanged`() {
        val settings = Settings(heightScale = 0.9f, enabledLanguages = setOf("en_US", "uk"), currentLanguage = "uk")
        assertEquals(settings, settings.sanitized())
    }

    @Test
    fun `scales and padding are clamped to what the screen allows`() {
        val s = Settings(heightScale = 3f, widthScale = 0.1f, wideWidthScale = 2f, bottomPaddingDp = 500).sanitized()
        assertEquals(1.2f, s.heightScale)
        assertEquals(0.7f, s.widthScale)
        assertEquals(1f, s.wideWidthScale)
        assertEquals(0.7f, Settings(wideWidthScale = 0f).sanitized().wideWidthScale)
        assertEquals(48, s.bottomPaddingDp)
        assertEquals(0.8f, Settings(heightScale = 0f).sanitized().heightScale)
    }

    @Test
    fun `unknown languages are dropped, English is always kept, and the current one is enabled`() {
        assertEquals(setOf("en_US", "uk"), Settings(enabledLanguages = setOf("uk", "klingon"), currentLanguage = "uk").sanitized().enabledLanguages)
        val none = Settings(enabledLanguages = setOf("klingon"), currentLanguage = "klingon").sanitized()
        assertEquals(setOf("en_US"), none.enabledLanguages)
        assertEquals("en_US", none.currentLanguage)
        assertEquals("en_US", Settings(enabledLanguages = setOf("de", "fr"), currentLanguage = "uk").sanitized().currentLanguage)
    }

    @Test
    fun `a restored list of apps allowed to suggest is capped`() {
        val many = (1..10_000).map { "com.example.app$it" }.toSet()
        assertEquals(Settings.MAX_SUGGEST_IN_PACKAGES, Settings(suggestInPackages = many).sanitized().suggestInPackages.size)
        val few = setOf("com.google.android.youtube")
        assertEquals(few, Settings(suggestInPackages = few).sanitized().suggestInPackages)
    }

    @Test
    fun `settings survive a round trip, and a file missing fields or with new ones still reads`() {
        val settings = Settings(
            theme = ThemeChoice.BLACK, splitKeyboard = SplitMode.ALWAYS, voiceKeyboard = "com.example/.Voice",
            developerModePackages = setOf("com.termux"), glide = false, enabledLanguages = setOf("en_US", "bg"),
            suggestInPackages = setOf("com.google.android.youtube"),
            numberRow = true,
            phoneBoardSide = BoardSide.LEFT, wideWidthOwn = true, wideWidthScale = 0.85f, globeSide = GlobeSide.RIGHT,
            globeKey = GlobeKey.PHONE_ONLY,
        )
        assertEquals(settings, json.decodeFromString(Settings.serializer(), json.encodeToString(Settings.serializer(), settings)))
        assertEquals(Settings(haptics = false), json.decodeFromString(Settings.serializer(), """{"haptics":false,"fromTheFuture":1}"""))
        // Key borders was removed: a backup made before still reads, the old field ignored.
        assertEquals(Settings(haptics = false), json.decodeFromString(Settings.serializer(), """{"haptics":false,"keyBorders":false}"""))
    }

    @Test
    fun `the 60% board follows the phone's width until it has its own`() {
        val settings = Settings(widthScale = 0.85f, wideWidthScale = 0.75f)
        assertEquals(0.85f, settings.wideBoardWidth)
        assertEquals(0.75f, settings.copy(wideWidthOwn = true).wideBoardWidth)
        // Its own width is kept while off, for the next time it is switched on.
        assertEquals(0.75f, settings.copy(wideWidthOwn = true).copy(wideWidthOwn = false).wideWidthScale)
    }

    @Test
    fun `a previous language is kept only while it is enabled and is not the current one`() {
        val base = Settings(enabledLanguages = setOf("en_US", "uk", "ru"), currentLanguage = "uk")
        assertEquals("ru", base.copy(previousLanguage = "ru").sanitized().previousLanguage)
        assertEquals(null, base.copy(previousLanguage = "de").sanitized().previousLanguage)
        assertEquals(null, base.copy(previousLanguage = "uk").sanitized().previousLanguage)
        assertEquals(null, base.copy(previousLanguage = "klingon").sanitized().previousLanguage)
    }

    @Test
    fun `toolbar layout is sanitized on restore and old backups without it default cleanly`() {
        val dirty = Settings(
            toolbar = ToolbarLayout(
                left = listOf(ToolbarButtonId.MACROS, ToolbarButtonId.MACROS),
                right = listOf(ToolbarButtonId.MACROS, ToolbarButtonId.PASTE, ToolbarButtonId.HIDE, ToolbarButtonId.VOICE, ToolbarButtonId.PASSWORDS),
            ),
        ).sanitized()
        assertEquals(listOf(ToolbarButtonId.SETTINGS, ToolbarButtonId.MACROS), dirty.toolbar.left)
        assertEquals(listOf(ToolbarButtonId.PASTE, ToolbarButtonId.HIDE, ToolbarButtonId.VOICE, ToolbarButtonId.PASSWORDS), dirty.toolbar.right)
        // Old backup with voiceInput=false and no toolbar omits VOICE on restore.
        val legacyOff = json.decodeFromString(Settings.serializer(), """{"voiceInput":false}""").sanitized()
        assertEquals(ToolbarLayout.DEFAULT.remove(ToolbarButtonId.VOICE), legacyOff.toolbar)
        // Old backup with voiceInput=true keeps VOICE.
        val legacyOn = json.decodeFromString(Settings.serializer(), """{"voiceInput":true}""").sanitized()
        assertEquals(ToolbarLayout.DEFAULT, legacyOn.toolbar)
    }

    @Test
    fun `emoticon category keeps known ids and falls back to classic for unknown ones`() {
        assertEquals("kaomoji", Settings(emoticonCategory = "kaomoji").sanitized().emoticonCategory)
        assertEquals("classic", Settings(emoticonCategory = "unknown").sanitized().emoticonCategory)
    }
}
