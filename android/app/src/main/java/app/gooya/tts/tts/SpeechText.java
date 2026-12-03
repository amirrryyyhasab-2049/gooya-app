package app.gooya.tts.tts;

import java.util.regex.Pattern;

/**
 * تبدیل نمادها و علائم به متن قابل‌خواندن برای موتور گفتار.
 * - ٪ @ $ * + − × ÷ = و عملگرهای ریاضی را به کلمهٔ فارسی تبدیل می‌کند.
 * - # ، پرانتز، آکولاد، ایموجی و علائم بی‌ربط را حذف می‌کند (محتوای داخل پرانتز خوانده می‌شود).
 * - اگر چیزی برای خواندن نماند، رشتهٔ خالی برمی‌گرداند تا برنامه آن بخش را رد کند، نه اینکه پخش متوقف شود.
 */
public final class SpeechText {

    private SpeechText() {}

    private static final String OPERAND_BEFORE = "[\\p{L}\\p{N})]";
    private static final String OPERAND_AFTER = "[\\p{L}\\p{N}(]";
    private static final String DIGIT = "[\\p{N}]";

    private static final Pattern BIDI = Pattern.compile("[\\u200E\\u200F\\u061C\\u202A-\\u202E\\u2066-\\u2069\\u200B\\uFEFF]");
    private static final Pattern EMPTY_BRACKETS = Pattern.compile("[(\\[{（【][^\\p{L}\\p{N}]*[)\\]}）】]");
    private static final Pattern PERCENT = Pattern.compile("\\s*[%٪]");
    private static final Pattern EURO_PREFIX = Pattern.compile("€\\s*(\\p{N}[\\p{N}٬,.٫]*)");
    private static final Pattern EURO_SUFFIX = Pattern.compile("(\\p{N})\\s*€");
    private static final Pattern C_PLUS = Pattern.compile("(?<![\\p{L}\\p{N}])C(?=\\+\\+)");
    private static final Pattern C_SHARP = Pattern.compile("(?<![\\p{L}\\p{N}])C#");
    private static final Pattern TRAILING_PLUS = Pattern.compile("(?<=[\\p{L}\\p{N}])\\+{1,3}(?![\\p{L}\\p{N}(+])");
    private static final Pattern LATIN_WORDS = Pattern.compile("(?<![\\p{L}\\p{N}])(pro|max|ultra|plus|mini|lite)(?![\\p{L}\\p{N}])", Pattern.CASE_INSENSITIVE);
    private static final Pattern MULTIPLY = Pattern.compile("(?<=" + OPERAND_BEFORE + ")\\s*[*×✕✖]\\s*(?=" + OPERAND_AFTER + ")");
    private static final Pattern PLUS = Pattern.compile("(?<=" + OPERAND_BEFORE + ")\\s*\\+\\s*(?=" + OPERAND_AFTER + ")");
    private static final Pattern LEADING_PLUS = Pattern.compile("(?<![\\p{L}\\p{N})+])\\+(?=\\p{N})");
    private static final Pattern MINUS_SPACED = Pattern.compile("(?<=" + OPERAND_BEFORE + ")\\s+[-–—]\\s+(?=" + OPERAND_AFTER + ")");
    private static final Pattern MINUS_SIGN = Pattern.compile("(?<=" + OPERAND_BEFORE + ")\\s*−\\s*(?=" + OPERAND_AFTER + ")");
    private static final Pattern NEGATIVE = Pattern.compile("(?<![\\p{L}\\p{N})])[-−](?=" + DIGIT + ")");
    private static final Pattern DIVIDE_SPACED = Pattern.compile("(?<=" + OPERAND_BEFORE + ")\\s+/\\s+(?=" + OPERAND_AFTER + ")");
    private static final Pattern POWER = Pattern.compile("(?<=" + OPERAND_BEFORE + ")\\^(?=" + OPERAND_AFTER + ")");
    private static final Pattern LESS = Pattern.compile("(?<=" + DIGIT + ")\\s*<\\s*(?=" + DIGIT + ")");
    private static final Pattern GREATER = Pattern.compile("(?<=" + DIGIT + ")\\s*>\\s*(?=" + DIGIT + ")");
    private static final Pattern JUNK = Pattern.compile("[^\\p{L}\\p{M}\\p{N}\\s\\u200C.,،؛;:!?؟…]");
    private static final Pattern REPEAT_STOP = Pattern.compile("([.!?؟])\\1{3,}");
    private static final Pattern REPEAT_SOFT = Pattern.compile("([،,؛;:])(?:\\s*[،,؛;:])+");
    private static final Pattern COMMA_BEFORE_STOP = Pattern.compile("[،,]\\s*([.!?؟:؛;])");
    private static final Pattern SPACE_BEFORE_PUNCT = Pattern.compile("\\s+([،,؛;:!?؟.…])");
    private static final Pattern LEADING_PUNCT = Pattern.compile("^[\\s.,،؛;:!?؟…]+");
    private static final Pattern MANY_SPACES = Pattern.compile("[ \\t]{2,}");
    private static final Pattern HAS_SPEAKABLE = Pattern.compile("[\\p{L}\\p{N}]");

