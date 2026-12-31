/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.grewal.notgamemode

import android.util.Log
import java.io.File

object SysfsTouchBackend : TouchBackend {

    private const val TAG = "GameModeSysfsBackend"

    private const val BASE = "/sys/class/touch/touch_dev"
    private const val NODE_FILTERS = "$BASE/touch_filters"
    private const val NODE_GAME_MODE = "$BASE/game_mode"

    private val FILTER_IDS =
        mapOf(
            TouchFeatureManager.TOUCH_UP_THRESHOLD to 0,
            TouchFeatureManager.TOUCH_TOLERANCE to 1,
            TouchFeatureManager.TOUCH_EDGE_FILTER to 4,
            TouchFeatureManager.TOUCH_PANEL_ORIENTATION to 5,
        )

    // "name[00]: 80 def=80 min=40 max=120"; the range is absent on older kernels.
    private val FILTER_ROW =
        Regex("""\[(\d+)]:\s*(-?\d+)(?:\s+def=(-?\d+)\s+min=(-?\d+)\s+max=(-?\d+))?""")

    override val id = Backend.SYSFS

    override fun isAvailable(): Boolean =
        runCatching { File(NODE_FILTERS).canWrite() && File(NODE_GAME_MODE).canWrite() }
            .onFailure { e -> Log.e(TAG, "failed to probe touch nodes", e) }
            .getOrDefault(false)

    override fun setModeValue(mode: Int, value: Int) {
        when (mode) {
            TouchFeatureManager.TOUCH_GAME_MODE -> write(NODE_GAME_MODE, value.toString())
            else -> {
                val filter =
                    FILTER_IDS[mode]
                        ?: run {
                            Log.w(TAG, "mode $mode has no sysfs node, ignoring")
                            return
                        }
                write(NODE_FILTERS, "$filter $value")
            }
        }
    }

    override fun queryMode(mode: Int): TouchFeatureManager.ModeQuery {
        if (mode == TouchFeatureManager.TOUCH_GAME_MODE) {
            return TouchFeatureManager.ModeQuery(
                cur = readInt(NODE_GAME_MODE),
                def = 0,
                min = 0,
                max = 1,
                values = null,
            )
        }
        val row = FILTER_IDS[mode]?.let { readFilter(it) }
        return TouchFeatureManager.ModeQuery(
            cur = row?.getOrNull(0),
            def = row?.getOrNull(1),
            min = row?.getOrNull(2),
            max = row?.getOrNull(3),
            values = null,
        )
    }

    /** Current value, default, minimum and maximum of a filter. */
    private fun readFilter(filter: Int): List<Int?>? =
        read(NODE_FILTERS)
            ?.lineSequence()
            ?.mapNotNull { FILTER_ROW.find(it) }
            ?.firstOrNull { it.groupValues[1].toIntOrNull() == filter }
            ?.groupValues
            ?.drop(2)
            ?.map { it.toIntOrNull() }

    private fun readInt(path: String): Int? = read(path)?.trim()?.toIntOrNull()

    private fun read(path: String): String? =
        runCatching { File(path).readText() }
            .onFailure { e -> Log.e(TAG, "failed to read $path", e) }
            .getOrNull()

    private fun write(path: String, value: String): Boolean =
        runCatching { File(path).writeText(value) }
            .onSuccess { Log.i(TAG, "wrote \"$value\" to $path") }
            .onFailure { e -> Log.e(TAG, "failed to write \"$value\" to $path", e) }
            .isSuccess
}
