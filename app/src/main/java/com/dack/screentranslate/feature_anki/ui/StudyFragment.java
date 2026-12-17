package com.dack.screentranslate.feature_anki.ui;

import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.dack.screentranslate.R;
import com.dack.screentranslate.common.main.MainActivity;
import com.dack.screentranslate.common.model.Deck;
import com.dack.screentranslate.common.utils.AppExecutors;
import com.dack.screentranslate.common.utils.DataCallback;
import com.dack.screentranslate.common.utils.WindowInsetsHelper;
import com.dack.screentranslate.feature_anki.AnkiBackendFacade;
import com.dack.screentranslate.feature_dictionary.DictionaryModule;
import com.dack.screentranslate.feature_dictionary.data.local.dao.AppDatabase;
import com.dack.screentranslate.feature_dictionary.viewmodel.ResultCallback;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.Timestamp;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Tab Học Anki (TV4): hiển thị danh sách bộ thẻ kèm thống kê số từ &amp; thẻ cần ôn hôm nay,
 * tạo/xóa bộ thẻ và mở phiên học Flashcard SRS ({@link FlashcardSessionActivity}).
 */
public class StudyFragment extends Fragment {

    private TextView tvDeckCount;
    private TextView tvDueBadge;
    private ProgressBar progressDecks;
    private View layoutEmpty;
    private DeckAdapter adapter;

    private final Map<String, Integer> deckWordCounts = new HashMap<>();
    private final Map<String, Integer> deckDueCounts = new HashMap<>();

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.anki_fragment_study, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        View topBar = view.findViewById(R.id.topBarStudy);
        if (topBar != null) {
            WindowInsetsHelper.applyTopInset(topBar);
        }

        tvDeckCount = view.findViewById(R.id.tvAnkiDeckCount);
        tvDueBadge = view.findViewById(R.id.tvAnkiDueBadge);
        progressDecks = view.findViewById(R.id.progressAnkiDecks);
        layoutEmpty = view.findViewById(R.id.layoutAnkiEmpty);

        RecyclerView rvDecks = view.findViewById(R.id.rvAnkiDecks);
        rvDecks.setLayoutManager(new LinearLayoutManager(requireContext()));
        adapter = new DeckAdapter();
        rvDecks.setAdapter(adapter);

        view.findViewById(R.id.btnAnkiNewDeck).setOnClickListener(v -> showCreateDeckDialog());
        view.findViewById(R.id.btnAnkiRefresh).setOnClickListener(v -> loadDecks());
        View btnOpenDict = view.findViewById(R.id.btnAnkiEmptyOpenDict);
        if (btnOpenDict != null) {
            btnOpenDict.setOnClickListener(v -> {
                if (getActivity() instanceof MainActivity) {
                    ((MainActivity) getActivity()).navigateToTab(R.id.nav_dictionary);
                }
            });
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        loadDecks();
    }

    @NonNull
    private String resolveCurrentUserId() {
        return DictionaryModule.getInstance(requireContext())
                .getUserSessionProvider()
                .getCurrentUserId();
    }

    private void loadDecks() {
        progressDecks.setVisibility(View.VISIBLE);
        String userId = resolveCurrentUserId();
        try {
            AnkiBackendFacade.getInstance().getDecksByUser(userId, new DataCallback<List<Deck>>() {
                @Override
                public void onSuccess(List<Deck> remoteDecks) {
                    if (!isAdded()) {
                        return;
                    }
                    mergeWithLocalAndRender(remoteDecks);
                }

                @Override
                public void onError(Exception e) {
                    if (isAdded()) {
                        mergeWithLocalAndRender(null);
                    }
                }
            });
        } catch (Exception e) {
            mergeWithLocalAndRender(null);
        }
    }

