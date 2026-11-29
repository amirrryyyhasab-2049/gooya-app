package app.gooya.tts;

import android.content.Intent;
import android.os.Bundle;
import android.view.MenuItem;
import android.view.View;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.ActionBarDrawerToggle;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.GravityCompat;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.fragment.app.Fragment;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.navigation.NavigationView;

public class MainActivity extends AppCompatActivity implements NavigationView.OnNavigationItemSelectedListener {

    private DrawerLayout drawer;
    private NavigationView navView;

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
        return R.string.title_studio;
    }
}
