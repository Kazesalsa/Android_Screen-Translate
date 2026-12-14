package com.dack.screentranslate.feature_anki.ui;

import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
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
import com.dack.screentranslate.common.model.Deck;
import com.dack.screentranslate.common.utils.AppExecutors;
import com.dack.screentranslate.common.utils.DataCallback;
import com.dack.screentranslate.feature_anki.AnkiBackendFacade;
import com.dack.screentranslate.feature_dictionary.DictionaryModule;
import com.dack.screentranslate.feature_dictionary.data.local.dao.AppDatabase;
import com.dack.screentranslate.feature_dictionary.viewmodel.ResultCallback;
import com.google.firebase.Timestamp;

import java.util.ArrayList;
import java.util.List;

/**
 * Tab Học Anki (TV4): hiển thị danh sách bộ thẻ (Deck), tạo/xóa bộ thẻ,
 * bật nhắc ôn tập tức thì và mở phiên học Flashcard SRS ({@link FlashcardSessionActivity}).
 */
public class StudyFragment extends Fragment {

    private TextView tvDeckCount;
    private ProgressBar progressDecks;
    private TextView tvEmpty;
    private DeckAdapter adapter;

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

        tvDeckCount = view.findViewById(R.id.tvAnkiDeckCount);
        progressDecks = view.findViewById(R.id.progressAnkiDecks);
        tvEmpty = view.findViewById(R.id.tvAnkiEmpty);

        RecyclerView rvDecks = view.findViewById(R.id.rvAnkiDecks);
        rvDecks.setLayoutManager(new LinearLayoutManager(requireContext()));
        adapter = new DeckAdapter();
        rvDecks.setAdapter(adapter);

        view.findViewById(R.id.btnAnkiNewDeck).setOnClickListener(v -> showCreateDeckDialog());
        view.findViewById(R.id.btnAnkiRefresh).setOnClickListener(v -> loadDecks());
        view.findViewById(R.id.btnAnkiTestReminder).setOnClickListener(v -> {
            try {
                String userId = resolveCurrentUserId();
                AnkiBackendFacade.getInstance().triggerImmediateReminder(requireContext(), userId);
                Toast.makeText(requireContext(),
                        "Đã kích hoạt kiểm tra nhắc ôn tập trong nền (WorkManager).",
                        Toast.LENGTH_SHORT).show();
            } catch (Exception e) {
                Toast.makeText(requireContext(),
                        "Nhắc ôn tập cần kết nối Firebase: " + e.getMessage(),
                        Toast.LENGTH_SHORT).show();
            }
        });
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
                public void onSuccess(List<Deck> data) {
                    if (!isAdded()) {
                        return;
                    }
                    if (data != null && !data.isEmpty()) {
                        renderDecks(data);
                    } else {
                        // Fallback đọc từ Room cục bộ nếu Firestore chưa đồng bộ
                        loadDecksFromLocalFallback();
                    }
                }

