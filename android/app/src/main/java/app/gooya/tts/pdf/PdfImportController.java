package app.gooya.tts.pdf;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Dialog;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.progressindicator.LinearProgressIndicator;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

import app.gooya.tts.R;
import app.gooya.tts.tts.Segmenter;

/**
 * جریان کامل «وارد کردن PDF» در استودیو گفتار:
 * انتخاب فایل ← انتخاب نوع ← پنجرهٔ پیشرفت ← (تأیید فایل بزرگ / جایگزینی) ← انتقال یک‌باره به ویرایشگر.
 * با نابود شدن نمای Fragment همه‌چیز لغو و پاک می‌شود تا Callbackِ منسوخ و نشتی نماند.
 */
public final class PdfImportController {

    private static final String TAG = "PdfImport";
    private static final int BIG_WORDS = 100_000;
    private static final long SUCCESS_MS = 2800;

    private final Fragment fragment;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ActivityResultLauncher<String[]> picker;

    private EditText editText;
    private PdfExtractor.Job job;
    private Dialog modeDialog, progressDialog, confirmDialog, successDialog;
    private ObjectAnimator ringAnim;
    private ValueAnimator glowAnim;
    private LinearProgressIndicator bar;
    private TextView percentView, pagesView;
    private Runnable successDismiss;
    /** هر بار که جریان جدید شروع یا لغو می‌شود زیاد می‌شود؛ نتیجه‌های قدیمی نادیده گرفته می‌شوند */
    private int generation;
    private File pendingTextFile;

