package com.emili.adaptivekeyboard;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

/**
 * The owner's rc46 feedback (3 Dec 2026): "keeping the owl always there and when the user clicks it when there are no
 * phrases it does nothing at all ... it keeps the sentence 'Preparing offline library' for a long time and some
 * languages in the main menu show as queued but nothing is downloading."
 * The Owl (OwlButton), and downloads before the combined library (LibraryBuild). ios/Tests/AMKCoreTests.swift
 * (testRc46Owl) mirrors the Owl; tests/localization_test.py checks the wiring (locks, labels).
 */
public final class Rc46FeedbackTest {
    static int checks;
    static void check(boolean value, String message) { checks++; if (!value) throw new AssertionError(message); }

    /** The rebuild as LanguagePacks.aggregateLocked runs it: one pack at a time, stopping when cancelled. */
    static boolean build(LibraryBuild library, int packs, CountDownLatch started, CountDownLatch release) throws InterruptedException {
        int token = library.generation();
        library.start(packs);
        try {
            for (int i = 0; i < packs; i++) {
                if (library.cancelled(token)) return false;
                if (i == 1 && started != null) { started.countDown(); release.await(5, TimeUnit.SECONDS); }
                library.progress(i + 1);
            }
            return !library.cancelled(token);
        } finally { library.stop(); }
    }

    public static void main(String[] args) throws Exception {
        // 1. The Owl: always there; with no phrase a tap does nothing at all.
        check(OwlButton.shown(true), "shown on the typing surface, even with an empty field");
        check(!OwlButton.shown(false), "not in emoji, setup or a word card");
        check(OwlButton.tap(false, false, true) == OwlButton.Tap.NOTHING, "empty field: a tap does nothing");
        check(OwlButton.tap(false, false, false) == OwlButton.Tap.NOTHING, "password field: nothing");
        check(OwlButton.tap(false, true, false) == OwlButton.Tap.NOTHING, "phrase where translation isn't allowed: nothing");
        check(OwlButton.tap(false, true, true) == OwlButton.Tap.OPEN, "a phrase: the bar opens");
        check(OwlButton.tap(true, true, true) == OwlButton.Tap.CLOSE && OwlButton.tap(true, false, true) == OwlButton.Tap.CLOSE, "an open bar closes");

        // 3c. Which library: the previous one stays in use until the new one swaps in.
        check(LibraryBuild.decide(true, true, 2, true) == LibraryBuild.Decision.TARGET, "the up-to-date library when it exists");
        check(LibraryBuild.decide(false, true, 1, false) == LibraryBuild.Decision.PREVIOUS, "downloads pending: keep the previous library");
        check(LibraryBuild.decide(false, true, 0, true) == LibraryBuild.Decision.PREVIOUS, "rebuild running: keep the previous library");
        check(LibraryBuild.decide(false, true, 0, false) == LibraryBuild.Decision.PREVIOUS && LibraryBuild.buildInBackground(LibraryBuild.Decision.PREVIOUS), "out of date, nothing pending: previous now, rebuild in the background");
        check(LibraryBuild.decide(false, false, 1, false) == LibraryBuild.Decision.WAIT, "no library yet and downloads pending: wait, don't build");
        check(LibraryBuild.decide(false, false, 0, false) == LibraryBuild.Decision.BUILD, "no library at all, nothing pending: build");

        // 3a. A download proceeds while a rebuild is running: the rebuild stops at its next pack; the download doesn't wait.
        LibraryBuild library = new LibraryBuild();
        CountDownLatch started = new CountDownLatch(1), release = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        Future<Boolean> rebuild = pool.submit(() -> build(library, 30, started, release));
        check(started.await(5, TimeUnit.SECONDS), "the rebuild is running");
        check(library.building() && library.stripStatus().equals("Preparing offline library · 1 of 30 languages"), "progress: " + library.stripStatus());
        check(library.readyStatus().equals("Ready offline · preparing offline library 1 of 30"), "menu: " + library.readyStatus());
        long before = System.nanoTime();
        Future<Boolean> download = pool.submit(() -> { library.queued("nl"); /* the download itself: no library lock */ return library.finished("nl"); });
        check(download.get(1, TimeUnit.SECONDS), "the download finished during the rebuild, without waiting for it");
        check(System.nanoTime() - before < TimeUnit.SECONDS.toNanos(1), "promptly");
        release.countDown();
        check(!rebuild.get(5, TimeUnit.SECONDS), "the running rebuild was cancelled (no half file kept)");
        check(!library.building(), "and stopped");

        // A rebuild never starts while a download is queued; a pending one (scheduled) doesn't run then.
        LibraryBuild queuedFirst = new LibraryBuild();
        queuedFirst.queued("hi");
        int token = queuedFirst.generation();
        check(!queuedFirst.due(token) && queuedFirst.cancelled(token), "a queued download holds the rebuild back");
        check(queuedFirst.stripStatus().equals("Preparing offline library · waiting for downloads"), "strip: " + queuedFirst.stripStatus());
        check(queuedFirst.finished("hi") && queuedFirst.due(queuedFirst.generation()), "after the download, the rebuild is due");

        // 3b. One rebuild after several downloads: only the last finish schedules it, and only the latest schedule runs.
        LibraryBuild batch = new LibraryBuild();
        List<Integer> schedules = new ArrayList<>();
        for (String code : new String[]{"nl", "hi", "de"}) batch.queued(code);
        for (String code : new String[]{"nl", "hi", "de"}) if (batch.finished(code)) schedules.add(batch.generation());
        check(schedules.size() == 1, "one rebuild scheduled for three downloads: " + schedules);
        // Selection changes in a row (two removals): each re-arms the delay; only the last scheduled build is due.
        LibraryBuild removals = new LibraryBuild();
        List<Integer> tokens = new ArrayList<>();
        removals.changed(); tokens.add(removals.generation());
        removals.changed(); tokens.add(removals.generation());
        int due = 0; for (int t : tokens) if (removals.due(t)) due++;
        check(due == 1 && removals.due(tokens.get(1)), "one rebuild after the batch of changes");
        check(LibraryBuild.DELAY_MS >= 1000 && LibraryBuild.DELAY_MS <= 5000, "a short quiet time");

        // A full run, with nothing in the way, completes and reports k of n.
        LibraryBuild clean = new LibraryBuild();
        AtomicReference<String> seen = new AtomicReference<>("");
        clean.listen(() -> { if (clean.building()) seen.set(clean.stripStatus()); });
        check(build(clean, 3, null, null), "an undisturbed rebuild completes");
        check(seen.get().equals("Preparing offline library · 3 of 3 languages"), "listeners see the progress: " + seen.get());
        check(clean.readyStatus().equals("Ready offline"), "ready once built");
        clean.schedule(true);
        check(clean.readyStatus().equals("Ready offline · waiting for the offline library"), "waiting for the library: " + clean.readyStatus());
        check(LibraryBuild.waitingStatus("36.8 MB").equals("Waiting for another download · 36.8 MB") && !LibraryBuild.waitingStatus("1 MB").startsWith("Queued"), "never a silent Queued");
        pool.shutdownNow();
        System.out.println("Rc46FeedbackTest: " + checks + " checks passed");
    }
}
