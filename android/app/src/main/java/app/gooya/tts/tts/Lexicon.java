package app.gooya.tts.tts;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * واژه‌نامهٔ پایهٔ اعراب‌گذاری + جدول ستاک فعل‌ها.
 * داده‌های واژه‌نامه از res/raw/lexicon.txt خوانده می‌شوند (هر مدخل: واژه=واژهٔ اعراب‌گذاری‌شده).
 */
public final class Lexicon {

    public static final class Verb {
        public final String past, pastV, pres, presV, imp, impV, b;

        Verb(String past, String pastV, String pres, String presV, String imp, String impV, String b) {
            this.past = past;
            this.pastV = pastV;
            this.pres = pres;
            this.presV = presV;
            this.imp = imp;
            this.impV = impV;
            this.b = b;
        }
    }

    private Lexicon() {}

    private static Verb v(String past, String pastV, String pres, String presV, String imp, String impV, String b) {
        return new Verb(past, pastV, pres, presV, imp, impV, b);
    }

    private static List<Verb> verbs;

    /** ستاک‌های گذشته و حال پرکاربردترین فعل‌های فارسی به همراه اعراب */
    public static synchronized List<Verb> verbs() {
        if (verbs == null) {
            List<Verb> list = new ArrayList<>();
            Collections.addAll(list,
            v("رفت", "رَفت", "رو", "رَو", "رو", "رو", "بُ"),
            v("گفت", "گُفت", "گوی", "گوی", "گو", "گو", "بِ"),
            v("کرد", "کَرد", "کن", "کُن", null, null, "بُ"),
            v("شد", "شُد", "شو", "شَو", "شو", "شو", "بِ"),
            v("بود", "بود", "باش", "باش", null, null, "بِ"),
            v("داشت", "داشت", "دار", "دار", null, null, "بِ"),
            v("آمد", "آمَد", "آی", "آی", null, null, "بِ"),
            v("دید", "دید", "بین", "بین", null, null, "بِ"),
            v("خواند", "خواند", "خوان", "خوان", null, null, "بِ"),
            v("نوشت", "نِوِشت", "نویس", "نِویس", null, null, "بِ"),
            v("شنید", "شِنید", "شنو", "شِنَو", "شنو", "شنو", "بِ"),
            v("دانست", "دانِست", "دان", "دان", null, null, "بِ"),
            v("خواست", "خواست", "خواه", "خواه", null, null, "بِ"),
            v("توانست", "تَوانِست", "توان", "تَوان", null, null, "بِ"),
            v("زد", "زَد", "زن", "زَن", null, null, "بِ"),
            v("خورد", "خورد", "خور", "خور", null, null, "بُ"),
            v("گرفت", "گِرِفت", "گیر", "گیر", null, null, "بِ"),
            v("داد", "داد", "ده", "دَه", "ده", "دِه", "بِ"),
            v("ساخت", "ساخت", "ساز", "ساز", null, null, "بِ"),
            v("یافت", "یافت", "یاب", "یاب", null, null, "بِ"),
            v("رسید", "رِسید", "رس", "رِس", null, null, "بِ"),
            v("ماند", "ماند", "مان", "مان", null, null, "بِ"),
            v("نشست", "نِشَست", "نشین", "نِشین", null, null, "بِ"),
            v("ایستاد", "ایستاد", "ایست", "ایست", null, null, "بِ"),
            v("افتاد", "اُفتاد", "افت", "اُفت", null, null, "بِ"),
            v("برد", "بُرد", "بر", "بَر", null, null, "بِ"),
            v("آورد", "آوَرد", "آور", "آوَر", null, null, "بِ"),
            v("گذاشت", "گُذاشت", "گذار", "گُذار", null, null, "بُ"),
            v("گذشت", "گُذَشت", "گذر", "گُذَر", null, null, "بُ"),
            v("پرسید", "پُرسید", "پرس", "پُرس", null, null, "بِ"),
            v("فهمید", "فَهمید", "فهم", "فَهم", null, null, "بِ"),
            v("خندید", "خَندید", "خند", "خَند", null, null, "بِ"),
            v("خوابید", "خوابید", "خواب", "خواب", null, null, "بِ"),
            v("دوید", "دَوید", "دو", "دَو", "دو", "دو", "بِ"),
            v("پرید", "پَرید", "پر", "پَر", null, null, "بِ"),
            v("فرستاد", "فِرِستاد", "فرست", "فِرِست", null, null, "بِ"),
            v("پذیرفت", "پَذیرُفت", "پذیر", "پَذیر", null, null, "بِ"),
            v("شناخت", "شِناخت", "شناس", "شِناس", null, null, "بِ"),
            v("بست", "بَست", "بند", "بَند", null, null, "بِ"),
            v("خرید", "خَرید", "خر", "خَر", null, null, "بِ"),
            v("فروخت", "فُروخت", "فروش", "فُروش", null, null, "بِ"),
            v("پوشید", "پوشید", "پوش", "پوش", null, null, "بِ"),
            v("کشید", "کِشید", "کش", "کِش", null, null, "بِ"),
            v("سوخت", "سوخت", "سوز", "سوز", null, null, "بِ"),
            v("ریخت", "ریخت", "ریز", "ریز", null, null, "بِ"),
            v("ترسید", "تَرسید", "ترس", "تَرس", null, null, "بِ"),
            v("چرخید", "چَرخید", "چرخ", "چَرخ", null, null, "بِ"),
            v("گشت", "گَشت", "گرد", "گَرد", null, null, "بِ"),
            v("کوشید", "کوشید", "کوش", "کوش", null, null, "بِ"),
            v("لرزید", "لَرزید", "لرز", "لَرز", null, null, "بِ"),
            v("شکست", "شِکَست", "شکن", "شِکَن", null, null, "بِ"),
            v("انداخت", "اَنداخت", "انداز", "اَنداز", null, null, "بِ"),
            v("گشود", "گُشود", "گشای", "گُشای", null, null, "بُ"),
            v("پیوست", "پِیوَست", "پیوند", "پِیوَند", null, null, "بِ"),
            v("نگریست", "نِگَریست", "نگر", "نِگَر", null, null, "بِ"),
            v("اندیشید", "اَندیشید", "اندیش", "اَندیش", null, null, "بِ"),
            v("پرداخت", "پَرداخت", "پرداز", "پَرداز", null, null, "بِ"),
            v("شمرد", "شُمُرد", "شمار", "شُمار", null, null, "بِ"),
            v("آموخت", "آموخت", "آموز", "آموز", null, null, "بِ"),
            v("جنگید", "جَنگید", "جنگ", "جَنگ", null, null, "بِ"),
            v("رقصید", "رَقصید", "رقص", "رَقص", null, null, "بِ"),
            v("بخشید", "بَخشید", "بخش", "بَخش", null, null, "بِ"),
            v("رساند", "رِساند", "رسان", "رِسان", null, null, "بِ"),
            v("گریست", "گِریست", "گری", "گِری", null, null, "بِ"),
            v("جست", "جُست", "جوی", "جوی", "جو", "جو", "بِ"),
            v("شست", "شُست", "شوی", "شوی", null, null, "بِ"),
            v("لمس کرد", "لَمس کَرد", "لمس کن", "لَمس کُن", null, null, "بُ"),
            new Verb("", "", "", "", null, null, "بِ"));
            list.remove(list.size() - 1);
            verbs = Collections.unmodifiableList(list);
        }
        return verbs;
    }

    public static String normalizeKey(String word) {
        return word.replace('ي', 'ی').replace('ك', 'ک').replace("ـ", "");
    }

    /** خواندن واژه‌نامه از یک جریان متنی UTF-8 (مدخل‌ها با فاصله یا خط جدید جدا شده‌اند). */
    public static Map<String, String> parse(InputStream in) throws IOException {
        Map<String, String> map = new HashMap<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                for (String entry : line.trim().split("\\s+")) {
                    int idx = entry.indexOf('=');
                    if (idx <= 0) continue;
                    String bare = normalizeKey(entry.substring(0, idx));
                    String voc = entry.substring(idx + 1);
                    if (!map.containsKey(bare)) map.put(bare, voc);
                    String noZwnj = bare.replace("\u200C", "");
                    if (!noZwnj.equals(bare) && !map.containsKey(noZwnj)) map.put(noZwnj, voc);
                }
            }
        }
        return map;
    }
}
