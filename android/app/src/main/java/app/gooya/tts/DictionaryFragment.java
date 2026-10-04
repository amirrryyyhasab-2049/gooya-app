package app.gooya.tts;

import android.content.Context;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.android.material.textfield.TextInputEditText;

import java.util.ArrayList;
import java.util.List;

import app.gooya.tts.data.DbHelper;
import app.gooya.tts.data.DbHelper.DictEntry;
import app.gooya.tts.tts.Diacritizer;
import app.gooya.tts.tts.Personas.VoiceSettings;
import app.gooya.tts.tts.Segmenter;
import app.gooya.tts.tts.SpeechEngine;

public class DictionaryFragment extends Fragment {

    private DbHelper db;
    private final List<DictEntry> items = new ArrayList<>();
    private Adapter adapter;
    private View empty;
    private SpeechEngine engine;
    private Prefs prefs;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_list, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View v, @Nullable Bundle savedInstanceState) {
        db = DbHelper.get(requireContext());
        prefs = new Prefs(requireContext());
        engine = new SpeechEngine(requireContext(), new SpeechEngine.Listener() {
            @Override public void onStatus(SpeechEngine.Status status, boolean online) { }
            @Override public void onSegment(int index, int total) { }
            @Override public void onNotice(String message) { toast(message); }
            @Override public void onError(String message) { toast(message); }
            @Override public void onDeviceVoiceMissing() { toast("صدای فارسی روی دستگاه نیست؛ موتور آنلاین را انتخاب کنید."); }
            @Override public void onComplete(boolean online, long elapsedMs) { }
        });

        RecyclerView recycler = v.findViewById(R.id.recycler);
        recycler.setLayoutManager(new LinearLayoutManager(requireContext()));
        adapter = new Adapter();
        recycler.setAdapter(adapter);

        empty = v.findViewById(R.id.empty);
        ((TextView) v.findViewById(R.id.empty_icon)).setText("🔤");
        ((TextView) v.findViewById(R.id.empty_title)).setText(R.string.empty_dict_title);
        ((TextView) v.findViewById(R.id.empty_desc)).setText(R.string.empty_dict_desc);

        FloatingActionButton fab = v.findViewById(R.id.fab);
        fab.setOnClickListener(x -> showEditDialog(requireContext(), db, -1, "", "", "", this::reload));
        reload();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (engine != null) {
            engine.release();
            engine = null;
        }
    }

    private void toast(String m) {
        if (getContext() != null) Toast.makeText(getContext(), m, Toast.LENGTH_SHORT).show();
    }

    private void reload() {
        items.clear();
        items.addAll(db.listDictionary());
        adapter.notifyDataSetChanged();
        empty.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void listen(String text) {
        VoiceSettings s = prefs.loadSettings();
        s.rate = Math.min(s.rate, 0.9);
        engine.play(Segmenter.segment(text, 1.0), s, 0);
    }

    /**
     * دیالوگ افزودن/ویرایش واژه با نوار اعراب.
     * @param id شناسهٔ مدخل برای ویرایش، یا -۱ برای افزودن
     */
    public static void showEditDialog(final Context ctx, final DbHelper db, final long id, String word, String diacritized, String note, final Runnable onSaved) {
        View view = LayoutInflater.from(ctx).inflate(R.layout.dialog_dict, null);
        final TextInputEditText inputWord = view.findViewById(R.id.input_word);
        final TextInputEditText inputDia = view.findViewById(R.id.input_diacritized);
        final TextInputEditText inputNote = view.findViewById(R.id.input_note);
        LinearLayout bar = view.findViewById(R.id.diacritic_bar);
        inputWord.setText(word);
        inputDia.setText(diacritized == null || diacritized.isEmpty() ? word : diacritized);
        inputNote.setText(note);
        DiacriticBar.attach(bar, inputDia);
        if (inputDia.getText() != null) inputDia.setSelection(inputDia.getText().length());

        new MaterialAlertDialogBuilder(ctx)
                .setTitle(id < 0 ? "افزودن تلفظ به واژه‌نامه" : "ویرایش تلفظ")
                .setView(view)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.save, (d, w) -> {
                    String wd = Diacritizer.strip(inputWord.getText() == null ? "" : inputWord.getText().toString().trim());
                    String dia = inputDia.getText() == null ? "" : inputDia.getText().toString().trim();
                    String nt = inputNote.getText() == null ? "" : inputNote.getText().toString().trim();
                    if (wd.isEmpty() || dia.isEmpty()) {
                        Toast.makeText(ctx, "واژه و تلفظ آن الزامی هستند.", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (!Diacritizer.strip(dia).replace("\u200C", "").equals(wd.replace("\u200C", ""))) {
                        Toast.makeText(ctx, "شکل اعراب‌گذاری‌شده باید همان واژه (فقط با علامت‌های اضافه) باشد.", Toast.LENGTH_LONG).show();
                        return;
                    }
                    if (id < 0) db.upsertDictionary(wd, dia, nt);
                    else db.updateDictionary(id, wd, dia, nt);
                    Toast.makeText(ctx, "«" + dia + "» ذخیره شد.", Toast.LENGTH_SHORT).show();
                    if (onSaved != null) onSaved.run();
                })
                .show();
    }

    private class Adapter extends RecyclerView.Adapter<Adapter.VH> {

        class VH extends RecyclerView.ViewHolder {
            final TextView word, diacritized, note;
            final View listen, edit, delete;

            VH(View v) {
                super(v);
                word = v.findViewById(R.id.word);
                diacritized = v.findViewById(R.id.diacritized);
                note = v.findViewById(R.id.note);
                listen = v.findViewById(R.id.btn_listen);
                edit = v.findViewById(R.id.btn_edit);
                delete = v.findViewById(R.id.btn_delete);
            }
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new VH(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_dict, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int position) {
            final DictEntry e = items.get(position);
            h.word.setText(e.word);
            h.diacritized.setText(e.diacritized);
            h.note.setText(e.note);
            h.note.setVisibility(e.note == null || e.note.isEmpty() ? View.GONE : View.VISIBLE);
            h.listen.setOnClickListener(v -> listen(e.diacritized));
            h.edit.setOnClickListener(v -> showEditDialog(requireContext(), db, e.id, e.word, e.diacritized, e.note, DictionaryFragment.this::reload));
            h.delete.setOnClickListener(v -> new MaterialAlertDialogBuilder(requireContext())
                    .setTitle("حذف واژه")
                    .setMessage("«" + e.word + "» از واژه‌نامه حذف شود؟")
                    .setNegativeButton(R.string.cancel, null)
                    .setPositiveButton(R.string.delete, (d, w) -> {
                        db.deleteDictionary(e.id);
                        reload();
                    })
                    .show());
        }

        @Override
        public int getItemCount() {
            return items.size();
        }
    }
}
