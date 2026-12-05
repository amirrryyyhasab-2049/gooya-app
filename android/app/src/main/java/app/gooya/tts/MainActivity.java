package app.gooya.tts;

import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Bundle;
import android.provider.Settings;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.widget.ImageView;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.ActionBarDrawerToggle;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.view.GravityCompat;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.fragment.app.Fragment;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.navigation.NavigationView;

public class MainActivity extends AppCompatActivity implements NavigationView.OnNavigationItemSelectedListener {

    /** عکس لحظهٔ قبل از تغییر تم؛ روی صفحهٔ تازه محو می‌شود تا تغییر رنگ نرم و بدون چشمک باشد */
    private static Bitmap pendingSnapshot;
    /** بعد از بازسازی صفحه، آیکون تازه با انیمیشن ظاهر شود */
    private static boolean pendingIconAnim;

    private DrawerLayout drawer;
    private NavigationView navView;
    private Prefs prefs;
    private View themeToggle;
    private ImageView themeSun, themeMoon;
    private boolean themeSwitching;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        // چیدمان همیشه راست‌به‌چپ، مستقل از زبان گوشی
        getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        drawer = findViewById(R.id.drawer_layout);
        navView = findViewById(R.id.nav_view);
        navView.setNavigationItemSelectedListener(this);

        ActionBarDrawerToggle toggle = new ActionBarDrawerToggle(this, drawer, toolbar, R.string.nav_open, R.string.nav_close);
        drawer.addDrawerListener(toggle);
        toggle.syncState();

        prefs = new Prefs(this);
        setupThemeToggle();

