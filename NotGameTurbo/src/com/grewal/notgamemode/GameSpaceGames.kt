package com.grewal.notgamemode

import android.content.Context
import android.os.UserHandle
import android.provider.Settings

object GameSpaceGames {

    private const val KEY = "gamespace_game_list"

    fun packages(context: Context): Set<String> {
        val raw =
            Settings.System.getStringForUser(
                context.contentResolver,
                KEY,
                UserHandle.USER_CURRENT,
            ) ?: return emptySet()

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
