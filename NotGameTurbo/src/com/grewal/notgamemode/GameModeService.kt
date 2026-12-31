package com.grewal.notgamemode

import android.app.Service
import android.app.usage.UsageStatsManager
import android.content.Intent
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import android.view.Display

class GameModeService : Service() {

    private lateinit var prefs: GamePrefs
    private lateinit var usageStats: UsageStatsManager
    private lateinit var powerManager: PowerManager
    private lateinit var displayManager: DisplayManager
    private lateinit var thread: HandlerThread
    private lateinit var handler: Handler

    private var lastForeground: String? = null
    private var gameModeActive = false
    private var activePkg: String? = null

    private var defaultTuning: Map<Int, Int> = emptyMap()

    // Also true at start: a previous instance may have died with game mode on.
    private var restorePending = true

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) {}

        override fun onDisplayRemoved(displayId: Int) {}

        override fun onDisplayChanged(displayId: Int) {
            if (displayId == Display.DEFAULT_DISPLAY && gameModeActive) syncOrientation()
        }
    }

    private val poll = object : Runnable {
        override fun run() {
            try {
                update()
            } catch (e: RuntimeException) {
                Log.e(TAG, "Game mode polling failed", e)
            } finally {
                handler.postDelayed(this, POLL_INTERVAL_MS)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()

        TouchFeatureManager.attach(this)
        prefs = GamePrefs(this)
        prefs.cleanupLegacyPreferences()

        usageStats = getSystemService(UsageStatsManager::class.java)
        powerManager = getSystemService(PowerManager::class.java)
        displayManager = getSystemService(DisplayManager::class.java)

        thread = HandlerThread(TAG).apply { start() }
        handler = Handler(thread.looper)
        handler.post(poll)

        Log.i(TAG, "started; using RisingOS GameSpace list")
    }

    override fun onDestroy() {
        handler.removeCallbacks(poll)
        thread.quitSafely()

        if (gameModeActive) {
            stopGameMode()
        }

        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun update() {
        if (manualOverride) return

        if (!powerManager.isInteractive) {
            lastForeground = null
            if (gameModeActive) {
                Log.i(TAG, "screen off; stopping Xiaomi touch game mode")
                stopGameMode()
            }
            return
        }

        syncGameMode()

        val foreground = currentForegroundPackage() ?: lastForeground
        lastForeground = foreground

        val shouldEnable =
            foreground != null && GameSpaceGames.contains(this, foreground)

        if (shouldEnable) {
            if (!gameModeActive) {
                startGameMode(foreground!!)
            } else if (foreground != activePkg) {
                activePkg = foreground
                applyProfile(foreground!!)
                Log.i(TAG, "GameSpace package changed to $foreground")
            }
        } else if (gameModeActive) {
            stopGameMode()
        }
    }

    private fun startGameMode(pkg: String) {
        if (!TouchFeatureManager.isAvailable()) {
            Log.w(TAG, "Xiaomi Touch backend unavailable; ignoring $pkg")
            return
        }

        defaultTuning = readDefaultTuning()

        Log.i(TAG, "GameSpace package active: $pkg")
        Log.i(TAG, "default tuning=$defaultTuning")

        applyProfile(pkg)
        syncOrientation()
        TouchFeatureManager.setGameMode(true)

        activePkg = pkg
        gameModeActive = true
        displayManager.registerDisplayListener(displayListener, handler)
    }

    // The driver defaults, not the current values, which may be left over from another game.
    private fun readDefaultTuning(): Map<Int, Int> =
        TouchFeatureManager.TUNING_RANGES.keys
            .mapNotNull { mode ->
                val query = TouchFeatureManager.queryMode(mode)
                (query.def ?: query.cur)?.let { mode to it }
            }
            .toMap()

    private fun syncOrientation() {
        val rotation = displayManager.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: return
        val current =
            TouchFeatureManager.queryMode(TouchFeatureManager.TOUCH_PANEL_ORIENTATION).cur
        if (current != rotation) TouchFeatureManager.setPanelOrientation(rotation)
    }

    /** The ST driver drops a change while a finger stays on the panel, so check and retry. */
    private fun syncGameMode() {
        if (!gameModeActive && !restorePending) return

        val current = TouchFeatureManager.queryMode(TouchFeatureManager.TOUCH_GAME_MODE).cur
        if (gameModeActive) {
            if (current == 0) TouchFeatureManager.setGameMode(true)
            syncOrientation()
        } else if (current == 1) {
            if (defaultTuning.isEmpty()) defaultTuning = readDefaultTuning()
            restoreDefaults()
        } else {
            restorePending = false
        }
    }

    private fun restoreDefaults() {
        defaultTuning.forEach { (mode, value) -> TouchFeatureManager.setTuning(mode, value) }
        TouchFeatureManager.setPanelOrientation(0)
        TouchFeatureManager.setGameMode(false)
        restorePending = true
    }

    private fun applyProfile(pkg: String) {
        // Restore the defaults first so settings from one game cannot leak
        // into another GameSpace app.
        defaultTuning.forEach { (mode, value) ->
            TouchFeatureManager.setTuning(mode, value)
        }

        if (!prefs.isEnabled(pkg)) {
            Log.i(TAG, "custom tuning disabled for $pkg")
            return
        }

        TouchFeatureManager.TUNING_RANGES.forEach { (mode, range) ->
            val level = prefs.tuningValue(pkg, mode, range.def)
            val value = TouchFeatureManager.setTuningLevel(mode, level)
            Log.i(TAG, "applied tuning pkg=$pkg mode=$mode level=$level value=$value")
        }
    }

    private fun stopGameMode() {
        displayManager.unregisterDisplayListener(displayListener)

        if (TouchFeatureManager.isAvailable()) {
            restoreDefaults()
        } else {
            Log.w(TAG, "backend unavailable while restoring Xiaomi touch state")
        }

        Log.i(TAG, "GameSpace package inactive: $activePkg")

        activePkg = null
        gameModeActive = false
    }

    private fun currentForegroundPackage(): String? {
        val now = System.currentTimeMillis()
        val events = usageStats.queryEvents(now - QUERY_WINDOW_MS, now)
        val event = android.app.usage.UsageEvents.Event()

        var pkg: String? = null

        while (events.hasNextEvent()) {
            events.getNextEvent(event)

            if (
                event.eventType ==
                    android.app.usage.UsageEvents.Event.MOVE_TO_FOREGROUND ||
                event.eventType ==
                    android.app.usage.UsageEvents.Event.ACTIVITY_RESUMED
            ) {
                pkg = event.packageName
            }
        }

        return pkg
    }

    companion object {
        private const val TAG = "XiaomiTouchGameSpace"
        private const val POLL_INTERVAL_MS = 2000L
        private const val QUERY_WINDOW_MS = 10_000L

        @Volatile
        var manualOverride = false
    }
}
