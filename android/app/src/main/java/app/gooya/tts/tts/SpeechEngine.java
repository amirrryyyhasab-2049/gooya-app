package app.gooya.tts.tts;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;
import android.util.LruCache;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import app.gooya.tts.tts.Personas.Persona;
import app.gooya.tts.tts.Personas.VoiceSettings;
import app.gooya.tts.tts.Segmenter.Segment;

/**
 * پخش قطعه‌به‌قطعهٔ متن با مکث‌های انسانی.
 *  - موتور آنلاین: هر قطعه با EdgeTts به MP3 تبدیل و با MediaPlayer پخش می‌شود (قطعه‌های بعدی پیش‌بارگذاری می‌شوند).
 *  - موتور دستگاه: TextToSpeech اندروید با سکوت‌های برنامه‌ریزی‌شده بین قطعه‌ها.
 * همهٔ رویدادهای Listener روی نخ اصلی فراخوانی می‌شوند.
 */
public final class SpeechEngine {

    public enum Status { IDLE, LOADING, PLAYING, PAUSED }

    public interface Listener {
        void onStatus(Status status, boolean online);
        void onSegment(int index, int total);
        void onNotice(String message);
        void onError(String message);
        void onDeviceVoiceMissing();
        void onComplete(boolean online, long elapsedMs);
    }

    private final Context context;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ExecutorService prefetcher = Executors.newFixedThreadPool(2);
    private final AtomicInteger generation = new AtomicInteger();
    private final LruCache<String, byte[]> cache = new LruCache<>(80);
    private final Set<String> inFlight = new HashSet<>();
    private final Object pauseLock = new Object();
    private final Object playerLock = new Object();

    private volatile boolean paused;
    private volatile Status status = Status.IDLE;
    private MediaPlayer player;

    private TextToSpeech tts;
    private volatile boolean ttsReady;
    private volatile boolean ttsPersian;
    private CountDownLatch ttsInit;
    private List<Segment> deviceSegments;
    private VoiceSettings deviceSettings;
    private int deviceGeneration;
    private int deviceIndex;
    private long deviceStart;

    public SpeechEngine(Context context, Listener listener) {
        this.context = context.getApplicationContext();
        this.listener = listener;
        initTts();
    }

    public Status getStatus() {
        return status;
    }

    public boolean hasDeviceVoice() {
        return ttsReady && ttsPersian;
    }

    // ---------------------------------------------------------------- public controls

    public void play(final List<Segment> segments, final VoiceSettings settings, final int startIndex) {
        stop();
        if (segments == null || segments.isEmpty()) return;
        final int gen = generation.incrementAndGet();
        final VoiceSettings copy = settings.copy();
        paused = false;
        if (copy.online) {
            worker.execute(() -> runOnline(gen, segments, copy, startIndex));
        } else {
            worker.execute(() -> runDevice(gen, segments, copy, startIndex));
        }
    }

    public void pause() {
        if (status != Status.PLAYING && status != Status.LOADING) return;
        paused = true;
        synchronized (playerLock) {
            try {
                if (player != null && player.isPlaying()) player.pause();
            } catch (IllegalStateException ignored) { }
        }
        if (tts != null && deviceSegments != null) {
            try { tts.stop(); } catch (Exception ignored) { }
        }
        setStatus(Status.PAUSED, currentOnline);
    }

    public void resume() {
        if (status != Status.PAUSED) return;
        paused = false;
        if (deviceSegments != null) {
            // موتور دستگاه قابلیت ادامه ندارد؛ از قطعهٔ جاری دوباره شروع می‌کنیم
            final List<Segment> segs = deviceSegments;
            final VoiceSettings s = deviceSettings;
            final int idx = deviceIndex;
            final int gen = generation.incrementAndGet();
            worker.execute(() -> runDevice(gen, segs, s, idx));
            return;
        }
        synchronized (playerLock) {
            try {
                if (player != null) player.start();
            } catch (IllegalStateException ignored) { }
        }
        setStatus(Status.PLAYING, currentOnline);
        synchronized (pauseLock) {
            pauseLock.notifyAll();
        }
    }

    public void stop() {
        generation.incrementAndGet();
        paused = false;
        synchronized (pauseLock) {
            pauseLock.notifyAll();
        }
        releasePlayer();
        deviceSegments = null;
        if (tts != null) {
            try { tts.stop(); } catch (Exception ignored) { }
        }
        if (status != Status.IDLE) setStatus(Status.IDLE, currentOnline);
    }

    public void release() {
        stop();
        worker.shutdownNow();
        prefetcher.shutdownNow();
        if (tts != null) {
            try { tts.shutdown(); } catch (Exception ignored) { }
            tts = null;
        }
    }

