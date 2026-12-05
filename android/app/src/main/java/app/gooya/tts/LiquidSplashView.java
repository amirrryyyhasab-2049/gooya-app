package app.gooya.tts;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.AccelerateDecelerateInterpolator;

/**
 * یک «لکهٔ مایع» که از یک نقطه روی صفحه می‌جوشد و گسترش می‌یابد، مثل چیزی که
 * روی صفحه ریخته شده باشد. شکل آن نامنظم (وابل) است و رنگش با تم روز/شب
 * هماهنگ می‌شود.
 */
public class LiquidSplashView extends View {

    private float originX, originY;
    private int color;
    private float progress = 0f;
    private ValueAnimator animator;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private Runnable onEnd;

    public LiquidSplashView(Context context) {
        super(context);
        init();
    }

    public LiquidSplashView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private void init() {
        setClickable(false);
        setFocusable(false);
        color = 0xFF7C3AED;
        paint.setStyle(Paint.Style.FILL);
    }

    public void setOrigin(float x, float y) {
        originX = x;
        originY = y;
    }

    public void setColor(int c) {
        color = c;
    }

    public void setOnEnd(Runnable r) {
        onEnd = r;
    }

    public void start() {
        progress = 0f;
        animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(720);
        animator.setInterpolator(new AccelerateDecelerateInterpolator());
        animator.addUpdateListener(a -> {
            progress = (float) a.getAnimatedValue();
            invalidate();
        });
        animator.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                setVisibility(View.GONE);
                if (onEnd != null) onEnd.run();
            }
        });
        setVisibility(View.VISIBLE);
        animator.start();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (progress <= 0f || getVisibility() != View.VISIBLE) return;

        int w = getWidth();
        int h = getHeight();
        if (w == 0 || h == 0) return;

        float maxR = (float) Math.hypot(w, h) * 1.05f;
        float t = progress;
        float ease = 1f - (1f - t) * (1f - t) * (1f - t);
        float r = maxR * ease;

        float alpha;
        if (t < 0.45f) {
            alpha = 1f;
        } else {
            float f = (t - 0.45f) / 0.55f;
            alpha = 1f - f * f;
        }
        if (alpha < 0f) alpha = 0f;

        int a = (int) (Color.alpha(color) * alpha);
        int rgb = color & 0x00FFFFFF;
        paint.setColor((a << 24) | rgb);

        path.reset();
        int n = 32;
        for (int i = 0; i <= n; i++) {
            float ang = (float) (i * 2.0 * Math.PI / n);
            float wobble = 1f
                    + 0.22f * (float) Math.sin(ang * 3f + t * 9f)
                    + 0.13f * (float) Math.sin(ang * 7f - t * 6f)
                    + 0.08f * (float) Math.sin(ang * 11f + t * 4f);
            float rr = r * wobble;
            float x = originX + (float) Math.cos(ang) * rr;
            float y = originY + (float) Math.sin(ang) * rr;
            if (i == 0) path.moveTo(x, y);
            else path.lineTo(x, y);
        }
        path.close();
        canvas.drawPath(path, paint);
    }
}
