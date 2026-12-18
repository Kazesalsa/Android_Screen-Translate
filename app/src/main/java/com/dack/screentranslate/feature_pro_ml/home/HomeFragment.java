package com.dack.screentranslate.feature_pro_ml.home;

import android.Manifest;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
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
import android.widget.ProgressBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.dack.screentranslate.R;
import com.dack.screentranslate.common.contract.VocabSaveContract;
import com.dack.screentranslate.common.contract.WordTranslateContract;
import com.dack.screentranslate.common.utils.PermissionHelper;
import com.dack.screentranslate.common.utils.PrefsManager;
import com.dack.screentranslate.common.utils.TtsLocaleHelper;
import com.dack.screentranslate.common.utils.WindowInsetsHelper;
import com.dack.screentranslate.feature_anki.garden.StudyGardenActivity;
import com.dack.screentranslate.feature_anki.garden.StudyGardenManager;
import com.dack.screentranslate.feature_anki.garden.TreeSpecies;
import com.dack.screentranslate.feature_dictionary.DictionaryModule;
import com.dack.screentranslate.feature_dictionary.domain.lookup.LookupResponse;
import com.dack.screentranslate.feature_dictionary.domain.tokenizer.WordToken;
import com.dack.screentranslate.feature_dictionary.quicksave.QuickSaveController;
import com.dack.screentranslate.feature_dictionary.ui.HistoryActivity;
import com.dack.screentranslate.feature_dictionary.viewmodel.ResultCallback;
import com.dack.screentranslate.feature_overlay.service.ScreenTranslateService;
import com.dack.screentranslate.feature_overlay.subtitle.SubtitleSessionManager;
import com.dack.screentranslate.feature_overlay.subtitle.SubtitleTranscriptActivity;
import com.dack.screentranslate.feature_pro_ml.ml.MlKitTranslateManager;
import com.dack.screentranslate.feature_pro_ml.pro.ProUpgradeActivity;
import com.dack.screentranslate.feature_pro_ml.pro.SubscriptionManager;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.materialswitch.MaterialSwitch;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Tab Dịch chính (TV2 + điều khiển Overlay TV1):
 * - Khung dịch văn bản trực tiếp ngay trên trang (Inline Translator) không dùng pop-up,
 *   tự động tách từ để tra nghĩa và lưu vào Anki ngay trong cùng một thẻ.
 * - Cụm điều khiển Nút nổi màn hình & Phụ đề trực tiếp gọn nhẹ, ẩn hoàn toàn các cảnh báo quyền khi đã cấp đủ.
 */
public class HomeFragment extends Fragment {

    private static final String[] LANG_CODES = {"en", "vi", "ja", "ko", "zh", "fr", "de", "es"};
    private static final String[] LANG_LABELS = {
            "Tiếng Anh", "Tiếng Việt", "Tiếng Nhật", "Tiếng Hàn",
            "Tiếng Trung", "Tiếng Pháp", "Tiếng Đức", "Tây Ban Nha"
    };
    private static final long INLINE_TRANSLATE_DEBOUNCE_MS = 420L;
    private static final long HISTORY_LOG_DEBOUNCE_MS = 1_800L;

    private PrefsManager prefsManager;
    private SubscriptionManager subscriptionManager;
    private MlKitTranslateManager translateManager;
    private QuickSaveController quickSaveController;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    @Nullable
    private Runnable pendingTranslateRunnable;
    @Nullable
    private Runnable pendingHistoryRunnable;

    private View layoutGardenPill;
    private TextView tvHomeStreakCount;
    private TextView tvHomeGardenPercent;
    private TextView tvTierBadge;
    private Spinner spinnerSourceLang;
    private Spinner spinnerTargetLang;
    private ImageButton btnSwapLang;

    private View layoutOfflineModelBanner;
    private TextView tvModelStatus;
    private Button btnPrepareModel;
    private ProgressBar progressModelDownload;

    // Inline Translator views
    private EditText etInlineInput;
    private Button btnInlinePaste;
    private View btnInlineSpeakSource;
    private View btnInlineClear;
    private ProgressBar progressInlineTranslate;
    private Button btnInlineTranslate;
    private View layoutInlineResult;
    private TextView tvInlineOutput;
    private View btnInlineSpeakTarget;
    private View btnInlineCopy;
    private View scrollInlineWords;
    private ChipGroup chipGroupInlineWords;
    private View layoutInlineWordCard;
    private TextView tvInlineWordTitle;
    private TextView tvInlineWordMeaning;
    private ProgressBar progressInlineWordLookup;
    private Button btnInlineSaveWord;

    // Overlay & Subtitle views
    private View cardMissingPermissions;
    private View rowPermOverlay;
    private View rowPermNotif;
    private View viewStatusDot;
    private TextView tvOverlayStatus;
    private Button btnToggleOverlay;
    private Button btnCaptureNow;
    private MaterialSwitch switchAutoTranslate;
    private View chipGroupAutoSpeed;
    private Chip chipSpeedFast;
    private Chip chipSpeedBalanced;
    private Chip chipSpeedEco;
    private Button btnStartSubtitle;
    private Button btnOpenTranscript;

    private boolean suppressSpinnerEvents = false;
    private boolean suppressSwitchEvents = false;
    private int inlineTranslationSeq = 0;
    private int modelCheckSeq = 0;

    private String lastSourceText = "";
    private String lastTranslatedText = "";
    private String lastLoggedHistoryKey = "";
    @Nullable
    private LookupResponse currentInlineLookup;
    @Nullable
    private String currentInlineWord;

    @Nullable
    private TextToSpeech textToSpeech;
    private boolean ttsReady = false;

    @Nullable
    private ScreenTranslateService boundService;
    private boolean isServiceBoundRegistered = false;
    private boolean isProjectionActive = false;
    private boolean isAutoTranslating = false;
    private boolean isSubtitleModeActive = false;
    private boolean pendingOpenSubtitleOnStart = false;
    private boolean pendingStartOverlayAfterNotif = false;

