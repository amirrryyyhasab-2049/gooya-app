package app.gooya.tts.nav;

/** منطق خالص و بدون View: شفافیت دکمه‌ها از روی موقعیت واقعی؛ برای ناوبری واقعی و پیش‌نمایش مشترک است. */
public final class NavLogic {
    private NavLogic() {}

    public static float clamp01(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }

    private static float ramp(float v, float from, float to) {
        return clamp01((v - from) / (to - from));
    }

    /** ابتدا: فاصلهٔ بالای متن تا لبهٔ بالای دید = scrollY */
    public static float startAlpha(float scrollY, float vp) {
        if (vp <= 0f) return 0f;
        return ramp(scrollY / vp, NavConfig.RAMP_FROM, NavConfig.RAMP_TO);
    }

    /** انتها: فاصلهٔ پایان متن تا لبهٔ پایین دید؛ معکوس ابتدا */
    public static float endAlpha(float textBottom, float scrollY, float vp) {
        if (vp <= 0f) return 0f;
        float gap = textBottom - (scrollY + vp);
        if (gap <= 0f) return 0f;
        return ramp(gap / vp, NavConfig.RAMP_FROM, NavConfig.RAMP_TO);
    }

    /** پلیر: فاصلهٔ کادر پلیر از محدودهٔ دید، در هر دو جهت */
    public static float playerAlpha(float playerTop, float playerBottom, float scrollY, float vp) {
        if (vp <= 0f) return 0f;
        float gap = Math.max(0f, Math.max(playerTop - (scrollY + vp), scrollY - playerBottom));
        return ramp(gap / vp, NavConfig.PLAYER_NEAR, NavConfig.PLAYER_FAR);
    }

    /** نزدیک مقصد: کمی کوچک‌تر */
    public static float scaleFor(float alpha) {
        return NavConfig.SCALE_MIN + (1f - NavConfig.SCALE_MIN) * clamp01(alpha);
    }

    /** زمان حرکت متناسب با فاصله؛ کوتاه سریع، بلند کنترل‌شده، با سقف */
    public static long moveDuration(float distPx, float vp) {
        if (vp <= 0f) return NavConfig.MOVE_MIN_MS;
        float vps = Math.abs(distPx) / vp;
        float ms = NavConfig.MOVE_BASE_MS + NavConfig.MOVE_MS_PER_VP * (float) Math.pow(vps, NavConfig.MOVE_POWER);
        return (long) Math.max(NavConfig.MOVE_MIN_MS, Math.min(NavConfig.MOVE_MAX_MS, ms));
    }

    /** آیا متن در یک صفحه جا می‌شود؟ (با Hysteresis) */
    public static boolean isActive(boolean wasActive, float textBottom, float vp) {
        if (vp <= 0f) return false;
        return wasActive ? textBottom > vp * NavConfig.FIT_OFF : textBottom > vp * NavConfig.FIT_ON;
    }
}
