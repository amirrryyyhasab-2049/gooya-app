package app.gooya.tts.nav;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.AnimationUtils;
import android.widget.FrameLayout;

import app.gooya.tts.R;
import app.gooya.tts.nav.NavButtonView.Kind;

/**
 * لایهٔ نمایش دکمه‌های شناور. شش چیدمان فقط «محل و پوسته» را عوض می‌کنند؛
 * شفافیت و وجود دکمه‌ها از بیرون (SmartNavController یا پیش‌نمایش) و از همان منطق مشترک می‌آید.
 */
public final class NavControlsView extends FrameLayout {

    /** برمی‌گرداند true اگر فرمان اجرا شد (و false اگر مثلاً به‌خاطر حرکت در جریان نادیده گرفته شد) */
    public interface Listener {
        boolean onButton(Kind kind);
    }

    private static final int I_START = 0, I_PLAYER = 1, I_END = 2, I_STOP = 3, I_MAIN = 4;

    private final NavButtonView[] btn = new NavButtonView[5];
    private final float density;
    private float uiScale = 1f;
    private NavLayoutMode mode = NavLayoutMode.DEFAULT;
    private Listener listener;
    private boolean interactive = true;

    private final float[] alphaT = new float[3];
    private final float[] alphaC = new float[3];
    private final boolean[] exists = new boolean[3];
    private final boolean[] clickable = new boolean[3];
    private boolean stopEnabled;
    private float stopLevel;
    private float groupT, groupC;
    private boolean expanded;
    private float expandLevel;

    private final float[] curX = new float[5], curY = new float[5];
    private final float[] tgtX = new float[5], tgtY = new float[5];
    private final boolean[] placed = new boolean[5];
    private final RectF bgCur = new RectF(), bgTgt = new RectF();
    private boolean bgPlaced;
    private boolean hasBg;
    private boolean hasHalo;
    private float pivotX, pivotY, haloRadius;
    private Shader haloShader;
    private boolean layoutDirty = true;
    private boolean bgTouching;

    private boolean reduceMotion;
    private long lastReduceCheck;
    private long lastTick;
    private boolean ticking;
    private final Runnable tick = this::onTick;

    private final Paint bgFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bgStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint haloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF tmp = new RectF();

    public NavControlsView(Context context) {
        this(context, null);
    }

    /** این سازنده برای ساخته‌شدن از XML (fragment_studio) الزامی است؛ نبودنش باعث کرش موقع باز شدن می‌شد */
    public NavControlsView(Context context, AttributeSet attrs) {
        super(context, attrs);
        density = context.getResources().getDisplayMetrics().density;
        setWillNotDraw(false);
        setClipChildren(false);
        setClipToPadding(false);
        bgStroke.setStyle(Paint.Style.STROKE);
        Kind[] kinds = {Kind.START, Kind.PLAYER, Kind.END, Kind.STOP, Kind.MAIN};
        int[] cds = {R.string.nav_cd_start, R.string.nav_cd_player, R.string.nav_cd_end, R.string.nav_cd_stop, R.string.nav_cd_main};
        for (int i = 0; i < 5; i++) {
            final Kind k = kinds[i];
            NavButtonView b = new NavButtonView(context, k);
            b.setContentDescription(context.getString(cds[i]));
            b.setVisibility(View.GONE);
            b.setOnClickListener(v -> handleClick(k));
            btn[i] = b;
            addView(b, buttonParams());
        }
        reduceMotion = NavConfig.reduceMotion(context);
        for (NavButtonView b : btn) b.setReduceMotion(reduceMotion);
    }

    private LayoutParams buttonParams() {
        int hit = Math.round(density * uiScale * NavConfig.HIT_DP);
        LayoutParams lp = new LayoutParams(hit, hit);
        lp.gravity = Gravity.TOP | Gravity.LEFT; // مطلق (مستقل از RTL)؛ جای دکمه با translation تعیین می‌شود
        return lp;
    }

    // ------------------------------------------------------------------ API

    public void setListener(Listener l) {
        listener = l;
    }

    public void setInteractive(boolean on) {
        interactive = on;
        scheduleTick();
    }

