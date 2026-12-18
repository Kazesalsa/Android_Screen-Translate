package com.dack.screentranslate.feature_dictionary.ui;

import android.content.Intent;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.dack.screentranslate.R;
import com.dack.screentranslate.common.contract.VocabSaveContract;
import com.dack.screentranslate.common.model.enums.CardStatus;
import com.dack.screentranslate.common.utils.PrefsManager;
import com.dack.screentranslate.common.utils.SrsUiFormatter;
import com.dack.screentranslate.common.utils.TtsLocaleHelper;
import com.dack.screentranslate.common.utils.WindowInsetsHelper;
import com.dack.screentranslate.feature_anki.garden.StudyGardenManager;
import com.dack.screentranslate.feature_dictionary.DictionaryModule;
import com.dack.screentranslate.feature_dictionary.data.local.model.DeckWithNoteCount;
import com.dack.screentranslate.feature_dictionary.data.local.model.DictionaryItemSummary;
import com.dack.screentranslate.feature_dictionary.data.repository.VocabRepository;
import com.dack.screentranslate.feature_dictionary.domain.lookup.LookupResponse;
import com.dack.screentranslate.feature_dictionary.quicksave.QuickSaveController;
import com.dack.screentranslate.feature_dictionary.viewmodel.DictionaryViewModel;
import com.dack.screentranslate.feature_dictionary.viewmodel.ResultCallback;
import com.dack.screentranslate.feature_dictionary.viewmodel.SortMode;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Tab Từ điển cá nhân (TV3): tìm kiếm tức thì, lọc theo bộ thẻ, tra nghĩa &amp; lưu từ trực tiếp
 * ngay trên trang (Inline Lookup / Inline Add) không bật pop-up dư thừa.
 */
public class DictionaryFragment extends Fragment {

    private static final SortMode[] SORT_MODES = {
            SortMode.NEWEST,
            SortMode.OLDEST,
            SortMode.ALPHA_ASC,
            SortMode.ALPHA_DESC,
            SortMode.RECENTLY_UPDATED
    };
    private static final String[] SORT_LABELS = {
            "Mới nhất", "Cũ nhất", "A → Z", "Z → A", "Vừa sửa"
    };

    private DictionaryViewModel viewModel;
    private QuickSaveController quickSaveController;
    private PrefsManager prefsManager;
    private VocabAdapter adapter;

    private TextView tvCountBadge;
    private TextView tvStatTotal;
    private TextView tvStatLearning;
    private TextView tvStatMastered;
    private EditText etSearch;
    private View btnClearSearch;
    private ChipGroup chipGroupDecks;
    private Spinner spinnerSort;

    // Inline create deck
    private View layoutInlineCreateDeck;
    private EditText etInlineDeckName;

    // Inline lookup & save
    private View cardInlineLookup;
    private TextView tvInlineLookupWord;
    private TextView tvInlineLookupMeta;
    private ProgressBar progressInlineLookup;
    private EditText etInlineLookupMeaning;
    private Button btnInlineLookupSave;

    // Inline manual add word
    private View cardInlineAdd;
    private EditText etInlineAddWord;
    private EditText etInlineAddPhonetic;
    private EditText etInlineAddMeaning;
    private EditText etInlineAddExample;

    // Empty state
    private View layoutEmpty;
    private TextView tvEmpty;
    private Button btnEmptyLookupQuery;

    private final List<DeckWithNoteCount> currentDecks = new ArrayList<>();
    @Nullable
    private String selectedDeckId;
    @Nullable
    private LookupResponse activeLookupResponse;
    @Nullable
    private String activeLookupQuery;

    @Nullable
    private TextToSpeech textToSpeech;
    private boolean ttsReady = false;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.dict_fragment_dictionary, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        View topBar = view.findViewById(R.id.topBarDictionary);
        if (topBar != null) {
            WindowInsetsHelper.applyTopInset(topBar);
        }

        prefsManager = PrefsManager.getInstance(requireContext());
        DictionaryModule module = DictionaryModule.getInstance(requireContext());
        quickSaveController = module.createQuickSaveController();
        viewModel = new ViewModelProvider(this, module.getViewModelFactory())
                .get(DictionaryViewModel.class);

