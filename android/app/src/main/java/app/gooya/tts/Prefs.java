package app.gooya.tts;

import android.content.Context;
import android.content.SharedPreferences;

import app.gooya.tts.tts.Personas;
import app.gooya.tts.tts.Personas.VoiceSettings;

/** تنظیمات کاربر (گوینده، موتور، سرعت، زیر و بمی، مکث) و پیش‌نویس متن */
public final class Prefs {

    private static final String NAME = "gooya";
    private final SharedPreferences sp;

    public Prefs(Context context) {
        sp = context.getApplicationContext().getSharedPreferences(NAME, Context.MODE_PRIVATE);
    }

    public VoiceSettings loadSettings() {
        VoiceSettings s = new VoiceSettings();
        s.online = sp.getBoolean("online", true);
        s.personaId = Personas.get(sp.getString("persona", Personas.DEFAULT_ID)).id;
        s.rate = sp.getFloat("rate", 1f);
        s.pitch = sp.getFloat("pitch", 1f);
        s.pauseScale = sp.getFloat("pause", 1f);
        return s;
    }

    public void saveSettings(VoiceSettings s) {
        sp.edit()
                .putBoolean("online", s.online)
                .putString("persona", s.personaId)
                .putFloat("rate", (float) s.rate)
                .putFloat("pitch", (float) s.pitch)
                .putFloat("pause", (float) s.pauseScale)
                .apply();
    }

    /** حالت تاریک؛ پیش‌فرض روشن (همان ظاهر قبلی برنامه) */
    public boolean isDarkTheme() {
        return sp.getBoolean("dark_theme", false);
    }

    public void setDarkTheme(boolean dark) {
        sp.edit().putBoolean("dark_theme", dark).apply();
    }

    public String loadDraft() {
        return sp.getString("draft", "");
    }

    public void saveDraft(String text) {
        sp.edit().putString("draft", text == null ? "" : text).apply();
    }
}