    /** باز کردن مستقیم: کل متن را به بایت‌های MP3 تبدیل می‌کند (برای ذخیره/اشتراک) */
    public static byte[] renderMp3(String text, VoiceSettings settings) throws IOException {
        Persona p = settings.persona();
        String spoken = Diacritizer.prepareForEngine(text);
        if (spoken.isEmpty()) throw new IOException("متن قابل‌خواندنی وجود ندارد.");
        return EdgeTts.synthesizeLong(spoken, p.neuralVoice,
                Personas.neuralRate(p, settings.rate), Personas.neuralPitch(p, settings.pitch), 45_000);
    }

    // ---------------------------------------------------------------- online engine

    private volatile boolean currentOnline = true;
    private volatile boolean deviceErrorNoticed = false;

    private String cacheKey(Segment seg, VoiceSettings s) {
        Persona p = s.persona();
        return p.neuralVoice + "|" + Personas.neuralRate(p, s.rate) + "|" + Personas.neuralPitch(p, s.pitch) + "|" + seg.text;
    }

    private byte[] fetch(Segment seg, VoiceSettings s) throws IOException {
        String key = cacheKey(seg, s);
        byte[] hit = cache.get(key);
        if (hit != null) return hit;
        Persona p = s.persona();
        byte[] data = EdgeTts.synthesize(Diacritizer.prepareForEngine(seg.text), p.neuralVoice,
                Personas.neuralRate(p, s.rate), Personas.neuralPitch(p, s.pitch), 30_000);
        cache.put(key, data);
        return data;
    }

    private void prefetch(final Segment seg, final VoiceSettings s) {
        if (Diacritizer.prepareForEngine(seg.text).isEmpty()) return;
        final String key = cacheKey(seg, s);
        synchronized (inFlight) {
            if (cache.get(key) != null || inFlight.contains(key)) return;
            inFlight.add(key);
        }
        prefetcher.execute(() -> {
            try {
                fetch(seg, s);
            } catch (IOException ignored) {
            } finally {
                synchronized (inFlight) {
                    inFlight.remove(key);
                }
            }
        });
    }

    private void runOnline(int gen, List<Segment> segments, VoiceSettings settings, int startIndex) {
        currentOnline = true;
        setStatus(Status.LOADING, true);
        long started = System.currentTimeMillis();
        int total = segments.size();

        int consecutiveFailures = 0;
        boolean skippedNoticeShown = false;
        for (int i = Math.max(0, startIndex); i < total; i++) {
            if (!alive(gen)) return;
            waitWhilePaused(gen);
            if (!alive(gen)) return;
            Segment seg = segments.get(i);
            postSegment(i, total);

            // قطعهٔ خالی یا فقط‌علامت: رد می‌شویم و بقیهٔ متن خوانده می‌شود
            if (Diacritizer.prepareForEngine(seg.text).isEmpty()) {
                sleepPause(Math.min(seg.pauseAfter, 250), gen);
                continue;
            }
            for (int j = i + 1; j <= i + 2 && j < total; j++) prefetch(segments.get(j), settings);

            byte[] mp3;
            try {
                mp3 = fetchWithRetry(seg, settings);
                consecutiveFailures = 0;
            } catch (IOException e) {
                if (!alive(gen)) return;
                String m = e.getMessage() == null ? "" : e.getMessage();
                boolean connectionProblem = m.contains("403") || m.contains("Unable to resolve host")
                        || m.contains("Failed to connect") || m.contains("timeout") || m.contains("Network")
                        || m.contains("زمان انتظار");
                consecutiveFailures++;
                if (!connectionProblem && consecutiveFailures < 3) {
                    // فقط همین قطعه مشکل دارد؛ ردش می‌کنیم و ادامه می‌دهیم
                    if (!skippedNoticeShown) {
                        skippedNoticeShown = true;
                        notice("یک بخش قابل‌خواندن نبود و رد شد.");
                    }
                    sleepPause(Math.min(seg.pauseAfter, 250), gen);
                    continue;
                }
                if (hasDeviceVoice()) {
                    notice("موتور آنلاین در دسترس نبود؛ ادامه با صدای دستگاه.");
                    runDevice(gen, segments, settings, i);
                } else {
                    error(friendly(e));
                    finishIdle();
                }
                return;
            }
            if (!alive(gen)) return;
            waitWhilePaused(gen);
            if (!alive(gen)) return;

            setStatus(Status.PLAYING, true);
            try {
                playBytes(mp3, gen, i);
            } catch (Exception e) {
                if (!alive(gen)) return;
                // فایل صوتی همین قطعه خراب بود؛ از آن عبور می‌کنیم
                cache.remove(cacheKey(seg, settings));
                if (!skippedNoticeShown) {
                    skippedNoticeShown = true;
                    notice("یک بخش پخش نشد و رد شد.");
                }
            }
            if (!alive(gen)) return;
            sleepPause(seg.pauseAfter, gen);
        }

        if (alive(gen)) {
            final long elapsed = System.currentTimeMillis() - started;
            finishIdle();
            main.post(() -> listener.onComplete(true, elapsed));
        }
    }