                @Override
                public void onError(Exception e) {
                    if (isAdded()) {
                        loadDecksFromLocalFallback();
                    }
                }
            });
        } catch (Exception e) {
            loadDecksFromLocalFallback();
        }
    }

    private void loadDecksFromLocalFallback() {
        DictionaryModule.getInstance(requireContext()).getVocabRepository()
                .getDecks(new ResultCallback<List<Deck>>() {
                    @Override
                    public void onSuccess(@Nullable List<Deck> data) {
                        if (isAdded()) {
                            renderDecks(data != null ? data : new ArrayList<>());
                        }
                    }

                    @Override
                    public void onError(@NonNull Exception e) {
                        if (isAdded()) {
                            renderDecks(new ArrayList<>());
                        }
                    }
                });
    }

    private void renderDecks(@NonNull List<Deck> decks) {
        progressDecks.setVisibility(View.GONE);
        adapter.submitList(decks);
        tvDeckCount.setText("Tổng số bộ thẻ sẵn sàng ôn tập: " + decks.size());
        tvEmpty.setVisibility(decks.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void showCreateDeckDialog() {
        LinearLayout container = new LinearLayout(requireContext());
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(48, 24, 48, 8);

        EditText etName = new EditText(requireContext());
        etName.setHint("Tên bộ thẻ (vd: IELTS, Anime N3…)");
        container.addView(etName);

        EditText etDesc = new EditText(requireContext());
        etDesc.setHint("Mô tả bộ thẻ (tùy chọn)");
        container.addView(etDesc);

        new AlertDialog.Builder(requireContext())
                .setTitle("Tạo bộ thẻ Anki mới")
                .setView(container)
                .setPositiveButton(R.string.common_save, (d, which) -> {
                    String name = etName.getText().toString().trim();
                    if (name.isEmpty()) {
                        Toast.makeText(requireContext(), "Vui lòng nhập tên bộ thẻ.", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    String desc = etDesc.getText().toString().trim();
                    createDeck(name, desc);
                })
                .setNegativeButton(R.string.common_cancel, null)
                .show();
    }

    private void createDeck(@NonNull String name, @NonNull String desc) {
        String userId = resolveCurrentUserId();
        Deck deck = new Deck(null, userId, null, name, desc, Timestamp.now());
        try {
            AnkiBackendFacade.getInstance().createDeck(deck, new DataCallback<Deck>() {
                @Override
                public void onSuccess(Deck data) {
                    if (isAdded()) {
                        Toast.makeText(requireContext(), "Đã tạo bộ thẻ \"" + name + "\"!", Toast.LENGTH_SHORT).show();
                        loadDecks();
                    }
                }

                @Override
                public void onError(Exception e) {
                    createDeckLocalFallback(name, desc);
                }
            });
        } catch (Exception e) {
            createDeckLocalFallback(name, desc);
        }
    }

    private void createDeckLocalFallback(@NonNull String name, @NonNull String desc) {
        DictionaryModule.getInstance(requireContext()).getVocabRepository()
                .createDeck(name, null, desc, new ResultCallback<Deck>() {
                    @Override
                    public void onSuccess(@Nullable Deck data) {
                        if (isAdded()) {
                            Toast.makeText(requireContext(), "Đã tạo bộ thẻ cục bộ \"" + name + "\"!", Toast.LENGTH_SHORT).show();
                            loadDecks();
                        }
                    }

                    @Override
                    public void onError(@NonNull Exception e) {
                        if (isAdded()) {
                            Toast.makeText(requireContext(), "Lỗi tạo bộ thẻ: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                        }
                    }
                });
    }

    private void confirmDeleteDeck(@NonNull Deck deck) {
        if (deck.getId() == null) {
            return;
        }
        new AlertDialog.Builder(requireContext())
                .setTitle("Xóa bộ thẻ \"" + deck.getName() + "\"?")
                .setMessage("Thao tác này sẽ xóa toàn bộ từ vựng và thẻ trong bộ thẻ này.")
                .setPositiveButton(R.string.common_delete, (d, w) -> {
                    try {
                        AnkiBackendFacade.getInstance().deleteDeck(deck.getId(), new DataCallback<Void>() {
                            @Override
                            public void onSuccess(Void data) {
                                deleteDeckLocalFallback(deck.getId(), false);
                            }

                            @Override
                            public void onError(Exception e) {
                                deleteDeckLocalFallback(deck.getId(), true);
                            }
                        });
                    } catch (Exception e) {
                        deleteDeckLocalFallback(deck.getId(), true);
                    }
                })
                .setNegativeButton(R.string.common_cancel, null)
                .show();
    }

    private void deleteDeckLocalFallback(@NonNull String deckId, boolean showToast) {
        if (!isAdded()) {
            return;
        }
        android.content.Context appContext = requireContext().getApplicationContext();
        AppExecutors.getInstance().diskIO().execute(() -> {
            try {
                AppDatabase.getInstance(appContext).deckDao()
                        .markPendingDelete(deckId, System.currentTimeMillis());
            } catch (Exception ignored) {
            }
            AppExecutors.getInstance().mainThread().execute(() -> {
                if (isAdded()) {
                    Toast.makeText(requireContext(),
                            showToast ? "Đã xóa bộ thẻ cục bộ." : "Đã xóa bộ thẻ.",
                            Toast.LENGTH_SHORT).show();
                    loadDecks();
                }
            });
        });
    }

    private final class DeckAdapter extends RecyclerView.Adapter<DeckViewHolder> {

        private final List<Deck> decks = new ArrayList<>();

        void submitList(@NonNull List<Deck> newDecks) {
            decks.clear();
            decks.addAll(newDecks);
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
            Deck deck = decks.get(position);
            holder.tvName.setText(deck.getName());
            String desc = deck.getDescription();
            holder.tvDesc.setText(desc != null && !desc.trim().isEmpty()
                    ? desc : "Bấm “Học ngay” để bắt đầu phiên ôn tập SRS");

            View.OnClickListener openStudy = v -> {
                if (deck.getId() == null) {
                    return;
                }
                Intent intent = new Intent(requireContext(), FlashcardSessionActivity.class);
                intent.putExtra(FlashcardSessionActivity.EXTRA_DECK_ID, deck.getId());
                intent.putExtra(FlashcardSessionActivity.EXTRA_DECK_NAME, deck.getName());
                startActivity(intent);
            };
            holder.btnStudy.setOnClickListener(openStudy);
            holder.itemView.setOnClickListener(openStudy);
            holder.itemView.setOnLongClickListener(v -> {
                confirmDeleteDeck(deck);
                return true;
            });
        }

        @Override
        public int getItemCount() {
            return decks.size();
        }
    }

    private static final class DeckViewHolder extends RecyclerView.ViewHolder {
        final TextView tvName;
        final TextView tvDesc;
        final Button btnStudy;

        DeckViewHolder(@NonNull View itemView) {
            super(itemView);
            tvName = itemView.findViewById(R.id.tvAnkiItemDeckName);
            tvDesc = itemView.findViewById(R.id.tvAnkiItemDeckDesc);
            btnStudy = itemView.findViewById(R.id.btnAnkiItemStudy);
        }
    }
}
