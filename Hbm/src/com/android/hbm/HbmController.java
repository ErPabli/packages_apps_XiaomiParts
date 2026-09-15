package com.android.hbm;

import android.app.ActivityManager;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.hardware.display.DisplayManager;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;
import android.view.Display;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.util.ArrayList;

/** All state and hardware access run on one worker; the UI only submits choices. */
final class HbmController implements SensorEventListener {
    static final String OFF = "off", MANUAL = "manual", AUTO = "auto";
    static final String NODE = "/sys/devices/platform/soc/soc:qcom,dsi-display-primary/hbm";
    private static final String TAG = "XiaomiHBM";
    private final Context context;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Handler worker;
    private final ArrayList<Runnable> listeners = new ArrayList<>(); // Main thread only.
    private final HbmPolicy policy = new HbmPolicy();
    private final PowerManager power;
    private final KeyguardManager keyguard;
    private final DisplayManager displays;
    private final SensorManager sensors;
    private final Sensor light;
    private SharedPreferences prefs;
    private HbmLease lease;
    private String mode = OFF;
    private int threshold = 20000;
    private int thermal = -1;
    private boolean registered, sensorFailed, fault, shuttingDown;
    private int failureReason = R.string.hbm_apply_failed;
    private float lux = Float.NaN;
    private long registrationNanos;
    private volatile Snapshot snapshot = new Snapshot(OFF, 20000, Float.NaN,
            R.string.hbm_starting, false, false);
    private String lastLog = "";

    static final class Snapshot {
        final String mode;
        final int threshold, status;
        final float lux;
        final boolean supported, hasSensor;
        Snapshot(String mode, int threshold, float lux, int status,
                boolean supported, boolean hasSensor) {
            this.mode = mode; this.threshold = threshold; this.lux = lux;
            this.status = status; this.supported = supported; this.hasSensor = hasSensor;
        }
    }

    HbmController(Context context) {
        this.context = context;
        power = context.getSystemService(PowerManager.class);
        keyguard = context.getSystemService(KeyguardManager.class);
        displays = context.getSystemService(DisplayManager.class);
        sensors = context.getSystemService(SensorManager.class);
        light = sensors == null ? null : sensors.getDefaultSensor(Sensor.TYPE_LIGHT);
        HandlerThread thread = new HandlerThread("HbmController");
        thread.start();
        worker = new Handler(thread.getLooper());
        worker.post(this::start);
    }

    Snapshot snapshot() { return snapshot; }
    void subscribe(Runnable listener) { listeners.add(listener); listener.run(); }
    void unsubscribe(Runnable listener) { listeners.remove(listener); }

