package com.remotework.tracker

import android.content.Context
import android.content.SharedPreferences
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The light/dark choice (1.3.0) is a new optional field: states of older versions load unchanged. */
class ThemeModeStateTest {

    private val store = mutableMapOf<String, String>()

    private fun newRepository(): TrackerRepository {
        val editor = mock(SharedPreferences.Editor::class.java)
        `when`(editor.putString(any(), any())).thenAnswer { store[it.arguments[0] as String] = it.arguments[1] as String; editor }
        `when`(editor.remove(any())).thenAnswer { store.remove(it.arguments[0] as String); editor }
        val prefs = mock(SharedPreferences::class.java)
        `when`(prefs.getString(any(), any())).thenAnswer { store[it.arguments[0] as String] }
        `when`(prefs.edit()).thenReturn(editor)
        val context = mock(Context::class.java)
        `when`(context.getSharedPreferences(any(), anyInt())).thenReturn(prefs)
        return TrackerRepository(LocalStorage(context))
    }

    @Test
    fun anOlderStateWithoutThemeModeLoadsWithItsDarkMode() {
        val repo = newRepository()
        repo.saveState(repo.loadState().copy(darkMode = true, language = "en"))
        // as written by an older version: no "themeMode" key at all
        store["tracker_state"] = store.getValue("tracker_state").replace(Regex(""",?\s*"themeMode"\s*:\s*null"""), "")
        assertFalse(store.getValue("tracker_state").contains("themeMode"))
        val loaded = repo.loadState()
        assertNull(loaded.themeMode)
        assertTrue(loaded.darkMode)
        assertEquals("en", loaded.language)
    }

    @Test
    fun theChoiceIsSavedAndRestored() {
        val repo = newRepository()
        repo.saveState(repo.loadState().copy(themeMode = "light"))
        assertEquals("light", repo.loadState().themeMode)
        val backup = repo.serializeState(repo.loadState().copy(themeMode = "dark", darkMode = true))
        assertEquals("dark", repo.deserializeState(backup)?.themeMode)
    }
}
