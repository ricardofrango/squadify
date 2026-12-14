package com.sportssoftw.squadcall.data.local

import com.russhwolf.settings.Settings
import com.russhwolf.settings.set
import com.sportssoftw.squadcall.data.cache.CacheStorage

/**
 * Keeps the response cache between runs in the app's own settings (SharedPreferences, UserDefaults, localStorage), so
 * one implementation serves every platform (TECHNICAL_DECISIONS §95). It holds one text: the entries as JSON.
 */
class SettingsCacheStorage(private val settings: Settings) : CacheStorage {
    override fun read(): String? = settings.getStringOrNull(KEY)

    override fun write(text: String?) {
        if (text == null) settings.remove(KEY) else settings[KEY] = text
    }

    private companion object {
        const val KEY = "response_cache"
    }
}