    public void setUiScale(float s) {
        if (uiScale == s) return;
        uiScale = s;
        for (NavButtonView b : btn) b.setLayoutParams(buttonParams());
        layoutDirty = true;
        scheduleTick();
    }

    public NavLayoutMode getMode() {
        return mode;
    }

    public void setMode(NavLayoutMode m) {
        if (m == null || mode == m) return;
        mode = m;
        expanded = false;
        expandLevel = 0f;
        for (int i = 0; i < 5; i++) placed[i] = false;
        bgPlaced = false;
        layoutDirty = true;
        scheduleTick();
    }

    /** مقدارهای هدف شفافیت (۰ تا ۱) از منطق مشترک؛ groupVisible = آیا کل گروه باید دیده شود */
    public void setTargets(float start, float player, float end, boolean stopEnabled, boolean groupVisible) {
        alphaT[0] = start;
        alphaT[1] = player;
        alphaT[2] = end;
        this.stopEnabled = stopEnabled;
        groupT = groupVisible ? 1f : 0f;
        if (!groupVisible && expanded) expanded = false;
        scheduleTick();
    }

    public void setExpanded(boolean on) {
        if (mode != NavLayoutMode.EXPANDABLE_LEFT) on = false;
        if (expanded == on) return;
        expanded = on;
        scheduleTick();
    }

    public boolean isExpanded() {
        return expanded;
    }

    public void collapse() {
        setExpanded(false);
    }

    public void hold(Kind kind, boolean on) {
        NavButtonView b = view(kind);
        if (b != null) b.setHold(on);
    }

    public void halo(Kind kind) {
        NavButtonView b = view(kind);
        if (b != null && b.getVisibility() == View.VISIBLE) b.playHalo();
    }

    public void arrive(Kind kind) {
        NavButtonView b = view(kind);
        if (b != null && b.getVisibility() == View.VISIBLE) b.playArrival();
    }

    /** فوراً به مقصد برود (بدون انیمیشن)؛ برای شروع پیش‌نمایش */
    public void snap() {
        for (int i = 0; i < 5; i++) placed[i] = false;
        bgPlaced = false;
        groupC = groupT;
        for (int i = 0; i < 3; i++) alphaC[i] = alphaT[i];
        stopLevel = stopEnabled ? 1f : 0f;
        layoutDirty = true;
        scheduleTick();
    }

    public void release() {
        removeCallbacks(tick);
        ticking = false;
    }

    private NavButtonView view(Kind k) {
        switch (k) {
            case START: return btn[I_START];
            case PLAYER: return btn[I_PLAYER];
            case END: return btn[I_END];
            case STOP: return btn[I_STOP];
            default: return btn[I_MAIN];
        }
    }

    private void handleClick(Kind kind) {
        if (!interactive || listener == null) return;
        if (kind == Kind.MAIN) {
            if (mode != NavLayoutMode.EXPANDABLE_LEFT) return;
            if (listener.onButton(kind)) setExpanded(!expanded);
            return;
        }
        boolean ran = listener.onButton(kind);
        if (ran && mode == NavLayoutMode.EXPANDABLE_LEFT) collapse();
    }

