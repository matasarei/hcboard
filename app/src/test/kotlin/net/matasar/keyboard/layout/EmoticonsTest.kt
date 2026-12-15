package net.matasar.keyboard.layout

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class EmoticonsTest {

    @Test
    fun `catalog has classic and kaomoji categories with unique non-blank entries`() {
        assertEquals(listOf("classic", "kaomoji"), Emoticons.categories.map { it.id })
        for (category in Emoticons.categories) {
            assertTrue(category.tabText.isNotBlank())
            assertTrue(category.items.size >= 30, "Category ${category.id} should have a rich popular set")
            assertTrue(category.items.all { it.isNotBlank() })
            assertEquals(
                category.items.size,
                category.items.distinct().size,
                "Category ${category.id} contains duplicate emoticons",
            )
        }
        val classic = Emoticons.categories.first { it.id == "classic" }.items
        val kaomoji = Emoticons.categories.first { it.id == "kaomoji" }.items
        assertTrue(":-)" in classic)
        assertTrue("<3" in classic)
        assertTrue("""¯\_(ツ)_/¯""" in kaomoji)
        assertTrue("(╯°□°)╯︵ ┻━┻" in kaomoji)
    }
}