    /** هر + چسبیده به آخر یک کلمه («pro+»، «C++») به «پلاس» تبدیل می‌شود. */
    private static String replaceTrailingPlus(String s) {
        java.util.regex.Matcher m = TRAILING_PLUS.matcher(s);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            StringBuilder r = new StringBuilder();
            for (int i = 0; i < m.group().length(); i++) r.append(" پلاس");
            m.appendReplacement(sb, java.util.regex.Matcher.quoteReplacement(r.toString() + " "));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    /** کلمات لاتین رایج در نام گوشی و محصول (Pro، Max، Ultra ...) فارسی خوانده می‌شوند. */
    private static String replaceLatinWords(String s) {
        java.util.regex.Matcher m = LATIN_WORDS.matcher(s);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            String w;
            switch (m.group(1).toLowerCase(java.util.Locale.ROOT)) {
                case "pro": w = "پرو"; break;
                case "max": w = "مکس"; break;
                case "ultra": w = "اولترا"; break;
                case "plus": w = "پلاس"; break;
                case "mini": w = "مینی"; break;
                default: w = "لایت"; break;
            }
            m.appendReplacement(sb, java.util.regex.Matcher.quoteReplacement(w));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    public static boolean hasSpeakable(String s) {
        return s != null && HAS_SPEAKABLE.matcher(s).find();
    }

    /** متن را برای موتور گفتار پاک‌سازی می‌کند؛ اگر چیزی قابل‌خواندن نباشد "" برمی‌گرداند. */
    public static String speakable(String in) {
        if (in == null || in.isEmpty()) return "";
        String s = BIDI.matcher(in).replaceAll("");

        // علائم بی‌ربط مثل () یا [] خالی یا فقط‌علامت
        s = EMPTY_BRACKETS.matcher(s).replaceAll(" ");

        // ٪ و ارزها (قبل از حذف نمادها)
        s = PERCENT.matcher(s).replaceAll(" درصد ");
        // علامت $ خوانده نمی‌شود (معمولاً کنارش «دلار» هم نوشته می‌شود)؛ در مرحلهٔ حذف علائم پاک می‌شود
        s = EURO_PREFIX.matcher(s).replaceAll("$1 یورو ");
        s = EURO_SUFFIX.matcher(s).replaceAll("$1 یورو ");
        s = s.replace("€", " یورو ").replace("£", " پوند ");

        // @
        s = s.replace("@", " اَت ساین ");

        // C++ ، C# ، «10 pro+» و مانند آن
        s = C_PLUS.matcher(s).replaceAll("سی");
        s = C_SHARP.matcher(s).replaceAll("سی شارپ ");
        s = replaceTrailingPlus(s);
        s = replaceLatinWords(s);

        // عملگرهای ریاضی (فقط وقتی بین دو چیز قابل‌خواندن باشند)
        s = MULTIPLY.matcher(s).replaceAll(" ضربدر ");
        s = PLUS.matcher(s).replaceAll(" بعلاوه ");
        s = LEADING_PLUS.matcher(s).replaceAll(" پلاس ");
        s = MINUS_SPACED.matcher(s).replaceAll(" منهای ");
        s = MINUS_SIGN.matcher(s).replaceAll(" منهای ");
        s = NEGATIVE.matcher(s).replaceAll(" منفی ");
        s = DIVIDE_SPACED.matcher(s).replaceAll(" تقسیم بر ");
        s = s.replace("÷", " تقسیم بر ");
        s = POWER.matcher(s).replaceAll(" به توان ");
        s = LESS.matcher(s).replaceAll(" کوچکتر از ");
        s = GREATER.matcher(s).replaceAll(" بزرگتر از ");
        s = s.replace("≤", " کوچکتر یا مساوی ").replace("≥", " بزرگتر یا مساوی ")
                .replace("≠", " نامساوی ").replace("≈", " تقریباً ")
                .replace("±", " مثبت منفی ").replace("√", " جذر ");
        s = s.replace("=", " مساوی ");

        // پرانتز: محتوا خوانده می‌شود، خود علامت یک مکث کوتاه است
        s = s.replace("(", " ").replace("[", " ").replace("{", " ")
                .replace(")", "،").replace("]", "،").replace("}", "،");

        // هر چیز دیگر که خواندنی نیست (# * ~ ^ | \ _ < > / - ایموجی ...)
        s = JUNK.matcher(s).replaceAll(" ");

        // پاک‌سازی ظاهر
        s = REPEAT_STOP.matcher(s).replaceAll("$1");
        s = REPEAT_SOFT.matcher(s).replaceAll("$1");
        s = COMMA_BEFORE_STOP.matcher(s).replaceAll("$1");
        s = MANY_SPACES.matcher(s).replaceAll(" ");
        s = SPACE_BEFORE_PUNCT.matcher(s).replaceAll("$1");
        s = LEADING_PUNCT.matcher(s).replaceAll("");
        s = s.trim();

        return hasSpeakable(s) ? s : "";
    }
}
