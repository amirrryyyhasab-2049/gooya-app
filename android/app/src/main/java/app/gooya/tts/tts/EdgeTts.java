package app.gooya.tts.tts;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import android.util.Log;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;
import okio.ByteString;

/**
 * کلاینت موتور گفتار نیورال (همان سرویسی که مرورگر Edge برای «خواندن با صدای بلند» استفاده می‌کند).
 * خروجی: بایت‌های MP3 (24kHz, 48kbps, mono). بدون نیاز به کلید یا سرور واسط.
 */
public final class EdgeTts {

    private static final String TAG = "EdgeTts";
    private static final String TOKEN = "6A5AA1D4EAFF4E9FB37E23D68491D6F4";
    private static final String WSS_URL = "wss://speech.platform.bing.com/consumer/speech/synthesize/readaloud/edge/v1";
    private static final String CHROMIUM_VERSION = "143.0.3650.96";
    private static final String USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0.0.0 Safari/537.36 Edg/143.0.0.0";
    // Origin پیش‌فرض که معمولاً سرور می‌پذیرد
    private static final String ORIGIN_PRIMARY = "https://www.bing.com";
    private static final String ORIGIN_ALT = "https://bing.com";
    private static final String OUTPUT_FORMAT = "audio-24khz-48kbitrate-mono-mp3";
    private static final int CHUNK_CHARS = 1000;
    private static final Pattern CHUNK_SENTENCE = Pattern.compile("[^.!?؟…\\n]+(?:[.!?؟…]+|\\n+|$)");

    private static volatile OkHttpClient client;

    private EdgeTts() {}

    private static OkHttpClient client() {
        if (client == null) {
            synchronized (EdgeTts.class) {
                if (client == null) {
                    client = new OkHttpClient.Builder()
                            .connectTimeout(15, TimeUnit.SECONDS)
                            .readTimeout(60, TimeUnit.SECONDS)
                            .pingInterval(20, TimeUnit.SECONDS)
                            .build();
                }
            }
        }
        return client;
    }

