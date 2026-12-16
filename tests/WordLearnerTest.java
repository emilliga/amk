package com.emili.adaptivekeyboard;

import java.util.*;

/** P6 item 6: words typed three times that no dictionary knows are learned as personal words. */
public final class WordLearnerTest {
    static int checks;
    static void check(boolean value, String message) { checks++; if (!value) throw new AssertionError(message); }

    /** Drives the learner the way AdaptiveIme.learnBeforeKey does, one key at a time. */
    static final class Typist {
        String text = "";
        final WordLearner learner;
        final Set<String> known;
        final List<String> learned = new ArrayList<>();
        Typist(WordLearner learner, String... known) { this.learner = learner; this.known = new HashSet<>(Arrays.asList(known)); }
        void count(String word) {
            if (word == null) return;
            String result = learner.count(word, known.contains(word.toLowerCase(Locale.ROOT)));
            if (result != null) { learned.add(result); known.add(result.toLowerCase(Locale.ROOT)); }
        }
        Typist type(String keys) {
            for (int i = 0; i < keys.length(); ) {
                int cp = keys.codePointAt(i); String key = new String(Character.toChars(cp)); i += key.length();
                if (Character.isLetter(cp)) count(learner.letter(key, text));
                else if (WordLearner.isSeparator(key)) count(learner.separator(text));
                else if (WordLearner.joiner(cp) && !WordLearner.trailingWord(text).isEmpty()) count(learner.letter(key, text));
                else count(learner.other(text));
                text += key;
            }
            return this;
        }
        Typist backspace() { text = text.substring(0, text.length() - 1); learner.deleted(text); return this; }
        /** A tapped suggestion or correction: text appears without key events. */
        Typist suggestion(String inserted) { text += inserted; return this; }
        Typist finish() { count(learner.confirm()); learner.reset(); return this; }
    }

