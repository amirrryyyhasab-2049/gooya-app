package app.gooya.tts.pdf;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * ترتیب‌دهی منطقی متن یک خط PDF (فارسی/عربی همراه با عدد و لاتین).
 * PDF حروف را به ترتیب «دیداری» (چپ به راست) ذخیره می‌کند؛ این کلاس از روی مختصات هر حرف (Glyph)
 * ترتیب درست خواندن را بازمی‌سازد. هر Glyph یک واحد تقسیم‌ناپذیر است، پس لیگاتورهایی مثل «لا» که
 * فونت در یک گلیف می‌گذارد هرگز وارونه نمی‌شوند. این کلاس به اندروید یا PDFBox وابسته نیست.
 */
public final class PdfTextOrder {

    private PdfTextOrder() { }

    /** یک حرف/گلیف با مختصات افقی */
    public static final class Glyph {
        public String text;
        public final float x;
        public final float end;
        public final float spaceWidth;
        /** اندازهٔ فونت (pt)؛ ۰ یعنی نامعلوم. فاصلهٔ کلمه‌ها از روی همین سنجیده می‌شود، نه از عرض «فاصلهٔ فونت» */
        public final float fontSize;

        public Glyph(String text, float x, float end, float spaceWidth) {
            this(text, x, end, spaceWidth, 0f);
        }

        public Glyph(String text, float x, float end, float spaceWidth, float fontSize) {
            this.text = text == null ? "" : text;
            this.x = x;
            this.end = end;
            this.spaceWidth = spaceWidth;
            this.fontSize = fontSize;
        }
    }

    private static final int R = 1, L = 2, N = 0;

    private static final class Unit {
        String text;
        int kind;

        Unit(String text, int kind) {
            this.text = text;
            this.kind = kind;
        }
    }

    // ------------------------------------------------------------------ خط ← متن منطقی

    public static String lineToLogical(List<Glyph> input) {
        return lineToLogical(input, false);
    }

    /** تعداد حروف راست‌به‌چپ و لاتین یک خط؛ برای تعیین جهت غالب صفحه */
    public static int[] countScripts(List<Glyph> glyphs) {
        int r = 0, latin = 0;
        for (Glyph g : glyphs) {
            if (g.text.isEmpty() || isBlank(g.text)) continue;
            int cp = g.text.codePointAt(0);
            byte d = Character.getDirectionality(cp);
            if (d == Character.DIRECTIONALITY_RIGHT_TO_LEFT || d == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC) r++;
            else if (d == Character.DIRECTIONALITY_LEFT_TO_RIGHT && Character.isLetter(cp)) latin++;
        }
        return new int[]{r, latin};
    }