    private void start() {
        prefs = context.createDeviceProtectedStorageContext()
                .getSharedPreferences("hbm_auto", Context.MODE_PRIVATE);
        int boot = Settings.Global.getInt(context.getContentResolver(), "boot_count", -1);
        boolean recovering = prefs.getBoolean("owned", false)
                && prefs.getInt("boot", -2) == boot;
        mode = prefs.getBoolean("automatic", false) ? AUTO : OFF;
        if (recovering) {
            // Recovery is release-only; a crashed request must not rearm on its own.
            mode = OFF;
            if (!prefs.edit().putBoolean("automatic", false).commit()) fault = true;
        }
        threshold = validThreshold(prefs.getInt("threshold", 20000));
        lease = new HbmLease(new HbmLease.Node() {
            @Override public int read() {
                try (BufferedReader reader = new BufferedReader(new FileReader(NODE))) {
                    String line = reader.readLine();
                    return "1".equals(line) ? 1 : "0".equals(line) ? 0 : -1;
                } catch (IOException | SecurityException e) { return -1; }
            }
            @Override public boolean write(boolean enabled) {
                try (FileWriter writer = new FileWriter(NODE)) {
                    writer.write(enabled ? "1" : "0");
                    return true;
                } catch (IOException | SecurityException e) {
                    Log.e(TAG, "HBM write failed", e);
                    return false;
                }
            }
        }, owned -> prefs.edit().putBoolean("owned", owned).putInt("boot", boot).commit(),
                recovering);
        if (!recovering && !prefs.edit().putBoolean("owned", false).commit()) fault = true;
        try {
            thermal = power.getCurrentThermalStatus();
            power.addThermalStatusListener(command -> worker.post(command), status -> {
                thermal = status;
                evaluate();
            });
        } catch (RuntimeException e) {
            thermal = -1;
            Log.e(TAG, "Thermal status unavailable", e);
        }
        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_SCREEN_ON);
        filter.addAction(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_USER_PRESENT);
        filter.addAction(Intent.ACTION_SHUTDOWN);
        filter.addAction("android.intent.action.USER_SWITCHED");
        filter.addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED);
        context.registerReceiver(new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent intent) {
                if (Intent.ACTION_SHUTDOWN.equals(intent.getAction())) shuttingDown = true;
                evaluate();
            }
        }, filter, null, worker, Context.RECEIVER_NOT_EXPORTED);
        displays.registerDisplayListener(new DisplayManager.DisplayListener() {
            @Override public void onDisplayAdded(int id) { evaluate(); }
            @Override public void onDisplayRemoved(int id) { evaluate(); }
            @Override public void onDisplayChanged(int id) { evaluate(); }
        }, worker);
        evaluate();
    }

    void setMode(String next) {
        if (!OFF.equals(next) && !MANUAL.equals(next) && !AUTO.equals(next)) return;
        worker.post(() -> {
            if (lease == null) return;
            if (!prefs.edit().putBoolean("automatic", AUTO.equals(next)).commit()) {
                fault = true;
                failureReason = R.string.hbm_apply_failed;
                evaluate();
                return;
            }
            mode = next;
            fault = false;
            sensorFailed = false;
            policy.reset();
            stopSensor();
            // Mode changes end the previous request before arming a new one.
            if (OFF.equals(next) && !lease.requestOff()) fault = true;
            HbmLease.Result released = lease.apply(false);
            if (released == HbmLease.Result.PENDING) {
                Log.i(TAG, "Release pending after mode change");
            }
            evaluate();
        });
    }

    void setThreshold(int value) {
        if (validThreshold(value) != value) return;
        worker.post(() -> {
            if (!prefs.edit().putInt("threshold", value).commit()) {
                fault = true;
                failureReason = R.string.hbm_apply_failed;
            } else {
                threshold = value;
                policy.reset();
                lease.apply(false);
            }
            evaluate();
        });
    }

    private static int validThreshold(int value) {
        return value == 10000 || value == 20000 || value == 30000 || value == 50000
                ? value : 20000;
    }

    private int blockReason() {
        try {
            Display display = displays.getDisplay(Display.DEFAULT_DISPLAY);
            if (shuttingDown || !power.isInteractive() || display == null
                    || display.getState() != Display.STATE_ON || keyguard.isKeyguardLocked()
                    || ActivityManager.getCurrentUser() != 0) return R.string.hbm_paused_screen;
            if (power.isPowerSaveMode()) return R.string.hbm_paused_saver;
            if (thermal < 0) return R.string.hbm_thermal_unknown;
            if (thermal >= PowerManager.THERMAL_STATUS_MODERATE) return R.string.hbm_paused_heat;
            return 0;
        } catch (RuntimeException e) { return R.string.hbm_environment_unknown; }
    }

    private final Runnable tick = this::evaluate;

    private void evaluate() {
        if (lease == null) return;
        worker.removeCallbacks(tick);
        boolean supported = new File(NODE).exists();
        int blocked = blockReason();
        if (MANUAL.equals(mode) && blocked != 0) mode = OFF;
        boolean auto = AUTO.equals(mode);
        boolean eligible = supported && blocked == 0 && !fault;
        if (auto && eligible && !lease.needsRelease() && light != null && !sensorFailed) {
            if (!registered) {
                registrationNanos = SystemClock.elapsedRealtimeNanos();
                try {
                    registered = sensors.registerListener(this, light,
                            SensorManager.SENSOR_DELAY_NORMAL, worker);
                } catch (RuntimeException e) { registered = false; }
                sensorFailed = !registered;
            }
        } else stopSensor();
        boolean wanted = MANUAL.equals(mode) && eligible;
        if (auto) wanted = policy.update(lux, threshold,
                eligible && registered && !sensorFailed, SystemClock.elapsedRealtime());
        else policy.reset();
        HbmLease.Result result = lease.apply(wanted);
        if (result == HbmLease.Result.ERROR || result == HbmLease.Result.BUSY) {
            fault = true;
            mode = OFF;
            prefs.edit().putBoolean("automatic", false).commit();
            failureReason = result == HbmLease.Result.BUSY
                    ? R.string.hbm_other_request : R.string.hbm_apply_failed;
            policy.reset();
            stopSensor();
            // Release partial writes immediately; a deferred driver release is retried.
            lease.apply(false);
        }
        int status;
        if (lease.needsRelease()) status = R.string.hbm_release_pending;
        else if (!supported) status = R.string.hbm_not_supported;
        else if (fault) status = failureReason;
        else if (result == HbmLease.Result.ON) status = R.string.hbm_requested;
        else if (OFF.equals(mode)) status = R.string.hbm_off;
        else if (blocked != 0) status = blocked;
        else if (auto && (light == null || sensorFailed)) status = R.string.hbm_no_sensor;
        else if (auto && Float.isNaN(lux)) status = R.string.hbm_wait_sensor;
        else status = R.string.hbm_wait_light;
        snapshot = new Snapshot(mode, threshold, lux, status, supported, light != null);
        main.post(() -> {
            for (Runnable listener : new ArrayList<>(listeners)) listener.run();
        });
        String state = mode + "/" + status + "/" + result;
        if (!state.equals(lastLog)) {
            Log.i(TAG, "mode=" + mode + " result=" + result + " thermal=" + thermal
                    + " lux=" + lux + " threshold=" + threshold + " owned=" + lease.ownsRequest());
            lastLog = state;
        }
        // No wake lock or alarm. Deferred OFF also runs on the next display/unlock event.
        if (lease.ownsRequest() || (AUTO.equals(mode) && blocked == 0 && !fault
                && light != null && !sensorFailed)) {
            worker.postDelayed(tick, lease.needsRelease() ? 2000 : 1000);
        }
    }

    private void stopSensor() {
        if (registered) sensors.unregisterListener(this);
        registered = false;
        lux = Float.NaN;
        policy.reset();
    }

    @Override public void onSensorChanged(SensorEvent event) {
        if (!registered || event.timestamp < registrationNanos || event.values.length == 0) return;
        float value = event.values[0];
        lux = Float.isNaN(value) || Float.isInfinite(value) || value < 0 ? Float.NaN : value;
        evaluate();
    }

    @Override public void onAccuracyChanged(Sensor sensor, int accuracy) {
        if (registered && accuracy == SensorManager.SENSOR_STATUS_UNRELIABLE) {
            lux = Float.NaN;
            sensorFailed = true;
            evaluate();
        }
    }
}
