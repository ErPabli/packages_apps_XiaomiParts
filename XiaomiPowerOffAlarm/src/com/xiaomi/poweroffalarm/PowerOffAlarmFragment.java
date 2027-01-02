// SPDX-License-Identifier: Apache-2.0

package com.xiaomi.poweroffalarm;

import android.content.Context;
import android.os.Bundle;
import android.widget.Toast;

import androidx.preference.SwitchPreferenceCompat;

import com.android.settingslib.widget.SettingsBasePreferenceFragment;

public class PowerOffAlarmFragment extends SettingsBasePreferenceFragment {

    private SwitchPreferenceCompat mPreference;

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        setPreferencesFromResource(R.xml.power_off_alarm_settings, rootKey);

        mPreference = findPreference(PowerOffAlarmUtils.PREF_POWER_OFF_ALARM);
        mPreference.setOnPreferenceChangeListener((preference, value) -> {
            boolean enabled = (Boolean) value;
            if (PowerOffAlarmUtils.setEnabled(requireContext(), enabled)) {
                return true;
            }

            Toast.makeText(requireContext(), enabled ? R.string.power_off_alarm_error
                    : R.string.power_off_alarm_cancel_error, Toast.LENGTH_LONG).show();
            return !enabled;
        });
    }

    @Override
    public void onResume() {
        super.onResume();

        Context context = requireContext();
        boolean enabled = PowerOffAlarmUtils.isEnabled(context);
        boolean available = PowerOffAlarmUtils.isAvailable(context);
        mPreference.setChecked(enabled);
        mPreference.setEnabled(available || enabled);
        mPreference.setSummary(available ? R.string.power_off_alarm_summary
                : R.string.power_off_alarm_unavailable);
    }
}
