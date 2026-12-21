package com.dack.screentranslate.feature_dictionary.ui;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.PopupMenu;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.core.widget.NestedScrollView;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.dack.screentranslate.R;
import com.dack.screentranslate.common.contract.VocabSaveContract;
import com.dack.screentranslate.common.model.enums.CardStatus;
import com.dack.screentranslate.common.utils.AudioPlaybackHelper;
import com.dack.screentranslate.common.utils.LanguageCatalog;
import com.dack.screentranslate.common.utils.OcrCaptureHelper;
import com.dack.screentranslate.common.utils.PermissionHelper;
import com.dack.screentranslate.common.utils.PrefsManager;
import com.dack.screentranslate.common.utils.SrsUiFormatter;
import com.dack.screentranslate.common.utils.TtsLocaleHelper;
import com.dack.screentranslate.common.utils.WindowInsetsHelper;
import com.dack.screentranslate.feature_anki.garden.StudyGardenManager;
import com.dack.screentranslate.feature_anki.ui.deck.AnkiDecksActivity;
import com.dack.screentranslate.feature_dictionary.DictionaryModule;
import com.dack.screentranslate.feature_dictionary.data.local.RecentDictionarySearches;
import com.dack.screentranslate.feature_dictionary.data.local.model.DeckWithNoteCount;
import com.dack.screentranslate.feature_dictionary.data.local.model.DictionaryItemSummary;
import com.dack.screentranslate.feature_dictionary.data.remote.DictionaryEntryDto;
import com.dack.screentranslate.feature_dictionary.domain.lookup.LookupResponse;
import com.dack.screentranslate.feature_dictionary.domain.tokenizer.WordToken;
import com.dack.screentranslate.feature_dictionary.domain.tokenizer.WordTokenizer;
import com.dack.screentranslate.feature_dictionary.quicksave.QuickSaveController;
import com.dack.screentranslate.feature_dictionary.viewmodel.DictionaryFilter;
import com.dack.screentranslate.feature_dictionary.viewmodel.DictionaryViewModel;
import com.dack.screentranslate.feature_dictionary.viewmodel.SortMode;
import com.dack.screentranslate.feature_dictionary.viewmodel.UiState;
import com.dack.screentranslate.feature_pro_ml.ml.MlKitOcrManager;
import com.dack.screentranslate.feature_pro_ml.pro.ProUpgradeActivity;
import com.dack.screentranslate.feature_pro_ml.pro.SubscriptionManager;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Tab Từ điển chuyên sâu &amp; Sổ từ vựng cá nhân:
 * <ul>
 *     <li>Chọn cặp ngôn ngữ tra cứu trực tiếp &amp; hiển thị chip từ tra gần đây ngay trên màn hình.</li>
 *     <li>Tra từ điển trực tiếp tại chỗ (phiên âm, audio bản ngữ/TTS, đa nghĩa theo từ loại,
 *         đồng nghĩa/trái nghĩa chạm để tra tiếp, lưu nhanh vào Anki).</li>
 *     <li>Quản lý Sổ từ vựng cá nhân với bộ lọc Bộ thẻ, Trạng thái học SRS và Sắp xếp.</li>
 * </ul>
 */
public class DictionaryFragment extends Fragment {

    private static final SortMode[] SORT_MODES = {
            SortMode.NEWEST, SortMode.OLDEST, SortMode.ALPHA_ASC,
            SortMode.ALPHA_DESC, SortMode.RECENTLY_UPDATED
    };
    private static final String[] SORT_LABELS = {
            "Mới nhất", "Cũ nhất", "A – Z", "Z – A", "Vừa sửa"
    };
    private static final int MAX_RECENT_CHIPS = 8;
    private static final int MAX_INLINE_SENSES = 3;
    private static final String KEY_PENDING_CAPTURE_PATH = "dict_pending_capture_path";
    private static final String KEY_PENDING_CAPTURE_URI = "dict_pending_capture_uri";

    private DictionaryViewModel viewModel;
    private PrefsManager prefsManager;
    private SubscriptionManager subscriptionManager;
    private QuickSaveController quickSaveController;
    private final AudioPlaybackHelper audioPlayer = new AudioPlaybackHelper();
    @Nullable private MlKitOcrManager ocrManager;
    @Nullable private OcrCaptureHelper.CaptureTarget pendingCaptureTarget;
    @Nullable private AlertDialog ocrProgressDialog;
    @Nullable private BottomSheetDialog ocrPickerDialog;

    private VocabAdapter adapter;
    private RecyclerView list;
    private EditText etSearch;
    private View btnClearSearch;
    private MaterialButton btnLangPair;
    private View layoutRecentStrip;
    private ChipGroup chipGroupRecent;
    private View cardLookupPrompt;
    private TextView tvLookupPromptTitle;

    private View layoutWordbook;
    private MaterialButton btnDeckFilter;
    private MaterialButton btnSort;
    private ChipGroup chipGroupStatus;
    private Chip chipStatusAll;
    private Chip chipStatusNew;
    private Chip chipStatusRelearning;
    private Chip chipStatusReview;
    private TextView tvCount;
    private TextView tvEmptyTitle;
    private TextView tvEmpty;
    private MaterialButton btnEmptyAction;
    private View layoutEmpty;
    private View progressList;

    // Inline deep dictionary lookup views
    private NestedScrollView scrollLookupResult;
    private View layoutLookupLoading;
    private View cardLookupContent;
    private TextView tvLookupWord;
    private TextView tvLookupMeta;
    private TextView tvLookupSavedBadge;
    private TextView tvLookupNotice;
    private TextView tvLookupMeaning;
    private TextView tvLookupEnglishDef;
    private TextView tvLookupExample;
    private TextView tvLookupExampleMeaning;
    private MaterialButton btnLookupSave;
    private MaterialButton btnLookupCustomize;
    private View layoutLookupSenses;
    private LinearLayout containerSenses;
    private MaterialButton btnLookupAllSenses;

    @Nullable private String renderedDeckId;
    @Nullable private DictionaryFilter renderedFilter;
    private boolean resetScroll;
    private boolean suppressStatusChipEvents;
    private boolean suppressSearchEvents;
    private final List<DeckWithNoteCount> currentDecks = new ArrayList<>();
    @Nullable private String activeLookupQuery;
    @Nullable private LookupResponse currentLookupResponse;
    @Nullable private String lastLookupLangPair;
    private boolean pendingRefreshAfterDetail;
    @Nullable private DictionaryWordSheet wordSheet;
    @Nullable private AlertDialog definitionDialog;
    @Nullable private TextToSpeech textToSpeech;
    private boolean ttsReady;
    private final OnBackPressedCallback inlineLookupBackCallback = new OnBackPressedCallback(false) {
        @Override
        public void handleOnBackPressed() {
            closeInlineLookup();
        }
    };

