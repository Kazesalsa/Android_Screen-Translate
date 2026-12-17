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
import android.widget.EditText;
import android.widget.LinearLayout;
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
import com.dack.screentranslate.common.utils.PrefsManager;
import com.dack.screentranslate.common.utils.SrsUiFormatter;
import com.dack.screentranslate.common.utils.TtsLocaleHelper;
import com.dack.screentranslate.common.utils.WindowInsetsHelper;
import com.dack.screentranslate.feature_dictionary.DictionaryModule;
import com.dack.screentranslate.feature_dictionary.data.local.model.DeckWithNoteCount;
import com.dack.screentranslate.feature_dictionary.data.local.model.DictionaryItemSummary;
import com.dack.screentranslate.feature_dictionary.data.repository.VocabRepository;
import com.dack.screentranslate.feature_dictionary.quicksave.QuickSaveWordDialogView;
import com.dack.screentranslate.feature_dictionary.viewmodel.DictionaryViewModel;
import com.dack.screentranslate.feature_dictionary.viewmodel.SortMode;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.util.ArrayList;
import java.util.List;

/**
 * Tab Từ điển cá nhân (TV3): tìm kiếm, lọc theo bộ thẻ, sắp xếp, tra cứu nhanh,
 * thêm bộ thẻ/từ mới và mở màn hình chi tiết từ vựng.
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
            "Mới nhất", "Cũ nhất", "Tên A → Z", "Tên Z → A", "Cập nhật gần đây"
    };

    private DictionaryViewModel viewModel;
    private PrefsManager prefsManager;
    private VocabAdapter adapter;

    private TextView tvSubtitleCount;
    private EditText etSearch;
    private ChipGroup chipGroupDecks;
    private Spinner spinnerSort;
    private TextView tvEmpty;

    private final List<DeckWithNoteCount> currentDecks = new ArrayList<>();
    @Nullable
    private String selectedDeckId;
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
        viewModel = new ViewModelProvider(this, module.getViewModelFactory())
                .get(DictionaryViewModel.class);

        tvSubtitleCount = view.findViewById(R.id.tvDictSubtitleCount);
        etSearch = view.findViewById(R.id.etDictSearch);
        chipGroupDecks = view.findViewById(R.id.chipGroupDecks);
        spinnerSort = view.findViewById(R.id.spinnerDictSort);
        tvEmpty = view.findViewById(R.id.tvDictEmpty);

        RecyclerView rvItems = view.findViewById(R.id.rvDictItems);
        rvItems.setLayoutManager(new LinearLayoutManager(requireContext()));
        adapter = new VocabAdapter();
        rvItems.setAdapter(adapter);

        initTts();
        setupSortSpinner();
        bindEvents(view);
        observeViewModel();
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
                requireContext(), android.R.layout.simple_spinner_dropdown_item, SORT_LABELS);
        spinnerSort.setAdapter(sortAdapter);
        spinnerSort.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                viewModel.setSortMode(SORT_MODES[position]);
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
                // No-op
            }
        });
    }

    private void bindEvents(@NonNull View root) {
        root.findViewById(R.id.btnDictHistory).setOnClickListener(v ->
                startActivity(new Intent(requireContext(), HistoryActivity.class)));

        root.findViewById(R.id.btnDictSync).setOnClickListener(v -> viewModel.refreshSync());

        root.findViewById(R.id.btnDictQuickLookup).setOnClickListener(v -> triggerQuickLookup());

        etSearch.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                if (adapter.getItemCount() == 0 && !etSearch.getText().toString().trim().isEmpty()) {
                    triggerQuickLookup();
                }
                return true;
            }
            return false;
        });

        root.findViewById(R.id.btnDictAddDeck).setOnClickListener(v -> showCreateDeckDialog());
        root.findViewById(R.id.btnDictAddVocab).setOnClickListener(v -> showAddVocabDialog());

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
    }

    private void triggerQuickLookup() {
        String query = etSearch.getText().toString().trim();
        if (query.isEmpty()) {
            Toast.makeText(requireContext(), "Nhập từ hoặc câu vào ô tìm kiếm để tra nghĩa nhanh.", Toast.LENGTH_SHORT).show();
            return;
        }
        QuickSaveWordDialogView.showInDialog(
                requireContext(),
                query,
                prefsManager.getSourceLang(),
                prefsManager.getTargetLang()
        );
    }

    private void observeViewModel() {
        viewModel.getDictionaryItems().observe(getViewLifecycleOwner(), items -> {
            List<DictionaryItemSummary> list = items != null ? items : new ArrayList<>();
            adapter.submitList(list);
            tvEmpty.setVisibility(list.isEmpty() ? View.VISIBLE : View.GONE);
            if (tvSubtitleCount != null) {
                tvSubtitleCount.setText(list.size() + " từ hiển thị");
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
                Toast.makeText(requireContext(), "Đã đồng bộ Từ điển với đám mây.", Toast.LENGTH_SHORT).show();
            } else if (state.isError()) {
                Toast.makeText(requireContext(),
                        "Đang dùng Từ điển Offline trên máy (đăng nhập ở tab Hồ sơ để đồng bộ đám mây).",
                        Toast.LENGTH_SHORT).show();
            }
        });

        viewModel.getActionState().observe(getViewLifecycleOwner(), state -> {
            if (state != null && state.isError()) {
                Toast.makeText(requireContext(), state.getErrorMessage(), Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void renderDeckChips() {
        chipGroupDecks.removeAllViews();

        int totalNotes = 0;
        for (DeckWithNoteCount item : currentDecks) {
            totalNotes += item.getNoteCount();
        }

        Chip allChip = new Chip(requireContext());
        allChip.setText(getString(R.string.dict_all_decks) + " (" + totalNotes + ")");
        allChip.setCheckable(true);
        allChip.setChecked(selectedDeckId == null);
        allChip.setOnClickListener(v -> {
            selectedDeckId = null;
            viewModel.setDeckFilter(null);
        });
        chipGroupDecks.addView(allChip);

        for (DeckWithNoteCount item : currentDecks) {
            if (item.getDeck() == null) {
                continue;
            }
            String deckId = item.getDeck().getId();
            Chip chip = new Chip(requireContext());
            chip.setText(item.getDeck().getName() + " (" + item.getNoteCount() + ")");
            chip.setCheckable(true);
            chip.setChecked(deckId.equals(selectedDeckId));
            chip.setOnClickListener(v -> {
                selectedDeckId = deckId;
                viewModel.setDeckFilter(deckId);
            });
            chipGroupDecks.addView(chip);
        }
    }

    private void showCreateDeckDialog() {
        LinearLayout container = createDialogFormContainer();
        TextInputEditText etName = addOutlinedField(container, "Tên bộ thẻ (vd: TOEIC, Manga Nhật…)", 0);
        TextInputEditText etDesc = addOutlinedField(container, "Mô tả ngắn (tùy chọn)", 10);

        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Tạo bộ thẻ mới")
                .setView(container)
                .setPositiveButton(R.string.common_save, (d, which) -> {
                    String name = textOf(etName);
                    if (name.isEmpty()) {
                        Toast.makeText(requireContext(), "Tên bộ thẻ không được để trống.", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    viewModel.createDeck(name, null, textOf(etDesc));
                })
                .setNegativeButton(R.string.common_cancel, null)
                .show();
    }

    private void showAddVocabDialog() {
        LinearLayout container = createDialogFormContainer();
        TextInputEditText etWord = addOutlinedField(container, "Từ vựng (bắt buộc)", 0);
        TextInputEditText etMeaning = addOutlinedField(container, "Nghĩa tiếng Việt (bắt buộc)", 10);
        TextInputEditText etPhonetic = addOutlinedField(container, "Phiên âm (tùy chọn)", 10);
        TextInputEditText etPos = addOutlinedField(container, "Loại từ (noun, verb, adj…)", 10);
        TextInputEditText etExample = addOutlinedField(container, "Câu ví dụ (tùy chọn)", 10);

        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Thêm từ vựng mới")
                .setView(container)
                .setPositiveButton(R.string.common_save, (d, which) -> {
                    String word = textOf(etWord);
                    String meaning = textOf(etMeaning);
                    if (word.isEmpty() || meaning.isEmpty()) {
                        Toast.makeText(requireContext(), "Vui lòng nhập đầy đủ từ vựng và nghĩa.", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    VocabRepository.NoteCreateInput input = new VocabRepository.NoteCreateInput.Builder(word, meaning)
                            .deckId(selectedDeckId)
                            .phonetic(textOf(etPhonetic))
                            .partOfSpeech(textOf(etPos))
                            .exampleSentence(textOf(etExample))
                            .build();
                    viewModel.addNote(input);
                })
                .setNegativeButton(R.string.common_cancel, null)
                .show();
    }

    @NonNull
    private LinearLayout createDialogFormContainer() {
        float density = getResources().getDisplayMetrics().density;
        int padH = Math.round(20f * density);
        int padTop = Math.round(12f * density);
        int padBottom = Math.round(4f * density);
        LinearLayout container = new LinearLayout(requireContext());
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(padH, padTop, padH, padBottom);
        return container;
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

    @NonNull
    private static String textOf(@Nullable TextInputEditText et) {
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
            DictionaryItemSummary item = items.get(position);
            holder.tvWord.setText(item.getWord());
            holder.tvMeaning.setText(item.getMeaning());
            holder.tvDeckName.setText(item.getDeckName() + "  ·  " + item.getCardCount() + " thẻ Anki");

            SrsUiFormatter.bindStatusBadge(
                    holder.tvStatusBadge,
                    item.resolvePrimaryStatus(),
                    item.isAllSuspended()
            );

            StringBuilder meta = new StringBuilder();
            if (item.getPhonetic() != null && !item.getPhonetic().isEmpty()) {
                meta.append(item.getPhonetic());
            }
            if (item.getPartOfSpeech() != null && !item.getPartOfSpeech().isEmpty()) {
                if (meta.length() > 0) {
                    meta.append("  ·  ");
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
                Intent detailIntent = new Intent(requireContext(), VocabDetailActivity.class);
                detailIntent.putExtra(VocabDetailActivity.EXTRA_NOTE_ID, item.getId());
                startActivity(detailIntent);
            });
            holder.itemView.setOnLongClickListener(v -> {
                new MaterialAlertDialogBuilder(requireContext())
                        .setTitle("Xóa từ \"" + item.getWord() + "\"?")
                        .setMessage("Thao tác này sẽ xóa cả các thẻ học Anki gắn với từ này.")
                        .setPositiveButton(R.string.common_delete, (d, w) -> viewModel.deleteNote(item.getId()))
                        .setNegativeButton(R.string.common_cancel, null)
                        .show();
                return true;
            });
        }

        @Override
        public int getItemCount() {
            return items.size();
        }
    }

    private static final class VocabViewHolder extends RecyclerView.ViewHolder {
        final TextView tvWord;
        final TextView tvStatusBadge;
        final TextView tvPhoneticPos;
        final TextView tvMeaning;
        final TextView tvDeckName;
        final View btnSpeak;

        VocabViewHolder(@NonNull View itemView) {
            super(itemView);
            tvWord = itemView.findViewById(R.id.tvItemWord);
            tvStatusBadge = itemView.findViewById(R.id.tvItemStatusBadge);
            tvPhoneticPos = itemView.findViewById(R.id.tvItemPhoneticPos);
            tvMeaning = itemView.findViewById(R.id.tvItemMeaning);
            tvDeckName = itemView.findViewById(R.id.tvItemDeckName);
            btnSpeak = itemView.findViewById(R.id.btnItemSpeak);
        }
    }
}
