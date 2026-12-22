package com.dack.screentranslate.feature_anki.ui.card_manage;

import android.content.res.ColorStateList;
import android.database.Cursor;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.RadioButton;
import android.widget.RadioGroup;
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
import com.dack.screentranslate.common.model.Card;
import com.dack.screentranslate.common.model.Deck;
import com.dack.screentranslate.common.model.Flag;
import com.dack.screentranslate.common.model.Note;
import com.dack.screentranslate.common.model.enums.CardStatus;
import com.dack.screentranslate.common.model.enums.CardType;
import com.dack.screentranslate.common.utils.AppExecutors;
import com.dack.screentranslate.common.utils.DataCallback;
import com.dack.screentranslate.common.utils.PrefsManager;
import com.dack.screentranslate.common.utils.SrsUiFormatter;
import com.dack.screentranslate.common.utils.TtsLocaleHelper;
import com.dack.screentranslate.common.utils.WindowInsetsHelper;
import com.dack.screentranslate.feature_anki.AnkiBackendFacade;
import com.dack.screentranslate.feature_anki.audio.AnkiTtsManager;
import com.dack.screentranslate.feature_anki.ui.AnkiDataBridge;
import com.dack.screentranslate.feature_anki.ui.AnkiUiMotion;
import com.dack.screentranslate.feature_anki.ui.deck.AnkiDecksActivity;
import com.dack.screentranslate.feature_dictionary.data.local.dao.AppDatabase;
import com.dack.screentranslate.feature_dictionary.data.local.entity.CardEntity;
import com.dack.screentranslate.feature_dictionary.data.local.entity.NoteEntity;
import com.dack.screentranslate.feature_dictionary.data.mapper.DictionaryEntityMapper;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.switchmaterial.SwitchMaterial;
import com.google.firebase.Timestamp;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

public class AnkiCardsActivity extends AppCompatActivity {

    public static final String EXTRA_DECK_ID = "extra_deck_id";
    public static final String EXTRA_FLAG_ID = "extra_flag_id";

    private static final class NoteCardGroup {
        final Note note;
        final List<Card> cards;

        NoteCardGroup(@NonNull Note note, @NonNull List<Card> cards) {
            this.note = note;
            this.cards = cards;
        }
    }

    private Spinner spinnerDeck;
    private Spinner spinnerFlag;
    private EditText etSearch;
    private ImageButton btnClearSearch;
    private ProgressBar progressBar;
    private View layoutEmpty;
    private NoteCardAdapter adapter;

    private final List<Deck> orderedDecks = new ArrayList<>();
    private final Map<String, Integer> deckDepthMap = new HashMap<>();
    private final Map<String, String> deckNameById = new HashMap<>();
    private final List<String> spinnerDeckIds = new ArrayList<>();

    private final List<Flag> userFlags = new ArrayList<>();
    private final Map<String, Flag> flagById = new HashMap<>();
    private final List<String> spinnerFlagIds = new ArrayList<>();

    private final List<NoteCardGroup> loadedGroups = new ArrayList<>();
    private final List<NoteCardGroup> displayedGroups = new ArrayList<>();

    @Nullable
    private String selectedDeckId;
    @Nullable
    private String selectedFlagId;
    private String searchQuery = "";
    private boolean suppressSpinnerEvents = false;

