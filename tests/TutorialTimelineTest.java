package com.emili.adaptivekeyboard;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.regex.*;

/**
 * The tutorial's script against tests/fixtures/tutorial-timeline.json, which the iOS tutorial's XCTest also
 * reads, so both platforms play the same steps with the signature phrase (owner, 1 Dec 2026).
 * Args: <fixture> [--write] (--write regenerates the fixture from this timeline).
 */
public final class TutorialTimelineTest {
    static int checks;
    static void check(boolean value, String message) { checks++; if (!value) throw new AssertionError(message); }
    static String q(String s) { return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""; }
    static String panels(long t) {
        return (TutorialTimeline.standard(t) ? "standard " : "") + (TutorialTimeline.details(t) ? "details " : "") + (TutorialTimeline.exploring(t) ? "exploring " : "")
            + (TutorialTimeline.owlBar(t) ? "owlBar " : "") + (TutorialTimeline.meanings(t) ? (TutorialTimeline.synonyms(t) ? "synonyms " : "meanings ") : "");
    }
    static String sample(long p) {
        long t = TutorialTimeline.t(p);
        return "{\"position\": " + p + ", \"t\": " + t + ", \"caption\": " + q(TutorialTimeline.caption(t)) + ", \"shown\": " + q(TutorialTimeline.shown(t, "<translation>"))
            + ", \"pressed\": " + q(TutorialTimeline.pressed(t)) + ", \"panels\": " + q(panels(t)) + "}";
    }
    public static void main(String[] args) throws Exception {
        Path fixture = Paths.get(args[0]);
        if (args.length > 1 && args[1].equals("--write")) {
            StringBuilder out = new StringBuilder("{\n  \"phrase\": " + q(TutorialTimeline.PHRASE) + ",\n  \"word\": " + q(TutorialTimeline.WORD) + ",\n  \"end\": " + TutorialTimeline.END + ",\n  \"samples\": [\n");
            for (long p = 0; p <= TutorialTimeline.END; p += 250) out.append("    ").append(sample(p)).append(p + 250 <= TutorialTimeline.END ? ",\n" : "\n");
            Files.write(fixture, out.append("  ]\n}\n").toString().getBytes(StandardCharsets.UTF_8));
            return;
        }
        String json = new String(Files.readAllBytes(fixture), StandardCharsets.UTF_8);
        check(json.contains("\"phrase\": " + q(TutorialTimeline.PHRASE)) && TutorialTimeline.PHRASE.equals("Every word opens a new world"), "the signature phrase");
        Matcher m = Pattern.compile("\\{\"position\": (\\d+),[^\\n]*\\}").matcher(json);
        int samples = 0;
        while (m.find()) { samples++; check(m.group(0).equals(sample(Long.parseLong(m.group(1)))), "sample at " + m.group(1) + ": expected " + m.group(0) + ", got " + sample(Long.parseLong(m.group(1)))); }
        check(samples == 137, "samples every 250 ms: " + samples);
        // The script's beats, in order: switch, type, explore, retype, the Owl, auto-translation, lion/feathers, ready.
        check(TutorialTimeline.caption(TutorialTimeline.t(0)).equals("Switch to AMK") && TutorialTimeline.caption(TutorialTimeline.t(TutorialTimeline.END)).equals("Ready to type"), "first and last steps");
        check(TutorialTimeline.shown(TutorialTimeline.t(5800), "").equals("Every word opens a new world") && TutorialTimeline.shown(TutorialTimeline.t(5000), "").equals("Every word opens a new worl"), "types up to \"worl\", then picks \"world\"");
        check(TutorialTimeline.shown(TutorialTimeline.t(24000), "T").equals("T"), "the Owl's translation replaces the phrase");
        System.out.println("TutorialTimelineTest: " + checks + " checks passed");
    }
}
