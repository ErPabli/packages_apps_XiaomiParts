package com.android.hbm;

import android.app.Application;
import android.os.UserManager;

public final class HbmApplication extends Application {
    private HbmController controller;

    @Override public void onCreate() {
        super.onCreate();
        UserManager users = getSystemService(UserManager.class);
        // The panel is global. Secondary users must not start another writer.
        if (users != null && users.isSystemUser()) controller = new HbmController(this);
    }

    HbmController controller() { return controller; }
}
