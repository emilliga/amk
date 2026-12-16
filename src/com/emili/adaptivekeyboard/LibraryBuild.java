package com.emili.adaptivekeyboard;

import java.util.*;

/**
 * Downloads before the combined offline library (owner, 3 Dec 2026, rc46: "it keeps the sentence 'Preparing offline
 * library' for a long time and some languages in the main menu show as queued but nothing is downloading").
 *
 * rc46 built the combined library (every installed pack copied into one combined-*.sqlite) under the same lock as
 * downloads, so each queued download waited for a whole rebuild, and each finished download started another. Now:
 *   - Downloads and removals use LanguagePacks.PACK_LOCK; the library has its own lock. A download never waits.
 *   - While any download is queued or running, no rebuild starts, and a running one stops at its next table and
 *     deletes its half-built file ({@link #cancelled}). It starts again once the downloads are done.
 *   - One rebuild after a batch: every change re-arms a short delay ({@link #DELAY_MS}); only the last one builds.
 *   - Until the new library is ready, the previous one stays in use ({@link #decide}).
 * Pure: LanguagePacks drives it, DictionaryStore and the menus read its state; Rc46FeedbackTest checks it.
 */
final class LibraryBuild {
    /** Quiet time after the last change before the library is rebuilt. */
    static final long DELAY_MS = 2000;
    enum Decision { TARGET, PREVIOUS, WAIT, BUILD }

    private final Set<String> downloads = new LinkedHashSet<>();
    private int generation;
    private boolean building, scheduled;
    private int done, total;
    private final List<Runnable> listeners = new ArrayList<>();

    /** A download is queued (before it waits for its turn) or starts. */
    void queued(String code) { synchronized (this) { if (downloads.add(code)) generation++; } notifyLater(); }
    /** A download finished, failed or was cancelled; true when it was the last one (time to schedule the build). */
    boolean finished(String code) {
        boolean last;
        synchronized (this) { downloads.remove(code); generation++; last = downloads.isEmpty(); }
        notifyLater(); return last;
    }
    /** Any other change to the installed packs (a removal). */
    synchronized void changed() { generation++; }
    /** A scheduled build runs only if nothing changed since it was scheduled and no download is pending. */
    synchronized boolean due(int scheduledAt) { return downloads.isEmpty() && generation == scheduledAt; }
    synchronized int pending() { return downloads.size(); }
    synchronized int generation() { return generation; }
    synchronized boolean building() { return building; }
    synchronized boolean scheduled() { return scheduled; }
    synchronized void schedule(boolean on) { scheduled = on; }
    synchronized int done() { return done; }
    synchronized int total() { return total; }

    /**
     * Which library to use now: the up-to-date one if it exists; the previous one while downloads are pending or a
     * rebuild runs elsewhere (or nothing, WAIT, when there is none); otherwise build.
     */
    static Decision decide(boolean targetExists, boolean previousExists, int pending, boolean buildRunning) {
        if (targetExists) return Decision.TARGET;
        if (pending > 0 || buildRunning) return previousExists ? Decision.PREVIOUS : Decision.WAIT;
        return previousExists ? Decision.PREVIOUS : Decision.BUILD;
    }
    /** With a previous library to show, the rebuild runs in the background instead of on the caller's thread. */
    static boolean buildInBackground(Decision decision) { return decision == Decision.PREVIOUS; }

    void start(int languages) { synchronized (this) { building = true; done = 0; total = languages; } notifyLater(); }
    void progress(int copied) { synchronized (this) { done = copied; } notifyLater(); }
    void stop() { synchronized (this) { building = false; done = 0; total = 0; } notifyLater(); }
    /** A build that began at {@code started} stops: a download is queued or running, or the packs changed. */
    synchronized boolean cancelled(int started) { return !downloads.isEmpty() || generation != started; }

    /** The keyboard strip while there is no library to use yet. */
    String stripStatus() {
        synchronized (this) {
            if (building && total > 0) return "Preparing offline library · " + done + " of " + total + " languages";
            if (!downloads.isEmpty()) return "Preparing offline library · waiting for downloads";
            return "Preparing offline library";
        }
    }
    /** The main menu's line for an installed pack. */
    String readyStatus() {
        synchronized (this) {
            if (building && total > 0) return "Ready offline · preparing offline library " + done + " of " + total;
            if (scheduled || !downloads.isEmpty()) return "Ready offline · waiting for the offline library";
            return "Ready offline";
        }
    }
    /** The main menu's line for a pack waiting behind another download (never a bare "Queued"). */
    static String waitingStatus(String size) { return "Waiting for another download · " + size; }

    synchronized void listen(Runnable listener) { listeners.add(listener); }
    synchronized void unlisten(Runnable listener) { listeners.remove(listener); }
    private void notifyLater() { List<Runnable> copy; synchronized (this) { copy = new ArrayList<>(listeners); } for (Runnable r : copy) r.run(); }

    /**
     * Android queue, "Faster offline-library update": adding one language rebuilt every installed pack (about 90 s for
     * 14 on the Pixel 9 Pro, rc47). When the previous library was built from the same bundled assets and every pack it
     * holds is still installed unchanged, only the new packs are added. Returns the pack files to add, in install
     * order, or null for a full rebuild (a removal, an updated pack, other assets, or nothing new).
     */
    static List<String> additions(String previousBase, String previousPacks, String base, String packs) {
        Changes changes = changes(previousBase, previousPacks, base, packs);
        return changes == null || !changes.removed.isEmpty() ? null : changes.added;
    }
    /** Packs added and languages removed since the previous library; null for a full rebuild. */
    static final class Changes { final List<String> added = new ArrayList<>(), removed = new ArrayList<>(); }
    /**
     * Added pack files, and removed languages (by code). An updated pack (same language, new file), other bundled
     * assets, a library from before rc54, or no change at all mean a full rebuild (null).
     */
    static Changes changes(String previousBase, String previousPacks, String base, String packs) {
        if (previousBase == null || previousPacks == null || !previousBase.equals(base)) return null;
        List<String> before = names(previousPacks), now = names(packs);
        Changes changes = new Changes();
        List<String> nowCodes = new ArrayList<>(), beforeCodes = new ArrayList<>();
        for (String name : now) nowCodes.add(code(name));
        for (String name : before) beforeCodes.add(code(name));
        for (String name : now) if (!before.contains(name)) { if (beforeCodes.contains(code(name))) return null; changes.added.add(name); }
        for (String name : before) if (!now.contains(name)) { if (nowCodes.contains(code(name))) return null; changes.removed.add(code(name)); }
        return changes.added.isEmpty() && changes.removed.isEmpty() ? null : changes;
    }
    /** A pack file is "<code>-<hash>.sqlite". */
    static String code(String name) { int dash = name.lastIndexOf('-'); return dash > 0 ? name.substring(0, dash) : name; }
    private static List<String> names(String packs) {
        List<String> names = new ArrayList<>();
        for (String name : packs.split(";")) if (!name.isEmpty()) names.add(name);
        return names;
    }

    /** Thrown by a cancelled build; the half-built file is already gone. */
    static final class Cancelled extends java.io.IOException { Cancelled() { super("Offline library rebuild postponed"); } }
}
