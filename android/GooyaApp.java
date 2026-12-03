package app.gooya.tts;

import android.app.Application;

import androidx.appcompat.app.AppCompatDelegate;

/** اعمال تم ذخیره‌شده پیش از ساخته شدن اولین صفحه، تا هنگام باز شدن برنامه چشمک یا بازسازی اضافه نباشد. */
public class GooyaApp extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
        AppCompatDelegate.setDefaultNightMode(new Prefs(this).isDarkTheme()
                ? AppCompatDelegate.MODE_NIGHT_YES
                : AppCompatDelegate.MODE_NIGHT_NO);
    }
}
