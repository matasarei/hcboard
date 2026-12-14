package net.matasar.keyboard.ime

import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import net.matasar.keyboard.layout.Key
import net.matasar.keyboard.layout.KeyAction
import net.matasar.keyboard.layout.ModifierKey
import net.matasar.keyboard.settings.Settings
import net.matasar.keyboard.input.FakeEditorPort
import net.matasar.keyboard.input.InputDispatcher
import net.matasar.keyboard.layout.Languages
import net.matasar.keyboard.layout.LayerId
import net.matasar.keyboard.layout.LettersLayer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SymbolSpaceTest {
    private val port = FakeEditorPort()
    private val controller = KeyboardController(InputDispatcher(port), clock = { 1000L }).apply { returnToLetters = true }
    private val symbolsKey = LettersLayer.rows.last().keys.first()

    private fun tap(label: String) {
        val keys = controller.phoneLayout.layer(controller.layer).rows.flatMap { it.keys }
        controller.onKey(keys.first { it.label == label })
    }

    @Test
    fun `space after digits or punctuation inserts one space and returns to letters`() {
        for (text in listOf("123", "?", "!", ".", ",", "€", "#")) {
            controller.onKey(symbolsKey)
            if (text == "€" || text == "#") tap("#+=")
            for (c in text) tap(c.toString())
            assertTrue(controller.layer != LayerId.LETTERS)
            tap("English")
            assertEquals(LayerId.LETTERS, controller.layer)
        }
        assertEquals("123 ? ! . , € # ", port.committed.joinToString(""))
    }

    @Test
    fun `a space alone leaves either symbol page open`() {
        controller.onKey(symbolsKey)
        tap("English")
        assertEquals(LayerId.SYMBOLS, controller.layer)
        tap("#+=")
        tap("English")
        assertEquals(LayerId.CODE, controller.layer)
        assertEquals(listOf(" ", " "), port.committed)
    }

    @Test
    fun `a fresh page stays open but deleting a symbol arms the return`() {
        controller.onKey(symbolsKey)
        tap("?")
        tap("ABC")
        controller.onKey(symbolsKey)
        tap("English")
        assertEquals(LayerId.SYMBOLS, controller.layer)
        tap("7")
        tap("backspace")
        tap("English")
        assertEquals(LayerId.LETTERS, controller.layer)
    }

    @Test
    fun `deletion alone followed by a space returns from both symbol pages`() {
        for (second in listOf(false, true)) {
            tap("a")
            controller.onKey(symbolsKey)
            if (second) tap("#+=")
            tap("backspace")
            tap("English")
            assertEquals(LayerId.LETTERS, controller.layer)
            assertEquals(" ", port.committed.last())
        }
    }

    @Test
    fun `Russian stays selected after a digit and space`() {
        controller.switchLanguage(Languages.russian)
        controller.onKey(symbolsKey)
        tap("7")
        tap("Русский")
        assertEquals(LayerId.LETTERS, controller.layer)
        assertEquals(Languages.russian, controller.language)
        assertEquals(listOf("7", " "), port.committed)
    }

    private fun field(type: Int = InputType.TYPE_CLASS_TEXT, id: Int = 7, cursor: Int = 0) =
        EditorInfo().apply {
            packageName = "example.editor"
            inputType = type
            fieldId = id
            initialSelStart = cursor
            initialSelEnd = cursor
        }

    @Test fun settingAndExcludedFields() {
        assertEquals(false, Settings().returnToLetters)
        controller.returnToLetters = false
        controller.onKey(symbolsKey)
        tap("5")
        tap("English")
        assertEquals(LayerId.SYMBOLS, controller.layer)
        controller.returnToLetters = true
        for (type in listOf(InputType.TYPE_NULL, InputType.TYPE_CLASS_NUMBER,
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD,
            InputType.TYPE_CLASS_DATETIME, InputType.TYPE_CLASS_PHONE)) {
            controller.onStartInput(field(type))
            controller.onKey(symbolsKey)
            controller.onKey(Key("5", KeyAction.Text("5")))
            controller.onKey(Key("Space", KeyAction.Space))
            assertEquals(LayerId.SYMBOLS, controller.layer)
        }
    }

    @Test fun shortcutsAndNavigationClearPendingReturn() {
        for (modifier in listOf(ModifierKey.CTRL, ModifierKey.ALT)) {
            controller.onStartInput(field())
            controller.onKey(symbolsKey)
            tap("5")
            controller.onKey(Key("modifier", KeyAction.Modifier(modifier)))
            tap("English")
            tap("English")
            assertEquals(LayerId.SYMBOLS, controller.layer)
        }
        for (action in listOf(KeyAction.KeyCode(KeyEvent.KEYCODE_DPAD_LEFT), KeyAction.Enter)) {
            controller.onStartInput(field())
            controller.onKey(symbolsKey)
            tap("5")
            controller.onKey(Key("move", action))
            tap("English")
            assertEquals(LayerId.SYMBOLS, controller.layer)
        }
    }

    @Test fun sameEditorRestartAndSelectionChanges() {
        controller.onStartInput(field())
        controller.onKey(symbolsKey)
        tap("5")
        controller.onSelectionChanged(0, 0, 1, 1)
        controller.onRestartInput(field(cursor = 1))
        tap("English")
        assertEquals(LayerId.LETTERS, controller.layer)
        controller.onKey(symbolsKey)
        tap("5")
        controller.onRestartInput(field(id = 8, cursor = 3))
        tap("English")
        assertEquals(LayerId.SYMBOLS, controller.layer)
        tap("5")
        controller.onSelectionChanged(5, 5, 0, 0)
        tap("English")
        assertEquals(LayerId.SYMBOLS, controller.layer)
    }

    @Test fun trackpadAndUnknownRestartsDoNotCarryIntent() {
        controller.onStartInput(field())
        controller.onKey(symbolsKey)
        tap("5")
        controller.startTrackpad(10f)
        controller.trackpadMove(50f)
        controller.endTrackpad()
        tap("English")
        assertEquals(LayerId.SYMBOLS, controller.layer)
        tap("5")
        controller.onRestartInput(field(id = -1))
        tap("English")
        assertEquals(LayerId.SYMBOLS, controller.layer)
    }

    @Test fun accentAndRepeatedDeleteOnWideSymbols() {
        val page = controller.wideLayout.layer(LayerId.LETTERS).rows.flatMap { it.keys }
            .first { it.action == KeyAction.SwitchLayer(LayerId.SYMBOLS) }
        val keys = controller.wideLayout.layer(LayerId.SYMBOLS).rows.flatMap { it.keys }
        val space = keys.first { it.action == KeyAction.Space }
        controller.onKey(page)
        controller.commitAccent("€")
        controller.onKey(space)
        assertEquals(LayerId.LETTERS, controller.layer)
        controller.onKey(page)
        controller.onRepeatPressStart()
        assertTrue(controller.onKeyRepeat(keys.first { it.action == KeyAction.Backspace }))
        controller.onKey(space)
        assertEquals(LayerId.LETTERS, controller.layer)
        controller.onKey(page)
        controller.onKey(keys.first { it.label == "5" })
        controller.onKey(keys.first { it.action == KeyAction.Modifier(ModifierKey.FN) })
        controller.onKey(keys.first { it.label == "3" })
        controller.onKey(space)
        assertEquals(LayerId.SYMBOLS, controller.layer)
    }
}
