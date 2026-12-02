package net.matasar.keyboard.ime

import android.text.InputType
import android.view.KeyEvent
import net.matasar.keyboard.input.FakeEditorPort
import net.matasar.keyboard.input.InputDispatcher
import net.matasar.keyboard.input.LatchState
import net.matasar.keyboard.layout.CodeLayer
import net.matasar.keyboard.layout.DeveloperStrip
import net.matasar.keyboard.layout.Key
import net.matasar.keyboard.layout.KeyAction
import net.matasar.keyboard.layout.LayerId
import net.matasar.keyboard.layout.LettersLayer
import net.matasar.keyboard.layout.ModifierKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DeveloperModeTest {

    private val port = FakeEditorPort()
    private var now = 1000L
    private val controller = KeyboardController(InputDispatcher(port), clock = { now })

    private val ctrl = DeveloperStrip.keys.first { it.action == KeyAction.Modifier(ModifierKey.CTRL) }
    private val alt = DeveloperStrip.keys.first { it.action == KeyAction.Modifier(ModifierKey.ALT) }
    private val fn = DeveloperStrip.keys.first { it.action == KeyAction.Modifier(ModifierKey.FN) }
    private val tab = DeveloperStrip.keys.first { (it.action as? KeyAction.KeyCode)?.keyCode == KeyEvent.KEYCODE_TAB }
    private val left = DeveloperStrip.keys.first { it.label == "left" }
    private val c = LettersLayer.rows[2].keys[3]
    private val symbolsKey = LettersLayer.rows[3].keys[0]
    private val ctrlMeta = KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON

    private fun textField() {
        controller.onStartInput(android.view.inputmethod.EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT })
    }

    private fun terminal() {
        controller.onStartInput(android.view.inputmethod.EditorInfo().apply { inputType = InputType.TYPE_NULL })
    }

    @Test
    fun `ctrl c in a text field is the editor copy action and releases ctrl`() {
        controller.onStartInput(android.view.inputmethod.EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT })
        controller.onKey(ctrl)
        controller.onKey(c)
        assertEquals(listOf(android.R.id.copy), port.contextActions)
        assertTrue(port.keys.isEmpty())
        assertEquals(LatchState.IDLE, controller.modifiers.state(ModifierKey.CTRL))
    }

    @Test
    fun `ctrl c in a terminal is a key event with ctrl meta`() {
        terminal()
        controller.onKey(ctrl)
        controller.onKey(c)
        assertEquals(listOf(KeyEvent.KEYCODE_C to ctrlMeta), port.keys)
        assertTrue(port.contextActions.isEmpty())
    }

    @Test
    fun `alt tab in a terminal presses and releases the Alt key around Tab`() {
        terminal()
        controller.onKey(alt)
        controller.onKey(tab)
        assertEquals(
            listOf(
                "down:${KeyEvent.KEYCODE_ALT_LEFT},$altMeta",
                "down:${KeyEvent.KEYCODE_TAB},$altMeta",
                "up:${KeyEvent.KEYCODE_TAB},$altMeta",
                "up:${KeyEvent.KEYCODE_ALT_LEFT},0",
            ),
            port.keyEvents,
        )
    }

    @Test
    fun `modifier keys are released in the opposite order, each with the meta still down`() {
        val shiftMeta = KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON
        val stroke = net.matasar.keyboard.input.KeyStroke(KeyEvent.KEYCODE_ESCAPE)
        InputDispatcher(port).apply { terminal = true }.sendCombo(stroke, ctrlMeta or shiftMeta)
        assertEquals(
            listOf(
                "down:${KeyEvent.KEYCODE_CTRL_LEFT},$ctrlMeta",
                "down:${KeyEvent.KEYCODE_SHIFT_LEFT},${ctrlMeta or shiftMeta}",
                "down:${KeyEvent.KEYCODE_ESCAPE},${ctrlMeta or shiftMeta}",
                "up:${KeyEvent.KEYCODE_ESCAPE},${ctrlMeta or shiftMeta}",
                "up:${KeyEvent.KEYCODE_SHIFT_LEFT},$ctrlMeta",
                "up:${KeyEvent.KEYCODE_CTRL_LEFT},0",
            ),
            port.keyEvents,
        )
    }

    private val altMeta = KeyEvent.META_ALT_ON or KeyEvent.META_ALT_LEFT_ON
    private val altDown = "down:${KeyEvent.KEYCODE_ALT_LEFT},$altMeta"
    private val altUp = "up:${KeyEvent.KEYCODE_ALT_LEFT},0"
    private val altTab = listOf("down:${KeyEvent.KEYCODE_TAB},$altMeta", "up:${KeyEvent.KEYCODE_TAB},$altMeta")

    @Test
    fun `alt held by a finger in a terminal stays down over several tabs and goes up with the finger`() {
        terminal()
        controller.onModifierPressStart(alt)
        assertTrue(port.keyEvents.isEmpty(), "nothing goes out before a key uses it")
        repeat(3) { controller.onKey(tab) }
        assertEquals(listOf(altDown) + altTab + altTab + altTab, port.keyEvents)
        controller.onModifierPressEnd(alt)
        assertEquals(listOf(altDown) + altTab + altTab + altTab + altUp, port.keyEvents)
        controller.onKey(alt) // the tap that follows the hold: it was a chord, so it does nothing
        assertEquals(LatchState.IDLE, controller.modifiers.state(ModifierKey.ALT))
        assertEquals(8, port.keyEvents.size)
    }

    @Test
    fun `alt locked in a terminal stays down from the first key until it is unlocked`() {
        terminal()
        controller.onKeyLongPress(alt)
        assertTrue(port.keyEvents.isEmpty())
        repeat(2) { controller.onKey(tab) }
        controller.onKey(alt)
        assertEquals(LatchState.IDLE, controller.modifiers.state(ModifierKey.ALT))
        assertEquals(listOf(altDown) + altTab + altTab + altUp, port.keyEvents)
    }

    @Test
    fun `a modifier nobody used goes neither down nor up, and a text field never gets one`() {
        terminal()
        controller.onModifierPressStart(alt)
        controller.onModifierPressEnd(alt)
        controller.onKeyLongPress(ctrl)
        controller.onFinishInput()
        controller.onStartInput(android.view.inputmethod.EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT })
        controller.onModifierPressStart(alt)
        controller.onKey(tab)
        controller.onModifierPressEnd(alt)
        assertEquals(altTab, port.keyEvents)
    }

    @Test
    fun `a modifier kept down goes up when its field or the keyboard goes away`() {
        val text = android.view.inputmethod.EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }
        val raw = android.view.inputmethod.EditorInfo().apply { inputType = InputType.TYPE_NULL }
        val endings = mapOf(
            "finish" to { controller.onFinishInput() },
            "a new field" to { controller.onStartInput(raw) },
            "a new text field" to { controller.onStartInput(text) },
            "a restart" to { controller.onRestartInput(raw) },
            "a restart as text" to { controller.onRestartInput(text) },
            "hidden" to { controller.onKeyboardHidden() },
        )
        for ((name, end) in endings) {
            terminal()
            port.keyEvents.clear()
            controller.onKeyLongPress(alt)
            controller.onKey(tab)
            end()
            assertEquals(listOf(altDown) + altTab + altUp, port.keyEvents, name)
        }
    }

    @Test
    fun `an up the app may have missed is sent again when the user comes back to it, and only there`() {
        fun raw(app: String) = android.view.inputmethod.EditorInfo().apply { inputType = InputType.TYPE_NULL; packageName = app }
        val leavings = mapOf(
            "finish" to { controller.onFinishInput() },
            "hidden" to { controller.onKeyboardHidden() },
            "hidden, then finish" to { controller.onKeyboardHidden(); controller.onFinishInput() },
            "a new field" to { },
        )
        for ((name, leave) in leavings) {
            controller.onStartInput(raw("parsec"))
            controller.onKeyLongPress(alt)
            controller.onKey(tab)
            leave()
            controller.onStartInput(raw("termux"))
            port.keyEvents.clear()
            controller.onStartInput(raw("termux"))
            assertTrue(port.keyEvents.isEmpty(), "$name: another app owes nothing, ${port.keyEvents}")
            controller.onStartInput(raw("parsec"))
            assertEquals(listOf(altUp), port.keyEvents, name)
            controller.onStartInput(raw("parsec"))
            assertEquals(listOf(altUp), port.keyEvents, "$name: once")
        }
    }

    @Test
    fun `nothing is sent again for a modifier let go before the app was left`() {
        val raw = android.view.inputmethod.EditorInfo().apply { inputType = InputType.TYPE_NULL; packageName = "parsec" }
        controller.onStartInput(raw)
        controller.onKeyLongPress(alt)
        controller.onKey(tab)
        controller.onKey(alt)
        controller.onFinishInput()
        port.keyEvents.clear()
        controller.onStartInput(raw)
        assertTrue(port.keyEvents.isEmpty(), "${port.keyEvents}")
    }

    @Test
    fun `alt still locked after the keyboard hid goes down again with the next key`() {
        terminal()
        controller.onKeyLongPress(alt)
        controller.onKey(tab)
        controller.onKeyboardHidden()
        port.keyEvents.clear()
        controller.onKey(tab)
        assertEquals(listOf(altDown) + altTab, port.keyEvents)
    }

    @Test
    fun `text and keys that do not carry the modifier kept down get it lifted first`() {
        terminal()
        controller.onKeyLongPress(alt)
        controller.onKey(tab)
        controller.commitAccent("é")
        assertEquals(listOf(altDown) + altTab + altUp, port.keyEvents)
        assertEquals(listOf("é"), port.committed)

        port.keyEvents.clear()
        controller.onKey(tab)
        controller.moveCursor(1, byWord = false)
        val right = listOf("down:${KeyEvent.KEYCODE_DPAD_RIGHT},0", "up:${KeyEvent.KEYCODE_DPAD_RIGHT},0")
        assertEquals(listOf(altDown) + altTab + altUp + right, port.keyEvents)
    }

    @Test
    fun `a second modifier armed over a held one goes up after its key and the held one stays`() {
        val shiftMeta = KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON
        val shiftKey = DeveloperStrip.keys.first { it.action == KeyAction.Modifier(ModifierKey.SHIFT) }
        terminal()
        controller.onModifierPressStart(alt)
        controller.onKey(shiftKey)
        controller.onKey(tab)
        controller.onKey(tab)
        controller.onModifierPressEnd(alt)
        assertEquals(
            listOf(
                altDown,
                "down:${KeyEvent.KEYCODE_SHIFT_LEFT},${altMeta or shiftMeta}",
                "down:${KeyEvent.KEYCODE_TAB},${altMeta or shiftMeta}",
                "up:${KeyEvent.KEYCODE_TAB},${altMeta or shiftMeta}",
                "up:${KeyEvent.KEYCODE_SHIFT_LEFT},$altMeta",
            ) + altTab + altUp,
            port.keyEvents,
        )
    }

    private val meta = Key("Meta", KeyAction.Modifier(ModifierKey.META))
    private val metaMeta = KeyEvent.META_META_ON or KeyEvent.META_META_LEFT_ON
    private val metaAlone = listOf("down:${KeyEvent.KEYCODE_META_LEFT},$metaMeta", "up:${KeyEvent.KEYCODE_META_LEFT},0")
    private val metaC = listOf(
        "down:${KeyEvent.KEYCODE_META_LEFT},$metaMeta",
        "down:${KeyEvent.KEYCODE_C},$metaMeta",
        "up:${KeyEvent.KEYCODE_C},$metaMeta",
        "up:${KeyEvent.KEYCODE_META_LEFT},0",
    )

    /** A press as the gesture makes it: down, a long press if [long], up, and a tap if not. */
    private fun press(key: Key, long: Boolean = false) {
        controller.onModifierPressStart(key)
        if (long) controller.onKeyLongPress(key)
        controller.onModifierPressEnd(key)
        if (!long) controller.onKey(key)
    }

    @Test
    fun `meta tapped in a terminal is pressed alone, every time, and is not armed`() {
        terminal()
        press(meta)
        assertEquals(metaAlone, port.keyEvents)
        press(meta) // quickly again: no lock, as a double tap would be
        assertEquals(metaAlone + metaAlone, port.keyEvents)
        assertEquals(LatchState.IDLE, controller.modifiers.state(ModifierKey.META))
        controller.onKey(c)
        assertEquals(listOf("c"), port.committed)
    }

    @Test
    fun `meta long pressed in a terminal is armed for one key, and a tap turns it off`() {
        terminal()
        press(meta, long = true)
        assertEquals(LatchState.ARMED, controller.modifiers.state(ModifierKey.META))
        assertTrue(port.keyEvents.isEmpty())
        controller.onKey(c)
        assertEquals(metaC, port.keyEvents)
        assertEquals(LatchState.IDLE, controller.modifiers.state(ModifierKey.META))

        press(meta, long = true)
        press(meta)
        assertEquals(LatchState.IDLE, controller.modifiers.state(ModifierKey.META))
        assertEquals(metaC, port.keyEvents, "turning it off sends nothing")
    }

    @Test
    fun `meta held with another key in a terminal is a chord, short or long, and does not press it alone`() {
        for (long in listOf(false, true)) {
            terminal()
            port.keyEvents.clear()
            controller.onModifierPressStart(meta)
            if (long) controller.onKeyLongPress(meta)
            controller.onKey(c)
            controller.onModifierPressEnd(meta)
            if (!long) controller.onKey(meta)
            assertEquals(metaC, port.keyEvents, "long=$long")
            assertEquals(LatchState.IDLE, controller.modifiers.state(ModifierKey.META), "long=$long")
        }
    }

    @Test
    fun `meta tapped in a terminal with another modifier on joins the combination`() {
        terminal()
        press(ctrl)
        press(meta)
        assertTrue(port.keyEvents.isEmpty())
        controller.onKey(c)
        assertEquals(listOf(KeyEvent.KEYCODE_C to (ctrlMeta or metaMeta)), port.keys)
        assertEquals(LatchState.IDLE, controller.modifiers.state(ModifierKey.META))
    }

    @Test
    fun `meta through fn and alt is pressed alone too, and fn is spent on it`() {
        val wideAlt = Key("Alt", KeyAction.Modifier(ModifierKey.ALT), fnLegend = "Meta", fnAction = KeyAction.Modifier(ModifierKey.META))
        terminal()
        controller.onKey(fn)
        press(wideAlt)
        assertEquals(metaAlone, port.keyEvents)
        assertEquals(LatchState.IDLE, controller.modifiers.state(ModifierKey.FN))
        press(wideAlt)
        assertEquals(LatchState.ARMED, controller.modifiers.state(ModifierKey.ALT), "Alt itself is as it was")
        assertEquals(metaAlone, port.keyEvents)
    }

    @Test
    fun `in a text field meta is armed by a tap and locked by a long press, and the other modifiers everywhere`() {
        controller.onStartInput(android.view.inputmethod.EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT })
        press(meta)
        assertEquals(LatchState.ARMED, controller.modifiers.state(ModifierKey.META))
        press(meta, long = true)
        assertEquals(LatchState.LOCKED, controller.modifiers.state(ModifierKey.META))
        terminal()
        press(alt)
        assertEquals(LatchState.ARMED, controller.modifiers.state(ModifierKey.ALT))
        press(ctrl, long = true)
        assertEquals(LatchState.LOCKED, controller.modifiers.state(ModifierKey.CTRL))
        assertTrue(port.keyEvents.isEmpty())
    }

    @Test
    fun `alt tab in a text field sends Tab alone, and so does a plain key in a terminal`() {
        controller.onStartInput(android.view.inputmethod.EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT })
        controller.onKey(alt)
        controller.onKey(tab)
        terminal()
        controller.onKey(tab)
        assertEquals(4, port.keyEvents.size, "${port.keyEvents}")
        assertTrue(port.keyEvents.all { ":${KeyEvent.KEYCODE_TAB}," in it }, "${port.keyEvents}")
    }

    @Test
    fun `ctrl on a cyrillic letter sends the key of its slot`() {
        val cyrillicC = Key("с", KeyAction.Letter("с", "С"), slot = 'c')
        val cyrillicF = Key("ф", KeyAction.Letter("ф", "Ф"), slot = 'a')
        controller.onStartInput(android.view.inputmethod.EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT })
        controller.onKey(ctrl)
        controller.onKey(cyrillicC)
        controller.onKey(ctrl)
        controller.onKey(cyrillicF)
        assertEquals(listOf(android.R.id.copy, android.R.id.selectAll), port.contextActions)
        controller.onKey(cyrillicC)
        assertEquals(listOf("с"), port.committed)
        terminal()
        controller.onKey(ctrl)
        controller.onKey(cyrillicC)
        assertEquals(listOf(KeyEvent.KEYCODE_C to ctrlMeta), port.keys)
    }

    @Test
    fun `shift and ctrl on a letter that sits on a punctuation slot carry shift meta`() {
        val yi = Key("ї", KeyAction.Letter("ї", "Ї"), slot = ']')
        terminal()
        controller.onKey(Key("shift", KeyAction.Shift))
        controller.onKey(ctrl)
        controller.onKey(yi)
        val shiftMeta = KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON
        assertEquals(listOf(KeyEvent.KEYCODE_RIGHT_BRACKET to (ctrlMeta or shiftMeta)), port.keys)
    }

    @Test
    fun `ctrl survives a layer switch so ctrl bracket works from the code page`() {
        terminal()
        controller.onKey(ctrl)
        controller.onKey(symbolsKey)
        controller.onKey(Key("#+=", KeyAction.SwitchLayer(LayerId.CODE)))
        assertEquals(LayerId.CODE, controller.layer)
        assertEquals("Ctrl · next key", controller.modifiers.chipText())
        controller.onKey(CodeLayer.rows[0].keys.first { it.label == "]" })
        assertEquals(listOf(KeyEvent.KEYCODE_RIGHT_BRACKET to ctrlMeta), port.keys)
        assertEquals(null, controller.modifiers.chipText())
    }

    @Test
    fun `two armed modifiers go out together and both release`() {
        terminal()
        controller.onKey(ctrl)
        controller.onKey(alt)
        assertEquals("Ctrl + Alt · next key", controller.modifiers.chipText())
        controller.onKey(c)
        val meta = port.keys.single().second
        assertTrue(meta and KeyEvent.META_CTRL_ON != 0 && meta and KeyEvent.META_ALT_ON != 0)
        assertEquals(null, controller.modifiers.chipText())
    }

    @Test
    fun `locked ctrl stays through several keys until tapped`() {
        terminal()
        controller.onKeyLongPress(ctrl)
        controller.onKey(c)
        controller.onKey(c)
        assertEquals(2, port.keys.size)
        assertEquals("Ctrl locked", controller.modifiers.chipText())
        now += 1000
        controller.onKey(ctrl)
        assertEquals(null, controller.modifiers.chipText())
    }

    @Test
    fun `holding ctrl and tapping c is a chord and the release is not a tap`() {
        terminal()
        controller.onModifierPressStart(ctrl)
        controller.onKey(c)
        assertEquals(listOf(KeyEvent.KEYCODE_C to ctrlMeta), port.keys)
        controller.onModifierPressEnd(ctrl)
        controller.onKey(ctrl) // the gesture's tap after the release
        assertEquals(LatchState.IDLE, controller.modifiers.state(ModifierKey.CTRL))
        controller.onKey(c)
        assertEquals("c", port.committed.single())
    }

    @Test
    fun `a long hold that chorded a key does not lock and does not swallow the next tap`() {
        terminal()
        controller.onModifierPressStart(ctrl)
        controller.onKeyLongPress(ctrl) // the gesture's long press fires while still held
        controller.onKey(c)
        controller.onModifierPressEnd(ctrl)
        assertEquals(listOf(KeyEvent.KEYCODE_C to ctrlMeta), port.keys)
        assertEquals(LatchState.IDLE, controller.modifiers.state(ModifierKey.CTRL))
        controller.onKey(ctrl)
        assertEquals(LatchState.ARMED, controller.modifiers.state(ModifierKey.CTRL))
    }

    @Test
    fun `a long hold with no chord locks on release`() {
        terminal()
        controller.onModifierPressStart(ctrl)
        controller.onKeyLongPress(ctrl)
        assertEquals(LatchState.IDLE, controller.modifiers.state(ModifierKey.CTRL))
        controller.onModifierPressEnd(ctrl)
        assertEquals(LatchState.LOCKED, controller.modifiers.state(ModifierKey.CTRL))
    }

    @Test
    fun `backspace in a terminal is a key event, tapped and held`() {
        val backspace = Key("backspace", KeyAction.Backspace, repeats = true)
        terminal()
        controller.onKey(backspace)
        assertEquals(listOf(KeyEvent.KEYCODE_DEL to 0), port.keys)
        controller.onRepeatPressStart()
        assertTrue(controller.onKeyRepeat(backspace))
        assertEquals(listOf(KeyEvent.KEYCODE_DEL to 0, KeyEvent.KEYCODE_DEL to 0), port.keys)
        assertTrue(port.deletions.isEmpty())
    }

    @Test
    fun `backspace goes back to deleting text when focus moves from a terminal to a text field`() {
        terminal()
        val text = android.view.inputmethod.EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }
        // A move between fields of one screen restarts input without a new start.
        controller.updateFieldKind(text)
        controller.onKey(Key("backspace", KeyAction.Backspace))
        assertEquals(listOf(1 to 0), port.deletions)
        assertTrue(port.keys.isEmpty())
    }

    @Test
    fun `fn backspace in a terminal sends KEYCODE_FORWARD_DEL`() {
        terminal()
        controller.onKey(fn)
        controller.onKey(left)
        assertEquals(listOf(KeyEvent.KEYCODE_MOVE_HOME to 0), port.keys)
        controller.onKey(fn)
        controller.onKey(Key("backspace", KeyAction.Backspace))
        assertEquals(listOf(KeyEvent.KEYCODE_MOVE_HOME to 0, KeyEvent.KEYCODE_FORWARD_DEL to 0), port.keys)
        assertTrue(port.deletions.isEmpty())
    }

    @Test
    fun `fn backspace in a text field uses deleteSurroundingText`() {
        controller.onStartInput(android.view.inputmethod.EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT })
        controller.onKey(fn)
        controller.onKey(Key("backspace", KeyAction.Backspace))
        assertEquals(listOf(0 to 1), port.deletions)
        assertTrue(port.keys.isEmpty())
    }

    @Test
    fun `fn backspace with a selection clears the selection`() {
        terminal()
        port.selected = "hello"
        controller.onKey(fn)
        controller.onKey(Key("backspace", KeyAction.Backspace))
        assertEquals(listOf(""), port.committed)
        assertTrue(port.keys.isEmpty())
        assertTrue(port.deletions.isEmpty())
    }

    @Test
    fun `a new field releases every modifier`() {
        terminal()
        controller.onKeyLongPress(ctrl)
        controller.onStartInput(null)
        assertEquals(null, controller.modifiers.chipText())
    }

    @Test
    fun `backspace held with ctrl on repeats ctrl backspace, and plain again once ctrl is off`() {
        val backspace = Key("backspace", KeyAction.Backspace, repeats = true)
        controller.onStartInput(android.view.inputmethod.EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT })
        controller.onKey(ctrl)
        controller.onRepeatPressStart()
        assertTrue(controller.onKeyRepeat(backspace))
        assertTrue(controller.onKeyRepeat(backspace))
        assertEquals(listOf(KeyEvent.KEYCODE_DEL to ctrlMeta, KeyEvent.KEYCODE_DEL to ctrlMeta), port.keys)
        assertTrue(port.deletions.isEmpty())

        controller.onStartInput(android.view.inputmethod.EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT })
        controller.onRepeatPressStart()
        assertTrue(controller.onKeyRepeat(backspace))
        assertEquals(listOf(1 to 0), port.deletions)
        assertEquals(2, port.keys.size)
    }

    @Test
    fun `a modifier armed for one key is used up by a held key, once the finger lifts`() {
        for (held in listOf(Key("backspace", KeyAction.Backspace, repeats = true), left)) {
            terminal()
            controller.onKey(ctrl)
            controller.onRepeatPressStart()
            repeat(2) { assertTrue(controller.onKeyRepeat(held)) }
            assertEquals(LatchState.ARMED, controller.modifiers.state(ModifierKey.CTRL), held.id)
            controller.onRepeatPressEnd(held)
            assertEquals(LatchState.IDLE, controller.modifiers.state(ModifierKey.CTRL), held.id)
        }
    }

    @Test
    fun `a locked modifier outlives a held key, and an armed one a key that did not repeat`() {
        terminal()
        controller.onKeyLongPress(ctrl)
        controller.onRepeatPressStart()
        controller.onKeyRepeat(left)
        controller.onRepeatPressEnd(left)
        assertEquals(LatchState.LOCKED, controller.modifiers.state(ModifierKey.CTRL))

        terminal()
        controller.onKey(ctrl)
        controller.onRepeatPressStart()
        controller.onRepeatPressEnd(left)
        assertEquals(LatchState.ARMED, controller.modifiers.state(ModifierKey.CTRL))
    }

    @Test
    fun `a modifier held down for a held key does not lock when let go, whichever finger lifts first`() {
        for (held in listOf(Key("backspace", KeyAction.Backspace, repeats = true), left)) for (modifierFirst in listOf(true, false)) {
            terminal()
            controller.onModifierPressStart(ctrl)
            controller.onKeyLongPress(ctrl)
            controller.onRepeatPressStart()
            controller.onKeyRepeat(held)
            if (!modifierFirst) controller.onRepeatPressEnd(held)
            controller.onModifierPressEnd(ctrl)
            if (modifierFirst) controller.onRepeatPressEnd(held)
            assertEquals(LatchState.IDLE, controller.modifiers.state(ModifierKey.CTRL), "${held.id} $modifierFirst")
        }
    }

    @Test
    fun `fn wins over ctrl for a held backspace, as it does for a tapped one`() {
        val backspace = Key("backspace", KeyAction.Backspace, repeats = true)
        controller.onStartInput(android.view.inputmethod.EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT })
        controller.onKey(ctrl)
        controller.onKey(fn)
        controller.onRepeatPressStart()
        assertTrue(controller.onKeyRepeat(backspace))
        assertEquals(listOf(0 to 1), port.deletions)
        assertTrue(port.keys.isEmpty())
    }

    @Test
    fun `developer strip arrow keys repeat on hold`() {
        val up = DeveloperStrip.keys.first { it.label == "up" }
        val down = DeveloperStrip.keys.first { it.label == "down" }
        val left = DeveloperStrip.keys.first { it.label == "left" }
        val right = DeveloperStrip.keys.first { it.label == "right" }

        assertTrue(controller.repeats(up))
        assertTrue(controller.repeats(down))
        assertTrue(controller.repeats(left))
        assertTrue(controller.repeats(right))

        controller.onKeyRepeat(left)
        controller.onKeyRepeat(right)
        assertEquals(
            listOf(
                KeyEvent.KEYCODE_DPAD_LEFT to 0,
                KeyEvent.KEYCODE_DPAD_RIGHT to 0,
            ),
            port.keys,
        )
    }

    @Test
    fun `the symbols key opens the wide symbols page and abc comes back, and a new field opens on letters`() {
        val letters = controller.wideLayout.layer(LayerId.LETTERS)
        controller.onKey(letters.rows[1].keys.last())
        assertEquals(LayerId.SYMBOLS, controller.layer)
        val symbols = controller.wideLayout.layer(LayerId.SYMBOLS)
        controller.onKey(symbols.rows[1].keys[1])
        assertEquals("€", port.before)
        assertEquals(LayerId.SYMBOLS, controller.layer)
        controller.onKey(symbols.rows[1].keys.last())
        assertEquals(LayerId.LETTERS, controller.layer)
        controller.onKey(letters.rows[1].keys.last())
        controller.onStartInput(android.view.inputmethod.EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT })
        assertEquals(LayerId.LETTERS, controller.layer)
    }

    private val wideBottom = net.matasar.keyboard.layout.sixtyPercentLayer(net.matasar.keyboard.layout.Languages.english, withGlobe = true).rows
    private val wideFn = wideBottom[4].keys.first { it.action == KeyAction.Modifier(ModifierKey.FN) }
    private val wideAlt = wideBottom[4].keys.first { it.label == "Alt" }
    private val wideOne = wideBottom[0].keys.first { it.label == "1" }
    private val metaOn = KeyEvent.META_META_ON or KeyEvent.META_META_LEFT_ON

    /** A press on the screen: press start, release, then the tap, in the order the gesture sends them. */
    private fun press(key: Key) {
        if (key.action is KeyAction.Modifier) controller.onModifierPressStart(key)
        if (key.action is KeyAction.Modifier) controller.onModifierPressEnd(key)
        controller.onKey(key)
    }

    @Test
    fun `fn then alt arms meta and spends fn, so the next digit is a digit`() {
        textField()
        press(wideFn)
        assertEquals("Meta", controller.displayLabel(wideAlt))
        press(wideAlt)
        assertEquals(LatchState.ARMED, controller.modifiers.state(ModifierKey.META))
        assertEquals(LatchState.IDLE, controller.modifiers.state(ModifierKey.ALT))
        assertEquals(LatchState.IDLE, controller.modifiers.state(ModifierKey.FN))
        press(wideOne)
        assertEquals(listOf(KeyEvent.KEYCODE_1 to metaOn), port.keys)
        assertEquals(LatchState.IDLE, controller.modifiers.state(ModifierKey.META))
    }

    @Test
    fun `a locked fn stays locked when alt becomes meta`() {
        textField()
        press(wideFn)
        now += 100
        press(wideFn)
        assertEquals(LatchState.LOCKED, controller.modifiers.state(ModifierKey.FN))
        press(wideAlt)
        assertEquals(LatchState.ARMED, controller.modifiers.state(ModifierKey.META))
        assertEquals(LatchState.LOCKED, controller.modifiers.state(ModifierKey.FN))
    }

    @Test
    fun `holding fn and alt together chords meta, and releasing alt releases meta`() {
        terminal()
        controller.onModifierPressStart(wideFn)
        controller.onModifierPressStart(wideAlt)
        press(wideOne)
        assertEquals(listOf(KeyEvent.KEYCODE_1 to metaOn), port.keys)
        controller.onModifierPressEnd(wideAlt)
        controller.onKey(wideAlt)
        controller.onModifierPressEnd(wideFn)
        controller.onKey(wideFn)
        // Both holds were used: nothing is left armed, and Alt never went down.
        for (modifier in listOf(ModifierKey.META, ModifierKey.ALT, ModifierKey.FN)) {
            assertEquals(LatchState.IDLE, controller.modifiers.state(modifier), modifier.name)
            assertTrue(modifier !in controller.modifiers.held, modifier.name)
        }
    }

    @Test
    fun `a long press on alt as meta locks meta and leaves nothing behind for a later click`() {
        textField()
        press(wideFn)
        controller.onModifierPressStart(wideAlt)
        controller.onKeyLongPress(wideAlt)
        controller.onModifierPressEnd(wideAlt)
        assertEquals(LatchState.LOCKED, controller.modifiers.state(ModifierKey.META))
        // A later click with no press before it (TalkBack) is plain Alt again.
        controller.onKey(wideAlt)
        assertEquals(LatchState.ARMED, controller.modifiers.state(ModifierKey.ALT))
        assertEquals(LatchState.LOCKED, controller.modifiers.state(ModifierKey.META))
    }

    @Test
    fun `alt is plain alt without fn`() {
        terminal()
        press(wideAlt)
        assertEquals(LatchState.ARMED, controller.modifiers.state(ModifierKey.ALT))
        assertEquals(LatchState.IDLE, controller.modifiers.state(ModifierKey.META))
    }
}