        bindViews(view);

        RecyclerView rvItems = view.findViewById(R.id.rvDictItems);
        rvItems.setLayoutManager(new LinearLayoutManager(requireContext()));
        adapter = new VocabAdapter();
        rvItems.setAdapter(adapter);

        initTts();
        setupSortSpinner();
        bindEvents(view);
        observeViewModel();
    }

    private void bindViews(@NonNull View view) {
        tvCountBadge = view.findViewById(R.id.tvDictCountBadge);
        tvStatTotal = view.findViewById(R.id.tvDictStatTotal);
        tvStatLearning = view.findViewById(R.id.tvDictStatLearning);
        tvStatMastered = view.findViewById(R.id.tvDictStatMastered);
        etSearch = view.findViewById(R.id.etDictSearch);
        btnClearSearch = view.findViewById(R.id.btnDictClearSearch);
        chipGroupDecks = view.findViewById(R.id.chipGroupDecks);
        spinnerSort = view.findViewById(R.id.spinnerDictSort);

        layoutInlineCreateDeck = view.findViewById(R.id.layoutDictInlineCreateDeck);
        etInlineDeckName = view.findViewById(R.id.etDictInlineDeckName);

        cardInlineLookup = view.findViewById(R.id.cardDictInlineLookup);
        tvInlineLookupWord = view.findViewById(R.id.tvDictInlineLookupWord);
        tvInlineLookupMeta = view.findViewById(R.id.tvDictInlineLookupMeta);
        progressInlineLookup = view.findViewById(R.id.progressDictInlineLookup);
        etInlineLookupMeaning = view.findViewById(R.id.etDictInlineLookupMeaning);
        btnInlineLookupSave = view.findViewById(R.id.btnDictInlineLookupSave);

        cardInlineAdd = view.findViewById(R.id.cardDictInlineAdd);
        etInlineAddWord = view.findViewById(R.id.etInlineAddWord);
        etInlineAddPhonetic = view.findViewById(R.id.etInlineAddPhonetic);
        etInlineAddMeaning = view.findViewById(R.id.etInlineAddMeaning);
        etInlineAddExample = view.findViewById(R.id.etInlineAddExample);

        layoutEmpty = view.findViewById(R.id.layoutDictEmpty);
        tvEmpty = view.findViewById(R.id.tvDictEmpty);
        btnEmptyLookupQuery = view.findViewById(R.id.btnDictEmptyLookupQuery);
    }

    @Override
    public void onStart() {
        super.onStart();
        viewModel.startRealtimeSync();
    }

    @Override
    public void onStop() {
        super.onStop();
        viewModel.stopRealtimeSync();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (quickSaveController != null) {
            quickSaveController.cancelPendingLookup();
        }
        if (textToSpeech != null) {
            textToSpeech.stop();
            textToSpeech.shutdown();
            textToSpeech = null;
            ttsReady = false;
        }
    }

    private void initTts() {
        textToSpeech = new TextToSpeech(requireContext().getApplicationContext(), status -> {
            if (status == TextToSpeech.SUCCESS) {
                ttsReady = true;
            }
        });
    }

    private void setupSortSpinner() {
        ArrayAdapter<String> sortAdapter = new ArrayAdapter<>(
                requireContext(), R.layout.common_item_spinner_selected, SORT_LABELS);
        sortAdapter.setDropDownViewResource(R.layout.common_item_spinner_dropdown);
        spinnerSort.setAdapter(sortAdapter);
        spinnerSort.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                viewModel.setSortMode(SORT_MODES[position]);
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
    }

    private void bindEvents(@NonNull View root) {
        root.findViewById(R.id.btnDictHistory).setOnClickListener(v ->
                startActivity(new Intent(requireContext(), HistoryActivity.class)));

        root.findViewById(R.id.btnDictSync).setOnClickListener(v -> viewModel.refreshSync());

        root.findViewById(R.id.btnDictQuickLookup).setOnClickListener(v -> triggerInlineLookup());
        btnEmptyLookupQuery.setOnClickListener(v -> triggerInlineLookup());

        btnClearSearch.setOnClickListener(v -> {
            etSearch.setText("");
            cardInlineLookup.setVisibility(View.GONE);
        });

        etSearch.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                if (!etSearch.getText().toString().trim().isEmpty()) {
                    triggerInlineLookup();
                }
                return true;
            }
            return false;
        });

        etSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                String q = s != null ? s.toString() : "";
                btnClearSearch.setVisibility(q.trim().isEmpty() ? View.GONE : View.VISIBLE);
                viewModel.setSearchQuery(q);
                updateEmptyQueryButton();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        // Inline lookup panel controls
        root.findViewById(R.id.btnDictInlineLookupClose).setOnClickListener(v ->
                cardInlineLookup.setVisibility(View.GONE));
        root.findViewById(R.id.btnDictInlineLookupSpeak).setOnClickListener(v -> {
            if (activeLookupQuery != null && !activeLookupQuery.isEmpty()) {
                speakWord(activeLookupQuery);
            }
        });
        btnInlineLookupSave.setOnClickListener(v -> saveInlineLookupWord());

        // Inline manual add word controls
        root.findViewById(R.id.btnDictAddVocab).setOnClickListener(v -> {
            boolean show = cardInlineAdd.getVisibility() != View.VISIBLE;
            cardInlineAdd.setVisibility(show ? View.VISIBLE : View.GONE);
            if (show) {
                cardInlineLookup.setVisibility(View.GONE);
                String q = etSearch.getText().toString().trim();
                if (!q.isEmpty() && textOf(etInlineAddWord).isEmpty()) {
                    etInlineAddWord.setText(q);
                }
                etInlineAddWord.requestFocus();
            }
        });
        root.findViewById(R.id.btnCancelInlineAdd).setOnClickListener(v ->
                cardInlineAdd.setVisibility(View.GONE));
        root.findViewById(R.id.btnConfirmInlineAdd).setOnClickListener(v -> submitInlineManualAdd());

        // Inline create deck controls
        root.findViewById(R.id.btnDictCancelInlineDeck).setOnClickListener(v -> {
            layoutInlineCreateDeck.setVisibility(View.GONE);
            etInlineDeckName.setText("");
        });
        root.findViewById(R.id.btnDictSaveInlineDeck).setOnClickListener(v -> {
            String name = textOf(etInlineDeckName);
            if (name.isEmpty()) {
                Toast.makeText(requireContext(), "Nhập tên bộ thẻ.", Toast.LENGTH_SHORT).show();
                return;
            }
            viewModel.createDeck(name, null, "");
            etInlineDeckName.setText("");
            layoutInlineCreateDeck.setVisibility(View.GONE);
        });
    }

    private void triggerInlineLookup() {
        String query = etSearch.getText().toString().trim();
        if (query.isEmpty()) {
            etSearch.requestFocus();
            return;
        }
        cardInlineAdd.setVisibility(View.GONE);
        cardInlineLookup.setVisibility(View.VISIBLE);
        activeLookupQuery = query;
        activeLookupResponse = null;

        tvInlineLookupWord.setText(query);
        tvInlineLookupMeta.setText("");
        etInlineLookupMeaning.setText("");
        progressInlineLookup.setVisibility(View.VISIBLE);
        btnInlineLookupSave.setEnabled(false);

        quickSaveController.lookup(
                query,
                query,
                prefsManager.getSourceLang(),
                prefsManager.getTargetLang(),
                new ResultCallback<LookupResponse>() {
                    @Override
                    public void onSuccess(@Nullable LookupResponse data) {
                        if (!isAdded() || !query.equals(activeLookupQuery)) {
                            return;
                        }
                        progressInlineLookup.setVisibility(View.GONE);
                        btnInlineLookupSave.setEnabled(true);
                        if (data == null) {
                            return;
                        }
                        activeLookupResponse = data;
                        String titleWord = data.getMatchedWord() != null && !data.getMatchedWord().isEmpty()
                                ? data.getMatchedWord()
                                : query;
                        tvInlineLookupWord.setText(titleWord);

                        StringBuilder meta = new StringBuilder();
                        if (data.getPhonetic() != null && !data.getPhonetic().isEmpty()) {
                            meta.append(data.getPhonetic());
                        }
                        if (data.getPartOfSpeech() != null && !data.getPartOfSpeech().isEmpty()) {
                            if (meta.length() > 0) {
                                meta.append(" · ");
                            }
                            meta.append(data.getPartOfSpeech());
                        }
                        tvInlineLookupMeta.setText(meta.toString());

                        String meaning = data.getBestDisplayMeaning();
                        if (meaning != null && !meaning.isEmpty()) {
                            etInlineLookupMeaning.setText(meaning);
                            etInlineLookupMeaning.setSelection(meaning.length());
                        }
                    }

                    @Override
                    public void onError(@NonNull Exception e) {
                        if (!isAdded() || !query.equals(activeLookupQuery)) {
                            return;
                        }
                        progressInlineLookup.setVisibility(View.GONE);
                        btnInlineLookupSave.setEnabled(true);
                    }
                }
        );
    }

    private void saveInlineLookupWord() {
        if (activeLookupQuery == null || activeLookupQuery.trim().isEmpty()) {
            return;
        }
        String wordToSave = activeLookupResponse != null
                && activeLookupResponse.getMatchedWord() != null
                && !activeLookupResponse.getMatchedWord().isEmpty()
                ? activeLookupResponse.getMatchedWord()
                : activeLookupQuery.trim();

        String meaning = textOf(etInlineLookupMeaning);
        if (meaning.isEmpty()) {
            Toast.makeText(requireContext(), "Nhập nghĩa trước khi lưu.", Toast.LENGTH_SHORT).show();
            return;
        }

        btnInlineLookupSave.setEnabled(false);
        VocabSaveContract.QuickSaveRequest request = new VocabSaveContract.QuickSaveRequest.Builder(wordToSave, meaning)
                .deckId(selectedDeckId)
                .phonetic(activeLookupResponse != null ? activeLookupResponse.getPhonetic() : null)
                .partOfSpeech(activeLookupResponse != null ? activeLookupResponse.getPartOfSpeech() : null)
                .exampleSentence(activeLookupResponse != null ? activeLookupResponse.getExampleSentence() : null)
                .exampleMeaning(activeLookupResponse != null ? activeLookupResponse.getExampleMeaning() : null)
                .audioUrl(activeLookupResponse != null ? activeLookupResponse.getAudioUrl() : null)
                .duplicatePolicy(VocabSaveContract.DuplicatePolicy.UPDATE_EXISTING)
                .build();

        quickSaveController.save(request, new VocabSaveContract.SaveCallback() {
            @Override
            public void onSuccess(@NonNull VocabSaveContract.SaveResult result) {
                if (!isAdded()) {
                    return;
                }
                btnInlineLookupSave.setEnabled(true);
                cardInlineLookup.setVisibility(View.GONE);
                etSearch.setText("");
                if (result.getStatus() == VocabSaveContract.SaveResult.Status.SAVED) {
                    StudyGardenManager.getInstance(requireContext()).recordVocabSaved();
                    Toast.makeText(requireContext(),
                            "Đã lưu \"" + wordToSave + "\" (+5 giọt sương).",
                            Toast.LENGTH_SHORT).show();
                } else {
                    Toast.makeText(requireContext(),
                            "Đã cập nhật \"" + wordToSave + "\" trong từ điển.",
                            Toast.LENGTH_SHORT).show();
                }
            }

            @Override
            public void onError(@NonNull Exception e) {
                if (!isAdded()) {
                    return;
                }
                btnInlineLookupSave.setEnabled(true);
                Toast.makeText(requireContext(), "Lỗi lưu từ: " + e.getMessage(), Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void submitInlineManualAdd() {
        String word = textOf(etInlineAddWord);
        String meaning = textOf(etInlineAddMeaning);
        if (word.isEmpty() || meaning.isEmpty()) {
            Toast.makeText(requireContext(), "Nhập từ vựng và nghĩa.", Toast.LENGTH_SHORT).show();
            return;
        }
        VocabSaveContract.QuickSaveRequest request = new VocabSaveContract.QuickSaveRequest.Builder(word, meaning)
                .deckId(selectedDeckId)
                .phonetic(textOf(etInlineAddPhonetic))
                .exampleSentence(textOf(etInlineAddExample))
                .duplicatePolicy(VocabSaveContract.DuplicatePolicy.UPDATE_EXISTING)
                .build();

        etInlineAddWord.setText("");
        etInlineAddPhonetic.setText("");
        etInlineAddMeaning.setText("");
        etInlineAddExample.setText("");
        cardInlineAdd.setVisibility(View.GONE);

        quickSaveController.save(request, new VocabSaveContract.SaveCallback() {
            @Override
            public void onSuccess(@NonNull VocabSaveContract.SaveResult result) {
                if (!isAdded()) {
                    return;
                }
                if (result.getStatus() == VocabSaveContract.SaveResult.Status.SAVED) {
                    StudyGardenManager.getInstance(requireContext()).recordVocabSaved();
                    Toast.makeText(requireContext(),
                            "Đã thêm \"" + word + "\" (+5 giọt sương).",
                            Toast.LENGTH_SHORT).show();
                } else {
                    Toast.makeText(requireContext(),
                            "Đã cập nhật \"" + word + "\" trong từ điển.",
                            Toast.LENGTH_SHORT).show();
                }
            }

            @Override
            public void onError(@NonNull Exception e) {
                if (isAdded()) {
                    Toast.makeText(requireContext(), "Lỗi thêm từ: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                }
            }
        });
    }

    private void observeViewModel() {
        viewModel.getDictionaryItems().observe(getViewLifecycleOwner(), items -> {
            List<DictionaryItemSummary> list = items != null ? items : new ArrayList<>();
            adapter.submitList(list);
            layoutEmpty.setVisibility(list.isEmpty() ? View.VISIBLE : View.GONE);
            updateEmptyQueryButton();

            int total = list.size();
            int mastered = 0;
            int learning = 0;
            for (DictionaryItemSummary s : list) {
                if (s == null || s.isAllSuspended()) {
                    continue;
                }
                if (s.resolvePrimaryStatus() == CardStatus.REVIEW) {
                    mastered++;
                } else {
                    learning++;
                }
            }
            if (tvStatTotal != null) {
                tvStatTotal.setText(String.valueOf(total));
            }
            if (tvStatLearning != null) {
                tvStatLearning.setText(String.valueOf(learning));
            }
            if (tvStatMastered != null) {
                tvStatMastered.setText(String.valueOf(mastered));
            }

            if (tvCountBadge != null) {
                if (list.isEmpty()) {
                    tvCountBadge.setVisibility(View.GONE);
                } else {
                    tvCountBadge.setVisibility(View.VISIBLE);
                    tvCountBadge.setText(String.valueOf(total));
                }
            }
        });

        viewModel.getDecksWithCount().observe(getViewLifecycleOwner(), decks -> {
            currentDecks.clear();
            if (decks != null) {
                currentDecks.addAll(decks);
            }
            renderDeckChips();
        });

        viewModel.getSyncState().observe(getViewLifecycleOwner(), state -> {
            if (state == null || state.isIdle() || state.isLoading()) {
                return;
            }
            if (state.isSuccess()) {
                Toast.makeText(requireContext(), "Đã đồng bộ đám mây.", Toast.LENGTH_SHORT).show();
            } else if (state.isError()) {
                Toast.makeText(requireContext(),
                        "Chế độ Offline — đăng nhập ở Hồ sơ để đồng bộ.",
                        Toast.LENGTH_SHORT).show();
            }
        });

        viewModel.getActionState().observe(getViewLifecycleOwner(), state -> {
            if (state != null && state.isError()) {
                Toast.makeText(requireContext(), state.getErrorMessage(), Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void updateEmptyQueryButton() {
        if (layoutEmpty == null || layoutEmpty.getVisibility() != View.VISIBLE) {
            return;
        }
        String q = etSearch != null && etSearch.getText() != null
                ? etSearch.getText().toString().trim()
                : "";
        if (!q.isEmpty()) {
            tvEmpty.setText("Chưa lưu \"" + q + "\" trong từ điển.");
            btnEmptyLookupQuery.setVisibility(View.VISIBLE);
            btnEmptyLookupQuery.setText("Tra & lưu \"" + q + "\"");
        } else {
            tvEmpty.setText(R.string.dict_empty_state);
            btnEmptyLookupQuery.setVisibility(View.GONE);
        }
    }

    private void renderDeckChips() {
        chipGroupDecks.removeAllViews();

        int totalNotes = 0;
        for (DeckWithNoteCount item : currentDecks) {
            totalNotes += item.getNoteCount();
        }

        Chip allChip = new Chip(requireContext());
        allChip.setText(totalNotes > 0
                ? getString(R.string.dict_all_decks) + " · " + totalNotes
                : getString(R.string.dict_all_decks));
        allChip.setCheckable(true);
        allChip.setChecked(selectedDeckId == null);
        allChip.setEnsureMinTouchTargetSize(false);
        allChip.setOnClickListener(v -> {
            selectedDeckId = null;
            viewModel.setDeckFilter(null);
            adapter.notifyDataSetChanged();
        });
        chipGroupDecks.addView(allChip);

        for (DeckWithNoteCount item : currentDecks) {
            if (item.getDeck() == null) {
                continue;
            }
            String deckId = item.getDeck().getId();
            Chip chip = new Chip(requireContext());
            int count = item.getNoteCount();
            chip.setText(count > 0 ? item.getDeck().getName() + " · " + count : item.getDeck().getName());
            chip.setCheckable(true);
            chip.setChecked(deckId != null && deckId.equals(selectedDeckId));
            chip.setEnsureMinTouchTargetSize(false);
            chip.setOnClickListener(v -> {
                selectedDeckId = deckId;
                viewModel.setDeckFilter(deckId);
                adapter.notifyDataSetChanged();
            });
            chipGroupDecks.addView(chip);
        }

        // Chip "+ Bộ thẻ" ngay cuối thanh bộ lọc để tạo bộ thẻ trực tiếp không cần nút rời
        Chip addDeckChip = new Chip(requireContext());
        addDeckChip.setText("+ Bộ thẻ");
        addDeckChip.setCheckable(false);
        addDeckChip.setEnsureMinTouchTargetSize(false);
        addDeckChip.setOnClickListener(v -> {
            boolean show = layoutInlineCreateDeck.getVisibility() != View.VISIBLE;
            layoutInlineCreateDeck.setVisibility(show ? View.VISIBLE : View.GONE);
            if (show) {
                etInlineDeckName.requestFocus();
            }
        });
        chipGroupDecks.addView(addDeckChip);
    }

    @NonNull
    private static String textOf(@Nullable EditText et) {
        return et != null && et.getText() != null ? et.getText().toString().trim() : "";
    }

    private void speakWord(@NonNull String word) {
        if (!TtsLocaleHelper.speak(textToSpeech, ttsReady, word, prefsManager.getSourceLang(), "dict_tts")) {
            Toast.makeText(requireContext(), "Trình phát âm đang khởi tạo…", Toast.LENGTH_SHORT).show();
        }
    }

    private final class VocabAdapter extends RecyclerView.Adapter<VocabViewHolder> {

        private final List<DictionaryItemSummary> items = new ArrayList<>();

        void submitList(@NonNull List<DictionaryItemSummary> newItems) {
            items.clear();
            items.addAll(newItems);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public VocabViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View itemView = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.dict_item_vocab, parent, false);
            return new VocabViewHolder(itemView);
        }

        @Override
        public void onBindViewHolder(@NonNull VocabViewHolder holder, int position) {
            android.content.Context itemCtx = holder.itemView.getContext();
            DictionaryItemSummary item = items.get(position);
            String rawWord = item.getWord() != null ? item.getWord().trim() : "";
            holder.tvWord.setText(rawWord);
            holder.tvMeaning.setText(item.getMeaning());

            String initial = !rawWord.isEmpty()
                    ? rawWord.substring(0, 1).toUpperCase(Locale.ROOT)
                    : "•";
            holder.tvInitialBadge.setText(initial);

            CardStatus primaryStatus = item.resolvePrimaryStatus();
            if (primaryStatus == CardStatus.REVIEW) {
                holder.tvInitialBadge.setBackgroundResource(R.drawable.bg_icon_badge_emerald);
                holder.tvInitialBadge.setTextColor(itemCtx.getColor(R.color.garden_ink_primary));
            } else if (primaryStatus == CardStatus.RELEARNING) {
                holder.tvInitialBadge.setBackgroundResource(R.drawable.bg_icon_badge_amber);
                holder.tvInitialBadge.setTextColor(itemCtx.getColor(R.color.streak_ink));
            } else {
                holder.tvInitialBadge.setBackgroundResource(R.drawable.bg_icon_badge_indigo);
                holder.tvInitialBadge.setTextColor(itemCtx.getColor(R.color.brand_primary));
            }

            // Chỉ hiện nhãn tên Bộ thẻ khi đang xem chế độ "Tất cả" để tránh lặp lại tên bộ thẻ ở mọi dòng
            if (selectedDeckId == null && item.getDeckName() != null && !item.getDeckName().isEmpty()) {
                holder.tvDeckName.setVisibility(View.VISIBLE);
                holder.tvDeckName.setText(item.getDeckName());
            } else {
                holder.tvDeckName.setVisibility(View.GONE);
            }

            SrsUiFormatter.bindStatusBadge(
                    holder.tvStatusBadge,
                    primaryStatus,
                    item.isAllSuspended()
            );

            StringBuilder meta = new StringBuilder();
            if (item.getPhonetic() != null && !item.getPhonetic().isEmpty()) {
                meta.append(item.getPhonetic());
            }
            if (item.getPartOfSpeech() != null && !item.getPartOfSpeech().isEmpty()) {
                if (meta.length() > 0) {
                    meta.append(" · ");
                }
                meta.append(item.getPartOfSpeech());
            }
            if (meta.length() > 0) {
                holder.tvPhoneticPos.setVisibility(View.VISIBLE);
                holder.tvPhoneticPos.setText(meta.toString());
            } else {
                holder.tvPhoneticPos.setVisibility(View.GONE);
            }

            holder.btnSpeak.setOnClickListener(v -> speakWord(item.getWord()));
            holder.itemView.setOnClickListener(v -> {
                Intent detailIntent = new Intent(itemCtx, VocabDetailActivity.class);
                detailIntent.putExtra(VocabDetailActivity.EXTRA_NOTE_ID, item.getId());
                startActivity(detailIntent);
            });
            holder.itemView.setOnLongClickListener(v -> {
                if (isAdded()) {
                    new MaterialAlertDialogBuilder(itemCtx)
                            .setTitle("Xóa \"" + item.getWord() + "\"?")
                            .setPositiveButton(R.string.common_delete, (d, w) -> viewModel.deleteNote(item.getId()))
                            .setNegativeButton(R.string.common_cancel, null)
                            .show();
                }
                return true;
            });
        }

        @Override
        public int getItemCount() {
            return items.size();
        }
    }

    private static final class VocabViewHolder extends RecyclerView.ViewHolder {
        final TextView tvInitialBadge;
        final TextView tvWord;
        final TextView tvStatusBadge;
        final TextView tvPhoneticPos;
        final TextView tvMeaning;
        final TextView tvDeckName;
        final View btnSpeak;

        VocabViewHolder(@NonNull View itemView) {
            super(itemView);
            tvInitialBadge = itemView.findViewById(R.id.tvItemInitialBadge);
            tvWord = itemView.findViewById(R.id.tvItemWord);
            tvStatusBadge = itemView.findViewById(R.id.tvItemStatusBadge);
            tvPhoneticPos = itemView.findViewById(R.id.tvItemPhoneticPos);
            tvMeaning = itemView.findViewById(R.id.tvItemMeaning);
            tvDeckName = itemView.findViewById(R.id.tvItemDeckName);
            btnSpeak = itemView.findViewById(R.id.btnItemSpeak);
        }
    }
}