    private byte[] fetchWithRetry(Segment seg, VoiceSettings settings) throws IOException {
        IOException last = null;
        for (int attempt = 0; attempt < 2; attempt++) {
            try {
                return fetch(seg, settings);
            } catch (IOException e) {
                last = e;
            }
        }
        throw last;
    }

    private void playBytes(byte[] mp3, int gen, int index) throws IOException, InterruptedException {
        File file = new File(context.getCacheDir(), "seg-" + gen + "-" + index + ".mp3");
        try (FileOutputStream fos = new FileOutputStream(file)) {
            fos.write(mp3);
        }
        final CountDownLatch finished = new CountDownLatch(1);
        MediaPlayer mp = new MediaPlayer();
        mp.setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build());
        mp.setOnCompletionListener(p -> finished.countDown());
        mp.setOnErrorListener((p, what, extra) -> {
            finished.countDown();
            return true;
        });
        synchronized (playerLock) {
            releasePlayerLocked();
            player = mp;
        }
        try {
            mp.setDataSource(file.getAbsolutePath());
            mp.prepare();
            if (!alive(gen)) return;
            if (!paused) mp.start();
            while (!finished.await(150, TimeUnit.MILLISECONDS)) {
                if (!alive(gen)) return;
            }
        } finally {
            synchronized (playerLock) {
                if (player == mp) {
                    releasePlayerLocked();
                }
            }
            //noinspection ResultOfMethodCallIgnored
            file.delete();
        }
    }

    private void releasePlayer() {
        synchronized (playerLock) {
            releasePlayerLocked();
        }
    }

    private void releasePlayerLocked() {
        if (player != null) {
            try {
                player.stop();
            } catch (IllegalStateException ignored) { }
            try {
                player.release();
            } catch (Exception ignored) { }
            player = null;
        }
    }

    // ---------------------------------------------------------------- device engine (TextToSpeech)

    private void initTts() {
        ttsInit = new CountDownLatch(1);
        try {
            tts = new TextToSpeech(context, status -> {
                if (status == TextToSpeech.SUCCESS && tts != null) {
                    ttsReady = true;
                    int r = tts.isLanguageAvailable(new Locale("fa", "IR"));
                    if (r < TextToSpeech.LANG_AVAILABLE) r = tts.isLanguageAvailable(new Locale("fa"));
                    ttsPersian = r >= TextToSpeech.LANG_AVAILABLE;
                    tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                        @Override
                        public void onStart(String utteranceId) {
                            handleUtteranceStart(utteranceId);
                        }

                        @Override
                        public void onDone(String utteranceId) {
                            handleUtteranceDone(utteranceId);
                        }

                        @Override
                        @SuppressWarnings("deprecation")
                        public void onError(String utteranceId) {
                            handleUtteranceError(utteranceId);
                        }

                        @Override
                        public void onError(String utteranceId, int errorCode) {
                            handleUtteranceError(utteranceId);
                        }
                    });
                }
                ttsInit.countDown();
            });
        } catch (Exception e) {
            ttsInit.countDown();
        }
    }

    private void runDevice(int gen, List<Segment> segments, VoiceSettings settings, int startIndex) {
        currentOnline = false;
        setStatus(Status.LOADING, false);
        try {
            ttsInit.await(6, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            return;
        }
        if (!alive(gen)) return;
        if (!hasDeviceVoice()) {
            finishIdle();
            main.post(listener::onDeviceVoiceMissing);
            return;
        }

        Persona p = settings.persona();
        Locale fa = new Locale("fa", "IR");
        tts.setLanguage(fa);
        Voice voice = pickVoice(p);
        if (voice != null) {
            try { tts.setVoice(voice); } catch (Exception ignored) { }
        }
        tts.setSpeechRate(Personas.deviceRate(p, settings.rate));
        tts.setPitch(Personas.devicePitch(p, settings.pitch));

        deviceErrorNoticed = false;
        deviceSegments = segments;
        deviceSettings = settings;
        deviceGeneration = gen;
        deviceIndex = Math.max(0, startIndex);
        deviceStart = System.currentTimeMillis();

        int total = segments.size();
        boolean first = true;
        for (int i = deviceIndex; i < total; i++) {
            Segment seg = segments.get(i);
            String spoken = Diacritizer.prepareForEngine(seg.text);
            if (spoken.isEmpty()) continue; // قطعهٔ خالی یا فقط‌علامت
            Bundle params = new Bundle();
            params.putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1f);
            tts.speak(spoken, first ? TextToSpeech.QUEUE_FLUSH : TextToSpeech.QUEUE_ADD, params, "seg-" + gen + "-" + i);
            first = false;
            if (seg.pauseAfter > 0) {
                tts.playSilentUtterance(seg.pauseAfter, TextToSpeech.QUEUE_ADD, "pause-" + gen + "-" + i);
            }
        }
        tts.playSilentUtterance(1, TextToSpeech.QUEUE_ADD, "end-" + gen);
    }

    private Voice pickVoice(Persona p) {
        try {
            Set<Voice> voices = tts.getVoices();
            if (voices == null) return null;
            List<Voice> fa = new ArrayList<>();
            for (Voice v : voices) {
                if (v.getLocale() != null && "fa".equals(v.getLocale().getLanguage())) fa.add(v);
            }
            if (fa.isEmpty()) return null;
            Voice male = null, female = null;
            for (Voice v : fa) {
                String n = v.getName().toLowerCase(Locale.ROOT);
                if (n.contains("female") || n.contains("dilara") || n.contains("woman")) { if (female == null) female = v; }
                else if (n.contains("male") || n.contains("farid") || n.contains("man")) { if (male == null) male = v; }
            }
            if (p.female && female != null) return female;
            if (!p.female && male != null) return male;
            if (fa.size() >= 2) return fa.get(p.female ? 1 : 0);
            return fa.get(0);
        } catch (Exception e) {
            return null;
        }
    }

    private void handleUtteranceStart(String id) {
        if (id == null || !id.startsWith("seg-")) return;
        String[] parts = id.split("-");
        if (parts.length < 3) return;
        int gen = Integer.parseInt(parts[1]);
        int index = Integer.parseInt(parts[2]);
        if (gen != deviceGeneration || !alive(gen)) return;
        deviceIndex = index;
        setStatus(Status.PLAYING, false);
        postSegment(index, deviceSegments == null ? index + 1 : deviceSegments.size());
    }

    private void handleUtteranceDone(String id) {
        if (id == null || !id.startsWith("end-")) return;
        int gen = Integer.parseInt(id.substring(4));
        if (gen != deviceGeneration || !alive(gen)) return;
        final long elapsed = System.currentTimeMillis() - deviceStart;
        deviceSegments = null;
        finishIdle();
        main.post(() -> listener.onComplete(false, elapsed));
    }

    private void handleUtteranceError(String id) {
        if (id == null || !id.startsWith("seg-")) return;
        int gen = Integer.parseInt(id.split("-")[1]);
        if (gen != deviceGeneration || !alive(gen)) return;
        // خطای یک قطعه کل پخش را متوقف نمی‌کند؛ صف خودش سراغ قطعهٔ بعد می‌رود
        if (!deviceErrorNoticed) {
            deviceErrorNoticed = true;
            notice("یک بخش خوانده نشد و رد شد.");
        }
    }

    // ---------------------------------------------------------------- helpers

    private boolean alive(int gen) {
        return generation.get() == gen && !Thread.currentThread().isInterrupted();
    }

    private void waitWhilePaused(int gen) {
        synchronized (pauseLock) {
            while (paused && alive(gen)) {
                try {
                    pauseLock.wait(200);
                } catch (InterruptedException e) {
                    return;
                }
            }
        }
    }

    private void sleepPause(int ms, int gen) {
        long end = System.currentTimeMillis() + ms;
        while (alive(gen)) {
            if (paused) {
                waitWhilePaused(gen);
                end = System.currentTimeMillis() + ms;
                continue;
            }
            long left = end - System.currentTimeMillis();
            if (left <= 0) return;
            try {
                Thread.sleep(Math.min(left, 60));
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    private static String friendly(IOException e) {
        String m = e.getMessage() == null ? "" : e.getMessage();
        if (m.contains("Unable to resolve host") || m.contains("Failed to connect") || m.contains("timeout") || m.contains("Network")) {
            return "اتصال اینترنت برقرار نیست. برای صدای نیورال به اینترنت نیاز است.";
        }
        if (m.contains("403")) {
            return "سرویس صدای نیورال دسترسی را رد کرد (۴۰۳). ساعت و تاریخ گوشی را روی «خودکار» بگذار؛ اگر در منطقه‌ای هستی که سرویس مایکروسافت محدود است، از VPN استفاده کن یا در تنظیمات «موتور دستگاه» را انتخاب کن.";
        }
        return "دریافت صدا ناموفق بود: " + m;
    }

    private void finishIdle() {
        setStatus(Status.IDLE, currentOnline);
    }

    private void setStatus(final Status s, final boolean online) {
        status = s;
        main.post(() -> listener.onStatus(s, online));
    }

    private void postSegment(final int index, final int total) {
        main.post(() -> listener.onSegment(index, total));
    }

    private void notice(final String message) {
        main.post(() -> listener.onNotice(message));
    }

    private void error(final String message) {
        main.post(() -> listener.onError(message));
    }
}
