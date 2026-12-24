package com.deepseek.novelvault.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsStoreTest {

    private class InMemoryStorage(
        private val strings: MutableMap<String, String> = mutableMapOf(),
        private val booleans: MutableMap<String, Boolean> = mutableMapOf(),
    ) : SettingsStorage {
        override fun getString(key: String): String? = strings[key]

        override fun getBoolean(key: String, defaultValue: Boolean): Boolean =
            booleans[key] ?: defaultValue

        override fun putString(key: String, value: String) {
            strings[key] = value
        }

        override fun putBoolean(key: String, value: Boolean) {
            booleans[key] = value
        }
    }

    @Test
    fun defaultsAreSystemStandardAndDynamicColorOn() {
        val store = SharedPreferencesSettingsStore(InMemoryStorage())

        assertEquals(ThemeMode.SYSTEM, store.settings.value.themeMode)
        assertEquals(FontScale.STANDARD, store.settings.value.fontScale)
        assertTrue(store.settings.value.dynamicColor)
        assertEquals(0.9f, FontScale.SMALL.scale, 0.0001f)
        assertEquals(1.0f, FontScale.STANDARD.scale, 0.0001f)
        assertEquals(1.15f, FontScale.LARGE.scale, 0.0001f)
    }

    @Test
    fun writesArePersistedAndSurviveNewStoreInstance() {
        val storage = InMemoryStorage()
        val first = SharedPreferencesSettingsStore(storage)

        first.setThemeMode(ThemeMode.DARK)
        first.setFontScale(FontScale.LARGE)
        first.setDynamicColor(false)

        assertEquals(ThemeMode.DARK, first.settings.value.themeMode)
        val second = SharedPreferencesSettingsStore(storage)
        assertEquals(ThemeMode.DARK, second.settings.value.themeMode)
        assertEquals(FontScale.LARGE, second.settings.value.fontScale)
        assertFalse(second.settings.value.dynamicColor)
    }

    @Test
    fun invalidStoredValuesFallBackToDefaults() {
        val storage = InMemoryStorage(
            strings = mutableMapOf(
                SettingsCodec.KEY_THEME to "SEPIA",
                SettingsCodec.KEY_FONT_SCALE to "HUGE",
            ),
            booleans = mutableMapOf(SettingsCodec.KEY_DYNAMIC_COLOR to false),
        )
        val store = SharedPreferencesSettingsStore(storage)

        assertEquals(ThemeMode.SYSTEM, store.settings.value.themeMode)
        assertEquals(FontScale.STANDARD, store.settings.value.fontScale)
        assertFalse(store.settings.value.dynamicColor)
    }

    @Test
    fun codecDecodesKnownValuesAndFallsBackOnNull() {
        assertEquals(ThemeMode.LIGHT, SettingsCodec.decodeTheme("LIGHT"))
        assertEquals(ThemeMode.SYSTEM, SettingsCodec.decodeTheme(null))
        assertEquals(FontScale.SMALL, SettingsCodec.decodeFontScale("SMALL"))
        assertEquals(FontScale.STANDARD, SettingsCodec.decodeFontScale("unknown"))
        assertEquals("DARK", SettingsCodec.encodeTheme(ThemeMode.DARK))
        assertEquals("LARGE", SettingsCodec.encodeFontScale(FontScale.LARGE))
    }
}
