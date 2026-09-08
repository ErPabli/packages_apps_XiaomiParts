package com.grewal.notgamemode

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.preference.Preference
import com.android.settingslib.widget.SettingsBasePreferenceFragment

class DebugFragment : SettingsBasePreferenceFragment() {

    private val rows = mutableListOf<Pair<Preference, Int>>()

    private val modes =
        listOf(
            "Game Mode" to TouchFeatureManager.TOUCH_GAME_MODE,
            "Touch-up threshold" to TouchFeatureManager.TOUCH_UP_THRESHOLD,
            "Tolerance" to TouchFeatureManager.TOUCH_TOLERANCE,
            "Edge rejection" to TouchFeatureManager.TOUCH_EDGE_FILTER,
        )

    override fun onCreatePreferences(
        savedInstanceState: Bundle?,
        rootKey: String?,
    ) {
        val context = requireContext()
        val screen = preferenceManager.createPreferenceScreen(context)

        screen.addPreference(
            Preference(context).apply {
                title = getString(R.string.debug_refresh)
                setOnPreferenceClickListener {
                    refresh()
                    true
                }
            }
        )

        modes.forEach { (label, mode) ->
            val pref =
                Preference(context).apply {
                    title = "$label ($mode)"
                    summary = getString(R.string.debug_querying)
                    isSelectable = false
                    isIconSpaceReserved = false
                }

            screen.addPreference(pref)
            rows.add(pref to mode)
        }

        preferenceScreen = screen
        refresh()
    }

    private fun refresh() {
        rows.forEach { (pref, _) ->
            pref.summary = getString(R.string.debug_querying)
        }

        val handler = Handler(Looper.getMainLooper())

        Thread {
            val available = TouchFeatureManager.isAvailable()

            val results =
                if (available) {
                    rows.map { (pref, mode) ->
                        pref to TouchFeatureManager.queryMode(mode)
                    }
                } else {
                    emptyList()
                }

            handler.post {
                if (!available) {
                    rows.forEach { (pref, _) ->
                        pref.summary = getString(R.string.debug_backend_unavailable)
                    }
                } else {
                    results.forEach { (pref, query) ->
                        pref.summary = format(query)
                    }
                }
            }
        }.start()
    }

    private fun format(query: TouchFeatureManager.ModeQuery): String {
        fun value(v: Int?) = v?.toString() ?: "—"

        val values =
            query.values?.joinToString(
                separator = ",",
                prefix = "[",
                postfix = "]",
            ) ?: "—"

        return buildString {
            append("actual=")
            append(value(query.cur))
            append("  predeterminado=")
            append(value(query.def))
            append("  min=")
            append(value(query.min))
            append("  max=")
            append(value(query.max))
            append("  valores=")
            append(values)
        }
    }
}
