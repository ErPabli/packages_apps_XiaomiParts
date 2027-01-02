// SPDX-License-Identifier: Apache-2.0

package com.xiaomi.poweroffalarm;

import android.app.AlarmManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.UserHandle;

/**
 * AlarmManagerService sends NEXT_ALARM_CLOCK_CHANGED with FLAG_RECEIVER_INCLUDE_BACKGROUND, so it
 * reaches this manifest receiver and no resident service is needed.
 */
public class PowerOffAlarmReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || UserHandle.myUserId() != UserHandle.USER_SYSTEM) {
            return;
        }

        // A clock correction or a reboot can invalidate the RTC alarm even if the next alarm is
        // still the same one, so only NEXT_ALARM_CLOCK_CHANGED may skip an unchanged time.
        boolean force = !AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED.equals(intent.getAction());
        PowerOffAlarmUtils.update(context, force);
    }
}
