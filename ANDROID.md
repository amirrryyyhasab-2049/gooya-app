# اپ اندروید «گویا» (جاوا)

پوشهٔ `android/` یک پروژهٔ کامل و بومی اندروید با **جاوا** است که مستقل از سرور Next.js کار می‌کند:

- 🎙️ موتور نیورال آنلاین (فرید / دیلارا) مستقیماً از خود گوشی — بدون سرور واسط، بدون کلید
- 📱 موتور «صدای دستگاه» (آفلاین) اگر موتور گفتار فارسی روی گوشی نصب باشد
- ◌َ اعراب‌گذاری خودکار (واژه‌نامهٔ ۹۴۰ واژه‌ای + صرف ۶۷ فعل + پسوندها + واژه‌نامهٔ شخصی)
- ⏸️ قطعه‌بندی جمله‌به‌جمله با مکث‌های انسانی (نقطه، ویرگول، مصراع، پاراگراف)
- 🎚️ ۸ گوینده با سرعت، زیر و بمی و مکث قابل تنظیم
- 📝 متن‌های من، 🔤 واژه‌نامهٔ تلفظ، 🕘 تاریخچه (SQLite محلی) و 💾 ذخیره/اشتراک MP3

## نصب فایل آماده (بدون هیچ ابزاری)

فایل ساخته‌شده: **`public/downloads/gooya.apk`**
(وقتی وب‌اپ در حال اجراست از آدرس `/downloads/gooya.apk` یا صفحهٔ «نصب روی موبایل» قابل دانلود است.)

۱. فایل را به گوشی منتقل کنید (دانلود مستقیم، تلگرام، کابل…).
۲. روی آن بزنید؛ اگر پرسید، «نصب از منابع ناشناس» را برای همان برنامه اجازه دهید.
۳. نصب کنید. آیکون «گویا» روی صفحهٔ اصلی ظاهر می‌شود.

## ساخت دوبارهٔ APK (بعد از تغییر کد)

### روش ۱: Android Studio
۱. [Android Studio](https://developer.android.com/studio) را نصب کنید.
۲. **Open** → پوشهٔ `android/` را انتخاب کنید و صبر کنید تا Gradle Sync تمام شود (بار اول چند دقیقه).
۳. منوی **Build → Build Bundle(s) / APK(s) → Build APK(s)**.
۴. خروجی: `android/app/build/outputs/apk/debug/app-debug.apk`

### روش ۲: خط فرمان (JDK 17 + Android SDK)
```bash
cd android
./gradlew assembleDebug        # ویندوز: gradlew.bat assembleDebug
# خروجی: app/build/outputs/apk/debug/app-debug.apk
```
اگر Android SDK در مسیر پیش‌فرض نیست، فایل `android/local.properties` را با `sdk.dir=/path/to/sdk` بسازید.

### روش ۳: ساخت در ابر با GitHub Actions (بدون نصب چیزی)
پروژه را روی یک مخزن GitHub (حتی خصوصی) push کنید؛ گردش‌کار `.github/workflows/android-apk.yml` خودکار اجرا می‌شود و فایل APK در بخش **Actions → آخرین اجرا → Artifacts** قابل دانلود است.

## ساختار کد
```
android/app/src/main/java/app/gooya/tts/
  MainActivity.java        منوی کشویی + ناوبری بین صفحه‌ها
  StudioFragment.java      استودیو: ویرایشگر، اعراب‌گذاری، گوینده‌ها، پخش‌کننده، نمای خواندن، خروجی MP3
  TextsFragment.java       متن‌های ذخیره‌شده (CRUD)
  DictionaryFragment.java  واژه‌نامهٔ تلفظ (CRUD + صفحه‌کلید اعراب)
  HistoryFragment.java     تاریخچهٔ پخش
  HelpFragment.java        راهنما و وضعیت موتور گفتار دستگاه
  DiacriticBar.java        دکمه‌های درج فتحه/کسره/ضمه/…
  Prefs.java               تنظیمات کاربر
  data/DbHelper.java       SQLite + داده‌های نمونه
  tts/EdgeTts.java         کلاینت WebSocket موتور نیورال (OkHttp)
  tts/SpeechEngine.java    پخش قطعه‌به‌قطعه با مکث؛ MediaPlayer یا TextToSpeech
  tts/Diacritizer.java     اعراب‌گذار قاعده‌مند
  tts/Segmenter.java       قطعه‌بندی و زمان‌بندی مکث‌ها
  tts/Personas.java        ۸ گوینده و تبدیل تنظیمات به پارامترهای موتور
  tts/Lexicon.java         بارگذاری واژه‌نامه (res/raw/lexicon.txt) و جدول فعل‌ها
```
واژه‌نامهٔ `res/raw/lexicon.txt` و جدول فعل‌ها از همان منبع نسخهٔ وب (`src/lib/tts/lexicon.ts`) تولید شده‌اند تا هر دو نسخه یکسان تلفظ کنند.

## نکته دربارهٔ صدای آفلاین
موتور گفتار گوگل روی اندروید **زبان فارسی ندارد**؛ بنابراین حالت «صدای دستگاه» فقط وقتی کار می‌کند که یک موتور گفتار فارسی نصب و در تنظیمات گوشی انتخاب شده باشد. حالت پیش‌فرض اپ، موتور نیورال آنلاین است که همیشه با کیفیت بالا کار می‌کند.
