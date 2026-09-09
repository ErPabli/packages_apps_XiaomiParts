package com.grewal.notgamemode

import android.content.Context
import android.os.UserHandle
import android.provider.Settings
import android.util.Log

object GameSpaceGames {

    private const val TAG = "XiaomiTouchGameSpace"
    private const val KEY = "gamespace_game_list"

    fun packages(context: Context): Set<String> {
        val raw =
            try {
                Settings.System.getStringForUser(
                    context.contentResolver,
                    KEY,
                    UserHandle.myUserId(),
                )
            } catch (e: SecurityException) {
                Log.e(TAG, "Unable to read GameSpace game list", e)
                null
            } ?: return emptySet()

        return raw
            .split(';')
            .asSequence()
            .map { entry -> entry.substringBefore('=').trim() }
            .filter { packageName -> packageName.isNotEmpty() }
            .toSet()
    }

    fun contains(context: Context, packageName: String): Boolean =
        packageName in packages(context)
}