    private void mergeWithLocalAndRender(@Nullable List<Deck> remoteDecks) {
        if (!isAdded()) {
            return;
        }
        Context appContext = requireContext().getApplicationContext();
        DictionaryModule.getInstance(requireContext()).getVocabRepository()
                .getDecks(new ResultCallback<List<Deck>>() {
                    @Override
                    public void onSuccess(@Nullable List<Deck> localDecks) {
                        Map<String, Deck> merged = new LinkedHashMap<>();
                        if (localDecks != null) {
                            for (Deck d : localDecks) {
                                if (d != null && d.getId() != null) {
                                    merged.put(d.getId(), d);
                                }
                            }
                        }
                        if (remoteDecks != null) {
                            for (Deck d : remoteDecks) {
                                if (d != null && d.getId() != null && !merged.containsKey(d.getId())) {
                                    merged.put(d.getId(), d);
                                }
                            }
                        }
                        computeLocalDeckStatsAndRender(appContext, new ArrayList<>(merged.values()));
                    }

                    @Override
                    public void onError(@NonNull Exception e) {
                        List<Deck> fallback = remoteDecks != null ? remoteDecks : new ArrayList<>();
                        computeLocalDeckStatsAndRender(appContext, fallback);
                    }
                });
    }

    private void computeLocalDeckStatsAndRender(@NonNull Context appContext,
                                                @NonNull List<Deck> decks) {
        AppExecutors.getInstance().diskIO().execute(() -> {
            Map<String, Integer> wordMap = new HashMap<>();
            Map<String, Integer> dueMap = new HashMap<>();
            long nowMillis = System.currentTimeMillis();
            try {
                AppDatabase db = AppDatabase.getInstance(appContext);
                try (Cursor c1 = db.query(
                        "SELECT deck_id, COUNT(*) FROM notes WHERE sync_status != 2 GROUP BY deck_id",
                        null
                )) {
                    while (c1.moveToNext()) {
                        String id = c1.getString(0);
                        if (id != null) {
                            wordMap.put(id, c1.getInt(1));
                        }
                    }
                }
                try (Cursor c2 = db.query(
                        "SELECT deck_id, COUNT(*) FROM cards "
                                + "WHERE sync_status != 2 AND is_suspended = 0 "
                                + "AND (status = 'NEW' OR status = 'RELEARNING' OR due_date <= ?) "
                                + "GROUP BY deck_id",
                        new Object[]{nowMillis}
                )) {
                    while (c2.moveToNext()) {
                        String id = c2.getString(0);
                        if (id != null) {
                            dueMap.put(id, c2.getInt(1));
                        }
                    }
                }
            } catch (Exception ignored) {
            }

            AppExecutors.getInstance().mainThread().execute(() -> {
                if (!isAdded()) {
                    return;
                }
                deckWordCounts.clear();
                deckWordCounts.putAll(wordMap);
                deckDueCounts.clear();
                deckDueCounts.putAll(dueMap);
                renderDecks(decks);
            });
        });
    }

    private void renderDecks(@NonNull List<Deck> decks) {
        progressDecks.setVisibility(View.GONE);
        adapter.submitList(decks);

        int totalWords = 0;
        int totalDue = 0;
        for (Deck d : decks) {
            if (d.getId() != null) {
                Integer w = deckWordCounts.get(d.getId());
                Integer due = deckDueCounts.get(d.getId());
                totalWords += (w != null ? w : 0);
                totalDue += (due != null ? due : 0);
            }
        }

        tvDeckCount.setText(decks.size() + " bộ thẻ  ·  " + totalWords + " từ vựng");
        if (tvDueBadge != null) {
            if (totalDue > 0) {
                tvDueBadge.setText(totalDue + " thẻ cần ôn");
                tvDueBadge.setBackgroundResource(R.drawable.pro_badge_pill_free);
                tvDueBadge.setTextColor(requireContext().getColor(R.color.brand_primary_dark));
            } else if (totalWords > 0) {
                tvDueBadge.setText("Đã ôn hết hôm nay");
                tvDueBadge.setBackgroundResource(R.drawable.bg_status_pill_success);
                tvDueBadge.setTextColor(requireContext().getColor(R.color.status_success));
            } else {
                tvDueBadge.setText("0 cần ôn");
                tvDueBadge.setBackgroundResource(R.drawable.bg_status_pill_neutral);
                tvDueBadge.setTextColor(requireContext().getColor(R.color.text_secondary));
            }
        }
        if (layoutEmpty != null) {
            layoutEmpty.setVisibility(decks.isEmpty() ? View.VISIBLE : View.GONE);
        }
    }