        if (savedInstanceState == null) {
            Bundle args = null;
            Intent intent = getIntent();
            if (intent != null && Intent.ACTION_SEND.equals(intent.getAction()) && intent.hasExtra(Intent.EXTRA_TEXT)) {
                args = new Bundle();
                args.putString(StudioFragment.ARG_CONTENT, intent.getStringExtra(Intent.EXTRA_TEXT));
            }
            openStudio(args);
        } else {
            Fragment current = getSupportFragmentManager().findFragmentById(R.id.content);
            if (current != null) setTitle(titleFor(current));
        }

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (drawer.isDrawerOpen(GravityCompat.START)) {
                    drawer.closeDrawer(GravityCompat.START);
                } else if (!(getSupportFragmentManager().findFragmentById(R.id.content) instanceof StudioFragment)) {
                    openStudio(null);
                } else {
                    setEnabled(false);
                    getOnBackPressedDispatcher().onBackPressed();
                    setEnabled(true);
                }
            }
        });

        playPendingThemeTransition();
    }

    // ------------------------------------------------------------------ تم روشن/تاریک

    private boolean isDarkNow() {
        int mode = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return mode == Configuration.UI_MODE_NIGHT_YES;
    }

    /** اگر کاربر در تنظیمات دسترس‌پذیری انیمیشن‌ها را خاموش کرده باشد، تغییر تم بدون حرکت انجام می‌شود */
    private boolean animationsEnabled() {
        try {
            return Settings.Global.getFloat(getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f;
        } catch (Exception e) {
            return true;
        }
    }

    private void setupThemeToggle() {
        themeToggle = findViewById(R.id.theme_toggle);
        themeSun = findViewById(R.id.theme_sun);
        themeMoon = findViewById(R.id.theme_moon);
        boolean dark = isDarkNow();
        // خورشید = حالت روشن، ماه = حالت تاریک
        themeSun.setVisibility(dark ? View.INVISIBLE : View.VISIBLE);
        themeMoon.setVisibility(dark ? View.VISIBLE : View.INVISIBLE);
        themeToggle.setContentDescription(getString(dark ? R.string.theme_to_light : R.string.theme_to_dark));
        themeToggle.setOnClickListener(v -> toggleTheme());
    }

    private void toggleTheme() {
        if (themeSwitching) return;
        themeSwitching = true;
        boolean toDark = !isDarkNow();

        // عکس صفحهٔ فعلی برای انتقال نرم
        pendingSnapshot = null;
        pendingIconAnim = false;
        if (animationsEnabled()) {
            View content = findViewById(android.R.id.content);
            if (content != null && content.getWidth() > 0 && content.getHeight() > 0) {
                try {
                    Bitmap bmp = Bitmap.createBitmap(content.getWidth(), content.getHeight(), Bitmap.Config.ARGB_8888);
                    content.draw(new Canvas(bmp));
                    pendingSnapshot = bmp;
                    pendingIconAnim = true;
                } catch (OutOfMemoryError ignored) {
                    pendingSnapshot = null;
                }
            }
        }

        prefs.setDarkTheme(toDark);
        // AppCompat خودش صفحه را با تم تازه دوباره می‌سازد؛ متن ویرایشگر و تنظیمات حفظ می‌شوند
        AppCompatDelegate.setDefaultNightMode(toDark ? AppCompatDelegate.MODE_NIGHT_YES : AppCompatDelegate.MODE_NIGHT_NO);
    }

    private void playPendingThemeTransition() {
        final Bitmap snap = pendingSnapshot;
        boolean iconAnim = pendingIconAnim;
        pendingSnapshot = null;
        pendingIconAnim = false;

        if (!animationsEnabled()) {
            if (snap != null) snap.recycle();
            return;
        }

        // آیکون تازه: چرخش ملایم + بزرگ‌شدن + محو‌شدن
        if (iconAnim) {
            View incoming = isDarkNow() ? themeMoon : themeSun;
            incoming.setAlpha(0f);
            incoming.setRotation(-70f);
            incoming.setScaleX(0.55f);
            incoming.setScaleY(0.55f);
            incoming.animate()
                    .alpha(1f).rotation(0f).scaleX(1f).scaleY(1f)
                    .setStartDelay(80)
                    .setDuration(360)
                    .setInterpolator(new DecelerateInterpolator(1.6f))
                    .start();
        }

        // ظاهر قبلی روی ظاهر تازه می‌ماند و نرم محو می‌شود
        if (snap == null) return;
        final ViewGroup root = findViewById(android.R.id.content);
        final ImageView overlay = new ImageView(this);
        overlay.setImageBitmap(snap);
        overlay.setScaleType(ImageView.ScaleType.FIT_XY);
        overlay.setClickable(true); // در حین انتقال لمس‌ها به صفحهٔ زیر نرسند
        root.addView(overlay, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        overlay.animate()
                .alpha(0f)
                .setStartDelay(40)
                .setDuration(320)
                .setInterpolator(new AccelerateDecelerateInterpolator())
                .withEndAction(() -> {
                    root.removeView(overlay);
                    overlay.setImageDrawable(null);
                    snap.recycle();
                })
                .start();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (intent != null && Intent.ACTION_SEND.equals(intent.getAction()) && intent.hasExtra(Intent.EXTRA_TEXT)) {
            Bundle args = new Bundle();
            args.putString(StudioFragment.ARG_CONTENT, intent.getStringExtra(Intent.EXTRA_TEXT));
            openStudio(args);
        }
    }

    @Override
    public boolean onNavigationItemSelected(@NonNull MenuItem item) {
        int id = item.getItemId();
        if (id == R.id.nav_studio) {
            openStudio(null);
        } else if (id == R.id.nav_pdf) {
            // کتابخانهٔ PDF هنوز ساخته نشده؛ فقط پیام می‌دهیم و آیتم انتخاب‌شده نمی‌شود
            android.widget.Toast.makeText(this, R.string.pdf_coming_soon, android.widget.Toast.LENGTH_LONG).show();
            drawer.closeDrawer(GravityCompat.START);
            return false;
        } else if (id == R.id.nav_texts) {
            show(new TextsFragment(), R.string.title_texts);
        } else if (id == R.id.nav_dictionary) {
            show(new DictionaryFragment(), R.string.title_dictionary);
        } else if (id == R.id.nav_history) {
            show(new HistoryFragment(), R.string.title_history);
        } else if (id == R.id.nav_help) {
            show(new HelpFragment(), R.string.title_help);
        } else if (id == R.id.nav_settings) {
            show(new SettingsFragment(), R.string.title_settings);
        }
        drawer.closeDrawer(GravityCompat.START);
        return true;
    }

    /** باز کردن استودیو؛ در صورت وجود آرگومان، متن داده‌شده بارگذاری می‌شود */
    public void openStudio(@Nullable Bundle args) {
        StudioFragment fragment = new StudioFragment();
        if (args != null) fragment.setArguments(args);
        show(fragment, R.string.title_studio);
        navView.setCheckedItem(R.id.nav_studio);
    }

    private void show(Fragment fragment, int titleRes) {
        getSupportFragmentManager().beginTransaction()
                .setReorderingAllowed(true)
                .replace(R.id.content, fragment)
                .commit();
        setTitle(titleRes);
    }

    private int titleFor(Fragment f) {
        if (f instanceof TextsFragment) return R.string.title_texts;
        if (f instanceof DictionaryFragment) return R.string.title_dictionary;
        if (f instanceof HistoryFragment) return R.string.title_history;
        if (f instanceof HelpFragment) return R.string.title_help;
        if (f instanceof SettingsFragment) return R.string.title_settings;
        return R.string.title_studio;
    }
}
