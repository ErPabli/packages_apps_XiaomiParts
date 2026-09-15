package com.android.hbm;

import android.os.Bundle;

import com.android.settingslib.collapsingtoolbar.CollapsingToolbarBaseActivity;
import com.android.settingslib.collapsingtoolbar.R;

public class HbmActivity extends CollapsingToolbarBaseActivity {

    private static final String TAG_HBM = "hbm";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        if (savedInstanceState != null) return;

        getSupportFragmentManager()
                .beginTransaction()
                .replace(
                        R.id.content_frame,
                        new HbmFragment(),
                        TAG_HBM
                )
                .commit();
    }
}
