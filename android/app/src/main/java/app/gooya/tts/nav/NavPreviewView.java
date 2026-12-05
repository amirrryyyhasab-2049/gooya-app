package app.gooya.tts.nav;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.ViewGroup;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;

/**
 * پیش‌نمایش متحرک یک چیدمان: یک صفحهٔ کوچک که اسکرول می‌شود و دکمه‌ها با «همان منطق و همان رندر» واقعی
 * ظاهر/محو می‌شوند، بازچینش می‌کنند و Stop هنگام پخش فعال می‌شود. لمس‌پذیر نیست.
 */
public final class NavPreviewView extends FrameLayout {

    private static final float TEXT_BOTTOM = 4.2f;
    private static final float PLAYER_TOP = 4.3f;
    private static final float PLAYER_BOTTOM = 4.9f;
    private static final long LOOP_MS = 10000;

    private final NavControlsView controls;
    private final float density;
    private final Paint screenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint playerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private ValueAnimator loop;
    private float scrollVp;
    private NavLayoutMode mode = NavLayoutMode.DEFAULT;

    public NavPreviewView(Context context) {
        super(context);
        density = context.getResources().getDisplayMetrics().density;
        setWillNotDraw(false);
        controls = new NavControlsView(context);
        controls.setInteractive(false);
        controls.setUiScale(0.42f);
        addView(controls, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        boolean night = (context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        screenPaint.setColor(night ? 0xFF0F1020 : 0xFFF1F5F9);
        linePaint.setColor(night ? 0x44A3A7C6 : 0x40475569);
        playerPaint.setColor(0xFF4C1D95);
        borderPaint.setStyle(Paint.Style.STROKE);
        borderPaint.setStrokeWidth(density * 1.5f);
        borderPaint.setColor(night ? 0x55818CF8 : 0x55475569);
    }

    public void setMode(NavLayoutMode m) {
        mode = m;
        controls.setMode(m);
        controls.snap();
        feed(0f);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (loop == null) {
            loop = ValueAnimator.ofFloat(0f, 1f);
            loop.setDuration(LOOP_MS);
            loop.setInterpolator(new LinearInterpolator());
            loop.setRepeatCount(ValueAnimator.INFINITE);
            loop.addUpdateListener(a -> feed((float) a.getAnimatedValue()));
            loop.start();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (loop != null) {
            loop.cancel();
            loop = null;
        }
    }

    private static float ease(float x) {
        return x * x * (3f - 2f * x);
    }

    /** t از ۰ تا ۱: بالا ← پایین (نزدیک پلیر) ← پخش شروع می‌شود ← بازگشت به بالا */
    private void feed(float t) {
        float s;
        if (t < 0.05f) s = 0f;
        else if (t < 0.30f) s = 3.3f * ease((t - 0.05f) / 0.25f);
        else if (t < 0.50f) s = 3.3f;
        else if (t < 0.80f) s = 3.3f * (1f - ease((t - 0.50f) / 0.30f));
        else s = 0f;
        scrollVp = s;
        boolean playing = t >= 0.36f && t < 0.82f;
        float a0 = NavLogic.startAlpha(s, 1f);
        float a1 = NavLogic.playerAlpha(PLAYER_TOP, PLAYER_BOTTOM, s, 1f);
        float a2 = NavLogic.endAlpha(TEXT_BOTTOM, s, 1f);
        boolean any = a0 > NavConfig.EXIST_ON || a1 > NavConfig.EXIST_ON || a2 > NavConfig.EXIST_ON;
        controls.setTargets(a0, a1, a2, playing, any || playing);
        boolean open = (t >= 0.08f && t < 0.30f) || (t >= 0.55f && t < 0.78f);
        controls.setExpanded(open);
        invalidate();
    }

    @Override
    protected void dispatchDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        float r = density * 10f;
        rect.set(0f, 0f, w, h);
        c.drawRoundRect(rect, r, r, screenPaint);
        c.save();
        c.clipRect(rect);
        float lineH = h * 0.022f;
        float step = h * 0.055f;
        for (float y = 0f; y < TEXT_BOTTOM; y += 0.055f) {
            float py = (y - scrollVp) * h;
            if (py < -lineH || py > h) continue;
            float lw = w * (0.45f + 0.4f * (((int) (y * 100f)) % 5) / 5f);
            rect.set(w - density * 8f - lw, py, w - density * 8f, py + lineH);
            c.drawRoundRect(rect, lineH, lineH, linePaint);
        }
        float py0 = (PLAYER_TOP - scrollVp) * h;
        float py1 = (PLAYER_BOTTOM - scrollVp) * h;
        if (py1 > 0f && py0 < h) {
            rect.set(density * 6f, py0, w - density * 6f, py1);
            c.drawRoundRect(rect, density * 6f, density * 6f, playerPaint);
        }
        c.restore();
        rect.set(0f, 0f, w, h);
        c.drawRoundRect(rect, r, r, borderPaint);
        super.dispatchDraw(c);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        super.onMeasure(widthSpec, heightSpec);
    }

    public NavLayoutMode getMode() {
        return mode;
    }
}
