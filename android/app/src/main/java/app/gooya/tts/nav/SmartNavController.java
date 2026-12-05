package app.gooya.tts.nav;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Layout;
import android.view.View;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.view.animation.LinearInterpolator;
import android.view.animation.PathInterpolator;
import android.widget.ScrollView;

import androidx.appcompat.app.AlertDialog;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.widget.NestedScrollView;
import androidx.fragment.app.Fragment;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import app.gooya.tts.Prefs;
import app.gooya.tts.nav.NavButtonView.Kind;

/**
 * مغز «ناوبری هوشمند» در صفحهٔ ویرایشگر: موقعیت واقعی Viewها را می‌خواند، شفافیت دکمه‌ها را از منطق مشترک
 * (NavLogic) می‌گیرد، حرکت اسکرول را با یک ماشین حالت واحد (IDLE / MOVING / BRAKING) اجرا می‌کند و
 * Paste، موقعیت مطالعه، کیبورد و انتخاب متن را هماهنگ می‌کند.
 * هیچ‌جا به پخش صوت دست نمی‌زند؛ تنها استثنا دکمهٔ Stop است که همان متد Stop موجود را صدا می‌زند.
 */
public final class SmartNavController implements GooyaScrollView.TouchHook, NavControlsView.Listener,
        NavEditText.PasteListener, NavEditText.SelectionListener {

    public interface Host {
        /** دقیقاً همان توقف موجود برنامه */
        void stopPlayback();

        /** شناسهٔ سند برای ذخیرهٔ موقعیت مطالعه (جدا برای هر سند) */
        String documentKey();
    }

    private enum State { IDLE, MOVING, BRAKING }

    private static final int PENDING_NONE = 0, PENDING_PASTE = 1, PENDING_RESTORE = 2;

    private final Fragment fragment;
    private final Context context;
    private final GooyaScrollView scroll;
    private final View content;
    private final View root;
    private final View editorCard, playerCard;
    private final NavEditText editor;
    private final NavControlsView controls;
    private final Host host;
    private final Prefs prefs;
    private final NavReadingPositions positions;
    private final float density;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private boolean released;
    private boolean active;
    private boolean playing;
    private boolean keyboardOpen;
    private boolean selecting;
    private boolean updatePosted;
    private boolean dialogShown;

    private State state = State.IDLE;
    private Kind movingKind;
    private ValueAnimator moveAnim, brakeAnim;
    private boolean moveCancelled;
    private float moveTarget;
    private float velocity;
    private float lastAnimY;
    private long lastAnimT;

    private int pending = PENDING_NONE;
    private int settleSteps, stableSteps, lastContentHeight = -1;
    private NavReadingPositions.Anchor restoreAnchor;

    private ViewTreeObserver observedTree;
    private final ViewTreeObserver.OnGlobalLayoutListener layoutListener = this::scheduleUpdate;
    private final Runnable updateRunnable = () -> {
        updatePosted = false;
        if (!released) update();
    };
    private final Runnable settleRunnable = new Runnable() {
        @Override
        public void run() {
            if (released || pending == PENDING_NONE) return;
            int h = content.getHeight();
            if (h == lastContentHeight) stableSteps++;
            else {
                stableSteps = 0;
                lastContentHeight = h;
            }
            settleSteps++;
            if (stableSteps >= NavConfig.SETTLE_STABLE_STEPS || settleSteps >= NavConfig.SETTLE_MAX_STEPS) {
                int kind = pending;
                pending = PENDING_NONE;
                if (kind == PENDING_PASTE) runPasteScroll();
                else if (kind == PENDING_RESTORE) runRestore();
            } else {
                handler.postDelayed(this, NavConfig.SETTLE_STEP_MS);
            }
        }
    };

    public SmartNavController(Fragment fragment, GooyaScrollView scroll, View content, View editorCard,
                              NavEditText editor, View playerCard, NavControlsView controls, Host host) {
        this.fragment = fragment;
        this.context = fragment.requireContext();
        this.scroll = scroll;
        this.content = content;
        this.root = scroll;
        this.editorCard = editorCard;
        this.editor = editor;
        this.playerCard = playerCard;
        this.controls = controls;
        this.host = host;
        this.prefs = new Prefs(context);
        this.positions = new NavReadingPositions(context);
        this.density = context.getResources().getDisplayMetrics().density;

        controls.setMode(NavLayoutMode.fromId(prefs.getNavLayout()));
        controls.setListener(this);
        scroll.setTouchHook(this);
        scroll.setOnScrollChangeListener((NestedScrollView.OnScrollChangeListener) (v, x, y, ox, oy) -> scheduleUpdate());
        editor.setPasteListener(this);
        editor.setSelectionListener(this);
        observedTree = scroll.getViewTreeObserver();
        observedTree.addOnGlobalLayoutListener(layoutListener);
        scheduleUpdate();
    }

    // ------------------------------------------------------------------ API برای StudioFragment

    public void setPlaying(boolean playing) {
        this.playing = playing;
        scheduleUpdate();
    }

    /** بعد از تغییر چیدمان (مثلاً از تنظیمات) */
    public void applyLayoutFromPrefs() {
        controls.setMode(NavLayoutMode.fromId(prefs.getNavLayout()));
    }

    /** بازگرداندن موقعیت مطالعهٔ سند، بعد از اینکه چیدمان متن تثبیت شد */
    public void restorePositionLater() {
        NavReadingPositions.Anchor a = positions.get(host.documentKey());
        if (a == null) return;
        restoreAnchor = a;
        beginSettle(PENDING_RESTORE);
    }

    public void clearPosition() {
        positions.remove(host.documentKey());
    }

    /** ذخیرهٔ موقعیت مطالعه با نشانهٔ پایدار در متن (نه scrollY خام) */
    public void savePosition() {
        if (released || pending == PENDING_RESTORE) return;
        String key = host.documentKey();
        if (key == null) return;
        Layout layout = editor.getLayout();
        CharSequence cs = editor.getText();
        String text = cs == null ? "" : cs.toString();
        if (layout == null || text.trim().isEmpty() || !active) {
            positions.remove(key);
            return;
        }
        float y = scroll.getScrollY();
        float edTop = yIn(editor);
        float local = y - edTop - editor.getTotalPaddingTop();
        float edBottom = edTop + editor.getHeight();
        NavReadingPositions.Anchor a = new NavReadingPositions.Anchor();
        a.textLength = text.length();
        if (y >= edBottom) {
            a.tail = true;
            a.tailDp = (y - edBottom) / density;
            a.offset = text.length();
        } else if (local <= 0f) {
            positions.remove(key); // بالای متن: نیازی به ذخیره نیست
            return;
        } else {
            int line = layout.getLineForVertical((int) local);
            a.offset = layout.getLineStart(line);
            a.snippet = text.substring(a.offset, Math.min(text.length(), a.offset + 24));
        }
        positions.put(key, a);
    }

    public void release() {
        if (released) return;
        released = true;
        handler.removeCallbacksAndMessages(null);
        scroll.removeCallbacks(updateRunnable);
        cancelAnimators();
        scroll.endSwallow();
        scroll.setTouchHook(null);
        scroll.setOnScrollChangeListener((NestedScrollView.OnScrollChangeListener) null);
        if (observedTree != null && observedTree.isAlive()) observedTree.removeOnGlobalLayoutListener(layoutListener);
        editor.setPasteListener(null);
        editor.setSelectionListener(null);
        controls.setListener(null);
        controls.release();
    }

    // ------------------------------------------------------------------ هندسهٔ واقعی

    private float yIn(View v) {
        float y = 0f;
        View cur = v;
        while (cur != null && cur != content) {
            y += cur.getTop();
            ViewParent p = cur.getParent();
            cur = p instanceof View ? (View) p : null;
        }
        return y;
    }

    private float maxScroll() {
        return Math.max(0, content.getHeight() - scroll.getHeight());
    }

    private float clampY(float y) {
        return Math.max(0f, Math.min(maxScroll(), y));
    }

    private float playerTargetY() {
        float vp = scroll.getHeight();
        float free = vp - playerCard.getHeight();
        float off = free > 0f ? Math.max(Math.min(free * NavConfig.PLAYER_TOP_SHARE, free), Math.min(density * 16f, free / 2f)) : 0f;
        return clampY(yIn(playerCard) - off);
    }

    private float endTargetY() {
        float vp = scroll.getHeight();
        NavLayoutMode m = controls.getMode();
        boolean bottomUi = m == NavLayoutMode.GLASS_BAR || m == NavLayoutMode.CURVED_LEFT || m == NavLayoutMode.EXPANDABLE_LEFT;
        float pad = density * (bottomUi ? 92f : 24f);
        return clampY(yIn(editorCard) + editorCard.getHeight() - vp + pad);
    }

    // ------------------------------------------------------------------ نمایش هوشمند

    private void scheduleUpdate() {
        if (updatePosted || released) return;
        updatePosted = true;
        scroll.postOnAnimation(updateRunnable);
    }

    private void update() {
        int vp = scroll.getHeight();
        if (vp <= 0 || content.getHeight() <= 0) return;
        float sy = scroll.getScrollY();
        float textBottom = yIn(editorCard) + editorCard.getHeight();
        float pTop = yIn(playerCard);
        float pBottom = pTop + playerCard.getHeight();

        active = NavLogic.isActive(active, textBottom, vp);
        WindowInsetsCompat insets = ViewCompat.getRootWindowInsets(scroll);
        keyboardOpen = insets != null && insets.isVisible(WindowInsetsCompat.Type.ime());

        float a0 = 0f, a1 = 0f, a2 = 0f;
        if (active) {
            a0 = NavLogic.startAlpha(sy, vp);
            a1 = NavLogic.playerAlpha(pTop, pBottom, sy, vp);
            a2 = NavLogic.endAlpha(textBottom, sy, vp);
        }
        boolean any = a0 > NavConfig.EXIST_ON || a1 > NavConfig.EXIST_ON || a2 > NavConfig.EXIST_ON;
        boolean show = active && !keyboardOpen && !selecting && (any || playing);
        controls.setTargets(a0, a1, a2, playing, show);

        if (active && !dialogShown && !prefs.isNavDialogSeen() && fragment.isResumed()) showFirstRunDialog();
    }

    @Override
    public void onSelectionActive(boolean activeSel) {
        selecting = activeSel;
        if (activeSel) controls.collapse();
        scheduleUpdate();
    }

    // ------------------------------------------------------------------ فرمان دکمه‌ها

    @Override
    public boolean onButton(Kind kind) {
        if (released) return false;
        if (state != State.IDLE) {
            // لمس دکمهٔ دوم در حین حرکت: حرکت با ترمز نرم می‌ایستد و فرمان دوم اجرا نمی‌شود
            if (state == State.MOVING) beginBrake();
            return false;
        }
        switch (kind) {
            case START:
                moveTo(0f, kind);
                return true;
            case PLAYER:
                moveTo(playerTargetY(), kind);
                return true;
            case END:
                moveTo(endTargetY(), kind);
                return true;
            case STOP:
                host.stopPlayback();
                return true;
            default:
                return true;
        }
    }

    // ------------------------------------------------------------------ حرکت

    private void moveTo(float rawTarget, Kind kind) {
        cancelAnimators();
        final float from = scroll.getScrollY();
        final float target = clampY(rawTarget);
        movingKind = kind;
        if (Math.abs(target - from) < 2f) {
            finishMove(kind);
            return;
        }
        if (NavConfig.reduceMotion(context)) {
            scroll.scrollTo(0, Math.round(target));
            finishMove(kind);
            return;
        }
        state = State.MOVING;
        moveTarget = target;
        velocity = 0f;
        moveCancelled = false;
        if (kind != null) controls.hold(kind, true); // فشرده + درخشش تا پایان حرکت
        long dur = NavLogic.moveDuration(target - from, scroll.getHeight());
        lastAnimY = from;
        lastAnimT = SystemClock.uptimeMillis();
        moveAnim = ValueAnimator.ofFloat(0f, 1f);
        moveAnim.setDuration(dur);
        // شروع سریع، میانهٔ روان، فرود آرام
        moveAnim.setInterpolator(new PathInterpolator(0.2f, 0.9f, 0.2f, 1f));
        moveAnim.addUpdateListener(a -> {
            float f = (float) a.getAnimatedValue();
            float y = from + (target - from) * f;
            long now = SystemClock.uptimeMillis();
            if (now > lastAnimT) {
                velocity = (y - lastAnimY) / (now - lastAnimT);
                lastAnimY = y;
                lastAnimT = now;
            }
            scroll.scrollTo(0, Math.round(y));
        });
        moveAnim.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationCancel(Animator animation) {
                moveCancelled = true;
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                if (moveCancelled || released) return;
                scroll.scrollTo(0, Math.round(target));
                finishMove(movingKind);
            }
        });
        moveAnim.start();
    }

    private void finishMove(Kind kind) {
        state = State.IDLE;
        movingKind = null;
        moveAnim = null;
        if (kind != null) {
            controls.hold(kind, false);
            controls.arrive(kind); // حلقهٔ طلایی ظریف
        }
        scheduleUpdate();
    }

    /** ترمز نرم ۳۰۰ تا ۵۰۰ms؛ سپس سیستم به Idle برمی‌گردد و منتظر لمس تازهٔ کاربر می‌ماند */
    private void beginBrake() {
        if (state != State.MOVING) return;
        final Kind kind = movingKind;
        final float v0 = Math.abs(SystemClock.uptimeMillis() - lastAnimT) > 64 ? 0f : velocity;
        final float y0 = scroll.getScrollY();
        final float target = moveTarget;
        if (moveAnim != null) {
            moveCancelled = true;
            moveAnim.cancel();
            moveAnim = null;
        }
        state = State.BRAKING;
        if (kind != null) controls.halo(kind); // هالهٔ قرمز/بنفش/صورتی
        if (NavConfig.reduceMotion(context) || Math.abs(v0) < 0.01f) {
            endBrake(kind);
            return;
        }
        final float t = NavConfig.BRAKE_MS;
        final float lo = 0f;
        final float hi = maxScroll();
        brakeAnim = ValueAnimator.ofFloat(0f, 1f);
        brakeAnim.setDuration(NavConfig.BRAKE_MS);
        brakeAnim.setInterpolator(new LinearInterpolator());
        brakeAnim.addUpdateListener(a -> {
            float u = (float) a.getAnimatedValue();
            float y = y0 + v0 * t * (u - 0.5f * u * u);
            y = v0 > 0f ? Math.min(y, target) : Math.max(y, target);
            y = Math.max(lo, Math.min(hi, y));
            scroll.scrollTo(0, Math.round(y));
        });
        brakeAnim.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled;

            @Override
            public void onAnimationCancel(Animator animation) {
                cancelled = true;
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                if (cancelled || released) return;
                endBrake(kind);
            }
        });
        brakeAnim.start();
    }

    private void endBrake(Kind kind) {
        brakeAnim = null;
        state = State.IDLE;
        movingKind = null;
        if (kind != null) controls.hold(kind, false);
        scroll.endSwallow();
        scheduleUpdate();
    }

    private void cancelAnimators() {
        if (moveAnim != null) {
            moveCancelled = true;
            moveAnim.cancel();
            moveAnim = null;
        }
        if (brakeAnim != null) {
            brakeAnim.cancel();
            brakeAnim = null;
        }
        if (movingKind != null) controls.hold(movingKind, false);
        if (state != State.IDLE) {
            state = State.IDLE;
            movingKind = null;
        }
    }

    // ------------------------------------------------------------------ دخالت کاربر

    @Override
    public void onUserInteraction() {
        // کاربر خودش دست به صفحه زد: Paste یا بازگردانی موقعیتِ در انتظار لغو می‌شود
        if (pending != PENDING_NONE) {
            pending = PENDING_NONE;
            handler.removeCallbacks(settleRunnable);
        }
    }

    @Override
    public boolean onTouchDuringAutoScroll() {
        if (state == State.MOVING) {
            beginBrake();
            return true;
        }
        return state == State.BRAKING;
    }

    // ------------------------------------------------------------------ Paste

    @Override
    public void onLargePaste(int insertedChars) {
        restoreAnchor = null;
        beginSettle(PENDING_PASTE);
    }

    private void beginSettle(int kind) {
        pending = kind;
        settleSteps = 0;
        stableSteps = 0;
        lastContentHeight = -1;
        handler.removeCallbacks(settleRunnable);
        handler.postDelayed(settleRunnable, NavConfig.SETTLE_STEP_MS);
    }

    /** بعد از آماده شدن متن (چیدمان تثبیت شد)، فقط یک بار و فقط اگر کاربر خودش جابه‌جا نشده */
    private void runPasteScroll() {
        update();
        if (!active || state != State.IDLE) return;
        float y = scroll.getScrollY();
        float vp = scroll.getHeight();
        float pTop = yIn(playerCard);
        boolean fullyVisible = pTop >= y && pTop + playerCard.getHeight() <= y + vp;
        if (fullyVisible) return;
        moveTo(playerTargetY(), null);
    }

    // ------------------------------------------------------------------ موقعیت مطالعه

    private void runRestore() {
        NavReadingPositions.Anchor a = restoreAnchor;
        restoreAnchor = null;
        if (a == null || released) return;
        update();
        if (!active) return;
        Layout layout = editor.getLayout();
        if (layout == null) return;
        float y;
        if (a.tail) {
            y = yIn(editor) + editor.getHeight() + a.tailDp * density;
        } else {
            CharSequence cs = editor.getText();
            String text = cs == null ? "" : cs.toString();
            int off = resolveOffset(text, a);
            if (off < 0) return;
            int line = layout.getLineForOffset(Math.min(off, text.length()));
            y = yIn(editor) + editor.getTotalPaddingTop() + layout.getLineTop(line);
        }
        scroll.scrollTo(0, Math.round(clampY(y)));
        scheduleUpdate();
    }

    private static int resolveOffset(String text, NavReadingPositions.Anchor a) {
        int off = Math.max(0, Math.min(a.offset, text.length()));
        if (!a.snippet.isEmpty()) {
            if (text.regionMatches(off, a.snippet, 0, a.snippet.length())) return off;
            int idx = text.indexOf(a.snippet, Math.max(0, off - 3000));
            if (idx < 0) idx = text.indexOf(a.snippet);
            if (idx >= 0) return idx;
        }
        if (a.textLength > 0 && text.length() > 0) {
            double ratio = (double) text.length() / a.textLength;
            if (ratio > 0.85 && ratio < 1.15) return (int) Math.min(text.length(), Math.round(off * ratio));
        }
        return -1;
    }

    // ------------------------------------------------------------------ پنجرهٔ اولین استفاده

    private void showFirstRunDialog() {
        if (released || !fragment.isAdded()) return;
        dialogShown = true;
        Context ctx = fragment.requireContext();
        final NavLayoutChooserView chooser = new NavLayoutChooserView(ctx);
        chooser.setSelectedMode(NavLayoutMode.fromId(prefs.getNavLayout()));
        ScrollView sv = new ScrollView(ctx);
        sv.addView(chooser);
        final AlertDialog dlg = new MaterialAlertDialogBuilder(ctx)
                .setTitle("چیدمان ناوبری هوشمند")
                .setMessage("دکمه‌های شناور برای جابه‌جایی سریع در متن‌های طولانی‌اند. یکی از شش چیدمان را انتخاب کنید؛ بعداً از منو ← تنظیمات ← ناوبری هوشمند هم می‌توانید آن را عوض کنید.")
                .setView(sv)
                .setNegativeButton("بعداً (حالت پیش‌فرض)", null)
                .create();
        chooser.setOnModeChosen(mode -> {
            prefs.setNavLayout(mode.id);
            controls.setMode(mode);
            dlg.dismiss();
        });
        dlg.setOnDismissListener(d -> {
            // با انتخاب یا با بستن پنجره، هر دو کلید ذخیره می‌شوند تا دیگر پرسیده نشود
            prefs.setNavLayout(prefs.getNavLayout());
            prefs.setNavDialogSeen(true);
        });
        dlg.show();
    }
}
