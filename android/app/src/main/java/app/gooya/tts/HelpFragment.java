package app.gooya.tts;

import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.speech.tts.TextToSpeech;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import java.util.Locale;

public class HelpFragment extends Fragment {

    private TextToSpeech probe;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_help, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View v, @Nullable Bundle savedInstanceState) {
        final TextView status = v.findViewById(R.id.engine_status);
        status.setText("در حال بررسی موتور گفتار دستگاه…");

        v.findViewById(R.id.btn_tts_settings).setOnClickListener(x -> {
            try {
                startActivity(new Intent("com.android.settings.TTS_SETTINGS"));
            } catch (Exception e) {
                startActivity(new Intent(Settings.ACTION_SETTINGS));
            }
        });
        v.findViewById(R.id.btn_install_voice).setOnClickListener(x -> {
            try {
                startActivity(new Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA));
            } catch (Exception e) {
                Toast.makeText(requireContext(), "این گزینه روی دستگاه شما در دسترس نیست.", Toast.LENGTH_SHORT).show();
            }
        });

        probe = new TextToSpeech(requireContext().getApplicationContext(), code -> {
            if (getView() == null) return;
            if (code != TextToSpeech.SUCCESS || probe == null) {
                status.setText("موتور گفتاری روی این دستگاه فعال نیست.");
                return;
            }
            int r = probe.isLanguageAvailable(new Locale("fa", "IR"));
            if (r < TextToSpeech.LANG_AVAILABLE) r = probe.isLanguageAvailable(new Locale("fa"));
            String engine = probe.getDefaultEngine();
            status.setText(r >= TextToSpeech.LANG_AVAILABLE
                    ? "✅ موتور گفتار دستگاه (" + engine + ") از فارسی پشتیبانی می‌کند؛ حالت «صدای دستگاه» بدون اینترنت کار می‌کند."
                    : "ℹ️ موتور گفتار فعلی دستگاه (" + engine + ") زبان فارسی ندارد. از موتور نیورال (آنلاین) استفاده کنید یا یک موتور فارسی نصب کنید.");
        });
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (probe != null) {
            try { probe.shutdown(); } catch (Exception ignored) { }
            probe = null;
        }
    }
}
