package com.grewal.notgamemode

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.annotation.StringRes
import androidx.preference.Preference
import com.android.settingslib.widget.SettingsBasePreferenceFragment

class DebugFragment : SettingsBasePreferenceFragment() {

    private data class DebugMode(
        @StringRes val titleRes: Int,
        val mode: Int,
        val rawValue: Boolean,
    )

    private val rows = mutableListOf<Pair<Preference, DebugMode>>()

    private lateinit var backendPreference: Preference
    private lateinit var backendStatusPreference: Preference

    private val modes =
        listOf(
            DebugMode(
                R.string.debug_mode_game,
                TouchFeatureManager.TOUCH_GAME_MODE,
                false,
            ),
            DebugMode(
                R.string.debug_mode_up_threshold,
                TouchFeatureManager.TOUCH_UP_THRESHOLD,
                true,
            ),
            DebugMode(
                R.string.debug_mode_tolerance,
                TouchFeatureManager.TOUCH_TOLERANCE,
                true,
            ),
            DebugMode(
                R.string.debug_mode_edge_rejection,
                TouchFeatureManager.TOUCH_EDGE_FILTER,
                true,
            ),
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
                summary = getString(R.string.debug_read_only_summary)
                isIconSpaceReserved = false

                setOnPreferenceClickListener {
                    refresh()
                    true
                }
            }
        )

        backendPreference =
            Preference(context).apply {
                title = getString(R.string.debug_backend_title)
                summary = getString(R.string.debug_querying)
                isSelectable = false
                isIconSpaceReserved = false
            }
        screen.addPreference(backendPreference)

        backendStatusPreference =
            Preference(context).apply {
                title = getString(R.string.debug_backend_status_title)
                summary = getString(R.string.debug_querying)
                isSelectable = false
                isIconSpaceReserved = false
            }
        screen.addPreference(backendStatusPreference)

        modes.forEach { debugMode ->
            val pref =
                Preference(context).apply {
                    title =
                        getString(
                            R.string.debug_mode_title_format,
                            getString(debugMode.titleRes),
                            debugMode.mode,
                        )
                    summary = getString(R.string.debug_querying)
                    isSelectable = false
                    isIconSpaceReserved = false
                }

            screen.addPreference(pref)
            rows.add(pref to debugMode)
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
            val backend = TouchFeatureManager.backend

            val results =
                if (available) {
                    rows.map { (pref, debugMode) ->
                        Triple(
                            pref,
                            debugMode,
                            TouchFeatureManager.queryMode(debugMode.mode),
                        )
                    }
                } else {
                    emptyList()
                }

            handler.post {
                backendPreference.summary =
                    when (backend) {
                        Backend.SYSFS -> getString(R.string.debug_backend_sysfs)
                        Backend.HAL -> getString(R.string.debug_backend_hal)
                    }

                backendStatusPreference.summary =
                    if (available) {
                        getString(R.string.debug_backend_available)
                    } else {
                        getString(R.string.debug_backend_not_available)
                    }

                if (!available) {
                    rows.forEach { (pref, _) ->
                        pref.summary =
                            getString(R.string.debug_backend_unavailable)
                    }
                } else {
                    results.forEach { (pref, debugMode, query) ->
                        pref.summary = format(query, debugMode.rawValue)
                    }
                }
            }
        }.start()
    }

    private fun format(
        query: TouchFeatureManager.ModeQuery,
        rawValue: Boolean,
    ): String {
        fun value(v: Int?) = v?.toString() ?: "—"

        val values =
            query.values?.joinToString(
                separator = ", ",
                prefix = "[",
                postfix = "]",
            ) ?: "—"

        val currentLabel =
            if (rawValue) {
                getString(R.string.debug_current_raw)
            } else {
                getString(R.string.debug_current)
            }

        return getString(
            R.string.debug_values_format,
            currentLabel,
            value(query.cur),
            value(query.def),
            value(query.min),
            value(query.max),
            values,
        )
    }
}
