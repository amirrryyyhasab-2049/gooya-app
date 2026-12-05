package app.gooya.tts.nav;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;

import androidx.core.content.res.ResourcesCompat;

import app.gooya.tts.R;

/**
 * یک دکمهٔ گردِ ناوبری. همهٔ ظاهر (پس‌زمینه، آیکون، درخشش، حالت لمس، هالهٔ دخالت و حلقهٔ رسیدن)
 * با Canvas کشیده می‌شود تا هیچ‌کدام شبیه FAB خام اندروید نباشد.
 */
public final class NavButtonView extends View {

    public enum Kind { START, PLAYER, END, STOP, MAIN }

    public static final int TOUCH_NONE = 0;
    public static final int TOUCH_CONSUME = 1;
    public static final int TOUCH_ACTION = 2;

    public final Kind kind;
    private final float density;
    private float uiScale = 1f;
    private float radius;
    private boolean inset;
    private boolean emphasized;
    private int touchMode = TOUCH_NONE;
    private float enabledLevel = 1f;
    private float pressLevel;
    private boolean holding;
    private boolean pressing;
    private boolean reduceMotion;
    private float glowBoost = 1f;
    private float haloP = -1f;
    private float arriveP = -1f;
    private ValueAnimator pressAnim, haloAnim, arriveAnim;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shade = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint halo = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint iconStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint iconFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF rect = new RectF();

    private Shader shadowShader, glowShader, haloShader, innerShader, playerShader;
    private float haloOuter;
    private boolean shadersDirty = true;

    public NavButtonView(Context context, Kind kind) {
        super(context);
        this.kind = kind;
        this.density = context.getResources().getDisplayMetrics().density;
        this.radius = 21f * density;
        stroke.setStyle(Paint.Style.STROKE);
        ring.setStyle(Paint.Style.STROKE);
        iconStroke.setStyle(Paint.Style.STROKE);
        iconStroke.setStrokeCap(Paint.Cap.ROUND);
        iconStroke.setStrokeJoin(Paint.Join.ROUND);
        iconFill.setStyle(Paint.Style.FILL);
        text.setTextAlign(Paint.Align.CENTER);
        Typeface tf = null;
        try {
            tf = ResourcesCompat.getFont(context, R.font.vazirmatn);
        } catch (Exception ignored) {
        }
        text.setTypeface(Typeface.create(tf == null ? Typeface.DEFAULT : tf, Typeface.BOLD));
        glowBoost = NavConfig.glowBoost(context);
        setFocusable(true);
        setClickable(false);
    }

    // ------------------------------------------------------------------ پیکربندی

    public void setLook(float radiusPx, float uiScale, boolean inset, boolean emphasized) {
        if (Math.abs(this.radius - radiusPx) > 0.01f || this.uiScale != uiScale) shadersDirty = true;
        this.radius = radiusPx;
        this.uiScale = uiScale;
        this.inset = inset;
        this.emphasized = emphasized;
        invalidate();
    }

    public void setTouchMode(int mode) {
        if (touchMode == mode) return;
        touchMode = mode;
        if (mode == TOUCH_NONE && pressing) {
            pressing = false;
            if (!holding) animatePress(0f);
        }
    }

    public void setReduceMotion(boolean reduce) {
        reduceMotion = reduce;
    }

    public void setEnabledLevel(float level) {
        if (Math.abs(level - enabledLevel) < 0.001f) return;
        enabledLevel = level;
        invalidate();
    }

    /** نگه‌داشتن حالت فشرده + درخشش تا پایان حرکت */
    public void setHold(boolean hold) {
        if (holding == hold) return;
        holding = hold;
        if (hold) animatePress(1f);
        else if (!pressing) animatePress(0f);
    }

    // ------------------------------------------------------------------ جلوه‌ها

    private void animatePress(float target) {
        if (pressAnim != null) pressAnim.cancel();
        if (reduceMotion) {
            pressLevel = target * 0.6f;
            invalidate();
            return;
        }
        pressAnim = ValueAnimator.ofFloat(pressLevel, target);
        pressAnim.setDuration(NavConfig.PRESS_MS);
        pressAnim.setInterpolator(new DecelerateInterpolator());
        pressAnim.addUpdateListener(a -> {
            pressLevel = (float) a.getAnimatedValue();
            invalidate();
        });
        pressAnim.start();
    }

