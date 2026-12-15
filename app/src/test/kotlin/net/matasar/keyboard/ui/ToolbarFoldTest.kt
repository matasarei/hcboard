package net.matasar.keyboard.ui

import net.matasar.keyboard.settings.ToolbarButtonId
import net.matasar.keyboard.settings.ToolbarSide
import net.matasar.keyboard.settings.foldSide
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ToolbarFoldTest {

    @Test
    fun `an open sheet unfolds whichever side holds its button, including a folded right side`() {
        val left = listOf(ToolbarButtonId.PASTE, ToolbarButtonId.HIDE)
        val right = listOf(ToolbarButtonId.SETTINGS, ToolbarButtonId.PASSWORDS, ToolbarButtonId.MACROS)
        assertEquals(ToolbarSide.RIGHT, foldSide(left, right))

        assertTrue(right.hasOpenSheet(sheetOpen = false, macroSheetOpen = false, settingsSheetOpen = true))
        assertTrue(right.hasOpenSheet(sheetOpen = true, macroSheetOpen = false, settingsSheetOpen = false))
        assertTrue(right.hasOpenSheet(sheetOpen = false, macroSheetOpen = true, settingsSheetOpen = false))
        assertFalse(right.hasOpenSheet(sheetOpen = false, macroSheetOpen = false, settingsSheetOpen = false))
        assertFalse(left.hasOpenSheet(sheetOpen = true, macroSheetOpen = true, settingsSheetOpen = true))

        val rightWithEmoji = listOf(ToolbarButtonId.PASTE, ToolbarButtonId.HIDE, ToolbarButtonId.EMOJI)
        assertTrue(rightWithEmoji.hasOpenSheet(sheetOpen = false, macroSheetOpen = false, settingsSheetOpen = false, emojiBalloonOpen = true))
        assertFalse(left.hasOpenSheet(sheetOpen = false, macroSheetOpen = false, settingsSheetOpen = false, emojiBalloonOpen = true))

        val rightWithEmoticons = listOf(ToolbarButtonId.PASTE, ToolbarButtonId.HIDE, ToolbarButtonId.EMOTICONS)
        assertTrue(rightWithEmoticons.hasOpenSheet(sheetOpen = false, macroSheetOpen = false, settingsSheetOpen = false, emoticonBalloonOpen = true))
        assertFalse(left.hasOpenSheet(sheetOpen = false, macroSheetOpen = false, settingsSheetOpen = false, emoticonBalloonOpen = true))
    }
}
