package com.dack.screentranslate.feature_pro_ml.home;

import android.Manifest;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.res.ColorStateList;
import android.net.Uri;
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
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.fragment.app.Fragment;

import com.dack.screentranslate.R;
import com.dack.screentranslate.common.contract.VocabSaveContract;
import com.dack.screentranslate.common.contract.WordTranslateContract;
import com.dack.screentranslate.common.main.MainActivity;
import com.dack.screentranslate.common.model.Deck;
import com.dack.screentranslate.common.utils.LanguageCatalog;
import com.dack.screentranslate.common.utils.OcrCaptureHelper;
import com.dack.screentranslate.common.utils.PermissionHelper;
import com.dack.screentranslate.common.utils.PrefsManager;
import com.dack.screentranslate.common.utils.TtsLocaleHelper;
import com.dack.screentranslate.common.utils.WindowInsetsHelper;
import com.dack.screentranslate.feature_anki.garden.GrowthStage;
import com.dack.screentranslate.feature_anki.garden.StudyGardenActivity;
import com.dack.screentranslate.feature_anki.garden.StudyGardenManager;
import com.dack.screentranslate.feature_anki.garden.TreeArtworkView;
import com.dack.screentranslate.feature_anki.garden.TreeSpecies;
import com.dack.screentranslate.feature_anki.srs.DeckStudyStats;
import com.dack.screentranslate.feature_anki.ui.AnkiDataBridge;
import com.dack.screentranslate.feature_anki.ui.FlashcardSessionActivity;
import com.dack.screentranslate.feature_dictionary.DictionaryModule;
import com.dack.screentranslate.feature_dictionary.data.local.entity.TranslationHistoryEntity;
import com.dack.screentranslate.feature_dictionary.data.local.model.DeckWithNoteCount;
import com.dack.screentranslate.feature_dictionary.domain.tokenizer.WordToken;
import com.dack.screentranslate.feature_dictionary.domain.tokenizer.WordTokenizer;
import com.dack.screentranslate.feature_dictionary.quicksave.QuickSaveController;
import com.dack.screentranslate.feature_dictionary.quicksave.QuickSaveWordDialogView;
import com.dack.screentranslate.feature_dictionary.ui.DictionaryWordSheet;
import com.dack.screentranslate.feature_dictionary.ui.HistoryActivity;
import com.dack.screentranslate.feature_dictionary.ui.VocabDetailActivity;
import com.dack.screentranslate.feature_overlay.service.ScreenTranslateService;
import com.dack.screentranslate.feature_overlay.subtitle.SubtitleSessionManager;
import com.dack.screentranslate.feature_overlay.subtitle.SubtitleTranscriptActivity;
import com.dack.screentranslate.feature_pro_ml.ml.MlKitOcrManager;
import com.dack.screentranslate.feature_pro_ml.ml.MlKitTranslateManager;
import com.dack.screentranslate.feature_pro_ml.pro.ProUpgradeActivity;
import com.dack.screentranslate.feature_pro_ml.pro.SubscriptionManager;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.snackbar.Snackbar;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Trang chủ trung tâm của ứng dụng Screen Translate:
 * <ul>
 *     <li>Hero Card "Dịch trên màn hình" + Phụ đề trực tiếp (core value proposition).</li>
 *     <li>Thanh chọn cặp ngôn ngữ dùng chung &amp; trạng thái gói offline.</li>
 *     <li>Khung "Dịch văn bản nhanh" thu gọn mặc định, mở ra khi cần và chuyển tiếp mượt sang
 *         {@link DictionaryWordSheet} khi người dùng muốn tra sâu hoặc lưu vào bộ thẻ Anki.</li>
 *     <li>Thẻ "Học tập hôm nay" + "Dịch gần đây" (hoặc hướng dẫn 3 bước cho người mới).</li>
 * </ul>
 */
public class HomeFragment extends Fragment {

    private static final long INLINE_TRANSLATE_DEBOUNCE_MS = 420L;
    private static final long HISTORY_LOG_DEBOUNCE_MS = 1_800L;
    private static final int RECENT_HISTORY_LIMIT = 3;
    private static final String KEY_PENDING_CAPTURE_PATH = "home_pending_capture_path";
    private static final String KEY_PENDING_CAPTURE_URI = "home_pending_capture_uri";

    private PrefsManager prefsManager;
    private SubscriptionManager subscriptionManager;
    private MlKitTranslateManager translateManager;
    @Nullable
    private MlKitOcrManager ocrManager;
    @Nullable
    private OcrCaptureHelper.CaptureTarget pendingCaptureTarget;
    @Nullable
    private AlertDialog ocrProgressDialog;
    private QuickSaveController quickSaveController;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    @Nullable
    private Runnable pendingTranslateRunnable;
    @Nullable
    private Runnable pendingHistoryRunnable;

    private TextView tvHeaderSubtitle;
    private View layoutGardenPill;
    private TextView tvHomeStreakCount;
    private TextView tvHomeGardenPercent;
    private TextView tvTierBadge;
    private Spinner spinnerSourceLang;
    private Spinner spinnerTargetLang;
    private ImageButton btnSwapLang;

