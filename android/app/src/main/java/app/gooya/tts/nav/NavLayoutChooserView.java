package app.gooya.tts.nav;

import android.content.Context;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.google.android.material.card.MaterialCardView;

import app.gooya.tts.R;

/** فهرست شش چیدمان، هرکدام با پیش‌نمایش متحرک؛ هم در تنظیمات و هم در پنجرهٔ اولین استفاده به کار می‌رود. */
public final class NavLayoutChooserView extends LinearLayout {

    public interface OnModeChosen {
        void onChosen(NavLayoutMode mode);
    }

    private final MaterialCardView[] cards = new MaterialCardView[6];
    private final TextView[] marks = new TextView[6];
    private final float density;
    private OnModeChosen listener;
    private NavLayoutMode selected = NavLayoutMode.DEFAULT;

    public NavLayoutChooserView(Context context) {
        super(context);
        density = context.getResources().getDisplayMetrics().density;
        setOrientation(VERTICAL);
        NavLayoutMode[] modes = NavLayoutMode.values();
        for (int i = 0; i < modes.length; i++) {
            addView(buildCard(context, modes[i], i), new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        refresh();
    }

    public void setOnModeChosen(OnModeChosen l) {
        listener = l;
    }

    public void setSelectedMode(NavLayoutMode m) {
        selected = m == null ? NavLayoutMode.DEFAULT : m;
        refresh();
    }

    private int dp(float v) {
        return Math.round(v * density);
    }

    private View buildCard(Context ctx, final NavLayoutMode mode, int index) {
        MaterialCardView card = new MaterialCardView(ctx);
        LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(10);
        card.setLayoutParams(lp);
        card.setRadius(dp(16));
        card.setCardElevation(0f);
        card.setCardBackgroundColor(ContextCompat.getColor(ctx, R.color.slate_50));
        card.setClickable(true);
        card.setFocusable(true);
        card.setContentDescription(mode.title);

        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(12), dp(12), dp(12));

        NavPreviewView preview = new NavPreviewView(ctx);
        preview.setMode(mode);
        LayoutParams plp = new LayoutParams(dp(92), dp(164));
        row.addView(preview, plp);

        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(VERTICAL);
        LayoutParams clp = new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        clp.setMarginStart(dp(14));
        row.addView(col, clp);

        TextView title = new TextView(ctx);
        title.setText(mode.title);
        title.setTextSize(15f);
        title.setTypeface(title.getTypeface(), Typeface.BOLD);
        title.setTextColor(ContextCompat.getColor(ctx, R.color.slate_900));
        col.addView(title);

        TextView desc = new TextView(ctx);
        desc.setText(mode.description);
        desc.setTextSize(13f);
        desc.setLineSpacing(0f, 1.3f);
        desc.setTextColor(ContextCompat.getColor(ctx, R.color.slate_500));
        LayoutParams dlp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = dp(6);
        col.addView(desc, dlp);

        TextView mark = new TextView(ctx);
        mark.setTextSize(13f);
        mark.setTypeface(mark.getTypeface(), Typeface.BOLD);
        mark.setTextColor(ContextCompat.getColor(ctx, R.color.violet_600));
        LayoutParams mlp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mlp.topMargin = dp(8);
        col.addView(mark, mlp);

        card.addView(row);
        card.setOnClickListener(v -> {
            selected = mode;
            refresh();
            if (listener != null) listener.onChosen(mode);
        });
        cards[index] = card;
        marks[index] = mark;
        return card;
    }

    private void refresh() {
        NavLayoutMode[] modes = NavLayoutMode.values();
        for (int i = 0; i < modes.length; i++) {
            boolean sel = modes[i] == selected;
            cards[i].setStrokeWidth(dp(sel ? 2 : 1));
            cards[i].setStrokeColor(ContextCompat.getColor(getContext(), sel ? R.color.violet_600 : R.color.slate_200));
            String label = sel ? "✓ انتخاب‌شده" : "";
            if (modes[i] == NavLayoutMode.DEFAULT) label = sel ? "✓ انتخاب‌شده · پیش‌فرض" : "پیش‌فرض";
            marks[i].setText(label);
            marks[i].setVisibility(label.isEmpty() ? GONE : VISIBLE);
        }
    }
}
