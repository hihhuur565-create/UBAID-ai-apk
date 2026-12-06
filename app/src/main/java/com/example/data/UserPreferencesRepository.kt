package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "raahbar_prefs")

enum class AssistantLanguage(val code: String, val displayLabel: String) {
    ROMAN_URDU("roman_urdu", "Roman Urdu"),
    ENGLISH("english", "English"),
    URDU("urdu", "اردو");

    companion object {
        fun fromCode(code: String?): AssistantLanguage =
            entries.firstOrNull { it.code == code } ?: ROMAN_URDU
    }
}

data class UserPreferences(
    val language: AssistantLanguage = AssistantLanguage.ROMAN_URDU,
    val voiceReplyEnabled: Boolean = false,
    val confirmSensitiveActions: Boolean = true,
    val darkTheme: Boolean = true,
    val savedFolderUri: String? = null
)

class UserPreferencesRepository(private val context: Context) {
    private object Keys {
        val LANGUAGE = stringPreferencesKey("assistant_language")
        val VOICE_REPLY = booleanPreferencesKey("voice_reply_enabled")
        val CONFIRM_SENSITIVE = booleanPreferencesKey("confirm_sensitive_actions")
        val DARK_THEME = booleanPreferencesKey("dark_theme")
        val SAVED_FOLDER_URI = stringPreferencesKey("saved_folder_uri")
    }

    val preferencesFlow: Flow<UserPreferences> = context.dataStore.data.map { prefs ->
        UserPreferences(
            language = AssistantLanguage.fromCode(prefs[Keys.LANGUAGE]),
            voiceReplyEnabled = prefs[Keys.VOICE_REPLY] ?: false,
            confirmSensitiveActions = prefs[Keys.CONFIRM_SENSITIVE] ?: true,
            darkTheme = prefs[Keys.DARK_THEME] ?: true,
            savedFolderUri = prefs[Keys.SAVED_FOLDER_URI]
        )
    }

    suspend fun setLanguage(language: AssistantLanguage) {
        context.dataStore.edit { it[Keys.LANGUAGE] = language.code }
    }

    suspend fun setVoiceReplyEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.VOICE_REPLY] = enabled }
    }

    suspend fun setConfirmSensitiveActions(enabled: Boolean) {
        context.dataStore.edit { it[Keys.CONFIRM_SENSITIVE] = enabled }
    }

    suspend fun setDarkTheme(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DARK_THEME] = enabled }
    }

    suspend fun setSavedFolderUri(uri: String?) {
        context.dataStore.edit { prefs ->
            if (uri == null) {
                prefs.remove(Keys.SAVED_FOLDER_URI)
            } else {
                prefs[Keys.SAVED_FOLDER_URI] = uri
            }
        }
    }
}
