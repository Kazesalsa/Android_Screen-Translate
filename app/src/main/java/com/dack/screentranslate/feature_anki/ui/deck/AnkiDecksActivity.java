package com.dack.screentranslate.feature_anki.ui.deck;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.dack.screentranslate.R;
import com.dack.screentranslate.common.model.Deck;
import com.dack.screentranslate.common.utils.DataCallback;
import com.dack.screentranslate.common.utils.WindowInsetsHelper;
import com.dack.screentranslate.feature_anki.AnkiBackendFacade;
import com.dack.screentranslate.feature_anki.srs.DeckStudyStats;
import com.dack.screentranslate.feature_anki.ui.AnkiDataBridge;
import com.dack.screentranslate.feature_anki.ui.AnkiUiMotion;
import com.dack.screentranslate.feature_anki.ui.FlashcardSessionActivity;
import com.dack.screentranslate.feature_anki.ui.card_manage.AnkiCardsActivity;
import com.dack.screentranslate.feature_dictionary.DictionaryModule;
import com.dack.screentranslate.feature_dictionary.viewmodel.ResultCallback;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.Timestamp;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class AnkiDecksActivity extends AppCompatActivity {

    private static final class VisibleDeckRow {
        final Deck deck;
        final int depth;
        final int childrenCount;
        final boolean expanded;

        VisibleDeckRow(@NonNull Deck deck, int depth, int childrenCount, boolean expanded) {
            this.deck = deck;
            this.depth = depth;
            this.childrenCount = childrenCount;
            this.expanded = expanded;
        }
    }

    private ProgressBar progressBar;
    private View layoutEmpty;
    private DeckTreeAdapter adapter;

    private final List<Deck> orderedDecks = new ArrayList<>();
    private final List<Deck> rootDecks = new ArrayList<>();
    private final Map<String, List<Deck>> childrenMap = new HashMap<>();
    private final Map<String, DeckStudyStats> statsMap = new HashMap<>();
    private final Set<String> expandedDeckIds = new HashSet<>();
    private final List<VisibleDeckRow> visibleRows = new ArrayList<>();

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.anki_activity_decks);
        WindowInsetsHelper.setupActivityEdgeToEdge(
                this,
                findViewById(R.id.topBarAnkiDecks),
                findViewById(R.id.bottomBarAnkiDecks)
        );

        progressBar = findViewById(R.id.progressAnkiDecks);
        layoutEmpty = findViewById(R.id.layoutAnkiDecksEmpty);

        RecyclerView rv = findViewById(R.id.rvAnkiDecksList);
        rv.setLayoutManager(new LinearLayoutManager(this));
        adapter = new DeckTreeAdapter();
        rv.setAdapter(adapter);

        findViewById(R.id.btnDecksBack).setOnClickListener(v -> finish());
        View btnRefresh = findViewById(R.id.btnDecksRefresh);
        btnRefresh.setOnClickListener(v -> {
            AnkiUiMotion.animateRefreshSpin(btnRefresh);
            loadDecks();
        });
        View fabAdd = findViewById(R.id.fabAnkiAddDeck);
        fabAdd.setOnClickListener(v ->
                showDeckEditorDialog(this, orderedDecks, null, null, this::loadDecks)
        );
        AnkiUiMotion.attachPressBounce(fabAdd);
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadDecks();
    }

    private void loadDecks() {
        progressBar.setVisibility(View.VISIBLE);
        String userId = AnkiDataBridge.resolveCurrentUserId(this);
        AnkiDataBridge.loadDeckTreeWithStats(this, userId, new AnkiDataBridge.DeckTreeCallback() {
            @Override
            public void onLoaded(@NonNull AnkiDataBridge.DeckTreeSnapshot snapshot) {
                if (isFinishing()) {
                    return;
                }
                progressBar.setVisibility(View.GONE);
                orderedDecks.clear();
                orderedDecks.addAll(snapshot.orderedDecks);
                rootDecks.clear();
                rootDecks.addAll(snapshot.rootDecks);
                childrenMap.clear();
                childrenMap.putAll(snapshot.childrenMap);
                statsMap.clear();
                statsMap.putAll(snapshot.statsMap);

                rebuildVisibleRows();
            }

            @Override
            public void onError(@NonNull Exception e) {
                if (isFinishing()) {
                    return;
                }
                progressBar.setVisibility(View.GONE);
                Toast.makeText(AnkiDecksActivity.this,
                        e.getMessage() != null ? e.getMessage() : "Không thể tải danh sách bộ thẻ.",
                        Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void rebuildVisibleRows() {
        visibleRows.clear();
        Set<String> visited = new HashSet<>();
        for (Deck root : rootDecks) {
            appendVisibleTree(root, 0, visited);
        }
        adapter.notifyDataSetChanged();
        layoutEmpty.setVisibility(visibleRows.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void appendVisibleTree(@NonNull Deck deck, int depth, @NonNull Set<String> visited) {
        if (deck.getId() == null || !visited.add(deck.getId())) {
            return;
        }
        List<Deck> children = childrenMap.get(deck.getId());
        int count = children != null ? children.size() : 0;
        boolean expanded = count > 0 && expandedDeckIds.contains(deck.getId());
        visibleRows.add(new VisibleDeckRow(deck, depth, count, expanded));

        if (expanded && children != null) {
            for (Deck child : children) {
                appendVisibleTree(child, depth + 1, visited);
            }
        }
    }

    private void toggleExpandDeck(@NonNull String deckId) {
        if (expandedDeckIds.contains(deckId)) {
            expandedDeckIds.remove(deckId);
        } else {
            expandedDeckIds.add(deckId);
        }
        rebuildVisibleRows();
    }

    private void confirmDeleteDeck(@NonNull Deck deck) {
        if (deck.getId() == null) {
            return;
        }
        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle("Xóa bộ thẻ \"" + deck.getName() + "\"?")
                .setMessage("Toàn bộ bộ thẻ con, từ vựng và thẻ học bên trong sẽ bị xóa vĩnh viễn.")
                .setPositiveButton(R.string.common_delete, null)
                .setNegativeButton(R.string.common_cancel, null)
                .create();

        dialog.setOnShowListener(d -> {
            Button positive = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            positive.setTextColor(getColor(R.color.status_danger));
            positive.setOnClickListener(v -> {
                positive.setEnabled(false);
                try {
                    AnkiBackendFacade.getInstance().deleteDeck(deck.getId(), new DataCallback<Void>() {
                        @Override
                        public void onSuccess(Void result) {
                            AnkiDataBridge.syncDeckDeletedLocal(AnkiDecksActivity.this, deck.getId());
                            expandedDeckIds.remove(deck.getId());
                            if (!isFinishing()) {
                                dialog.dismiss();
                                Toast.makeText(AnkiDecksActivity.this,
                                        "Đã xóa bộ thẻ \"" + deck.getName() + "\".",
                                        Toast.LENGTH_SHORT).show();
                                loadDecks();
                            }
                        }

                        @Override
                        public void onError(Exception e) {
                            AnkiDataBridge.syncDeckDeletedLocal(AnkiDecksActivity.this, deck.getId());
                            expandedDeckIds.remove(deck.getId());
                            if (!isFinishing()) {
                                dialog.dismiss();
                                Toast.makeText(AnkiDecksActivity.this,
                                        "Đã xóa bộ thẻ \"" + deck.getName() + "\".",
                                        Toast.LENGTH_SHORT).show();
                                loadDecks();
                            }
                        }
                    });
                } catch (Exception e) {
                    AnkiDataBridge.syncDeckDeletedLocal(AnkiDecksActivity.this, deck.getId());
                    dialog.dismiss();
                    loadDecks();
                }
            });
        });
        dialog.show();
    }

    public static void showDeckEditorDialog(@NonNull Context context,
                                            @NonNull List<Deck> allDecks,
                                            @Nullable Deck editingDeck,
                                            @Nullable String preselectedParentId,
                                            @Nullable Runnable onChanged) {
        View view = LayoutInflater.from(context).inflate(R.layout.anki_dialog_deck, null);
        TextInputLayout tilName = view.findViewById(R.id.tilDeckDialogName);
        TextInputEditText etName = view.findViewById(R.id.etDeckDialogName);
        TextInputEditText etDesc = view.findViewById(R.id.etDeckDialogDesc);
        Spinner spinnerParent = view.findViewById(R.id.spinnerDeckDialogParent);

        boolean isEdit = editingDeck != null;
        Set<String> excludedIds = new HashSet<>();
        if (isEdit && editingDeck.getId() != null) {
            collectSelfAndDescendants(allDecks, editingDeck.getId(), excludedIds);
            etName.setText(editingDeck.getName());
            if (editingDeck.getDescription() != null) {
                etDesc.setText(editingDeck.getDescription());
            }
        }

        List<String> parentLabels = new ArrayList<>();
        List<String> parentIds = new ArrayList<>();
        parentLabels.add("Không có (Bộ thẻ gốc)");
        parentIds.add(null);

        String targetParent = isEdit ? editingDeck.getParentDeckId() : preselectedParentId;
        int selectedIndex = 0;

        for (Deck candidate : allDecks) {
            if (candidate == null || candidate.getId() == null || excludedIds.contains(candidate.getId())) {
                continue;
            }
            parentLabels.add(candidate.getName());
            parentIds.add(candidate.getId());
            if (targetParent != null && targetParent.equals(candidate.getId())) {
                selectedIndex = parentIds.size() - 1;
            }
        }

        ArrayAdapter<String> spinnerAdapter = new ArrayAdapter<>(
                context, android.R.layout.simple_spinner_dropdown_item, parentLabels);
        spinnerParent.setAdapter(spinnerAdapter);
        spinnerParent.setSelection(selectedIndex, false);

        AlertDialog dialog = new MaterialAlertDialogBuilder(context)
                .setTitle(isEdit ? "Sửa bộ thẻ" : "Tạo bộ thẻ mới")
                .setView(view)
                .setPositiveButton(R.string.common_save, null)
                .setNegativeButton(R.string.common_cancel, null)
                .create();

        dialog.setOnShowListener(d -> {
            Button positive = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            positive.setOnClickListener(v -> {
                String name = etName.getText() != null ? etName.getText().toString().trim() : "";
                String desc = etDesc.getText() != null ? etDesc.getText().toString().trim() : "";
                if (name.isEmpty()) {
                    tilName.setError("Tên bộ thẻ không được để trống");
                    return;
                }
                tilName.setError(null);
                positive.setEnabled(false);

                int pos = spinnerParent.getSelectedItemPosition();
                String selectedParentId = (pos >= 0 && pos < parentIds.size()) ? parentIds.get(pos) : null;
                String finalDesc = desc.isEmpty() ? null : desc;

                if (isEdit) {
                    Deck updated = new Deck(
                            editingDeck.getId(),
                            editingDeck.getUserId(),
                            selectedParentId,
                            name,
                            finalDesc,
                            editingDeck.getCreatedAt()
                    );
                    try {
                        AnkiBackendFacade.getInstance().updateDeck(updated, new DataCallback<Void>() {
                            @Override
                            public void onSuccess(Void result) {
                                AnkiDataBridge.syncDeckUpsertLocal(context, updated);
                                dialog.dismiss();
                                Toast.makeText(context, "Đã cập nhật bộ thẻ.", Toast.LENGTH_SHORT).show();
                                if (onChanged != null) {
                                    onChanged.run();
                                }
                            }

                            @Override
                            public void onError(Exception e) {
                                positive.setEnabled(true);
                                Toast.makeText(context,
                                        e.getMessage() != null ? e.getMessage() : "Không thể cập nhật bộ thẻ.",
                                        Toast.LENGTH_SHORT).show();
                            }
                        });
                    } catch (Exception e) {
                        AnkiDataBridge.syncDeckUpsertLocal(context, updated);
                        dialog.dismiss();
                        if (onChanged != null) {
                            onChanged.run();
                        }
                    }
                } else {
                    String userId = AnkiDataBridge.resolveCurrentUserId(context);
                    Deck newDeck = new Deck(null, userId, selectedParentId, name, finalDesc, Timestamp.now());
                    try {
                        AnkiBackendFacade.getInstance().createDeck(newDeck, new DataCallback<Deck>() {
                            @Override
                            public void onSuccess(Deck created) {
                                if (created != null) {
                                    AnkiDataBridge.syncDeckUpsertLocal(context, created);
                                }
                                if (selectedParentId != null && context instanceof AnkiDecksActivity) {
                                    ((AnkiDecksActivity) context).expandedDeckIds.add(selectedParentId);
                                }
                                dialog.dismiss();
                                Toast.makeText(context, "Đã tạo bộ thẻ \"" + name + "\".", Toast.LENGTH_SHORT).show();
                                if (onChanged != null) {
                                    onChanged.run();
                                }
                            }

                            @Override
                            public void onError(Exception e) {
                                createDeckOfflineFallback(context, name, selectedParentId, finalDesc,
                                        dialog, positive, onChanged);
                            }
                        });
                    } catch (Exception e) {
                        createDeckOfflineFallback(context, name, selectedParentId, finalDesc,
                                dialog, positive, onChanged);
                    }
                }
            });
        });

        dialog.show();
    }

    private static void createDeckOfflineFallback(@NonNull Context context,
                                                  @NonNull String name,
                                                  @Nullable String parentId,
                                                  @Nullable String desc,
                                                  @NonNull AlertDialog dialog,
                                                  @NonNull Button positive,
                                                  @Nullable Runnable onChanged) {
        DictionaryModule.getInstance(context).getVocabRepository()
                .createDeck(name, parentId, desc, new ResultCallback<Deck>() {
                    @Override
                    public void onSuccess(@Nullable Deck data) {
                        if (parentId != null && context instanceof AnkiDecksActivity) {
                            ((AnkiDecksActivity) context).expandedDeckIds.add(parentId);
                        }
                        dialog.dismiss();
                        Toast.makeText(context, "Đã tạo bộ thẻ \"" + name + "\".", Toast.LENGTH_SHORT).show();
                        if (onChanged != null) {
                            onChanged.run();
                        }
                    }

                    @Override
                    public void onError(@NonNull Exception e) {
                        positive.setEnabled(true);
                        Toast.makeText(context,
                                e.getMessage() != null ? e.getMessage() : "Không thể tạo bộ thẻ.",
                                Toast.LENGTH_SHORT).show();
                    }
                });
    }

    private static void collectSelfAndDescendants(@NonNull List<Deck> decks,
                                                  @NonNull String rootId,
                                                  @NonNull Set<String> out) {
        if (!out.add(rootId)) {
            return;
        }
        for (Deck d : decks) {
            if (d != null && d.getId() != null && rootId.equals(d.getParentDeckId())) {
                collectSelfAndDescendants(decks, d.getId(), out);
            }
        }
    }

    private final class DeckTreeAdapter extends RecyclerView.Adapter<DeckViewHolder> {

        @NonNull
        @Override
        public DeckViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.anki_item_deck, parent, false);
            return new DeckViewHolder(v);
        }

        @Override
        public void onBindViewHolder(@NonNull DeckViewHolder holder, int position) {
            VisibleDeckRow row = visibleRows.get(position);
            Deck deck = row.deck;
            int depth = row.depth;

            float density = holder.itemView.getResources().getDisplayMetrics().density;
            ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) holder.itemView.getLayoutParams();
            lp.setMarginStart(Math.round(Math.min(depth, 4) * 20f * density));
            holder.itemView.setLayoutParams(lp);

            if (depth == 0) {
                holder.cardRow.setCardBackgroundColor(getColor(R.color.card_bg));
                holder.cardRow.setStrokeColor(getColor(R.color.border_subtle));
                holder.cardRow.setCardElevation(2f * density);
                holder.viewChildStripe.setVisibility(View.GONE);
                holder.ivFolderIcon.setVisibility(View.VISIBLE);
                holder.tvChildTag.setVisibility(View.GONE);
                holder.tvName.setTextSize(16f);
            } else {
                holder.cardRow.setCardBackgroundColor(getColor(R.color.surface_subtle));
                holder.cardRow.setStrokeColor(getColor(R.color.brand_primary_container));
                holder.cardRow.setCardElevation(0f);
                holder.viewChildStripe.setVisibility(View.VISIBLE);
                holder.ivFolderIcon.setVisibility(View.GONE);
                holder.tvChildTag.setVisibility(View.VISIBLE);
                holder.tvName.setTextSize(14.5f);
            }

            holder.tvName.setText(deck.getName());

            String desc = deck.getDescription();
            if (desc != null && !desc.trim().isEmpty()) {
                holder.tvDesc.setVisibility(View.VISIBLE);
                holder.tvDesc.setText(desc.trim());
            } else {
                holder.tvDesc.setVisibility(View.GONE);
            }

            DeckStudyStats stats = deck.getId() != null ? statsMap.get(deck.getId()) : null;
            int newCount = stats != null ? stats.getNewCount() : 0;
            int relearnCount = stats != null ? stats.getRelearningDueCount() : 0;
            int reviewCount = stats != null ? stats.getReviewDueCount() : 0;
            int totalCount = stats != null ? stats.getTotalCount() : 0;

            holder.tvNewCount.setText(newCount + " mới");
            holder.tvRelearnCount.setText(relearnCount + " học lại");
            holder.tvReviewCount.setText(reviewCount + " ôn");
            holder.tvTotalCount.setText(totalCount + " thẻ");

            if (row.childrenCount > 0 && deck.getId() != null) {
                holder.btnExpandToggle.setVisibility(View.VISIBLE);
                holder.tvChildrenCount.setText(row.childrenCount + " bộ con");
                holder.ivExpandChevron.setRotation(row.expanded ? 0f : -90f);
                View.OnClickListener toggleListener = v -> toggleExpandDeck(deck.getId());
                holder.btnExpandToggle.setOnClickListener(toggleListener);
                holder.layoutHeaderRow.setOnClickListener(toggleListener);
            } else {
                holder.btnExpandToggle.setVisibility(View.GONE);
                holder.btnExpandToggle.setOnClickListener(null);
                holder.layoutHeaderRow.setOnClickListener(null);
            }

            holder.btnStudyNow.setOnClickListener(v -> {
                if (deck.getId() == null) {
                    return;
                }
                Intent intent = new Intent(AnkiDecksActivity.this, FlashcardSessionActivity.class);
                intent.putExtra(FlashcardSessionActivity.EXTRA_DECK_ID, deck.getId());
                intent.putExtra(FlashcardSessionActivity.EXTRA_DECK_NAME, deck.getName());
                intent.putExtra(FlashcardSessionActivity.EXTRA_INCLUDE_SUB_DECKS, true);
                startActivity(intent);
            });

            holder.btnViewCards.setOnClickListener(v -> {
                if (deck.getId() == null) {
                    return;
                }
                Intent intent = new Intent(AnkiDecksActivity.this, AnkiCardsActivity.class);
                intent.putExtra(AnkiCardsActivity.EXTRA_DECK_ID, deck.getId());
                startActivity(intent);
            });

            AnkiUiMotion.attachPressBounce(holder.btnStudyNow, holder.btnViewCards);

            holder.btnEdit.setOnClickListener(v ->
                    showDeckEditorDialog(AnkiDecksActivity.this, orderedDecks, deck, null, AnkiDecksActivity.this::loadDecks)
            );
            holder.btnDelete.setOnClickListener(v -> confirmDeleteDeck(deck));
        }

        @Override
        public int getItemCount() {
            return visibleRows.size();
        }
    }

    private static final class DeckViewHolder extends RecyclerView.ViewHolder {
        final MaterialCardView cardRow;
        final View viewChildStripe;
        final View layoutHeaderRow;
        final ImageView ivFolderIcon;
        final TextView tvName;
        final TextView tvChildTag;
        final TextView tvDesc;
        final TextView tvNewCount;
        final TextView tvRelearnCount;
        final TextView tvReviewCount;
        final TextView tvTotalCount;
        final View btnExpandToggle;
        final TextView tvChildrenCount;
        final ImageView ivExpandChevron;
        final Button btnStudyNow;
        final Button btnViewCards;
        final ImageButton btnEdit;
        final ImageButton btnDelete;

        DeckViewHolder(@NonNull View itemView) {
            super(itemView);
            cardRow = itemView.findViewById(R.id.cardAnkiDeckRow);
            viewChildStripe = itemView.findViewById(R.id.viewDeckChildStripe);
            layoutHeaderRow = itemView.findViewById(R.id.layoutDeckHeaderRow);
            ivFolderIcon = itemView.findViewById(R.id.ivDeckFolderIcon);
            tvName = itemView.findViewById(R.id.tvAnkiItemDeckName);
            tvChildTag = itemView.findViewById(R.id.tvDeckChildTag);
            tvDesc = itemView.findViewById(R.id.tvAnkiItemDeckDesc);
            tvNewCount = itemView.findViewById(R.id.tvDeckNewCount);
            tvRelearnCount = itemView.findViewById(R.id.tvDeckRelearnCount);
            tvReviewCount = itemView.findViewById(R.id.tvDeckReviewCount);
            tvTotalCount = itemView.findViewById(R.id.tvDeckTotalCount);
            btnExpandToggle = itemView.findViewById(R.id.btnDeckExpandToggle);
            tvChildrenCount = itemView.findViewById(R.id.tvDeckChildrenCount);
            ivExpandChevron = itemView.findViewById(R.id.ivDeckExpandChevron);
            btnStudyNow = itemView.findViewById(R.id.btnDeckStudyNow);
            btnViewCards = itemView.findViewById(R.id.btnDeckViewCards);
            btnEdit = itemView.findViewById(R.id.btnDeckEdit);
            btnDelete = itemView.findViewById(R.id.btnDeckDelete);
        }
    }
}
