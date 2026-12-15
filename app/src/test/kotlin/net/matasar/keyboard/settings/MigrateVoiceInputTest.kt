package net.matasar.keyboard.settings

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MigrateVoiceInputTest {

    private val voiceInput = booleanPreferencesKey("voice_input")
    private val toolbarLeft = stringPreferencesKey("toolbar_left")
    private val toolbarRight = stringPreferencesKey("toolbar_right")

    @Test
    fun `voice_input false drops the key and removes voice from the default toolbar`() = runBlocking {
        val stored = preferencesOf(voiceInput to false)
        assertTrue(MigrateVoiceInputToToolbar.shouldMigrate(stored))
        val migrated = MigrateVoiceInputToToolbar.migrate(stored)
        assertNull(migrated[voiceInput])
        assertEquals(ToolbarLayout.encodeSide(ToolbarLayout.DEFAULT_LEFT), migrated[toolbarLeft])
        assertEquals(
            ToolbarLayout.encodeSide(listOf(ToolbarButtonId.PASTE, ToolbarButtonId.HIDE)),
            migrated[toolbarRight],
        )
        assertFalse(MigrateVoiceInputToToolbar.shouldMigrate(migrated))
    }

    @Test
    fun `voice_input true simply drops the key and keeps default toolbar`() = runBlocking {
        val stored = preferencesOf(voiceInput to true)
        assertTrue(MigrateVoiceInputToToolbar.shouldMigrate(stored))
        val migrated = MigrateVoiceInputToToolbar.migrate(stored)
        assertNull(migrated[voiceInput])
        assertNull(migrated[toolbarLeft])
        assertNull(migrated[toolbarRight])
        assertFalse(MigrateVoiceInputToToolbar.shouldMigrate(migrated))
    }

    @Test
    fun `existing toolbar keys are preserved when voice_input is dropped`() = runBlocking {
        val stored = preferencesOf(
            voiceInput to false,
            toolbarLeft to "SETTINGS",
            toolbarRight to "HIDE",
        )
        val migrated = MigrateVoiceInputToToolbar.migrate(stored)
        assertNull(migrated[voiceInput])
        assertEquals("SETTINGS", migrated[toolbarLeft])
        assertEquals("HIDE", migrated[toolbarRight])
    }
}
