package app.gooya.tts.tts;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * متن را به قطعه‌های قابل خواندن تبدیل می‌کند و برای هر قطعه مکث مناسب (مثل یک گویندهٔ انسانی) تعیین می‌کند.
 * - پاراگراف‌ها: مکث بلند
 * - خطوط کوتاه (شعر): مکث موزون بین مصراع‌ها
 * - جمله‌ها: بر اساس نشانهٔ پایانی (نقطه، علامت سؤال، ویرگول، …)
 */
public final class Segmenter {

    public static final int KIND_SENTENCE = 0, KIND_CLAUSE = 1, KIND_LINE = 2, KIND_PARAGRAPH = 3;

    public static final class Segment {
        public final int index;
        public final String text;
        /** مکث بعد از این قطعه (میلی‌ثانیه) */
        public final int pauseAfter;
        public final int kind;

        Segment(int index, String text, int pauseAfter, int kind) {
            this.index = index;
            this.text = text;
            this.pauseAfter = pauseAfter;
            this.kind = kind;
        }
    }

    private static final int P_PERIOD = 620, P_EXCLAIM = 700, P_QUESTION = 720, P_ELLIPSIS = 950, P_COMMA = 300,
            P_SEMICOLON = 420, P_COLON = 450, P_LINE = 560, P_VERSE = 700, P_PARAGRAPH = 1050, P_FORCED = 160;

    private static final Pattern SENTENCE = Pattern.compile("[^.!?؟…]+[.!?؟…]+[»”\"'’›‟„)}\\]）】〕〉》」』]*|[^.!?؟…]+$");
    private static final Pattern CLAUSE = Pattern.compile("[^،,؛;:]+(?:[،,؛;:]+|$)");
    private static final Pattern PARAGRAPH_SPLIT = Pattern.compile("\\n\\s*\\n+");
    private static final Pattern WORD_SPLIT = Pattern.compile("[\\s\\u200C]+");
    private static final Pattern HAS_ALNUM = Pattern.compile("[\\p{L}\\p{N}]");

    private Segmenter() {}

    private static int terminalPause(String sentence) {
        String s = sentence.trim();
        if (s.isEmpty()) return 0;
        if (s.endsWith("...") || s.endsWith("…")) return P_ELLIPSIS;
        char last = s.charAt(s.length() - 1);
        switch (last) {
            case '.': return P_PERIOD;
            case '!': return P_EXCLAIM;
            case '?': case '؟': return P_QUESTION;
            case '،': case ',': return P_COMMA;
            case '؛': case ';': return P_SEMICOLON;
            case ':': return P_COLON;
            default: return 0;
        }
    }

    private static List<String> findAll(Pattern p, String text) {
        List<String> out = new ArrayList<>();
        Matcher m = p.matcher(text);
        while (m.find()) {
            String s = m.group().trim();
            if (!s.isEmpty()) out.add(s);
        }
        if (out.isEmpty() && !text.trim().isEmpty()) out.add(text.trim());
        return out;
    }

    private static List<String> splitLong(String sentence, int maxChars) {
        List<String> result = new ArrayList<>();
        if (sentence.length() <= maxChars) {
            result.add(sentence);
            return result;
        }
        List<String> clauses = findAll(CLAUSE, sentence);
        List<String> merged = new ArrayList<>();
        String buffer = "";
        for (String clause : clauses) {
            if (buffer.isEmpty()) buffer = clause;
            else if ((buffer + " " + clause).length() <= maxChars) buffer = buffer + " " + clause;
            else {
                merged.add(buffer);
                buffer = clause;
            }
        }
        if (!buffer.isEmpty()) merged.add(buffer);

        for (String piece : merged) {
            if (piece.length() <= maxChars) {
                result.add(piece);
                continue;
            }
            String cur = "";
            for (String w : piece.split(" ")) {
                if ((cur + " " + w).trim().length() > maxChars && !cur.isEmpty()) {
                    result.add(cur.trim());
                    cur = w;
                } else {
                    cur = cur + " " + w;
                }
            }
            if (!cur.trim().isEmpty()) result.add(cur.trim());
        }
        return result;
    }

