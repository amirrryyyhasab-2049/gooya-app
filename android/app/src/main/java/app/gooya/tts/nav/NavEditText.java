package app.gooya.tts.nav;

import android.content.Context;
import android.util.AttributeSet;

import androidx.appcompat.widget.AppCompatEditText;

/**
 * ویرایشگر متن؛ رفتار و ظاهرش همان EditText قبلی است. فقط دو خبر اضافه می‌دهد:
 * ۱) درج یک‌جای متن طولانی (Paste؛ نه setText برنامه‌ای مثل PDF/نمونه/اعراب‌گذاری)
 * ۲) وجود یا نبود انتخاب متن.
 */
public class NavEditText extends AppCompatEditText {

    public interface PasteListener {
        void onLargePaste(int insertedChars);
    }

    public interface SelectionListener {
        void onSelectionActive(boolean active);
    }

    private boolean inSetText;
    private PasteListener pasteListener;
    private SelectionListener selectionListener;
    private boolean selectionActive;

    public NavEditText(Context context) {
        super(context);
    }

    public NavEditText(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public NavEditText(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    public void setPasteListener(PasteListener l) {
        pasteListener = l;
    }

    public void setSelectionListener(SelectionListener l) {
        selectionListener = l;
        if (l != null) l.onSelectionActive(selectionActive);
    }

    @Override
    public void setText(CharSequence text, BufferType type) {
        inSetText = true;
        try {
            super.setText(text, type);
        } finally {
            inSetText = false;
        }
    }

    @Override
    protected void onTextChanged(CharSequence text, int start, int lengthBefore, int lengthAfter) {
        super.onTextChanged(text, start, lengthBefore, lengthAfter);
        if (!inSetText && pasteListener != null) {
            int delta = lengthAfter - lengthBefore;
            if (delta >= NavConfig.PASTE_MIN_CHARS) pasteListener.onLargePaste(delta);
        }
    }

    @Override
    protected void onSelectionChanged(int selStart, int selEnd) {
        super.onSelectionChanged(selStart, selEnd);
        boolean active = selStart >= 0 && selEnd >= 0 && selStart != selEnd;
        if (active != selectionActive) {
            selectionActive = active;
            if (selectionListener != null) selectionListener.onSelectionActive(active);
        }
    }
}
