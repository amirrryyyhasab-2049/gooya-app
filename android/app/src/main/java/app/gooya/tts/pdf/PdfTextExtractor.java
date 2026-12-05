package app.gooya.tts.pdf;

import com.tom_roush.pdfbox.io.MemoryUsageSetting;
import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException;
import com.tom_roush.pdfbox.text.PDFTextStripper;
import com.tom_roush.pdfbox.text.TextPosition;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * استخراج متن PDF با PDFBox (جاوا). هیچ وابستگی‌ای به رابط کاربری اندروید ندارد.
 * متن هر صفحه بلافاصله در فایل خروجی نوشته می‌شود تا حافظه با بزرگ شدن فایل بزرگ نشود.
 */
public final class PdfTextExtractor {

    private PdfTextExtractor() { }

    public enum Status { OK, CANCELLED, ENCRYPTED, NO_TEXT, CORRUPT, MEMORY, ERROR }

    public static final class Result {
        public final Status status;
        public final int pages;
        public final int words;
        public final String message;

        Result(Status status, int pages, int words, String message) {
            this.status = status;
            this.pages = pages;
            this.words = words;
            this.message = message;
        }
    }

    public interface Progress {
        void onPage(int done, int total);
    }

    /** متن PDF را صفحه‌به‌صفحه در out (UTF-8) می‌نویسد. cancel و progress می‌توانند null باشند. */
    public static Result extract(File pdf, File out, AtomicBoolean cancel, Progress progress) {
        int done = 0;
        int words = 0;
        PDDocument doc = null;
        try {
            if (cancelled(cancel)) return new Result(Status.CANCELLED, 0, 0, "");
            try {
                // با رمز خالی باز می‌شود؛ حالت فایل موقت مصرف حافظه را برای فایل‌های بزرگ پایین نگه می‌دارد
                doc = PDDocument.load(pdf, "", MemoryUsageSetting.setupTempFileOnly());
            } catch (InvalidPasswordException e) {
                return new Result(Status.ENCRYPTED, 0, 0, "password");
            }
            if (doc.isEncrypted() && !doc.getCurrentAccessPermission().canExtractContent()) {
                return new Result(Status.ENCRYPTED, 0, 0, "no extract permission");
            }
            final int total = doc.getNumberOfPages();
            if (total == 0) return new Result(Status.CORRUPT, 0, 0, "no pages");
            if (progress != null) progress.onPage(0, total);

            LineCollector stripper = new LineCollector();
            boolean hasText = false;
            try (Writer w = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(out), StandardCharsets.UTF_8), 64 * 1024)) {
                for (int page = 1; page <= total; page++) {
                    if (cancelled(cancel)) return new Result(Status.CANCELLED, done, words, "");
                    String text;
                    try {
                        stripper.setStartPage(page);
                        stripper.setEndPage(page);
                        stripper.reset();
                        stripper.getText(doc);
                        text = PdfTextOrder.clean(stripper.pageText());
                    } catch (OutOfMemoryError e) {
                        throw e;
                    } catch (Exception e) {
                        // استخراج ناقص هرگز موفقیت حساب نمی‌شود
                        return new Result(Status.ERROR, done, words, "page " + page + ": " + e);
                    }
                    if (!text.isEmpty()) {
                        if (hasText) w.write("\n\n");
                        w.write(text);
                        hasText = true;
                        words += countWords(text);
                    }
                    done = page;
                    if (progress != null) progress.onPage(done, total);
                }
            }
            if (cancelled(cancel)) return new Result(Status.CANCELLED, done, words, "");
            if (!hasText) return new Result(Status.NO_TEXT, done, 0, "");
            return new Result(Status.OK, done, words, "");
        } catch (OutOfMemoryError e) {
            return new Result(Status.MEMORY, done, words, "oom");
        } catch (IOException e) {
            String m = String.valueOf(e.getMessage());
            boolean encrypted = m.toLowerCase().contains("password") || m.toLowerCase().contains("encrypt");
            return new Result(encrypted ? Status.ENCRYPTED : Status.CORRUPT, done, words, m);
        } catch (Exception e) {
            return new Result(Status.ERROR, done, words, String.valueOf(e));
        } finally {
            if (doc != null) {
                try {
                    doc.close(); // فایل موقت PDFBox هم همین‌جا پاک می‌شود
                } catch (IOException ignored) {
                }
            }
        }
    }

    private static boolean cancelled(AtomicBoolean c) {
        return c != null && c.get();
    }

    static int countWords(String text) {
        int count = 0;
        boolean in = false;
        for (int i = 0; i < text.length(); i++) {
            boolean ws = Character.isWhitespace(text.charAt(i));
            if (!ws && !in) count++;
            in = !ws;
        }
        return count;
    }

    /**
     * PDFTextStripper که خودش متن را نمی‌نویسد؛ حرف‌های هر خط را (با مختصات) جمع می‌کند و
     * ترتیب منطقی خط را PdfTextOrder می‌سازد.
     */
    private static final class LineCollector extends PDFTextStripper {
        private final List<List<PdfTextOrder.Glyph>> lines = new ArrayList<>();
        private final List<PdfTextOrder.Glyph> line = new ArrayList<>();
        /** ‏true = پیش از این خط، خط خالی (پایان بند) آمده است */
        private final List<Boolean> breakBefore = new ArrayList<>();
        private boolean pendingBreak;

        LineCollector() throws IOException {
            super();
        }

        void reset() {
            lines.clear();
            line.clear();
            breakBefore.clear();
            pendingBreak = false;
        }

        /** متن صفحه؛ جهت غالب صفحه (فارسی یا لاتین) به همهٔ خط‌ها کمک می‌کند */
        String pageText() {
            flushLine();
            long r = 0, latin = 0;
            for (List<PdfTextOrder.Glyph> l : lines) {
                int[] c = PdfTextOrder.countScripts(l);
                r += c[0];
                latin += c[1];
            }
            boolean pageRtl = r > 0 && r >= latin;
            StringBuilder page = new StringBuilder();
            for (int i = 0; i < lines.size(); i++) {
                if (i > 0) page.append(breakBefore.get(i) ? "\n\n" : "\n");
                page.append(PdfTextOrder.lineToLogical(lines.get(i), pageRtl));
            }
            return page.toString();
        }

        @Override
        protected void writeString(String text, List<TextPosition> positions) {
            for (TextPosition tp : positions) {
                float space = tp.getWidthOfSpace();
                if (!(space > 0f)) space = 0.25f * tp.getFontSizeInPt();
                float x = tp.getXDirAdj();
                line.add(new PdfTextOrder.Glyph(tp.getUnicode(), x, x + tp.getWidthDirAdj(), space, tp.getFontSizeInPt()));
            }
        }

        @Override
        protected void writeWordSeparator() {
            // فاصله‌ها را خودمان از روی مختصات می‌گذاریم
        }

        @Override
        protected void writeLineSeparator() {
            flushLine();
        }

        @Override
        protected void writeParagraphSeparator() {
            flushLine();
            pendingBreak = true;
        }

        private void flushLine() {
            if (line.isEmpty()) return;
            lines.add(new ArrayList<>(line));
            breakBefore.add(pendingBreak);
            pendingBreak = false;
            line.clear();
        }
    }
}
