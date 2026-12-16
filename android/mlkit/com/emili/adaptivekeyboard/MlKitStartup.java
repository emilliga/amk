package com.emili.adaptivekeyboard;

import android.os.Handler;
import android.os.Looper;

/** The process-wide MlKitStart gate both ML Kit wrappers share, timed on the main thread. */
final class MlKitStartup {
    static final MlKitStart GATE = new MlKitStart((millis, action) -> new Handler(Looper.getMainLooper()).postDelayed(action, millis));
    private MlKitStartup() {}
}
