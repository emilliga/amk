package com.emili.adaptivekeyboard;

import java.util.ArrayDeque;

/**
 * Lets the first on-device translation of a process run alone. Seen on the Pixel with rc55 (11 Dec 2026): 107 s after
 * install, while pinyin picks asked for several translations at once, the keyboard process aborted inside ML Kit's
 * libtranslate_jni.so ("InitGoogle() has not finished yet", icutranslitruleloader): a second translation reached the
 * native library while the first was still starting it. Until the first translation finishes (or LIMIT_MS passes, so a
 * model download waiting for Wi-Fi cannot hold the rest forever), later ones wait; then they run in order and every
 * later call runs at once. Main thread only. Used by LocalTranslationMlKit and DictionaryTextMlKit; tests/Rc55FeedbackTest.
 */
final class MlKitStart {
    interface Delay { void after(long millis, Runnable action); }
    static final long LIMIT_MS = 15000;
    private final Delay delay;
    private boolean started, starting;
    private final ArrayDeque<Runnable> waiting = new ArrayDeque<>();

    MlKitStart(Delay delay) { this.delay = delay; }

    /** Runs the work now, or after the first translation has finished. The first work's callbacks must call done(). */
    void run(Runnable work) {
        if (started) { work.run(); return; }
        if (starting) { waiting.add(work); return; }
        starting = true;
        delay.after(LIMIT_MS, this::done);
        work.run();
    }

    /** The first translation finished (success, failure or a closed client): release the others. Safe to call again. */
    void done() {
        if (started) return;
        started = true; starting = false;
        for (Runnable next; (next = waiting.poll()) != null; ) next.run();
    }

    boolean started() { return started; }
    int waiting() { return waiting.size(); }
}