    private View layoutOfflineReadyStrip;
    private TextView tvOfflineReadyStatus;
    private View layoutOfflineModelBanner;
    private TextView tvModelStatus;
    private Button btnPrepareModel;
    private ProgressBar progressModelDownload;

    // Quick Translate (collapsed trigger + expanded card)
    private View cardQuickTranslateTrigger;
    private TextView tvQuickTriggerSubtitle;
    private View btnQuickPasteTrigger;
    private View cardInlineTranslator;
    private View btnInlineCollapse;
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
    private MaterialButton btnDeepLookup;
    private View tvInlineWordTapHint;
    private View scrollInlineWords;
    private ChipGroup chipGroupInlineWords;

    // Overlay Hero & Subtitle views
    private View cardMissingPermissions;
    private TextView tvPermProgress;
    private View rowPermOverlay;
    private View rowPermNotif;
    private View layoutHeroSurface;
    private TextView tvHeroDesc;
    private View viewStatusDot;
    private TextView tvOverlayStatus;
    private MaterialButton btnToggleOverlay;
    private MaterialButton btnCaptureNow;
    private MaterialSwitch switchAutoTranslate;
    private View chipGroupAutoSpeed;
    private Chip chipSpeedFast;
    private Chip chipSpeedBalanced;
    private Chip chipSpeedEco;
    private Button btnStartSubtitle;
    private Button btnOpenTranscript;

    // Retention loop: Today Study + Recent History / Onboarding
    private View cardTodayStudy;
    private TreeArtworkView treeViewToday;
    private TextView tvTodayGardenBadge;
    private TextView tvTodaySubtitle;
    private MaterialButton btnTodayAction;
    private View layoutRecentSection;
    private LinearLayout containerRecentItems;
    private View cardOnboarding;

    private boolean suppressSpinnerEvents = false;
    private boolean suppressSwitchEvents = false;
    private int inlineTranslationSeq = 0;
    private int modelCheckSeq = 0;
    private boolean offlineModelsReady = false;

    private String lastSourceText = "";
    private String lastTranslatedText = "";
    private String lastLoggedHistoryKey = "";
    @Nullable
    private String singleLookupCandidate;
    private final List<DeckWithNoteCount> currentDecks = new ArrayList<>();
    @Nullable
    private DictionaryWordSheet wordSheet;

    private int cachedReadyCardsCount = 0;
    private int cachedTotalCardsCount = 0;
    private final ArrayList<String> cachedStudyDeckIds = new ArrayList<>();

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
                if (isAdded()) {
                    refreshPermissionsChecklist();
                }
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

