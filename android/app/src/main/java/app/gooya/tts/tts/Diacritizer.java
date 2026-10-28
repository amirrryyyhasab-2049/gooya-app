package app.gooya.tts.tts;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * اعراب‌گذاری خودکار متن فارسی.
 * اولویت: واژه‌نامهٔ شخصی کاربر ← واژه‌نامهٔ پایه ← صرف فعل ← پسوندها.
 * واژه‌هایی که از قبل اعراب دارند دست‌نخورده می‌مانند.
 */
public final class Diacritizer {

    public static final String ZWNJ = "\u200C";
    private static final Pattern DIACRITICS = Pattern.compile("[\\u064B-\\u0652\\u0670]");
    private static final Pattern WORD = Pattern.compile("[\\u0621-\\u064A\\u066E-\\u06D3\\u200C\\u064B-\\u0652\\u0670]+");
    private static final Pattern HAS_LETTER = Pattern.compile("[\\u0621-\\u064A\\u066E-\\u06D3]");

    public static final class Result {
        public final String text;
        public final int totalWords;
        public final int markedWords;
        public final List<String> unknownWords;

        Result(String text, int totalWords, int markedWords, List<String> unknownWords) {
            this.text = text;
            this.totalWords = totalWords;
            this.markedWords = markedWords;
            this.unknownWords = unknownWords;
        }
    }

    private static final Map<String, String> PAST_ENDINGS = new LinkedHashMap<>();
    private static final Map<String, String> PRESENT_ENDINGS = new LinkedHashMap<>();
    private static final String[][] SUFFIXES = {
            {"هایشان", "هایِشان"}, {"هایتان", "هایِتان"}, {"هایمان", "هایِمان"}, {"هایی", "هایی"},
            {"هایش", "هایَش"}, {"هایت", "هایَت"}, {"هایم", "هایَم"}, {"های", "هایِ"}, {"ها", "ها"},
            {"ترین", "تَرین"}, {"تری", "تَری"}, {"تر", "تَر"},
            {"شان", "\u0650شان"}, {"تان", "\u0650تان"}, {"مان", "\u0650مان"},
            {"ان", "ان"}, {"یی", "یی"}, {"ای", "ای"},
            {"ش", "\u064Eش"}, {"ت", "\u064Eت"}, {"م", "\u064Eم"}, {"ی", "ی"},
    };

    private static final int K_NONE = 0, K_DUR = 1, K_NEG = 2, K_NEGDUR = 3, K_SUBJ = 4;
    private static final String[][] PREFIXES = {
            {"", "", "0"},
            {"نمی" + ZWNJ, "نِمی" + ZWNJ, "3"},
            {"نمی", "نِمی" + ZWNJ, "3"},
            {"می" + ZWNJ, "می" + ZWNJ, "1"},
            {"می", "می" + ZWNJ, "1"},
            {"ن", "نَ", "2"},
            {"ب", "", "4"},
    };

    static {
        PAST_ENDINGS.put("", "");
        PAST_ENDINGS.put("م", "\u064Eم");
        PAST_ENDINGS.put("ی", "ی");
        PAST_ENDINGS.put("یم", "یم");
        PAST_ENDINGS.put("ید", "ید");
        PAST_ENDINGS.put("ند", "\u064Eند");
        PAST_ENDINGS.put("ه", "ه");
        PAST_ENDINGS.put("ن", "\u064Eن");
        PAST_ENDINGS.put("ه" + ZWNJ + "ام", "ه" + ZWNJ + "اَم");
        PAST_ENDINGS.put("ه" + ZWNJ + "ای", "ه" + ZWNJ + "ای");
        PAST_ENDINGS.put("ه" + ZWNJ + "ایم", "ه" + ZWNJ + "ایم");
        PAST_ENDINGS.put("ه" + ZWNJ + "اید", "ه" + ZWNJ + "اید");
        PAST_ENDINGS.put("ه" + ZWNJ + "اند", "ه" + ZWNJ + "اَند");

        PRESENT_ENDINGS.put("م", "\u064Eم");
        PRESENT_ENDINGS.put("ی", "ی");
        PRESENT_ENDINGS.put("د", "\u064Eد");
        PRESENT_ENDINGS.put("یم", "یم");
        PRESENT_ENDINGS.put("ید", "ید");
        PRESENT_ENDINGS.put("ند", "\u064Eند");
    }

    private final Map<String, String> lexicon;
    private final List<Lexicon.Verb> verbs;

    public Diacritizer(Map<String, String> lexicon, List<Lexicon.Verb> verbs) {
        this.lexicon = lexicon;
        this.verbs = verbs;
    }

    public static String strip(String text) {
        return DIACRITICS.matcher(text).replaceAll("");
    }

    public static boolean hasDiacritics(String text) {
        return DIACRITICS.matcher(text).find();
    }

