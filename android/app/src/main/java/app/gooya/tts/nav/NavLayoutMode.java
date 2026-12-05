package app.gooya.tts.nav;

/** شش چیدمان ناوبری هوشمند؛ فقط ظاهر و جایگاه دکمه‌ها را تعیین می‌کنند، منطق همه مشترک است. */
public enum NavLayoutMode {
    RAIL_RIGHT(1, "نوار عمودی یکپارچه",
            "چهار دکمه در یک قاب عمودی باریک، سمت راست صفحه."),
    CAPSULE_RIGHT(2, "کپسول جمع‌وجور",
            "فشرده‌تر و کوچک‌تر؛ دکمهٔ پخش‌کننده در مرکز گروه، سمت راست صفحه."),
    SCATTERED_RIGHT(3, "دکمه‌های مستقل",
            "هر دکمه قاب جداگانه دارد و در امتداد سمت راست صفحه قرار می‌گیرند."),
    CURVED_LEFT(4, "گروه منحنی گوشه‌ای",
            "دکمه‌ها روی یک قوس دور دکمهٔ پخش‌کننده؛ پایین سمت چپ."),
    GLASS_BAR(5, "نوار شیشه‌ای پایین صفحه",
            "نوار افقی با گوشه‌های کاملاً گرد و ظاهر شیشه‌ای. حالت پیش‌فرض."),
    EXPANDABLE_LEFT(6, "دکمهٔ بازشونده",
            "فقط یک دکمه دیده می‌شود؛ با لمس آن بقیه باز می‌شوند. پایین سمت چپ.");

    public static final NavLayoutMode DEFAULT = GLASS_BAR;

    public final int id;
    public final String title;
    public final String description;

    NavLayoutMode(int id, String title, String description) {
        this.id = id;
        this.title = title;
        this.description = description;
    }

    public static NavLayoutMode fromId(int id) {
        for (NavLayoutMode m : values()) if (m.id == id) return m;
        return DEFAULT;
    }
}
