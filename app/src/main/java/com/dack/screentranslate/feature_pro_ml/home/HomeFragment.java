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
import com.dack.screentranslate.feature_dictionary.ui.HistoryActivity;
import com.dack.screentranslate.feature_overlay.service.ScreenTranslateService;
import com.dack.screentranslate.feature_pro_ml.ml.MlKitTranslateManager;
import com.dack.screentranslate.feature_pro_ml.pro.ProUpgradeActivity;
import com.dack.screentranslate.feature_pro_ml.pro.SubscriptionManager;
import com.google.android.material.materialswitch.MaterialSwitch;

import java.util.ArrayList;
import java.util.List;

/**
 * Tab Trang chủ (TV2 + kết nối khởi chạy Overlay TV1).
 * Cho phép chọn cặp ngôn ngữ (kiểm tra quyền Free/Pro), tải trước model ML Kit,
 * bật/tắt dịch màn hình trực tiếp và chế độ Auto-Translate.
 */
public class HomeFragment extends Fragment {

    private static final String[] LANG_CODES = {"en", "vi", "ja", "ko", "zh", "fr", "de", "es"};
    private static final String[] LANG_NAMES = {
            "Tiếng Anh", "Tiếng Việt", "Tiếng Nhật", "Tiếng Hàn",
            "Tiếng Trung", "Tiếng Pháp", "Tiếng Đức", "Tiếng Tây Ban Nha"
    };

    private PrefsManager prefsManager;
    private SubscriptionManager subscriptionManager;
    private MlKitTranslateManager translateManager;

    private Button btnTierBadge;
    private TextView tvOverlayStatus;
    private Button btnToggleOverlay;
    private Spinner spinnerSourceLang;
    private Spinner spinnerTargetLang;
    private Button btnSwapLang;
    private Button btnPrepareModel;
    private TextView tvModelStatus;
    private MaterialSwitch switchAutoTranslate;

    private boolean suppressSpinnerEvents = false;
    private boolean suppressSwitchEvents = false;

    @Nullable
    private ScreenTranslateService boundService;
    private boolean isBound = false;
    private boolean isProjectionActive = false;
    private boolean isAutoTranslating = false;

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
                public void onTranslationResult(@NonNull ScreenTranslateService.TranslationResult result) {
                    // Overlay View trực tiếp hiển thị kết quả
                }