    public static void main(String[] args) {
        // Pure rules.
        check(WordLearner.countable("zorbix"), "plain word");
        check(WordLearner.countable("don't") && WordLearner.countable("rock-n-roll") && WordLearner.countable("añoranza"), "apostrophes, hyphens and accents inside a word");
        check(!WordLearner.countable("a") && !WordLearner.countable("x"), "under 2 letters");
        check(!WordLearner.countable("abc1") && !WordLearner.countable("123") && !WordLearner.countable("a@b") && !WordLearner.countable("www.x"), "digits, @, dots");
        check(!WordLearner.countable("-ab") && !WordLearner.countable("ab-") && !WordLearner.countable("'ab"), "must start and end with a letter");
        check(!WordLearner.countable("abcdefghijklmnopqrstuvwxyzabcdefghijklmno"), "over 40 letters");
        check(WordLearner.isSeparator(" ") && WordLearner.isSeparator("\n") && WordLearner.isSeparator(",") && WordLearner.isSeparator("."), "separators");
        check(!WordLearner.isSeparator("@") && !WordLearner.isSeparator("/") && !WordLearner.isSeparator("1") && !WordLearner.isSeparator("a"), "not separators");
        check(WordLearner.trailingWord("hola zorbix").equals("zorbix") && WordLearner.trailingWord("hola ").isEmpty(), "trailing word");
        check(WordLearner.token("x (zorbix").equals("zorbix") && WordLearner.token("a@zorbix").equals("a@zorbix"), "token keeps symbols");
        check(WordLearner.form("Zorbix", true).equals("zorbix"), "sentence-start capital is dropped");
        check(WordLearner.form("Zsofi", false).equals("Zsofi"), "mid-sentence capital is kept");
        check(WordLearner.form("NASA", true).equals("NASA"), "acronyms keep their case");

        // Threshold: the third use is learned, not before.
        Typist t = new Typist(new WordLearner(), "i", "like", "the");
        t.type("I like zorbix ").type("the ");
        check(t.learned.isEmpty() && t.learner.uses("zorbix") == 1, "one use counted after moving on");
        t.type("zorbix ").type("the ");
        check(t.learned.isEmpty() && t.learner.uses("zorbix") == 2, "two uses, not learned yet");
        t.type("zorbix.").finish();
        check(t.learned.equals(Collections.singletonList("zorbix")), "learned on the third use: " + t.learned);
        check(t.learner.uses("zorbix") == 0 && t.learner.size() == 0, "a learned word leaves the pending counts");
        t.type(" zorbix zorbix zorbix ").finish();
        check(t.learned.size() == 1, "a personal word is never counted again");

        // Known dictionary words never count.
        t = new Typist(new WordLearner(), "hello");
        for (int i = 0; i < 5; i++) t.type("hello ");
        t.finish();
        check(t.learned.isEmpty() && t.learner.size() == 0, "known words never count");

        // Exclusions: digits, emails, URLs, short words.
        t = new Typist(new WordLearner());
        for (int i = 0; i < 4; i++) t.type("abc1 user@zorbix.com www.zorbix.org http://zorbix/path #zorbix x v2beta ");
        t.finish();
        check(t.learned.isEmpty(), "no digits, emails, URLs, tags or single letters: " + t.learned);
        check(t.learner.uses("zorbix") == 0 && t.learner.uses("www") == 0 && t.learner.uses("user") == 0 && t.learner.uses("http") == 0, "no partial counts from URLs or emails");

        // Punctuation after a word still counts.
        t = new Typist(new WordLearner());
        t.type("zorbix, ").type("(zorbix) ").type("\"zorbix\"\n").finish();
        check(t.learned.equals(Collections.singletonList("zorbix")), "commas, brackets, quotes and return end a word: " + t.learned);

        // Accepted suggestions and corrections never count.
        t = new Typist(new WordLearner());
        for (int i = 0; i < 4; i++) { t.type("zo").suggestion("rbix"); t.type(" "); }
        t.suggestion("zorbix ").type("a ").finish();
        check(t.learned.isEmpty() && t.learner.uses("zorbix") == 0, "inserted suggestions never count");

        // Deleted right after typing it.
        // The cursor ends after "hi ", so only the deletion hook keeps "zorbix" from counting.
        t = new Typist(new WordLearner(), "hi", "next");
        t.type("hi ");
        for (int i = 0; i < 4; i++) { t.type("zorbix ").backspace(); t.backspace().backspace().backspace().backspace().backspace().backspace(); }
        t.type("next ").finish();
        check(t.learned.isEmpty() && t.learner.uses("zorbix") == 0, "deleted words never count");
        t = new Typist(new WordLearner());
        t.type("zorbix ").backspace().type("es ").finish();
        check(t.learner.uses("zorbix") == 0 && t.learner.uses("zorbixes") == 0, "an edited word counts as neither form");
        t = new Typist(new WordLearner());
        t.type("hi, zorbix, ").backspace().type(" next").finish();
        check(t.learner.uses("zorbix") == 1, "deleting only the space after a comma keeps the word");

        // Capitals: the sentence-start form is saved in lower case.
        t = new Typist(new WordLearner());
        t.type("Zorbix is here. Zorbix again. Zorbix ").finish();
        check(t.learned.equals(Collections.singletonList("zorbix")), "sentence-start capitals dropped: " + t.learned);
        t = new Typist(new WordLearner(), "hi", "and");
        t.type("hi Zsofi and Zsofi and Zsofi ").finish();
        check(t.learned.equals(Collections.singletonList("Zsofi")), "a name keeps its capital: " + t.learned);

        // Removal reset: forgetting a word starts its count again.
        WordLearner learner = new WordLearner();
        learner.count("zorbix", false); learner.count("zorbix", false);
        learner.forget("Zorbix");
        check(learner.uses("zorbix") == 0 && learner.dirty(), "forget clears the count");
        check(learner.count("zorbix", false) == null && learner.count("zorbix", false) == null && "zorbix".equals(learner.count("zorbix", false)), "three new uses after removal");
        learner.count("plimp", false); learner.count("plimp", true);
        check(learner.uses("plimp") == 0, "a word that became known loses its count");

        // Eviction: at most 500 pending words, oldest first.
        learner = new WordLearner();
        for (int i = 0; i < 500; i++) learner.count(name(i), false);
        learner.count(name(0), false); // touching the oldest makes it the newest
        learner.count("overflowword", false);
        check(learner.size() == WordLearner.CAPACITY, "bounded at 500: " + learner.size());
        check(learner.uses(name(0)) == 2 && learner.uses(name(1)) == 0 && learner.uses(name(2)) == 1, "evicts the least recently used");

        // Storage round trip.
        learner = new WordLearner();
        learner.count("zorbix", false); learner.count("zorbix", false); learner.count("Zsofi", false);
        String saved = learner.serialize();
        check(!learner.dirty(), "serialize clears dirty");
        WordLearner restored = WordLearner.parse(saved + "garbage\n9\tplimp\nx\t\n2\tab1\n");
        check(restored.uses("zorbix") == 2 && restored.uses("zsofi") == 1 && restored.size() == 2, "round trip keeps counts and drops bad lines");
        WordLearner again = WordLearner.parse(saved);
        check(again.count("zsofi", false) == null && "Zsofi".equals(again.count("zsofi", false)), "the capital form survives storage and later lower-case uses");
        check(WordLearner.parse(null).size() == 0 && WordLearner.parse("").size() == 0, "empty storage");

        // Private fields: password, incognito, URL and email fields never learn.
        int text = 1;
        check(TypingPolicy.wordLearning(text, 0), "plain text learns");
        check(!TypingPolicy.wordLearning(text | 128, 0) && !TypingPolicy.wordLearning(text | 144, 0) && !TypingPolicy.wordLearning(text | 224, 0), "password fields");
        check(!TypingPolicy.wordLearning(text, 0x1000000), "incognito / no personalized learning");
        check(!TypingPolicy.wordLearning(text | 16, 0) && !TypingPolicy.wordLearning(text | 32, 0) && !TypingPolicy.wordLearning(text | 208, 0), "URL and email fields");
        check(!TypingPolicy.wordLearning(2, 0), "number fields");

        System.out.println("WordLearnerTest: " + checks + " checks passed");
    }

    static String name(int i) {
        StringBuilder out = new StringBuilder("w");
        do { out.append((char) ('a' + i % 26)); i /= 26; } while (i > 0);
        return out.append("q").toString();
    }
}
