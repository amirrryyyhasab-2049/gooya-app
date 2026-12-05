package app.gooya.tts;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import app.gooya.tts.nav.NavLayoutChooserView;
import app.gooya.tts.nav.NavLayoutMode;

/** تنظیمات برنامه؛ فعلاً بخش دائمی «ناوبری هوشمند» با انتخاب شش چیدمان و پیش‌نمایش متحرک. */
public class SettingsFragment extends Fragment {

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_settings, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View v, @Nullable Bundle savedInstanceState) {
        final Prefs prefs = new Prefs(requireContext());
        FrameLayout holder = v.findViewById(R.id.nav_chooser_holder);
        NavLayoutChooserView chooser = new NavLayoutChooserView(requireContext());
        chooser.setSelectedMode(NavLayoutMode.fromId(prefs.getNavLayout()));
        chooser.setOnModeChosen(mode -> {
            prefs.setNavLayout(mode.id);
            prefs.setNavDialogSeen(true);
        });
        holder.addView(chooser, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }
}
