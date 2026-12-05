package app.gooya.tts.nav;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * موقعیت مطالعهٔ هر سند. به‌جای scrollY خام، «نویسهٔ ابتدای خط بالای صفحه» + چند نویسهٔ بعدش نگه‌داری می‌شود
 * تا بعد از تغییر فونت، اندازهٔ صفحه یا ویرایش‌های کوچک، همان بخش متن دوباره پیدا شود.
 * در همان SharedPreferences موجود («gooya») ذخیره می‌شود و فقط ۶۰ سند آخر نگه داشته می‌شوند.
 */
public final class NavReadingPositions {

    public static final class Anchor {
        public int offset;
        public String snippet = "";
        public int textLength;
        /** true: کاربر زیر پایان متن (روی پلیر/تنظیمات) بوده؛ tailDp فاصله از پایان متن است */
        public boolean tail;
        public float tailDp;
    }

    private static final String PREFS = "gooya";
    private static final String KEY = "nav_positions";
    private static final int MAX = 60;

    private final SharedPreferences sp;

    public NavReadingPositions(Context context) {
        sp = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private JSONArray load() {
        try {
            return new JSONArray(sp.getString(KEY, "[]"));
        } catch (JSONException e) {
            return new JSONArray();
        }
    }

    public Anchor get(String key) {
        if (key == null) return null;
        JSONArray arr = load();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o != null && key.equals(o.optString("k"))) {
                Anchor a = new Anchor();
                a.offset = o.optInt("o", 0);
                a.snippet = o.optString("s", "");
                a.textLength = o.optInt("l", 0);
                a.tail = o.optBoolean("t", false);
                a.tailDp = (float) o.optDouble("d", 0);
                return a;
            }
        }
        return null;
    }

    public void put(String key, Anchor a) {
        if (key == null || a == null) return;
        JSONArray old = load();
        JSONArray out = new JSONArray();
        try {
            JSONObject mine = new JSONObject();
            mine.put("k", key);
            mine.put("o", a.offset);
            mine.put("s", a.snippet);
            mine.put("l", a.textLength);
            mine.put("t", a.tail);
            mine.put("d", a.tailDp);
            out.put(mine); // تازه‌ترین اول
            for (int i = 0; i < old.length() && out.length() < MAX; i++) {
                JSONObject o = old.optJSONObject(i);
                if (o != null && !key.equals(o.optString("k"))) out.put(o);
            }
        } catch (JSONException e) {
            return;
        }
        sp.edit().putString(KEY, out.toString()).apply();
    }

    public void remove(String key) {
        if (key == null) return;
        JSONArray old = load();
        JSONArray out = new JSONArray();
        for (int i = 0; i < old.length(); i++) {
            JSONObject o = old.optJSONObject(i);
            if (o != null && !key.equals(o.optString("k"))) out.put(o);
        }
        sp.edit().putString(KEY, out.toString()).apply();
    }
}
