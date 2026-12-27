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
 * @property useDays               on how many days the app was used
 * @property decidedDay            what [useDays] counted when the user last said what is to be
 *                                 recorded, by answering the invitation or with a switch of the
 *                                 settings; 0 when they never did
 * @property throttleHintDay       what [useDays] counted when the suggestion about Android's Wi-Fi
 *                                 scan limit was last shown; 0 when it never was
 * @property sent                  how many scans the databases have taken so far
 *
 * Recording is off by default, and nothing about it is asked when the app is first started. It
 * is switched on in the settings, or by a yes to the invitation that somebody who uses the app
 * often gets every now and then.
 */
data class SurveyPrefs(
    val paused: Boolean = false,
    val wifi: Boolean = false,
    val cells: Boolean = false,
    val wifiOnly: Boolean = false,
    val token: String = "",
    val useDays: UseDays = UseDays(),
    val decidedDay: Int = 0,
    val throttleHintDay: Int = 0,
    val sent: Long = 0,
) {
    /** Something is to be recorded, now or after a pause. */
    val wanted: Boolean get() = wifi || cells

    /** Recording goes on whenever the app is on screen: wanted and not paused. */
    val recording: Boolean get() = wanted && !paused

    /**
     * The user has just said what is to be recorded. The invitation and the suggestion about
     * Android's scan limit count their days from here.
     */
    fun decided(): SurveyPrefs = copy(decidedDay = useDays.count.coerceAtLeast(1))

    /** The invitation was answered. A yes switches both kinds of recording on. */
    fun invited(accept: Boolean): SurveyPrefs =
        (if (accept) copy(wifi = true, cells = true) else this).decided()

    /**
     * What an installation keeps from a version (up to 0.3) that put the question when the app was
     * first started, with recording on unless the user said no.
     *
     * @param answered that question was answered
     */
    fun afterQuestionAtFirstStart(answered: Boolean): SurveyPrefs = when {
        // Never said yes: nothing is recorded, and the invitation comes like for anybody else.
        !answered -> copy(wifi = false, cells = false)
        // Said yes: it goes on.
        wanted -> this
        // Said no: the invitation waits as if it had just been answered.
        else -> decided()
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
        write(next)
        _state.value = next
    }

    private fun write(next: SurveyPrefs) {
        prefs.edit {
            putBoolean(PAUSED, next.paused)
            putBoolean(WIFI, next.wifi)
            putBoolean(CELLS, next.cells)
            putBoolean(WIFI_ONLY, next.wifiOnly)
            putString(TOKEN, next.token)
            putInt(USE_DAYS, next.useDays.count)
            putString(LAST_USE_DAY, next.useDays.lastDay)
            putInt(DECIDED_DAY, next.decidedDay)
            putInt(THROTTLE_HINT_DAY, next.throttleHintDay)
            putLong(SENT, next.sent)
            remove(INTRO_SEEN)
        }
    }

    private fun read(): SurveyPrefs {
        val stored = SurveyPrefs(
            paused = prefs.getBoolean(PAUSED, false),
            wifi = prefs.getBoolean(WIFI, false),
            cells = prefs.getBoolean(CELLS, false),
            wifiOnly = prefs.getBoolean(WIFI_ONLY, false),
            token = prefs.getString(TOKEN, "").orEmpty(),
            useDays = UseDays(prefs.getInt(USE_DAYS, 0), prefs.getString(LAST_USE_DAY, null)),
            decidedDay = prefs.getInt(DECIDED_DAY, 0),
            throttleHintDay = prefs.getInt(THROTTLE_HINT_DAY, 0),
            sent = prefs.getLong(SENT, 0),
        )
        // Only a version that asked at the first start has written this key.
        if (!prefs.contains(INTRO_SEEN)) return stored
        val kept = stored.afterQuestionAtFirstStart(answered = prefs.getBoolean(INTRO_SEEN, false))
        write(kept)
        return kept
    }

    private companion object {
        const val PAUSED = "paused"
        const val WIFI = "wifi"
        const val CELLS = "cells"
        const val WIFI_ONLY = "wifi_only"
        const val TOKEN = "opencellid_token"
        const val USE_DAYS = "use_days"
        const val LAST_USE_DAY = "last_use_day"
        const val DECIDED_DAY = "decided_day"
        const val THROTTLE_HINT_DAY = "throttle_hint_day"
        const val SENT = "sent"

        /** Written up to version 0.3, whose question at the first start it recorded; see [read]. */
        const val INTRO_SEEN = "intro_seen"
    }
}
