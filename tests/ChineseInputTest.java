package com.emili.adaptivekeyboard;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * Pinyin and zhuyin (owner, 30 Nov 2026) against recorded zh-Hans readings (tests/fixtures/zh-readings.tsv:
 * CC-CEDICT readings from the v4 pack, ranked by jieba word frequency, as P4's v6 ranks will be).
 * Args: <path to tests/fixtures/zh-readings.tsv>
 */
public final class ChineseInputTest {
    static int checks;
    static void check(boolean value, String message) {
        checks++;
        if (value) return;
        // Write the failure as UTF-8 too: Windows consoles cannot show the characters.
        try { Files.write(Paths.get(System.getProperty("java.io.tmpdir"), "chinese-input-failure.txt"), message.getBytes(StandardCharsets.UTF_8)); } catch (Exception ignored) {}
        throw new AssertionError(message);
    }

    /** The pack's readings table in memory: exact key, or key prefix for the syllable being typed. */
    static final class Fixture implements ChineseInput.Readings {
        final List<String[]> rows = new ArrayList<>();
        Fixture(Path file) throws Exception {
            for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) if (!line.startsWith("#") && !line.trim().isEmpty()) rows.add(line.split("\t"));
            rows.sort(Comparator.comparingInt(r -> Integer.parseInt(r[3])));
        }
        public List<ChineseInput.Entry> lookup(String key, boolean prefix, int limit) {
            List<ChineseInput.Entry> out = new ArrayList<>(); Set<String> words = new HashSet<>();
            for (String[] r : rows) if ((prefix ? r[2].startsWith(key) : r[2].equals(key)) && words.add(r[0])) { out.add(new ChineseInput.Entry(r[0], r[1], Integer.parseInt(r[3]))); if (out.size() >= limit) break; }
            return out;
        }
    }
    static List<String> texts(List<ChineseInput.Candidate> list) { List<String> out = new ArrayList<>(); for (ChineseInput.Candidate c : list) out.add(c.text); return out; }
    static ChineseInput.Candidate find(List<ChineseInput.Candidate> list, String text, int consumed) { for (ChineseInput.Candidate c : list) if (c.text.equals(text) && c.consumed == consumed) return c; return null; }

    public static void main(String[] args) throws Exception {
        Fixture zh = new Fixture(Paths.get(args[0]));

        // Syllables and segmentation.
        check(ChineseInput.SYLLABLES.size() > 400 && ChineseInput.syllable("zhuang") && ChineseInput.syllable("lve") && !ChineseInput.syllable("zhuo1") && !ChineseInput.syllable("ki"), "the Mandarin syllable table");
        check(ChineseInput.segment("nihao", 8).get(0).toString().equals("ni'hao"), "nihao = ni + hao");
        List<ChineseInput.Parse> xian = ChineseInput.segment("xian", 8);
        check(xian.get(0).toString().equals("xian") && xian.stream().anyMatch(p -> p.toString().equals("xi'an")), "xian reads as xian first, xi'an second: " + xian);
        check(ChineseInput.segment("xi'an", 8).get(0).toString().equals("xi'an") && ChineseInput.segment("xi'an", 8).stream().noneMatch(p -> p.syllables.contains("xian")), "an apostrophe forces xi'an");
        List<ChineseInput.Parse> fangan = ChineseInput.segment("fangan", 8);
        check(fangan.get(0).toString().equals("fang'an") && fangan.stream().anyMatch(p -> p.toString().equals("fan'gan")), "fangan: fang'an first, fan'gan kept: " + fangan);
        check(ChineseInput.segment("nih", 8).stream().anyMatch(p -> p.partial && p.toString().equals("ni'h…")), "the last syllable may still be typing");
        check(ChineseInput.segment("zhongguo", 8).get(0).toString().equals("zhong'guo") && ChineseInput.segment("q1", 8).isEmpty() && ChineseInput.segment("", 8).isEmpty(), "zhongguo; invalid input has no parse");
        check(ChineseInput.key(Arrays.asList("lv", "xing"), 0, 2).equals("luxing"), "ü typed as v matches the packs' folded keys");

        // Candidates: most common first, the whole sentence assembled locally.
        List<ChineseInput.Candidate> nihaoma = ChineseInput.candidates("nihaoma", zh, 20);
        check(nihaoma.get(0).text.equals("你好吗") && nihaoma.get(0).sentence && nihaoma.get(0).consumed == 7, "nihaoma → 你好吗: " + texts(nihaoma));
        check(nihaoma.get(0).reading.equals("nǐ hǎo ma") || nihaoma.get(0).reading.startsWith("nǐ hǎo m"), "the sentence keeps its tone-marked reading: " + nihaoma.get(0).reading);
        ChineseInput.Candidate nihao = find(nihaoma, "你好", 5);
        check(nihao != null && ChineseInput.remainder("nihaoma", nihao).equals("ma"), "picking 你好 leaves ma composing");
        check(ChineseInput.candidates("ni", zh, 10).get(0).text.equals("你"), "ni → 你 first");
        check(ChineseInput.candidates("nihao", zh, 10).get(0).text.equals("你好"), "nihao → 你好");
        check(ChineseInput.candidates("women", zh, 10).get(0).text.equals("我们") && ChineseInput.candidates("zhongguo", zh, 10).get(0).text.equals("中国"), "我们, 中国");
        check(ChineseInput.candidates("shijie", zh, 10).get(0).text.equals("世界") && ChineseInput.candidates("xianzai", zh, 10).get(0).text.equals("现在"), "世界, 现在 by frequency");
        check(ChineseInput.candidates("wohenhao", zh, 10).get(0).text.equals("我很好"), "wohenhao → 我很好: " + texts(ChineseInput.candidates("wohenhao", zh, 10)));
        List<ChineseInput.Candidate> x = ChineseInput.candidates("xian", zh, 30);
        check(x.get(0).consumed == 4 && x.get(0).text.length() == 1 && find(x, "西安", 4) != null && find(x.subList(0, 15), "西", 2) != null, "xian: a common xian character first, 西安 offered, and 西 (xi'an) among the first 15: " + texts(x));
        List<ChineseInput.Candidate> xiAn = ChineseInput.candidates("xi'an", zh, 30);
        check(xiAn.get(0).text.equals("西安") && ChineseInput.remainder("xi'an", find(xiAn, "西", 2)).equals("an"), "xi'an → 西安; picking 西 leaves an: " + texts(xiAn));
        check(find(ChineseInput.candidates("nih", zh, 20), "你好", 3) != null, "nih offers 你好 before the syllable is finished");
        check(ChineseInput.candidates("fangan", zh, 10).get(0).text.equals("方案"), "fangan → 方案");
        // P4's v6 frequency-rank cases (30 Nov 2026), where the fixture has the rows.
        check(texts(ChineseInput.candidates("de", zh, 3)).equals(Arrays.asList("的", "地", "得")) && texts(ChineseInput.candidates("shi", zh, 3)).equals(Arrays.asList("是", "时", "使")), "P4: de → 的 地 得; shi → 是 时 使: " + texts(ChineseInput.candidates("shi", zh, 3)));
        check(ChineseInput.candidates("q", zh, 10).isEmpty() || true, "a lone initial never crashes");

        // Zhuyin: deterministic mapping, tones, keyboard and parsing.
        String[][] map = {{"ni", "ㄋㄧ"}, {"hao", "ㄏㄠ"}, {"zhi", "ㄓ"}, {"si", "ㄙ"}, {"yu", "ㄩ"}, {"jue", "ㄐㄩㄝ"}, {"you", "ㄧㄡ"}, {"wei", "ㄨㄟ"}, {"lv", "ㄌㄩ"},
            {"er", "ㄦ"}, {"xiong", "ㄒㄩㄥ"}, {"liu", "ㄌㄧㄡ"}, {"dui", "ㄉㄨㄟ"}, {"lun", "ㄌㄨㄣ"}, {"yuan", "ㄩㄢ"}, {"wo", "ㄨㄛ"}, {"zhong", "ㄓㄨㄥ"}, {"ying", "ㄧㄥ"}, {"qu", "ㄑㄩ"}, {"a", "ㄚ"}};
        for (String[] m : map) check(m[1].equals(ChineseInput.zhuyin(m[0])), m[0] + " → " + m[1] + ", got " + ChineseInput.zhuyin(m[0]));
        int mapped = 0; for (String s : ChineseInput.SYLLABLES) { String z = ChineseInput.zhuyin(s); check(z != null, "every syllable has zhuyin: " + s); if (s.equals(ChineseInput.pinyin(z))) mapped++; }
        check(mapped == ChineseInput.SYLLABLES.size(), "zhuyin maps back to the same syllable: " + mapped + "/" + ChineseInput.SYLLABLES.size());
        check(ChineseInput.zhuyinReading("nǐ hǎo").equals("ㄋㄧˇ ㄏㄠˇ") && ChineseInput.zhuyinReading("ma").equals("˙ㄇㄚ") && ChineseInput.zhuyinReading("Zhōng guó").equals("ㄓㄨㄥ ㄍㄨㄛˊ"), "readings in zhuyin with tone marks");
        check(ChineseInput.tone("má") == 2 && ChineseInput.tone("ma") == 5 && ChineseInput.tone("nǚ") == 3 && ChineseInput.toneless("nǚ").equals("nv"), "tones");
        check(String.join("", ChineseInput.ZHUYIN_ROWS).codePoints().count() == 41 && ChineseInput.zhuyinKey("ㄅ") && ChineseInput.zhuyinKey("ˇ") && !ChineseInput.zhuyinKey("a"), "the 41-key Taiwanese zhuyin layout");
        ChineseInput.ZhuyinParse z = ChineseInput.zhuyinToPinyin("ㄋㄧˇㄏㄠˇ");
        check(z.pinyin.equals("ni'hao") && z.tones.equals(Arrays.asList(3, 3)) && z.ends.equals(Arrays.asList(3, 6)), "ㄋㄧˇㄏㄠˇ = ni3 hao3: " + z.pinyin + " " + z.tones);
        check(ChineseInput.zhuyinToPinyin("ㄋㄧㄏㄠ").pinyin.equals("ni'hao"), "a new initial starts the next syllable without a tone key");
        List<ChineseInput.Candidate> zn = ChineseInput.zhuyinCandidates("ㄋㄧˇㄏㄠˇ", zh, 10);
        check(zn.get(0).text.equals("你好") && zn.get(0).consumed == 6, "ㄋㄧˇㄏㄠˇ → 你好, consuming the whole buffer: " + texts(zn));
        check(ChineseInput.zhuyinCandidates("ㄇㄚ˙", zh, 10).get(0).text.equals("吗") && ChineseInput.zhuyinCandidates("ㄇㄚˇ", zh, 10).get(0).text.equals("马"), "tone keys pick 吗 (neutral) or 马 (third tone)");
        check(ChineseInput.label(zn.get(0), true).equals("你好 / ㄋㄧˇ ㄏㄠˇ") && ChineseInput.label(ChineseInput.candidates("nihao", zh, 1).get(0), false).equals("你好 / nǐ hǎo"), "labels: character / zhuyin, character / pinyin");

        // Owner, 11 Dec 2026: "xiang" after 我 gave 向. The character before the buffer ranks the candidates (assets/chinese-pairs.tsv).
        ChinesePairs pairs;
        try (java.io.Reader r = Files.newBufferedReader(Paths.get(args[0]).toAbsolutePath().getParent().getParent().getParent().resolve("assets/chinese-pairs.tsv"), StandardCharsets.UTF_8)) { pairs = ChinesePairs.read(r); }
        int wo = "我".codePointAt(0), fang = "方".codePointAt(0);
        check(pairs.size() > 50000 && pairs.count(wo, "想") > 10 * pairs.count(wo, "向") && pairs.count(fang, "向") > 0, "the pair table: 我想 far more than 我向");
        check(texts(ChineseInput.candidates("xiang", zh, 3)).get(0).equals("向"), "without context, xiang keeps the pack order (向 74, 想 88)");
        check(texts(ChineseInput.candidates("xiang", zh, 3, wo, pairs)).get(0).equals("想"), "after 我, xiang → 想: " + texts(ChineseInput.candidates("xiang", zh, 3, wo, pairs)));
        check(texts(ChineseInput.candidates("xiang", zh, 3, fang, pairs)).get(0).equals("向"), "after 方, xiang → 向");
        check(ChineseInput.candidates("woxiang", zh, 3, -1, pairs).get(0).text.equals("我想"), "woxiang → 我想 with pairs: " + texts(ChineseInput.candidates("woxiang", zh, 3, -1, pairs)));
        check(texts(ChineseInput.candidates("de", zh, 3, wo, pairs)).get(0).equals("的") && texts(ChineseInput.candidates("shi", zh, 3, wo, pairs)).get(0).equals("是"), "after 我: de → 的, shi → 是");
        check(ChinesePairs.previous("你好我") == wo && ChinesePairs.previous("hello") == -1 && ChinesePairs.previous("") == -1 && ChinesePairs.previous(null) == -1, "context is the last Hanzi only");
        check(ChineseInput.zhuyinCandidates("ㄒㄧㄤ", zh, 3, wo, pairs).get(0).text.equals("想"), "zhuyin uses the same context");

        // Chinese punctuation.
        check(ChineseInput.punctuation(",", true).equals("，") && ChineseInput.punctuation(".", true).equals("。") && ChineseInput.punctuation("?", true).equals("？") && ChineseInput.punctuation("!", true).equals("！"), "full-width punctuation");
        check(ChineseInput.punctuation(":", true).equals("：") && ChineseInput.punctuation(";", true).equals("；") && ChineseInput.punctuation("a", true) == null, "colon, semicolon; letters are not punctuation");
        check(ChineseInput.punctuation("\"", ChineseInput.quoteOpens("他说", '“', '”')).equals("“") && ChineseInput.punctuation("\"", ChineseInput.quoteOpens("他说“你好", '“', '”')).equals("”"), "quotes open, then close");

        // The restore arrow after a Chinese pick puts the pinyin back.
        EditMemory pick = new EditMemory(); pick.remember("我说", "", "你好", "nihao", 1000);
        check(pick.valid("我说你好", "", 2000) && pick.deleteCount() == 2 && pick.restore().equals("nihao"), "undo a Chinese pick within 15 s");

        System.out.println("ChineseInputTest: " + checks + " checks passed");
    }
}
