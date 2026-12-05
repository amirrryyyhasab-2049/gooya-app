package app.gooya.tts.data;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import app.gooya.tts.tts.Segmenter;

/** ذخیره‌سازی محلی: متن‌ها، واژه‌نامهٔ تلفظ و تاریخچهٔ پخش. */
public final class DbHelper extends SQLiteOpenHelper {

    public static final class TextDoc {
        public long id;
        public String title = "", content = "";
        public boolean favorite;
        public int wordCount;
        public long updatedAt;
    }

    public static final class DictEntry {
        public long id;
        public String word = "", diacritized = "", note = "";
        public long updatedAt;
    }

    public static final class HistoryItem {
        public long id;
        public String title = "", content = "", voiceLabel = "";
        public boolean online;
        public int wordCount;
        public long durationMs;
        public long createdAt;
    }

    private static final String DB_NAME = "gooya.db";
    private static final int DB_VERSION = 1;
    private static DbHelper instance;

    public static synchronized DbHelper get(Context context) {
        if (instance == null) instance = new DbHelper(context.getApplicationContext());
        return instance;
    }

    private DbHelper(Context context) {
        super(context, DB_NAME, null, DB_VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE texts (id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT NOT NULL, content TEXT NOT NULL, "
                + "favorite INTEGER NOT NULL DEFAULT 0, word_count INTEGER NOT NULL DEFAULT 0, updated_at INTEGER NOT NULL)");
        db.execSQL("CREATE TABLE dictionary (id INTEGER PRIMARY KEY AUTOINCREMENT, word TEXT NOT NULL UNIQUE, diacritized TEXT NOT NULL, "
                + "note TEXT NOT NULL DEFAULT '', updated_at INTEGER NOT NULL)");
        db.execSQL("CREATE TABLE history (id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT NOT NULL, content TEXT NOT NULL, "
                + "voice_label TEXT NOT NULL DEFAULT '', online INTEGER NOT NULL DEFAULT 1, word_count INTEGER NOT NULL DEFAULT 0, "
                + "duration_ms INTEGER NOT NULL DEFAULT 0, created_at INTEGER NOT NULL)");
        seed(db);
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        // نسخهٔ اول؛ مهاجرتی لازم نیست
    }

    // ------------------------------------------------------------------ texts

    public List<TextDoc> listTexts() {
        List<TextDoc> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().query("texts", null, null, null, null, null, "favorite DESC, updated_at DESC")) {
            while (c.moveToNext()) {
                TextDoc t = new TextDoc();
                t.id = c.getLong(c.getColumnIndexOrThrow("id"));
                t.title = c.getString(c.getColumnIndexOrThrow("title"));
                t.content = c.getString(c.getColumnIndexOrThrow("content"));
                t.favorite = c.getInt(c.getColumnIndexOrThrow("favorite")) == 1;
                t.wordCount = c.getInt(c.getColumnIndexOrThrow("word_count"));
                t.updatedAt = c.getLong(c.getColumnIndexOrThrow("updated_at"));
                out.add(t);
            }
        }
        return out;
    }

    public long insertText(String title, String content) {
        ContentValues v = new ContentValues();
        v.put("title", autoTitle(title, content));
        v.put("content", content);
        v.put("word_count", Segmenter.countWords(content));
        v.put("updated_at", System.currentTimeMillis());
        return getWritableDatabase().insert("texts", null, v);
    }

    public void updateText(long id, String title, String content) {
        ContentValues v = new ContentValues();
        v.put("title", autoTitle(title, content));
        v.put("content", content);
        v.put("word_count", Segmenter.countWords(content));
        v.put("updated_at", System.currentTimeMillis());
        getWritableDatabase().update("texts", v, "id=?", new String[]{String.valueOf(id)});
    }

    public void setFavorite(long id, boolean favorite) {
        ContentValues v = new ContentValues();
        v.put("favorite", favorite ? 1 : 0);
        getWritableDatabase().update("texts", v, "id=?", new String[]{String.valueOf(id)});
    }

    public void deleteText(long id) {
        getWritableDatabase().delete("texts", "id=?", new String[]{String.valueOf(id)});
    }

    // ------------------------------------------------------------------ dictionary