    /**
     * @param pageRtl اگر بیشتر متن صفحه راست‌به‌چپ است، خطی که فقط چند واژهٔ فارسی کنارِ یک نشانی/واژهٔ
     *                لاتین بلند دارد هم راست‌به‌چپ خوانده می‌شود (مثلاً خطِ دوم یک بند شکسته‌شده)
     */
    public static String lineToLogical(List<Glyph> input, boolean pageRtl) {
        if (input.isEmpty()) return "";
        List<Glyph> glyphs = attachMarks(input);
        sortVisually(glyphs);

        // ۱) فاصله‌ها: نویسهٔ فاصلهٔ خود PDF، یا شکاف بین دو گلیف.
        // عرض «فاصلهٔ فونت» که PDFBox می‌دهد در بسیاری از فونت‌های فارسی غلط است (خیلی کوچک: «س ل ا م»؛
        // خیلی بزرگ: «کلمه‌هایچسبیده»). پس آستانه از روی اندازهٔ فونت و پراکندگی شکاف‌های همان خط ساخته می‌شود.
        float fontSize = medianFontSize(glyphs);
        float gapEm = fontSize > 0f ? adaptiveGapThreshold(glyphs, fontSize) : -1f;
        List<Unit> units = new ArrayList<>();
        Glyph prev = null;
        boolean anyRtl = false;
        for (Glyph g : glyphs) {
            if (g.text.isEmpty()) continue;
            if (prev != null && !isBlank(prev.text) && !isBlank(g.text)) {
                boolean gap;
                if (gapEm >= 0f) {
                    gap = g.x - prev.end > gapEm * fontSize;
                } else {
                    float space = Math.max(prev.spaceWidth, g.spaceWidth);
                    gap = g.x - prev.end > 0.3f * space;
                }
                if (gap) units.add(new Unit(" ", N));
            }
            int kind = isBlank(g.text) ? N : kindOf(g.text);
            if (isBlank(g.text)) {
                g = new Glyph(" ", g.x, g.end, g.spaceWidth);
            }
            if (kind == R) anyRtl = true;
            units.add(new Unit(g.text, kind));
            prev = g;
        }
        if (!anyRtl) return joinAll(units);

        // ۲) جداکنندهٔ عددی (۱٬۲۳۴ یا ۱۲:۳۰ یا ۵۰٪) کنار رقم‌ها جزو عدد است
        for (int i = 0; i < units.size(); i++) {
            Unit u = units.get(i);
            if (u.kind != N || u.text.length() != 1) continue;
            int d = Character.getDirectionality(u.text.charAt(0));
            boolean prevDigit = i > 0 && isDigit(units.get(i - 1));
            boolean nextDigit = i + 1 < units.size() && isDigit(units.get(i + 1));
            if ((d == Character.DIRECTIONALITY_COMMON_NUMBER_SEPARATOR
                    || d == Character.DIRECTIONALITY_EUROPEAN_NUMBER_SEPARATOR) && prevDigit && nextDigit) {
                u.kind = L;
            } else if (d == Character.DIRECTIONALITY_EUROPEAN_NUMBER_TERMINATOR && (prevDigit || nextDigit)) {
                u.kind = L;
            }
        }

        // ۳) جهت کلی خط: اگر حروف لاتین بیشتر از حروف راست‌به‌چپ باشد، خط چپ‌به‌راست است
        int rCount = 0, latin = 0;
        for (Unit u : units) {
            if (u.kind == R) rCount++;
            else if (u.kind == L && Character.isLetter(u.text.codePointAt(0))) latin++;
        }
        int base = (rCount >= latin || (pageRtl && rCount > 0)) ? R : L;

        // ۴) خنثی‌ها (فاصله، نقطه، گیومه، پرانتز) جهت دو همسایهٔ قوی را می‌گیرند، وگرنه جهت کلی
        int n = units.size();
        int[] dir = new int[n];
        for (int i = 0; i < n; i++) dir[i] = units.get(i).kind;
        for (int i = 0; i < n; ) {
            if (dir[i] != N) {
                i++;
                continue;
            }
            int j = i;
            while (j < n && dir[j] == N) j++;
            int left = i > 0 ? dir[i - 1] : base;
            int right = j < n ? dir[j] : base;
            int d = left == right ? left : base;
            for (int k = i; k < j; k++) dir[k] = d;
            i = j;
        }

        // ۵) دسته‌های هم‌جهت؛ ترتیب دسته‌ها در خط راست‌به‌چپ برعکس می‌شود و داخل هر دستهٔ راست‌به‌چپ هم
        List<List<Unit>> runs = new ArrayList<>();
        List<Integer> runDirs = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            if (runs.isEmpty() || runDirs.get(runDirs.size() - 1) != dir[i]) {
                runs.add(new ArrayList<Unit>());
                runDirs.add(dir[i]);
            }
            runs.get(runs.size() - 1).add(units.get(i));
        }
        if (base == R) {
            Collections.reverse(runs);
            Collections.reverse(runDirs);
        }
        StringBuilder sb = new StringBuilder();
        for (int r = 0; r < runs.size(); r++) {
            List<Unit> run = runs.get(r);
            if (runDirs.get(r) == R) Collections.reverse(run);
            for (Unit u : run) sb.append(u.text);
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------ کمکی

    /** میانهٔ اندازهٔ فونت حرف‌های واقعی خط (۰ اگر هیچ‌کدام اندازه نداشت) */
    private static float medianFontSize(List<Glyph> glyphs) {
        float[] sizes = new float[glyphs.size()];
        int n = 0;
        for (Glyph g : glyphs) {
            if (g.text.isEmpty() || isBlank(g.text) || !(g.fontSize > 0f)) continue;
            sizes[n++] = g.fontSize;
        }
        if (n == 0) return 0f;
        java.util.Arrays.sort(sizes, 0, n);
        return sizes[n / 2];
    }

    /**
     * آستانهٔ شکاف (بر حسب em) که از آن به بعد بین دو گلیف فاصله می‌گذاریم.
     * شکاف‌های یک خط معمولاً دو دسته‌اند: ریز (داخل کلمه، حدود صفر) و درشت (بین کلمه‌ها؛ در متن تراز‌شده
     * اندازه‌های مختلف). مرز، «اولین پرش معنادار» از پایین است، نه بزرگ‌ترین پرش، تا کلمه‌هایی که
     * خیلی نزدیک هم‌اند هم از هم جدا شوند. اگر دو دستهٔ روشنی نبود (یک کلمهٔ تکی یا عنوان با فاصلهٔ
     * حروف یکنواخت) آستانهٔ ثابت و محافظه‌کارانه به کار می‌رود.
     */
    private static float adaptiveGapThreshold(List<Glyph> glyphs, float fontSize) {
        final float fallback = 0.20f, minT = 0.07f, maxT = 0.30f;
        float[] gaps = new float[glyphs.size()];
        int n = 0;
        Glyph prev = null;
        for (Glyph g : glyphs) {
            if (g.text.isEmpty()) continue;
            if (prev != null && !isBlank(prev.text) && !isBlank(g.text)) {
                gaps[n++] = Math.max(0f, (g.x - prev.end) / fontSize);
            }
            prev = g;
        }
        if (n < 2) return fallback;
        java.util.Arrays.sort(gaps, 0, n);
        for (int i = 0; i + 1 < n; i++) {
            if (gaps[i + 1] - gaps[i] >= 0.08f && gaps[i + 1] >= 0.12f) {
                float t = (gaps[i] + gaps[i + 1]) / 2f;
                return Math.max(minT, Math.min(maxT, t));
            }
        }
        return fallback;
    }

    /**
     * مرتب‌سازی چپ‌به‌راست پایدار با تلورانس: دو گلیف که تقریباً در یک نقطه‌اند (مثلاً نیم‌فاصله و
     * حرف بعدی) ترتیب اصلی جریان محتوا را حفظ می‌کنند. چون جریان محتوا تقریباً مرتب است،
     * مرتب‌سازی درجی سریع است.
     */
    private static void sortVisually(List<Glyph> list) {
        final float eps = 0.5f;
        for (int i = 1; i < list.size(); i++) {
            Glyph g = list.get(i);
            int j = i - 1;
            while (j >= 0 && list.get(j).x > g.x + eps) {
                list.set(j + 1, list.get(j));
                j--;
            }
            list.set(j + 1, g);
        }
    }

    /** نشانه‌های ترکیبی (مثل ٔ و اعراب) به نزدیک‌ترین حرف پایه می‌چسبند تا هنگام وارونه‌کردن جدا نشوند */
    private static List<Glyph> attachMarks(List<Glyph> input) {
        List<Glyph> bases = new ArrayList<>();
        List<Glyph> marks = new ArrayList<>();
        for (Glyph g : input) {
            if (isAllMarks(g.text)) marks.add(g);
            else bases.add(g);
        }
        if (bases.isEmpty()) return new ArrayList<>(input);
        for (Glyph m : marks) {
            float c = (m.x + m.end) / 2f;
            Glyph best = null;
            float bestDist = Float.MAX_VALUE;
            for (Glyph b : bases) {
                float dist = (c >= b.x && c <= b.end) ? 0f : Math.min(Math.abs(c - b.x), Math.abs(c - b.end));
                if (dist < bestDist) {
                    bestDist = dist;
                    best = b;
                }
            }
            if (best != null) best.text = best.text + m.text;
        }
        return bases;
    }

    private static boolean isAllMarks(String s) {
        if (s.isEmpty()) return false;
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i);
            if (Character.getType(cp) != Character.NON_SPACING_MARK) return false;
            i += Character.charCount(cp);
        }
        return true;
    }

    private static boolean isBlank(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (!(c == ' ' || c == '\t' || c == '\u00A0')) return false;
        }
        return true;
    }

    private static boolean isDigit(Unit u) {
        int d = Character.getDirectionality(u.text.codePointAt(0));
        return d == Character.DIRECTIONALITY_EUROPEAN_NUMBER || d == Character.DIRECTIONALITY_ARABIC_NUMBER;
    }

    private static int kindOf(String text) {
        int cp = text.codePointAt(0);
        byte d = Character.getDirectionality(cp);
        if (d == Character.DIRECTIONALITY_RIGHT_TO_LEFT || d == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC) return R;
        if (d == Character.DIRECTIONALITY_LEFT_TO_RIGHT || d == Character.DIRECTIONALITY_EUROPEAN_NUMBER
                || d == Character.DIRECTIONALITY_ARABIC_NUMBER) return L;
        return N;
    }

    private static String joinAll(List<Unit> units) {
        StringBuilder sb = new StringBuilder();
        for (Unit u : units) sb.append(u.text);
        return sb.toString();
    }

    // ------------------------------------------------------------------ پاک‌سازی ملایم

    /** فقط ظاهر نویسه‌ها یکدست می‌شود (بدون خلاصه‌سازی یا بازنویسی). */
    public static String clean(String text) {
        if (text == null || text.isEmpty()) return "";
        StringBuilder sb = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            i += Character.charCount(cp);
            if (cp == 0 || cp == 0xAD || cp == 0x200B || cp == 0x200D || cp == 0xFEFF
                    || cp == 0x200E || cp == 0x200F || (cp >= 0x202A && cp <= 0x202E) || (cp >= 0x2066 && cp <= 0x2069)) {
                continue; // نویسه‌های نامرئی بی‌فایده (نیم‌فاصلهٔ U+200C می‌ماند)
            }
            if ((cp >= 0xFB50 && cp <= 0xFDFF) || (cp >= 0xFE70 && cp <= 0xFEFF) || (cp >= 0xFB00 && cp <= 0xFB06)) {
                sb.append(Normalizer.normalize(new String(Character.toChars(cp)), Normalizer.Form.NFKC));
            } else if (cp == 0x064A || cp == 0x0649) {
                sb.append('\u06CC'); // ي ى ← ی
            } else if (cp == 0x0643) {
                sb.append('\u06A9'); // ك ← ک
            } else {
                sb.appendCodePoint(cp);
            }
        }
        // فاصله‌های اضافی را جمع می‌کنیم و خط‌های خالی پیاپی را به یک خط خالی کاهش می‌دهیم
        String[] lines = sb.toString().split("\n", -1);
        StringBuilder out = new StringBuilder();
        int blank = 0;
        boolean first = true;
        for (String line : lines) {
            String t = line.replaceAll("[ \\t\\u00A0]{2,}", " ").replaceAll("^[ \\t\\u00A0]+|[ \\t\\u00A0]+$", "");
            if (t.isEmpty()) {
                blank++;
                continue;
            }
            if (!first) out.append(blank > 0 ? "\n\n" : "\n");
            out.append(t);
            blank = 0;
            first = false;
        }
        return out.toString();
    }
}
