/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.grewal.notgamemode

import android.content.Context

class GamePrefs(context: Context) {

    private val prefs =
        context
            .createDeviceProtectedStorageContext()
            .getSharedPreferences(NAME, Context.MODE_PRIVATE)




    fun cleanupLegacyPreferences() {
        val editor = prefs.edit()

        prefs.all.keys.forEach { key ->
            if (
                key == KEY_CUSTOM ||
                key.startsWith("super_") ||
                key.startsWith("expert_") ||
                key.startsWith("expertpreset_")
            ) {
                editor.remove(key)
            }
        }

        editor.apply()
    }

    fun isEnabled(pkg: String) = prefs.getBoolean(enabledKey(pkg), false)


    fun tuningValue(pkg: String, mode: Int, default: Int) =
        prefs.getInt(tuneKey(pkg, mode), default)



    companion object {
        const val NAME = "game_mode"
        private const val KEY_CUSTOM = "custom_packages"

        fun enabledKey(pkg: String) = "enabled_$pkg"


        fun tuneKey(pkg: String, mode: Int) = "tune_${pkg}_$mode"


    }
}
