package com.android.hbm;

import android.os.Bundle;
import androidx.preference.ListPreference;
import androidx.preference.Preference;
import com.android.settingslib.widget.SettingsBasePreferenceFragment;

public class HbmFragment extends SettingsBasePreferenceFragment {
    private HbmController controller;
    private ListPreference mode;
    private ListPreference threshold;
    private Preference status;
    private Preference ambient;
    private final Runnable refresh = this::updateState;

    @Override public void onCreatePreferences(Bundle state, String rootKey) {
        addPreferencesFromResource(R.xml.hbm_settings);
        controller = ((HbmApplication) requireActivity().getApplication()).controller();
        mode = findPreference("hbm_mode");
        threshold = findPreference("hbm_threshold");
        status = findPreference("hbm_status");
        ambient = findPreference("hbm_ambient");
        mode.setOnPreferenceChangeListener((preference, value) -> {
            if (controller != null) controller.setMode(value.toString());
            return false; // Render the controller's acknowledged choice.
        });
        threshold.setOnPreferenceChangeListener((preference, value) -> {
            if (controller != null) {
                try { controller.setThreshold(Integer.parseInt(value.toString())); }
                catch (NumberFormatException ignored) { }
            }
            return false;
        });
        updateState();
    }

    @Override public void onResume() {
        super.onResume();
        if (controller != null) controller.subscribe(refresh);
    }

    @Override public void onPause() {
        if (controller != null) controller.unsubscribe(refresh);
        super.onPause();
    }

    private void updateState() {
        if (controller == null) {
            mode.setEnabled(false);
            threshold.setEnabled(false);
            status.setSummary(R.string.hbm_owner_only);
            return;
        }
        HbmController.Snapshot value = controller.snapshot();
        mode.setValue(value.mode);
        mode.setSummary(mode.getEntry());
        mode.setEnabled(value.supported);
        threshold.setValue(Integer.toString(value.threshold));
        threshold.setEnabled(value.supported && value.hasSensor && HbmController.AUTO.equals(value.mode));
        threshold.setSummary(getString(R.string.hbm_threshold_summary,
                value.threshold, (int) (value.threshold * HbmPolicy.EXIT_RATIO)));
        status.setSummary(value.status);
        ambient.setSummary(Float.isNaN(value.lux) ? getString(R.string.hbm_ambient_idle)
                : getString(R.string.hbm_ambient_value, Math.round(value.lux)));
    }
}
