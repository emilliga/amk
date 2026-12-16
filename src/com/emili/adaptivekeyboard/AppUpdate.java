package com.emili.adaptivekeyboard;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

/**
 * Owner, 3 Dec 2026: an "Update AMK" button, shown only when an update is available, in the app (between the
 * "Adaptive Multilingual Keyboard" subtitle and Enable AMK) and in the keyboard menu (a full-width row under
 * Languages, Appearance and Favorites), in the colours of the main menu's Done button. A tap gets the update.
 * Pure: the store build asks Google Play (StoreServices.updateAvailable), preview builds never show it, tests use a fake.
 */
final class AppUpdate {
    static final String LABEL = "Update AMK";
    /** The main menu's Done button: white on AMK green, the same in light and dark themes (CompletionScreen.GREEN). */
    static final int DONE_BACKGROUND = 0xff026162, DONE_TEXT = 0xffffffff;
    /** The app's setup screen, top to bottom. */
    static final String[] SETUP_ORDER = {"subtitle", "update", "enable"};
    /** The keyboard menu, top to bottom. */
    static final String[] MENU_ROWS = {"tabs", "update", "plus", "scroll"};
    /**
     * The tabs row is 44 dp high with 6 dp side margins, 3 dp padding and 3 dp tab margins, so the three tabs together
     * span 12 dp in from each side and are 38 dp high. The update row takes exactly that area, then an 8 dp gap.
     */
    static final int MENU_SIDE_DP = 12, MENU_HEIGHT_DP = 38, MENU_GAP_DP = 8, MENU_RADIUS_DP = 20;

    /** Where availability comes from: Google Play in the store build, nothing in preview builds, a fake in tests. */
    interface Source { boolean available() throws Exception; }

    private final Source source;
    private volatile boolean available;
    private Object checkedFor;
    private final List<Runnable> listeners = new CopyOnWriteArrayList<>();

    AppUpdate(Source source) { this.source = source; }

    /** The button shows only when an update is available. */
    boolean shown() { return available; }

    /** Vertical space the keyboard menu's row takes, so the scroll area gives it back and the keyboard keeps its height. */
    static int menuRowDp(boolean shown) { return shown ? MENU_HEIGHT_DP + MENU_GAP_DP : 0; }

    void listen(Runnable listener) { listeners.add(listener); }
    void unlisten(Runnable listener) { listeners.remove(listener); }

    /**
     * Asks at most once per token (one app start, or one showing of the keyboard), on the background executor.
     * Any failure (no Play, offline, not installed from Play) just means no button. Returns whether a check started.
     */
    synchronized boolean check(Object token, Executor background) {
        if (token == null || token == checkedFor) return false;
        checkedFor = token;
        background.execute(() -> {
            boolean now;
            try { now = source.available(); } catch (Throwable error) { now = false; }
            boolean changed = now != available;
            available = now;
            if (changed) for (Runnable listener : listeners) listener.run();
        });
        return true;
    }

    /** A tap hands the host (the Activity) to the update flow; with no update there is nothing to do. */
    <A> boolean tap(A host, Consumer<A> flow) {
        if (!available) return false;
        flow.accept(host);
        return true;
    }
}
