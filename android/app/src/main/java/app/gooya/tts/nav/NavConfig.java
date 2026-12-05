package app.gooya.tts.nav;

import android.content.Context;
import android.content.res.Configuration;
import android.provider.Settings;

/** همهٔ عددهای ناوبری هوشمند (آستانه‌ها، زمان‌ها، اندازه‌ها، رنگ‌ها) فقط همین‌جا هستند. */
public final class NavConfig {
    private NavConfig() {}

    // ---- آستانه‌های نمایش؛ همه ضریبی از ارتفاع قابل‌مشاهدهٔ صفحه (نه پیکسل ثابت) ----
    /** دکمهٔ ابتدا/انتها: از ۷۰٪ یک صفحه شروع به ظاهر شدن می‌کنند */
    public static final float RAMP_FROM = 0.70f;
    /** ... و در یک صفحهٔ کامل به شفافیت کامل می‌رسند */
    public static final float RAMP_TO = 1.00f;
    /** دکمهٔ پلیر: از ۱٫۵ صفحه فاصله شروع به ظاهر شدن می‌کند ... */
    public static final float PLAYER_NEAR = 1.5f;
    /** ... و در ۲ صفحه فاصله کامل دیده می‌شود */
    public static final float PLAYER_FAR = 2.0f;
    /** Hysteresis «متن در یک صفحه جا می‌شود»: فعال‌شدن بالاتر از این، غیرفعال‌شدن پایین‌تر از آن */
    public static final float FIT_ON = 1.04f;
    public static final float FIT_OFF = 0.96f;
    /** کوچک‌ترین مقیاس دکمه وقتی نزدیک مقصد است */
    public static final float SCALE_MIN = 0.78f;

    // ---- Hysteresis وجود و قابل‌لمس بودن ----
    public static final float EXIST_ON = 0.03f;
    public static final float EXIST_OFF = 0.015f;
    public static final float CLICK_ON = 0.985f;
    public static final float CLICK_OFF = 0.90f;
    /** تا این شفافیت لمس را می‌بلعد (به متن زیرش نمی‌رسد) ولی فرمانی اجرا نمی‌کند */
    public static final float CONSUME_TOUCH = 0.25f;

    // ---- حرکت اسکرول ----
    public static final long MOVE_MIN_MS = 240;
    public static final long MOVE_BASE_MS = 240;
    public static final float MOVE_MS_PER_VP = 330f;
    public static final float MOVE_POWER = 0.75f;
    /** سقف زمان انیمیشن (تصمیم نهایی کاربر) */
    public static final long MOVE_MAX_MS = 5000;
    /** ترمز نرم هنگام لمس دکمهٔ دوم یا دخالت انگشت (۳۰۰ تا ۵۰۰ms) */
    public static final long BRAKE_MS = 400;
    /** جای‌گیری پلیر در صفحه: سهمی از فضای خالی بالای آن */
    public static final float PLAYER_TOP_SHARE = 0.28f;

    // ---- Paste ----
    /** حداقل نویسه‌ای که یک‌جا وارد شود تا «Paste» حساب شود */
    public static final int PASTE_MIN_CHARS = 80;
    public static final long SETTLE_STEP_MS = 140;
    public static final int SETTLE_STABLE_STEPS = 2;
    public static final int SETTLE_MAX_STEPS = 14;

    // ---- انیمیشن دکمه‌ها ----
    public static final float ALPHA_TAU_MS = 80f;
    public static final float POS_TAU_MS = 65f;
    public static final float STOP_TAU_MS = 160f;
    public static final float EXPAND_TAU_MS = 110f;
    public static final float GROUP_TAU_MS = 90f;
    public static final long PRESS_MS = 110;
    public static final long HALO_MS = 650;
    public static final long ARRIVE_MS = 400;
    public static final float PRESS_SCALE = 0.95f;

    // ---- اندازه‌ها (dp) ----
    public static final float HIT_DP = 48f;
    public static final float MARGIN_DP = 14f;
    public static final float HALO_EXPAND_DP = 20f;
    /** محل عمودی پیش‌فرض گروه‌های کناری (زیر شست) نسبت به ارتفاع */
    public static final float SIDE_ANCHOR_Y = 0.62f;

    // ---- رنگ‌ها: بنفش و صورتی، پس‌زمینهٔ تیرهٔ نیمه‌شفاف ----
    public static final int BG_DARK = 0xE6141233;
    public static final int BG_INSET = 0x8C241F55;
    public static final int STROKE = 0x887C3AED;
    public static final int ICON = 0xFFEDE9FE;
    public static final int ICON_DISABLED = 0x8C9CA3AF;
    public static final int FILL_DISABLED = 0xCC25243A;
    public static final int VIOLET = 0xFF7C3AED;
    public static final int PINK = 0xFFEC4899;
    public static final int GOLD = 0xFFFBBF24;
    public static final int RED = 0xFFEF4444;
    public static final int PURPLE = 0xFF8B5CF6;

    /** تم تاریک کمی درخشش بیشتر، تم روشن ملایم‌تر */
    public static float glowBoost(Context c) {
        int night = c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return night == Configuration.UI_MODE_NIGHT_YES ? 1.0f : 0.72f;
    }

    /** «حذف انیمیشن‌ها» در تنظیمات دسترس‌پذیری اندروید */
    public static boolean reduceMotion(Context c) {
        try {
            return Settings.Global.getFloat(c.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f;
        } catch (Exception e) {
            return false;
        }
    }
}
