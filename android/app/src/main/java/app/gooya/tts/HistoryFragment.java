package app.gooya.tts;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import app.gooya.tts.data.DbHelper;
import app.gooya.tts.data.DbHelper.HistoryItem;
import app.gooya.tts.tts.Segmenter;

public class HistoryFragment extends Fragment {

    private DbHelper db;
    private final List<HistoryItem> items = new ArrayList<>();
    private Adapter adapter;
    private View empty;
    private MaterialButton clearAll;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_list, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View v, @Nullable Bundle savedInstanceState) {
        db = DbHelper.get(requireContext());
        RecyclerView recycler = v.findViewById(R.id.recycler);
        recycler.setLayoutManager(new LinearLayoutManager(requireContext()));
        adapter = new Adapter();
        recycler.setAdapter(adapter);

        empty = v.findViewById(R.id.empty);
        ((TextView) v.findViewById(R.id.empty_icon)).setText("🕘");
        ((TextView) v.findViewById(R.id.empty_title)).setText(R.string.empty_history_title);
        ((TextView) v.findViewById(R.id.empty_desc)).setText(R.string.empty_history_desc);
        v.findViewById(R.id.fab).setVisibility(View.GONE);

        clearAll = v.findViewById(R.id.btn_header_action);
        clearAll.setText(R.string.clear_all);
        clearAll.setOnClickListener(x -> new MaterialAlertDialogBuilder(requireContext())
                .setTitle("پاک‌کردن تاریخچه")
                .setMessage("تمام موارد تاریخچه حذف می‌شوند. متن‌های ذخیره‌شده دست‌نخورده می‌مانند.")
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.clear_all, (d, w) -> {
                    db.clearHistory();
                    reload();
                })
                .show());
        reload();
    }

    private void reload() {
        items.clear();
        items.addAll(db.listHistory());
        adapter.notifyDataSetChanged();
        empty.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
        clearAll.setVisibility(items.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private class Adapter extends RecyclerView.Adapter<Adapter.VH> {

        class VH extends RecyclerView.ViewHolder {
            final TextView title, meta;
            final View play, delete;

            VH(View v) {
                super(v);
                title = v.findViewById(R.id.title);
                meta = v.findViewById(R.id.meta);
                play = v.findViewById(R.id.btn_play);
                delete = v.findViewById(R.id.btn_delete);
            }
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new VH(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_history, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int position) {
            final HistoryItem item = items.get(position);
            h.title.setText(item.title);
            String when = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, new Locale("fa", "IR")).format(new Date(item.createdAt));
            h.meta.setText(String.format(Locale.getDefault(), "%s · %s واژه · %s · %s",
                    item.voiceLabel, Segmenter.faNum(item.wordCount),
                    Segmenter.formatDuration(item.durationMs / 1000.0), when));
            h.play.setOnClickListener(v -> {
                Bundle args = new Bundle();
                args.putString(StudioFragment.ARG_TITLE, item.title);
                args.putString(StudioFragment.ARG_CONTENT, item.content);
                ((MainActivity) requireActivity()).openStudio(args);
            });
            h.delete.setOnClickListener(v -> {
                db.deleteHistory(item.id);
                reload();
            });
        }

        @Override
        public int getItemCount() {
            return items.size();
        }
    }
}
