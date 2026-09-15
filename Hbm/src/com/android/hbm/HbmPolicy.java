package com.android.hbm;

/** Lux hysteresis. Clock and environment are supplied by the controller. */
final class HbmPolicy {
    static final long ENTER_MS = 3000;
    static final long EXIT_MS = 5000;
    static final float EXIT_RATIO = 0.6f;
    private boolean enabled;
    private long since = -1;

    void reset() { enabled = false; since = -1; }

    boolean update(float lux, int threshold, boolean allowed, long now) {
        if (!allowed || Float.isNaN(lux) || Float.isInfinite(lux) || lux < 0) {
            reset();
            return false;
        }
        boolean transition = enabled ? lux <= threshold * EXIT_RATIO : lux >= threshold;
        if (!transition) {
            since = -1;
        } else {
            if (since < 0 || now < since) since = now;
            if (now - since >= (enabled ? EXIT_MS : ENTER_MS)) {
                enabled = !enabled;
                since = -1;
            }
        }
        return enabled;
    }
}
