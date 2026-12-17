package com.dack.screentranslate.feature_pro_ml.home;

import android.Manifest;
import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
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
import com.dack.screentranslate.common.utils.PermissionHelper;
import com.dack.screentranslate.common.utils.PrefsManager;
import com.dack.screentranslate.common.utils.WindowInsetsHelper;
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
 * Tab Trang chủ chi tiết (TV2 + điều khiển Overlay TV1):
 * - Thẻ Hero đổi màu động theo trạng thái dịch màn hình + dịch văn bản nhanh / dịch thử.
 * - Bảng trạng thái quyền hệ thống (Overlay + Notification) cho phép cấp quyền 1 chạm.
 * - Chọn cặp ngôn ngữ, preset 1 chạm, nút xoay đảo ngôn ngữ, tự động kiểm tra & tải gói ML Kit offline.
 * - Cấu hình Auto-Translate kèm tốc độ quét khung hình (1.0s / 1.5s / 3.0s).
 */
public class HomeFragment extends Fragment {

    private static final String[] LANG_CODES = {"en", "vi", "ja", "ko", "zh", "fr", "de", "es"};
    private static final String[] LANG_LABELS = {
            "Tiếng Anh", "Tiếng Việt", "Tiếng Nhật", "Tiếng Hàn",
            "Tiếng Trung", "Tiếng Pháp", "Tiếng Đức", "Tây Ban Nha"
    };

    private static final String[][] LANG_PRESETS = {
            {"en", "vi", "Anh → Việt"},
            {"vi", "en", "Việt → Anh"},
            {"ja", "vi", "Nhật → Việt"},
            {"ko", "vi", "Hàn → Việt"},
            {"zh", "vi", "Trung → Việt"}
    };

    private PrefsManager prefsManager;
    private SubscriptionManager subscriptionManager;
    private MlKitTranslateManager translateManager;

    private TextView tvTierBadge;
    private View layoutHero;
    private View viewStatusDot;
    private TextView tvOverlayStatus;
    private TextView tvActiveLangPill;
    private TextView tvHeroDesc;
    private Button btnToggleOverlay;
    private Button btnQuickText;
    private Button btnCaptureNow;

    private TextView tvPermOverlayBadge;
    private TextView tvPermNotifBadge;

    private Spinner spinnerSourceLang;
    private Spinner spinnerTargetLang;
    private ImageButton btnSwapLang;
    private ChipGroup chipGroupLangPresets;
    private Button btnPrepareModel;
    private ProgressBar progressModelDownload;
    private TextView tvModelStatus;

    private MaterialSwitch switchAutoTranslate;
    private Chip chipSpeedFast;
    private Chip chipSpeedBalanced;
    private Chip chipSpeedEco;

    private TextView tvSubCountBadge;
    private Button btnStartSubtitle;
    private Button btnOpenTranscript;

    private boolean suppressSpinnerEvents = false;
    private boolean suppressSwitchEvents = false;

