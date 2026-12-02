package net.matasar.keyboard.input

import android.os.SystemClock
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection

/**
 * The slice of [InputConnection] the keyboard uses, as an interface so the dispatcher can be
 * tested with a fake. [AndroidEditorPort] is the real one.
 */
interface EditorPort {
    fun commitText(text: CharSequence)
    fun deleteSurroundingText(before: Int, after: Int)
    fun textBeforeCursor(length: Int): CharSequence?
    fun textAfterCursor(length: Int): CharSequence?
    fun selectedText(): CharSequence?

    /** The field's whole text, for a macro's copy block; null when the field will not say. */
    fun fieldText(): CharSequence?
    fun sendKey(keyCode: Int, metaState: Int)

    /** One half of a key press, for a modifier key held around another key. */
    fun keyDown(keyCode: Int, metaState: Int)
    fun keyUp(keyCode: Int, metaState: Int)
    fun performEditorAction(actionId: Int): Boolean
    fun performContextMenuAction(id: Int): Boolean
    fun setSelection(start: Int, end: Int): Boolean

    /**
     * The capitalization the field wants at the cursor, among [reqModes] (the `TYPE_TEXT_FLAG_CAP_*`
     * flags): the editor works it out from its own text, so nothing is read into the keyboard.
     */
    fun cursorCapsMode(reqModes: Int): Int

    /**
     * Runs [edits] as one batch edit: the editor applies them together, so the app sees one
     * change and one selection update, never the state between them. Batches may nest.
     */
    fun batch(edits: () -> Unit)
}

class AndroidEditorPort(private val connection: () -> InputConnection?) : EditorPort {

    override fun commitText(text: CharSequence) {
        connection()?.commitText(text, 1)
    }

    override fun deleteSurroundingText(before: Int, after: Int) {
        connection()?.deleteSurroundingText(before, after)
    }

    override fun textBeforeCursor(length: Int): CharSequence? = connection()?.getTextBeforeCursor(length, 0)

    override fun textAfterCursor(length: Int): CharSequence? = connection()?.getTextAfterCursor(length, 0)

    override fun selectedText(): CharSequence? = connection()?.getSelectedText(0)

    override fun fieldText(): CharSequence? {
        val ic = connection() ?: return null
        ic.getExtractedText(ExtractedTextRequest(), 0)?.text?.let { return it }
        // Not every editor extracts; the text around the cursor is the same text, read in parts.
        val before = ic.getTextBeforeCursor(FIELD_TEXT_MAX, 0) ?: return null
        val after = ic.getTextAfterCursor(FIELD_TEXT_MAX, 0) ?: return null
        return buildString { append(before); append(ic.getSelectedText(0) ?: ""); append(after) }
    }

    override fun sendKey(keyCode: Int, metaState: Int) {
        val ic = connection() ?: return
        val now = SystemClock.uptimeMillis()
        ic.sendKeyEvent(keyEvent(now, KeyEvent.ACTION_DOWN, keyCode, metaState))
        ic.sendKeyEvent(keyEvent(now, KeyEvent.ACTION_UP, keyCode, metaState))
    }

    override fun keyDown(keyCode: Int, metaState: Int) {
        connection()?.sendKeyEvent(keyEvent(SystemClock.uptimeMillis(), KeyEvent.ACTION_DOWN, keyCode, metaState))
    }

    override fun keyUp(keyCode: Int, metaState: Int) {
        connection()?.sendKeyEvent(keyEvent(SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, keyCode, metaState))
    }

    override fun performEditorAction(actionId: Int): Boolean = connection()?.performEditorAction(actionId) ?: false

    override fun performContextMenuAction(id: Int): Boolean = connection()?.performContextMenuAction(id) ?: false

    override fun setSelection(start: Int, end: Int): Boolean = connection()?.setSelection(start, end) ?: false

    override fun cursorCapsMode(reqModes: Int): Int = connection()?.getCursorCapsMode(reqModes) ?: 0

    override fun batch(edits: () -> Unit) {
        val ic = connection()
        ic?.beginBatchEdit()
        try {
            edits()
        } finally {
            ic?.endBatchEdit()
        }
    }

    private fun keyEvent(time: Long, action: Int, keyCode: Int, metaState: Int) = KeyEvent(
        time, time, action, keyCode, 0, metaState,
        KeyCharacterMap.VIRTUAL_KEYBOARD, 0,
        KeyEvent.FLAG_SOFT_KEYBOARD or KeyEvent.FLAG_KEEP_TOUCH_MODE,
    )

    private companion object {
        /** Each side of the cursor read at most this far, well under what one Binder call carries. */
        const val FIELD_TEXT_MAX = 64_000
    }
}