    private final ActivityResultLauncher<Intent> inlineVoiceLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (!isAdded() || result.getResultCode() != Activity.RESULT_OK) {
                    return;
                }
                String spoken = OcrCaptureHelper.extractFirstSpeechResult(result.getData());
                if (spoken == null) {
                    return;
                }
                expandQuickTranslate(false);
                etInlineInput.setText(spoken);
                etInlineInput.setSelection(spoken.length());
                runInlineTranslationNow(spoken, true);
            });

    private final ActivityResultLauncher<String> inlineCameraPermLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (!isAdded()) {
                    return;
                }
                if (granted) {
                    launchInlineCameraCapture();
                } else {
                    Toast.makeText(requireContext(), R.string.dict_camera_permission_denied, Toast.LENGTH_SHORT).show();
                }
            });

    private final ActivityResultLauncher<Uri> inlineTakePictureLauncher =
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
                    scanInlineImageUri(target.uri, target.file);
                } else {
                    OcrCaptureHelper.deleteQuietly(target.file);
                }
            });

    private final ActivityResultLauncher<PickVisualMediaRequest> inlinePickImageLauncher =
            registerForActivityResult(new ActivityResultContracts.PickVisualMedia(), uri -> {
                if (isAdded() && uri != null) {
                    scanInlineImageUri(uri, null);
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
        if (savedInstanceState != null && pendingCaptureTarget == null) {
            String path = savedInstanceState.getString(KEY_PENDING_CAPTURE_PATH);
            String uriStr = savedInstanceState.getString(KEY_PENDING_CAPTURE_URI);
            if (path != null && uriStr != null) {
                pendingCaptureTarget = new OcrCaptureHelper.CaptureTarget(
                        new java.io.File(path), Uri.parse(uriStr));
            }
        }
        bindViews(view);
        setupLanguageSpinners();
        bindEvents();
        observeHomeStreams();
        refreshAllHomeState();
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
        if (!isHidden()) {
            refreshAllHomeState();
        }
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden && isAdded() && getView() != null) {
            refreshAllHomeState();
        }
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
        SubtitleSessionManager.getInstance().removeListener(subtitleSessionListener);
        super.onStop();
        unbindOverlayService();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        cancelPendingCallbacks();
        if (wordSheet != null) {
            wordSheet.dismiss();
            wordSheet = null;
        }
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
        if (ocrProgressDialog != null) {
            ocrProgressDialog.dismiss();
            ocrProgressDialog = null;
        }
        if (ocrManager != null) {
            ocrManager.close();
            ocrManager = null;
        }
        if (pendingCaptureTarget != null && (getActivity() == null || getActivity().isFinishing())) {
            OcrCaptureHelper.deleteQuietly(pendingCaptureTarget.file);
            pendingCaptureTarget = null;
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
        tvHeaderSubtitle = view.findViewById(R.id.tvHomeHeaderSubtitle);
        layoutGardenPill = view.findViewById(R.id.layoutHomeGardenPill);
        tvHomeStreakCount = view.findViewById(R.id.tvHomeStreakCount);
        tvHomeGardenPercent = view.findViewById(R.id.tvHomeGardenPercent);
        tvTierBadge = view.findViewById(R.id.tvHomeTierBadge);
        spinnerSourceLang = view.findViewById(R.id.spinnerSourceLang);
        spinnerTargetLang = view.findViewById(R.id.spinnerTargetLang);
        btnSwapLang = view.findViewById(R.id.btnSwapLang);

        layoutOfflineReadyStrip = view.findViewById(R.id.layoutOfflineReadyStrip);
        tvOfflineReadyStatus = view.findViewById(R.id.tvOfflineReadyStatus);
        layoutOfflineModelBanner = view.findViewById(R.id.layoutOfflineModelBanner);
        tvModelStatus = view.findViewById(R.id.tvModelStatus);
        btnPrepareModel = view.findViewById(R.id.btnPrepareModel);
        progressModelDownload = view.findViewById(R.id.progressModelDownload);

        cardQuickTranslateTrigger = view.findViewById(R.id.cardQuickTranslateTrigger);
        tvQuickTriggerSubtitle = view.findViewById(R.id.tvHomeQuickTriggerSubtitle);
        btnQuickPasteTrigger = view.findViewById(R.id.btnHomeQuickPaste);
        cardInlineTranslator = view.findViewById(R.id.cardInlineTranslator);
        btnInlineCollapse = view.findViewById(R.id.btnInlineCollapse);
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
        btnDeepLookup = view.findViewById(R.id.btnHomeDeepLookup);
        tvInlineWordTapHint = view.findViewById(R.id.tvInlineWordTapHint);
        scrollInlineWords = view.findViewById(R.id.scrollInlineWords);
        chipGroupInlineWords = view.findViewById(R.id.chipGroupInlineWords);

        cardMissingPermissions = view.findViewById(R.id.cardMissingPermissions);
        tvPermProgress = view.findViewById(R.id.tvHomePermProgress);
        rowPermOverlay = view.findViewById(R.id.rowPermOverlay);
        rowPermNotif = view.findViewById(R.id.rowPermNotif);

        layoutHeroSurface = view.findViewById(R.id.layoutHeroSurface);
        tvHeroDesc = view.findViewById(R.id.tvHomeHeroDesc);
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

        cardTodayStudy = view.findViewById(R.id.cardHomeTodayStudy);
        treeViewToday = view.findViewById(R.id.treeViewHomeToday);
        tvTodayGardenBadge = view.findViewById(R.id.tvHomeTodayGardenBadge);
        tvTodaySubtitle = view.findViewById(R.id.tvHomeTodaySubtitle);
        btnTodayAction = view.findViewById(R.id.btnHomeTodayAction);

        layoutRecentSection = view.findViewById(R.id.layoutHomeRecentSection);
        containerRecentItems = view.findViewById(R.id.containerHomeRecentItems);
        cardOnboarding = view.findViewById(R.id.cardHomeOnboarding);
    }

    private void bindEvents() {
        if (layoutGardenPill != null) {
            layoutGardenPill.setOnClickListener(v ->
                    startActivity(new Intent(requireContext(), StudyGardenActivity.class)));
        }
        tvTierBadge.setOnClickListener(v ->
                startActivity(new Intent(requireContext(), ProUpgradeActivity.class)));

        btnSwapLang.setOnClickListener(v -> {
            btnSwapLang.animate().rotationBy(180f).setDuration(200L).start();
            swapLanguages();
        });

        btnPrepareModel.setOnClickListener(v -> prepareSelectedLanguageModel());

        // Quick Translate trigger & collapsible workspace
        cardQuickTranslateTrigger.setOnClickListener(v -> expandQuickTranslate(true));
        btnQuickPasteTrigger.setOnClickListener(v -> {
            CharSequence clip = readClipboard(requireContext());
            if (clip == null || clip.toString().trim().isEmpty()) {
                Toast.makeText(requireContext(), "Bộ nhớ tạm đang trống.", Toast.LENGTH_SHORT).show();
                expandQuickTranslate(true);
                return;
            }
            String pasted = clip.toString().trim();
            expandQuickTranslate(false);
            etInlineInput.setText(pasted);
            etInlineInput.setSelection(pasted.length());
            runInlineTranslationNow(pasted, true);
        });
        btnInlineCollapse.setOnClickListener(v -> collapseQuickTranslate());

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

        View btnInlineMic = getView() != null ? getView().findViewById(R.id.btnInlineMic) : null;
        if (btnInlineMic != null) {
            btnInlineMic.setOnClickListener(v -> startInlineVoiceInput());
        }
        View btnInlineCamera = getView() != null ? getView().findViewById(R.id.btnInlineCamera) : null;
        if (btnInlineCamera != null) {
            btnInlineCamera.setOnClickListener(v -> showInlineImageSourcePicker());
        }

        btnInlineClear.setOnClickListener(v -> {
            cancelPendingCallbacks();
            inlineTranslationSeq++;
            etInlineInput.setText("");
            lastSourceText = "";
            lastTranslatedText = "";
            singleLookupCandidate = null;
            progressInlineTranslate.setVisibility(View.GONE);
            layoutInlineResult.setVisibility(View.GONE);
            btnDeepLookup.setVisibility(View.GONE);
            tvInlineWordTapHint.setVisibility(View.GONE);
            scrollInlineWords.setVisibility(View.GONE);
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
                speakText(text, prefsManager.getSourceLang(), "home_src_tts");
            }
        });

        btnInlineSpeakTarget.setOnClickListener(v -> {
            if (!lastTranslatedText.isEmpty()) {
                speakText(lastTranslatedText, prefsManager.getTargetLang(), "home_dst_tts");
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

        btnDeepLookup.setOnClickListener(v -> {
            if (singleLookupCandidate != null && !singleLookupCandidate.isEmpty()) {
                openWordLookupSheet(singleLookupCandidate, null);
            }
        });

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

        // Retention actions
        treeViewToday.setOnClickListener(v -> {
            treeViewToday.playWaterBurst();
            startActivity(new Intent(requireContext(), StudyGardenActivity.class));
        });
        cardTodayStudy.setOnClickListener(v -> {
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).navigateToTab(R.id.nav_study);
            }
        });
        btnTodayAction.setOnClickListener(v -> handleTodayStudyAction());

        View btnSeeAllHistory = getView() != null ? getView().findViewById(R.id.btnHomeSeeAllHistory) : null;
        if (btnSeeAllHistory != null) {
            btnSeeAllHistory.setOnClickListener(v ->
                    startActivity(new Intent(requireContext(), HistoryActivity.class)));
        }
    }

    private void observeHomeStreams() {
        DictionaryModule module = DictionaryModule.getInstance(requireContext());
        module.getVocabRepository().observeDecksWithCount().observe(getViewLifecycleOwner(), decks -> {
            currentDecks.clear();
            if (decks != null) {
                currentDecks.addAll(decks);
            }
        });

        module.getTranslationHistoryRepository()
                .observeRecentHistory(RECENT_HISTORY_LIMIT)
                .observe(getViewLifecycleOwner(), this::renderRecentHistorySection);
    }

    private void refreshAllHomeState() {
        refreshGardenPill();
        refreshTierAndSelections();
        refreshPermissionsChecklist();
        refreshSubtitleCountBadge();
        updateOverlayStatusUi();
        refreshTodayStudyCard();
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

    private void refreshTodayStudyCard() {
        if (!isAdded() || cardTodayStudy == null) {
            return;
        }
        StudyGardenManager garden = StudyGardenManager.getInstance(requireContext());
        TreeSpecies active = garden.getActiveSpecies();
        GrowthStage stage = garden.getSpeciesStage(active);
        int pct = garden.getSpeciesProgressPercent(active);
        treeViewToday.setTreeState(active, stage, false);
        tvTodayGardenBadge.setText(getString(R.string.home_today_garden_fmt, active.getDisplayName(), pct));

        String userId = AnkiDataBridge.resolveCurrentUserId(requireContext());
        AnkiDataBridge.loadDeckTreeWithStats(requireContext(), userId, new AnkiDataBridge.DeckTreeCallback() {
            @Override
            public void onLoaded(@NonNull AnkiDataBridge.DeckTreeSnapshot snapshot) {
                if (!isAdded() || tvTodaySubtitle == null || btnTodayAction == null) {
                    return;
                }
                int ready = 0;
                int total = 0;
                for (Deck root : snapshot.rootDecks) {
                    DeckStudyStats stats = snapshot.statsMap.get(root.getId());
                    if (stats != null) {
                        ready += stats.getNewCount() + stats.getRelearningDueCount() + stats.getReviewDueCount();
                        total += stats.getTotalCount();
                    }
                }
                cachedReadyCardsCount = ready;
                cachedTotalCardsCount = total;
                cachedStudyDeckIds.clear();
                for (Deck deck : snapshot.orderedDecks) {
                    if (deck != null && deck.getId() != null && !deck.getId().trim().isEmpty()) {
                        cachedStudyDeckIds.add(deck.getId().trim());
                    }
                }

                int todayDone = garden.getTodayReviewedCards();
                int dailyGoal = garden.getDailyGoalCards();
                if (cachedStudyDeckIds.isEmpty() || cachedTotalCardsCount == 0) {
                    tvTodaySubtitle.setText(R.string.home_today_empty);
                    btnTodayAction.setText(R.string.home_today_btn_dict);
                } else if (cachedReadyCardsCount > 0) {
                    tvTodaySubtitle.setText(getString(
                            R.string.home_today_due_fmt, cachedReadyCardsCount, todayDone, dailyGoal));
                    btnTodayAction.setText(R.string.home_today_btn_study);
                } else {
                    tvTodaySubtitle.setText(getString(R.string.home_today_done_fmt, todayDone, dailyGoal));
                    btnTodayAction.setText(R.string.home_today_btn_garden);
                }
            }

            @Override
            public void onError(@NonNull Exception e) {
            }
        });
    }

    private void handleTodayStudyAction() {
        if (!isAdded()) {
            return;
        }
        if (cachedStudyDeckIds.isEmpty() || cachedTotalCardsCount == 0) {
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).navigateToTab(R.id.nav_dictionary);
            }
            return;
        }
        if (cachedReadyCardsCount > 0) {
            Intent intent = new Intent(requireContext(), FlashcardSessionActivity.class);
            intent.putExtra(FlashcardSessionActivity.EXTRA_QUICK_STUDY_ALL, true);
            intent.putStringArrayListExtra(FlashcardSessionActivity.EXTRA_ORDERED_DECK_IDS, cachedStudyDeckIds);
            intent.putExtra(FlashcardSessionActivity.EXTRA_DECK_NAME, "Học nhanh");
            startActivity(intent);
            return;
        }
        startActivity(new Intent(requireContext(), StudyGardenActivity.class));
    }

    private void renderRecentHistorySection(@Nullable List<TranslationHistoryEntity> items) {
        if (!isAdded() || layoutRecentSection == null || cardOnboarding == null || containerRecentItems == null) {
            return;
        }
        if (items == null || items.isEmpty()) {
            layoutRecentSection.setVisibility(View.GONE);
            cardOnboarding.setVisibility(View.VISIBLE);
            return;
        }

        cardOnboarding.setVisibility(View.GONE);
        layoutRecentSection.setVisibility(View.VISIBLE);
        containerRecentItems.removeAllViews();

        LayoutInflater inflater = LayoutInflater.from(requireContext());
        SimpleDateFormat timeFormat = new SimpleDateFormat("dd/MM HH:mm", Locale.getDefault());
        int count = Math.min(items.size(), RECENT_HISTORY_LIMIT);
        for (int i = 0; i < count; i++) {
            TranslationHistoryEntity entity = items.get(i);
            View row = inflater.inflate(R.layout.home_item_recent_translation, containerRecentItems, false);
            TextView tvLang = row.findViewById(R.id.tvHomeRecentLangPair);
            TextView tvTime = row.findViewById(R.id.tvHomeRecentTime);
            TextView tvSource = row.findViewById(R.id.tvHomeRecentSource);
            TextView tvTranslated = row.findViewById(R.id.tvHomeRecentTranslated);
            View btnSaveWord = row.findViewById(R.id.btnHomeRecentSaveWord);

            tvLang.setText(LanguageCatalog.formatPair(entity.getSourceLang(), entity.getTargetLang()));
            tvTime.setText(timeFormat.format(new Date(entity.getCreatedAt())));
            tvSource.setText(entity.getSourceText());
            tvTranslated.setText(entity.getTranslatedText());

            row.setOnClickListener(v -> {
                expandQuickTranslate(false);
                etInlineInput.setText(entity.getSourceText());
                etInlineInput.setSelection(entity.getSourceText().length());
                runInlineTranslationNow(entity.getSourceText(), false);
            });
            btnSaveWord.setOnClickListener(v -> QuickSaveWordDialogView.showInDialog(
                    requireContext(),
                    entity.getSourceText(),
                    entity.getSourceLang(),
                    entity.getTargetLang(),
                    () -> {
                        if (isAdded()) {
                            refreshGardenPill();
                            refreshTodayStudyCard();
                        }
                    }
            ));
            containerRecentItems.addView(row);
        }
    }

    private void expandQuickTranslate(boolean requestFocusAndKeyboard) {
        cardQuickTranslateTrigger.setVisibility(View.GONE);
        cardInlineTranslator.setVisibility(View.VISIBLE);
        if (requestFocusAndKeyboard) {
            etInlineInput.requestFocus();
            WindowInsetsControllerCompat controller = ViewCompat.getWindowInsetsController(etInlineInput);
            if (controller != null) {
                controller.show(WindowInsetsCompat.Type.ime());
            }
        }
    }

    private void collapseQuickTranslate() {
        WindowInsetsControllerCompat controller = ViewCompat.getWindowInsetsController(etInlineInput);
        if (controller != null) {
            controller.hide(WindowInsetsCompat.Type.ime());
        }
        etInlineInput.clearFocus();
        if (tvQuickTriggerSubtitle != null) {
            String draft = etInlineInput.getText() != null ? etInlineInput.getText().toString().trim() : "";
            if (draft.isEmpty()) {
                tvQuickTriggerSubtitle.setText(R.string.home_inline_collapsed_hint);
            } else {
                tvQuickTriggerSubtitle.setText(draft);
            }
        }
        cardInlineTranslator.setVisibility(View.GONE);
        cardQuickTranslateTrigger.setVisibility(View.VISIBLE);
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
            btnDeepLookup.setVisibility(View.GONE);
            tvInlineWordTapHint.setVisibility(View.GONE);
            scrollInlineWords.setVisibility(View.GONE);
            lastSourceText = "";
            lastTranslatedText = "";
            singleLookupCandidate = null;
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
        singleLookupCandidate = null;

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
        if (words.isEmpty() && !sentence.contains(" ") && WordTokenizer.isValidLookupWord(sentence)) {
            words.add(sentence);
        }

        if (words.size() == 1 && !sentence.contains(" ")) {
            singleLookupCandidate = words.get(0);
            btnDeepLookup.setVisibility(View.VISIBLE);
        } else {
            btnDeepLookup.setVisibility(View.GONE);
        }

        if (words.isEmpty()) {
            tvInlineWordTapHint.setVisibility(View.GONE);
            scrollInlineWords.setVisibility(View.GONE);
            return;
        }

        tvInlineWordTapHint.setVisibility(View.VISIBLE);
        scrollInlineWords.setVisibility(View.VISIBLE);
        for (String word : words) {
            Chip chip = new Chip(requireContext());
            chip.setText(word);
            chip.setCheckable(false);
            chip.setClickable(true);
            chip.setEnsureMinTouchTargetSize(false);
            chip.setOnClickListener(v -> openWordLookupSheet(word, sentence));
            chipGroupInlineWords.addView(chip);
        }
    }

    private void openWordLookupSheet(@NonNull String word, @Nullable String contextSentence) {
        if (!isAdded() || wordSheet != null) {
            return;
        }
        WindowInsetsControllerCompat controller = ViewCompat.getWindowInsetsController(etInlineInput);
        if (controller != null) {
            controller.hide(WindowInsetsCompat.Type.ime());
        }
        etInlineInput.clearFocus();
        wordSheet = new DictionaryWordSheet(
                requireContext(),
                new ArrayList<>(currentDecks),
                null,
                word,
                contextSentence,
                value -> speakText(value, prefsManager.getSourceLang(), "home_word_tts"),
                (result, message) -> {
                    if (!isAdded() || getView() == null) {
                        return;
                    }
                    refreshGardenPill();
                    refreshTodayStudyCard();
                    Snackbar.make(requireView(), message, Snackbar.LENGTH_LONG)
                            .setAction(R.string.dict_view_word, v -> openVocabDetail(result.getNoteId()))
                            .show();
                },
                this::openVocabDetail
        );
        wordSheet.setOnDismissListener(dialog -> wordSheet = null);
        wordSheet.show(true);
    }

    private void openVocabDetail(@NonNull String noteId) {
        if (!isAdded()) {
            return;
        }
        Intent intent = new Intent(requireContext(), VocabDetailActivity.class);
        intent.putExtra(VocabDetailActivity.EXTRA_NOTE_ID, noteId);
        startActivity(intent);
    }

    private void speakText(@NonNull String text, @NonNull String langCode, @NonNull String utteranceId) {
        if (!TtsLocaleHelper.speak(textToSpeech, ttsReady, text, langCode, utteranceId)) {
            Toast.makeText(requireContext(), R.string.dict_tts_wait, Toast.LENGTH_SHORT).show();
        }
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
                String chosenCode = LanguageCatalog.CODES[position];
                if (!subscriptionManager.isLanguageAllowed(chosenCode)) {
                    promptUpgradeForProLanguage(LanguageCatalog.LABELS[position]);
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
                        spinnerTargetLang.setSelection(LanguageCatalog.indexOf(swappedTarget), false);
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
                        spinnerSourceLang.setSelection(LanguageCatalog.indexOf(swappedSource), false);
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
        updateOverlayStatusUi();
        String currentInput = etInlineInput != null && etInlineInput.getText() != null
                ? etInlineInput.getText().toString().trim()
                : "";
        if (!currentInput.isEmpty() && cardInlineTranslator.getVisibility() == View.VISIBLE) {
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
        for (int i = 0; i < LanguageCatalog.CODES.length; i++) {
            boolean allowed = SubscriptionManager.isLanguageAllowedForTier(isPro, LanguageCatalog.CODES[i]);
            labels.add(allowed ? LanguageCatalog.LABELS[i] : LanguageCatalog.LABELS[i] + " · PRO");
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
        spinnerSourceLang.setSelection(LanguageCatalog.indexOf(source), false);
        spinnerTargetLang.setSelection(LanguageCatalog.indexOf(target), false);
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
            offlineModelsReady = downloaded;
            String pairLabel = LanguageCatalog.formatPair(source, target);
            if (downloaded) {
                layoutOfflineModelBanner.setVisibility(View.GONE);
                layoutOfflineReadyStrip.setVisibility(View.VISIBLE);
                tvOfflineReadyStatus.setText(getString(R.string.home_model_ready_fmt, pairLabel));
            } else {
                layoutOfflineReadyStrip.setVisibility(View.GONE);
                layoutOfflineModelBanner.setVisibility(View.VISIBLE);
                tvModelStatus.setTextColor(requireContext().getColor(R.color.text_secondary));
                tvModelStatus.setText(getString(R.string.home_model_needed_fmt, pairLabel));
                btnPrepareModel.setVisibility(View.VISIBLE);
                btnPrepareModel.setEnabled(true);
            }
            updateHeaderSubtitle();
        });
    }

    private void updateHeaderSubtitle() {
        if (!isAdded() || tvHeaderSubtitle == null) {
            return;
        }
        if (isProjectionActive) {
            tvHeaderSubtitle.setText(isSubtitleModeActive
                    ? R.string.home_status_subtitle
                    : R.string.home_status_running);
        } else if (offlineModelsReady) {
            String pair = LanguageCatalog.formatPair(prefsManager.getSourceLang(), prefsManager.getTargetLang());
            tvHeaderSubtitle.setText(getString(R.string.home_model_ready_fmt, pair));
        } else {
            tvHeaderSubtitle.setText(R.string.home_subtitle_ready);
        }
    }

    private void swapLanguages() {
        String oldSource = prefsManager.getSourceLang();
        String oldTarget = prefsManager.getTargetLang();
        prefsManager.setSourceLang(oldTarget);
        prefsManager.setTargetLang(oldSource);
        restoreSpinnerSelectionFromPrefs();

        if (!lastTranslatedText.isEmpty() && etInlineInput != null && cardInlineTranslator.getVisibility() == View.VISIBLE) {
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
        String pairLabel = LanguageCatalog.formatPair(source, target);

        layoutOfflineReadyStrip.setVisibility(View.GONE);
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
                offlineModelsReady = true;
                btnPrepareModel.setEnabled(true);
                progressModelDownload.setVisibility(View.GONE);
                layoutOfflineModelBanner.setVisibility(View.GONE);
                layoutOfflineReadyStrip.setVisibility(View.VISIBLE);
                tvOfflineReadyStatus.setText(getString(R.string.home_model_ready_fmt, pairLabel));
                updateHeaderSubtitle();
                Toast.makeText(requireContext(), "Đã tải gói " + pairLabel + ".", Toast.LENGTH_SHORT).show();

                String currentInput = etInlineInput.getText() != null
                        ? etInlineInput.getText().toString().trim()
                        : "";
                if (!currentInput.isEmpty() && cardInlineTranslator.getVisibility() == View.VISIBLE) {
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

        int missingCount = (hasOverlay ? 0 : 1) + (hasNotif ? 0 : 1);
        rowPermOverlay.setVisibility(hasOverlay ? View.GONE : View.VISIBLE);
        rowPermNotif.setVisibility(hasNotif ? View.GONE : View.VISIBLE);
        if (tvPermProgress != null && missingCount > 0) {
            tvPermProgress.setText(getString(R.string.home_perm_progress_fmt, missingCount));
        }
        cardMissingPermissions.setVisibility(missingCount == 0 ? View.GONE : View.VISIBLE);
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
        if (tvOverlayStatus == null || btnToggleOverlay == null || !isAdded()) {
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

        float density = getResources().getDisplayMetrics().density;
        LinearLayout.LayoutParams toggleLp = (LinearLayout.LayoutParams) btnToggleOverlay.getLayoutParams();
        if (isProjectionActive) {
            layoutHeroSurface.setBackgroundResource(R.drawable.home_bg_hero_active);
            String pair = LanguageCatalog.formatPair(prefsManager.getSourceLang(), prefsManager.getTargetLang());
            tvHeroDesc.setText(getString(R.string.home_overlay_hero_desc_active, pair));
            viewStatusDot.setBackgroundResource(R.drawable.pro_status_dot_active);
            if (isSubtitleModeActive) {
                tvOverlayStatus.setText(R.string.home_status_subtitle);
            } else {
                tvOverlayStatus.setText(isAutoTranslating ? R.string.home_status_auto : R.string.home_status_running);
            }

            btnCaptureNow.setVisibility(View.VISIBLE);
            toggleLp.width = ViewGroup.LayoutParams.WRAP_CONTENT;
            btnToggleOverlay.setLayoutParams(toggleLp);
            btnToggleOverlay.setPadding(Math.round(18f * density), 0, Math.round(18f * density), 0);
            btnToggleOverlay.setText(R.string.home_btn_stop_overlay);
            btnToggleOverlay.setIcon(null);
            btnToggleOverlay.setTextColor(0xFFFFFFFF);
            btnToggleOverlay.setBackgroundTintList(ColorStateList.valueOf(0x29FFFFFF));
            btnToggleOverlay.setStrokeColor(ColorStateList.valueOf(0x88FFFFFF));
            btnToggleOverlay.setStrokeWidth(Math.round(1f * density));
        } else {
            layoutHeroSurface.setBackgroundResource(R.drawable.home_bg_hero_idle);
            tvHeroDesc.setText(R.string.home_overlay_hero_desc_idle);
            viewStatusDot.setBackgroundResource(R.drawable.pro_status_dot_idle);
            tvOverlayStatus.setText(R.string.home_status_stopped);

            btnCaptureNow.setVisibility(View.GONE);
            toggleLp.width = ViewGroup.LayoutParams.MATCH_PARENT;
            btnToggleOverlay.setLayoutParams(toggleLp);
            btnToggleOverlay.setText(R.string.home_btn_start_overlay);
            btnToggleOverlay.setIconResource(R.drawable.ic_fullscreen);
            btnToggleOverlay.setIconTint(ColorStateList.valueOf(0xFF312E81));
            btnToggleOverlay.setTextColor(0xFF312E81);
            btnToggleOverlay.setBackgroundTintList(ColorStateList.valueOf(0xFFFFFFFF));
            btnToggleOverlay.setStrokeWidth(0);
        }
        updateHeaderSubtitle();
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

    private void startInlineVoiceInput() {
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
            inlineVoiceLauncher.launch(intent);
        } catch (RuntimeException e) {
            Toast.makeText(requireContext(), R.string.dict_voice_unavailable, Toast.LENGTH_SHORT).show();
        }
    }

    private void showInlineImageSourcePicker() {
        if (!isAdded()) {
            return;
        }
        String[] options = {
                getString(R.string.dict_input_camera),
                getString(R.string.dict_input_gallery)
        };
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.dict_ocr_source_title)
                .setItems(options, (d, which) -> {
                    if (which == 0) {
                        if (!PermissionHelper.hasCameraPermission(requireContext())) {
                            inlineCameraPermLauncher.launch(Manifest.permission.CAMERA);
                        } else {
                            launchInlineCameraCapture();
                        }
                    } else {
                        try {
                            inlinePickImageLauncher.launch(new PickVisualMediaRequest.Builder()
                                    .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE)
                                    .build());
                        } catch (RuntimeException e) {
                            Toast.makeText(requireContext(), R.string.dict_camera_unavailable, Toast.LENGTH_SHORT).show();
                        }
                    }
                })
                .setNegativeButton(R.string.common_cancel, null)
                .show();
    }

    private void launchInlineCameraCapture() {
        if (!isAdded()) {
            return;
        }
        try {
            if (pendingCaptureTarget != null) {
                OcrCaptureHelper.deleteQuietly(pendingCaptureTarget.file);
            }
            pendingCaptureTarget = OcrCaptureHelper.createTempCaptureTarget(requireContext());
            inlineTakePictureLauncher.launch(pendingCaptureTarget.uri);
        } catch (Exception e) {
            if (pendingCaptureTarget != null) {
                OcrCaptureHelper.deleteQuietly(pendingCaptureTarget.file);
                pendingCaptureTarget = null;
            }
            Toast.makeText(requireContext(), R.string.dict_camera_unavailable, Toast.LENGTH_SHORT).show();
        }
    }

    private void scanInlineImageUri(@NonNull Uri uri, @Nullable java.io.File tempFileToDelete) {
        if (!isAdded()) {
            OcrCaptureHelper.deleteQuietly(tempFileToDelete);
            return;
        }
        if (ocrManager == null) {
            ocrManager = new MlKitOcrManager();
        }
        if (ocrProgressDialog != null) {
            ocrProgressDialog.dismiss();
        }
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

        ocrManager.recognizeFromUri(requireContext(), uri, prefsManager.getSourceLang(),
                new MlKitOcrManager.OcrCallback() {
                    @Override
                    public void onSuccess(@NonNull List<MlKitOcrManager.OcrBlock> blocks,
                                          @NonNull String fullText) {
                        OcrCaptureHelper.deleteQuietly(tempFileToDelete);
                        if (!isAdded()) {
                            return;
                        }
                        if (ocrProgressDialog != null) {
                            ocrProgressDialog.dismiss();
                            ocrProgressDialog = null;
                        }
                        String cleaned = fullText.trim();
                        if (cleaned.isEmpty()) {
                            Toast.makeText(requireContext(), R.string.dict_ocr_empty, Toast.LENGTH_SHORT).show();
                            return;
                        }
                        expandQuickTranslate(false);
                        etInlineInput.setText(cleaned);
                        etInlineInput.setSelection(cleaned.length());
                        runInlineTranslationNow(cleaned, true);
                    }

                    @Override
                    public void onError(@NonNull Exception e) {
                        OcrCaptureHelper.deleteQuietly(tempFileToDelete);
                        if (!isAdded()) {
                            return;
                        }
                        if (ocrProgressDialog != null) {
                            ocrProgressDialog.dismiss();
                            ocrProgressDialog = null;
                        }
                        Toast.makeText(requireContext(),
                                getString(R.string.dict_ocr_error, e.getMessage() != null ? e.getMessage() : "OCR"),
                                Toast.LENGTH_SHORT).show();
                    }
                });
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
}
