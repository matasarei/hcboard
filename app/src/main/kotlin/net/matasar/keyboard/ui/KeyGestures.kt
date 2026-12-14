package net.matasar.keyboard.ui

import android.os.SystemClock
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.withTimeoutOrNull
import net.matasar.keyboard.input.glide.GlideGesture

/** What a long press did: opened something the finger steers, did its own thing, or nothing. */
enum class LongPressResult { STEER, HANDLED, NONE }

/** What a key reports about a finger on it. Positions are local to the key. */
interface KeyGestureListener {
    fun onPressStart()
    fun onPressEnd(tap: Boolean = false)
    fun onLongPress(): LongPressResult
    fun onLongPressMove(position: Offset)
    fun onLongPressRelease(position: Offset)

    /** The system took the pointer mid-steer (a navigation gesture, a window change): undo, do not commit. */
    fun onLongPressCancel()
}

/**
 * One finger on one key: press, then either a tap on release, or a long press followed by
 * steering until release. Each key handles only its own pointer, so a second finger on another
 * key is that key's own gesture, which is what chording needs.
 *
 * The keyboard's glide detector runs on the same pass, earlier, and consumes the pointer once a
 * press has become a glide; a consumed change ends this gesture without a tap. With
 * [movedCancelsLongPress] (letter keys, where a glide may start), a finger that has set off — a
 * third of the key's width, [GlideGesture.MOVED_FRACTION], the glide's own rule — before the
 * long-press timeout is no long press: it types on release, or the glide takes it.
 */
fun Modifier.keyGestures(
    key: Any,
    longPressMs: Long,
    listener: KeyGestureListener,
    movedCancelsLongPress: Boolean = false,
    horizontalInsetPx: Float = 0f,
): Modifier =
    pointerInput(key, listener, movedCancelsLongPress, horizontalInsetPx) {
        awaitEachGesture {
            var down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (down.isConsumed) return@awaitEachGesture
            down.consume()
            listener.onPressStart()

            var ended = false
            var steering = false
            try {
                var longPressed = false
                var up = false
                var setOff = false
                val setOffPx = (size.width - horizontalInsetPx * 2).coerceAtLeast(0f) * GlideGesture.MOVED_FRACTION
                // Pointer timestamps are on the uptime clock; compare against the same clock.
                var deadline = down.uptimeMillis + longPressMs
                while (!up && !longPressed) {
                    val remaining = deadline - SystemClock.uptimeMillis()
                    val event = if (setOff) {
                        awaitPointerEvent(PointerEventPass.Initial)
                    } else {
                        withTimeoutOrNull(remaining.coerceAtLeast(1)) { awaitPointerEvent(PointerEventPass.Initial) }
                    }
                    if (event == null) {
                        longPressed = true
                    } else {
                        // A second thumb can land on this same letter before the first
                        // lifts. Finish the first tap and follow the new pointer independently.
                        val next = if (movedCancelsLongPress && event.changes.size > 1)
                            event.changes.firstOrNull { !it.previousPressed && it.pressed && !it.isConsumed }
                        else null
                        if (next != null) {
                            listener.onPressEnd(tap = true)
                            down = next
                            next.consume()
                            listener.onPressStart()
                            deadline = next.uptimeMillis + longPressMs
                            setOff = false
                            continue
                        }
                        val change = event.changes.firstOrNull { it.id == down.id } ?: continue
                        if (change.isConsumed) {
                            // The glide detector took this finger: no tap, just release the key.
                            ended = true
                            listener.onPressEnd()
                            return@awaitEachGesture
                        }
                        change.consume()
                        if (!change.pressed) up = true
                        if (movedCancelsLongPress && (change.position - down.position).getDistance() >= setOffPx) setOff = true
                    }
                }

                if (up) {
                    ended = true
                    listener.onPressEnd(tap = true)
                    return@awaitEachGesture
                }

                val result = listener.onLongPress()
                steering = result == LongPressResult.STEER
                var last = down.position
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: continue
                    if (change.isConsumed) {
                        // A consumed change here is a cancellation: the pointer went to the system
                        // (Samsung's gesture bar sits right under the space bar) or to another
                        // handler. Whatever the long press opened must close, or the trackpad
                        // stays on with the finger already gone.
                        ended = true
                        listener.onPressEnd()
                        if (steering) listener.onLongPressCancel()
                        return@awaitEachGesture
                    }
                    change.consume()
                    last = change.position
                    if (!change.pressed) break
                    if (steering) listener.onLongPressMove(last)
                }
                ended = true
                listener.onPressEnd(tap = result == LongPressResult.NONE)
                if (steering) listener.onLongPressRelease(last)
            } finally {
                // The gesture was cancelled with no event to say so: the key's handler restarted
                // under the finger (another key took its place in the rows) or the key left the
                // layout. The press still ends, or a repeat it started never stops.
                if (!ended) {
                    listener.onPressEnd()
                    if (steering) listener.onLongPressCancel()
                }
            }
        }
    }
