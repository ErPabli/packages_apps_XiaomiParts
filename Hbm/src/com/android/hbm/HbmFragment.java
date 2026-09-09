package com.android.hbm;

import android.os.Bundle;
import android.util.Log;

import androidx.preference.Preference;
import androidx.preference.Preference.OnPreferenceChangeListener;
import androidx.preference.SwitchPreference;

import com.android.settingslib.widget.SettingsBasePreferenceFragment;

import com.android.hbm.utils.FileUtils;

public class HbmFragment extends SettingsBasePreferenceFragment
        implements OnPreferenceChangeListener {

    private static final String TAG = "XiaomiHBM";
    private static final String KEY_HBM = "hbm_enable";

    private static final String HBM_NODE =
            "/sys/devices/platform/soc/soc:qcom,dsi-display-primary/hbm";

    private SwitchPreference mHbmPreference;

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        addPreferencesFromResource(R.xml.hbm_settings);

        mHbmPreference = findPreference(KEY_HBM);

        if (mHbmPreference == null) {
            Log.e(TAG, "HBM preference not found");
            return;
        }

        if (!FileUtils.fileExists(HBM_NODE)) {
            Log.e(TAG, "HBM node not found: " + HBM_NODE);

            mHbmPreference.setEnabled(false);
            mHbmPreference.setChecked(false);
            mHbmPreference.setSummary(R.string.hbm_not_supported);
            return;
        }

        mHbmPreference.setEnabled(true);
        mHbmPreference.setOnPreferenceChangeListener(this);

        updateState();
    }

    @Override
    public void onResume() {
        super.onResume();

        if (mHbmPreference != null &&
                FileUtils.fileExists(HBM_NODE)) {
            updateState();
        }
    }

    private void updateState() {
        String value = FileUtils.readOneLine(HBM_NODE);

        boolean enabled = value != null &&
                value.trim().equals("1");

        mHbmPreference.setChecked(enabled);
        mHbmPreference.setSummary(R.string.hbm_enable_summary);

        Log.i(
                TAG,
                "HBM state read: " +
                        (enabled ? "enabled" : "disabled")
        );
    }

    @Override
    public boolean onPreferenceChange(
            Preference preference,
            Object newValue) {

        if (!KEY_HBM.equals(preference.getKey())) {
            return false;
        }

        boolean enabled = (Boolean) newValue;

        Log.i(TAG, "Setting HBM: " + enabled);

        boolean success = FileUtils.writeLine(
                HBM_NODE,
                enabled ? "1" : "0"
        );

        if (!success) {
            Log.e(TAG, "Failed to write HBM node");
            mHbmPreference.setSummary(R.string.hbm_apply_failed);
            return false;
        }

        String readback = FileUtils.readOneLine(HBM_NODE);
        String expected = enabled ? "1" : "0";

        if (readback == null || !expected.equals(readback.trim())) {
            Log.e(
                    TAG,
                    "HBM readback mismatch: expected="
                            + expected
                            + " actual="
                            + readback
            );
            mHbmPreference.setSummary(R.string.hbm_apply_failed);
            return false;
        }

        Log.i(TAG, "HBM applied successfully: " + readback.trim());
        mHbmPreference.setSummary(R.string.hbm_enable_summary);
        return true;
    }
}
