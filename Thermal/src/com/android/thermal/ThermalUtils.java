/*
 * Copyright (C) 2020 The LineageOS Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */

package com.android.thermal;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.UserHandle;
import android.util.Log;

import androidx.preference.PreferenceManager;

import com.android.thermal.utils.FileUtils;

public final class ThermalUtils {

    private static final String TAG = "XiaomiThermal";

    protected static final int STATE_DEFAULT = 0;
    protected static final int STATE_PHONE = 1;
    protected static final int STATE_GAMING = 2;
    protected static final int STATE_NOLIMITS = 3;
    protected static final int STATE_CLASS0 = 4;
    protected static final int STATE_CAMERA = 5;
    protected static final int STATE_CAMERA_4K = 6;
    protected static final int STATE_CAMERA_8K = 7;
    protected static final int STATE_NAVIGATION = 8;

    protected static final int STATE_COUNT = 9;

    /*
     * Xiaomi Mi 10 (umi) sconfig mapping taken from the device's
     * thermal-map.conf.
     */
    private static final String[] SCONFIG_VALUES = {
            "0",   // thermal-normal.conf
            "8",   // thermal-phone.conf
            "9",   // thermal-tgame.conf
            "10",  // thermal-nolimits.conf
            "11",  // thermal-class0.conf
            "12",  // thermal-camera.conf
            "17",  // thermal-4k.conf
            "18",  // thermal-8k.conf
            "19"   // thermal-navigation.conf
    };

    private static final String[] THERMAL_PREFIXES = {
            "",
            "thermal.phone=",
            "thermal.gaming=",
            "thermal.nolimits=",
            "thermal.class0=",
            "thermal.camera=",
            "thermal.camera_4k=",
            "thermal.camera_8k=",
            "thermal.navigation="
    };

    private static final String THERMAL_CONTROL = "thermal_control";

    private static final String THERMAL_SCONFIG =
            "/sys/devices/virtual/thermal/thermal_message/sconfig";

    private final Context mContext;
    private final SharedPreferences mSharedPrefs;

    protected ThermalUtils(Context context) {
        mContext = context;
        mSharedPrefs =
                PreferenceManager.getDefaultSharedPreferences(context);
    }

    public static void startService(Context context) {
        if (FileUtils.fileExists(THERMAL_SCONFIG)) {
            context.startServiceAsUser(
                    new Intent(context, ThermalService.class),
                    UserHandle.CURRENT
            );
        }
    }

    private void writeValue(String profiles) {
        mSharedPrefs.edit()
                .putString(THERMAL_CONTROL, profiles)
                .apply();
    }

    private String getValue() {
        String value =
                mSharedPrefs.getString(THERMAL_CONTROL, null);

        if (value != null) {
            String[] modes = value.split(":", -1);
            if (modes.length != STATE_COUNT - 1) {
                value = null;
            }
        }

        if (value == null || value.isEmpty()) {
            StringBuilder sb = new StringBuilder();

            for (int i = 1; i < THERMAL_PREFIXES.length; i++) {
                if (i > 1) {
                    sb.append(":");
                }

                sb.append(THERMAL_PREFIXES[i]);
            }

            value = sb.toString();
            writeValue(value);
        }

        return value;
    }

    private boolean modeContainsPackage(String modeValue, String packageName) {
        if (modeValue == null || modeValue.isEmpty()) {
            return false;
        }

        String[] packages = modeValue.split(",");
        for (String pkg : packages) {
            if (packageName.equals(pkg)) {
                return true;
            }
        }
        return false;
    }

    private String removePackageFromMode(String modeValue, String packageName) {
        if (modeValue == null || modeValue.isEmpty()) {
            return "";
        }

        StringBuilder sb = new StringBuilder();
        String[] packages = modeValue.split(",");

        for (String pkg : packages) {
            if (pkg.isEmpty() || packageName.equals(pkg)) {
                continue;
            }

            sb.append(pkg).append(",");
        }

        return sb.toString();
    }

    protected void writePackage(String packageName, int mode) {
        String value = getValue();

        String[] existingModes = value.split(":", -1);
        for (int i = 0; i < existingModes.length; i++) {
            existingModes[i] = removePackageFromMode(existingModes[i], packageName);
        }
        value = String.join(":", existingModes);

        String[] modes = value.split(":", -1);

        if (mode > STATE_DEFAULT && mode < STATE_COUNT) {
            modes[mode - 1] =
                    modes[mode - 1] + packageName + ",";
        }

        StringBuilder sb = new StringBuilder();

        for (int i = 0; i < modes.length; i++) {
            if (i > 0) {
                sb.append(":");
            }

            sb.append(modes[i]);
        }

        writeValue(sb.toString());
    }

    protected int getStateForPackage(String packageName) {
        String[] modes = getValue().split(":", -1);

        for (int i = 0; i < modes.length; i++) {
            if (modeContainsPackage(modes[i], packageName)) {
                return i + 1;
            }
        }

        return STATE_DEFAULT;
    }

    private boolean writeThermalValue(String value, String reason) {
        String current = FileUtils.readOneLine(THERMAL_SCONFIG);

        if (current != null && value.equals(current.trim())) {
            Log.i(
                    TAG,
                    "Thermal profile already active: reason=" + reason
                            + " sconfig=" + current.trim()
            );
            return true;
        }

        boolean written = FileUtils.writeLine(
                THERMAL_SCONFIG,
                value
        );

        if (!written) {
            Log.e(
                    TAG,
                    "Thermal write failed: reason=" + reason
                            + " expected=" + value
            );
            return false;
        }

        String readback = FileUtils.readOneLine(THERMAL_SCONFIG);

        if (readback == null || !value.equals(readback.trim())) {
            Log.e(
                    TAG,
                    "Thermal readback mismatch: reason=" + reason
                            + " expected=" + value
                            + " actual=" + readback
            );
            return false;
        }

        Log.i(
                TAG,
                "Thermal applied successfully: reason=" + reason
                        + " sconfig=" + readback.trim()
        );
        return true;
    }

    protected void setDefaultThermalProfile() {
        Log.i(TAG, "Applying default thermal profile: sconfig=0");
        writeThermalValue(
                SCONFIG_VALUES[STATE_DEFAULT],
                "default"
        );
    }

    protected void setThermalProfile(String packageName) {
        int state = getStateForPackage(packageName);

        if (state < STATE_DEFAULT || state >= STATE_COUNT) {
            state = STATE_DEFAULT;
        }

        String sconfig = SCONFIG_VALUES[state];

        Log.i(
                TAG,
                "Applying thermal profile: package=" + packageName
                        + " state=" + state
                        + " sconfig=" + sconfig
        );

        writeThermalValue(
                sconfig,
                "package=" + packageName + " state=" + state
        );
    }

    public void applyIfForeground(String packageName) {
        try {
            android.app.ActivityManager am =
                    (android.app.ActivityManager)
                            mContext.getSystemService(
                                    Context.ACTIVITY_SERVICE
                            );

            if (am == null) {
                return;
            }

            java.util.List<
                    android.app.ActivityManager.RunningTaskInfo
                    > tasks = am.getRunningTasks(1);

            if (tasks == null || tasks.isEmpty()) {
                return;
            }

            android.content.ComponentName top =
                    tasks.get(0).topActivity;

            if (top != null &&
                    packageName.equals(top.getPackageName())) {
                setThermalProfile(packageName);
            }
        } catch (Exception ignored) {
        }
    }
}