    public static String normalize(String text) {
        if (text == null) return "";
        return text.replace('ي', 'ی')
                .replace('ك', 'ک')
                .replace("ۀ", "هٔ")
                .replace("ـ", "")
                .replace("\r\n", "\n")
                .replace('\r', '\n')
                .replaceAll("[ \\t\\u00A0]+", " ")
                .replaceAll(" ?([،؛؟!,.:;])", "$1");
    }

    /** متن را برای ارسال به موتور گفتار آماده می‌کند */
    public static String prepareForEngine(String text) {
        if (text == null) return "";
        String cleaned = normalize(text)
                .replaceAll("[\\u200B\\uFEFF]", "") // Remove invisible formatting chars
                .replaceAll("[«»“”\"'‹›`‟]", " ")   // Convert all quote types to spaces to prevent TTS crash
                .replace("\u2026", "...")
                .replaceAll(" {2,}", " ")           // Collapse multiple consecutive spaces
                .trim();
        // نمادها (٪ @ $ * + = و ...) به کلمه تبدیل می‌شوند و علائم بی‌ربط حذف؛ اگر چیزی نماند، "" برمی‌گردد
        return SpeechText.speakable(cleaned);
    }

    public Result diacritize(String input, Map<String, String> userDictionary) {
        Map<String, String> dict = userDictionary == null ? Collections.<String, String>emptyMap() : userDictionary;
        String text = normalize(input);
        Matcher m = WORD.matcher(text);
        StringBuffer out = new StringBuffer(text.length() + 64);
        int total = 0, marked = 0;
        Set<String> unknown = new LinkedHashSet<>();

        while (m.find()) {
            String token = m.group();
            String replacement = token;
            if (!token.equals(ZWNJ) && HAS_LETTER.matcher(token).find()) {
                total++;
                if (hasDiacritics(token)) {
                    marked++;
                } else {
                    String resolved = resolveWord(token, dict);
                    if (resolved != null) {
                        if (!resolved.equals(token)) marked++;
                        replacement = resolved;
                    } else if (token.length() > 2 && unknown.size() < 40) {
                        unknown.add(token);
                    }
                }
            }
            m.appendReplacement(out, Matcher.quoteReplacement(replacement));
        }
        m.appendTail(out);
        return new Result(out.toString(), total, marked, new ArrayList<>(unknown));
    }

    private String lookupBase(String base, Map<String, String> dict) {
        String v = dict.get(base);
        if (v != null) return v;
        return lexicon.get(base);
    }

    private String resolveWord(String token, Map<String, String> dict) {
        String direct = lookupBase(token, dict);
        if (direct != null) return direct;

        String verb = conjugate(token);
        if (verb != null) return verb;

        for (String[] suffix : SUFFIXES) {
            for (String joiner : new String[]{ZWNJ, ""}) {
                String full = joiner + suffix[0];
                if (token.length() > full.length() + 1 && token.endsWith(full)) {
                    String base = token.substring(0, token.length() - full.length());
                    String baseVoc = lookupBase(base, dict);
                    if (baseVoc != null) {
                        String voc = suffix[1];
                        boolean endsWithHe = base.endsWith("ه");
                        boolean startsWithMark = voc.startsWith("\u064E") || voc.startsWith("\u0650");
                        String suffixVoc = voc;
                        if (joiner.equals(ZWNJ) && startsWithMark) suffixVoc = voc.substring(1);
                        else if (endsWithHe && joiner.isEmpty() && voc.startsWith("\u0650")) suffixVoc = ZWNJ + voc.substring(1);
                        else if (endsWithHe && joiner.isEmpty() && voc.startsWith("\u064E")) suffixVoc = ZWNJ + "ا" + voc;
                        return baseVoc + joiner + suffixVoc;
                    }
                }
            }
        }
        return null;
    }

    private String conjugate(String token) {
        for (String[] p : PREFIXES) {
            String raw = p[0], voc = p[1];
            int kind = Integer.parseInt(p[2]);
            if (!raw.isEmpty() && !token.startsWith(raw)) continue;
            String rest = token.substring(raw.length());
            if (rest.isEmpty()) continue;
            boolean preferPresent = kind == K_DUR || kind == K_NEGDUR || kind == K_SUBJ;

            for (Lexicon.Verb v : verbs) {
                String past = null, present = null;
                if (kind != K_SUBJ && rest.startsWith(v.past)) {
                    String e = PAST_ENDINGS.get(rest.substring(v.past.length()));
                    if (e != null) past = voc + v.pastV + e;
                }
                if (rest.startsWith(v.pres)) {
                    String e = PRESENT_ENDINGS.get(rest.substring(v.pres.length()));
                    if (e != null) present = (kind == K_SUBJ ? v.b : voc) + v.presV + e;
                }
                String matched = preferPresent ? (present != null ? present : past) : (past != null ? past : present);
                if (matched != null) return matched;

                if (kind == K_SUBJ || kind == K_NEG) {
                    String impRaw = v.imp != null ? v.imp : v.pres;
                    String impVoc = v.impV != null ? v.impV : v.presV;
                    if (rest.equals(impRaw)) return (kind == K_SUBJ ? v.b : voc) + impVoc;
                }
            }
        }
        return null;
    }
}
