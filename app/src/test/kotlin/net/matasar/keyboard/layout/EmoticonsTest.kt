package net.matasar.keyboard.layout

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EmoticonsTest {

    @Test
    fun `curated list has short simple smiles first, top kaomoji next, and no duplicates`() {
        val items = Emoticons.all
        assertEquals(39, items.size)
        assertTrue(items.all { it.isNotBlank() })
        assertEquals(items.size, items.distinct().size, "Emoticons.all contains duplicates")

        // Short classic forms only (no redundant nose duplicates like :-)).
        assertEquals(":)", items.first())
        assertFalse(":-)" in items)
        assertFalse(":-D" in items)
        assertFalse(":-(" in items)

        // Most popular kaomoji come right after the simple smiles.
        val shrugIndex = items.indexOf("""¯\_(ツ)_/¯""")
        val lennyIndex = items.indexOf("( ͡° ͜ʖ ͡°)")
        val flipIndex = items.indexOf("(╯°□°)╯︵ ┻━┻")
        assertTrue(shrugIndex in 15..20, "Shrug should appear right after simple smiles, was at $shrugIndex")
        assertTrue(lennyIndex > shrugIndex)
        assertTrue(flipIndex > lennyIndex)
    }
}