    private final SubtitleSessionManager.SessionListener subtitleSessionListener = entries -> {
        if (isAdded() && getActivity() != null) {
            getActivity().runOnUiThread(this::refreshSubtitleCountBadge);
        }
    };

    private final ScreenTranslateService.ServiceListener serviceListener =
            new ScreenTranslateService.ServiceListener() {
                @Override
                public void onServiceStateChanged(boolean projectionActive, boolean autoTranslating) {
                    isProjectionActive = projectionActive;
                    isAutoTranslating = autoTranslating;
                    if (isAdded()) {
                        updateOverlayStatusUi();
                    }
                }

                @Override
                public void onSubtitleModeStateChanged(boolean subtitleActive, boolean subtitlePaused) {
                    isSubtitleModeActive = subtitleActive;
                    if (isAdded()) {
                        updateOverlayStatusUi();
                    }
                }

                @Override
                public void onTranslationResult(@NonNull ScreenTranslateService.TranslationResult result) {
                }

                @Override
                public void onFrameSkippedUnchanged(float diffRatio) {
                }

                @Override
                public void onError(@NonNull Exception e) {
                    if (isAdded()) {
                        Toast.makeText(requireContext(),
                                "Lỗi dịch màn hình: " + e.getMessage(),
                                Toast.LENGTH_SHORT).show();
                    }
                }
            };

