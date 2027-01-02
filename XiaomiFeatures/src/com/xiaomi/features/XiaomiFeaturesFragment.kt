package com.xiaomi.features

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Toast
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import com.android.settingslib.widget.SettingsBasePreferenceFragment

class XiaomiFeaturesFragment : SettingsBasePreferenceFragment() {

    override fun onCreatePreferences(
        savedInstanceState: Bundle?,
        rootKey: String?,
    ) {
        val context = requireContext()
        val screen = preferenceManager.createPreferenceScreen(context)

        addCategoryIfAvailable(
            screen = screen,
            title = getString(R.string.category_display),
            entries = listOf(
                FeatureEntry(
                    title = getString(R.string.dc_dimming_title),
                    summary = getString(R.string.dc_dimming_summary),
                    packageName = "com.android.dcdimming",
                    className = "com.android.dcdimming.DcDimmingSettingsActivity",
                ),
                FeatureEntry(
                    title = getString(R.string.hbm_title),
                    summary = getString(R.string.hbm_summary),
                    packageName = "com.android.hbm",
                    className = "com.android.hbm.HbmActivity",
                ),
                FeatureEntry(
                    title = getString(R.string.saturation_title),
                    summary = getString(R.string.saturation_summary),
                    packageName = "com.android.saturation",
                    className = "com.android.saturation.SaturationActivity",
                ),
            ),
        )

        addCategoryIfAvailable(
            screen = screen,
            title = getString(R.string.category_touch),
            entries = listOf(
                FeatureEntry(
                    title = getString(R.string.xiaomi_touch_title),
                    summary = getString(R.string.xiaomi_touch_summary),
                    packageName = "com.grewal.notgamemode",
                    className = "com.grewal.notgamemode.GameModeActivity",
                ),
            ),
        )

        addCategoryIfAvailable(
            screen = screen,
            title = getString(R.string.category_sound),
            entries = listOf(
                FeatureEntry(
                    title = getString(R.string.voice_boost_title),
                    summary = getString(R.string.voice_boost_summary),
                    packageName = "com.xiaomi.voiceboost",
                    className = "com.xiaomi.voiceboost.VoiceBoostActivity",
                ),
                FeatureEntry(
                    title = getString(R.string.clear_speaker_title),
                    summary = getString(R.string.clear_speaker_summary),
                    packageName = "com.android.clearspeaker",
                    className = "com.android.clearspeaker.ClearSpeakerActivity",
                ),
            ),
        )

        addCategoryIfAvailable(
            screen = screen,
            title = getString(R.string.category_alarm),
            entries = listOf(
                FeatureEntry(
                    title = getString(R.string.power_off_alarm_title),
                    summary = getString(R.string.power_off_alarm_summary),
                    packageName = "com.xiaomi.poweroffalarm",
                    className = "com.xiaomi.poweroffalarm.PowerOffAlarmActivity",
                ),
            ),
        )

        addCategoryIfAvailable(
            screen = screen,
            title = getString(R.string.category_performance),
            entries = listOf(
                FeatureEntry(
                    title = getString(R.string.thermal_profiles_title),
                    summary = getString(R.string.thermal_profiles_summary),
                    packageName = "com.android.thermal",
                    className = "com.android.thermal.ThermalActivity",
                ),
            ),
        )

        addCategoryIfAvailable(
            screen = screen,
            title = getString(R.string.category_gaming),
            entries = listOf(
                FeatureEntry(
                    title = getString(R.string.gamespace_title),
                    summary = getString(R.string.gamespace_summary),
                    packageName = "io.chaldeaprjkt.gamespace",
                    className = "io.chaldeaprjkt.gamespace.settings.SettingsActivity",
                ),
            ),
        )

        addCategoryIfAvailable(
            screen = screen,
            title = getString(R.string.category_diagnostics),
            entries = listOf(
                FeatureEntry(
                    title = getString(R.string.touch_diagnostics_title),
                    summary = getString(R.string.touch_diagnostics_summary),
                    packageName = "com.grewal.notgamemode",
                    className = "com.grewal.notgamemode.DebugActivity",
                ),
            ),
        )

        preferenceScreen = screen
    }

    private fun addCategoryIfAvailable(
        screen: androidx.preference.PreferenceScreen,
        title: String,
        entries: List<FeatureEntry>,
    ) {
        val availableEntries = entries.filter { isComponentAvailable(it) }

        if (availableEntries.isEmpty()) {
            return
        }

        val category = PreferenceCategory(requireContext()).apply {
            this.title = title
        }

        screen.addPreference(category)

        availableEntries.forEach { entry ->
            category.addPreference(createPreference(entry))
        }
    }

    private fun createPreference(entry: FeatureEntry): Preference {
        val context = requireContext()
        val component = ComponentName(entry.packageName, entry.className)

        return Preference(context).apply {
            title = entry.title
            summary = entry.summary
            isIconSpaceReserved = false

            setOnPreferenceClickListener {
                try {
                    startActivity(
                        Intent()
                            .setComponent(component)
                            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    )
                } catch (_: ActivityNotFoundException) {
                    Toast.makeText(
                        context,
                        R.string.feature_unavailable,
                        Toast.LENGTH_SHORT,
                    ).show()
                }
                true
            }
        }
    }

    private fun isComponentAvailable(entry: FeatureEntry): Boolean {
        val component = ComponentName(entry.packageName, entry.className)

        return try {
            val info =
                requireContext().packageManager.getActivityInfo(
                    component,
                    PackageManager.ComponentInfoFlags.of(0),
                )

            info.exported && info.enabled
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }

    private data class FeatureEntry(
        val title: String,
        val summary: String,
        val packageName: String,
        val className: String,
    )
}