    static String secMsGec() {
        long ticks = System.currentTimeMillis() / 1000L + 11644473600L;
        ticks -= ticks % 300;
        long windowsTicks = ticks * 10_000_000L;
        String input = windowsTicks + TOKEN;
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(input.getBytes(StandardCharsets.US_ASCII));
            StringBuilder sb = new StringBuilder(64);
            for (byte b : hash) sb.append(String.format("%02X", b));
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String uuid() {
        return UUID.randomUUID().toString().replace("-", "");
    }

    public static String escapeXml(String text) {
        StringBuilder sb = new StringBuilder(text.length() + 16);
        for (char c : text.toCharArray()) {
            switch (c) {
                case '&': sb.append("&amp;"); break;
                case '<': sb.append("&lt;"); break;
                case '>': sb.append("&gt;"); break;
                case '"': sb.append("&quot;"); break;
                case '\'': sb.append("&apos;"); break;
                default: sb.append(c);
            }
        }
        return sb.toString();
    }

    private static String ssml(String text, String voice, String rate, String pitch) {
        return "<speak version=\"1.0\" xmlns=\"http://www.w3.org/2001/10/synthesis\" xmlns:mstts=\"https://www.w3.org/2001/mstts\" xml:lang=\"fa-IR\">"
                + "<voice name=\"" + voice + "\">"
                + "<prosody pitch=\"" + pitch + "\" rate=\"" + rate + "\" volume=\"100\">"
                + escapeXml(text)
                + "</prosody></voice></speak>";
    }

    /** یک قطعهٔ متن (حداکثر حدود ۱۰۰۰ نویسه) را به MP3 تبدیل می‌کند. */
    public static byte[] synthesize(String text, String voice, String rate, String pitch, long timeoutMs) throws IOException {
        final String requestId = uuid();
        String url = WSS_URL + "?TrustedClientToken=" + TOKEN + "&Sec-MS-GEC=" + secMsGec()
                + "&Sec-MS-GEC-Version=1-" + CHROMIUM_VERSION + "&ConnectionId=" + uuid();

        Log.d(TAG, "EdgeTts synthesize url=" + url);

        // آماده‌سازی انواع درخواست برای تلاش پشت‌سرهم (fallbacks)
        List<Request> candidates = new ArrayList<>();

        Request.Builder base = new Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Pragma", "no-cache")
                .header("Cache-Control", "no-cache")
                .header("Accept-Language", "en-US,en;q=0.9");

        // 1: Origin primary + Sec-WebSocket-Protocol
        candidates.add(base
                .header("Origin", ORIGIN_PRIMARY)
                .header("Referer", "https://www.bing.com/")
                .header("Sec-WebSocket-Protocol", "ms-edge-speech")
                .build());

        // 2: Origin primary, no Sec-WebSocket-Protocol
        candidates.add(base
                .header("Origin", ORIGIN_PRIMARY)
                .header("Referer", "https://www.bing.com/")
                .removeHeader("Sec-WebSocket-Protocol")
                .build());

        // 3: Origin alt, no Sec-WebSocket-Protocol
        candidates.add(base
                .header("Origin", ORIGIN_ALT)
                .header("Referer", "https://bing.com/")
                .removeHeader("Sec-WebSocket-Protocol")
                .build());

        IOException lastException = null;
        for (int attempt = 0; attempt < candidates.size(); attempt++) {
            Request request = candidates.get(attempt);
            Log.d(TAG, "Attempt " + (attempt + 1) + " connecting with Origin=" + request.header("Origin")
                    + " Sec-WebSocket-Protocol=" + request.header("Sec-WebSocket-Protocol"));

            final ByteArrayOutputStream audio = new ByteArrayOutputStream(64 * 1024);
            final CountDownLatch done = new CountDownLatch(1);
            final AtomicBoolean turnEnded = new AtomicBoolean(false);
            final AtomicReference<String> failure = new AtomicReference<>();

            final String config = "Content-Type:application/json; charset=utf-8\r\nPath:speech.config\r\n\r\n"
                    + "{\"context\":{\"synthesis\":{\"audio\":{\"metadataoptions\":{\"sentenceBoundaryEnabled\":\"false\",\"wordBoundaryEnabled\":\"false\"},\"outputFormat\":\"" + OUTPUT_FORMAT + "\"} }} }";
            final String body = "X-RequestId:" + requestId + "\r\nContent-Type:application/ssml+xml\r\nPath:ssml\r\n\r\n" + ssml(text, voice, rate, pitch);

            WebSocket ws = client().newWebSocket(request, new WebSocketListener() {
                @Override
                public void onOpen(WebSocket webSocket, Response response) {
                    Log.d(TAG, "WebSocket open (attempt " + (attempt + 1) + ") response=" + (response != null ? response.code() : -1));
                    webSocket.send(config);
                    webSocket.send(body);
                }

                @Override
                public void onMessage(WebSocket webSocket, String message) {
                    if (message.contains("Path:turn.end")) {
                        turnEnded.set(true);
                        done.countDown();
                        webSocket.close(1000, null);
                    }
                }

                @Override
                public void onMessage(WebSocket webSocket, ByteString bytes) {
                    if (bytes.size() < 2) return;
                    int headerLength = ((bytes.getByte(0) & 0xFF) << 8) | (bytes.getByte(1) & 0xFF);
                    if (2 + headerLength > bytes.size()) return;
                    String header = bytes.substring(2, 2 + headerLength).utf8();
                    if (header.contains("Path:audio")) {
                        byte[] data = bytes.substring(2 + headerLength).toByteArray();
                        synchronized (audio) {
                            try {
                                audio.write(data, 0, data.length);
                            } catch (IOException e) {
                                // ignore write errors here
                            }
                        }
                    }
                }

                @Override
                public void onClosing(WebSocket webSocket, int code, String reason) {
                    webSocket.close(1000, null);
                }

                @Override
                public void onClosed(WebSocket webSocket, int code, String reason) {
                    done.countDown();
                }

                @Override
                public void onFailure(WebSocket webSocket, Throwable t, Response response) {
                    if (!turnEnded.get()) {
                        String msg = t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
                        if (response != null) {
                            msg = "HTTP " + response.code() + " — " + msg;
                            try {
                                String headers = response.headers().toString();
                                msg += "\nHeaders:\n" + headers;
                                if (response.body() != null) {
                                    String bodyStr = response.body().string();
                                    msg += "\nBody:\n" + bodyStr;
                                }
                            } catch (Exception ex) {
                                // ignore
                            }
                        }
                        Log.e(TAG, "WebSocket failure (attempt " + (attempt + 1) + "): " + msg, t);
                        failure.set(msg);
                    }
                    done.countDown();
                }
            });

            try {
                // تقسیم timeout بین تلاش‌ها تا کل زمان بیش از timeoutMs نشود
                long perAttemptTimeout = Math.max(2000, timeoutMs / candidates.size());
                if (!done.await(perAttemptTimeout, TimeUnit.MILLISECONDS)) {
                    ws.cancel();
                    lastException = new IOException("Timeout waiting for response (attempt " + (attempt + 1) + ")");
                    Log.w(TAG, lastException.getMessage());
                } else if (failure.get() != null) {
                    lastException = new IOException(failure.get());
                    Log.w(TAG, "Attempt " + (attempt + 1) + " failed: " + lastException.getMessage());
                } else if (!turnEnded.get()) {
                    lastException = new IOException("Connection closed before completion (attempt " + (attempt + 1) + ")");
                    Log.w(TAG, lastException.getMessage());
                } else {
                    // موفقیت
                    synchronized (audio) {
                        if (audio.size() == 0) {
                            lastException = new IOException("Engine returned no audio (attempt " + (attempt + 1) + ")");
                            Log.w(TAG, lastException.getMessage());
                        } else {
                            return audio.toByteArray();
                        }
                    }
                }
            } catch (InterruptedException e) {
                ws.cancel();
                Thread.currentThread().interrupt();
                throw new IOException("interrupted");
            }

            // اگر این تلاش با کد 403 خاصی شکست خورده بود، ادامه می‌دهیم تا fallback بعدی را امتحان کنیم
            if (lastException != null) {
                Log.i(TAG, "Attempt " + (attempt + 1) + " finished with error: " + lastException.getMessage());
            }
        }

        // اگر به این‌جا رسیدیم همه تلاش‌ها شکست خورد
        throw new IOException("Edge TTS failed: " + (lastException != null ? lastException.getMessage() : "unknown reason"));
    }

    /** متن بلند را قطعه‌قطعه تبدیل می‌کند و MP3 یکپارچه برمی‌گرداند (برای ذخیرهٔ فایل). */
    public static byte[] synthesizeLong(String text, String voice, String rate, String pitch, long timeoutPerChunkMs) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (String chunk : chunk(text)) {
            IOException last = null;
            for (int attempt = 0; attempt < 2; attempt++) {
                try {
                    byte[] part = synthesize(chunk, voice, rate, pitch, timeoutPerChunkMs);
                    out.write(part, 0, part.length);
                    last = null;
                    break;
                } catch (IOException e) {
                    last = e;
                }
            }
            if (last != null) throw last;
        }
        return out.toByteArray();
    }

    static List<String> chunk(String text) {
        List<String> chunks = new ArrayList<>();
        if (text.length() <= CHUNK_CHARS) {
            chunks.add(text);
            return chunks;
        }
        Matcher m = CHUNK_SENTENCE.matcher(text);
        StringBuilder buffer = new StringBuilder();
        while (m.find()) {
            String sentence = m.group();
            if (buffer.length() + sentence.length() > CHUNK_CHARS && buffer.toString().trim().length() > 0) {
                chunks.add(buffer.toString().trim());
                buffer.setLength(0);
            }
            buffer.append(sentence);
        }
        if (buffer.toString().trim().length() > 0) chunks.add(buffer.toString().trim());

        List<String> result = new ArrayList<>();
        for (String c : chunks) {
            if (c.length() <= CHUNK_CHARS * 1.5) {
                result.add(c);
            } else {
                for (int i = 0; i < c.length(); i += CHUNK_CHARS) result.add(c.substring(i, Math.min(c.length(), i + CHUNK_CHARS)));
            }
        }
        return result;
    }
}
