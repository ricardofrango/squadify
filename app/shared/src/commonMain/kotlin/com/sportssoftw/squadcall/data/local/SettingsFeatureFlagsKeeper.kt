package com.sportssoftw.squadcall.data.local

import com.russhwolf.settings.Settings
import com.russhwolf.settings.set
import com.sportssoftw.squadcall.domain.config.FeatureFlagsKeeper
import com.sportssoftw.squadcall.model.FeatureFlags
import kotlinx.serialization.json.Json

/** Keeps the last flags in the app's settings as JSON; a text that can't be read counts as none kept. */
class SettingsFeatureFlagsKeeper(private val settings: Settings) : FeatureFlagsKeeper {
    private val json = Json { ignoreUnknownKeys = true }

    override fun read(): FeatureFlags? = settings.getStringOrNull(KEY)?.let {
        try {
            json.decodeFromString<FeatureFlags>(it)
        } catch (e: Exception) {
            null
        }
    }

    override fun write(flags: FeatureFlags?) {
        if (flags == null) settings.remove(KEY) else settings[KEY] = json.encodeToString(FeatureFlags.serializer(), flags)
    }

    private companion object {
        const val KEY = "feature_flags"
    }
}