    @Nullable
    private AnkiTtsManager ttsManager;
    private final SimpleDateFormat dueDateFormat = new SimpleDateFormat("dd/MM/yyyy", Locale.getDefault());
    private final SimpleDateFormat dueDateTimeFormat = new SimpleDateFormat("HH:mm dd/MM", Locale.getDefault());

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.anki_activity_cards);
        WindowInsetsHelper.setupActivityEdgeToEdge(
                this,
                findViewById(R.id.topBarAnkiCards),
                findViewById(R.id.bottomBarAnkiCards)
        );

        selectedDeckId = getIntent().getStringExtra(EXTRA_DECK_ID);
        selectedFlagId = getIntent().getStringExtra(EXTRA_FLAG_ID);
        if (selectedFlagId != null && !selectedFlagId.trim().isEmpty()) {
            selectedDeckId = null;
        }

        spinnerDeck = findViewById(R.id.spinnerCardsDeck);
        spinnerFlag = findViewById(R.id.spinnerCardsFlag);
        etSearch = findViewById(R.id.etCardsSearch);
        btnClearSearch = findViewById(R.id.btnCardsClearSearch);
        progressBar = findViewById(R.id.progressAnkiCards);
        layoutEmpty = findViewById(R.id.layoutAnkiCardsEmpty);

        RecyclerView rv = findViewById(R.id.rvAnkiNotesCards);
        rv.setLayoutManager(new LinearLayoutManager(this));
        adapter = new NoteCardAdapter();
        rv.setAdapter(adapter);

        ttsManager = new AnkiTtsManager(this);

        findViewById(R.id.btnCardsBack).setOnClickListener(v -> finish());
        View btnRefresh = findViewById(R.id.btnCardsRefresh);
        btnRefresh.setOnClickListener(v -> {
            AnkiUiMotion.animateRefreshSpin(btnRefresh);
            loadFiltersAndData();
        });
        View fabAdd = findViewById(R.id.fabAnkiAddNote);
        fabAdd.setOnClickListener(v -> handleAddNoteClick());
        AnkiUiMotion.attachPressBounce(fabAdd);

        btnClearSearch.setOnClickListener(v -> etSearch.setText(""));
        etSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                searchQuery = s != null ? s.toString().trim().toLowerCase(Locale.ROOT) : "";
                btnClearSearch.setVisibility(searchQuery.isEmpty() ? View.GONE : View.VISIBLE);
                applyLocalSearchFilter();
            }
        });

        spinnerDeck.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (suppressSpinnerEvents || position < 0 || position >= spinnerDeckIds.size()) {
                    return;
                }
                String newDeckId = spinnerDeckIds.get(position);
                if (!equalsNullable(selectedDeckId, newDeckId)) {
                    selectedDeckId = newDeckId;
                    loadNotesAndCards();
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });

        spinnerFlag.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (suppressSpinnerEvents || position < 0 || position >= spinnerFlagIds.size()) {
                    return;
                }
                String newFlagId = spinnerFlagIds.get(position);
                if (!equalsNullable(selectedFlagId, newFlagId)) {
                    selectedFlagId = newFlagId;
                    loadNotesAndCards();
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });

        loadFiltersAndData();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (ttsManager != null) {
            ttsManager.shutdown();
            ttsManager = null;
        }
    }

    private void handleAddNoteClick() {
        if (orderedDecks.isEmpty()) {
            new MaterialAlertDialogBuilder(this)
                    .setTitle("Chưa có bộ thẻ")
                    .setMessage("Tạo ít nhất một bộ thẻ trước khi thêm từ mới.")
                    .setPositiveButton("Tạo bộ thẻ", (d, w) ->
                            AnkiDecksActivity.showDeckEditorDialog(
                                    this, orderedDecks, null, null, this::loadFiltersAndData))
                    .setNegativeButton(R.string.common_cancel, null)
                    .show();
            return;
        }
        AnkiNoteEditorDialog.showCreate(this, orderedDecks, selectedDeckId, this::loadNotesAndCards);
    }

    private void loadFiltersAndData() {
        progressBar.setVisibility(View.VISIBLE);
        String userId = AnkiDataBridge.resolveCurrentUserId(this);

        final AtomicInteger pending = new AtomicInteger(2);
        Runnable onFiltersReady = () -> {
            if (pending.decrementAndGet() == 0 && !isFinishing()) {
                bindFilterSpinners();
                loadNotesAndCards();
            }
        };

        try {
            AnkiBackendFacade.getInstance().getFlagsByUser(userId, new DataCallback<List<Flag>>() {
                @Override
                public void onSuccess(List<Flag> flags) {
                    userFlags.clear();
                    flagById.clear();
                    if (flags != null) {
                        for (Flag f : flags) {
                            if (f != null && f.getId() != null) {
                                userFlags.add(f);
                                flagById.put(f.getId(), f);
                            }
                        }
                    }
                    onFiltersReady.run();
                }

                @Override
                public void onError(Exception e) {
                    onFiltersReady.run();
                }
            });
        } catch (Exception e) {
            onFiltersReady.run();
        }

        final boolean[] firstDeckCallback = {true};
        AnkiDataBridge.loadDeckTreeWithStats(this, userId, new AnkiDataBridge.DeckTreeCallback() {
            @Override
            public void onLoaded(@NonNull AnkiDataBridge.DeckTreeSnapshot snapshot) {
                orderedDecks.clear();
                orderedDecks.addAll(snapshot.orderedDecks);
                deckDepthMap.clear();
                deckDepthMap.putAll(snapshot.depthMap);
                deckNameById.clear();
                for (Deck d : snapshot.orderedDecks) {
                    if (d != null && d.getId() != null) {
                        deckNameById.put(d.getId(), d.getName());
                    }
                }
                if (firstDeckCallback[0]) {
                    firstDeckCallback[0] = false;
                    onFiltersReady.run();
                }
            }

            @Override
            public void onError(@NonNull Exception e) {
                if (firstDeckCallback[0]) {
                    firstDeckCallback[0] = false;
                    onFiltersReady.run();
                }
            }
        });
    }

    private void bindFilterSpinners() {
        suppressSpinnerEvents = true;

        List<String> deckLabels = new ArrayList<>();
        spinnerDeckIds.clear();
        deckLabels.add("Tất cả bộ thẻ");
        spinnerDeckIds.add(null);

        int deckSelection = 0;
        for (Deck d : orderedDecks) {
            if (d == null || d.getId() == null) {
                continue;
            }
            int depth = deckDepthMap.containsKey(d.getId()) ? deckDepthMap.get(d.getId()) : 0;
            StringBuilder prefix = new StringBuilder();
            for (int i = 0; i < Math.min(depth, 4); i++) {
                prefix.append("  ");
            }
            if (depth > 0) {
                prefix.append("↳ ");
            }
            deckLabels.add(prefix + d.getName());
            spinnerDeckIds.add(d.getId());
            if (selectedDeckId != null && selectedDeckId.equals(d.getId())) {
                deckSelection = spinnerDeckIds.size() - 1;
            }
        }
        if (deckSelection == 0) {
            selectedDeckId = null;
        }
        spinnerDeck.setAdapter(new ArrayAdapter<>(
                this, android.R.layout.simple_spinner_dropdown_item, deckLabels));
        spinnerDeck.setSelection(deckSelection, false);

        List<Flag> flagSpinnerItems = new ArrayList<>();
        spinnerFlagIds.clear();
        flagSpinnerItems.add(null);
        spinnerFlagIds.add(null);

        int flagSelection = 0;
        for (Flag f : userFlags) {
            flagSpinnerItems.add(f);
            spinnerFlagIds.add(f.getId());
            if (selectedFlagId != null && selectedFlagId.equals(f.getId())) {
                flagSelection = spinnerFlagIds.size() - 1;
            }
        }
        if (flagSelection == 0 && selectedFlagId != null) {
            Flag placeholder = new Flag();
            placeholder.setId(selectedFlagId);
            placeholder.setName("Cờ đã chọn");
            flagSpinnerItems.add(placeholder);
            spinnerFlagIds.add(selectedFlagId);
            flagSelection = spinnerFlagIds.size() - 1;
        }
        ArrayAdapter<Flag> flagAdapter = new ArrayAdapter<Flag>(this, R.layout.anki_item_flag_picker, flagSpinnerItems) {
            @NonNull
            @Override
            public View getView(int position, @Nullable View convertView, @NonNull ViewGroup parent) {
                return bindFlagSpinnerRow(position, convertView, parent, true);
            }

            @Override
            public View getDropDownView(int position, @Nullable View convertView, @NonNull ViewGroup parent) {
                return bindFlagSpinnerRow(position, convertView, parent, false);
            }

            @NonNull
            private View bindFlagSpinnerRow(int position, @Nullable View convertView,
                                            @NonNull ViewGroup parent, boolean compact) {
                View row = convertView != null
                        ? convertView
                        : LayoutInflater.from(getContext()).inflate(R.layout.anki_item_flag_picker, parent, false);
                if (compact) {
                    row.setMinimumHeight(0);
                    row.setPadding(6, 4, 6, 4);
                }
                ImageView ivIcon = row.findViewById(R.id.ivFlagPickerIcon);
                TextView tvName = row.findViewById(R.id.tvFlagPickerName);
                View tvCheck = row.findViewById(R.id.tvFlagPickerCheck);
                tvCheck.setVisibility(View.GONE);

                Flag item = getItem(position);
                if (item == null) {
                    ivIcon.setImageResource(R.drawable.ic_flag);
                    ivIcon.setImageTintList(ColorStateList.valueOf(getColor(R.color.text_muted)));
                    tvName.setText("Tất cả cờ");
                } else {
                    int color = AnkiDataBridge.parseHexOrDefault(item.getColorCode(), getColor(R.color.status_warning));
                    ivIcon.setImageResource(R.drawable.ic_flag);
                    ivIcon.setImageTintList(ColorStateList.valueOf(color));
                    tvName.setText(item.getName());
                }
                tvName.setTextSize(compact ? 13.5f : 14.5f);
                return row;
            }
        };
        spinnerFlag.setAdapter(flagAdapter);
        spinnerFlag.setSelection(flagSelection, false);

        suppressSpinnerEvents = false;
    }

    private void loadNotesAndCards() {
        progressBar.setVisibility(View.VISIBLE);
        final String targetDeckId = selectedDeckId;
        final String targetFlagId = selectedFlagId;

        AppExecutors.getInstance().diskIO().execute(() -> {
            Map<String, Note> localNotes = new LinkedHashMap<>();
            Map<String, Card> localCards = new LinkedHashMap<>();
            loadLocalNotesAndCards(targetDeckId, targetFlagId, localNotes, localCards);

            AppExecutors.getInstance().mainThread().execute(() -> {
                if (isFinishing()) {
                    return;
                }
                if (!localNotes.isEmpty() || !localCards.isEmpty()) {
                    mergeAndRender(localNotes, localCards, targetFlagId);
                }
                fetchRemoteAndMerge(targetDeckId, targetFlagId, localNotes, localCards);
            });
        });
    }

    private void loadLocalNotesAndCards(@Nullable String targetDeckId,
                                        @Nullable String targetFlagId,
                                        @NonNull Map<String, Note> notesOut,
                                        @NonNull Map<String, Card> cardsOut) {
        try {
            AppDatabase db = AppDatabase.getInstance(getApplicationContext());
            Set<String> noteIds = new LinkedHashSet<>();

            if (targetDeckId != null && !targetDeckId.isEmpty()) {
                try (Cursor c = db.query(
                        "SELECT id FROM notes WHERE deck_id = ? AND sync_status != 2 ORDER BY created_at DESC",
                        new Object[]{targetDeckId}
                )) {
                    while (c.moveToNext()) {
                        String id = c.getString(0);
                        if (id != null && !id.isEmpty()) {
                            noteIds.add(id);
                        }
                    }
                }
            } else if (targetFlagId != null && !targetFlagId.isEmpty()) {
                try (Cursor c = db.query(
                        "SELECT DISTINCT note_id FROM cards WHERE flag_id = ? AND sync_status != 2",
                        new Object[]{targetFlagId}
                )) {
                    while (c.moveToNext()) {
                        String id = c.getString(0);
                        if (id != null && !id.isEmpty()) {
                            noteIds.add(id);
                        }
                    }
                }
            } else {
                String userId = AnkiDataBridge.resolveCurrentUserId(getApplicationContext());
                try (Cursor c = db.query(
                        "SELECT n.id FROM notes n INNER JOIN decks d ON d.id = n.deck_id "
                                + "WHERE d.user_id = ? AND d.sync_status != 2 AND n.sync_status != 2 "
                                + "ORDER BY n.created_at DESC",
                        new Object[]{userId}
                )) {
                    while (c.moveToNext()) {
                        String id = c.getString(0);
                        if (id != null && !id.isEmpty()) {
                            noteIds.add(id);
                        }
                    }
                }
            }

            if (noteIds.isEmpty()) {
                return;
            }

            List<String> idList = new ArrayList<>(noteIds);
            List<NoteEntity> noteEntities = db.noteDao().getByIdsSync(idList);
            for (Note n : DictionaryEntityMapper.toNoteModels(noteEntities)) {
                if (n != null && n.getId() != null) {
                    notesOut.put(n.getId(), n);
                }
            }
            List<CardEntity> cardEntities = db.cardDao().getCardsByNoteIdsSync(idList);
            for (Card card : DictionaryEntityMapper.toCardModels(cardEntities)) {
                if (card != null && card.getId() != null) {
                    cardsOut.put(card.getId(), card);
                }
            }
        } catch (Exception ignored) {
        }
    }

    private void fetchRemoteAndMerge(@Nullable String targetDeckId,
                                     @Nullable String targetFlagId,
                                     @NonNull Map<String, Note> mergedNotes,
                                     @NonNull Map<String, Card> mergedCards) {
        try {
            AnkiBackendFacade facade = AnkiBackendFacade.getInstance();

            if (targetDeckId != null && !targetDeckId.isEmpty()) {
                AtomicInteger pending = new AtomicInteger(2);
                Runnable finish = () -> {
                    if (pending.decrementAndGet() == 0 && !isFinishing()) {
                        progressBar.setVisibility(View.GONE);
                        mergeAndRender(mergedNotes, mergedCards, targetFlagId);
                    }
                };

                facade.getNotesByDeck(targetDeckId, new DataCallback<List<Note>>() {
                    @Override
                    public void onSuccess(List<Note> data) {
                        if (data != null) {
                            for (Note n : data) {
                                if (n != null && n.getId() != null) {
                                    mergedNotes.put(n.getId(), n);
                                }
                            }
                        }
                        finish.run();
                    }

                    @Override
                    public void onError(Exception e) {
                        finish.run();
                    }
                });

                facade.getCardsByDeck(targetDeckId, new DataCallback<List<Card>>() {
                    @Override
                    public void onSuccess(List<Card> data) {
                        if (data != null) {
                            for (Card c : data) {
                                if (c != null && c.getId() != null) {
                                    mergedCards.put(c.getId(), c);
                                }
                            }
                        }
                        finish.run();
                    }

                    @Override
                    public void onError(Exception e) {
                        finish.run();
                    }
                });
            } else if (targetFlagId != null && !targetFlagId.isEmpty()) {
                facade.getCardsByFlag(targetFlagId, new DataCallback<List<Card>>() {
                    @Override
                    public void onSuccess(List<Card> data) {
                        Set<String> deckIds = new LinkedHashSet<>();
                        if (data != null) {
                            for (Card c : data) {
                                if (c != null && c.getId() != null) {
                                    mergedCards.put(c.getId(), c);
                                    if (c.getDeckId() != null && !c.getDeckId().isEmpty()) {
                                        deckIds.add(c.getDeckId());
                                    }
                                }
                            }
                        }
                        if (deckIds.isEmpty()) {
                            if (!isFinishing()) {
                                progressBar.setVisibility(View.GONE);
                                mergeAndRender(mergedNotes, mergedCards, targetFlagId);
                            }
                            return;
                        }
                        facade.getNotesByDecks(new ArrayList<>(deckIds), new DataCallback<List<Note>>() {
                            @Override
                            public void onSuccess(List<Note> notes) {
                                if (notes != null) {
                                    for (Note n : notes) {
                                        if (n != null && n.getId() != null) {
                                            mergedNotes.put(n.getId(), n);
                                        }
                                    }
                                }
                                if (!isFinishing()) {
                                    progressBar.setVisibility(View.GONE);
                                    mergeAndRender(mergedNotes, mergedCards, targetFlagId);
                                }
                            }

                            @Override
                            public void onError(Exception e) {
                                if (!isFinishing()) {
                                    progressBar.setVisibility(View.GONE);
                                    mergeAndRender(mergedNotes, mergedCards, targetFlagId);
                                }
                            }
                        });
                    }

                    @Override
                    public void onError(Exception e) {
                        if (!isFinishing()) {
                            progressBar.setVisibility(View.GONE);
                            mergeAndRender(mergedNotes, mergedCards, targetFlagId);
                        }
                    }
                });
            } else {
                List<String> allDeckIds = new ArrayList<>();
                for (Deck d : orderedDecks) {
                    if (d != null && d.getId() != null) {
                        allDeckIds.add(d.getId());
                    }
                }
                if (allDeckIds.isEmpty()) {
                    progressBar.setVisibility(View.GONE);
                    mergeAndRender(mergedNotes, mergedCards, targetFlagId);
                    return;
                }
                AtomicInteger pending = new AtomicInteger(1 + allDeckIds.size());
                Runnable finish = () -> {
                    if (pending.decrementAndGet() == 0 && !isFinishing()) {
                        progressBar.setVisibility(View.GONE);
                        mergeAndRender(mergedNotes, mergedCards, targetFlagId);
                    }
                };

                facade.getNotesByDecks(allDeckIds, new DataCallback<List<Note>>() {
                    @Override
                    public void onSuccess(List<Note> notes) {
                        if (notes != null) {
                            for (Note n : notes) {
                                if (n != null && n.getId() != null) {
                                    mergedNotes.put(n.getId(), n);
                                }
                            }
                        }
                        finish.run();
                    }

                    @Override
                    public void onError(Exception e) {
                        finish.run();
                    }
                });

                for (String dId : allDeckIds) {
                    facade.getCardsByDeck(dId, new DataCallback<List<Card>>() {
                        @Override
                        public void onSuccess(List<Card> cards) {
                            if (cards != null) {
                                for (Card c : cards) {
                                    if (c != null && c.getId() != null) {
                                        mergedCards.put(c.getId(), c);
                                    }
                                }
                            }
                            finish.run();
                        }

                        @Override
                        public void onError(Exception e) {
                            finish.run();
                        }
                    });
                }
            }
        } catch (Exception e) {
            progressBar.setVisibility(View.GONE);
            mergeAndRender(mergedNotes, mergedCards, targetFlagId);
        }
    }

    private void mergeAndRender(@NonNull Map<String, Note> notesMap,
                                @NonNull Map<String, Card> cardsMap,
                                @Nullable String activeFlagFilter) {
        Map<String, List<Card>> cardsByNote = new HashMap<>();
        for (Card c : cardsMap.values()) {
            if (c == null || c.getNoteId() == null) {
                continue;
            }
            if (activeFlagFilter != null && !activeFlagFilter.isEmpty()
                    && !activeFlagFilter.equals(c.getFlagId())) {
                continue;
            }
            cardsByNote.computeIfAbsent(c.getNoteId(), k -> new ArrayList<>()).add(c);
        }

        loadedGroups.clear();
        for (Note n : notesMap.values()) {
            if (n == null || n.getId() == null) {
                continue;
            }
            List<Card> cards = cardsByNote.get(n.getId());
            if (activeFlagFilter != null && !activeFlagFilter.isEmpty()) {
                if (cards == null || cards.isEmpty()) {
                    continue;
                }
            }
            loadedGroups.add(new NoteCardGroup(n, cards != null ? cards : new ArrayList<>()));
        }

        applyLocalSearchFilter();
    }

    private void applyLocalSearchFilter() {
        displayedGroups.clear();
        if (searchQuery.isEmpty()) {
            displayedGroups.addAll(loadedGroups);
        } else {
            for (NoteCardGroup group : loadedGroups) {
                if (matchesSearch(group.note, searchQuery)) {
                    displayedGroups.add(group);
                }
            }
        }
        adapter.notifyDataSetChanged();
        layoutEmpty.setVisibility(displayedGroups.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private static boolean matchesSearch(@NonNull Note note, @NonNull String query) {
        return containsIgnoreCase(note.getWord(), query)
                || containsIgnoreCase(note.getMeaning(), query)
                || containsIgnoreCase(note.getPhonetic(), query)
                || containsIgnoreCase(note.getExampleSentence(), query);
    }

    private static boolean containsIgnoreCase(@Nullable String value, @NonNull String queryLower) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(queryLower);
    }

    private void showNoteDetailDialog(@NonNull NoteCardGroup group) {
        Note note = group.note;
        View dialogView = LayoutInflater.from(this).inflate(R.layout.anki_dialog_note_detail, null);

        TextView tvWord = dialogView.findViewById(R.id.tvDetailWord);
        TextView tvDeckBadge = dialogView.findViewById(R.id.tvDetailDeckBadge);
        TextView tvMeta = dialogView.findViewById(R.id.tvDetailMeta);
        TextView tvMeaning = dialogView.findViewById(R.id.tvDetailMeaning);
        View layoutExample = dialogView.findViewById(R.id.layoutDetailExample);
        TextView tvExample = dialogView.findViewById(R.id.tvDetailExample);
        TextView tvExampleMeaning = dialogView.findViewById(R.id.tvDetailExampleMeaning);
        TextView tvCardsHeader = dialogView.findViewById(R.id.tvDetailCardsHeader);
        LinearLayout containerCards = dialogView.findViewById(R.id.containerDetailCards);

        tvWord.setText(note.getWord());

        String deckName = note.getDeckId() != null ? deckNameById.get(note.getDeckId()) : null;
        if (deckName != null && !deckName.trim().isEmpty()) {
            tvDeckBadge.setVisibility(View.VISIBLE);
            tvDeckBadge.setText(deckName);
        } else {
            tvDeckBadge.setVisibility(View.GONE);
        }

        String phonetic = note.getPhonetic() != null ? note.getPhonetic().trim() : "";
        String pos = note.getPartOfSpeech() != null ? note.getPartOfSpeech().trim() : "";
        String meta = !phonetic.isEmpty() && !pos.isEmpty()
                ? phonetic + "  ·  " + pos
                : (!phonetic.isEmpty() ? phonetic : pos);
        if (meta.isEmpty()) {
            tvMeta.setVisibility(View.GONE);
        } else {
            tvMeta.setVisibility(View.VISIBLE);
            tvMeta.setText(meta);
        }

        tvMeaning.setText(note.getMeaning());

        String example = note.getExampleSentence() != null ? note.getExampleSentence().trim() : "";
        String exampleMeaning = note.getExampleMeaning() != null ? note.getExampleMeaning().trim() : "";
        if (example.isEmpty() && exampleMeaning.isEmpty()) {
            layoutExample.setVisibility(View.GONE);
        } else {
            layoutExample.setVisibility(View.VISIBLE);
            if (!example.isEmpty()) {
                tvExample.setVisibility(View.VISIBLE);
                tvExample.setText("“" + example + "”");
            } else {
                tvExample.setVisibility(View.GONE);
            }
            if (!exampleMeaning.isEmpty()) {
                tvExampleMeaning.setVisibility(View.VISIBLE);
                tvExampleMeaning.setText(exampleMeaning);
            } else {
                tvExampleMeaning.setVisibility(View.GONE);
            }
        }

        tvCardsHeader.setText("Các thẻ học (" + group.cards.size() + ")");

        AlertDialog detailDialog = new MaterialAlertDialogBuilder(this)
                .setView(dialogView)
                .setPositiveButton(R.string.common_close, null)
                .create();

        View btnDetailSpeak = dialogView.findViewById(R.id.btnDetailSpeak);
        View btnDetailEdit = dialogView.findViewById(R.id.btnDetailEdit);
        View btnDetailDelete = dialogView.findViewById(R.id.btnDetailDelete);
        btnDetailSpeak.setOnClickListener(v -> {
            AnkiUiMotion.animatePulse(v);
            speakWord(note);
        });
        btnDetailEdit.setOnClickListener(v -> {
            detailDialog.dismiss();
            AnkiNoteEditorDialog.showEdit(this, note, this::loadNotesAndCards);
        });
        btnDetailDelete.setOnClickListener(v -> {
            detailDialog.dismiss();
            confirmDeleteNote(note);
        });
        AnkiUiMotion.attachPressBounce(btnDetailSpeak, btnDetailEdit, btnDetailDelete);

        bindCardRows(containerCards, group.cards);
        detailDialog.show();
    }

    private void bindCardRows(@NonNull LinearLayout container, @NonNull List<Card> cards) {
        container.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(this);
        for (Card card : cards) {
            View row = inflater.inflate(R.layout.anki_item_card_row, container, false);
            TextView tvType = row.findViewById(R.id.tvCardRowType);
            TextView tvStatus = row.findViewById(R.id.tvCardRowStatus);
            TextView tvSchedule = row.findViewById(R.id.tvCardRowSchedule);
            ImageButton btnFlag = row.findViewById(R.id.btnCardRowFlag);
            SwitchMaterial switchSuspend = row.findViewById(R.id.switchCardRowSuspend);
            SwitchMaterial switchFlexible = row.findViewById(R.id.switchCardRowFlexible);
            View layoutFlexibleConfig = row.findViewById(R.id.layoutCardRowFlexibleConfig);
            EditText etFlexibleValue = row.findViewById(R.id.etCardRowFlexibleValue);
            RadioButton rbFlexibleHour = row.findViewById(R.id.rbCardRowFlexibleHour);
            RadioButton rbFlexibleDay = row.findViewById(R.id.rbCardRowFlexibleDay);
            Button btnFlexibleApply = row.findViewById(R.id.btnCardRowFlexibleApply);

            tvType.setText(SrsUiFormatter.formatCardType(card.getCardType()));
            SrsUiFormatter.bindStatusBadge(tvStatus, card.getStatus(), card.isSuspended());
            tvSchedule.setText(formatCardSchedule(card));
            applyFlagButtonTint(btnFlag, card.getFlagId());

            btnFlag.setOnClickListener(v -> showFlagPickerForCard(card, btnFlag));

            switchSuspend.setOnCheckedChangeListener(null);
            switchSuspend.setChecked(card.isSuspended());
            switchSuspend.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (card.getId() == null) {
                    return;
                }
                switchSuspend.setEnabled(false);
                try {
                    AnkiBackendFacade.getInstance().toggleSuspendCard(
                            card.getId(),
                            isChecked,
                            new DataCallback<Void>() {
                                @Override
                                public void onSuccess(Void result) {
                                    card.setSuspended(isChecked);
                                    AnkiDataBridge.updateLocalCardSuspend(AnkiCardsActivity.this, card.getId(), isChecked);
                                    if (!isFinishing()) {
                                        switchSuspend.setEnabled(true);
                                        SrsUiFormatter.bindStatusBadge(tvStatus, card.getStatus(), isChecked);
                                        adapter.notifyDataSetChanged();
                                    }
                                }

                                @Override
                                public void onError(Exception e) {
                                    if (!isFinishing()) {
                                        switchSuspend.setOnCheckedChangeListener(null);
                                        switchSuspend.setChecked(!isChecked);
                                        switchSuspend.setEnabled(true);
                                        Toast.makeText(AnkiCardsActivity.this,
                                                e.getMessage() != null ? e.getMessage() : "Không thể đổi trạng thái tạm ẩn.",
                                                Toast.LENGTH_SHORT).show();
                                        bindCardRows(container, cards);
                                    }
                                }
                            }
                    );
                } catch (Exception e) {
                    card.setSuspended(isChecked);
                    AnkiDataBridge.updateLocalCardSuspend(AnkiCardsActivity.this, card.getId(), isChecked);
                    switchSuspend.setEnabled(true);
                    SrsUiFormatter.bindStatusBadge(tvStatus, card.getStatus(), isChecked);
                    adapter.notifyDataSetChanged();
                }
            });

            etFlexibleValue.setText(String.valueOf(card.getFlexibleIntervalValue()));
            if (card.isFlexibleHourly()) {
                rbFlexibleHour.setChecked(true);
            } else {
                rbFlexibleDay.setChecked(true);
            }
            layoutFlexibleConfig.setVisibility(card.isFlexible() ? View.VISIBLE : View.GONE);

            switchFlexible.setOnCheckedChangeListener(null);
            switchFlexible.setChecked(card.isFlexible());
            switchFlexible.setOnCheckedChangeListener((buttonView, isChecked) -> {
                layoutFlexibleConfig.setVisibility(isChecked ? View.VISIBLE : View.GONE);
                int val = parsePositiveCycleValue(etFlexibleValue, card.getFlexibleIntervalValue());
                String unit = rbFlexibleHour.isChecked() ? Card.FLEXIBLE_UNIT_HOURS : Card.FLEXIBLE_UNIT_DAYS;
                saveCardFlexibleSchedule(card, isChecked, val, unit, switchFlexible, btnFlexibleApply, tvSchedule);
            });

            btnFlexibleApply.setOnClickListener(v -> {
                String raw = etFlexibleValue.getText() != null ? etFlexibleValue.getText().toString().trim() : "";
                int val;
                try {
                    val = Integer.parseInt(raw);
                } catch (NumberFormatException e) {
                    val = 0;
                }
                if (val < 1 || val > 365) {
                    etFlexibleValue.setError("Nhập 1–365");
                    return;
                }
                etFlexibleValue.setError(null);
                String unit = rbFlexibleHour.isChecked() ? Card.FLEXIBLE_UNIT_HOURS : Card.FLEXIBLE_UNIT_DAYS;
                saveCardFlexibleSchedule(card, true, val, unit, switchFlexible, btnFlexibleApply, tvSchedule);
            });

            container.addView(row);
        }
    }

    private void saveCardFlexibleSchedule(@NonNull Card card,
                                          boolean isFlexible,
                                          int intervalValue,
                                          @NonNull String intervalUnit,
                                          @NonNull SwitchMaterial switchFlexible,
                                          @NonNull Button btnApply,
                                          @NonNull TextView tvSchedule) {
        if (card.getId() == null) {
            return;
        }
        int safeValue = Math.max(1, intervalValue);
        String safeUnit = Card.normalizeFlexibleUnit(intervalUnit);
        switchFlexible.setEnabled(false);
        btnApply.setEnabled(false);

        Runnable applyUi = () -> {
            card.setFlexible(isFlexible);
            card.setFlexibleIntervalValue(safeValue);
            card.setFlexibleIntervalUnit(safeUnit);
            if (!isFinishing()) {
                switchFlexible.setEnabled(true);
                btnApply.setEnabled(true);
                tvSchedule.setText(formatCardSchedule(card));
                adapter.notifyDataSetChanged();
                String msg = isFlexible
                        ? "Đã bật học linh động: mỗi " + card.formatFlexibleCycleLabel() + "."
                        : "Đã tắt học linh động · Quay về thuật toán SRS.";
                Toast.makeText(AnkiCardsActivity.this, msg, Toast.LENGTH_SHORT).show();
            }
        };

        try {
            AnkiBackendFacade.getInstance().updateCardFlexibleSchedule(
                    card.getId(),
                    isFlexible,
                    safeValue,
                    safeUnit,
                    new DataCallback<Void>() {
                        @Override
                        public void onSuccess(Void result) {
                            AnkiDataBridge.updateLocalCardFlexible(
                                    AnkiCardsActivity.this, card.getId(), isFlexible, safeValue, safeUnit, false);
                            applyUi.run();
                        }

                        @Override
                        public void onError(Exception e) {
                            AnkiDataBridge.updateLocalCardFlexible(
                                    AnkiCardsActivity.this, card.getId(), isFlexible, safeValue, safeUnit, true);
                            applyUi.run();
                        }
                    }
            );
        } catch (Exception e) {
            AnkiDataBridge.updateLocalCardFlexible(
                    AnkiCardsActivity.this, card.getId(), isFlexible, safeValue, safeUnit, true);
            applyUi.run();
        }
    }

    private static int parsePositiveCycleValue(@NonNull EditText editText, int fallback) {
        String raw = editText.getText() != null ? editText.getText().toString().trim() : "";
        try {
            int val = Integer.parseInt(raw);
            return val >= 1 ? Math.min(val, 365) : Math.max(1, fallback);
        } catch (NumberFormatException e) {
            return Math.max(1, fallback);
        }
    }

    private void speakWord(@NonNull Note note) {
        if (ttsManager == null || note.getWord() == null || note.getWord().trim().isEmpty()) {
            return;
        }
        String word = note.getWord().trim();
        String fallbackLang = PrefsManager.getInstance(this).getSourceLang();
        Locale locale = TtsLocaleHelper.resolveBestLocale(word, fallbackLang);
        ttsManager.setLanguage(locale);
        ttsManager.speak(word);
    }

    private void confirmDeleteNote(@NonNull Note note) {
        if (note.getId() == null) {
            return;
        }
        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle("Xóa từ \"" + note.getWord() + "\"?")
                .setMessage("Thao tác này sẽ xóa vĩnh viễn từ vựng cùng toàn bộ thẻ học được sinh ra từ từ này.")
                .setPositiveButton(R.string.common_delete, null)
                .setNegativeButton(R.string.common_cancel, null)
                .create();

        dialog.setOnShowListener(d -> {
            Button positive = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            positive.setTextColor(getColor(R.color.status_danger));
            positive.setOnClickListener(v -> {
                positive.setEnabled(false);
                try {
                    AnkiBackendFacade.getInstance().deleteNoteCascade(note.getId(), new DataCallback<Void>() {
                        @Override
                        public void onSuccess(Void result) {
                            AnkiDataBridge.syncNoteDeletedLocal(AnkiCardsActivity.this, note.getId());
                            if (!isFinishing()) {
                                dialog.dismiss();
                                Toast.makeText(AnkiCardsActivity.this,
                                        "Đã xóa \"" + note.getWord() + "\".",
                                        Toast.LENGTH_SHORT).show();
                                loadNotesAndCards();
                            }
                        }

                        @Override
                        public void onError(Exception e) {
                            AnkiDataBridge.syncNoteDeletedLocal(AnkiCardsActivity.this, note.getId());
                            if (!isFinishing()) {
                                dialog.dismiss();
                                Toast.makeText(AnkiCardsActivity.this,
                                        "Đã xóa \"" + note.getWord() + "\".",
                                        Toast.LENGTH_SHORT).show();
                                loadNotesAndCards();
                            }
                        }
                    });
                } catch (Exception e) {
                    AnkiDataBridge.syncNoteDeletedLocal(AnkiCardsActivity.this, note.getId());
                    dialog.dismiss();
                    loadNotesAndCards();
                }
            });
        });

        dialog.show();
    }

    private void showFlagPickerForCard(@NonNull Card card, @NonNull ImageButton flagButton) {
        if (card.getId() == null) {
            return;
        }
        AnkiDataBridge.showFlagPickerDialog(this, userFlags, card.getFlagId(), newFlagId -> {
            flagButton.setEnabled(false);
            try {
                AnkiBackendFacade.getInstance().assignFlagToCard(
                        card.getId(),
                        newFlagId,
                        new DataCallback<Void>() {
                            @Override
                            public void onSuccess(Void result) {
                                card.setFlagId(newFlagId);
                                AnkiDataBridge.updateLocalCardFlag(AnkiCardsActivity.this, card.getId(), newFlagId);
                                if (!isFinishing()) {
                                    flagButton.setEnabled(true);
                                    applyFlagButtonTint(flagButton, newFlagId);
                                    adapter.notifyDataSetChanged();
                                    if (selectedFlagId != null && !selectedFlagId.equals(newFlagId)) {
                                        loadNotesAndCards();
                                    }
                                }
                            }

                            @Override
                            public void onError(Exception e) {
                                if (!isFinishing()) {
                                    flagButton.setEnabled(true);
                                    Toast.makeText(AnkiCardsActivity.this,
                                            e.getMessage() != null ? e.getMessage() : "Không thể cập nhật cờ.",
                                            Toast.LENGTH_SHORT).show();
                                }
                            }
                        }
                );
            } catch (Exception e) {
                card.setFlagId(newFlagId);
                AnkiDataBridge.updateLocalCardFlag(AnkiCardsActivity.this, card.getId(), newFlagId);
                flagButton.setEnabled(true);
                applyFlagButtonTint(flagButton, newFlagId);
                adapter.notifyDataSetChanged();
            }
        });
    }

    private void applyFlagButtonTint(@NonNull ImageButton btn, @Nullable String flagId) {
        if (flagId == null || flagId.trim().isEmpty()) {
            btn.setImageTintList(ColorStateList.valueOf(getColor(R.color.text_muted)));
            return;
        }
        Flag flag = flagById.get(flagId);
        int color = flag != null
                ? AnkiDataBridge.parseHexOrDefault(flag.getColorCode(), getColor(R.color.status_warning))
                : getColor(R.color.status_warning);
        btn.setImageTintList(ColorStateList.valueOf(color));
    }

    @Nullable
    private Card resolvePrimaryCard(@NonNull List<Card> cards) {
        if (cards.isEmpty()) {
            return null;
        }
        for (Card c : cards) {
            if (c != null && c.getCardType() == CardType.FRONT_TO_BACK) {
                return c;
            }
        }
        return cards.get(0);
    }

    @Nullable
    private String resolveAnyFlagId(@NonNull List<Card> cards) {
        for (Card c : cards) {
            if (c != null && c.getFlagId() != null && !c.getFlagId().trim().isEmpty()) {
                return c.getFlagId();
            }
        }
        return null;
    }

    private static boolean areAllCardsSuspended(@NonNull List<Card> cards) {
        if (cards.isEmpty()) {
            return false;
        }
        for (Card c : cards) {
            if (c != null && !c.isSuspended()) {
                return false;
            }
        }
        return true;
    }

    @NonNull
    private String formatCardSchedule(@NonNull Card card) {
        String intervalText;
        if (card.isFlexible()) {
            intervalText = "Linh động: mỗi " + card.formatFlexibleCycleLabel();
        } else {
            intervalText = card.getInterval() <= 0
                    ? "Chu kỳ: 0 ngày"
                    : "Chu kỳ: " + card.getInterval() + " ngày";
        }
        Timestamp due = card.getDueDate();
        if (due == null) {
            return intervalText;
        }
        Date dueDate = due.toDate();
        String formattedDue = card.isFlexible() && card.isFlexibleHourly()
                ? dueDateTimeFormat.format(dueDate)
                : dueDateFormat.format(dueDate);
        String dueLabel = dueDate.getTime() <= System.currentTimeMillis()
                ? "Đến hạn ngay"
                : "Hạn: " + formattedDue;
        return intervalText + "  ·  " + dueLabel;
    }

    private static boolean equalsNullable(@Nullable String a, @Nullable String b) {
        if (a == null) {
            return b == null;
        }
        return a.equals(b);
    }

    private final class NoteCardAdapter extends RecyclerView.Adapter<NoteCardViewHolder> {

        @NonNull
        @Override
        public NoteCardViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.anki_item_note_card, parent, false);
            return new NoteCardViewHolder(v);
        }

        @Override
        public void onBindViewHolder(@NonNull NoteCardViewHolder holder, int position) {
            NoteCardGroup group = displayedGroups.get(position);
            Note note = group.note;

            holder.tvWord.setText(note.getWord());
            String phonetic = note.getPhonetic() != null ? note.getPhonetic().trim() : "";
            if (phonetic.isEmpty()) {
                holder.tvMeta.setVisibility(View.GONE);
            } else {
                holder.tvMeta.setVisibility(View.VISIBLE);
                holder.tvMeta.setText(phonetic);
            }
            holder.tvMeaning.setText(note.getMeaning());

            String flagId = resolveAnyFlagId(group.cards);
            if (flagId != null) {
                Flag flag = flagById.get(flagId);
                int color = flag != null
                        ? AnkiDataBridge.parseHexOrDefault(flag.getColorCode(), getColor(R.color.status_warning))
                        : getColor(R.color.status_warning);
                holder.ivFlag.setImageTintList(ColorStateList.valueOf(color));
                holder.ivFlag.setVisibility(View.VISIBLE);
            } else {
                holder.ivFlag.setVisibility(View.GONE);
            }

            Card primary = resolvePrimaryCard(group.cards);
            if (primary != null) {
                boolean allSuspended = areAllCardsSuspended(group.cards);
                CardStatus status = primary.getStatus();
                holder.tvStatus.setVisibility(View.VISIBLE);
                SrsUiFormatter.bindStatusBadge(holder.tvStatus, status, allSuspended);
            } else {
                holder.tvStatus.setVisibility(View.GONE);
            }

            holder.btnSpeak.setOnClickListener(v -> {
                AnkiUiMotion.animatePulse(v);
                speakWord(note);
            });
            holder.cardRow.setOnClickListener(v -> showNoteDetailDialog(group));
        }

        @Override
        public int getItemCount() {
            return displayedGroups.size();
        }
    }

    private static final class NoteCardViewHolder extends RecyclerView.ViewHolder {
        final View cardRow;
        final TextView tvWord;
        final TextView tvMeta;
        final TextView tvMeaning;
        final ImageView ivFlag;
        final TextView tvStatus;
        final ImageButton btnSpeak;

        NoteCardViewHolder(@NonNull View itemView) {
            super(itemView);
            cardRow = itemView.findViewById(R.id.cardNoteCompactRow);
            tvWord = itemView.findViewById(R.id.tvNoteItemWord);
            tvMeta = itemView.findViewById(R.id.tvNoteItemMeta);
            tvMeaning = itemView.findViewById(R.id.tvNoteItemMeaning);
            ivFlag = itemView.findViewById(R.id.ivNoteItemFlag);
            tvStatus = itemView.findViewById(R.id.tvNoteItemStatus);
            btnSpeak = itemView.findViewById(R.id.btnNoteItemSpeak);
        }
    }
}