    private final ActivityResultLauncher<Intent> voiceInputLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (!isAdded() || result.getResultCode() != Activity.RESULT_OK) {
                    return;
                }
                String spoken = OcrCaptureHelper.extractFirstSpeechResult(result.getData());
                if (spoken == null) {
                    return;
                }
                String cleaned = WordTokenizer.cleanLookupWord(spoken);
                if (WordTokenizer.isValidLookupWord(cleaned)) {
                    triggerInlineLookup(cleaned);
                } else {
                    etSearch.setText(spoken);
                    etSearch.setSelection(spoken.length());
                }
            });

    private final ActivityResultLauncher<String> cameraPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (!isAdded()) {
                    return;
                }
                if (granted) {
                    launchCameraCapture();
                } else {
                    Toast.makeText(requireContext(), R.string.dict_camera_permission_denied, Toast.LENGTH_SHORT).show();
                }
            });

    private final ActivityResultLauncher<Uri> takePictureLauncher =
            registerForActivityResult(new ActivityResultContracts.TakePicture(), success -> {
                OcrCaptureHelper.CaptureTarget target = pendingCaptureTarget;
                pendingCaptureTarget = null;
                if (!isAdded() || target == null) {
                    if (target != null) {
                        OcrCaptureHelper.deleteQuietly(target.file);
                    }
                    return;
                }
                if (Boolean.TRUE.equals(success)) {
                    scanImageUri(target.uri, target.file);
                } else {
                    OcrCaptureHelper.deleteQuietly(target.file);
                }
            });

    private final ActivityResultLauncher<PickVisualMediaRequest> pickImageLauncher =
            registerForActivityResult(new ActivityResultContracts.PickVisualMedia(), uri -> {
                if (isAdded() && uri != null) {
                    scanImageUri(uri, null);
                }
            });

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.dict_fragment_dictionary, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        WindowInsetsHelper.applyTopInset(view.findViewById(R.id.topBarDictionary));
        prefsManager = PrefsManager.getInstance(requireContext());
        subscriptionManager = SubscriptionManager.getInstance(requireContext());
        DictionaryModule module = DictionaryModule.getInstance(requireContext());
        quickSaveController = module.createQuickSaveController();
        viewModel = new ViewModelProvider(this, module.getViewModelFactory()).get(DictionaryViewModel.class);

        bindViews(view);

        if (savedInstanceState != null && pendingCaptureTarget == null) {
            String path = savedInstanceState.getString(KEY_PENDING_CAPTURE_PATH);
            String uriStr = savedInstanceState.getString(KEY_PENDING_CAPTURE_URI);
            if (path != null && uriStr != null) {
                pendingCaptureTarget = new OcrCaptureHelper.CaptureTarget(
                        new java.io.File(path), Uri.parse(uriStr));
            }
        }

        list.setLayoutManager(new LinearLayoutManager(requireContext()));
        adapter = new VocabAdapter();
        adapter.setStateRestorationPolicy(RecyclerView.Adapter.StateRestorationPolicy.PREVENT_WHEN_EMPTY);
        list.setAdapter(adapter);

        String query = filter().getQuery();
        suppressSearchEvents = true;
        etSearch.setText(query);
        suppressSearchEvents = false;
        btnClearSearch.setVisibility(query == null ? View.GONE : View.VISIBLE);

        bindEvents(view);
        observeViewModel();
        refreshLanguageAndRecents();
        renderLookupPrompt();
        requireActivity().getOnBackPressedDispatcher().addCallback(
                getViewLifecycleOwner(), inlineLookupBackCallback);

        textToSpeech = new TextToSpeech(requireContext().getApplicationContext(),
                status -> ttsReady = status == TextToSpeech.SUCCESS);
    }

    private void bindViews(@NonNull View view) {
        btnLangPair = view.findViewById(R.id.btnDictLangPair);
        etSearch = view.findViewById(R.id.etDictSearch);
        btnClearSearch = view.findViewById(R.id.btnDictClearSearch);
        layoutRecentStrip = view.findViewById(R.id.layoutDictRecentStrip);
        chipGroupRecent = view.findViewById(R.id.chipGroupDictRecent);
        cardLookupPrompt = view.findViewById(R.id.cardDictLookupPrompt);
        tvLookupPromptTitle = view.findViewById(R.id.tvDictLookupPromptTitle);

        layoutWordbook = view.findViewById(R.id.layoutDictWordbook);
        btnDeckFilter = view.findViewById(R.id.btnDictDeckFilter);
        btnSort = view.findViewById(R.id.btnDictSort);
        chipGroupStatus = view.findViewById(R.id.chipGroupDictStatus);
        chipStatusAll = view.findViewById(R.id.chipDictStatusAll);
        chipStatusNew = view.findViewById(R.id.chipDictStatusNew);
        chipStatusRelearning = view.findViewById(R.id.chipDictStatusRelearning);
        chipStatusReview = view.findViewById(R.id.chipDictStatusReview);
        tvCount = view.findViewById(R.id.tvDictCountBadge);
        tvEmptyTitle = view.findViewById(R.id.tvDictEmptyTitle);
        tvEmpty = view.findViewById(R.id.tvDictEmpty);
        btnEmptyAction = view.findViewById(R.id.btnDictEmptyAction);
        layoutEmpty = view.findViewById(R.id.layoutDictEmpty);
        progressList = view.findViewById(R.id.progressDictList);
        list = view.findViewById(R.id.rvDictItems);

        scrollLookupResult = view.findViewById(R.id.scrollDictLookupResult);
        layoutLookupLoading = view.findViewById(R.id.layoutDictLookupLoading);
        cardLookupContent = view.findViewById(R.id.cardDictLookupContent);
        tvLookupWord = view.findViewById(R.id.tvDictLookupWord);
        tvLookupMeta = view.findViewById(R.id.tvDictLookupMeta);
        tvLookupSavedBadge = view.findViewById(R.id.tvDictLookupSavedBadge);
        tvLookupNotice = view.findViewById(R.id.tvDictLookupNotice);
        tvLookupMeaning = view.findViewById(R.id.tvDictLookupMeaning);
        tvLookupEnglishDef = view.findViewById(R.id.tvDictLookupEnglishDef);
        tvLookupExample = view.findViewById(R.id.tvDictLookupExample);
        tvLookupExampleMeaning = view.findViewById(R.id.tvDictLookupExampleMeaning);
        btnLookupSave = view.findViewById(R.id.btnDictLookupSave);
        btnLookupCustomize = view.findViewById(R.id.btnDictLookupCustomize);
        layoutLookupSenses = view.findViewById(R.id.layoutDictLookupSenses);
        containerSenses = view.findViewById(R.id.containerDictSenses);
        btnLookupAllSenses = view.findViewById(R.id.btnDictLookupAllSenses);
    }

    private void bindEvents(@NonNull View view) {
        btnLangPair.setOnClickListener(v -> showLanguagePairDialog());
        view.findViewById(R.id.btnDictAddVocab).setOnClickListener(v -> openManualWordSheet());
        view.findViewById(R.id.btnDictQuickLookup).setOnClickListener(v -> lookupCurrentSearch());
        view.findViewById(R.id.btnDictVoice).setOnClickListener(v -> startVoiceSearch());
        view.findViewById(R.id.btnDictCamera).setOnClickListener(v -> startCameraScan());
        view.findViewById(R.id.btnDictGallery).setOnClickListener(v -> startGalleryScan());
        cardLookupPrompt.setOnClickListener(v -> lookupCurrentSearch());
        view.findViewById(R.id.btnDictPromptTrigger).setOnClickListener(v -> lookupCurrentSearch());
        view.findViewById(R.id.btnDictClearRecent).setOnClickListener(v -> confirmClearRecentSearches());
        view.findViewById(R.id.btnDictMenu).setOnClickListener(this::showMenu);

        btnDeckFilter.setOnClickListener(v -> showDeckFilter());
        btnSort.setOnClickListener(v -> showSortMenu());

        chipGroupStatus.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (suppressStatusChipEvents || checkedIds.isEmpty()) {
                return;
            }
            int checkedId = checkedIds.get(0);
            if (checkedId == R.id.chipDictStatusNew) {
                viewModel.setCardStatusFilter(CardStatus.NEW);
            } else if (checkedId == R.id.chipDictStatusRelearning) {
                viewModel.setCardStatusFilter(CardStatus.RELEARNING);
            } else if (checkedId == R.id.chipDictStatusReview) {
                viewModel.setCardStatusFilter(CardStatus.REVIEW);
            } else {
                viewModel.setCardStatusFilter(null);
            }
        });

        btnClearSearch.setOnClickListener(v -> {
            etSearch.setText("");
            closeInlineLookup();
        });

        btnEmptyAction.setOnClickListener(v -> {
            if (filter().getQuery() != null && WordTokenizer.isValidLookupWord(filter().getQuery())) {
                lookupCurrentSearch();
            } else if (filter().getDeckId() != null || filter().getCardStatus() != null) {
                viewModel.clearFilters();
            } else {
                focusSearch();
            }
        });

        etSearch.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                lookupCurrentSearch();
                return true;
            }
            return false;
        });

        etSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void afterTextChanged(Editable s) {}
            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                etSearch.setError(null);
                String query = s != null ? s.toString().trim() : "";
                btnClearSearch.setVisibility(query.isEmpty() ? View.GONE : View.VISIBLE);
                if (!suppressSearchEvents) {
                    viewModel.setSearchQuery(query);
                }
                if (query.isEmpty()) {
                    closeInlineLookup();
                } else if (activeLookupQuery != null && !activeLookupQuery.equalsIgnoreCase(query)) {
                    closeInlineLookup();
                }
                renderRecentChips();
                renderLookupPrompt();
            }
        });

        view.findViewById(R.id.btnDictLookupClose).setOnClickListener(v -> closeInlineLookup());
        view.findViewById(R.id.btnDictLookupSpeak).setOnClickListener(v -> {
            if (currentLookupResponse != null) {
                speakWithAudioFallback(currentLookupResponse.getMatchedWord(), currentLookupResponse.getAudioUrl());
            } else if (activeLookupQuery != null) {
                speakWord(activeLookupQuery);
            }
        });
        btnLookupSave.setOnClickListener(v -> handleInlineSaveOrOpen());
        btnLookupCustomize.setOnClickListener(v -> openCustomizeSheetForCurrentLookup());
        btnLookupAllSenses.setOnClickListener(v -> showAllDefinitionsDialog());
    }

    private void observeViewModel() {
        viewModel.getDictionaryItems().observe(getViewLifecycleOwner(), items -> {
            List<DictionaryItemSummary> words = items != null ? items : Collections.emptyList();
            adapter.submitList(words, () -> {
                if (getView() != null && resetScroll) {
                    list.scrollToPosition(0);
                    resetScroll = false;
                }
            });
            progressList.setVisibility(View.GONE);
            tvCount.setText(getString(R.string.dict_result_count, words.size()));
            layoutEmpty.setVisibility(words.isEmpty() ? View.VISIBLE : View.GONE);
            renderEmpty();
        });

        viewModel.getDecksWithCount().observe(getViewLifecycleOwner(), decks -> {
            currentDecks.clear();
            if (decks != null) {
                currentDecks.addAll(decks);
            }
            String selected = filter().getDeckId();
            if (selected != null && currentDecks.stream().noneMatch(item ->
                    item.getDeck() != null && selected.equals(item.getDeck().getId()))) {
                viewModel.setDeckFilter(null);
            }
            renderFilter();
        });

        viewModel.getFilter().observe(getViewLifecycleOwner(), current -> {
            if (renderedFilter != null && !renderedFilter.equals(current)) {
                resetScroll = true;
            }
            renderedFilter = current;
            renderFilter();
            renderEmpty();
            if (!Objects.equals(renderedDeckId, current.getDeckId())) {
                renderedDeckId = current.getDeckId();
                adapter.notifyDataSetChanged();
            }
        });

        viewModel.getQuickLookupState().observe(getViewLifecycleOwner(), this::renderQuickLookupState);

        viewModel.getSyncState().observe(getViewLifecycleOwner(), state -> {
            if (state != null && state.isSuccess()) {
                showMessage(getString(R.string.dict_sync_success));
            } else if (state != null && state.isError()) {
                showMessage(getString(R.string.dict_sync_error));
            }
        });

        viewModel.getActionState().observe(getViewLifecycleOwner(), state -> {
            if (state != null && state.isError()) {
                showMessage(state.getErrorMessage());
            }
        });
    }

    @Override
    public void onStart() {
        super.onStart();
        viewModel.startRealtimeSync();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (!isHidden()) {
            String currentPair = LanguageCatalog.formatPair(prefsManager.getSourceLang(), prefsManager.getTargetLang());
            boolean pairChanged = lastLookupLangPair != null && !lastLookupLangPair.equals(currentPair);
            refreshLanguageAndRecents();
            renderLookupPrompt();
            if (activeLookupQuery != null && (pendingRefreshAfterDetail || pairChanged)) {
                pendingRefreshAfterDetail = false;
                lastLookupLangPair = currentPair;
                viewModel.lookupWord(activeLookupQuery, prefsManager.getSourceLang(), prefsManager.getTargetLang());
            }
        }
        updateBackCallbackState();
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden && isAdded() && getView() != null) {
            String currentPair = LanguageCatalog.formatPair(prefsManager.getSourceLang(), prefsManager.getTargetLang());
            boolean pairChanged = lastLookupLangPair != null && !lastLookupLangPair.equals(currentPair);
            refreshLanguageAndRecents();
            renderLookupPrompt();
            if (activeLookupQuery != null && pairChanged) {
                lastLookupLangPair = currentPair;
                viewModel.lookupWord(activeLookupQuery, prefsManager.getSourceLang(), prefsManager.getTargetLang());
            }
        }
        updateBackCallbackState();
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        if (pendingCaptureTarget != null) {
            outState.putString(KEY_PENDING_CAPTURE_PATH, pendingCaptureTarget.file.getAbsolutePath());
            outState.putString(KEY_PENDING_CAPTURE_URI, pendingCaptureTarget.uri.toString());
        }
    }

    @Override
    public void onStop() {
        viewModel.stopRealtimeSync();
        super.onStop();
    }

    @Override
    public void onDestroyView() {
        audioPlayer.release();
        dismissOcrDialogs();
        if (ocrManager != null) {
            ocrManager.close();
            ocrManager = null;
        }
        if (pendingCaptureTarget != null && (getActivity() == null || getActivity().isFinishing())) {
            OcrCaptureHelper.deleteQuietly(pendingCaptureTarget.file);
            pendingCaptureTarget = null;
        }
        if (quickSaveController != null) {
            quickSaveController.cancelPendingLookup();
        }
        if (definitionDialog != null) {
            definitionDialog.dismiss();
            definitionDialog = null;
        }
        if (wordSheet != null) {
            wordSheet.dismiss();
            wordSheet = null;
        }
        if (textToSpeech != null) {
            textToSpeech.stop();
            textToSpeech.shutdown();
            textToSpeech = null;
            ttsReady = false;
        }
        super.onDestroyView();
    }

    private void refreshLanguageAndRecents() {
        if (!isAdded() || btnLangPair == null) {
            return;
        }
        btnLangPair.setText(LanguageCatalog.formatPair(prefsManager.getSourceLang(), prefsManager.getTargetLang()));
        renderRecentChips();
    }

    private void renderRecentChips() {
        if (!isAdded() || layoutRecentStrip == null || chipGroupRecent == null) {
            return;
        }
        String currentQuery = etSearch.getText() != null ? etSearch.getText().toString().trim() : "";
        if (!currentQuery.isEmpty() || activeLookupQuery != null) {
            layoutRecentStrip.setVisibility(View.GONE);
            return;
        }

        RecentDictionarySearches history = recentHistory();
        List<String> words = history.getWords();
        chipGroupRecent.removeAllViews();
        if (words.isEmpty()) {
            layoutRecentStrip.setVisibility(View.GONE);
            return;
        }

        int count = Math.min(words.size(), MAX_RECENT_CHIPS);
        for (int i = 0; i < count; i++) {
            String word = words.get(i);
            Chip chip = new Chip(requireContext());
            chip.setText(word);
            chip.setCheckable(false);
            chip.setClickable(true);
            chip.setEnsureMinTouchTargetSize(false);
            chip.setOnClickListener(v -> {
                suppressSearchEvents = true;
                etSearch.setText(word);
                etSearch.setSelection(word.length());
                suppressSearchEvents = false;
                viewModel.setSearchQuery(word);
                triggerInlineLookup(word);
            });
            chipGroupRecent.addView(chip);
        }
        layoutRecentStrip.setVisibility(View.VISIBLE);
    }

    private void renderLookupPrompt() {
        if (!isAdded() || cardLookupPrompt == null) {
            return;
        }
        String query = etSearch.getText() != null ? etSearch.getText().toString().trim() : "";
        boolean showPrompt = activeLookupQuery == null
                && !query.isEmpty()
                && WordTokenizer.isValidLookupWord(query);
        if (!showPrompt) {
            cardLookupPrompt.setVisibility(View.GONE);
            return;
        }
        String pair = LanguageCatalog.formatPair(prefsManager.getSourceLang(), prefsManager.getTargetLang());
        tvLookupPromptTitle.setText(getString(R.string.dict_lookup_prompt_fmt, query, pair));
        cardLookupPrompt.setVisibility(View.VISIBLE);
    }

    private void lookupCurrentSearch() {
        String query = etSearch.getText() != null ? etSearch.getText().toString().trim() : "";
        if (query.isEmpty()) {
            focusSearch();
            return;
        }
        if (!WordTokenizer.isValidLookupWord(query)) {
            etSearch.setError(getString(R.string.dict_invalid_lookup_word));
            etSearch.requestFocus();
            return;
        }
        triggerInlineLookup(query);
    }

    private void triggerInlineLookup(@NonNull String rawWord) {
        String cleaned = WordTokenizer.cleanLookupWord(rawWord);
        if (!WordTokenizer.isValidLookupWord(cleaned)) {
            etSearch.setError(getString(R.string.dict_invalid_lookup_word));
            return;
        }
        hideKeyboard();
        etSearch.clearFocus();

        if (!cleaned.equalsIgnoreCase(etSearch.getText() != null ? etSearch.getText().toString().trim() : "")) {
            suppressSearchEvents = true;
            etSearch.setText(cleaned);
            etSearch.setSelection(cleaned.length());
            suppressSearchEvents = false;
            viewModel.setSearchQuery(cleaned);
        }

        String source = prefsManager.getSourceLang();
        String target = prefsManager.getTargetLang();
        recentHistory().record(cleaned);

        activeLookupQuery = cleaned;
        lastLookupLangPair = LanguageCatalog.formatPair(source, target);
        currentLookupResponse = null;
        renderRecentChips();
        renderLookupPrompt();
        updateBackCallbackState();
        viewModel.lookupWord(cleaned, source, target);
    }

    private void closeInlineLookup() {
        if (activeLookupQuery == null && scrollLookupResult.getVisibility() != View.VISIBLE) {
            updateBackCallbackState();
            return;
        }
        activeLookupQuery = null;
        lastLookupLangPair = null;
        currentLookupResponse = null;
        viewModel.clearQuickLookup();
        scrollLookupResult.setVisibility(View.GONE);
        layoutWordbook.setVisibility(View.VISIBLE);
        renderRecentChips();
        renderLookupPrompt();
        updateBackCallbackState();
    }

    private void updateBackCallbackState() {
        inlineLookupBackCallback.setEnabled(isAdded() && !isHidden() && activeLookupQuery != null);
    }

    private void renderQuickLookupState(@Nullable UiState<LookupResponse> state) {
        if (!isAdded() || scrollLookupResult == null) {
            return;
        }
        if (state == null || state.isIdle() || activeLookupQuery == null) {
            scrollLookupResult.setVisibility(View.GONE);
            layoutWordbook.setVisibility(View.VISIBLE);
            renderLookupPrompt();
            return;
        }

        cardLookupPrompt.setVisibility(View.GONE);
        layoutWordbook.setVisibility(View.GONE);
        scrollLookupResult.setVisibility(View.VISIBLE);

        if (state.isLoading()) {
            layoutLookupLoading.setVisibility(View.VISIBLE);
            cardLookupContent.setVisibility(View.GONE);
            return;
        }

        layoutLookupLoading.setVisibility(View.GONE);
        cardLookupContent.setVisibility(View.VISIBLE);

        if (state.isError() || state.getData() == null) {
            currentLookupResponse = null;
            tvLookupWord.setText(activeLookupQuery);
            tvLookupMeta.setVisibility(View.GONE);
            tvLookupSavedBadge.setVisibility(View.GONE);
            tvLookupNotice.setVisibility(View.VISIBLE);
            tvLookupNotice.setText(R.string.dict_lookup_missing);
            tvLookupMeaning.setText(R.string.dict_lookup_missing);
            tvLookupEnglishDef.setVisibility(View.GONE);
            tvLookupExample.setVisibility(View.GONE);
            tvLookupExampleMeaning.setVisibility(View.GONE);
            layoutLookupSenses.setVisibility(View.GONE);
            btnLookupSave.setText(R.string.dict_inline_customize_btn);
            btnLookupSave.setEnabled(true);
            btnLookupCustomize.setVisibility(View.GONE);
            return;
        }

        bindLookupResponse(state.getData());
    }

    private void bindLookupResponse(@NonNull LookupResponse data) {
        currentLookupResponse = data;
        tvLookupWord.setText(data.getMatchedWord());

        String meta = DictionaryWordSheet.formatMeta(data.getPhonetic(), data.getPartOfSpeech());
        tvLookupMeta.setText(meta);
        tvLookupMeta.setVisibility(meta.isEmpty() ? View.GONE : View.VISIBLE);

        boolean saved = data.isAlreadySaved() && data.getExistingNoteId() != null;
        tvLookupSavedBadge.setVisibility(saved ? View.VISIBLE : View.GONE);

        String displayMeaning = data.getBestDisplayMeaning();
        if (displayMeaning == null || displayMeaning.trim().isEmpty()) {
            tvLookupNotice.setVisibility(View.VISIBLE);
            tvLookupNotice.setText(R.string.dict_lookup_missing);
            tvLookupMeaning.setText(R.string.dict_lookup_missing);
        } else {
            tvLookupNotice.setVisibility(View.GONE);
            tvLookupMeaning.setText(displayMeaning);
        }

        String englishDef = data.getEnglishDefinition();
        boolean showEnglishDef = englishDef != null
                && !englishDef.trim().isEmpty()
                && !englishDef.trim().equalsIgnoreCase(displayMeaning != null ? displayMeaning.trim() : "");
        tvLookupEnglishDef.setVisibility(showEnglishDef ? View.VISIBLE : View.GONE);
        if (showEnglishDef) {
            tvLookupEnglishDef.setText(englishDef);
        }

        String example = data.getExampleSentence();
        tvLookupExample.setVisibility(example != null && !example.trim().isEmpty() ? View.VISIBLE : View.GONE);
        if (example != null) {
            tvLookupExample.setText(getString(R.string.dict_definition_example, example));
        }
        String exampleMeaning = data.getExampleMeaning();
        tvLookupExampleMeaning.setVisibility(
                exampleMeaning != null && !exampleMeaning.trim().isEmpty() ? View.VISIBLE : View.GONE);
        if (exampleMeaning != null) {
            tvLookupExampleMeaning.setText(exampleMeaning);
        }

        btnLookupSave.setEnabled(true);
        btnLookupCustomize.setVisibility(View.VISIBLE);
        if (saved) {
            btnLookupSave.setText(R.string.dict_inline_open_detail_btn);
        } else if (displayMeaning != null && !displayMeaning.trim().isEmpty()) {
            btnLookupSave.setText(R.string.dict_inline_save_btn);
        } else {
            btnLookupSave.setText(R.string.dict_inline_customize_btn);
        }

        renderInlineSenses(data);
        scrollLookupResult.scrollTo(0, 0);
    }

    private void renderInlineSenses(@NonNull LookupResponse data) {
        List<DictionaryEntryDto.MeaningDto> meanings = data.getMeanings();
        containerSenses.removeAllViews();
        if (meanings.isEmpty()) {
            layoutLookupSenses.setVisibility(View.GONE);
            return;
        }

        layoutLookupSenses.setVisibility(View.VISIBLE);
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        int limit = Math.min(meanings.size(), MAX_INLINE_SENSES);
        for (int i = 0; i < limit; i++) {
            DictionaryEntryDto.MeaningDto sense = meanings.get(i);
            View row = inflater.inflate(R.layout.dict_item_inline_sense, containerSenses, false);
            TextView tvPos = row.findViewById(R.id.tvInlineSensePos);
            TextView tvDef = row.findViewById(R.id.tvInlineSenseDef);
            TextView tvEx = row.findViewById(R.id.tvInlineSenseExample);
            View synLayout = row.findViewById(R.id.layoutInlineSenseSynonyms);
            View antLayout = row.findViewById(R.id.layoutInlineSenseAntonyms);
            ChipGroup synGroup = row.findViewById(R.id.groupInlineSenseSynonyms);
            ChipGroup antGroup = row.findViewById(R.id.groupInlineSenseAntonyms);
            View btnUse = row.findViewById(R.id.btnInlineSenseUse);

            String pos = sense.getPartOfSpeech();
            tvPos.setText(pos == null || pos.trim().isEmpty()
                    ? getString(R.string.dict_definition_number, i + 1)
                    : getString(R.string.dict_definition_pos, i + 1, pos));
            tvDef.setText(sense.getDefinition());
            if (sense.getExample() != null && !sense.getExample().trim().isEmpty()) {
                tvEx.setVisibility(View.VISIBLE);
                tvEx.setText(getString(R.string.dict_definition_example, sense.getExample()));
            } else {
                tvEx.setVisibility(View.GONE);
            }

            bindRelatedWordChips(data.getMatchedWord(), synLayout, synGroup, sense.getSynonyms());
            bindRelatedWordChips(data.getMatchedWord(), antLayout, antGroup, sense.getAntonyms());

            btnUse.setOnClickListener(v -> viewModel.translateLookupMeaning(data, sense));
            containerSenses.addView(row);
        }

        if (meanings.size() > MAX_INLINE_SENSES) {
            btnLookupAllSenses.setVisibility(View.VISIBLE);
            btnLookupAllSenses.setText(getString(R.string.dict_inline_all_senses_fmt, meanings.size()));
        } else {
            btnLookupAllSenses.setVisibility(View.GONE);
        }
    }

    private void bindRelatedWordChips(@NonNull String currentWord,
                                      @NonNull View container,
                                      @NonNull ChipGroup group,
                                      @NonNull List<String> rawWords) {
        group.removeAllViews();
        Set<String> unique = new LinkedHashSet<>();
        String currentClean = WordTokenizer.cleanLookupWord(currentWord);
        for (String raw : rawWords) {
            String cleaned = WordTokenizer.cleanLookupWord(raw);
            if (WordTokenizer.isValidLookupWord(cleaned) && !cleaned.equals(currentClean)) {
                unique.add(cleaned);
            }
            if (unique.size() >= 8) {
                break;
            }
        }
        for (String related : unique) {
            Chip chip = new Chip(requireContext());
            chip.setText(related);
            chip.setCheckable(false);
            chip.setClickable(true);
            chip.setEnsureMinTouchTargetSize(false);
            chip.setContentDescription(getString(R.string.dict_lookup_related, related));
            chip.setOnClickListener(v -> triggerInlineLookup(related));
            group.addView(chip);
        }
        container.setVisibility(unique.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void handleInlineSaveOrOpen() {
        if (currentLookupResponse == null) {
            openCustomizeSheetForCurrentLookup();
            return;
        }
        LookupResponse data = currentLookupResponse;
        if (data.isAlreadySaved() && data.getExistingNoteId() != null) {
            pendingRefreshAfterDetail = true;
            openDetail(data.getExistingNoteId());
            return;
        }
        String meaning = data.getBestDisplayMeaning();
        if (meaning == null || meaning.trim().isEmpty()) {
            openCustomizeSheetForCurrentLookup();
            return;
        }

        btnLookupSave.setEnabled(false);
        VocabSaveContract.QuickSaveRequest request = new VocabSaveContract.QuickSaveRequest.Builder(
                data.getMatchedWord(), meaning)
                .deckId(filter().getDeckId())
                .phonetic(data.getPhonetic())
                .partOfSpeech(data.getPartOfSpeech())
                .exampleSentence(data.getExampleSentence())
                .exampleMeaning(data.getExampleMeaning())
                .audioUrl(data.getAudioUrl())
                .duplicatePolicy(VocabSaveContract.DuplicatePolicy.REJECT_WITH_EXISTING)
                .build();

        quickSaveController.save(request, new VocabSaveContract.SaveCallback() {
            @Override
            public void onSuccess(@NonNull VocabSaveContract.SaveResult result) {
                if (!isAdded()) {
                    return;
                }
                btnLookupSave.setEnabled(true);
                int reward = 0;
                if (result.getStatus() == VocabSaveContract.SaveResult.Status.SAVED) {
                    reward = StudyGardenManager.getInstance(requireContext()).recordVocabSaved().getDropsAdded();
                }
                if (currentLookupResponse != null && result.getNoteId() != null) {
                    currentLookupResponse = currentLookupResponse.toBuilder()
                            .alreadySaved(true)
                            .existingNoteId(result.getNoteId())
                            .existingDeckId(result.getDeckId())
                            .build();
                    bindLookupResponse(currentLookupResponse);
                }
                if (getView() != null) {
                    String msg = reward > 0
                            ? getString(R.string.dict_saved_reward, data.getMatchedWord(), reward)
                            : getString(R.string.dict_saved_feedback, data.getMatchedWord());
                    Snackbar.make(requireView(), msg, Snackbar.LENGTH_LONG)
                            .setAction(R.string.dict_view_word, v -> {
                                if (result.getNoteId() != null) {
                                    openDetail(result.getNoteId());
                                }
                            })
                            .show();
                }
            }

            @Override
            public void onError(@NonNull Exception e) {
                if (!isAdded()) {
                    return;
                }
                btnLookupSave.setEnabled(true);
                showMessage(getString(R.string.dict_save_error));
            }
        });
    }

    private void openCustomizeSheetForCurrentLookup() {
        if (wordSheet != null) {
            return;
        }
        String initial = currentLookupResponse != null
                ? currentLookupResponse.getMatchedWord()
                : (activeLookupQuery != null ? activeLookupQuery : "");
        wordSheet = new DictionaryWordSheet(requireContext(), new ArrayList<>(currentDecks),
                filter().getDeckId(), initial,
                this::speakWord, (result, message) -> {
                    if (getView() == null) {
                        return;
                    }
                    if (currentLookupResponse != null && result.getNoteId() != null) {
                        currentLookupResponse = currentLookupResponse.toBuilder()
                                .alreadySaved(true)
                                .existingNoteId(result.getNoteId())
                                .existingDeckId(result.getDeckId())
                                .build();
                        bindLookupResponse(currentLookupResponse);
                    }
                    Snackbar.make(requireView(), message, Snackbar.LENGTH_LONG)
                            .setAction(R.string.dict_view_word, v -> openDetail(result.getNoteId()))
                            .show();
                }, this::openDetail);
        wordSheet.setOnDismissListener(dialog -> wordSheet = null);
        if (currentLookupResponse != null) {
            wordSheet.showWithLookup(currentLookupResponse);
        } else {
            wordSheet.show(false);
        }
    }

    private void openManualWordSheet() {
        if (wordSheet != null) {
            return;
        }
        hideKeyboard();
        etSearch.clearFocus();
        wordSheet = new DictionaryWordSheet(requireContext(), new ArrayList<>(currentDecks),
                filter().getDeckId(), etSearch.getText().toString().trim(),
                this::speakWord, (result, message) -> {
                    if (getView() == null) {
                        return;
                    }
                    etSearch.setText("");
                    if (filter().getDeckId() != null) {
                        viewModel.setDeckFilter(result.getDeckId());
                    }
                    Snackbar.make(requireView(), message, Snackbar.LENGTH_LONG)
                            .setAction(R.string.dict_view_word, v -> openDetail(result.getNoteId()))
                            .show();
                }, this::openDetail);
        wordSheet.setOnDismissListener(dialog -> wordSheet = null);
        wordSheet.show(false);
    }

    private void showAllDefinitionsDialog() {
        if (currentLookupResponse == null || definitionDialog != null) {
            return;
        }
        definitionDialog = DictionaryDefinitionDialog.show(
                requireContext(),
                currentLookupResponse,
                selected -> viewModel.translateLookupMeaning(currentLookupResponse, selected),
                this::triggerInlineLookup
        );
        definitionDialog.setOnDismissListener(d -> definitionDialog = null);
    }

    private void showLanguagePairDialog() {
        boolean isPro = subscriptionManager.isPro();
        List<String> labels = new ArrayList<>();
        for (int i = 0; i < LanguageCatalog.CODES.length; i++) {
            boolean allowed = SubscriptionManager.isLanguageAllowedForTier(isPro, LanguageCatalog.CODES[i]);
            labels.add(allowed ? LanguageCatalog.LABELS[i] : LanguageCatalog.LABELS[i] + " · PRO");
        }

        float density = getResources().getDisplayMetrics().density;
        int padH = Math.round(20f * density);
        int padV = Math.round(12f * density);

        LinearLayout root = new LinearLayout(requireContext());
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(padH, padV, padH, padV);

        TextView tvSrc = new TextView(requireContext());
        tvSrc.setText(R.string.dict_lang_source_label);
        tvSrc.setTextColor(requireContext().getColor(R.color.text_secondary));
        tvSrc.setTextSize(12.5f);
        root.addView(tvSrc);

        Spinner spSource = new Spinner(requireContext());
        ArrayAdapter<String> srcAdapter = new ArrayAdapter<>(
                requireContext(), R.layout.common_item_spinner_selected, labels);
        srcAdapter.setDropDownViewResource(R.layout.common_item_spinner_dropdown);
        spSource.setAdapter(srcAdapter);
        spSource.setSelection(LanguageCatalog.indexOf(prefsManager.getSourceLang()));
        spSource.setBackgroundResource(R.drawable.bg_lang_pill_selector);
        LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.round(44f * density));
        spLp.topMargin = Math.round(6f * density);
        root.addView(spSource, spLp);

        TextView tvDst = new TextView(requireContext());
        tvDst.setText(R.string.dict_lang_target_label);
        tvDst.setTextColor(requireContext().getColor(R.color.text_secondary));
        tvDst.setTextSize(12.5f);
        LinearLayout.LayoutParams dstLabelLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dstLabelLp.topMargin = Math.round(12f * density);
        root.addView(tvDst, dstLabelLp);

        Spinner spTarget = new Spinner(requireContext());
        ArrayAdapter<String> dstAdapter = new ArrayAdapter<>(
                requireContext(), R.layout.common_item_spinner_selected, labels);
        dstAdapter.setDropDownViewResource(R.layout.common_item_spinner_dropdown);
        spTarget.setAdapter(dstAdapter);
        spTarget.setSelection(LanguageCatalog.indexOf(prefsManager.getTargetLang()));
        spTarget.setBackgroundResource(R.drawable.bg_lang_pill_selector);
        root.addView(spTarget, spLp);

        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.dict_lang_dialog_title)
                .setView(root)
                .setNeutralButton(R.string.dict_lang_swap_btn, (d, w) -> {
                    String nextSrc = prefsManager.getTargetLang();
                    String nextDst = prefsManager.getSourceLang();
                    applyDictionaryLanguages(nextSrc, nextDst);
                })
                .setNegativeButton(R.string.common_cancel, null)
                .setPositiveButton(R.string.common_ok, (d, w) -> {
                    String chosenSrc = LanguageCatalog.CODES[spSource.getSelectedItemPosition()];
                    String chosenDst = LanguageCatalog.CODES[spTarget.getSelectedItemPosition()];
                    if (!subscriptionManager.isLanguageAllowed(chosenSrc)) {
                        promptProLanguage(LanguageCatalog.labelOf(chosenSrc));
                        return;
                    }
                    if (!subscriptionManager.isLanguageAllowed(chosenDst)) {
                        promptProLanguage(LanguageCatalog.labelOf(chosenDst));
                        return;
                    }
                    if (chosenSrc.equalsIgnoreCase(chosenDst)) {
                        chosenDst = "en".equalsIgnoreCase(chosenSrc) ? "vi" : "en";
                    }
                    applyDictionaryLanguages(chosenSrc, chosenDst);
                })
                .show();
    }

    private void applyDictionaryLanguages(@NonNull String sourceLang, @NonNull String targetLang) {
        prefsManager.setSourceLang(sourceLang);
        prefsManager.setTargetLang(targetLang);
        refreshLanguageAndRecents();
        renderLookupPrompt();
        if (activeLookupQuery != null) {
            triggerInlineLookup(activeLookupQuery);
        }
    }

    private void promptProLanguage(@NonNull String label) {
        Toast.makeText(requireContext(), label + " thuộc gói PRO.", Toast.LENGTH_SHORT).show();
        startActivity(new Intent(requireContext(), ProUpgradeActivity.class));
    }

    private void confirmClearRecentSearches() {
        RecentDictionarySearches history = recentHistory();
        if (history.getWords().isEmpty()) {
            return;
        }
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.dict_recent_clear_confirm)
                .setMessage(R.string.dict_recent_clear_message)
                .setNegativeButton(R.string.common_cancel, null)
                .setPositiveButton(R.string.dict_recent_clear, (d, w) -> {
                    history.clear();
                    renderRecentChips();
                    showMessage(getString(R.string.dict_recent_cleared));
                })
                .show();
    }

    @NonNull
    private RecentDictionarySearches recentHistory() {
        return new RecentDictionarySearches(
                requireContext(),
                DictionaryModule.getInstance(requireContext()).getUserSessionProvider().getCurrentUserId(),
                prefsManager.getSourceLang(),
                prefsManager.getTargetLang()
        );
    }

    @NonNull
    private DictionaryFilter filter() {
        DictionaryFilter current = viewModel.getFilter().getValue();
        return current != null ? current : DictionaryFilter.empty();
    }

    private void renderFilter() {
        String selectedId = filter().getDeckId();
        String label = getString(R.string.dict_all_decks);
        for (DeckWithNoteCount item : currentDecks) {
            if (item.getDeck() != null && item.getDeck().getId().equals(selectedId)) {
                label = item.getDeck().getName();
                break;
            }
        }
        btnDeckFilter.setText(label);
        btnDeckFilter.setContentDescription(getString(R.string.dict_filter_description, label));
        btnSort.setText(SORT_LABELS[selectedSort()]);

        suppressStatusChipEvents = true;
        CardStatus status = filter().getCardStatus();
        if (status == CardStatus.NEW) {
            chipStatusNew.setChecked(true);
        } else if (status == CardStatus.RELEARNING) {
            chipStatusRelearning.setChecked(true);
        } else if (status == CardStatus.REVIEW) {
            chipStatusReview.setChecked(true);
        } else {
            chipStatusAll.setChecked(true);
        }
        suppressStatusChipEvents = false;
    }

    private int selectedSort() {
        for (int i = 0; i < SORT_MODES.length; i++) {
            if (SORT_MODES[i] == filter().getSortMode()) {
                return i;
            }
        }
        return 0;
    }

    private void renderEmpty() {
        if (layoutEmpty.getVisibility() != View.VISIBLE) {
            return;
        }
        if (filter().getQuery() != null) {
            tvEmptyTitle.setText(R.string.dict_no_results);
            tvEmpty.setText(R.string.dict_no_results_hint);
            btnEmptyAction.setVisibility(View.GONE);
        } else if (filter().getDeckId() != null || filter().getCardStatus() != null) {
            tvEmptyTitle.setText(R.string.dict_empty_deck);
            tvEmpty.setText(R.string.dict_empty_deck_hint);
            btnEmptyAction.setText(R.string.dict_show_all);
            btnEmptyAction.setVisibility(View.VISIBLE);
        } else {
            tvEmptyTitle.setText(R.string.dict_empty_title);
            tvEmpty.setText(R.string.dict_empty_hint);
            btnEmptyAction.setText(R.string.dict_first_word);
            btnEmptyAction.setVisibility(View.VISIBLE);
        }
    }

    private void showDeckFilter() {
        List<String> names = new ArrayList<>();
        List<String> ids = new ArrayList<>();
        names.add(getString(R.string.dict_all_decks));
        ids.add(null);
        for (DeckWithNoteCount item : currentDecks) {
            if (item.getDeck() != null) {
                names.add(item.getDeck().getName());
                ids.add(item.getDeck().getId());
            }
        }
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.dict_filter_title)
                .setSingleChoiceItems(names.toArray(new String[0]),
                        ids.indexOf(filter().getDeckId()), (dialog, which) -> {
                            viewModel.setDeckFilter(ids.get(which));
                            dialog.dismiss();
                        })
                .setNegativeButton(R.string.common_cancel, null)
                .show();
    }

    private void showSortMenu() {
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.dict_sort_title)
                .setSingleChoiceItems(SORT_LABELS, selectedSort(), (dialog, which) -> {
                    viewModel.setSortMode(SORT_MODES[which]);
                    dialog.dismiss();
                })
                .setNegativeButton(R.string.common_cancel, null)
                .show();
    }

    private void showMenu(View anchor) {
        PopupMenu menu = new PopupMenu(requireContext(), anchor);
        menu.getMenu().add(0, 1, 0, R.string.dict_manage_decks);
        menu.getMenu().add(0, 2, 1, R.string.dict_btn_sync);
        menu.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == 1) {
                startActivity(new Intent(requireContext(), AnkiDecksActivity.class));
                return true;
            }
            if (item.getItemId() == 2) {
                viewModel.refreshSync();
                return true;
            }
            return false;
        });
        menu.show();
    }

    private void focusSearch() {
        etSearch.requestFocus();
        WindowInsetsControllerCompat controller = ViewCompat.getWindowInsetsController(etSearch);
        if (controller != null) {
            controller.show(WindowInsetsCompat.Type.ime());
        }
    }

    private void hideKeyboard() {
        WindowInsetsControllerCompat controller = ViewCompat.getWindowInsetsController(etSearch);
        if (controller != null) {
            controller.hide(WindowInsetsCompat.Type.ime());
        }
    }

    private void startVoiceSearch() {
        if (!isAdded()) {
            return;
        }
        String srcCode = prefsManager.getSourceLang();
        String prompt = getString(R.string.dict_voice_prompt, LanguageCatalog.labelOf(srcCode));
        Intent intent = OcrCaptureHelper.createSpeechIntent(requireContext(), srcCode, prompt);
        if (intent == null) {
            Toast.makeText(requireContext(), R.string.dict_voice_unavailable, Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            voiceInputLauncher.launch(intent);
        } catch (RuntimeException e) {
            Toast.makeText(requireContext(), R.string.dict_voice_unavailable, Toast.LENGTH_SHORT).show();
        }
    }

    private void startCameraScan() {
        if (!isAdded()) {
            return;
        }
        if (!PermissionHelper.hasCameraPermission(requireContext())) {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA);
            return;
        }
        launchCameraCapture();
    }

    private void launchCameraCapture() {
        if (!isAdded()) {
            return;
        }
        try {
            if (pendingCaptureTarget != null) {
                OcrCaptureHelper.deleteQuietly(pendingCaptureTarget.file);
            }
            pendingCaptureTarget = OcrCaptureHelper.createTempCaptureTarget(requireContext());
            takePictureLauncher.launch(pendingCaptureTarget.uri);
        } catch (Exception e) {
            if (pendingCaptureTarget != null) {
                OcrCaptureHelper.deleteQuietly(pendingCaptureTarget.file);
                pendingCaptureTarget = null;
            }
            Toast.makeText(requireContext(), R.string.dict_camera_unavailable, Toast.LENGTH_SHORT).show();
        }
    }

    private void startGalleryScan() {
        if (!isAdded()) {
            return;
        }
        try {
            pickImageLauncher.launch(new PickVisualMediaRequest.Builder()
                    .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE)
                    .build());
        } catch (RuntimeException e) {
            Toast.makeText(requireContext(), R.string.dict_camera_unavailable, Toast.LENGTH_SHORT).show();
        }
    }

    private void scanImageUri(@NonNull Uri uri, @Nullable java.io.File tempFileToDelete) {
        if (!isAdded()) {
            OcrCaptureHelper.deleteQuietly(tempFileToDelete);
            return;
        }
        if (ocrManager == null) {
            ocrManager = new MlKitOcrManager();
        }
        showOcrProgressDialog();
        ocrManager.recognizeFromUri(requireContext(), uri, prefsManager.getSourceLang(),
                new MlKitOcrManager.OcrCallback() {
                    @Override
                    public void onSuccess(@NonNull List<MlKitOcrManager.OcrBlock> blocks,
                                          @NonNull String fullText) {
                        OcrCaptureHelper.deleteQuietly(tempFileToDelete);
                        if (!isAdded()) {
                            return;
                        }
                        dismissOcrProgressDialog();
                        String cleanedText = fullText.trim();
                        if (cleanedText.isEmpty()) {
                            Toast.makeText(requireContext(), R.string.dict_ocr_empty, Toast.LENGTH_SHORT).show();
                            return;
                        }
                        List<WordToken> tokens = WordTokenizer.tokenize(cleanedText);
                        if (tokens.size() == 1 && !cleanedText.contains("\n")) {
                            triggerInlineLookup(tokens.get(0).getDisplayText());
                            return;
                        }
                        if (ocrPickerDialog != null) {
                            ocrPickerDialog.dismiss();
                        }
                        ocrPickerDialog = OcrTextPickerDialog.show(
                                requireContext(),
                                cleanedText,
                                getString(R.string.dict_ocr_use_full_text),
                                word -> triggerInlineLookup(word),
                                text -> {
                                    etSearch.setText(text);
                                    etSearch.setSelection(text.length());
                                    if (WordTokenizer.isValidLookupWord(text)) {
                                        triggerInlineLookup(text);
                                    }
                                }
                        );
                        ocrPickerDialog.setOnDismissListener(d -> ocrPickerDialog = null);
                    }

                    @Override
                    public void onError(@NonNull Exception e) {
                        OcrCaptureHelper.deleteQuietly(tempFileToDelete);
                        if (!isAdded()) {
                            return;
                        }
                        dismissOcrProgressDialog();
                        Toast.makeText(requireContext(),
                                getString(R.string.dict_ocr_error, e.getMessage() != null ? e.getMessage() : "OCR"),
                                Toast.LENGTH_SHORT).show();
                    }
                });
    }

    private void showOcrProgressDialog() {
        dismissOcrProgressDialog();
        float density = getResources().getDisplayMetrics().density;
        int pad = Math.round(20f * density);
        LinearLayout row = new LinearLayout(requireContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setPadding(pad, pad, pad, pad);

        ProgressBar pb = new ProgressBar(requireContext());
        int size = Math.round(26f * density);
        row.addView(pb, new LinearLayout.LayoutParams(size, size));

        TextView tv = new TextView(requireContext());
        tv.setText(R.string.dict_ocr_scanning);
        tv.setTextColor(requireContext().getColor(R.color.text_primary));
        tv.setTextSize(14f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMarginStart(Math.round(14f * density));
        row.addView(tv, lp);

        ocrProgressDialog = new MaterialAlertDialogBuilder(requireContext())
                .setView(row)
                .setCancelable(false)
                .create();
        ocrProgressDialog.show();
    }

    private void dismissOcrProgressDialog() {
        if (ocrProgressDialog != null) {
            ocrProgressDialog.dismiss();
            ocrProgressDialog = null;
        }
    }

    private void dismissOcrDialogs() {
        dismissOcrProgressDialog();
        if (ocrPickerDialog != null) {
            ocrPickerDialog.dismiss();
            ocrPickerDialog = null;
        }
    }

    private void showMessage(String message) {
        if (getView() != null && message != null) {
            Snackbar.make(requireView(), message, Snackbar.LENGTH_SHORT).show();
        }
    }

    private void openDetail(@NonNull String noteId) {
        if (!isAdded()) {
            return;
        }
        Intent intent = new Intent(requireContext(), VocabDetailActivity.class);
        intent.putExtra(VocabDetailActivity.EXTRA_NOTE_ID, noteId);
        startActivity(intent);
    }

    private void speakWithAudioFallback(@NonNull String word, @Nullable String audioUrl) {
        audioPlayer.playWord(
                audioUrl,
                textToSpeech,
                ttsReady,
                word,
                prefsManager.getSourceLang(),
                "dict_audio",
                () -> {
                    if (isAdded()) {
                        Toast.makeText(requireContext(), R.string.dict_tts_wait, Toast.LENGTH_SHORT).show();
                    }
                }
        );
    }

    private void speakWord(@NonNull String word) {
        if (!TtsLocaleHelper.speak(textToSpeech, ttsReady, word, prefsManager.getSourceLang(), "dict_tts")) {
            if (isAdded()) {
                Toast.makeText(requireContext(), R.string.dict_tts_wait, Toast.LENGTH_SHORT).show();
            }
        }
    }

    private final class VocabAdapter extends ListAdapter<DictionaryItemSummary, VocabViewHolder> {
        VocabAdapter() {
            super(new DiffUtil.ItemCallback<DictionaryItemSummary>() {
                @Override
                public boolean areItemsTheSame(@NonNull DictionaryItemSummary oldItem,
                                               @NonNull DictionaryItemSummary newItem) {
                    return oldItem.getId().equals(newItem.getId());
                }

                @Override
                public boolean areContentsTheSame(@NonNull DictionaryItemSummary oldItem,
                                                  @NonNull DictionaryItemSummary newItem) {
                    return oldItem.getWord().equals(newItem.getWord())
                            && oldItem.getMeaning().equals(newItem.getMeaning())
                            && Objects.equals(oldItem.getPhonetic(), newItem.getPhonetic())
                            && Objects.equals(oldItem.getPartOfSpeech(), newItem.getPartOfSpeech())
                            && oldItem.getDeckName().equals(newItem.getDeckName())
                            && Objects.equals(oldItem.getPrimaryStatus(), newItem.getPrimaryStatus())
                            && oldItem.isAllSuspended() == newItem.isAllSuspended();
                }
            });
        }

        @NonNull
        @Override
        public VocabViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new VocabViewHolder(LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.dict_item_vocab, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull VocabViewHolder holder, int position) {
            DictionaryItemSummary item = getItem(position);
            holder.word.setText(item.getWord());
            holder.meaning.setText(item.getMeaning());
            String meta = DictionaryWordSheet.formatMeta(item.getPhonetic(), item.getPartOfSpeech());
            holder.meta.setText(meta);
            holder.meta.setVisibility(meta.isEmpty() ? View.GONE : View.VISIBLE);
            holder.deck.setText(item.getDeckName());
            holder.deck.setVisibility(filter().getDeckId() == null ? View.VISIBLE : View.GONE);
            SrsUiFormatter.bindStatusBadge(holder.status, item.resolvePrimaryStatus(), item.isAllSuspended());
            holder.speak.setContentDescription(getString(R.string.dict_speak_word, item.getWord()));
            holder.speak.setOnClickListener(v -> speakWithAudioFallback(item.getWord(), item.getAudioUrl()));
            holder.itemView.setOnClickListener(v -> openDetail(item.getId()));
            holder.itemView.setOnLongClickListener(v -> {
                new MaterialAlertDialogBuilder(requireContext())
                        .setTitle(getString(R.string.dict_delete_word, item.getWord()))
                        .setMessage(R.string.dict_delete_cards_warning)
                        .setPositiveButton(R.string.common_delete, (d, w) -> viewModel.deleteNote(item.getId()))
                        .setNegativeButton(R.string.common_cancel, null)
                        .show();
                return true;
            });
        }
    }

    private static final class VocabViewHolder extends RecyclerView.ViewHolder {
        final TextView word, meaning, meta, deck, status;
        final View speak;

        VocabViewHolder(@NonNull View itemView) {
            super(itemView);
            word = itemView.findViewById(R.id.tvItemWord);
            meaning = itemView.findViewById(R.id.tvItemMeaning);
            meta = itemView.findViewById(R.id.tvItemPhoneticPos);
            deck = itemView.findViewById(R.id.tvItemDeckName);
            status = itemView.findViewById(R.id.tvItemStatusBadge);
            speak = itemView.findViewById(R.id.btnItemSpeak);
        }
    }
}