    /** باید هنگام ساخت Fragment (پیش از STARTED) ساخته شود */
    public PdfImportController(@NonNull Fragment fragment) {
        this.fragment = fragment;
        this.picker = fragment.registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
            if (uri != null) showModeDialog(uri); // لغو انتخاب = هیچ تغییری
        });
    }

    public void bind(@NonNull EditText editText) {
        this.editText = editText;
    }

    public void pickPdf() {
        picker.launch(new String[]{"application/pdf"});
    }

    /** هنگام onDestroyView */
    public void release() {
        generation++;
        if (job != null) {
            job.cancel();
            job = null;
        }
        dismissAll();
        deletePending();
        main.removeCallbacksAndMessages(null);
        editText = null;
    }

    // ------------------------------------------------------------------ پنجره‌ها

    private void showModeDialog(Uri uri) {
        if (!alive()) return;
        View v = fragment.getLayoutInflater().inflate(R.layout.dialog_pdf_mode, null);
        modeDialog = new MaterialAlertDialogBuilder(fragment.requireContext()).setView(v).create();
        v.findViewById(R.id.btn_close).setOnClickListener(x -> modeDialog.dismiss());
        v.findViewById(R.id.opt_simple).setOnClickListener(x -> {
            modeDialog.dismiss();
            startExtraction(uri);
        });
        View.OnClickListener soon = x -> toast(fragment.getString(R.string.pdf_coming_soon), true);
        v.findViewById(R.id.opt_advanced).setOnClickListener(soon);
        v.findViewById(R.id.opt_interactive).setOnClickListener(soon);
        modeDialog.show();
    }

    private void startExtraction(Uri uri) {
        if (!alive()) return;
        final int gen = ++generation;
        showProgressDialog();
        job = PdfExtractor.start(fragment.requireContext(), uri, new PdfExtractor.Listener() {
            @Override
            public void onProgress(int done, int total) {
                if (gen != generation) return;
                updateProgress(done, total);
            }

            @Override
            public void onResult(PdfExtractor.Result result) {
                if (gen != generation || !alive()) {
                    if (result.textFile != null) //noinspection ResultOfMethodCallIgnored
                        result.textFile.delete();
                    return;
                }
                job = null;
                dismiss(progressDialog);
                stopProgressAnimations();
                handleResult(result);
            }
        });
        updateProgress(0, 0);
    }

    private void showProgressDialog() {
        View v = fragment.getLayoutInflater().inflate(R.layout.dialog_pdf_progress, null);
        bar = v.findViewById(R.id.bar);
        percentView = v.findViewById(R.id.percent);
        pagesView = v.findViewById(R.id.pages);
        progressDialog = new MaterialAlertDialogBuilder(fragment.requireContext()).setView(v).create();
        progressDialog.setCanceledOnTouchOutside(false);
        // دکمهٔ برگشت، ×، و «انصراف» همگی لغو واقعی‌اند (بدون پنجرهٔ تأیید)
        progressDialog.setOnCancelListener(d -> cancelExtraction());
        v.findViewById(R.id.btn_close).setOnClickListener(x -> cancelExtraction());
        v.findViewById(R.id.btn_cancel).setOnClickListener(x -> cancelExtraction());

        View ring = v.findViewById(R.id.ring);
        ringAnim = ObjectAnimator.ofFloat(ring, View.ROTATION, 0f, 360f);
        ringAnim.setDuration(2600);
        ringAnim.setInterpolator(new LinearInterpolator());
        ringAnim.setRepeatCount(ValueAnimator.INFINITE);
        ringAnim.start();
        View glow = v.findViewById(R.id.glow);
        glowAnim = ValueAnimator.ofFloat(0.55f, 1f);
        glowAnim.setDuration(1400);
        glowAnim.setRepeatMode(ValueAnimator.REVERSE);
        glowAnim.setRepeatCount(ValueAnimator.INFINITE);
        glowAnim.addUpdateListener(a -> glow.setAlpha((float) a.getAnimatedValue()));
        glowAnim.start();
        progressDialog.show();
    }

    /** پیشرفت واقعی: صفحه‌های پردازش‌شده / کل صفحه‌ها (۱۰۰٪ فقط وقتی همه تمام شده باشند) */
    private void updateProgress(int done, int total) {
        if (bar == null) return;
        int percent = total > 0 ? (int) Math.min(100L, (done * 100L) / total) : 0;
        bar.setProgressCompat(percent, true);
        percentView.setText(String.format(Locale.US, "%s٪", Segmenter.faNum(percent)));
        pagesView.setText(total > 0
                ? fragment.getString(R.string.pdf_pages_fmt, Segmenter.faNum(done), Segmenter.faNum(total))
                : "");
    }

    private void stopProgressAnimations() {
        if (ringAnim != null) ringAnim.cancel();
        if (glowAnim != null) glowAnim.cancel();
        ringAnim = null;
        glowAnim = null;
        bar = null;
        percentView = null;
        pagesView = null;
    }

    private void cancelExtraction() {
        generation++;
        if (job != null) {
            job.cancel(); // پردازش پس‌زمینه متوقف و فایل‌های موقت توسط خود کار پاک می‌شوند
            job = null;
        }
        dismiss(progressDialog);
        stopProgressAnimations();
        toast(fragment.getString(R.string.pdf_cancelled), false);
    }

    // ------------------------------------------------------------------ نتیجه

    private void handleResult(PdfExtractor.Result r) {
        switch (r.status) {
            case OK:
                pendingTextFile = r.textFile;
                if (r.words > BIG_WORDS) showBigConfirm();
                else transfer();
                break;
            case CANCELLED:
                toast(fragment.getString(R.string.pdf_cancelled), false);
                break;
            case NO_TEXT:
                showError(R.string.pdf_error_no_text);
                break;
            case ENCRYPTED:
                showError(R.string.pdf_error_encrypted);
                break;
            case MEMORY:
                showError(R.string.pdf_error_memory);
                break;
            default:
                showError(R.string.pdf_error_generic);
        }
    }

    private void showBigConfirm() {
        View v = fragment.getLayoutInflater().inflate(R.layout.dialog_pdf_confirm, null);
        confirmDialog = new MaterialAlertDialogBuilder(fragment.requireContext()).setView(v).create();
        confirmDialog.setCanceledOnTouchOutside(false);
        confirmDialog.setOnCancelListener(d -> deletePending());
        v.findViewById(R.id.btn_yes).setOnClickListener(x -> {
            confirmDialog.dismiss();
            transfer();
        });
        v.findViewById(R.id.btn_no).setOnClickListener(x -> {
            confirmDialog.dismiss();
            deletePending(); // هیچ متنی منتقل نمی‌شود
        });
        confirmDialog.show();
    }

    /** انتقال اتمیک: کل متن فقط یک‌بار و پس از تکمیل موفق استخراج به ویرایشگر می‌رود */
    private void transfer() {
        final File file = pendingTextFile;
        if (file == null || !alive()) return;
        final int gen = generation;
        new Thread(() -> {
            String text = null;
            try {
                text = readFile(file);
            } catch (Throwable e) {
                Log.e(TAG, "read extracted text failed", e);
            }
            final String result = text;
            main.post(() -> {
                if (gen != generation || !alive()) return;
                deletePending();
                if (result == null || result.trim().isEmpty()) {
                    showError(R.string.pdf_error_generic);
                    return;
                }
                insertIntoEditor(result);
            });
        }, "pdf-read").start();
    }

    private void insertIntoEditor(final String text) {
        // متن قبلی بدون اجازهٔ کاربر هرگز جایگزین نمی‌شود
        if (!isBlank(editText.getText())) {
            confirmDialog = new MaterialAlertDialogBuilder(fragment.requireContext())
                    .setTitle(R.string.pdf_replace_title)
                    .setMessage(R.string.pdf_replace_message)
                    .setPositiveButton(R.string.pdf_replace_yes, (d, w) -> commit(text))
                    .setNegativeButton(R.string.pdf_replace_no, null)
                    .show();
            return;
        }
        commit(text);
    }

    private void commit(String text) {
        if (!alive() || editText == null) return;
        try {
            editText.setText(text);
        } catch (Throwable e) {
            Log.e(TAG, "set text failed", e);
            showError(R.string.pdf_error_generic);
            return;
        }
        showSuccess();
    }

    private void showSuccess() {
        View v = fragment.getLayoutInflater().inflate(R.layout.dialog_pdf_success, null);
        successDialog = new MaterialAlertDialogBuilder(fragment.requireContext()).setView(v).create();
        successDialog.show();
        View circle = v.findViewById(R.id.check_circle);
        circle.setScaleX(0f);
        circle.setScaleY(0f);
        circle.animate().scaleX(1f).scaleY(1f).setDuration(450).setInterpolator(new OvershootInterpolator(2f)).start();
        final Dialog d = successDialog;
        successDismiss = () -> {
            if (d.isShowing() && d.getWindow() != null) {
                d.getWindow().getDecorView().animate().alpha(0f).setDuration(300).withEndAction(() -> {
                    if (d.isShowing()) d.dismiss();
                }).start();
            }
        };
        main.postDelayed(successDismiss, SUCCESS_MS);
    }

    private void showError(int messageRes) {
        if (!alive()) return;
        confirmDialog = new MaterialAlertDialogBuilder(fragment.requireContext())
                .setTitle(R.string.pdf_error_title)
                .setMessage(messageRes)
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }

    // ------------------------------------------------------------------ کمکی

    private boolean alive() {
        return fragment.isAdded() && fragment.getView() != null && editText != null;
    }

    private void toast(String message, boolean long_) {
        if (fragment.getContext() != null)
            Toast.makeText(fragment.getContext(), message, long_ ? Toast.LENGTH_LONG : Toast.LENGTH_SHORT).show();
    }

    private void dismiss(Dialog d) {
        if (d != null && d.isShowing()) d.dismiss();
    }

    private void dismissAll() {
        stopProgressAnimations();
        if (successDismiss != null) main.removeCallbacks(successDismiss);
        dismiss(modeDialog);
        dismiss(progressDialog);
        dismiss(confirmDialog);
        dismiss(successDialog);
        modeDialog = progressDialog = confirmDialog = successDialog = null;
    }

    private void deletePending() {
        if (pendingTextFile != null) {
            //noinspection ResultOfMethodCallIgnored
            pendingTextFile.delete();
            pendingTextFile = null;
        }
    }

    private static String readFile(File f) throws Exception {
        StringBuilder sb = new StringBuilder((int) Math.min(f.length(), Integer.MAX_VALUE / 2));
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8), 64 * 1024)) {
            char[] buf = new char[64 * 1024];
            int n;
            while ((n = r.read(buf)) > 0) sb.append(buf, 0, n);
        }
        return sb.toString();
    }

    /** خالی بودن با trim: فاصله و نویسه‌های سفید هم خالی حساب می‌شوند */
    public static boolean isBlank(CharSequence s) {
        if (s == null) return true;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (!(Character.isWhitespace(c) || Character.isSpaceChar(c) || c == '\u200c' || c == '\u200d'
                    || c == '\u200e' || c == '\u200f')) return false;
        }
        return true;
    }
}