    public List<DictEntry> listDictionary() {
        List<DictEntry> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().query("dictionary", null, null, null, null, null, "updated_at DESC")) {
            while (c.moveToNext()) {
                DictEntry d = new DictEntry();
                d.id = c.getLong(c.getColumnIndexOrThrow("id"));
                d.word = c.getString(c.getColumnIndexOrThrow("word"));
                d.diacritized = c.getString(c.getColumnIndexOrThrow("diacritized"));
                d.note = c.getString(c.getColumnIndexOrThrow("note"));
                d.updatedAt = c.getLong(c.getColumnIndexOrThrow("updated_at"));
                out.add(d);
            }
        }
        return out;
    }

    /** نقشهٔ واژه ← تلفظ برای اعراب‌گذار */
    public Map<String, String> dictionaryMap() {
        Map<String, String> map = new HashMap<>();
        try (Cursor c = getReadableDatabase().query("dictionary", new String[]{"word", "diacritized"}, null, null, null, null, null)) {
            while (c.moveToNext()) map.put(c.getString(0), c.getString(1));
        }
        return map;
    }

    public void upsertDictionary(String word, String diacritized, String note) {
        ContentValues v = new ContentValues();
        v.put("word", word);
        v.put("diacritized", diacritized);
        v.put("note", note == null ? "" : note);
        v.put("updated_at", System.currentTimeMillis());
        getWritableDatabase().insertWithOnConflict("dictionary", null, v, SQLiteDatabase.CONFLICT_REPLACE);
    }

    public void updateDictionary(long id, String word, String diacritized, String note) {
        getWritableDatabase().delete("dictionary", "id=?", new String[]{String.valueOf(id)});
        upsertDictionary(word, diacritized, note);
    }

    public void deleteDictionary(long id) {
        getWritableDatabase().delete("dictionary", "id=?", new String[]{String.valueOf(id)});
    }

    // ------------------------------------------------------------------ history

    public List<HistoryItem> listHistory() {
        List<HistoryItem> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().query("history", null, null, null, null, null, "created_at DESC", "200")) {
            while (c.moveToNext()) {
                HistoryItem h = new HistoryItem();
                h.id = c.getLong(c.getColumnIndexOrThrow("id"));
                h.title = c.getString(c.getColumnIndexOrThrow("title"));
                h.content = c.getString(c.getColumnIndexOrThrow("content"));
                h.voiceLabel = c.getString(c.getColumnIndexOrThrow("voice_label"));
                h.online = c.getInt(c.getColumnIndexOrThrow("online")) == 1;
                h.wordCount = c.getInt(c.getColumnIndexOrThrow("word_count"));
                h.durationMs = c.getLong(c.getColumnIndexOrThrow("duration_ms"));
                h.createdAt = c.getLong(c.getColumnIndexOrThrow("created_at"));
                out.add(h);
            }
        }
        return out;
    }

    /** یک ردیف تاریخچه اضافه می‌کند و شناسهٔ آن را برمی‌گرداند تا بعداً تکمیل شود. */
    public long addHistory(String title, String content, String voiceLabel, boolean online, long durationMs) {
        ContentValues v = new ContentValues();
        v.put("title", autoTitle(title, content));
        v.put("content", content);
        v.put("voice_label", voiceLabel);
        v.put("online", online ? 1 : 0);
        v.put("word_count", Segmenter.countWords(content));
        v.put("duration_ms", durationMs);
        v.put("created_at", System.currentTimeMillis());
        return getWritableDatabase().insert("history", null, v);
    }

    /** تکمیل ردیف تاریخچه‌ای که در شروع خواندن ساخته شده (متن و مدت واقعی). */
    public void updateHistory(long id, String title, String content, long durationMs) {
        ContentValues v = new ContentValues();
        v.put("title", autoTitle(title, content));
        v.put("content", content);
        v.put("word_count", Segmenter.countWords(content));
        v.put("duration_ms", durationMs);
        getWritableDatabase().update("history", v, "id=?", new String[]{String.valueOf(id)});
    }

    public void deleteHistory(long id) {
        getWritableDatabase().delete("history", "id=?", new String[]{String.valueOf(id)});
    }

    public void clearHistory() {
        getWritableDatabase().delete("history", null, null);
    }

    // ------------------------------------------------------------------ helpers

    public static String autoTitle(String title, String content) {
        if (title != null && !title.trim().isEmpty()) return title.trim();
        String clean = content.replaceAll("\\s+", " ").trim();
        return clean.length() > 48 ? clean.substring(0, 48) + "…" : clean;
    }

    public static String snippet(String text, int max) {
        String clean = text.replaceAll("\\s+", " ").trim();
        return clean.length() > max ? clean.substring(0, max) + "…" : clean;
    }

    // ------------------------------------------------------------------ seed data

    private static final String[][] SEED_TEXTS = {
            {"غزل حافظ — غم مخور", "یوسف گم‌گشته بازآید به کنعان، غم مخور.\nکلبهٔ احزان شود روزی گلستان، غم مخور.\n\nای دل غم‌دیده حالت به شود، دل بد مکن.\nوین سر شوریده بازآید به سامان، غم مخور.\n\nگر بهار عمر باشد باز بر تخت چمن،\nچتر گل در سر کشی ای مرغ خوش‌خوان، غم مخور."},
            {"سعدی — بنی‌آدم", "بنی‌آدم اعضای یک پیکرند،\nکه در آفرینش ز یک گوهرند.\n\nچو عضوی به درد آورد روزگار،\nدگر عضوها را نماند قرار.\n\nتو کز محنت دیگران بی‌غمی،\nنشاید که نامت نهند آدمی."},
            {"جملهٔ آزمایشی تلفظ", "مرد عصبانی، گل سرخ را روی میز گذاشت و با صدایی آرام گفت: «حتی اگر کشتی غرق شود، مهر تو در دل من می‌ماند.»\nکرم کوچک، زیر برگ خوابیده بود؛ اما شکر در فنجان، هنوز حل نشده بود."},
            {"داستان کوتاه: چراغ کوچه", "هر شب، درست وقتی که آخرین مغازهٔ محله تعطیل می‌شد، پیرمردی با عصای چوبی از خانه بیرون می‌آمد. نه برای خرید، نه برای قدم زدن؛ فقط برای این‌که چراغ شکستهٔ سر کوچه را روشن کند.\n\nبچه‌ها فکر می‌کردند او عصبانی است، چون همیشه اخم داشت. اما یک شب، دختر کوچکی جرئت کرد و پرسید: «پدربزرگ، چرا هر شب این‌جا می‌آیی؟»\n\nپیرمرد لبخند زد و گفت: «سال‌ها پیش، کسی همین‌جا منتظر من ماند و من دیر رسیدم. حالا نمی‌خواهم هیچ‌کس در تاریکی منتظر بماند.»"},
            {"خبر فناوری", "پژوهشگران ایرانی از نسل تازه‌ای از دستیارهای صوتی رونمایی کردند که می‌تواند متن فارسی را با لحنی طبیعی و شمرده بخواند. به گفتهٔ مدیر این پروژه، مدل جدید در تلفظ واژه‌های دشوار، مانند «عصبانی» و «مشکل»، دقت قابل توجهی دارد.\n\nکارشناسان معتقدند این فناوری می‌تواند برای نابینایان، سالمندان و دانش‌آموزان بسیار سودمند باشد."},
            {"راهنمای شروع گویا", "به گویا خوش آمدید! این برنامه متن فارسی شما را با صدایی روان، شمرده و انسانی می‌خواند.\n\nمتن خود را بنویسید یا بچسبانید. سپس روی دکمهٔ سبز «اعراب‌گذاری خودکار» بزنید تا فتحه، کسره و ضمه به‌صورت خودکار روی واژه‌ها قرار بگیرد. بعد یکی از گوینده‌ها را انتخاب کنید و دکمهٔ پخش را فشار دهید."},
    };

    private static final String[][] SEED_DICTIONARY = {
            {"عصبانی", "عَصَبانی", "نه عُصبانی!"},
            {"کرم", "کِرم", "کِرم (جانور) — برای کرم پودر از کِرِم استفاده کنید"},
            {"مرد", "مَرد", "مَرد (انسان) در برابر مُرد (فوت کرد)"},
            {"گل", "گُل", "گُل در برابر گِل"},
            {"سر", "سَر", "سَر (عضو بدن) در برابر سِر (راز)"},
            {"ملک", "مِلک", "مِلک (دارایی) / مُلک (سرزمین) / مَلَک (فرشته)"},
            {"کشتی", "کَشتی", "کَشتی (شناور) در برابر کُشتی (ورزش)"},
            {"مهر", "مِهر", "مِهر (محبت) در برابر مُهر"},
            {"خرد", "خِرَد", "خِرَد (عقل) در برابر خُرد (ریز)"},
            {"شکر", "شِکَر", "شِکَر (قند) در برابر شُکر (سپاس)"},
            {"بعد", "بَعد", "بَعد (پس از) در برابر بُعد (اندازه)"},
            {"درست", "دُرُست", ""},
            {"مشکل", "مُشکِل", ""},
    };

    private static void seed(SQLiteDatabase db) {
        long now = System.currentTimeMillis();
        for (int i = 0; i < SEED_TEXTS.length; i++) {
            ContentValues v = new ContentValues();
            v.put("title", SEED_TEXTS[i][0]);
            v.put("content", SEED_TEXTS[i][1]);
            v.put("favorite", i < 2 ? 1 : 0);
            v.put("word_count", Segmenter.countWords(SEED_TEXTS[i][1]));
            v.put("updated_at", now - (SEED_TEXTS.length - i) * 86_400_000L);
            db.insert("texts", null, v);
        }
        for (String[] d : SEED_DICTIONARY) {
            ContentValues v = new ContentValues();
            v.put("word", d[0]);
            v.put("diacritized", d[1]);
            v.put("note", d[2]);
            v.put("updated_at", now);
            db.insert("dictionary", null, v);
        }
    }
}
