package com.dack.screentranslate.feature_dictionary.ui;

import android.app.AlertDialog;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.dack.screentranslate.R;
import com.dack.screentranslate.common.utils.WindowInsetsHelper;
import com.dack.screentranslate.feature_dictionary.DictionaryModule;
import com.dack.screentranslate.feature_dictionary.data.local.entity.TranslationHistoryEntity;
import com.dack.screentranslate.feature_dictionary.quicksave.QuickSaveWordDialogView;
import com.dack.screentranslate.feature_dictionary.viewmodel.HistoryViewModel;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Màn hình Lịch sử dịch màn hình (TV3): tìm kiếm, lọc mục đã ghim,
 * ghim/xóa mục lịch sử và mở popup tách từ lưu nhanh vào Từ điển.
 */
public class HistoryActivity extends AppCompatActivity {

    private HistoryViewModel viewModel;
    private HistoryAdapter adapter;
    private TextView tvEmpty;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.dict_activity_history);

        tvEmpty = findViewById(R.id.tvHistoryEmpty);
        EditText etSearch = findViewById(R.id.etHistorySearch);
        CheckBox cbPinnedOnly = findViewById(R.id.cbHistoryPinnedOnly);
        RecyclerView rvHistory = findViewById(R.id.rvHistoryItems);

        WindowInsetsHelper.setupActivityEdgeToEdge(
                this,
                findViewById(R.id.topBarHistory),
                findViewById(R.id.layoutHistoryBody)
        );

        DictionaryModule module = DictionaryModule.getInstance(this);
        viewModel = new ViewModelProvider(this, module.getViewModelFactory())
                .get(HistoryViewModel.class);

        rvHistory.setLayoutManager(new LinearLayoutManager(this));
        adapter = new HistoryAdapter();
        rvHistory.setAdapter(adapter);

        findViewById(R.id.btnHistoryBack).setOnClickListener(v -> finish());
        findViewById(R.id.btnHistoryClear).setOnClickListener(v -> confirmClearHistory());

        cbPinnedOnly.setOnCheckedChangeListener((b, checked) -> viewModel.setPinnedOnly(checked));

        etSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                viewModel.setSearchQuery(s != null ? s.toString() : "");
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        viewModel.getHistoryItems().observe(this, items -> {
            List<TranslationHistoryEntity> list = items != null ? items : new ArrayList<>();
            adapter.submitList(list);
            tvEmpty.setVisibility(list.isEmpty() ? View.VISIBLE : View.GONE);
        });
    }

    private void confirmClearHistory() {
        new MaterialAlertDialogBuilder(this)
                .setTitle("Dọn lịch sử dịch?")
                .setMessage("Các mục đã ghim sẽ được giữ lại an toàn.")
                .setPositiveButton(R.string.common_delete, (d, w) -> {
                    viewModel.clearHistory(true);
                    Toast.makeText(this, "Đã dọn lịch sử (giữ lại mục đã ghim).", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton(R.string.common_cancel, null)
                .show();
    }

    private final class HistoryAdapter extends RecyclerView.Adapter<HistoryViewHolder> {

        private final List<TranslationHistoryEntity> items = new ArrayList<>();
        private final SimpleDateFormat timeFormat = new SimpleDateFormat("dd/MM HH:mm", Locale.getDefault());

        void submitList(@NonNull List<TranslationHistoryEntity> newItems) {
            items.clear();
            items.addAll(newItems);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public HistoryViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View itemView = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.dict_item_history, parent, false);
            return new HistoryViewHolder(itemView);
        }

        @Override
        public void onBindViewHolder(@NonNull HistoryViewHolder holder, int position) {
            TranslationHistoryEntity entity = items.get(position);
            holder.tvLangPair.setText(entity.getSourceLang().toUpperCase(Locale.ROOT)
                    + " → " + entity.getTargetLang().toUpperCase(Locale.ROOT));
            holder.tvPinnedBadge.setVisibility(entity.isPinned() ? View.VISIBLE : View.GONE);
            holder.tvTime.setText(timeFormat.format(new Date(entity.getCreatedAt())));
            holder.tvSource.setText(entity.getSourceText());
            holder.tvTranslated.setText(entity.getTranslatedText());
            holder.btnPin.setText(entity.isPinned() ? "Bỏ ghim" : "Ghim");

            holder.btnPin.setOnClickListener(v -> viewModel.togglePin(entity.getId(), !entity.isPinned()));
            holder.btnDelete.setOnClickListener(v -> viewModel.deleteItem(entity.getId()));
            holder.btnQuickSave.setOnClickListener(v ->
                    QuickSaveWordDialogView.showInDialog(
                            HistoryActivity.this,
                            entity.getSourceText(),
                            entity.getSourceLang(),
                            entity.getTargetLang()
                    ));
        }

        @Override
        public int getItemCount() {
            return items.size();
        }
    }

    private static final class HistoryViewHolder extends RecyclerView.ViewHolder {
        final TextView tvLangPair;
        final View tvPinnedBadge;
        final TextView tvTime;
        final TextView tvSource;
        final TextView tvTranslated;
        final Button btnQuickSave;
        final Button btnPin;
        final Button btnDelete;

        HistoryViewHolder(@NonNull View itemView) {
            super(itemView);
            tvLangPair = itemView.findViewById(R.id.tvHistoryLangPair);
            tvPinnedBadge = itemView.findViewById(R.id.tvHistoryPinnedBadge);
            tvTime = itemView.findViewById(R.id.tvHistoryTime);
            tvSource = itemView.findViewById(R.id.tvHistorySource);
            tvTranslated = itemView.findViewById(R.id.tvHistoryTranslated);
            btnQuickSave = itemView.findViewById(R.id.btnHistoryQuickSave);
            btnPin = itemView.findViewById(R.id.btnHistoryPin);
            btnDelete = itemView.findViewById(R.id.btnHistoryDelete);
        }
    }
}