    @Nullable
    private ScreenTranslateService boundService;
    private boolean isBound = false;
    private boolean isProjectionActive = false;
    private boolean isAutoTranslating = false;
    private boolean isSubtitleModeActive = false;
    private boolean pendingOpenSubtitleOnStart = false;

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
                    // Lớp TranslationOverlayView tự hiển thị kết quả đè lên màn hình
                }

                @Override
                public void onFrameSkippedUnchanged(float diffRatio) {
                    // Khung hình chưa đổi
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
                isBound = true;
                boundService.addListener(serviceListener);
                isProjectionActive = boundService.isProjectionActive();
                isAutoTranslating = boundService.isAutoTranslating();
                isSubtitleModeActive = boundService.isSubtitleModeActive();
                updateOverlayStatusUi();
            }
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            boundService = null;
            isBound = false;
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
                if (PermissionHelper.hasOverlayPermission(requireContext())) {
                    Toast.makeText(requireContext(), "Đã cấp quyền hiển thị nổi!", Toast.LENGTH_SHORT).show();
                } else {
                    Toast.makeText(requireContext(),
                            "Cần cấp quyền hiển thị trên ứng dụng khác để bật nút nổi.",
                            Toast.LENGTH_LONG).show();
                }
            });

    private final ActivityResultLauncher<String> notificationPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (isAdded()) {
                    refreshPermissionsChecklist();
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
                        requireContext().startService(autoIntent);
                    }
                    bindOverlayService();
                    if (openSubNow) {
                        Toast.makeText(requireContext(),
                                "Mở video hoặc game rồi khoanh vùng phụ đề cần dịch.",
                                Toast.LENGTH_SHORT).show();
                        requireActivity().moveTaskToBack(true);
                    } else {
                        Toast.makeText(requireContext(),
                                "Đã bật nút nổi dịch màn hình!",
                                Toast.LENGTH_SHORT).show();
                    }
                } else {
                    Toast.makeText(requireContext(),
                            "Bạn đã hủy cấp quyền chụp màn hình.",
                            Toast.LENGTH_SHORT).show();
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

        bindViews(view);
        setupLanguageSpinners();
        bindEvents(view);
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
        refreshTierAndSelections();
        refreshPermissionsChecklist();
        refreshSubtitleCountBadge();
        updateOverlayStatusUi();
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
        if (translateManager != null) {
            translateManager.close();
            translateManager = null;
        }
    }

    private void bindViews(@NonNull View view) {
        View topBar = view.findViewById(R.id.topBarHome);
        if (topBar != null) {
            WindowInsetsHelper.applyTopInset(topBar);
        }
        tvTierBadge = view.findViewById(R.id.tvHomeTierBadge);
        layoutHero = view.findViewById(R.id.layoutHomeHero);
        viewStatusDot = view.findViewById(R.id.viewHomeStatusDot);
        tvOverlayStatus = view.findViewById(R.id.tvHomeOverlayStatus);
        tvActiveLangPill = view.findViewById(R.id.tvHomeActiveLangPill);
        tvHeroDesc = view.findViewById(R.id.tvHomeHeroDesc);
        btnToggleOverlay = view.findViewById(R.id.btnToggleOverlay);
        btnQuickText = view.findViewById(R.id.btnHomeQuickText);
        btnCaptureNow = view.findViewById(R.id.btnHomeCaptureNow);

        tvSubCountBadge = view.findViewById(R.id.tvHomeSubCountBadge);
        btnStartSubtitle = view.findViewById(R.id.btnHomeStartSubtitle);
        btnOpenTranscript = view.findViewById(R.id.btnHomeOpenTranscript);

        tvPermOverlayBadge = view.findViewById(R.id.tvPermOverlayBadge);
        tvPermNotifBadge = view.findViewById(R.id.tvPermNotifBadge);

        spinnerSourceLang = view.findViewById(R.id.spinnerSourceLang);
        spinnerTargetLang = view.findViewById(R.id.spinnerTargetLang);
        btnSwapLang = view.findViewById(R.id.btnSwapLang);
        chipGroupLangPresets = view.findViewById(R.id.chipGroupLangPresets);
        btnPrepareModel = view.findViewById(R.id.btnPrepareModel);
        progressModelDownload = view.findViewById(R.id.progressModelDownload);
        tvModelStatus = view.findViewById(R.id.tvModelStatus);

        switchAutoTranslate = view.findViewById(R.id.switchAutoTranslate);
        chipSpeedFast = view.findViewById(R.id.chipSpeedFast);
        chipSpeedBalanced = view.findViewById(R.id.chipSpeedBalanced);
        chipSpeedEco = view.findViewById(R.id.chipSpeedEco);
    }

    private void bindEvents(@NonNull View root) {
        tvTierBadge.setOnClickListener(v ->
                startActivity(new Intent(requireContext(), ProUpgradeActivity.class)));

        btnStartSubtitle.setOnClickListener(v -> handleSubtitleButtonClick());
        btnOpenTranscript.setOnClickListener(v ->
                startActivity(new Intent(requireContext(), SubtitleTranscriptActivity.class)));

        if (btnQuickText != null) {
            btnQuickText.setOnClickListener(v -> {
                if (translateManager != null) {
                    QuickTextTranslateBottomSheet.show(requireContext(), translateManager);
                }
            });
        }

        root.findViewById(R.id.rowPermOverlay).setOnClickListener(v -> {
            if (!PermissionHelper.hasOverlayPermission(requireContext())) {
                overlayPermissionLauncher.launch(PermissionHelper.createOverlayPermissionIntent(requireContext()));
            }
        });

        root.findViewById(R.id.rowPermNotif).setOnClickListener(v -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                    && !PermissionHelper.hasNotificationPermission(requireContext())) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
            }
        });

        btnSwapLang.setOnClickListener(v -> {
            btnSwapLang.animate().rotationBy(180f).setDuration(220L).start();
            swapLanguages();
        });

        btnPrepareModel.setOnClickListener(v -> prepareSelectedLanguageModel());

        btnToggleOverlay.setOnClickListener(v -> {
            if (isProjectionActive) {
                stopOverlayService();
            } else {
                pendingOpenSubtitleOnStart = false;
                startOverlayFlow();
            }
        });

        btnCaptureNow.setOnClickListener(v -> {
            if (isProjectionActive) {
                requireContext().startService(
                        ScreenTranslateService.createCaptureOnceIntent(requireContext(), null));
                Toast.makeText(requireContext(), "Đang chụp & dịch toàn màn hình…", Toast.LENGTH_SHORT).show();
            }
        });

        switchAutoTranslate.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (suppressSwitchEvents) {
                return;
            }
            prefsManager.setAutoTranslateEnabled(isChecked);
            syncAutoTranslateToService(isChecked);
        });

        chipSpeedFast.setOnClickListener(v -> updateAutoInterval(1_000L));
        chipSpeedBalanced.setOnClickListener(v -> updateAutoInterval(1_500L));
        chipSpeedEco.setOnClickListener(v -> updateAutoInterval(3_000L));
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
            requireContext().startService(ScreenTranslateService.createStartAutoTranslateIntent(
                    requireContext(), null, prefsManager.getAutoIntervalMs()));
        } else {
            requireContext().startService(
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

                if (parent == spinnerSourceLang) {
                    prefsManager.setSourceLang(chosenCode);
                } else {
                    prefsManager.setTargetLang(chosenCode);
                }
                updateActiveLangPill();
                syncLanguagesToRunningService();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
                // No-op
            }
        };

        spinnerSourceLang.setOnItemSelectedListener(listener);
        spinnerTargetLang.setOnItemSelectedListener(listener);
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
            labels.add(allowed ? LANG_LABELS[i] : LANG_LABELS[i] + " (PRO)");
        }

        suppressSpinnerEvents = true;
        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                requireContext(), android.R.layout.simple_spinner_dropdown_item, labels);
        spinnerSourceLang.setAdapter(adapter);
        spinnerTargetLang.setAdapter(adapter);
        restoreSpinnerSelectionFromPrefs();
        suppressSpinnerEvents = false;

        renderLanguagePresetChips(isPro);

        suppressSwitchEvents = true;
        switchAutoTranslate.setChecked(prefsManager.isAutoTranslateEnabled());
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

    private void renderLanguagePresetChips(boolean isPro) {
        chipGroupLangPresets.removeAllViews();
        for (String[] preset : LANG_PRESETS) {
            String src = preset[0];
            String dst = preset[1];
            boolean allowed = SubscriptionManager.isLanguageAllowedForTier(isPro, src)
                    && SubscriptionManager.isLanguageAllowedForTier(isPro, dst);

            Chip chip = new Chip(requireContext());
            chip.setText(allowed ? preset[2] : preset[2] + " (PRO)");
            chip.setOnClickListener(v -> {
                if (!allowed) {
                    promptUpgradeForProLanguage(preset[2]);
                    return;
                }
                prefsManager.setSourceLang(src);
                prefsManager.setTargetLang(dst);
                restoreSpinnerSelectionFromPrefs();
                syncLanguagesToRunningService();
                Toast.makeText(requireContext(), "Đã chọn: " + preset[2], Toast.LENGTH_SHORT).show();
            });
            chipGroupLangPresets.addView(chip);
        }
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

        suppressSpinnerEvents = true;
        spinnerSourceLang.setSelection(indexOfLang(source), false);
        spinnerTargetLang.setSelection(indexOfLang(target), false);
        suppressSpinnerEvents = false;
        updateActiveLangPill();
    }

    private void updateActiveLangPill() {
        String pair = prefsManager.getSourceLang().toUpperCase(Locale.ROOT)
                + " → " + prefsManager.getTargetLang().toUpperCase(Locale.ROOT);
        tvActiveLangPill.setText(pair);
        checkOfflineModelReadiness();
    }

    private void checkOfflineModelReadiness() {
        if (translateManager == null || !isAdded()) {
            return;
        }
        String source = prefsManager.getSourceLang();
        String target = prefsManager.getTargetLang();
        translateManager.areModelsDownloaded(source, target, downloaded -> {
            if (!isAdded() || tvModelStatus == null || btnPrepareModel == null) {
                return;
            }
            if (progressModelDownload.getVisibility() == View.VISIBLE) {
                return;
            }
            String pairLabel = source.toUpperCase(Locale.ROOT) + " → " + target.toUpperCase(Locale.ROOT);
            tvModelStatus.setVisibility(View.VISIBLE);
            if (downloaded) {
                tvModelStatus.setTextColor(requireContext().getColor(R.color.status_success));
                tvModelStatus.setText("Gói ngoại tuyến " + pairLabel + " đã sẵn sàng trên máy.");
                btnPrepareModel.setText(R.string.home_btn_model_ready);
            } else {
                tvModelStatus.setTextColor(requireContext().getColor(R.color.text_secondary));
                tvModelStatus.setText("Cần tải gói ngôn ngữ " + pairLabel + " (~30 MB) cho lần đầu dùng offline.");
                btnPrepareModel.setText(R.string.home_btn_download_model);
            }
        });
    }

    private void swapLanguages() {
        String oldSource = prefsManager.getSourceLang();
        String oldTarget = prefsManager.getTargetLang();
        prefsManager.setSourceLang(oldTarget);
        prefsManager.setTargetLang(oldSource);
        restoreSpinnerSelectionFromPrefs();
        syncLanguagesToRunningService();
    }

    private void syncLanguagesToRunningService() {
        if (isProjectionActive && isAdded()) {
            Intent updateIntent = ScreenTranslateService.createUpdateLanguagesIntent(
                    requireContext(), prefsManager.getSourceLang(), prefsManager.getTargetLang());
            requireContext().startService(updateIntent);
        }
    }

    private void promptUpgradeForProLanguage(@NonNull String languageLabel) {
        Toast.makeText(requireContext(),
                languageLabel + " thuộc gói PRO. Nâng cấp qua VietQR để mở khóa ngay!",
                Toast.LENGTH_LONG).show();
        startActivity(new Intent(requireContext(), ProUpgradeActivity.class));
    }

    private void prepareSelectedLanguageModel() {
        String source = prefsManager.getSourceLang();
        String target = prefsManager.getTargetLang();
        btnPrepareModel.setEnabled(false);
        progressModelDownload.setVisibility(View.VISIBLE);
        tvModelStatus.setVisibility(View.VISIBLE);
        tvModelStatus.setTextColor(requireContext().getColor(R.color.text_secondary));
        tvModelStatus.setText("Đang kiểm tra / tải gói dịch offline "
                + source.toUpperCase(Locale.ROOT) + " → " + target.toUpperCase(Locale.ROOT) + "…");

        translateManager.prepareModel(source, target, false, new MlKitTranslateManager.ModelDownloadCallback() {
            @Override
            public void onReady() {
                if (!isAdded()) {
                    return;
                }
                btnPrepareModel.setEnabled(true);
                progressModelDownload.setVisibility(View.GONE);
                btnPrepareModel.setText(R.string.home_btn_model_ready);
                tvModelStatus.setTextColor(requireContext().getColor(R.color.status_success));
                tvModelStatus.setText("Gói ngoại tuyến "
                        + source.toUpperCase(Locale.ROOT) + " → " + target.toUpperCase(Locale.ROOT)
                        + " đã sẵn sàng trên máy.");
                Toast.makeText(requireContext(), "Gói ngôn ngữ đã sẵn sàng trên thiết bị!", Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onError(@NonNull Exception e) {
                if (!isAdded()) {
                    return;
                }
                btnPrepareModel.setEnabled(true);
                progressModelDownload.setVisibility(View.GONE);
                btnPrepareModel.setText(R.string.home_btn_download_model);
                tvModelStatus.setTextColor(requireContext().getColor(R.color.status_danger));
                tvModelStatus.setText("Chưa thể tải gói ngôn ngữ. Hãy kiểm tra kết nối mạng rồi thử lại.");
            }
        });
    }

    private void refreshPermissionsChecklist() {
        Context context = requireContext();
        boolean hasOverlay = PermissionHelper.hasOverlayPermission(context);
        boolean hasNotif = PermissionHelper.hasNotificationPermission(context);

        applyPermBadge(tvPermOverlayBadge, hasOverlay);
        applyPermBadge(tvPermNotifBadge, hasNotif);
    }

    private void applyPermBadge(@NonNull TextView badge, boolean granted) {
        if (granted) {
            badge.setText(R.string.home_perm_granted);
            badge.setTextColor(requireContext().getColor(R.color.status_success));
            badge.setBackgroundResource(R.drawable.bg_status_pill_success);
        } else {
            badge.setText(R.string.home_perm_missing);
            badge.setTextColor(requireContext().getColor(R.color.status_warning));
            badge.setBackgroundResource(R.drawable.bg_status_pill_warning);
        }
    }

    private void startOverlayFlow() {
        Context context = requireContext();
        if (!PermissionHelper.hasOverlayPermission(context)) {
            Toast.makeText(context,
                    "Hãy bật quyền 'Hiển thị trên các ứng dụng khác' trước khi bắt đầu.",
                    Toast.LENGTH_LONG).show();
            overlayPermissionLauncher.launch(PermissionHelper.createOverlayPermissionIntent(context));
            return;
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && !PermissionHelper.hasNotificationPermission(context)) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
        }

        Intent projectionIntent = PermissionHelper.createMediaProjectionIntent(context);
        if (projectionIntent == null) {
            Toast.makeText(context,
                    "Thiết bị không hỗ trợ chụp màn hình MediaProjection.",
                    Toast.LENGTH_LONG).show();
            return;
        }
        mediaProjectionLauncher.launch(projectionIntent);
    }

    private void handleSubtitleButtonClick() {
        if (isProjectionActive && isSubtitleModeActive) {
            requireContext().startService(
                    ScreenTranslateService.createStopSubtitleModeIntent(requireContext()));
            isSubtitleModeActive = false;
            updateOverlayStatusUi();
            return;
        }
        if (isProjectionActive) {
            requireContext().startService(
                    ScreenTranslateService.createOpenSubtitleSelectorIntent(requireContext()));
            requireActivity().moveTaskToBack(true);
            return;
        }
        pendingOpenSubtitleOnStart = true;
        startOverlayFlow();
    }

    private void refreshSubtitleCountBadge() {
        if (tvSubCountBadge != null && isAdded()) {
            int count = SubtitleSessionManager.getInstance().getEntryCount();
            tvSubCountBadge.setText(getString(R.string.home_sub_count_fmt, count));
        }
    }

    private void stopOverlayService() {
        requireContext().startService(ScreenTranslateService.createStopIntent(requireContext()));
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
        if (isProjectionActive) {
            layoutHero.setBackgroundResource(R.drawable.home_hero_active_gradient);
            viewStatusDot.setBackgroundResource(R.drawable.pro_status_dot_active);
            if (isSubtitleModeActive) {
                tvOverlayStatus.setText("Đang dịch phụ đề trực tiếp");
            } else {
                tvOverlayStatus.setText(isAutoTranslating ? R.string.home_status_auto : R.string.home_status_running);
            }
            tvHeroDesc.setText(R.string.home_hero_desc_running);
            btnToggleOverlay.setText(R.string.home_btn_stop_overlay);
            btnCaptureNow.setVisibility(View.VISIBLE);
            if (btnQuickText != null) {
                btnQuickText.setVisibility(View.GONE);
            }
        } else {
            layoutHero.setBackgroundResource(R.drawable.home_hero_gradient);
            viewStatusDot.setBackgroundResource(R.drawable.pro_status_dot_idle);
            tvOverlayStatus.setText(R.string.home_status_stopped);
            tvHeroDesc.setText(R.string.home_hero_desc_stopped);
            btnToggleOverlay.setText(R.string.home_btn_start_overlay);
            btnCaptureNow.setVisibility(View.GONE);
            if (btnQuickText != null) {
                btnQuickText.setVisibility(View.VISIBLE);
            }
        }
    }

    private void bindOverlayService() {
        if (isBound || !isAdded()) {
            return;
        }
        Intent intent = new Intent(requireContext(), ScreenTranslateService.class);
        requireContext().bindService(intent, serviceConnection, 0);
    }

    private void unbindOverlayService() {
        if (!isBound) {
            return;
        }
        if (boundService != null) {
            boundService.removeListener(serviceListener);
        }
        try {
            requireContext().unbindService(serviceConnection);
        } catch (IllegalArgumentException ignored) {
            // Đã unbind trước đó
        }
        boundService = null;
        isBound = false;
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
