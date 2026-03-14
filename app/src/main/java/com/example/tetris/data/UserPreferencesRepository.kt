package com.example.tetris.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/** Repository simple utilisant Preferences DataStore pour stocker le high score. */
class UserPreferencesRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>
) {
    companion object {
        private val HIGH_SCORE_KEY = intPreferencesKey("high_score")
    }


    val highScore: Flow<Int> = dataStore.data.map { prefs -> prefs[HIGH_SCORE_KEY] ?: 0 }

    suspend fun updateHighScoreIfHigher(candidate: Int) {
        dataStore.edit { prefs ->
            val current = prefs[HIGH_SCORE_KEY] ?: 0
            if (candidate > current) prefs[HIGH_SCORE_KEY] = candidate
        }
    }
}

