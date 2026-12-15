package net.matasar.keyboard.settings

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ToolbarLayoutTest {

    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }

    @Test
    fun `default layout matches existing three left and three right buttons`() {
        assertEquals(
            listOf(ToolbarButtonId.SETTINGS, ToolbarButtonId.PASSWORDS, ToolbarButtonId.MACROS),
            ToolbarLayout.DEFAULT.left,
        )
        assertEquals(
            listOf(ToolbarButtonId.VOICE, ToolbarButtonId.PASTE, ToolbarButtonId.HIDE),
            ToolbarLayout.DEFAULT.right,
        )
        assertEquals(listOf(ToolbarButtonId.EMOJI, ToolbarButtonId.EMOTICONS), ToolbarLayout.DEFAULT.available())
        assertFalse(ToolbarButtonId.EMOJI in ToolbarLayout.DEFAULT)
        assertFalse(ToolbarButtonId.EMOTICONS in ToolbarLayout.DEFAULT)
    }

    @Test
    fun `sanitized removes duplicates, caps each side at four, and keeps settings`() {
        val dupes = ToolbarLayout(
            left = listOf(ToolbarButtonId.SETTINGS, ToolbarButtonId.MACROS, ToolbarButtonId.MACROS),
            right = listOf(ToolbarButtonId.SETTINGS, ToolbarButtonId.PASTE, ToolbarButtonId.PASTE),
        ).sanitized()
        assertEquals(listOf(ToolbarButtonId.SETTINGS, ToolbarButtonId.MACROS), dupes.left)
        assertEquals(listOf(ToolbarButtonId.PASTE), dupes.right)

        val oversized = ToolbarLayout(
            left = listOf(
                ToolbarButtonId.SETTINGS,
                ToolbarButtonId.PASSWORDS,
                ToolbarButtonId.MACROS,
                ToolbarButtonId.PASTE,
                ToolbarButtonId.HIDE,
            ),
            right = listOf(ToolbarButtonId.VOICE),
        ).sanitized()
        assertEquals(4, oversized.left.size)
        assertEquals(
            listOf(ToolbarButtonId.SETTINGS, ToolbarButtonId.PASSWORDS, ToolbarButtonId.MACROS, ToolbarButtonId.PASTE),
            oversized.left,
        )

        val noSettings = ToolbarLayout(
            left = listOf(ToolbarButtonId.PASSWORDS, ToolbarButtonId.MACROS, ToolbarButtonId.PASTE, ToolbarButtonId.HIDE),
            right = listOf(ToolbarButtonId.VOICE),
        ).sanitized()
        assertEquals(4, noSettings.left.size)
        assertEquals(ToolbarButtonId.SETTINGS, noSettings.left.first())
        assertTrue(ToolbarButtonId.SETTINGS in noSettings)

        // SETTINGS past the 4-item cap must still be restored, and an item truncated off left
        // must not be falsely dropped from right as a duplicate.
        val settingsPastCap = ToolbarLayout(
            left = listOf(
                ToolbarButtonId.PASSWORDS,
                ToolbarButtonId.MACROS,
                ToolbarButtonId.PASTE,
                ToolbarButtonId.VOICE,
                ToolbarButtonId.SETTINGS,
            ),
            right = listOf(ToolbarButtonId.HIDE),
        ).sanitized()
        assertTrue(ToolbarButtonId.SETTINGS in settingsPastCap)
        assertEquals(4, settingsPastCap.left.size)

        val truncatedNotDupe = ToolbarLayout(
            left = listOf(
                ToolbarButtonId.SETTINGS,
                ToolbarButtonId.PASSWORDS,
                ToolbarButtonId.MACROS,
                ToolbarButtonId.PASTE,
                ToolbarButtonId.HIDE,
            ),
            right = listOf(ToolbarButtonId.HIDE),
        ).sanitized()
        assertEquals(listOf(ToolbarButtonId.HIDE), truncatedNotDupe.right)
    }

    @Test
    fun `adding and removing enforce no duplicates, max four per side, and non-removable settings`() {
        var layout = ToolbarLayout.DEFAULT
        assertFalse(layout.canRemove(ToolbarButtonId.SETTINGS))
        assertEquals(layout, layout.remove(ToolbarButtonId.SETTINGS))

        assertTrue(layout.canRemove(ToolbarButtonId.MACROS))
        layout = layout.remove(ToolbarButtonId.MACROS)
        assertEquals(listOf(ToolbarButtonId.MACROS, ToolbarButtonId.EMOJI, ToolbarButtonId.EMOTICONS), layout.available())
        assertFalse(layout.canAdd(ToolbarSide.LEFT, ToolbarButtonId.SETTINGS))

        layout = layout.add(ToolbarSide.RIGHT, ToolbarButtonId.MACROS)
        assertEquals(4, layout.right.size)
        assertEquals(ToolbarButtonId.MACROS, layout.right.last())

        // Right is now full at 4; another button cannot be added or moved there.
        val afterRemove = layout.remove(ToolbarButtonId.PASSWORDS)
        assertFalse(afterRemove.canAdd(ToolbarSide.RIGHT, ToolbarButtonId.PASSWORDS))
        assertEquals(afterRemove, afterRemove.add(ToolbarSide.RIGHT, ToolbarButtonId.PASSWORDS))
        assertFalse(afterRemove.canMoveToOtherSide(ToolbarButtonId.SETTINGS))
    }

    @Test
    fun `reordering and moving to the other side preserve order and work for settings`() {
        val movedWithin = ToolbarLayout.DEFAULT.move(ToolbarSide.LEFT, 0, 1)
        assertEquals(
            listOf(ToolbarButtonId.PASSWORDS, ToolbarButtonId.SETTINGS, ToolbarButtonId.MACROS),
            movedWithin.left,
        )
        // Out of bounds move is a no-op.
        assertEquals(ToolbarLayout.DEFAULT, ToolbarLayout.DEFAULT.move(ToolbarSide.LEFT, 0, -1))
        assertEquals(ToolbarLayout.DEFAULT, ToolbarLayout.DEFAULT.move(ToolbarSide.LEFT, 2, 1))

        val settingsOnRight = ToolbarLayout.DEFAULT.moveToOtherSide(ToolbarButtonId.SETTINGS)
        assertEquals(listOf(ToolbarButtonId.PASSWORDS, ToolbarButtonId.MACROS), settingsOnRight.left)
        assertEquals(
            listOf(ToolbarButtonId.VOICE, ToolbarButtonId.PASTE, ToolbarButtonId.HIDE, ToolbarButtonId.SETTINGS),
            settingsOnRight.right,
        )
    }

    @Test
    fun `codec round-trips sides including empty and ignores unknown entries`() {
        assertEquals("", ToolbarLayout.encodeSide(emptyList()))
        assertEquals(emptyList(), ToolbarLayout.decodeSide(""))
        val encoded = ToolbarLayout.encodeSide(listOf(ToolbarButtonId.SETTINGS, ToolbarButtonId.PASTE))
        assertEquals(listOf(ToolbarButtonId.SETTINGS, ToolbarButtonId.PASTE), ToolbarLayout.decodeSide(encoded))
        assertEquals(
            listOf(ToolbarButtonId.SETTINGS, ToolbarButtonId.HIDE),
            ToolbarLayout.decodeSide("SETTINGS,FUTURE_BUTTON,HIDE"),
        )
        assertEquals(
            ToolbarLayout.DEFAULT,
            json.decodeFromString(ToolbarLayout.serializer(), json.encodeToString(ToolbarLayout.serializer(), ToolbarLayout.DEFAULT)),
        )
        // A backup from a newer version with an unknown button name drops only the unknown name.
        assertEquals(
            ToolbarLayout(left = listOf(ToolbarButtonId.SETTINGS), right = listOf(ToolbarButtonId.HIDE)),
            json.decodeFromString(
                ToolbarLayout.serializer(),
                """{"left":["SETTINGS","FUTURE_BTN"],"right":["HIDE","ANOTHER_FUTURE"]}""",
            ),
        )
    }

    @Test
    fun `foldSide collapses only the larger side, left on tie, and never a side with one or fewer`() {
        val one = listOf(ToolbarButtonId.SETTINGS)
        val two = listOf(ToolbarButtonId.SETTINGS, ToolbarButtonId.MACROS)
        val three = listOf(ToolbarButtonId.SETTINGS, ToolbarButtonId.PASSWORDS, ToolbarButtonId.MACROS)
        val rightThree = listOf(ToolbarButtonId.VOICE, ToolbarButtonId.PASTE, ToolbarButtonId.HIDE)
        val rightTwo = listOf(ToolbarButtonId.PASTE, ToolbarButtonId.HIDE)
        val rightFour = listOf(ToolbarButtonId.VOICE, ToolbarButtonId.PASTE, ToolbarButtonId.HIDE, ToolbarButtonId.MACROS)

        // Tie of 3 vs 3 -> left.
        assertEquals(ToolbarSide.LEFT, foldSide(three, rightThree))
        // Left bigger (3 vs 2) -> left.
        assertEquals(ToolbarSide.LEFT, foldSide(three, rightTwo))
        // Right bigger (2 vs 4) -> right.
        assertEquals(ToolbarSide.RIGHT, foldSide(two, rightFour))
        // Tie of 2 vs 2 -> left.
        assertEquals(ToolbarSide.LEFT, foldSide(two, rightTwo))
        // Largest side <= 1 -> never folds.
        assertNull(foldSide(one, listOf(ToolbarButtonId.HIDE)))
        assertNull(foldSide(one, emptyList()))
        assertNull(foldSide(emptyList(), one))
        assertNull(foldSide(emptyList(), emptyList()))
        // One side empty, other has 2 -> folds the non-empty side.
        assertEquals(ToolbarSide.RIGHT, foldSide(emptyList(), rightTwo))
        assertEquals(ToolbarSide.LEFT, foldSide(two, emptyList()))
    }
}