    /** هالهٔ ظریف قرمز + بنفش + صورتی هنگام دخالت کاربر یا توقف حرکت */
    public void playHalo() {
        if (reduceMotion) return;
        if (haloAnim != null) haloAnim.cancel();
        haloAnim = ValueAnimator.ofFloat(0f, 1f);
        haloAnim.setDuration(NavConfig.HALO_MS);
        haloAnim.setInterpolator(new LinearInterpolator());
        haloAnim.addUpdateListener(a -> {
            haloP = (float) a.getAnimatedValue();
            invalidate();
        });
        haloAnim.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator animation) {
                haloP = -1f;
                invalidate();
            }
        });
        haloAnim.start();
    }

    /** حلقهٔ طلایی بسیار ظریف هنگام رسیدن به مقصد */
    public void playArrival() {
        if (reduceMotion) return;
        if (arriveAnim != null) arriveAnim.cancel();
        arriveAnim = ValueAnimator.ofFloat(0f, 1f);
        arriveAnim.setDuration(NavConfig.ARRIVE_MS);
        arriveAnim.setInterpolator(new DecelerateInterpolator());
        arriveAnim.addUpdateListener(a -> {
            arriveP = (float) a.getAnimatedValue();
            invalidate();
        });
        arriveAnim.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator animation) {
                arriveP = -1f;
                invalidate();
            }
        });
        arriveAnim.start();
    }

    // ------------------------------------------------------------------ لمس

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (touchMode == TOUCH_NONE) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                pressing = true;
                if (touchMode == TOUCH_ACTION) animatePress(1f);
                return true;
            case MotionEvent.ACTION_MOVE: {
                boolean inside = e.getX() >= 0 && e.getX() <= getWidth() && e.getY() >= 0 && e.getY() <= getHeight();
                if (!inside && pressing) {
                    pressing = false;
                    if (!holding) animatePress(0f);
                }
                return true;
            }
            case MotionEvent.ACTION_UP: {
                boolean fire = pressing && touchMode == TOUCH_ACTION;
                pressing = false;
                if (!holding) animatePress(0f);
                if (fire) performClick();
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                pressing = false;
                if (!holding) animatePress(0f);
                return true;
            default:
                return true;
        }
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (pressAnim != null) pressAnim.cancel();
        if (haloAnim != null) haloAnim.cancel();
        if (arriveAnim != null) arriveAnim.cancel();
    }

    // ------------------------------------------------------------------ رسم

    private void rebuildShaders() {
        float r = radius;
        float d = density * uiScale;
        shadowShader = new RadialGradient(0f, d * 2f, r * 1.4f,
                new int[]{0x66000000, 0x66000000, 0x00000000}, new float[]{0f, 0.70f, 1f}, Shader.TileMode.CLAMP);
        glowShader = new RadialGradient(0f, 0f, r * 2f,
                new int[]{0x00000000, 0xCCA855F7, 0x66EC4899, 0x00EC4899}, new float[]{0f, 0.5f, 0.72f, 1f}, Shader.TileMode.CLAMP);
        haloOuter = r + d * NavConfig.HALO_EXPAND_DP;
        float a = (r - d * 3f) / haloOuter;
        float b = (r + d * 6f) / haloOuter;
        float c = (r + d * 14f) / haloOuter;
        haloShader = new RadialGradient(0f, 0f, haloOuter,
                new int[]{0x00EF4444, 0xFFEF4444, 0xFF8B5CF6, 0xFFEC4899, 0x00EC4899},
                new float[]{0f, a, b, c, 1f}, Shader.TileMode.CLAMP);
        innerShader = new RadialGradient(0f, 0f, r,
                new int[]{0x00000000, 0x00000000, 0x73000000}, new float[]{0f, 0.6f, 1f}, Shader.TileMode.CLAMP);
        playerShader = new LinearGradient(-r, -r, r, r, NavConfig.VIOLET, NavConfig.PINK, Shader.TileMode.CLAMP);
        shadersDirty = false;
    }

    private static int lerpColor(int from, int to, float t) {
        float u = NavLogic.clamp01(t);
        int a = (int) (((from >>> 24) & 0xFF) + (((to >>> 24) & 0xFF) - ((from >>> 24) & 0xFF)) * u);
        int r = (int) (((from >> 16) & 0xFF) + (((to >> 16) & 0xFF) - ((from >> 16) & 0xFF)) * u);
        int g = (int) (((from >> 8) & 0xFF) + (((to >> 8) & 0xFF) - ((from >> 8) & 0xFF)) * u);
        int b = (int) ((from & 0xFF) + ((to & 0xFF) - (from & 0xFF)) * u);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    @Override
    protected void onDraw(Canvas c) {
        if (shadersDirty) rebuildShaders();
        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;
        float r = radius;
        float d = density * uiScale;
        boolean player = kind == Kind.PLAYER || kind == Kind.MAIN;
        boolean disabledStop = kind == Kind.STOP && enabledLevel < 0.999f;

        c.save();
        c.translate(cx, cy);

        // سایهٔ نرم
        if (!inset) {
            shade.setShader(shadowShader);
            shade.setAlpha(255);
            c.drawCircle(0f, d * 2f, r * 1.4f, shade);
        }

        // هالهٔ دخالت: قرمز + بنفش + صورتی؛ در ۷۰–۸۰٪ مسیر به ۲۰–۳۰٪ می‌رسد و در پایان صفر
        if (haloP >= 0f) {
            float p = haloP;
            float alpha = p < 0.75f ? 1f - 0.75f * (p / 0.75f) : 0.25f * (1f - (p - 0.75f) / 0.25f);
            float startScale = (r + d * 4f) / haloOuter;
            float s = startScale + (1f - startScale) * p;
            halo.setShader(haloShader);
            halo.setAlpha((int) (255 * NavLogic.clamp01(alpha) * glowBoost));
            c.save();
            c.scale(s, s);
            c.drawCircle(0f, 0f, haloOuter, halo);
            c.restore();
        }

        // درخشش بنفش/صورتی: هنگام لمس/حرکت، و ملایم برای دکمه‌های فعال ویژه
        float glowLevel = pressLevel;
        if (kind == Kind.STOP) glowLevel = Math.max(glowLevel, enabledLevel * 0.45f);
        else if (player) glowLevel = Math.max(glowLevel, 0.30f);
        if (glowLevel > 0.01f) {
            glow.setShader(glowShader);
            glow.setAlpha((int) (255 * NavLogic.clamp01(glowLevel) * glowBoost));
            c.drawCircle(0f, 0f, r * 2f, glow);
        }

        // بدنهٔ دکمه (با فشرده‌شدن تا ۹۵٪)
        float sc = 1f - (1f - NavConfig.PRESS_SCALE) * pressLevel;
        c.save();
        c.scale(sc, sc);

        if (player && !disabledStop) {
            fill.setShader(playerShader);
            fill.setColor(0xFFFFFFFF);
            fill.setAlpha(inset ? 215 : 235);
        } else {
            fill.setShader(null);
            int base = inset ? NavConfig.BG_INSET : NavConfig.BG_DARK;
            fill.setColor(disabledStop ? lerpColor(NavConfig.FILL_DISABLED, base, enabledLevel) : base);
        }
        c.drawCircle(0f, 0f, r, fill);

        stroke.setStrokeWidth(Math.max(1f, d * 1.1f));
        stroke.setColor(disabledStop ? lerpColor(0x44FFFFFF, NavConfig.STROKE, enabledLevel)
                : (player ? 0x66FFFFFF : NavConfig.STROKE));
        c.drawCircle(0f, 0f, r - stroke.getStrokeWidth() / 2f, stroke);

        if (pressLevel > 0.01f) {
            // کمی تیره‌تر + سایهٔ داخلی (حس فرورفتن)
            shade.setShader(null);
            shade.setColor(0xFF000000);
            shade.setAlpha((int) (56 * pressLevel));
            c.drawCircle(0f, 0f, r, shade);
            shade.setShader(innerShader);
            shade.setAlpha((int) (255 * pressLevel));
            c.drawCircle(0f, 0f, r, shade);
        }

        drawIcon(c);
        c.restore();

        // حلقهٔ طلایی رسیدن
        if (arriveP >= 0f) {
            float p = arriveP;
            ring.setColor(NavConfig.GOLD);
            ring.setStrokeWidth(Math.max(1f, d * 2f));
            ring.setAlpha((int) (235 * (1f - p) * glowBoost));
            c.drawCircle(0f, 0f, r * (1f + 0.40f * p) + d * 1.5f, ring);
        }

        c.restore();
    }

    private void drawIcon(Canvas c) {
        float r = radius;
        float s = r * 0.50f;
        int color = kind == Kind.STOP ? lerpColor(NavConfig.ICON_DISABLED, NavConfig.ICON, enabledLevel) : NavConfig.ICON;
        iconStroke.setColor(color);
        iconStroke.setStrokeWidth(r * 0.13f);
        iconFill.setColor(color);
        switch (kind) {
            case START:
                // مثلث بازِ بدون ضلع پایین؛ رأس رو به بالا
                path.reset();
                path.moveTo(-s * 0.95f, s * 0.45f);
                path.lineTo(0f, -s * 0.50f);
                path.lineTo(s * 0.95f, s * 0.45f);
                c.drawPath(path, iconStroke);
                break;
            case END:
                // آینهٔ همان؛ رأس رو به پایین
                path.reset();
                path.moveTo(-s * 0.95f, -s * 0.45f);
                path.lineTo(0f, s * 0.50f);
                path.lineTo(s * 0.95f, -s * 0.45f);
                c.drawPath(path, iconStroke);
                break;
            case PLAYER: {
                // موج صدا
                float[] hs = {0.40f, 0.85f, 1.25f, 0.70f, 0.45f};
                iconStroke.setStrokeWidth(r * 0.15f);
                for (int i = 0; i < hs.length; i++) {
                    float x = (i - 2) * s * 0.52f;
                    float h = hs[i] * s;
                    c.drawLine(x, -h, x, h, iconStroke);
                }
                break;
            }
            case STOP:
                rect.set(-s * 0.62f, -s * 0.62f, s * 0.62f, s * 0.62f);
                c.drawRoundRect(rect, s * 0.18f, s * 0.18f, iconFill);
                break;
            case MAIN: {
                text.setColor(color);
                text.setTextSize(r * 1.15f);
                Paint.FontMetrics fm = text.getFontMetrics();
                c.drawText("گ", 0f, -(fm.ascent + fm.descent) / 2f, text);
                break;
            }
            default:
                break;
        }
    }
}
