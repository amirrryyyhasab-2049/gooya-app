package app.gooya.tts.tts;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** گوینده‌های برنامه: هر کدام ترکیبی از صدای پایه (مرد/زن) + لحن، سرعت و الگوی مکث مخصوص خود. */
public final class Personas {

    public static final String VOICE_MALE = "fa-IR-FaridNeural";
    public static final String VOICE_FEMALE = "fa-IR-DilaraNeural";

    public static final class Persona {
        public final String id, name, tagline, description, emoji, sample;
        public final boolean female;
        public final String neuralVoice;
        /** ضریب سرعت پایه */
        public final double rate;
        /** جابه‌جایی زیر و بمی موتور نیورال (هرتز) */
        public final int neuralPitchHz;
        /** زیر و بمی پایهٔ موتور دستگاه */
        public final double devicePitch;
        /** ضریب مکث پایه */
        public final double pauseScale;
        public final int color;

        Persona(String id, String name, String tagline, String description, String emoji, boolean female, double rate,
                int neuralPitchHz, double devicePitch, double pauseScale, int color, String sample) {
            this.id = id;
            this.name = name;
            this.tagline = tagline;
            this.description = description;
            this.emoji = emoji;
            this.female = female;
            this.neuralVoice = female ? VOICE_FEMALE : VOICE_MALE;
            this.rate = rate;
            this.neuralPitchHz = neuralPitchHz;
            this.devicePitch = devicePitch;
            this.pauseScale = pauseScale;
            this.color = color;
            this.sample = sample;
        }

        public String label() {
            return emoji + " " + name;
        }
    }

    /** تنظیمات انتخابی کاربر */
    public static final class VoiceSettings {
        public boolean online = true;
        public String personaId = DEFAULT_ID;
        public double rate = 1, pitch = 1, pauseScale = 1;

        public VoiceSettings copy() {
            VoiceSettings s = new VoiceSettings();
            s.online = online;
            s.personaId = personaId;
            s.rate = rate;
            s.pitch = pitch;
            s.pauseScale = pauseScale;
            return s;
        }

        public Persona persona() {
            return get(personaId);
        }
    }

    public static final String DEFAULT_ID = "arman";

    public static final List<Persona> ALL = Arrays.asList(
            new Persona("arman", "آرمان", "مرد مهربان و روان", "صدایی گرم، آرام و شمرده؛ مناسب مقاله، نامه و متن‌های روزمره.", "🧔🏻", false, 0.96, 0, 0.95, 1.0, 0xFF6366F1,
                    "سلام! من آرمان هستم. خوشحالم که متن شما را با آرامش و شمرده می‌خوانم."),
            new Persona("ava", "آوا", "زن مهربان و آرام", "لطیف، صمیمی و دلنشین؛ عالی برای داستان، پیام‌های شخصی و لالایی.", "👩🏻", true, 0.90, -2, 1.10, 1.2, 0xFFEC4899,
                    "سلام، من آوا هستم. با صدایی آرام و مهربان همراه شما خواهم بود."),
            new Persona("ravi", "راوی کلاسیک", "گرم، عمیق و شمرده", "لحن روایتگران قدیمی رادیو و سینما؛ باوقار و تأثیرگذار برای متن‌های ادبی.", "🎙️", false, 0.86, -10, 0.80, 1.35, 0xFFF59E0B,
                    "شبی از شب‌های دور، در شهری که نامش را کسی به یاد نمی‌آورد، داستان ما آغاز شد."),
            new Persona("khabar", "گویندهٔ خبر", "رسا، شفاف و حرفه‌ای", "واضح و پرانرژی با آهنگ خبری؛ مناسب اطلاعیه، خبر و متن‌های رسمی.", "📰", false, 1.05, 2, 1.00, 0.85, 0xFF0EA5E9,
                    "به گزارش خبرگزاری گویا، نسل تازه‌ای از دستیارهای صوتی فارسی امروز رونمایی شد."),
            new Persona("ghesegoo", "قصه‌گو", "گرم و صمیمی برای داستان", "با حس و حال و مکث‌های داستانی؛ عالی برای کودکان و کتاب صوتی.", "📖", true, 0.88, 4, 1.20, 1.3, 0xFF10B981,
                    "یکی بود، یکی نبود. زیر گنبد کبود، خرگوش کوچکی بود که عاشق ستاره‌ها بود."),
            new Persona("mostanad", "راوی مستند", "جدی، عمیق و باوقار", "لحن مستندهای طبیعت و تاریخ؛ آرام و پرابهت.", "🎬", false, 0.92, -6, 0.85, 1.15, 0xFF475569,
                    "در دامنهٔ کوه رحمت، ویرانه‌هایی ایستاده‌اند که روزگاری قلب یک امپراتوری بودند."),
            new Persona("sher", "شعرخوان", "آرام با مکث‌های موزون", "برای غزل و شعر؛ آهسته، با وزن و سکوت‌های معنادار بین مصراع‌ها.", "🪶", true, 0.80, -1, 1.05, 1.6, 0xFFA21CAF,
                    "یوسف گم‌گشته بازآید به کنعان، غم مخور. کلبهٔ احزان شود روزی گلستان، غم مخور."),
            new Persona("podcast", "پادکست", "صمیمی و پرانرژی", "لحن گفت‌وگویی و زنده؛ مناسب پادکست و محتوای آموزشی.", "🎧", false, 1.00, 3, 1.05, 0.95, 0xFF65A30D,
                    "سلام به همهٔ شنونده‌های عزیز! امروز می‌خواهیم دربارهٔ یک موضوع جذاب صحبت کنیم.")
    );

    private Personas() {}

    public static Persona get(String id) {
        for (Persona p : ALL) if (p.id.equals(id)) return p;
        return ALL.get(0);
    }

    public static double clamp(double v, double min, double max) {
        return Math.min(max, Math.max(min, v));
    }

    /** پارامترهای موتور نیورال: مثلاً rate="-5%" pitch="+2Hz" */
    public static String neuralRate(Persona p, double rate) {
        int pct = (int) Math.round((clamp(p.rate * rate, 0.5, 1.8) - 1) * 100);
        return String.format(Locale.US, "%s%d%%", pct >= 0 ? "+" : "", pct);
    }

    public static String neuralPitch(Persona p, double pitch) {
        int hz = (int) Math.round(p.neuralPitchHz + (pitch - 1) * 40);
        return String.format(Locale.US, "%s%dHz", hz >= 0 ? "+" : "", hz);
    }

    /** پارامترهای موتور گفتار دستگاه */
    public static float deviceRate(Persona p, double rate) {
        return (float) clamp(p.rate * rate, 0.5, 2.0);
    }

    public static float devicePitch(Persona p, double pitch) {
        return (float) clamp(p.devicePitch * pitch, 0.1, 2.0);
    }
}
