package net.matasar.keyboard.layout

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EmojisTest {

    @Test
    fun `catalog has standard non-empty categories with unique emojis per category`() {
        assertTrue(Emojis.categories.size >= 8)
        for (category in Emojis.categories) {
            assertTrue(category.id.isNotBlank())
            assertTrue(category.icon.isNotBlank())
            assertTrue(category.emojis.isNotEmpty(), "Category ${category.id} must not be empty")
            assertEquals(
                category.emojis.size,
                category.emojis.distinct().size,
                "Category ${category.id} contains duplicate emojis",
            )
        }
        val all = Emojis.categories.flatMap { it.emojis }
        assertTrue(all.size >= 300, "Catalog should cover a broad standard emoji set, got ${all.size}")
        assertTrue("😀" in all)
        assertTrue("👍" in all)
        assertTrue("❤️" in all)
    }

    @Test
    fun `available filters unsupported glyphs and drops empty categories`() {
        val supported = setOf("😀", "😂", "👍")
        val filtered = Emojis.available { it in supported }
        assertTrue(filtered.isNotEmpty())
        assertTrue(filtered.all { it.emojis.isNotEmpty() })
        assertEquals(supported, filtered.flatMap { it.emojis }.toSet())
        assertFalse(filtered.any { "🚀" in it.emojis })
    }

    @Test
    fun `available returns empty list when nothing renders`() {
        assertEquals(emptyList(), Emojis.available { false })
    }
}
