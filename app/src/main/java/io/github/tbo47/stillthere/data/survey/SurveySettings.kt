package io.github.tbo47.stillthere.data.survey

import android.content.Context
import androidx.core.content.edit
import io.github.tbo47.stillthere.core.survey.UseDays
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * What the user has chosen about the survey, and what the app remembers about it.
 *
 * @property paused                nothing is recorded until the app is next started
 * @property wifi                  record Wi-Fi networks
 * @property cells                 record cell towers
 * @property wifiOnly              send scans only while the phone is on Wi-Fi
 * @property token                 the user's OpenCelliD access token, empty when there is none
 * @property introSeen             the explanation of the survey was shown and answered
 * @property useDays               on how many days the app was used
 * @property throttleHintDay       what [useDays] counted when the suggestion about Android's Wi-Fi
 *                                 scan limit was last shown; 0 when it never was
 * @property sent                  how many scans the databases have taken so far
 *
 * Recording is on by default: BeaconDB needs no account and no token. The explanation shown once
 * asks for it, with a switch that is on to begin with; until it is answered nothing runs.
 */
data class SurveyPrefs(
    val paused: Boolean = false,
    val wifi: Boolean = true,
    val cells: Boolean = true,
    val wifiOnly: Boolean = false,
    val token: String = "",
    val introSeen: Boolean = false,
    val useDays: UseDays = UseDays(),
    val throttleHintDay: Int = 0,
    val sent: Long = 0,
) {
    /** Something is to be recorded, now or after a pause. */
    val wanted: Boolean get() = wifi || cells

    /** Recording goes on whenever the app is on screen: asked for, wanted and not paused. */
    val recording: Boolean get() = introSeen && wanted && !paused

    /**
     * The question of the explanation was answered. A no switches both kinds of recording off. A
     * yes keeps a choice made earlier in the settings (only cell towers, say), and switches both
     * on when neither was.
     */
    fun introAnswered(send: Boolean): SurveyPrefs = when {
        !send -> copy(introSeen = true, wifi = false, cells = false)
        wanted -> copy(introSeen = true)
        else -> copy(introSeen = true, wifi = true, cells = true)
    }
}

/** [SurveyPrefs] in the key-value store `survey`. Changes are announced through [state]. */
class SurveySettings(context: Context) {
    private val prefs = context.getSharedPreferences("survey", Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(read())
    val state: StateFlow<SurveyPrefs> = _state

    val value: SurveyPrefs get() = _state.value

    @Synchronized
    fun update(change: (SurveyPrefs) -> SurveyPrefs) {
        val next = change(_state.value)
        if (next == _state.value) return
        prefs.edit {
            putBoolean(PAUSED, next.paused)
            putBoolean(WIFI, next.wifi)
            putBoolean(CELLS, next.cells)
            putBoolean(WIFI_ONLY, next.wifiOnly)
            putString(TOKEN, next.token)
            putBoolean(INTRO_SEEN, next.introSeen)
            putInt(USE_DAYS, next.useDays.count)
            putString(LAST_USE_DAY, next.useDays.lastDay)
            putInt(THROTTLE_HINT_DAY, next.throttleHintDay)
            putLong(SENT, next.sent)
        }
        _state.value = next
    }

    private fun read() = SurveyPrefs(
        paused = prefs.getBoolean(PAUSED, false),
        wifi = prefs.getBoolean(WIFI, true),
        cells = prefs.getBoolean(CELLS, true),
        wifiOnly = prefs.getBoolean(WIFI_ONLY, false),
        token = prefs.getString(TOKEN, "").orEmpty(),
        introSeen = prefs.getBoolean(INTRO_SEEN, false),
        useDays = UseDays(prefs.getInt(USE_DAYS, 0), prefs.getString(LAST_USE_DAY, null)),
        throttleHintDay = prefs.getInt(THROTTLE_HINT_DAY, 0),
        sent = prefs.getLong(SENT, 0),
    )

    private companion object {
        const val PAUSED = "paused"
        const val WIFI = "wifi"
        const val CELLS = "cells"
        const val WIFI_ONLY = "wifi_only"
        const val TOKEN = "opencellid_token"
        const val INTRO_SEEN = "intro_seen"
        const val USE_DAYS = "use_days"
        const val LAST_USE_DAY = "last_use_day"
        const val THROTTLE_HINT_DAY = "throttle_hint_day"
        const val SENT = "sent"
    }
}
