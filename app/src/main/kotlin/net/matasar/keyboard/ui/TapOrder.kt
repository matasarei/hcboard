package net.matasar.keyboard.ui

import net.matasar.keyboard.layout.Key
import net.matasar.keyboard.layout.KeyAction

/**
 * Overlapping taps are ordered by contact, not by which thumb lifts first.
 * Flush older ordinary keys on release without waiting for a timer. Modifiers
 * stay held for chords, while cancelled gestures never dispatch a pending tap.
 * Each button passes its original key instance, even across recompositions.
 */
internal class TapOrder(private val dispatch: (Key) -> Unit) {
    private val pending = ArrayList<Key>(4)
    private var repeating: Key? = null

    private fun ordered(key: Key) = when (key.action) {
        is KeyAction.Letter, is KeyAction.Text, KeyAction.Space, KeyAction.Enter, KeyAction.Backspace -> true
        else -> false
    }

    fun down(key: Key) {
        if (ordered(key)) pending.add(key)
    }

    fun canHold(key: Key) = !ordered(key) || pending.any { it === key }

    /** Flush every pending key in contact order (e.g. before a modifier press starts a chord). */
    fun flush() {
        while (pending.isNotEmpty()) dispatch(pending.removeAt(0))
    }

    /** Flush older pending keys and remove [key] when a long-press action takes over. */
    fun beginHold(key: Key) {
        if (!ordered(key)) {
            if (key.action !is KeyAction.Modifier) flush()
            return
        }
        if (pending.none { it === key }) return
        flushBefore(key)
        pending.removeAt(0)
    }

    fun startRepeat(key: Key): Boolean {
        if (!ordered(key)) {
            flush()
            return true
        }
        if (repeating === key) return true
        if (!canHold(key)) return false
        flushBefore(key)
        pending.removeAt(0)
        repeating = key
        return true
    }

    private fun flushBefore(key: Key) {
        while (pending.isNotEmpty() && pending.first() !== key) dispatch(pending.removeAt(0))
    }

    fun end(key: Key, tap: Boolean) {
        if (repeating === key) repeating = null
        if (!ordered(key)) {
            if (tap) {
                if (key.action !is KeyAction.Modifier) flush()
                dispatch(key)
            }
            return
        }
        val index = pending.indexOfFirst { it === key }
        if (index < 0) return
        if (!tap) {
            pending.removeAt(index)
            return
        }
        flushBefore(key)
        dispatch(pending.removeAt(0))
    }
}
