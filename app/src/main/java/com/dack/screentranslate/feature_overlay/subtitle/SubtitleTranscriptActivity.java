package com.dack.screentranslate.feature_overlay.subtitle;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.dack.screentranslate.R;
import com.dack.screentranslate.feature_dictionary.quicksave.QuickSaveWordDialogView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Màn hình xem &amp; khai thác từ vựng từ Bản ghi phụ đề trực tiếp (Live Subtitle Transcript):
 * <ul>
 *     <li>Tự động cập nhật thời gian thực khi dịch vụ phụ đề đang chạy ở chế độ chia đôi màn hình / PiP.</li>
 *     <li>Tìm kiếm tức thì theo câu gốc hoặc bản dịch tiếng Việt.</li>
 *     <li>Sao chép toàn bộ bản ghi song ngữ vào Clipboard hoặc chạm <b>Lưu từ</b> ở bất kỳ câu nào
 *         để tách từ, tra IPA và lưu thẳng vào bộ thẻ Anki kèm câu ngữ cảnh của video.</li>
 * </ul>
 */
public class SubtitleTranscriptActivity extends AppCompatActivity {

    private SubtitleSessionManager sessionManager;
    private TranscriptAdapter adapter;
    private TextView tvSubtitleCount;
    private TextView tvEmpty;
    private Button btnCopyAll;
    private Button btnClear;

    @NonNull
    private List<SubtitleSessionManager.SubtitleEntry> allEntries = Collections.emptyList();
    @NonNull
    private String searchQuery = "";

    private final SubtitleSessionManager.SessionListener sessionListener = entries ->
            runOnUiThread(() -> {
                allEntries = entries;
                applyFilterAndRender();
            });

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.overlay_activity_subtitle_transcript);

        sessionManager = SubtitleSessionManager.getInstance();

        tvSubtitleCount = findViewById(R.id.tvTranscriptSubtitle);
        tvEmpty = findViewById(R.id.tvTranscriptEmpty);
        btnCopyAll = findViewById(R.id.btnTranscriptCopyAll);
        btnClear = findViewById(R.id.btnTranscriptClear);
        EditText etSearch = findViewById(R.id.etTranscriptSearch);
        RecyclerView rvItems = findViewById(R.id.rvTranscriptItems);

        com.dack.screentranslate.common.utils.WindowInsetsHelper.setupActivityEdgeToEdge(
                this,
                findViewById(R.id.topBarTranscript),
                findViewById(R.id.layoutTranscriptBody)
        );

        rvItems.setLayoutManager(new LinearLayoutManager(this));
        adapter = new TranscriptAdapter();
        rvItems.setAdapter(adapter);

        findViewById(R.id.btnTranscriptBack).setOnClickListener(v -> finish());
        btnCopyAll.setOnClickListener(v -> copyFullTranscript());
        btnClear.setOnClickListener(v -> confirmClearTranscript());

        etSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
                // No-op
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                searchQuery = s != null ? s.toString().trim() : "";
                applyFilterAndRender();
            }

            @Override
            public void afterTextChanged(Editable s) {
                // No-op
            }
        });
    }

    @Override
    protected void onStart() {
        super.onStart();
        allEntries = sessionManager.getEntriesSnapshot();
        applyFilterAndRender();
        sessionManager.addListener(sessionListener);
    }

    @Override
    protected void onStop() {
        sessionManager.removeListener(sessionListener);
        super.onStop();
    }

    private void applyFilterAndRender() {
        int totalCount = allEntries.size();
        tvSubtitleCount.setText(getString(R.string.transcript_count_fmt, totalCount));
        btnCopyAll.setEnabled(totalCount > 0);
        btnClear.setEnabled(totalCount > 0);

        List<SubtitleSessionManager.SubtitleEntry> filtered = new ArrayList<>();
        String qLower = searchQuery.toLowerCase(Locale.ROOT);
        // Hiển thị câu mới nhất lên đầu để tiện tra cứu ngay khi vừa xem xong
        for (int i = allEntries.size() - 1; i >= 0; i--) {
            SubtitleSessionManager.SubtitleEntry item = allEntries.get(i);
            if (qLower.isEmpty()
                    || item.getOriginalText().toLowerCase(Locale.ROOT).contains(qLower)
                    || item.getTranslatedText().toLowerCase(Locale.ROOT).contains(qLower)) {
                filtered.add(item);
            }
        }

        adapter.submitList(filtered);
        tvEmpty.setVisibility(filtered.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void copyFullTranscript() {
        String formatted = sessionManager.exportFormattedTranscript();
        if (formatted.isEmpty()) {
            return;
        }
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("Screen Translate Transcript", formatted));
            Toast.makeText(this, "Đã sao chép toàn bộ bản ghi song ngữ.", Toast.LENGTH_SHORT).show();
        }
    }

    private void confirmClearTranscript() {
        if (allEntries.isEmpty()) {
            return;
        }
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle("Xóa bản ghi phiên này?")
                .setMessage("Toàn bộ " + allEntries.size() + " câu phụ đề đã thu trong phiên sẽ bị xóa.")
                .setPositiveButton(R.string.common_delete, (d, w) -> {
                    sessionManager.clearSession();
                    Toast.makeText(this, "Đã xóa bản ghi phụ đề.", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton(R.string.common_cancel, null)
                .show();
    }

    private final class TranscriptAdapter extends RecyclerView.Adapter<TranscriptViewHolder> {

        private final List<SubtitleSessionManager.SubtitleEntry> items = new ArrayList<>();

        void submitList(@NonNull List<SubtitleSessionManager.SubtitleEntry> newList) {
            items.clear();
            items.addAll(newList);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public TranscriptViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.overlay_item_subtitle_transcript, parent, false);
            return new TranscriptViewHolder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull TranscriptViewHolder holder, int position) {
            SubtitleSessionManager.SubtitleEntry entry = items.get(position);
            holder.tvTimestamp.setText(entry.getFormattedTimestamp());
            holder.tvLangPair.setText(entry.getSourceLang().toUpperCase(Locale.ROOT)
                    + " → " + entry.getTargetLang().toUpperCase(Locale.ROOT));
            holder.tvOriginal.setText(entry.getOriginalText());
            holder.tvTranslated.setText(entry.getTranslatedText());
            holder.btnSaveWord.setOnClickListener(v ->
                    QuickSaveWordDialogView.showInDialog(
                            SubtitleTranscriptActivity.this,
                            entry.getOriginalText(),
                            entry.getSourceLang(),
                            entry.getTargetLang()
                    ));
        }

        @Override
        public int getItemCount() {
            return items.size();
        }
    }

    private static final class TranscriptViewHolder extends RecyclerView.ViewHolder {
        final TextView tvTimestamp;
        final TextView tvLangPair;
        final TextView tvOriginal;
        final TextView tvTranslated;
        final Button btnSaveWord;

        TranscriptViewHolder(@NonNull View itemView) {
            super(itemView);
            tvTimestamp = itemView.findViewById(R.id.tvTranscriptTimestamp);
            tvLangPair = itemView.findViewById(R.id.tvTranscriptLangPair);
            tvOriginal = itemView.findViewById(R.id.tvTranscriptOriginal);
            tvTranslated = itemView.findViewById(R.id.tvTranscriptTranslated);
            btnSaveWord = itemView.findViewById(R.id.btnTranscriptSaveWord);
        }
    }
}