    public static List<Segment> segment(String input, double pauseScale) {
        return segment(input, pauseScale, 220);
    }

    public static List<Segment> segment(String input, double pauseScale, int maxChars) {
        List<Segment> segments = new ArrayList<>();
        String text = Diacritizer.normalize(input).trim();
        if (text.isEmpty()) return segments;

        String[] paragraphs = PARAGRAPH_SPLIT.split(text);
        for (int pIdx = 0; pIdx < paragraphs.length; pIdx++) {
            List<String> lines = new ArrayList<>();
            for (String l : paragraphs[pIdx].split("\n")) {
                String t = l.trim();
                if (!t.isEmpty()) lines.add(t);
            }
            boolean looksLikePoem = lines.size() >= 2;
            for (String l : lines) {
                if (Diacritizer.strip(l).length() > 90) {
                    looksLikePoem = false;
                    break;
                }
            }

            for (int lIdx = 0; lIdx < lines.size(); lIdx++) {
                List<String> sentences = findAll(SENTENCE, lines.get(lIdx));
                for (int sIdx = 0; sIdx < sentences.size(); sIdx++) {
                    List<String> pieces = splitLong(sentences.get(sIdx), maxChars);
                    for (int pcIdx = 0; pcIdx < pieces.size(); pcIdx++) {
                        String piece = pieces.get(pcIdx);
                        boolean isLastPiece = pcIdx == pieces.size() - 1;
                        boolean isLastSentence = sIdx == sentences.size() - 1;
                        boolean isLastLine = lIdx == lines.size() - 1;
                        boolean isLastParagraph = pIdx == paragraphs.length - 1;

                        int pause = terminalPause(piece);
                        int kind = KIND_SENTENCE;
                        if (!isLastPiece) {
                            pause = pause != 0 ? pause : P_FORCED;
                            kind = KIND_CLAUSE;
                        } else if (isLastSentence) {
                            if (isLastLine) {
                                pause = Math.max(pause, P_PARAGRAPH);
                                kind = KIND_PARAGRAPH;
                            } else {
                                pause = Math.max(pause, looksLikePoem ? P_VERSE : P_LINE);
                                kind = KIND_LINE;
                            }
                        } else {
                            pause = pause != 0 ? pause : P_PERIOD;
                        }
                        if (isLastParagraph && isLastLine && isLastSentence && isLastPiece) pause = 0;

                        segments.add(new Segment(segments.size(), piece, (int) Math.round(pause * pauseScale), kind));
                    }
                }
            }
        }
        return segments;
    }

    public static int countWords(String text) {
        int n = 0;
        for (String w : WORD_SPLIT.split(Diacritizer.strip(text))) {
            if (HAS_ALNUM.matcher(w).find()) n++;
        }
        return n;
    }

    /** تخمین مدت‌زمان خواندن (ثانیه) */
    public static double estimateSeconds(List<Segment> segments, double rate) {
        int words = 0;
        long pauses = 0;
        for (Segment s : segments) {
            words += countWords(s.text);
            pauses += s.pauseAfter;
        }
        return words / (2.4 * Math.max(0.4, rate)) + pauses / 1000.0;
    }

    public static String formatDuration(double totalSeconds) {
        int s = (int) Math.max(0, Math.round(totalSeconds));
        int m = s / 60, r = s % 60;
        return m > 0 ? faNum(m) + " دقیقه و " + faNum(r) + " ثانیه" : faNum(r) + " ثانیه";
    }

    public static String faNum(long n) {
        return faNum(String.valueOf(n));
    }

    public static String faNum(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        for (char c : s.toCharArray()) {
            sb.append(c >= '0' && c <= '9' ? (char) ('۰' + (c - '0')) : c);
        }
        return sb.toString();
    }
}
