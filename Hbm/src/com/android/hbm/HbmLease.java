package com.android.hbm;

/** Single-writer request with a durable recovery marker; no Android dependencies. */
final class HbmLease {
    interface Node {
        int read(); // 0, 1, or -1 on failure
        boolean write(boolean enabled);
    }
    interface Journal { boolean store(boolean owned); }
    enum Result { OFF, ON, PENDING, BUSY, ERROR }
    private final Node node;
    private final Journal journal;
    private boolean owned;
    private boolean active;

    HbmLease(Node node, Journal journal, boolean recovering) {
        this.node = node;
        this.journal = journal;
        owned = recovering;
    }

    boolean needsRelease() { return owned && !active; }
    boolean ownsRequest() { return owned; }

    boolean requestOff() {
        // Only an explicit user action may adopt a pre-existing manual request.
        if (!owned && node.read() == 1) {
            if (!journal.store(true)) return false;
            owned = true;
        }
        active = false;
        return true;
    }

    Result apply(boolean wanted) {
        // Finish a pending release before accepting any new request.
        if (needsRelease()) return release();
        if (!wanted) {
            active = false;
            return owned ? release() : Result.OFF;
        }
        if (active) {
            if (node.read() == 1) return Result.ON;
            active = false;
            // Another writer or a driver reset intervened. Do not keep forcing ON.
            return Result.ERROR;
        }
        int before = node.read();
        if (before == 1) return Result.BUSY;
        if (before != 0) return Result.ERROR;
        if (!journal.store(true)) return Result.ERROR;
        owned = true;
        boolean written = node.write(true);
        if (written && node.read() == 1) {
            active = true;
            return Result.ON;
        }
        return Result.ERROR; // Retain the marker even if the write only partly succeeded.
    }

    private Result release() {
        int value = node.read();
        if (value < 0) return Result.PENDING;
        if (value != 0) {
            node.write(false);
            if (node.read() != 0) return Result.PENDING;
        }
        if (!journal.store(false)) return Result.PENDING;
        owned = false;
        return Result.OFF;
    }
}