                @Override
                public void onFrameSkippedUnchanged(float diffRatio) {
                    // Bỏ qua khung hình không đổi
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
                updateOverlayStatusUi();
            }
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            boundService = null;
            isBound = false;
            isProjectionActive = false;
            isAutoTranslating = false;
            if (isAdded()) {
                updateOverlayStatusUi();
            }
        }
    };

    private final ActivityResultLauncher<Intent> overlayPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (isAdded() && PermissionHelper.hasOverlayPermission(requireContext())) {
                    continueStartOverlayFlow();
                } else if (isAdded()) {
                    Toast.makeText(requireContext(),
                            "Cần cấp quyền vẽ đè lên ứng dụng khác để hiển thị nút nổi.",
                            Toast.LENGTH_LONG).show();
                }
            });

    private final ActivityResultLauncher<String> notificationPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (isAdded()) {
                    // Dù từ chối thông báo vẫn tiếp tục xin MediaProjection
                    requestMediaProjection();
                }
            });

    private final ActivityResultLauncher<Intent> mediaProjectionLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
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
                            targetLang
                    );
                    if (prefsManager.isAutoTranslateEnabled()) {
                        Intent autoIntent = ScreenTranslateService.createStartAutoTranslateIntent(
                                requireContext(), null, prefsManager.getAutoIntervalMs());
                        requireContext().startService(autoIntent);
                    }
                    bindOverlayService();
                    Toast.makeText(requireContext(),
                            "Đã bật nút nổi dịch màn hình!",
                            Toast.LENGTH_SHORT).show();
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

        btnTierBadge = view.findViewById(R.id.btnHomeTierBadge);
        tvOverlayStatus = view.findViewById(R.id.tvHomeOverlayStatus);
        btnToggleOverlay = view.findViewById(R.id.btnToggleOverlay);
        spinnerSourceLang = view.findViewById(R.id.spinnerSourceLang);
        spinnerTargetLang = view.findViewById(R.id.spinnerTargetLang);
        btnSwapLang = view.findViewById(R.id.btnSwapLang);
        btnPrepareModel = view.findViewById(R.id.btnPrepareModel);
        tvModelStatus = view.findViewById(R.id.tvModelStatus);
        switchAutoTranslate = view.findViewById(R.id.switchAutoTranslate);

        setupLanguageSpinners();
        bindEvents(view);
        refreshTierAndSelections();
    }

    @Override
    public void onStart() {
        super.onStart();
        bindOverlayService();
    }

    @Override
    public void onResume() {
        super.onResume();
        refreshTierAndSelections();
        updateOverlayStatusUi();
    }

    @Override
    public void onStop() {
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

    private void bindEvents(@NonNull View root) {
        View.OnClickListener openProListener = v ->
                startActivity(new Intent(requireContext(), ProUpgradeActivity.class));
        btnTierBadge.setOnClickListener(openProListener);
        root.findViewById(R.id.btnHomeUpgradePro).setOnClickListener(openProListener);

        root.findViewById(R.id.btnOpenHistory).setOnClickListener(v ->
                startActivity(new Intent(requireContext(), HistoryActivity.class)));

        btnSwapLang.setOnClickListener(v -> swapLanguages());
        btnPrepareModel.setOnClickListener(v -> prepareSelectedLanguageModel());

        btnToggleOverlay.setOnClickListener(v -> {
            if (isProjectionActive) {
                stopOverlayService();
            } else {
                continueStartOverlayFlow();
            }
        });

        switchAutoTranslate.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (suppressSwitchEvents) {
                return;
            }
            prefsManager.setAutoTranslateEnabled(isChecked);
            if (isProjectionActive) {
                if (isChecked) {
                    requireContext().startService(
                            ScreenTranslateService.createStartAutoTranslateIntent(
                                    requireContext(), null, prefsManager.getAutoIntervalMs()));
                } else {
                    requireContext().startService(
                            ScreenTranslateService.createStopAutoTranslateIntent(requireContext()));
                }
            }
        });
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
                    Toast.makeText(requireContext(),
                            LANG_NAMES[position] + " chỉ dành cho gói PRO. Hãy nâng cấp để mở khóa!",
                            Toast.LENGTH_LONG).show();
                    restoreSpinnerSelectionFromPrefs();
                    startActivity(new Intent(requireContext(), ProUpgradeActivity.class));
                    return;
                }

                if (parent == spinnerSourceLang) {
                    prefsManager.setSourceLang(chosenCode);
                } else {
                    prefsManager.setTargetLang(chosenCode);
                }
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
        btnTierBadge.setText(isPro ? "PRO ★" : "FREE");

        List<String> labels = new ArrayList<>();
        for (int i = 0; i < LANG_CODES.length; i++) {
            boolean allowed = SubscriptionManager.isLanguageAllowedForTier(isPro, LANG_CODES[i]);
            labels.add(allowed ? LANG_NAMES[i] : LANG_NAMES[i] + " [PRO]");
        }

        suppressSpinnerEvents = true;
        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                requireContext(), android.R.layout.simple_spinner_dropdown_item, labels);
        spinnerSourceLang.setAdapter(adapter);
        spinnerTargetLang.setAdapter(adapter);
        restoreSpinnerSelectionFromPrefs();
        suppressSpinnerEvents = false;

        suppressSwitchEvents = true;
        switchAutoTranslate.setChecked(prefsManager.isAutoTranslateEnabled());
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

        suppressSpinnerEvents = true;
        spinnerSourceLang.setSelection(indexOfLang(source), false);
        spinnerTargetLang.setSelection(indexOfLang(target), false);
        suppressSpinnerEvents = false;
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

    private void prepareSelectedLanguageModel() {
        String source = prefsManager.getSourceLang();
        String target = prefsManager.getTargetLang();
        btnPrepareModel.setEnabled(false);
        tvModelStatus.setVisibility(View.VISIBLE);
        tvModelStatus.setText("Đang kiểm tra / tải gói dịch " + source + " → " + target + "...");

        translateManager.prepareModel(source, target, false, new MlKitTranslateManager.ModelDownloadCallback() {
            @Override
            public void onReady() {
                if (!isAdded()) {
                    return;
                }
                btnPrepareModel.setEnabled(true);
                tvModelStatus.setText("Đã sẵn sàng dịch offline: " + source + " → " + target);
                Toast.makeText(requireContext(), "Gói ngôn ngữ đã sẵn sàng!", Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onError(@NonNull Exception e) {
                if (!isAdded()) {
                    return;
                }
                btnPrepareModel.setEnabled(true);
                tvModelStatus.setText("Lỗi tải model: " + e.getMessage());
            }
        });
    }

    private void continueStartOverlayFlow() {
        Context context = requireContext();
        if (!PermissionHelper.hasOverlayPermission(context)) {
            Toast.makeText(context,
                    "Hãy bật quyền 'Hiển thị trên các ứng dụng khác' cho Screen Translate.",
                    Toast.LENGTH_LONG).show();
            overlayPermissionLauncher.launch(PermissionHelper.createOverlayPermissionIntent(context));
            return;
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && !PermissionHelper.hasNotificationPermission(context)) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
            return;
        }

        requestMediaProjection();
    }

    private void requestMediaProjection() {
        Intent projectionIntent = PermissionHelper.createMediaProjectionIntent(requireContext());
        if (projectionIntent == null) {
            Toast.makeText(requireContext(),
                    "Thiết bị không hỗ trợ chụp màn hình MediaProjection.",
                    Toast.LENGTH_LONG).show();
            return;
        }
        mediaProjectionLauncher.launch(projectionIntent);
    }

    private void stopOverlayService() {
        requireContext().startService(ScreenTranslateService.createStopIntent(requireContext()));
        isProjectionActive = false;
        isAutoTranslating = false;
        updateOverlayStatusUi();
    }

    private void updateOverlayStatusUi() {
        if (tvOverlayStatus == null || btnToggleOverlay == null) {
            return;
        }
        if (isProjectionActive && isAutoTranslating) {
            tvOverlayStatus.setText(R.string.home_status_auto);
            btnToggleOverlay.setText(R.string.home_btn_stop_overlay);
        } else if (isProjectionActive) {
            tvOverlayStatus.setText(R.string.home_status_running);
            btnToggleOverlay.setText(R.string.home_btn_stop_overlay);
        } else {
            tvOverlayStatus.setText(R.string.home_status_stopped);
            btnToggleOverlay.setText(R.string.home_btn_start_overlay);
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
