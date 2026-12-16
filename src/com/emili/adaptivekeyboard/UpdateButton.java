package com.emili.adaptivekeyboard;

import android.content.Context;
import android.view.Gravity;
import android.widget.Button;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** The "Update AMK" button on Android (AppUpdate holds the rules). One availability state per process. */
final class UpdateButton {
    /** Tests can put a fake availability source here before the first use; otherwise Google Play (store build only). */
    static volatile AppUpdate.Source source;
    private static AppUpdate updates;
    private static final ExecutorService CHECKS = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "AMK-update-check"); thread.setDaemon(true); return thread;
    });

    private UpdateButton() {}

    static synchronized AppUpdate updates(Context c) {
        if (updates == null) {
            Context app = c.getApplicationContext();
            AppUpdate.Source fake = source;
            updates = new AppUpdate(fake != null ? fake : () -> StoreServices.updateAvailable(app));
        }
        return updates;
    }

    /** At most once per token (app start or keyboard showing), off the main thread, silent on failure. */
    static void check(Context c, Object token) { updates(c).check(token, CHECKS); }

    static Button create(Context c, int radius) {
        Button button = Ui.button(c, AppUpdate.LABEL);
        button.setGravity(Gravity.CENTER);
        button.setAllCaps(false);
        button.setContentDescription(UiText.text(c, AppUpdate.LABEL));
        paint(button, radius, c);
        return button;
    }

    /** The main menu's Done colours, whatever the menu theme. */
    static void paint(Button button, int radius, Context c) {
        button.setTextColor(AppUpdate.DONE_TEXT);
        button.setBackground(Ui.background(AppUpdate.DONE_BACKGROUND, radius, c));
    }
}
