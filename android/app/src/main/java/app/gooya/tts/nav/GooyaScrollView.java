package app.gooya.tts.nav;

import android.content.Context;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.MotionEvent;

import androidx.core.widget.NestedScrollView;

/**
 * NestedScrollView با دو قابلیت: ۱) خبر دادن لمس کاربر (برای قطع اسکرول خودکار و لغو Paste/بازگردانی)،
 * ۲) «بلعیدن» لمس‌ها در حین ترمز نرم و سپس تحویل بی‌درز به انگشتی که هنوز روی صفحه است.
 */
public class GooyaScrollView extends NestedScrollView {

    public interface TouchHook {
        /** هر لمس تازه روی محتوا */
        void onUserInteraction();

        /** اگر اسکرول خودکار در جریان است، ترمز را شروع کند و true بدهد تا لمس‌ها تا پایان ترمز بلعیده شوند */
        boolean onTouchDuringAutoScroll();
    }

    private TouchHook hook;
    private boolean swallowing;
    private boolean fingerDown;
    private float lastX, lastY;

    public GooyaScrollView(Context context) {
        super(context);
    }

    public GooyaScrollView(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public GooyaScrollView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    public void setTouchHook(TouchHook hook) {
        this.hook = hook;
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        int a = ev.getActionMasked();
        if (swallowing) {
            lastX = ev.getX();
            lastY = ev.getY();
            if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) fingerDown = false;
            return true;
        }
        if (a == MotionEvent.ACTION_DOWN && hook != null) {
            hook.onUserInteraction();
            if (hook.onTouchDuringAutoScroll()) {
                swallowing = true;
                fingerDown = true;
                lastX = ev.getX();
                lastY = ev.getY();
                return true;
            }
        }
        return super.dispatchTouchEvent(ev);
    }

    /** پایان ترمز: اگر انگشت هنوز روی صفحه است، کشیدن از همین نقطه ادامه پیدا می‌کند */
    public void endSwallow() {
        if (!swallowing) return;
        swallowing = false;
        if (fingerDown) {
            long now = SystemClock.uptimeMillis();
            MotionEvent down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, lastX, lastY, 0);
            super.dispatchTouchEvent(down);
            down.recycle();
        }
        fingerDown = false;
    }

    public boolean isSwallowing() {
        return swallowing;
    }
}