    private final ServiceConnection serviceConnection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            if (service instanceof ScreenTranslateService.LocalBinder) {
                boundService = ((ScreenTranslateService.LocalBinder) service).getService();
                boundService.addListener(serviceListener);
                isProjectionActive = boundService.isProjectionActive();
                isAutoTranslating = boundService.isAutoTranslating();
                isSubtitleModeActive = boundService.isSubtitleModeActive();
                if (isAdded()) {
                    updateOverlayStatusUi();
                }
            }
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            boundService = null;
            isProjectionActive = false;
            isAutoTranslating = false;
            isSubtitleModeActive = false;
            if (isAdded()) {
                updateOverlayStatusUi();
            }
        }
    };

    private final ActivityResultLauncher<Intent> overlayPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (!isAdded()) {
                    return;
                }
                refreshPermissionsChecklist();
            });

    private final ActivityResultLauncher<String> notificationPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                boolean resumeOverlayStart = pendingStartOverlayAfterNotif;
                pendingStartOverlayAfterNotif = false;
                if (!isAdded()) {
                    return;
                }
                refreshPermissionsChecklist();
                if (resumeOverlayStart) {
                    launchMediaProjectionPicker();
                }
            });

    private final ActivityResultLauncher<Intent> mediaProjectionLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                boolean openSubNow = pendingOpenSubtitleOnStart;
                pendingOpenSubtitleOnStart = false;
                if (!isAdded()) {
                    return;
                }
                if (result.getResultCode() == Activity.RESULT_OK && result.getData() != null) {
                    String sourceLang = prefsManager.getSourceLang();
                    String targetLang = prefsManager.getTargetLang();
                    ScreenTranslateService.startProjectionService(
                            requireContext(),
                            result.getResultCode(),
                            result.getData(),
                            sourceLang,
                            targetLang,
                            openSubNow
                    );
                    if (!openSubNow && prefsManager.isAutoTranslateEnabled()) {
                        Intent autoIntent = ScreenTranslateService.createStartAutoTranslateIntent(
                                requireContext(), null, prefsManager.getAutoIntervalMs());
                        safeStartService(requireContext(), autoIntent);
                    }
                    bindOverlayService();
                    if (openSubNow) {
                        requireActivity().moveTaskToBack(true);
                    }
                }
            });

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.home_fragment_home, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        prefsManager = PrefsManager.getInstance(requireContext());
        subscriptionManager = SubscriptionManager.getInstance(requireContext());
        translateManager = new MlKitTranslateManager();
        quickSaveController = DictionaryModule.getInstance(requireContext()).createQuickSaveController();

        initTts();
        bindViews(view);
        setupLanguageSpinners();
        bindEvents();
        refreshTierAndSelections();
        refreshPermissionsChecklist();
        refreshSubtitleCountBadge();
    }

    @Override
    public void onStart() {
        super.onStart();
        bindOverlayService();
        SubtitleSessionManager.getInstance().addListener(subtitleSessionListener);
        refreshSubtitleCountBadge();
    }

    @Override
    public void onResume() {
        super.onResume();
        refreshAllHomeState();
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden && isAdded() && getView() != null) {
            refreshAllHomeState();
        }
    }

    private void refreshAllHomeState() {
        refreshGardenPill();
        refreshTierAndSelections();
        refreshPermissionsChecklist();
        refreshSubtitleCountBadge();
        updateOverlayStatusUi();
    }

    private void refreshGardenPill() {
        if (!isAdded() || tvHomeStreakCount == null || tvHomeGardenPercent == null) {
            return;
        }
        StudyGardenManager garden = StudyGardenManager.getInstance(requireContext());
        TreeSpecies active = garden.getActiveSpecies();
        tvHomeStreakCount.setText(String.valueOf(garden.getStreakDays()));
        tvHomeGardenPercent.setText(garden.getSpeciesProgressPercent(active) + "%");
    }

    @Override
    public void onStop() {
        SubtitleSessionManager.getInstance().removeListener(subtitleSessionListener);
        super.onStop();
        unbindOverlayService();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        cancelPendingCallbacks();
        if (quickSaveController != null) {
            quickSaveController.cancelPendingLookup();
        }
        if (textToSpeech != null) {
            textToSpeech.stop();
            textToSpeech.shutdown();
            textToSpeech = null;
            ttsReady = false;
        }
        if (translateManager != null) {
            translateManager.close();
            translateManager = null;
        }
    }

    private void initTts() {
        textToSpeech = new TextToSpeech(requireContext().getApplicationContext(), status -> {
            if (status == TextToSpeech.SUCCESS) {
                ttsReady = true;
            }
        });
    }

    private void cancelPendingCallbacks() {
        if (pendingTranslateRunnable != null) {
            mainHandler.removeCallbacks(pendingTranslateRunnable);
            pendingTranslateRunnable = null;
        }
        if (pendingHistoryRunnable != null) {
            mainHandler.removeCallbacks(pendingHistoryRunnable);
            pendingHistoryRunnable = null;
        }
    }

    private void bindViews(@NonNull View view) {
        View topBar = view.findViewById(R.id.topBarHome);
        if (topBar != null) {
            WindowInsetsHelper.applyTopInset(topBar);
        }
        layoutGardenPill = view.findViewById(R.id.layoutHomeGardenPill);
        tvHomeStreakCount = view.findViewById(R.id.tvHomeStreakCount);
        tvHomeGardenPercent = view.findViewById(R.id.tvHomeGardenPercent);
        tvTierBadge = view.findViewById(R.id.tvHomeTierBadge);
        spinnerSourceLang = view.findViewById(R.id.spinnerSourceLang);
        spinnerTargetLang = view.findViewById(R.id.spinnerTargetLang);
        btnSwapLang = view.findViewById(R.id.btnSwapLang);

        layoutOfflineModelBanner = view.findViewById(R.id.layoutOfflineModelBanner);
        tvModelStatus = view.findViewById(R.id.tvModelStatus);
        btnPrepareModel = view.findViewById(R.id.btnPrepareModel);
        progressModelDownload = view.findViewById(R.id.progressModelDownload);

        etInlineInput = view.findViewById(R.id.etHomeInlineInput);
        btnInlinePaste = view.findViewById(R.id.btnInlinePaste);
        btnInlineSpeakSource = view.findViewById(R.id.btnInlineSpeakSource);
        btnInlineClear = view.findViewById(R.id.btnInlineClear);
        progressInlineTranslate = view.findViewById(R.id.progressInlineTranslate);
        btnInlineTranslate = view.findViewById(R.id.btnInlineTranslate);
        layoutInlineResult = view.findViewById(R.id.layoutInlineResult);
        tvInlineOutput = view.findViewById(R.id.tvHomeInlineOutput);
        btnInlineSpeakTarget = view.findViewById(R.id.btnInlineSpeakTarget);
        btnInlineCopy = view.findViewById(R.id.btnInlineCopy);
        scrollInlineWords = view.findViewById(R.id.scrollInlineWords);
        chipGroupInlineWords = view.findViewById(R.id.chipGroupInlineWords);
        layoutInlineWordCard = view.findViewById(R.id.layoutInlineWordCard);
        tvInlineWordTitle = view.findViewById(R.id.tvInlineWordTitle);
        tvInlineWordMeaning = view.findViewById(R.id.tvInlineWordMeaning);
        progressInlineWordLookup = view.findViewById(R.id.progressInlineWordLookup);
        btnInlineSaveWord = view.findViewById(R.id.btnInlineSaveWord);

        cardMissingPermissions = view.findViewById(R.id.cardMissingPermissions);
        rowPermOverlay = view.findViewById(R.id.rowPermOverlay);
        rowPermNotif = view.findViewById(R.id.rowPermNotif);

        viewStatusDot = view.findViewById(R.id.viewHomeStatusDot);
        tvOverlayStatus = view.findViewById(R.id.tvHomeOverlayStatus);
        btnToggleOverlay = view.findViewById(R.id.btnToggleOverlay);
        btnCaptureNow = view.findViewById(R.id.btnHomeCaptureNow);
        switchAutoTranslate = view.findViewById(R.id.switchAutoTranslate);
        chipGroupAutoSpeed = view.findViewById(R.id.chipGroupAutoSpeed);
        chipSpeedFast = view.findViewById(R.id.chipSpeedFast);
        chipSpeedBalanced = view.findViewById(R.id.chipSpeedBalanced);
        chipSpeedEco = view.findViewById(R.id.chipSpeedEco);
        btnStartSubtitle = view.findViewById(R.id.btnHomeStartSubtitle);
        btnOpenTranscript = view.findViewById(R.id.btnHomeOpenTranscript);
    }

    private void bindEvents() {
        if (layoutGardenPill != null) {
            layoutGardenPill.setOnClickListener(v ->
                    startActivity(new Intent(requireContext(), StudyGardenActivity.class)));
        }
        View btnHistory = getView() != null ? getView().findViewById(R.id.btnHomeHistory) : null;
        if (btnHistory != null) {
            btnHistory.setOnClickListener(v ->
                    startActivity(new Intent(requireContext(), HistoryActivity.class)));
        }
        tvTierBadge.setOnClickListener(v ->
                startActivity(new Intent(requireContext(), ProUpgradeActivity.class)));

        btnSwapLang.setOnClickListener(v -> {
            btnSwapLang.animate().rotationBy(180f).setDuration(200L).start();
            swapLanguages();
        });

        btnPrepareModel.setOnClickListener(v -> prepareSelectedLanguageModel());

        // Inline translation interactions
        etInlineInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                String text = s != null ? s.toString().trim() : "";
                updateInlineInputActions(!text.isEmpty());
                scheduleInlineTranslation(text, false);
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        btnInlinePaste.setOnClickListener(v -> {
            CharSequence clip = readClipboard(requireContext());
            if (clip == null || clip.toString().trim().isEmpty()) {
                Toast.makeText(requireContext(), "Bộ nhớ tạm đang trống.", Toast.LENGTH_SHORT).show();
                return;
            }
            String pasted = clip.toString().trim();
            etInlineInput.setText(pasted);
            etInlineInput.setSelection(pasted.length());
            runInlineTranslationNow(pasted, true);
        });

        btnInlineClear.setOnClickListener(v -> {
            cancelPendingCallbacks();
            inlineTranslationSeq++;
            etInlineInput.setText("");
            lastSourceText = "";
            lastTranslatedText = "";
            currentInlineLookup = null;
            currentInlineWord = null;
            progressInlineTranslate.setVisibility(View.GONE);
            layoutInlineResult.setVisibility(View.GONE);
            layoutInlineWordCard.setVisibility(View.GONE);
        });

        btnInlineTranslate.setOnClickListener(v -> {
            String text = etInlineInput.getText() != null ? etInlineInput.getText().toString().trim() : "";
            if (!text.isEmpty()) {
                runInlineTranslationNow(text, true);
            }
        });

        btnInlineSpeakSource.setOnClickListener(v -> {
            String text = etInlineInput.getText() != null ? etInlineInput.getText().toString().trim() : "";
            if (!text.isEmpty()) {
                TtsLocaleHelper.speak(textToSpeech, ttsReady, text, prefsManager.getSourceLang(), "home_src_tts");
            }
        });

        btnInlineSpeakTarget.setOnClickListener(v -> {
            if (!lastTranslatedText.isEmpty()) {
                TtsLocaleHelper.speak(textToSpeech, ttsReady, lastTranslatedText, prefsManager.getTargetLang(), "home_dst_tts");
            }
        });

        btnInlineCopy.setOnClickListener(v -> {
            if (lastTranslatedText.isEmpty()) {
                return;
            }
            ClipboardManager cm = (ClipboardManager) requireContext().getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("translation", lastTranslatedText));
                Toast.makeText(requireContext(), "Đã sao chép.", Toast.LENGTH_SHORT).show();
                logHistoryOnce(lastSourceText, lastTranslatedText);
            }
        });

        btnInlineSaveWord.setOnClickListener(v -> saveCurrentInlineWord());

        // Permissions & Screen Overlay interactions
        rowPermOverlay.setOnClickListener(v -> {
            if (!PermissionHelper.hasOverlayPermission(requireContext())) {
                overlayPermissionLauncher.launch(PermissionHelper.createOverlayPermissionIntent(requireContext()));
            }
        });

        rowPermNotif.setOnClickListener(v -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                    && !PermissionHelper.hasNotificationPermission(requireContext())) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
            }
        });

        btnToggleOverlay.setOnClickListener(v -> {
            if (isProjectionActive) {
                stopOverlayService();
            } else {
                pendingOpenSubtitleOnStart = false;
                startOverlayFlow();
            }
        });

        btnCaptureNow.setOnClickListener(v -> {
            if (isProjectionActive && isAdded()) {
                final Context appCtx = requireContext().getApplicationContext();
                requireActivity().moveTaskToBack(true);
                mainHandler.postDelayed(() -> safeStartService(appCtx,
                        ScreenTranslateService.createCaptureOnceIntent(appCtx, null)), 360L);
            }
        });

        switchAutoTranslate.setOnCheckedChangeListener((buttonView, isChecked) -> {
            chipGroupAutoSpeed.setVisibility(isChecked ? View.VISIBLE : View.GONE);
            if (suppressSwitchEvents) {
                return;
            }
            prefsManager.setAutoTranslateEnabled(isChecked);
            syncAutoTranslateToService(isChecked);
        });

        chipSpeedFast.setOnClickListener(v -> updateAutoInterval(1_000L));
        chipSpeedBalanced.setOnClickListener(v -> updateAutoInterval(1_500L));
        chipSpeedEco.setOnClickListener(v -> updateAutoInterval(3_000L));

        btnStartSubtitle.setOnClickListener(v -> handleSubtitleButtonClick());
        btnOpenTranscript.setOnClickListener(v ->
                startActivity(new Intent(requireContext(), SubtitleTranscriptActivity.class)));
    }

    private void updateInlineInputActions(boolean hasText) {
        btnInlinePaste.setVisibility(hasText ? View.GONE : View.VISIBLE);
        btnInlineSpeakSource.setVisibility(hasText ? View.VISIBLE : View.GONE);
        btnInlineClear.setVisibility(hasText ? View.VISIBLE : View.GONE);
        btnInlineTranslate.setVisibility(hasText ? View.VISIBLE : View.GONE);
    }

    private void scheduleInlineTranslation(@NonNull String trimmedText, boolean logImmediately) {
        cancelPendingCallbacks();
        if (trimmedText.isEmpty()) {
            inlineTranslationSeq++;
            progressInlineTranslate.setVisibility(View.GONE);
            layoutInlineResult.setVisibility(View.GONE);
            layoutInlineWordCard.setVisibility(View.GONE);
            lastSourceText = "";
            lastTranslatedText = "";
            return;
        }
        pendingTranslateRunnable = () -> runInlineTranslationNow(trimmedText, logImmediately);
        mainHandler.postDelayed(pendingTranslateRunnable, INLINE_TRANSLATE_DEBOUNCE_MS);
    }

    private void runInlineTranslationNow(@NonNull String input, boolean logImmediately) {
        cancelPendingCallbacks();
        if (input.isEmpty() || translateManager == null || !isAdded()) {
            return;
        }
        final int seq = ++inlineTranslationSeq;
        final String sourceLang = prefsManager.getSourceLang();
        final String targetLang = prefsManager.getTargetLang();
        progressInlineTranslate.setVisibility(View.VISIBLE);

        translateManager.translateText(input, sourceLang, targetLang, new WordTranslateContract.TranslateCallback() {
            @Override
            public void onSuccess(@NonNull String translatedText) {
                if (!isAdded() || seq != inlineTranslationSeq) {
                    return;
                }
                progressInlineTranslate.setVisibility(View.GONE);
                lastSourceText = input;
                lastTranslatedText = translatedText;
                layoutInlineResult.setVisibility(View.VISIBLE);
                tvInlineOutput.setText(translatedText);
                populateInlineWordChips(input);

                if (logImmediately) {
                    logHistoryOnce(input, translatedText);
                } else {
                    pendingHistoryRunnable = () -> logHistoryOnce(input, translatedText);
                    mainHandler.postDelayed(pendingHistoryRunnable, HISTORY_LOG_DEBOUNCE_MS);
                }
            }

            @Override
            public void onError(@NonNull Exception e) {
                if (!isAdded() || seq != inlineTranslationSeq) {
                    return;
                }
                progressInlineTranslate.setVisibility(View.GONE);
                checkOfflineModelReadiness();
            }
        });
    }

    private void logHistoryOnce(@NonNull String sourceText, @NonNull String translatedText) {
        if (!isAdded() || sourceText.isEmpty() || translatedText.isEmpty()) {
            return;
        }
        String sourceLang = prefsManager.getSourceLang();
        String targetLang = prefsManager.getTargetLang();
        String key = sourceLang + ":" + targetLang + ":" + sourceText;
        if (key.equals(lastLoggedHistoryKey)) {
            return;
        }
        lastLoggedHistoryKey = key;
        DictionaryModule.getInstance(requireContext())
                .getVocabSaveContract()
                .logTranslationHistory(new VocabSaveContract.TranslationLogRequest(
                        sourceText, translatedText, sourceLang, targetLang
                ));
    }

    private void populateInlineWordChips(@NonNull String sentence) {
        chipGroupInlineWords.removeAllViews();
        layoutInlineWordCard.setVisibility(View.GONE);
        currentInlineLookup = null;
        currentInlineWord = null;

        List<WordToken> tokens = quickSaveController.tokenize(sentence);
        List<String> words = new ArrayList<>();
        for (WordToken token : tokens) {
            String display = token.getDisplayText().trim();
            if (!display.isEmpty() && !words.contains(display)) {
                words.add(display);
            }
            if (words.size() >= 14) {
                break;
            }
        }
        if (words.isEmpty() && !sentence.contains(" ") && sentence.length() <= 40) {
            words.add(sentence);
        }

        if (words.isEmpty()) {
            scrollInlineWords.setVisibility(View.GONE);
            return;
        }

        scrollInlineWords.setVisibility(View.VISIBLE);
        for (String word : words) {
            Chip chip = new Chip(requireContext());
            chip.setText(word);
            chip.setCheckable(true);
            chip.setEnsureMinTouchTargetSize(false);
            chip.setOnClickListener(v -> {
                if (chip.isChecked()) {
                    lookupInlineWord(word, sentence);
                } else {
                    layoutInlineWordCard.setVisibility(View.GONE);
                }
            });
            chipGroupInlineWords.addView(chip);
        }
    }

    private void lookupInlineWord(@NonNull String word, @NonNull String contextSentence) {
        currentInlineWord = word;
        currentInlineLookup = null;
        layoutInlineWordCard.setVisibility(View.VISIBLE);
        tvInlineWordTitle.setText(word);
        tvInlineWordMeaning.setText("Đang tra nghĩa…");
        progressInlineWordLookup.setVisibility(View.VISIBLE);
        btnInlineSaveWord.setVisibility(View.GONE);

        quickSaveController.lookup(
                word,
                contextSentence,
                prefsManager.getSourceLang(),
                prefsManager.getTargetLang(),
                new ResultCallback<LookupResponse>() {
                    @Override
                    public void onSuccess(@Nullable LookupResponse data) {
                        if (!isAdded() || !word.equals(currentInlineWord)) {
                            return;
                        }
                        progressInlineWordLookup.setVisibility(View.GONE);
                        if (data == null) {
                            tvInlineWordMeaning.setText(lastTranslatedText);
                            return;
                        }
                        currentInlineLookup = data;
                        String titleWord = data.getMatchedWord() != null && !data.getMatchedWord().isEmpty()
                                ? data.getMatchedWord()
                                : word;
                        StringBuilder title = new StringBuilder(titleWord);
                        if (data.getPhonetic() != null && !data.getPhonetic().isEmpty()) {
                            title.append("  ").append(data.getPhonetic());
                        }
                        if (data.getPartOfSpeech() != null && !data.getPartOfSpeech().isEmpty()) {
                            title.append(" · ").append(data.getPartOfSpeech());
                        }
                        tvInlineWordTitle.setText(title.toString());

                        String meaning = data.getBestDisplayMeaning();
                        tvInlineWordMeaning.setText(meaning != null && !meaning.isEmpty()
                                ? meaning
                                : lastTranslatedText);

                        btnInlineSaveWord.setVisibility(View.VISIBLE);
                        btnInlineSaveWord.setEnabled(true);
                        btnInlineSaveWord.setText(data.isAlreadySaved()
                                ? R.string.home_btn_saved_anki
                                : R.string.home_btn_save_anki);
                    }

                    @Override
                    public void onError(@NonNull Exception e) {
                        if (!isAdded() || !word.equals(currentInlineWord)) {
                            return;
                        }
                        progressInlineWordLookup.setVisibility(View.GONE);
                        tvInlineWordMeaning.setText(lastTranslatedText);
                    }
                }
        );
    }

    private void saveCurrentInlineWord() {
        if (currentInlineLookup == null || currentInlineWord == null) {
            return;
        }
        btnInlineSaveWord.setEnabled(false);
        String wordToSave = currentInlineLookup.getMatchedWord() != null
                && !currentInlineLookup.getMatchedWord().isEmpty()
                ? currentInlineLookup.getMatchedWord()
                : currentInlineWord;
        String meaning = currentInlineLookup.getBestDisplayMeaning();
        if (meaning == null || meaning.trim().isEmpty()) {
            meaning = !lastTranslatedText.isEmpty() ? lastTranslatedText : wordToSave;
        }
        String example = currentInlineLookup.getExampleSentence();
        if (example == null || example.trim().isEmpty()) {
            example = lastSourceText;
        }

        VocabSaveContract.QuickSaveRequest request = new VocabSaveContract.QuickSaveRequest.Builder(wordToSave, meaning)
                .phonetic(currentInlineLookup.getPhonetic())
                .partOfSpeech(currentInlineLookup.getPartOfSpeech())
                .exampleSentence(example)
                .exampleMeaning(currentInlineLookup.getExampleMeaning())
                .audioUrl(currentInlineLookup.getAudioUrl())
                .duplicatePolicy(VocabSaveContract.DuplicatePolicy.UPDATE_EXISTING)
                .build();

        quickSaveController.save(request, new VocabSaveContract.SaveCallback() {
            @Override
            public void onSuccess(@NonNull VocabSaveContract.SaveResult result) {
                if (!isAdded()) {
                    return;
                }
                btnInlineSaveWord.setText(R.string.home_btn_saved_anki);
                if (result.getStatus() == VocabSaveContract.SaveResult.Status.SAVED) {
                    StudyGardenManager.getInstance(requireContext()).recordVocabSaved();
                    refreshGardenPill();
                    Toast.makeText(requireContext(),
                            "Đã lưu \"" + wordToSave + "\" vào Anki (+5 giọt sương).",
                            Toast.LENGTH_SHORT).show();
                } else {
                    Toast.makeText(requireContext(),
                            "Đã cập nhật \"" + wordToSave + "\" trong Anki.",
                            Toast.LENGTH_SHORT).show();
                }
            }

            @Override
            public void onError(@NonNull Exception e) {
                if (!isAdded()) {
                    return;
                }
                btnInlineSaveWord.setEnabled(true);
                Toast.makeText(requireContext(), "Không thể lưu: " + e.getMessage(), Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void updateAutoInterval(long intervalMs) {
        prefsManager.setAutoIntervalMs(intervalMs);
        if (isProjectionActive && prefsManager.isAutoTranslateEnabled()) {
            syncAutoTranslateToService(true);
        }
    }

    private void syncAutoTranslateToService(boolean enabled) {
        if (!isProjectionActive || !isAdded()) {
            return;
        }
        if (enabled) {
            safeStartService(requireContext(), ScreenTranslateService.createStartAutoTranslateIntent(
                    requireContext(), null, prefsManager.getAutoIntervalMs()));
        } else {
            safeStartService(requireContext(),
                    ScreenTranslateService.createStopAutoTranslateIntent(requireContext()));
        }
    }

    private void setupLanguageSpinners() {
        AdapterView.OnItemSelectedListener listener = new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (suppressSpinnerEvents) {
                    return;
                }
                String chosenCode = LANG_CODES[position];
                if (!subscriptionManager.isLanguageAllowed(chosenCode)) {
                    promptUpgradeForProLanguage(LANG_LABELS[position]);
                    restoreSpinnerSelectionFromPrefs();
                    return;
                }

                String prevSource = prefsManager.getSourceLang();
                String prevTarget = prefsManager.getTargetLang();

                if (parent == spinnerSourceLang) {
                    prefsManager.setSourceLang(chosenCode);
                    if (chosenCode.equalsIgnoreCase(prevTarget)) {
                        String swappedTarget = !prevSource.equalsIgnoreCase(chosenCode)
                                ? prevSource
                                : ("en".equalsIgnoreCase(chosenCode) ? "vi" : "en");
                        prefsManager.setTargetLang(swappedTarget);
                        suppressSpinnerEvents = true;
                        spinnerTargetLang.setSelection(indexOfLang(swappedTarget), false);
                        suppressSpinnerEvents = false;
                    }
                } else {
                    prefsManager.setTargetLang(chosenCode);
                    if (chosenCode.equalsIgnoreCase(prevSource)) {
                        String swappedSource = !prevTarget.equalsIgnoreCase(chosenCode)
                                ? prevTarget
                                : ("en".equalsIgnoreCase(chosenCode) ? "vi" : "en");
                        prefsManager.setSourceLang(swappedSource);
                        suppressSpinnerEvents = true;
                        spinnerSourceLang.setSelection(indexOfLang(swappedSource), false);
                        suppressSpinnerEvents = false;
                    }
                }
                onLanguagePairUpdated();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        };

        spinnerSourceLang.setOnItemSelectedListener(listener);
        spinnerTargetLang.setOnItemSelectedListener(listener);
    }

    private void onLanguagePairUpdated() {
        checkOfflineModelReadiness();
        syncLanguagesToRunningService();
        String currentInput = etInlineInput != null && etInlineInput.getText() != null
                ? etInlineInput.getText().toString().trim()
                : "";
        if (!currentInput.isEmpty()) {
            runInlineTranslationNow(currentInput, false);
        }
    }

    private void refreshTierAndSelections() {
        boolean isPro = subscriptionManager.isPro();
        if (isPro) {
            tvTierBadge.setText("PRO");
            tvTierBadge.setBackgroundResource(R.drawable.pro_badge_pill_pro);
            tvTierBadge.setTextColor(requireContext().getColor(R.color.brand_accent_pro_dark));
        } else {
            tvTierBadge.setText("FREE");
            tvTierBadge.setBackgroundResource(R.drawable.pro_badge_pill_free);
            tvTierBadge.setTextColor(requireContext().getColor(R.color.brand_primary_dark));
        }

        List<String> labels = new ArrayList<>();
        for (int i = 0; i < LANG_CODES.length; i++) {
            boolean allowed = SubscriptionManager.isLanguageAllowedForTier(isPro, LANG_CODES[i]);
            labels.add(allowed ? LANG_LABELS[i] : LANG_LABELS[i] + " · PRO");
        }

        suppressSpinnerEvents = true;
        ArrayAdapter<String> sourceAdapter = new ArrayAdapter<>(
                requireContext(), R.layout.common_item_spinner_selected, labels);
        sourceAdapter.setDropDownViewResource(R.layout.common_item_spinner_dropdown);
        ArrayAdapter<String> targetAdapter = new ArrayAdapter<>(
                requireContext(), R.layout.common_item_spinner_selected, labels);
        targetAdapter.setDropDownViewResource(R.layout.common_item_spinner_dropdown);
        spinnerSourceLang.setAdapter(sourceAdapter);
        spinnerTargetLang.setAdapter(targetAdapter);
        restoreSpinnerSelectionFromPrefs();
        suppressSpinnerEvents = false;

        suppressSwitchEvents = true;
        boolean autoEnabled = prefsManager.isAutoTranslateEnabled();
        switchAutoTranslate.setChecked(autoEnabled);
        chipGroupAutoSpeed.setVisibility(autoEnabled ? View.VISIBLE : View.GONE);
        long savedInterval = prefsManager.getAutoIntervalMs();
        if (savedInterval <= 1_000L) {
            chipSpeedFast.setChecked(true);
        } else if (savedInterval >= 3_000L) {
            chipSpeedEco.setChecked(true);
        } else {
            chipSpeedBalanced.setChecked(true);
        }
        suppressSwitchEvents = false;
    }

    private void restoreSpinnerSelectionFromPrefs() {
        boolean isPro = subscriptionManager.isPro();
        String source = prefsManager.getSourceLang();
        String target = prefsManager.getTargetLang();
        if (!SubscriptionManager.isLanguageAllowedForTier(isPro, source)) {
            source = PrefsManager.DEFAULT_SOURCE_LANG;
            prefsManager.setSourceLang(source);
        }
        if (!SubscriptionManager.isLanguageAllowedForTier(isPro, target)) {
            target = PrefsManager.DEFAULT_TARGET_LANG;
            prefsManager.setTargetLang(target);
        }
        if (source.equalsIgnoreCase(target)) {
            target = "en".equalsIgnoreCase(source) ? "vi" : "en";
            prefsManager.setTargetLang(target);
        }

        suppressSpinnerEvents = true;
        spinnerSourceLang.setSelection(indexOfLang(source), false);
        spinnerTargetLang.setSelection(indexOfLang(target), false);
        suppressSpinnerEvents = false;
        checkOfflineModelReadiness();
    }

    private void checkOfflineModelReadiness() {
        if (translateManager == null || !isAdded()) {
            return;
        }
        final int seq = ++modelCheckSeq;
        final String source = prefsManager.getSourceLang();
        final String target = prefsManager.getTargetLang();
        translateManager.areModelsDownloaded(source, target, downloaded -> {
            if (!isAdded() || seq != modelCheckSeq || layoutOfflineModelBanner == null) {
                return;
            }
            if (progressModelDownload.getVisibility() == View.VISIBLE) {
                return;
            }
            if (downloaded) {
                layoutOfflineModelBanner.setVisibility(View.GONE);
            } else {
                String pairLabel = source.toUpperCase(Locale.ROOT) + " → " + target.toUpperCase(Locale.ROOT);
                layoutOfflineModelBanner.setVisibility(View.VISIBLE);
                tvModelStatus.setTextColor(requireContext().getColor(R.color.text_secondary));
                tvModelStatus.setText(getString(R.string.home_model_needed_fmt, pairLabel));
                btnPrepareModel.setVisibility(View.VISIBLE);
                btnPrepareModel.setEnabled(true);
            }
        });
    }

    private void swapLanguages() {
        String oldSource = prefsManager.getSourceLang();
        String oldTarget = prefsManager.getTargetLang();
        prefsManager.setSourceLang(oldTarget);
        prefsManager.setTargetLang(oldSource);
        restoreSpinnerSelectionFromPrefs();

        // Nếu vừa có bản dịch thì đảo luôn văn bản đã dịch lên ô nhập để tra chiều ngược tự nhiên
        if (!lastTranslatedText.isEmpty() && etInlineInput != null) {
            String nextInput = lastTranslatedText;
            etInlineInput.setText(nextInput);
            etInlineInput.setSelection(nextInput.length());
        }
        onLanguagePairUpdated();
    }

    private void syncLanguagesToRunningService() {
        if (isProjectionActive && isAdded()) {
            Intent updateIntent = ScreenTranslateService.createUpdateLanguagesIntent(
                    requireContext(), prefsManager.getSourceLang(), prefsManager.getTargetLang());
            safeStartService(requireContext(), updateIntent);
        }
    }

    private void promptUpgradeForProLanguage(@NonNull String languageLabel) {
        Toast.makeText(requireContext(),
                languageLabel + " thuộc gói PRO.",
                Toast.LENGTH_SHORT).show();
        startActivity(new Intent(requireContext(), ProUpgradeActivity.class));
    }

    private void prepareSelectedLanguageModel() {
        String source = prefsManager.getSourceLang();
        String target = prefsManager.getTargetLang();
        String pairLabel = source.toUpperCase(Locale.ROOT) + " → " + target.toUpperCase(Locale.ROOT);

        layoutOfflineModelBanner.setVisibility(View.VISIBLE);
        btnPrepareModel.setEnabled(false);
        progressModelDownload.setVisibility(View.VISIBLE);
        tvModelStatus.setTextColor(requireContext().getColor(R.color.text_secondary));
        tvModelStatus.setText(getString(R.string.home_model_downloading_fmt, pairLabel));

        translateManager.prepareModel(source, target, false, new MlKitTranslateManager.ModelDownloadCallback() {
            @Override
            public void onReady() {
                if (!isAdded()) {
                    return;
                }
                btnPrepareModel.setEnabled(true);
                progressModelDownload.setVisibility(View.GONE);
                layoutOfflineModelBanner.setVisibility(View.GONE);
                Toast.makeText(requireContext(), "Đã tải gói " + pairLabel + ".", Toast.LENGTH_SHORT).show();

                String currentInput = etInlineInput.getText() != null
                        ? etInlineInput.getText().toString().trim()
                        : "";
                if (!currentInput.isEmpty()) {
                    runInlineTranslationNow(currentInput, false);
                }
            }

            @Override
            public void onError(@NonNull Exception e) {
                if (!isAdded()) {
                    return;
                }
                btnPrepareModel.setEnabled(true);
                progressModelDownload.setVisibility(View.GONE);
                tvModelStatus.setTextColor(requireContext().getColor(R.color.status_danger));
                tvModelStatus.setText("Lỗi tải gói ngôn ngữ. Kiểm tra kết nối mạng.");
            }
        });
    }

    private void refreshPermissionsChecklist() {
        Context context = requireContext();
        boolean hasOverlay = PermissionHelper.hasOverlayPermission(context);
        boolean hasNotif = PermissionHelper.hasNotificationPermission(context);

        rowPermOverlay.setVisibility(hasOverlay ? View.GONE : View.VISIBLE);
        rowPermNotif.setVisibility(hasNotif ? View.GONE : View.VISIBLE);
        cardMissingPermissions.setVisibility((hasOverlay && hasNotif) ? View.GONE : View.VISIBLE);
    }

    private void startOverlayFlow() {
        Context context = requireContext();
        if (!PermissionHelper.hasOverlayPermission(context)) {
            overlayPermissionLauncher.launch(PermissionHelper.createOverlayPermissionIntent(context));
            return;
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && !PermissionHelper.hasNotificationPermission(context)) {
            pendingStartOverlayAfterNotif = true;
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
            return;
        }

        launchMediaProjectionPicker();
    }

    private void launchMediaProjectionPicker() {
        if (!isAdded()) {
            return;
        }
        Context context = requireContext();
        Intent projectionIntent = PermissionHelper.createMediaProjectionIntent(context);
        if (projectionIntent == null) {
            Toast.makeText(context,
                    "Thiết bị không hỗ trợ MediaProjection.",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        mediaProjectionLauncher.launch(projectionIntent);
    }

    private void handleSubtitleButtonClick() {
        if (isProjectionActive && isSubtitleModeActive) {
            safeStartService(requireContext(),
                    ScreenTranslateService.createStopSubtitleModeIntent(requireContext()));
            isSubtitleModeActive = false;
            updateOverlayStatusUi();
            return;
        }
        if (isProjectionActive) {
            safeStartService(requireContext(),
                    ScreenTranslateService.createOpenSubtitleSelectorIntent(requireContext()));
            requireActivity().moveTaskToBack(true);
            return;
        }
        pendingOpenSubtitleOnStart = true;
        startOverlayFlow();
    }

    private void refreshSubtitleCountBadge() {
        if (btnOpenTranscript != null && isAdded()) {
            int count = SubtitleSessionManager.getInstance().getEntryCount();
            if (count > 0) {
                btnOpenTranscript.setVisibility(View.VISIBLE);
                btnOpenTranscript.setText(getString(R.string.home_sub_btn_transcript_fmt, count));
            } else {
                btnOpenTranscript.setVisibility(View.GONE);
            }
        }
    }

    private void stopOverlayService() {
        safeStartService(requireContext(), ScreenTranslateService.createStopIntent(requireContext()));
        isProjectionActive = false;
        isAutoTranslating = false;
        isSubtitleModeActive = false;
        updateOverlayStatusUi();
    }

    private void updateOverlayStatusUi() {
        if (tvOverlayStatus == null || btnToggleOverlay == null) {
            return;
        }
        if (btnStartSubtitle != null) {
            btnStartSubtitle.setText(isProjectionActive && isSubtitleModeActive
                    ? R.string.home_sub_btn_stop
                    : R.string.home_sub_btn_start);
        }
        if (switchAutoTranslate != null && isProjectionActive) {
            suppressSwitchEvents = true;
            switchAutoTranslate.setChecked(isAutoTranslating);
            chipGroupAutoSpeed.setVisibility(isAutoTranslating ? View.VISIBLE : View.GONE);
            suppressSwitchEvents = false;
        }
        if (isProjectionActive) {
            viewStatusDot.setBackgroundResource(R.drawable.pro_status_dot_active);
            if (isSubtitleModeActive) {
                tvOverlayStatus.setText("Đang ghim phụ đề");
            } else {
                tvOverlayStatus.setText(isAutoTranslating ? R.string.home_status_auto : R.string.home_status_running);
            }
            btnToggleOverlay.setText(R.string.home_btn_stop_overlay);
            btnCaptureNow.setVisibility(View.VISIBLE);
        } else {
            viewStatusDot.setBackgroundResource(R.drawable.pro_status_dot_idle);
            tvOverlayStatus.setText(R.string.home_status_stopped);
            btnToggleOverlay.setText(R.string.home_btn_start_overlay);
            btnCaptureNow.setVisibility(View.GONE);
        }
    }

    private void bindOverlayService() {
        if (isServiceBoundRegistered || !isAdded()) {
            return;
        }
        Intent intent = new Intent(requireContext(), ScreenTranslateService.class);
        try {
            isServiceBoundRegistered = requireContext().bindService(intent, serviceConnection, 0);
        } catch (RuntimeException ignored) {
            isServiceBoundRegistered = false;
        }
    }

    private void unbindOverlayService() {
        if (!isServiceBoundRegistered) {
            return;
        }
        if (boundService != null) {
            boundService.removeListener(serviceListener);
        }
        try {
            requireContext().unbindService(serviceConnection);
        } catch (IllegalArgumentException ignored) {
        }
        boundService = null;
        isServiceBoundRegistered = false;
    }

    private static void safeStartService(@NonNull Context context, @NonNull Intent intent) {
        try {
            context.startService(intent);
        } catch (IllegalStateException ignored) {
        }
    }

    @Nullable
    private static CharSequence readClipboard(@NonNull Context context) {
        ClipboardManager cm = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm == null || !cm.hasPrimaryClip() || cm.getPrimaryClip() == null) {
            return null;
        }
        if (cm.getPrimaryClip().getItemCount() <= 0) {
            return null;
        }
        return cm.getPrimaryClip().getItemAt(0).coerceToText(context);
    }

    private static int indexOfLang(@NonNull String code) {
        for (int i = 0; i < LANG_CODES.length; i++) {
            if (LANG_CODES[i].equalsIgnoreCase(code)) {
                return i;
            }
        }
        return 0;
    }
}
