package com.grewal.notgamemode

import android.app.Service
import android.app.usage.UsageStatsManager
import android.content.Intent
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.PowerManager
import android.util.Log

class GameModeService : Service() {

    private lateinit var prefs: GamePrefs
    private lateinit var usageStats: UsageStatsManager
    private lateinit var powerManager: PowerManager
    private lateinit var thread: HandlerThread
    private lateinit var handler: Handler

    private var lastForeground: String? = null
    private var gameModeActive = false
    private var activePkg: String? = null

    private var savedGameMode: Int? = null
    private var savedTuning: Map<Int, Int> = emptyMap()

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

        savedGameMode =
            TouchFeatureManager.queryMode(
                TouchFeatureManager.TOUCH_GAME_MODE
            ).cur

        savedTuning =
            TouchFeatureManager.TUNING_RANGES.keys
                .mapNotNull { mode ->
                    TouchFeatureManager.queryMode(mode).cur?.let { mode to it }
                }
                .toMap()

        Log.i(TAG, "GameSpace package active: $pkg")
        Log.i(TAG, "saved game_mode=$savedGameMode")
        Log.i(TAG, "saved tuning=$savedTuning")

        applyProfile(pkg)

        TouchFeatureManager.setTuning(
            TouchFeatureManager.TOUCH_GAME_MODE,
            1,
        )

        activePkg = pkg
        gameModeActive = true
    }

    private fun applyProfile(pkg: String) {
        // Restore baseline first so settings from one game cannot leak
        // into another GameSpace app.
        savedTuning.forEach { (mode, value) ->
            TouchFeatureManager.setTuning(mode, value)
        }

        if (!prefs.isEnabled(pkg)) {
            Log.i(TAG, "custom tuning disabled for $pkg")
            return
        }

        TouchFeatureManager.TUNING_RANGES.forEach { (mode, range) ->
            val value = prefs.tuningValue(pkg, mode, range.def)
            TouchFeatureManager.setTuning(mode, value)
            Log.i(TAG, "applied tuning pkg=$pkg mode=$mode value=$value")
        }
    }

    private fun stopGameMode() {
        if (TouchFeatureManager.isAvailable()) {
            savedTuning.forEach { (mode, value) ->
                TouchFeatureManager.setTuning(mode, value)
                Log.i(TAG, "restored tuning mode=$mode value=$value")
            }

            savedGameMode?.let { previous ->
                TouchFeatureManager.setTuning(
                    TouchFeatureManager.TOUCH_GAME_MODE,
                    previous,
                )
                Log.i(TAG, "restored game_mode=$previous")
            }
        } else {
            Log.w(TAG, "backend unavailable while restoring Xiaomi touch state")
        }

        Log.i(TAG, "GameSpace package inactive: $activePkg")

        savedTuning = emptyMap()
        savedGameMode = null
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
