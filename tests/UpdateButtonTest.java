package com.emili.adaptivekeyboard;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

/**
 * Owner, 3 Dec 2026: "a button inside the app at the top between 'Adaptive Multilingual Keyboard' and Enable AMK that
 * appears only when there is an update available ... also in the keyboard menu under Languages, Appearance and
 * Favorites ... the colors of this button should be the color of our done button", and the collapsible OS warning.
 * AppUpdate (fake availability source), the layout of both places, and Disclosure. Arg: the project root.
 */
public final class UpdateButtonTest {
    static int checks;
    static void check(boolean value, String message) { checks++; if (!value) throw new AssertionError(message); }
    static final Executor NOW = Runnable::run;

    static String read(Path root, String file) throws Exception { return new String(Files.readAllBytes(root.resolve(file)), StandardCharsets.UTF_8); }
    /** Each marker appears once, in this order. */
    static void inOrder(String source, String what, String... markers) {
        int at = -1;
        for (String marker : markers) {
            int found = source.indexOf(marker);
            check(found >= 0 && source.indexOf(marker, found + 1) < 0, what + ": exactly one " + marker);
            check(found > at, what + ": " + marker + " comes after the previous row");
            at = found;
        }
    }

    public static void main(String[] args) throws Exception {
        Path root = Paths.get(args.length > 0 ? args[0] : ".");

        // Hidden with no update; shown with one. A fake source stands in for Google Play.
        AtomicBoolean play = new AtomicBoolean(false);
        AtomicInteger asked = new AtomicInteger();
        AppUpdate none = new AppUpdate(() -> { asked.incrementAndGet(); return play.get(); });
        check(!none.shown(), "hidden before any check");
        check(none.check("app start 1", NOW) && !none.shown(), "no update: hidden");
        AppUpdate one = new AppUpdate(() -> true);
        AtomicInteger changes = new AtomicInteger();
        one.listen(changes::incrementAndGet);
        check(one.check("keyboard open 1", NOW) && one.shown() && changes.get() == 1, "an update: shown, and the screen is told");
        AppUpdate failing = new AppUpdate(() -> { throw new IllegalStateException("not installed from Play"); });
        check(failing.check("app start", NOW) && !failing.shown(), "a failing check stays silent and hidden");

        // At most once per app start or keyboard open.
        check(!none.check("app start 1", NOW) && asked.get() == 1, "the same start doesn't ask twice");
        play.set(true);
        check(none.check("app start 2", NOW) && asked.get() == 2 && none.shown(), "the next start asks again and sees the update");
        check(!none.check(null, NOW), "no token, no check");

        // Off the main thread: the check runs on the executor it is given.
        AppUpdate slow = new AppUpdate(() -> true);
        String caller = Thread.currentThread().getName();
        AtomicReference<String> ran = new AtomicReference<>();
        ExecutorService background = Executors.newSingleThreadExecutor(r -> new Thread(r, "AMK-update-check"));
        CountDownLatch seen = new CountDownLatch(1);
        slow.listen(() -> { ran.set(Thread.currentThread().getName()); seen.countDown(); });
        slow.check(new Object(), background);
        check(seen.await(5, TimeUnit.SECONDS) && !caller.equals(ran.get()) && ran.get().equals("AMK-update-check"), "checked on the background thread");
        background.shutdown();

        // A tap calls the update flow, and only when the button is there.
        List<String> flows = new ArrayList<>();
        check(one.tap("setup screen", flows::add) && flows.equals(Collections.singletonList("setup screen")), "a tap starts the update flow");
        AppUpdate hidden = new AppUpdate(() -> false);
        check(!hidden.tap("setup screen", flows::add) && flows.size() == 1, "no update: a tap does nothing");

        // The Done button's colours: white on AMK green (rgb 2, 97, 98), the same in light and dark menus.
        check(AppUpdate.DONE_BACKGROUND == (0xff000000 | 2 << 16 | 97 << 8 | 98) && AppUpdate.DONE_TEXT == 0xffffffff, "Done colours");
        String completion = read(root, "src/com/emili/adaptivekeyboard/CompletionScreen.java");
        check(completion.contains("static final int GREEN=AppUpdate.DONE_BACKGROUND;"), "Done's green is the update button's green");
        String setup = read(root, "src/com/emili/adaptivekeyboard/SetupActivity.java");
        String paint = read(root, "src/com/emili/adaptivekeyboard/UpdateButton.java");
        check(paint.contains("setTextColor(AppUpdate.DONE_TEXT)") && paint.contains("Ui.background(AppUpdate.DONE_BACKGROUND,"), "the button is painted in Done's colours");
        check(setup.contains("if(view==done||view==update){UpdateButton.paint((Button)view,12,this);return;}"), "the menu theme never repaints Done or Update AMK (light or dark)");

        // Where it sits. Setup screen: subtitle, Update AMK, Enable AMK.
        check(Arrays.equals(AppUpdate.SETUP_ORDER, new String[]{"subtitle", "update", "enable"}), "setup order");
        inOrder(setup, "setup screen", "add(text(\"Adaptive Multilingual Keyboard\",16),12);", "add(update,14,52);", "TextView enableTitle=text(\"Enable AMK\",20);");
        check(setup.contains("update.setVisibility(updates.shown()?View.VISIBLE:View.GONE)"), "setup: shown only with an update");
        // Keyboard menu: the three tabs, then Update AMK across the same width and height, then AMK Plus and the pages.
        check(Arrays.equals(AppUpdate.MENU_ROWS, new String[]{"tabs", "update", "plus", "scroll"}), "menu order");
        String ime = read(root, "src/com/emili/adaptivekeyboard/AdaptiveIme.java");
        inOrder(ime, "keyboard menu", "setupPanel.addView(tabs,tabsSize);", "setupPanel.addView(updateRow,updateSize);", "setupPanel.addView(plusRow,plusRowSize);", "setupPanel.addView(scroll,");
        check(ime.contains("new LinearLayout.LayoutParams(-1,dp(44));tabsSize.setMargins(dp(6),dp(8),dp(6),dp(8));tabs.setPadding(dp(3),dp(3),dp(3),dp(3));")
            || ime.contains("tabs.setPadding(dp(3),dp(3),dp(3),dp(3));LinearLayout.LayoutParams tabsSize=new LinearLayout.LayoutParams(-1,dp(44));tabsSize.setMargins(dp(6),dp(8),dp(6),dp(8));"), "the tabs row the update row lines up with");
        check(ime.contains("tabSize.setMargins(dp(3),0,dp(3),0)"), "tab margins");
        check(AppUpdate.MENU_SIDE_DP == 6 + 3 + 3 && AppUpdate.MENU_HEIGHT_DP == 44 - 3 - 3, "the row covers exactly the three tabs' area");
        check(ime.contains("new LinearLayout.LayoutParams(-1,dp(AppUpdate.MENU_HEIGHT_DP));updateSize.setMargins(dp(AppUpdate.MENU_SIDE_DP),0,dp(AppUpdate.MENU_SIDE_DP),dp(AppUpdate.MENU_GAP_DP));"), "menu row size and margins");
        check(AppUpdate.menuRowDp(true) == 46 && AppUpdate.menuRowDp(false) == 0 && ime.contains("-dp(AppUpdate.menuRowDp(updates().shown()))"), "the pages give the row's height back: the keyboard keeps its height");
        check(ime.contains("updateRow.setVisibility(updates.shown()?View.VISIBLE:View.GONE)"), "menu: shown only with an update");

        // The collapsible OS warning: starts collapsed, toggles, says its state.
        Disclosure warning = new Disclosure();
        check(!warning.expanded() && warning.arrow().equals("▸") && warning.state().equals("Collapsed") && warning.action().equals("Show details"), "starts collapsed");
        warning.toggle();
        check(warning.expanded() && warning.arrow().equals("▾") && warning.state().equals("Expanded") && warning.action().equals("Hide details"), "a tap shows it");
        warning.toggle();
        check(!warning.expanded() && warning.arrow().equals("▸"), "another tap hides it");
        inOrder(setup, "warning", "text(\"Your phone shows a warning but don't worry\",16)", "TextView warningNote=text(ANDROID_WARNING_NOTE,14);", "Disclosure warningState=new Disclosure();", "        showWarning.run();", "TextView languagesTitle=text(\"Your languages\",20);");
        check(setup.contains("warningNote.setVisibility(warningState.expanded()?View.VISIBLE:View.GONE)"), "the paragraph follows the state");

        System.out.println("UpdateButtonTest: " + checks + " checks passed");
    }
}