    // ------------------------------------------------------------------ اندازه و چیدمان

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        for (int i = 0; i < 5; i++) placed[i] = false;
        bgPlaced = false;
        layoutDirty = true;
        scheduleTick();
    }

    private float radiusDp(int i) {
        boolean player = i == I_PLAYER;
        switch (mode) {
            case CAPSULE_RIGHT: return player ? 23f : 17f;
            case CURVED_LEFT: return player ? 27f : 20f;
            case EXPANDABLE_LEFT: return i == I_MAIN ? 28f : (player ? 23f : 21f);
            case SCATTERED_RIGHT: return player ? 24f : 21f;
            case GLASS_BAR: return player ? 24f : 21f;
            default: return player ? 23f : 21f;
        }
    }

    private boolean insetStyle() {
        return mode == NavLayoutMode.RAIL_RIGHT || mode == NavLayoutMode.CAPSULE_RIGHT || mode == NavLayoutMode.GLASS_BAR;
    }

    private void recomputeTargets() {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        layoutDirty = false;
        float d = density * uiScale;
        int[] list = new int[4];
        int n = 0;
        for (int i = 0; i < 3; i++) if (exists[i]) list[n++] = i;
        list[n++] = I_STOP;

        for (int i = 0; i < 5; i++) {
            btn[i].setLook(d * radiusDp(i), uiScale, insetStyle(), i == I_PLAYER || i == I_MAIN);
        }
        hasBg = false;
        hasHalo = false;

        switch (mode) {
            case RAIL_RIGHT: layoutColumn(list, n, w, h, d, false, false); break;
            case CAPSULE_RIGHT: layoutColumn(list, n, w, h, d, true, false); break;
            case SCATTERED_RIGHT: layoutColumn(list, n, w, h, d, false, true); break;
            case CURVED_LEFT: layoutCurve(list, n, w, h, d); break;
            case GLASS_BAR: layoutBar(list, n, w, h, d); break;
            case EXPANDABLE_LEFT: layoutExpandable(list, n, w, h, d); break;
            default: break;
        }
    }

    /** حالت‌های ۱، ۲ و ۳: ستون عمودی سمت راست، ناحیهٔ پایین-میانه (زیر شست) */
    private void layoutColumn(int[] list, int n, float w, float h, float d, boolean compact, boolean scattered) {
        float m = d * NavConfig.MARGIN_DP;
        float[] ext = new float[n];
        float[] prefix = new float[n];
        float total = 0f;
        for (int k = 0; k < n; k++) {
            ext[k] = Math.max(d * NavConfig.HIT_DP, 2f * d * radiusDp(list[k]) + d * (scattered ? 14f : 8f));
            prefix[k] = total;
            total += ext[k];
        }
        float half = compact ? d * 25f : d * 29f;
        float cx = scattered ? w - m - d * 26f : w - m - half;
        float anchorY = h * NavConfig.SIDE_ANCHOR_Y;
        float top = anchorY - total / 2f;
        if (compact) {
            for (int k = 0; k < n; k++) {
                if (list[k] == I_PLAYER) {
                    top = anchorY - (prefix[k] + ext[k] / 2f); // پلیر در مرکز بصری می‌ماند
                    break;
                }
            }
        }
        float minTop = m + d * 8f;
        float maxBottom = h - m - d * 8f;
        if (top + total > maxBottom) top = maxBottom - total;
        if (top < minTop) top = minTop;
        for (int k = 0; k < n; k++) {
            int i = list[k];
            tgtX[i] = scattered && (k % 2 == 1) ? cx - d * 10f : cx;
            tgtY[i] = top + prefix[k] + ext[k] / 2f;
        }
        if (!scattered) {
            float pad = d * 4f;
            bgTgt.set(cx - half, top - pad, cx + half, top + total + pad);
            hasBg = true;
        }
    }

    /** حالت ۴: دکمه‌ها روی قوس دور دکمهٔ پلیر، گوشهٔ پایین چپ */
    private void layoutCurve(int[] list, int n, float w, float h, float d) {
        float m = d * NavConfig.MARGIN_DP;
        float px = m + d * 32f;
        float py = h - m - d * 34f;
        float arc = d * 82f;
        tgtX[I_PLAYER] = px;
        tgtY[I_PLAYER] = py;
        int others = 0;
        for (int k = 0; k < n; k++) if (list[k] != I_PLAYER) others++;
        int j = 0;
        for (int k = 0; k < n; k++) {
            int i = list[k];
            if (i == I_PLAYER) continue;
            double deg = others == 1 ? 45.0 : 90.0 - j * (90.0 / (others - 1));
            double rad = Math.toRadians(deg);
            tgtX[i] = px + (float) (arc * Math.cos(rad));
            tgtY[i] = py - (float) (arc * Math.sin(rad));
            j++;
        }
        if (pivotX != px || pivotY != py || haloRadius != arc + d * 40f || haloShader == null) {
            pivotX = px;
            pivotY = py;
            haloRadius = arc + d * 40f;
            haloShader = new RadialGradient(px, py, haloRadius,
                    new int[]{0x557C3AED, 0x33A855F7, 0x1AEC4899, 0x00EC4899}, new float[]{0f, 0.45f, 0.75f, 1f}, Shader.TileMode.CLAMP);
        }
        hasHalo = true;
    }

    /** حالت ۵: نوار افقی شیشه‌ای؛ از راست به چپ: ابتدا ← پلیر ← انتها ← توقف */
    private void layoutBar(int[] list, int n, float w, float h, float d) {
        float m = d * NavConfig.MARGIN_DP;
        float barW = Math.min(w * 0.8f, d * 520f);
        float barH = d * 62f;
        float left = (w - barW) / 2f;
        float bottom = h - m;
        float top = bottom - barH;
        bgTgt.set(left, top, left + barW, bottom);
        hasBg = true;
        float cy = (top + bottom) / 2f;
        for (int k = 0; k < n; k++) {
            int i = list[k];
            tgtX[i] = left + barW - barW * (2f * k + 1f) / (2f * n);
            tgtY[i] = cy;
        }
    }

    /** حالت ۶: دکمهٔ اصلی پایین چپ؛ بقیه به سمت بالا باز می‌شوند (نزدیک‌ترین به دکمهٔ اصلی: توقف) */
    private void layoutExpandable(int[] list, int n, float w, float h, float d) {
        float m = d * NavConfig.MARGIN_DP;
        float mx = m + d * 30f;
        float my = h - m - d * 30f;
        tgtX[I_MAIN] = mx;
        tgtY[I_MAIN] = my;
        int j = 0;
        for (int k = n - 1; k >= 0; k--) {
            int i = list[k];
            tgtX[i] = mx;
            tgtY[i] = my - d * 60f - j * d * 54f;
            j++;
        }
    }

    // ------------------------------------------------------------------ فریم

    private void scheduleTick() {
        if (ticking) return;
        ticking = true;
        postOnAnimation(tick);
    }

    private static float k(float tau, float dt) {
        return 1f - (float) Math.exp(-dt / tau);
    }

    private float approach(float cur, float target, float k) {
        if (reduceMotion) return target;
        return cur + (target - cur) * k;
    }

    private void onTick() {
        ticking = false;
        long now = AnimationUtils.currentAnimationTimeMillis();
        float dt = lastTick == 0 ? 16f : Math.min(64f, Math.max(1f, now - lastTick));
        lastTick = now;
        if (now - lastReduceCheck > 2000) {
            lastReduceCheck = now;
            reduceMotion = NavConfig.reduceMotion(getContext());
            for (NavButtonView b : btn) b.setReduceMotion(reduceMotion);
        }
        boolean busy = false;
        float ka = k(NavConfig.ALPHA_TAU_MS, dt);
        float kp = k(NavConfig.POS_TAU_MS, dt);
        float ks = k(NavConfig.STOP_TAU_MS, dt);
        float ke = k(NavConfig.EXPAND_TAU_MS, dt);
        float kg = k(NavConfig.GROUP_TAU_MS, dt);

        groupC = approach(groupC, groupT, kg);
        if (Math.abs(groupC - groupT) > 0.002f) busy = true; else groupC = groupT;

        boolean existsChanged = false;
        for (int i = 0; i < 3; i++) {
            alphaC[i] = approach(alphaC[i], alphaT[i], ka);
            if (Math.abs(alphaC[i] - alphaT[i]) > 0.002f) busy = true; else alphaC[i] = alphaT[i];
            boolean e = exists[i] ? alphaT[i] > NavConfig.EXIST_OFF : alphaT[i] > NavConfig.EXIST_ON;
            if (e != exists[i]) {
                exists[i] = e;
                existsChanged = true;
                if (e) placed[i] = false; // دکمهٔ تازه از جای خودش ظاهر شود، نه از جای قدیمی
            }
            clickable[i] = clickable[i] ? alphaC[i] >= NavConfig.CLICK_OFF : alphaC[i] >= NavConfig.CLICK_ON;
        }
        float stopTarget = stopEnabled ? 1f : 0f;
        stopLevel = approach(stopLevel, stopTarget, ks);
        if (Math.abs(stopLevel - stopTarget) > 0.002f) busy = true; else stopLevel = stopTarget;

        float expTarget = mode == NavLayoutMode.EXPANDABLE_LEFT ? (expanded ? 1f : 0f) : 1f;
        expandLevel = approach(expandLevel, expTarget, ke);
        if (Math.abs(expandLevel - expTarget) > 0.002f) busy = true; else expandLevel = expTarget;

        if (existsChanged) layoutDirty = true;
        if (layoutDirty) recomputeTargets();

        float kpos = reduceMotion ? 1f : kp;
        for (int i = 0; i < 5; i++) {
            if (!placed[i]) {
                curX[i] = tgtX[i];
                curY[i] = tgtY[i];
                placed[i] = true;
            } else {
                curX[i] += (tgtX[i] - curX[i]) * kpos;
                curY[i] += (tgtY[i] - curY[i]) * kpos;
                if (Math.abs(tgtX[i] - curX[i]) > 0.3f || Math.abs(tgtY[i] - curY[i]) > 0.3f) busy = true;
            }
        }
        if (hasBg) {
            if (!bgPlaced) {
                bgCur.set(bgTgt);
                bgPlaced = true;
            } else {
                bgCur.left += (bgTgt.left - bgCur.left) * kpos;
                bgCur.top += (bgTgt.top - bgCur.top) * kpos;
                bgCur.right += (bgTgt.right - bgCur.right) * kpos;
                bgCur.bottom += (bgTgt.bottom - bgCur.bottom) * kpos;
                if (Math.abs(bgTgt.left - bgCur.left) > 0.3f || Math.abs(bgTgt.top - bgCur.top) > 0.3f
                        || Math.abs(bgTgt.right - bgCur.right) > 0.3f || Math.abs(bgTgt.bottom - bgCur.bottom) > 0.3f) busy = true;
            }
        }

        apply();
        invalidate();
        if (busy) scheduleTick(); else lastTick = 0;
    }

    private void apply() {
        boolean six = mode == NavLayoutMode.EXPANDABLE_LEFT;
        float hit = density * uiScale * NavConfig.HIT_DP;
        float exp = six ? expandLevel : 1f;
        boolean groupLive = interactive && groupC > 0.3f;
        boolean groupFull = groupC > 0.9f;
        boolean expFull = !six || expandLevel > 0.9f;
        setAlpha(groupC);

        for (int i = 0; i < 4; i++) {
            NavButtonView b = btn[i];
            float a = i < 3 ? alphaC[i] * exp : exp;
            boolean show = i < 3 ? (alphaC[i] > 0.004f && exp > 0.004f) : exp > 0.004f;
            if (!show || groupC < 0.004f) {
                if (b.getVisibility() != View.GONE) b.setVisibility(View.GONE);
                b.setTouchMode(NavButtonView.TOUCH_NONE);
                continue;
            }
            if (b.getVisibility() != View.VISIBLE) b.setVisibility(View.VISIBLE);
            float x = curX[i], y = curY[i];
            if (six) {
                x = curX[I_MAIN] + (curX[i] - curX[I_MAIN]) * expandLevel;
                y = curY[I_MAIN] + (curY[i] - curY[I_MAIN]) * expandLevel;
            }
            float s = i < 3 ? NavLogic.scaleFor(alphaC[i]) : 1f;
            if (six) s *= 0.6f + 0.4f * expandLevel;
            b.setAlpha(NavLogic.clamp01(a));
            b.setScaleX(s);
            b.setScaleY(s);
            b.setTranslationX(x - hit / 2f);
            b.setTranslationY(y - hit / 2f);
            int tm;
            if (i < 3) {
                if (!groupLive || a < NavConfig.CONSUME_TOUCH) tm = NavButtonView.TOUCH_NONE;
                else if (clickable[i] && groupFull && expFull) tm = NavButtonView.TOUCH_ACTION;
                else tm = NavButtonView.TOUCH_CONSUME;
            } else {
                if (!groupLive) tm = NavButtonView.TOUCH_NONE;
                else if (stopEnabled && groupFull && expFull) tm = NavButtonView.TOUCH_ACTION;
                else tm = NavButtonView.TOUCH_CONSUME;
            }
            b.setTouchMode(tm);
            if (i == I_STOP) b.setEnabledLevel(stopLevel);
        }

        NavButtonView main = btn[I_MAIN];
        if (six && groupC > 0.004f) {
            if (main.getVisibility() != View.VISIBLE) main.setVisibility(View.VISIBLE);
            main.setAlpha(1f);
            main.setTranslationX(curX[I_MAIN] - hit / 2f);
            main.setTranslationY(curY[I_MAIN] - hit / 2f);
            main.setTouchMode(!groupLive ? NavButtonView.TOUCH_NONE : (groupFull ? NavButtonView.TOUCH_ACTION : NavButtonView.TOUCH_CONSUME));
        } else {
            if (main.getVisibility() != View.GONE) main.setVisibility(View.GONE);
            main.setTouchMode(NavButtonView.TOUCH_NONE);
        }
    }

    // ------------------------------------------------------------------ رسم پس‌زمینه

    @Override
    protected void dispatchDraw(Canvas c) {
        drawFrame(c);
        super.dispatchDraw(c);
    }

    private void drawFrame(Canvas c) {
        if (groupC < 0.004f) return;
        float d = density * uiScale;
        if (hasHalo && haloShader != null) {
            haloPaint.setShader(haloShader);
            haloPaint.setAlpha((int) (255 * NavConfig.glowBoost(getContext())));
            c.drawCircle(pivotX, pivotY, haloRadius, haloPaint);
        }
        if (hasBg && bgPlaced) {
            RectF r = bgCur;
            float radius = Math.min(r.width(), r.height()) / 2f;
            boolean glass = mode == NavLayoutMode.GLASS_BAR;
            // سایهٔ نرم
            bgFill.setShader(null);
            bgFill.setColor(0x40000000);
            tmp.set(r.left, r.top + d * 3f, r.right, r.bottom + d * 3f);
            c.drawRoundRect(tmp, radius, radius, bgFill);
            // درخشش ظریف بنفش
            bgStroke.setColor(0x147C3AED);
            bgStroke.setStrokeWidth(d * 7f);
            c.drawRoundRect(r, radius, radius, bgStroke);
            bgStroke.setColor(0x227C3AED);
            bgStroke.setStrokeWidth(d * 4f);
            c.drawRoundRect(r, radius, radius, bgStroke);
            // بدنه: شیشه‌ای (نیمه‌شفاف‌تر) یا کپسول
            bgFill.setColor(glass ? 0xB31A1648 : 0xD91A1640);
            c.drawRoundRect(r, radius, radius, bgFill);
            // لبهٔ نورانی
            bgStroke.setColor(NavConfig.STROKE);
            bgStroke.setStrokeWidth(Math.max(1f, d * 1.1f));
            c.drawRoundRect(r, radius, radius, bgStroke);
            if (glass) {
                tmp.set(r.left + d * 2f, r.top + d * 2f, r.right - d * 2f, r.bottom - d * 2f);
                bgStroke.setColor(0x24FFFFFF);
                bgStroke.setStrokeWidth(Math.max(1f, d * 0.8f));
                c.drawRoundRect(tmp, radius, radius, bgStroke);
            }
        }
    }

    // ------------------------------------------------------------------ لمس

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        if (ev.getActionMasked() == MotionEvent.ACTION_DOWN && interactive
                && mode == NavLayoutMode.EXPANDABLE_LEFT && expanded) {
            boolean onChild = false;
            for (int i = 0; i < getChildCount(); i++) {
                View v = getChildAt(i);
                if (v.getVisibility() != View.VISIBLE) continue;
                float x = ev.getX(), y = ev.getY();
                if (x >= v.getX() && x <= v.getX() + v.getWidth() && y >= v.getY() && y <= v.getY() + v.getHeight()) {
                    onChild = true;
                    break;
                }
            }
            if (!onChild) collapse(); // لمس بیرون گروه: جمع می‌شود و لمس به صفحه می‌رسد
        }
        return false;
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        if (!interactive || groupC < 0.3f) return false;
        int a = ev.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) {
            bgTouching = hasBg && bgPlaced && bgCur.contains(ev.getX(), ev.getY());
            return bgTouching; // داخل قاب لمس‌ها به متن زیر نمی‌رسند
        }
        boolean was = bgTouching;
        if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) bgTouching = false;
        return was;
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        release();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        scheduleTick();
    }

    /** کمکی برای SmartNavController: آیا گروه اکنون (یا در حال ظاهر شدن) دیده می‌شود */
    public boolean isGroupShowing() {
        return groupT > 0.5f || groupC > 0.01f;
    }
}
