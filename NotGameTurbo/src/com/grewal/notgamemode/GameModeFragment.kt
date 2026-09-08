package com.grewal.notgamemode

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import com.android.settingslib.widget.SettingsBasePreferenceFragment

class GameModeFragment : SettingsBasePreferenceFragment() {

    private lateinit var prefs: GamePrefs

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setHasOptionsMenu(true)
        prefs = GamePrefs(requireContext())
        rebuild()
    }

    override fun onResume() {
        super.onResume()
        if (::prefs.isInitialized) rebuild()
    }

    override fun onCreateOptionsMenu(menu: Menu, inflater: MenuInflater) {
        menu.add(0, MENU_DEBUG, 0, R.string.debug_title)
            .setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            MENU_DEBUG -> {
                startActivity(Intent(requireContext(), DebugActivity::class.java))
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }

    private fun rebuild() {
        val context = requireContext()
        val pm = context.packageManager
        val screen = preferenceManager.createPreferenceScreen(context)

        screen.addPreference(
            Preference(context).apply {
                summary = getString(R.string.gamespace_managed_summary)
                isSelectable = false
                isIconSpaceReserved = false
            }
        )

        val category = PreferenceCategory(context).apply {
            title = getString(R.string.games_category_title)
        }
        screen.addPreference(category)

        val apps =
            GameSpaceGames.packages(context)
                .mapNotNull { pkg ->
                    runCatching {
                        pm.getApplicationInfo(
                            pkg,
                            PackageManager.ApplicationInfoFlags.of(0)
                        )
                    }.getOrNull()
                }
                .sortedBy { label(pm, it) }

        if (apps.isEmpty()) {
            category.addPreference(
                Preference(context).apply {
                    summary = getString(R.string.no_games_summary)
                    isSelectable = false
                }
            )
        } else {
            apps.forEach { category.addPreference(appRow(it)) }
        }

        preferenceScreen = screen
    }

    private fun appRow(app: ApplicationInfo): Preference {
        val pm = requireContext().packageManager

        return Preference(requireContext()).apply {
            title = label(pm, app)
            summary =
                if (prefs.isEnabled(app.packageName)) {
                    getString(R.string.app_enabled)
                } else {
                    getString(R.string.app_default_tuning)
                }

            icon = pm.getApplicationIcon(app)

            setOnPreferenceClickListener {
                startActivity(
                    Intent(requireContext(), AppSettingsActivity::class.java)
                        .putExtra(
                            AppSettingsActivity.EXTRA_PACKAGE,
                            app.packageName
                        )
                )
                true
            }
        }
    }

    private fun label(pm: PackageManager, app: ApplicationInfo) =
        pm.getApplicationLabel(app).toString()

    companion object {
        private const val MENU_DEBUG = 0
    }
}