    private void showCreateDeckDialog() {
        float density = getResources().getDisplayMetrics().density;
        int padH = Math.round(20f * density);
        int padTop = Math.round(12f * density);
        LinearLayout container = new LinearLayout(requireContext());
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(padH, padTop, padH, Math.round(4f * density));

        TextInputEditText etName = addOutlinedField(container, "Tên bộ thẻ (vd: IELTS, Anime N3…)", 0);
        TextInputEditText etDesc = addOutlinedField(container, "Mô tả bộ thẻ (tùy chọn)", 10);

        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Tạo bộ thẻ Anki mới")
                .setView(container)
                .setPositiveButton(R.string.common_save, (d, which) -> {
                    String name = etName.getText() != null ? etName.getText().toString().trim() : "";
                    if (name.isEmpty()) {
                        Toast.makeText(requireContext(), "Vui lòng nhập tên bộ thẻ.", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    String desc = etDesc.getText() != null ? etDesc.getText().toString().trim() : "";
                    createDeck(name, desc);
                })
                .setNegativeButton(R.string.common_cancel, null)
                .show();
    }

    @NonNull
    private TextInputEditText addOutlinedField(@NonNull LinearLayout parent,
                                               @NonNull String hint,
                                               int topMarginDp) {
        float density = getResources().getDisplayMetrics().density;
        TextInputLayout til = new TextInputLayout(
                requireContext(),
                null,
                com.google.android.material.R.attr.textInputOutlinedStyle
        );
        til.setHint(hint);
        float radius = 12f * density;
        til.setBoxCornerRadii(radius, radius, radius, radius);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        lp.topMargin = Math.round(topMarginDp * density);
        til.setLayoutParams(lp);

        TextInputEditText editText = new TextInputEditText(til.getContext());
        editText.setSingleLine(true);
        til.addView(editText);
        parent.addView(til);
        return editText;
    }

    private void createDeck(@NonNull String name, @NonNull String desc) {
        // Luôn ghi qua VocabRepository Offline-First để đồng bộ ngay cả với tab Từ điển và đẩy lên Firestore khi có mạng
        DictionaryModule.getInstance(requireContext()).getVocabRepository()
                .createDeck(name, null, desc, new ResultCallback<Deck>() {
                    @Override
                    public void onSuccess(@Nullable Deck data) {
                        if (isAdded()) {
                            Toast.makeText(requireContext(), "Đã tạo bộ thẻ \"" + name + "\".", Toast.LENGTH_SHORT).show();
                            loadDecks();
                        }
                    }

                    @Override
                    public void onError(@NonNull Exception e) {
                        createDeckRemoteFallback(name, desc);
                    }
                });
    }

    private void createDeckRemoteFallback(@NonNull String name, @NonNull String desc) {
        String userId = resolveCurrentUserId();
        Deck deck = new Deck(null, userId, null, name, desc, Timestamp.now());
        try {
            AnkiBackendFacade.getInstance().createDeck(deck, new DataCallback<Deck>() {
                @Override
                public void onSuccess(Deck data) {
                    if (isAdded()) {
                        Toast.makeText(requireContext(), "Đã tạo bộ thẻ \"" + name + "\".", Toast.LENGTH_SHORT).show();
                        loadDecks();
                    }
                }

                @Override
                public void onError(Exception e) {
                    if (isAdded()) {
                        Toast.makeText(requireContext(), "Không thể tạo bộ thẻ: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                    }
                }
            });
        } catch (Exception e) {
            if (isAdded()) {
                Toast.makeText(requireContext(), "Không thể tạo bộ thẻ: " + e.getMessage(), Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void confirmDeleteDeck(@NonNull Deck deck) {
        if (deck.getId() == null) {
            return;
        }
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Xóa bộ thẻ \"" + deck.getName() + "\"?")
                .setMessage("Thao tác này sẽ xóa toàn bộ từ vựng và thẻ trong bộ thẻ này.")
                .setPositiveButton(R.string.common_delete, (d, w) -> {
                    try {
                        AnkiBackendFacade.getInstance().deleteDeck(deck.getId(), new DataCallback<Void>() {
                            @Override
                            public void onSuccess(Void data) {
                                deleteDeckLocalFallback(deck.getId());
                            }

                            @Override
                            public void onError(Exception e) {
                                deleteDeckLocalFallback(deck.getId());
                            }
                        });
                    } catch (Exception e) {
                        deleteDeckLocalFallback(deck.getId());
                    }
                })
                .setNegativeButton(R.string.common_cancel, null)
                .show();
    }

    private void deleteDeckLocalFallback(@NonNull String deckId) {
        if (!isAdded()) {
            return;
        }
        Context appContext = requireContext().getApplicationContext();
        AppExecutors.getInstance().diskIO().execute(() -> {
            try {
                AppDatabase.getInstance(appContext).deckDao()
                        .markPendingDelete(deckId, System.currentTimeMillis());
            } catch (Exception ignored) {
            }
            AppExecutors.getInstance().mainThread().execute(() -> {
                if (isAdded()) {
                    Toast.makeText(requireContext(), "Đã xóa bộ thẻ.", Toast.LENGTH_SHORT).show();
                    loadDecks();
                }
            });
        });
    }

    private final class DeckAdapter extends RecyclerView.Adapter<DeckViewHolder> {

        private final List<Deck> items = new ArrayList<>();

        void submitList(@NonNull List<Deck> newDecks) {
            items.clear();
            items.addAll(newDecks);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public DeckViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View itemView = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.anki_item_deck, parent, false);
            return new DeckViewHolder(itemView);
        }

        @Override
        public void onBindViewHolder(@NonNull DeckViewHolder holder, int position) {
            Deck deck = items.get(position);
            holder.tvName.setText(deck.getName());
            String desc = deck.getDescription();
            if (desc != null && !desc.trim().isEmpty()) {
                holder.tvDesc.setVisibility(View.VISIBLE);
                holder.tvDesc.setText(desc.trim());
            } else {
                holder.tvDesc.setVisibility(View.GONE);
            }

            int words = deck.getId() != null && deckWordCounts.containsKey(deck.getId())
                    ? deckWordCounts.get(deck.getId()) : 0;
            int due = deck.getId() != null && deckDueCounts.containsKey(deck.getId())
                    ? deckDueCounts.get(deck.getId()) : 0;
            if (words == 0) {
                holder.tvStats.setText("Chưa có từ vựng");
            } else if (due > 0) {
                holder.tvStats.setText(words + " từ  ·  " + due + " thẻ cần ôn");
            } else {
                holder.tvStats.setText(words + " từ  ·  Đã ôn xong hôm nay");
            }

            View.OnClickListener openSession = v -> {
                Intent intent = new Intent(requireContext(), FlashcardSessionActivity.class);
                intent.putExtra(FlashcardSessionActivity.EXTRA_DECK_ID, deck.getId());
                intent.putExtra(FlashcardSessionActivity.EXTRA_DECK_NAME, deck.getName());
                startActivity(intent);
            };
            holder.btnStudy.setOnClickListener(openSession);
            holder.itemView.setOnClickListener(openSession);
            holder.itemView.setOnLongClickListener(v -> {
                confirmDeleteDeck(deck);
                return true;
            });
        }

        @Override
        public int getItemCount() {
            return items.size();
        }
    }

    private static final class DeckViewHolder extends RecyclerView.ViewHolder {
        final TextView tvName;
        final TextView tvDesc;
        final TextView tvStats;
        final Button btnStudy;

        DeckViewHolder(@NonNull View itemView) {
            super(itemView);
            tvName = itemView.findViewById(R.id.tvAnkiItemDeckName);
            tvDesc = itemView.findViewById(R.id.tvAnkiItemDeckDesc);
            tvStats = itemView.findViewById(R.id.tvAnkiItemDeckStats);
            btnStudy = itemView.findViewById(R.id.btnAnkiItemStudy);
        }
    }
}
