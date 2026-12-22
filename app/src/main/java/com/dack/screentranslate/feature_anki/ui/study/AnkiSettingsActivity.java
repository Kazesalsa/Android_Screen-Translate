package com.dack.screentranslate.feature_anki.ui.study;

import android.Manifest;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.widget.Button;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.work.WorkInfo;
import androidx.work.WorkManager;

import com.dack.screentranslate.R;
import com.dack.screentranslate.common.model.User;
import com.dack.screentranslate.common.model.enums.Difficulty;
import com.dack.screentranslate.common.utils.DataCallback;
import com.dack.screentranslate.common.utils.PrefsManager;
import com.dack.screentranslate.common.utils.WindowInsetsHelper;
import com.dack.screentranslate.feature_anki.AnkiBackendFacade;
import com.dack.screentranslate.feature_anki.srs.SrsConfig;
import com.dack.screentranslate.feature_anki.srs.SrsScheduler;
import com.dack.screentranslate.feature_anki.ui.AnkiDataBridge;
import com.dack.screentranslate.feature_anki.ui.AnkiUiMotion;
import com.dack.screentranslate.feature_anki.worker.StudyReminderWorker;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.slider.Slider;
import com.google.android.material.switchmaterial.SwitchMaterial;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.util.List;
import java.util.UUID;

public class AnkiSettingsActivity extends AppCompatActivity {

    private static final int PENDING_NONE = 0;
    private static final int PENDING_ENABLE_PERIODIC = 1;
    private static final int PENDING_TEST_IMMEDIATE = 2;

    private TextInputLayout tilDailyNew;
    private TextInputEditText etDailyNew;
    private TextInputLayout tilDailyReview;
    private TextInputEditText etDailyReview;
    private Button btnSaveLimits;

    private TextView tvSrsPresetBadge;
    private MaterialButtonToggleGroup toggleSrsPreset;
    private TextView tvSrsPresetDesc;
    private TextView tvSrsPreviewSchedule;
    private TextView tvSrsPreviewMeta;
    private TextView tvSrsModifierValue;
    private Slider sliderSrsModifier;
    private TextInputLayout tilSrsHardDays;
    private TextInputEditText etSrsHardDays;
    private TextInputLayout tilSrsMediumDays;
    private TextInputEditText etSrsMediumDays;
    private TextInputLayout tilSrsEasyDays;
    private TextInputEditText etSrsEasyDays;
    private TextInputLayout tilSrsMaxInterval;
    private TextInputEditText etSrsMaxInterval;
    private Button btnSrsResetDefault;
    private Button btnSrsSaveConfig;

    private SwitchMaterial switchReminder;
    private RadioGroup rgInterval;
    private RadioButton rb12h;
    private RadioButton rb24h;
    private Button btnTestReminder;

    private final SrsScheduler previewScheduler = new SrsScheduler();
    private boolean suppressReminderSwitch = false;
    private boolean suppressSrsUiEvents = false;
    private int pendingPermissionAction = PENDING_NONE;

    private final ActivityResultLauncher<String> notificationPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                int action = pendingPermissionAction;
                pendingPermissionAction = PENDING_NONE;
                if (granted) {
                    if (action == PENDING_ENABLE_PERIODIC) {
                        enablePeriodicReminder();
                    } else if (action == PENDING_TEST_IMMEDIATE) {
                        triggerImmediateReminderTest();
                    }
                } else {
                    if (action == PENDING_ENABLE_PERIODIC) {
                        setSwitchCheckedSilently(false);
                        PrefsManager.getInstance(this).setDailyReminderEnabled(false);
                    }
                    Toast.makeText(this,
                            "Cần cấp quyền Thông báo để nhận lời nhắc ôn tập.",
                            Toast.LENGTH_SHORT).show();
                }
            });

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.anki_activity_settings);
        WindowInsetsHelper.setupActivityEdgeToEdge(
                this,
                findViewById(R.id.topBarAnkiSettings),
                findViewById(R.id.bottomBarAnkiSettings)
        );

        tilDailyNew = findViewById(R.id.tilSettingsDailyNew);
        etDailyNew = findViewById(R.id.etSettingsDailyNew);
        tilDailyReview = findViewById(R.id.tilSettingsDailyReview);
        etDailyReview = findViewById(R.id.etSettingsDailyReview);
        btnSaveLimits = findViewById(R.id.btnSettingsSaveLimits);

        tvSrsPresetBadge = findViewById(R.id.tvSrsPresetBadge);
        toggleSrsPreset = findViewById(R.id.toggleSrsPreset);
        tvSrsPresetDesc = findViewById(R.id.tvSrsPresetDesc);
        tvSrsPreviewSchedule = findViewById(R.id.tvSrsPreviewSchedule);
        tvSrsPreviewMeta = findViewById(R.id.tvSrsPreviewMeta);
        tvSrsModifierValue = findViewById(R.id.tvSrsModifierValue);
        sliderSrsModifier = findViewById(R.id.sliderSrsModifier);
        tilSrsHardDays = findViewById(R.id.tilSrsHardDays);
        etSrsHardDays = findViewById(R.id.etSrsHardDays);
        tilSrsMediumDays = findViewById(R.id.tilSrsMediumDays);
        etSrsMediumDays = findViewById(R.id.etSrsMediumDays);
        tilSrsEasyDays = findViewById(R.id.tilSrsEasyDays);
        etSrsEasyDays = findViewById(R.id.etSrsEasyDays);
        tilSrsMaxInterval = findViewById(R.id.tilSrsMaxInterval);
        etSrsMaxInterval = findViewById(R.id.etSrsMaxInterval);
        btnSrsResetDefault = findViewById(R.id.btnSrsResetDefault);
        btnSrsSaveConfig = findViewById(R.id.btnSrsSaveConfig);

        switchReminder = findViewById(R.id.switchSettingsReminder);
        rgInterval = findViewById(R.id.rgSettingsReminderInterval);
        rb12h = findViewById(R.id.rbReminder12h);
        rb24h = findViewById(R.id.rbReminder24h);
        btnTestReminder = findViewById(R.id.btnSettingsTestReminder);

        findViewById(R.id.btnSettingsBack).setOnClickListener(v -> finish());
        btnSaveLimits.setOnClickListener(v -> saveDailyLimits());
        btnSrsResetDefault.setOnClickListener(v -> resetSrsConfigToDefault());
        btnSrsSaveConfig.setOnClickListener(v -> saveSrsConfigFromInputs());
        btnTestReminder.setOnClickListener(v -> handleTestReminderClick());

        AnkiUiMotion.attachPressBounce(btnSaveLimits, btnSrsResetDefault, btnSrsSaveConfig, btnTestReminder);
        AnkiUiMotion.animateStaggeredEntrance(
                findViewById(R.id.cardSettingsLimits),
                findViewById(R.id.cardSettingsSrs),
                findViewById(R.id.cardSettingsReminder)
        );

        bindInitialState();
        bindSrsListeners();
        refreshUserLimitsFromRemote();
    }

    private void bindInitialState() {
        PrefsManager prefs = PrefsManager.getInstance(this);
        etDailyNew.setText(String.valueOf(prefs.getDailyNewLimit()));
        etDailyReview.setText(String.valueOf(prefs.getDailyReviewLimit()));
        bindSrsConfigToViews(prefs.getSrsConfig());

        long savedHours = AnkiDataBridge.getReminderIntervalHours(this);
        if (savedHours >= 24L) {
            rb24h.setChecked(true);
        } else {
            rb12h.setChecked(true);
        }

        setSwitchCheckedSilently(prefs.isDailyReminderEnabled());

        switchReminder.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (suppressReminderSwitch) {
                return;
            }
            if (isChecked) {
                if (hasNotificationPermission()) {
                    enablePeriodicReminder();
                } else {
                    pendingPermissionAction = PENDING_ENABLE_PERIODIC;
                    requestNotificationPermission();
                }
            } else {
                PrefsManager.getInstance(this).setDailyReminderEnabled(false);
                AnkiBackendFacade.getInstance().cancelPeriodicReminder(this);
                Toast.makeText(this, "Đã tắt nhắc ôn tập định kỳ.", Toast.LENGTH_SHORT).show();
            }
        });

        rgInterval.setOnCheckedChangeListener((group, checkedId) -> {
            long hours = checkedId == R.id.rbReminder24h ? 24L : 12L;
            AnkiDataBridge.setReminderIntervalHours(this, hours);
            if (PrefsManager.getInstance(this).isDailyReminderEnabled()) {
                String userId = AnkiDataBridge.resolveCurrentUserId(this);
                AnkiBackendFacade.getInstance().schedulePeriodicReminder(this, userId, hours);
                Toast.makeText(this,
                        "Đã cập nhật chu kỳ nhắc: mỗi " + hours + " giờ.",
                        Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void bindSrsListeners() {
        toggleSrsPreset.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (suppressSrsUiEvents || !isChecked) {
                return;
            }
            SrsConfig.PacePreset selected = null;
            if (checkedId == R.id.btnSrsPresetIntensive) {
                selected = SrsConfig.PacePreset.INTENSIVE;
            } else if (checkedId == R.id.btnSrsPresetStandard) {
                selected = SrsConfig.PacePreset.STANDARD;
            } else if (checkedId == R.id.btnSrsPresetRelaxed) {
                selected = SrsConfig.PacePreset.RELAXED;
            }
            if (selected != null) {
                clearSrsInputErrors();
                bindSrsConfigToViews(SrsConfig.fromPreset(selected));
            }
        });

        sliderSrsModifier.addOnChangeListener((slider, value, fromUser) -> {
            if (suppressSrsUiEvents) {
                return;
            }
            updateModifierLabel(Math.round(value));
            refreshSrsLivePreviewFromInputs();
        });

        TextWatcher srsInputWatcher = new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                if (suppressSrsUiEvents) {
                    return;
                }
                clearSrsInputErrors();
                refreshSrsLivePreviewFromInputs();
            }
        };
        etSrsHardDays.addTextChangedListener(srsInputWatcher);
        etSrsMediumDays.addTextChangedListener(srsInputWatcher);
        etSrsEasyDays.addTextChangedListener(srsInputWatcher);
        etSrsMaxInterval.addTextChangedListener(srsInputWatcher);
    }

    private void bindSrsConfigToViews(@NonNull SrsConfig config) {
        suppressSrsUiEvents = true;
        try {
            etSrsHardDays.setText(String.valueOf(config.getHardDays()));
            etSrsMediumDays.setText(String.valueOf(config.getMediumDays()));
            etSrsEasyDays.setText(String.valueOf(config.getEasyDays()));
            etSrsMaxInterval.setText(String.valueOf(config.getMaxIntervalDays()));

            int snappedPct = Math.max(50, Math.min(200, Math.round(config.getModifierPercent() / 5f) * 5));
            sliderSrsModifier.setValue(snappedPct);
            updateModifierLabel(config.getModifierPercent());
            syncPresetToggleAndLabels(config);
            renderSchedulePreview(config);
        } finally {
            suppressSrsUiEvents = false;
        }
    }

    private void refreshSrsLivePreviewFromInputs() {
        SrsConfig draft = buildDraftConfigForPreview();
        suppressSrsUiEvents = true;
        try {
            syncPresetToggleAndLabels(draft);
            renderSchedulePreview(draft);
        } finally {
            suppressSrsUiEvents = false;
        }
    }

    @NonNull
    private SrsConfig buildDraftConfigForPreview() {
        int hard = parseIntOrFallback(etSrsHardDays, SrsConfig.DEFAULT_HARD_DAYS);
        int medium = parseIntOrFallback(etSrsMediumDays, SrsConfig.DEFAULT_MEDIUM_DAYS);
        int easy = parseIntOrFallback(etSrsEasyDays, SrsConfig.DEFAULT_EASY_DAYS);
        int maxInterval = parseIntOrFallback(etSrsMaxInterval, SrsConfig.DEFAULT_MAX_INTERVAL_DAYS);
        double modifier = Math.round(sliderSrsModifier.getValue()) / 100.0;
        return SrsConfig.custom(hard, medium, easy, modifier, maxInterval);
    }

    private void syncPresetToggleAndLabels(@NonNull SrsConfig config) {
        SrsConfig.PacePreset preset = config.getPreset();
        tvSrsPresetBadge.setText(preset.getShortLabel());
        tvSrsPresetDesc.setText(preset.getDescription());

        if (preset == SrsConfig.PacePreset.INTENSIVE) {
            toggleSrsPreset.check(R.id.btnSrsPresetIntensive);
        } else if (preset == SrsConfig.PacePreset.STANDARD) {
            toggleSrsPreset.check(R.id.btnSrsPresetStandard);
        } else if (preset == SrsConfig.PacePreset.RELAXED) {
            toggleSrsPreset.check(R.id.btnSrsPresetRelaxed);
        } else {
            toggleSrsPreset.clearChecked();
        }
    }

    private void updateModifierLabel(int percent) {
        String descriptor;
        if (percent <= 75) {
            descriptor = "Ôn dày";
        } else if (percent < 95) {
            descriptor = "Hơi dày";
        } else if (percent <= 105) {
            descriptor = "Chuẩn";
        } else if (percent <= 135) {
            descriptor = "Giãn nhẹ";
        } else {
            descriptor = "Giãn xa";
        }
        tvSrsModifierValue.setText(percent + "% · " + descriptor);
    }

    private void renderSchedulePreview(@NonNull SrsConfig config) {
        List<Integer> steps = previewScheduler.simulatePerfectSchedule(config, Difficulty.MEDIUM, 5);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < steps.size(); i++) {
            if (i > 0) {
                sb.append(" → ");
            }
            sb.append(steps.get(i)).append(" ngày");
        }
        tvSrsPreviewSchedule.setText(sb.toString());
        tvSrsPreviewMeta.setText(
                "Lần đầu: Khó " + config.getHardDays() + "ng · Tốt " + config.getMediumDays()
                        + "ng · Dễ " + config.getEasyDays() + "ng  |  Tối đa: "
                        + config.getMaxIntervalDays() + " ngày"
        );
    }

    private void resetSrsConfigToDefault() {
        clearSrsInputErrors();
        SrsConfig standard = SrsConfig.standard();
        bindSrsConfigToViews(standard);
        persistSrsConfig(standard, "Đã khôi phục lịch SRS mặc định (Chuẩn).");
    }

    private void saveSrsConfigFromInputs() {
        clearSrsInputErrors();

        Integer hard = parseInRange(etSrsHardDays, tilSrsHardDays,
                SrsConfig.MIN_INITIAL_DAYS, SrsConfig.MAX_HARD_DAYS, "1–30");
        Integer medium = parseInRange(etSrsMediumDays, tilSrsMediumDays,
                SrsConfig.MIN_INITIAL_DAYS, SrsConfig.MAX_MEDIUM_DAYS, "1–60");
        Integer easy = parseInRange(etSrsEasyDays, tilSrsEasyDays,
                SrsConfig.MIN_INITIAL_DAYS, SrsConfig.MAX_EASY_DAYS, "1–90");
        Integer maxInterval = parseInRange(etSrsMaxInterval, tilSrsMaxInterval,
                SrsConfig.MIN_MAX_INTERVAL_DAYS, SrsConfig.MAX_MAX_INTERVAL_DAYS,
                "Nhập số nguyên từ 7 đến 365 ngày");

        if (hard == null || medium == null || easy == null || maxInterval == null) {
            return;
        }
        if (medium < hard) {
            tilSrsMediumDays.setError(">= Khó");
            return;
        }
        if (easy < medium) {
            tilSrsEasyDays.setError(">= Tốt");
            return;
        }
        if (easy > maxInterval) {
            tilSrsMaxInterval.setError("Phải >= số ngày mức Dễ (" + easy + " ngày)");
            return;
        }

        double modifier = Math.round(sliderSrsModifier.getValue()) / 100.0;
        SrsConfig config = SrsConfig.custom(hard, medium, easy, modifier, maxInterval);
        bindSrsConfigToViews(config);
        persistSrsConfig(
                config,
                "Đã lưu lịch SRS (" + config.getPreset().getShortLabel()
                        + " · " + config.getModifierPercent() + "%)."
        );
    }

    private void persistSrsConfig(@NonNull SrsConfig config, @NonNull String successToast) {
        btnSrsSaveConfig.setEnabled(false);
        btnSrsResetDefault.setEnabled(false);
        PrefsManager.getInstance(this).setSrsConfig(config);

        String userId = AnkiDataBridge.resolveCurrentUserId(this);
        try {
            AnkiBackendFacade.getInstance().updateSrsConfig(userId, config, new DataCallback<Void>() {
                @Override
                public void onSuccess(Void result) {
                    if (!isFinishing()) {
                        btnSrsSaveConfig.setEnabled(true);
                        btnSrsResetDefault.setEnabled(true);
                        Toast.makeText(AnkiSettingsActivity.this, successToast, Toast.LENGTH_SHORT).show();
                    }
                }

                @Override
                public void onError(Exception e) {
                    if (!isFinishing()) {
                        btnSrsSaveConfig.setEnabled(true);
                        btnSrsResetDefault.setEnabled(true);
                        Toast.makeText(AnkiSettingsActivity.this,
                                "Đã lưu cục bộ (" + config.getPreset().getShortLabel()
                                        + " · " + config.getModifierPercent() + "%).",
                                Toast.LENGTH_SHORT).show();
                    }
                }
            });
        } catch (Exception e) {
            btnSrsSaveConfig.setEnabled(true);
            btnSrsResetDefault.setEnabled(true);
            Toast.makeText(this, successToast, Toast.LENGTH_SHORT).show();
        }
    }

    private void clearSrsInputErrors() {
        tilSrsHardDays.setError(null);
        tilSrsMediumDays.setError(null);
        tilSrsEasyDays.setError(null);
        tilSrsMaxInterval.setError(null);
    }

    private void refreshUserLimitsFromRemote() {
        String userId = AnkiDataBridge.resolveCurrentUserId(this);
        try {
            AnkiBackendFacade.getInstance().getUserById(userId, new DataCallback<User>() {
                @Override
                public void onSuccess(User user) {
                    if (isFinishing() || user == null) {
                        return;
                    }
                    PrefsManager prefs = PrefsManager.getInstance(AnkiSettingsActivity.this);
                    prefs.setDailyNewLimit(user.getDailyNewLimit());
                    prefs.setDailyReviewLimit(user.getDailyReviewLimit());
                    prefs.setSrsConfig(user.getSrsConfig());
                    etDailyNew.setText(String.valueOf(user.getDailyNewLimit()));
                    etDailyReview.setText(String.valueOf(user.getDailyReviewLimit()));
                    bindSrsConfigToViews(user.getSrsConfig());
                }

                @Override
                public void onError(Exception e) {
                }
            });
        } catch (Exception ignored) {
        }
    }

    private void saveDailyLimits() {
        Integer newLimit = parseNonNegative(etDailyNew, tilDailyNew, "Nhập số nguyên >= 0");
        Integer reviewLimit = parseNonNegative(etDailyReview, tilDailyReview, "Nhập số nguyên >= 0");
        if (newLimit == null || reviewLimit == null) {
            return;
        }

        btnSaveLimits.setEnabled(false);
        PrefsManager prefs = PrefsManager.getInstance(this);
        prefs.setDailyNewLimit(newLimit);
        prefs.setDailyReviewLimit(reviewLimit);

        String userId = AnkiDataBridge.resolveCurrentUserId(this);
        try {
            AnkiBackendFacade.getInstance().updateDailyLimits(
                    userId,
                    newLimit,
                    reviewLimit,
                    new DataCallback<Void>() {
                        @Override
                        public void onSuccess(Void result) {
                            if (!isFinishing()) {
                                btnSaveLimits.setEnabled(true);
                                Toast.makeText(AnkiSettingsActivity.this,
                                        "Đã lưu hạn mức: " + newLimit + " mới / " + reviewLimit + " ôn.",
                                        Toast.LENGTH_SHORT).show();
                            }
                        }

                        @Override
                        public void onError(Exception e) {
                            if (!isFinishing()) {
                                btnSaveLimits.setEnabled(true);
                                Toast.makeText(AnkiSettingsActivity.this,
                                        "Đã lưu cục bộ (" + newLimit + " mới / " + reviewLimit + " ôn).",
                                        Toast.LENGTH_SHORT).show();
                            }
                        }
                    }
            );
        } catch (Exception e) {
            btnSaveLimits.setEnabled(true);
            Toast.makeText(this,
                    "Đã lưu hạn mức: " + newLimit + " mới / " + reviewLimit + " ôn.",
                    Toast.LENGTH_SHORT).show();
        }
    }

    private void enablePeriodicReminder() {
        long hours = rb24h.isChecked() ? 24L : 12L;
        AnkiDataBridge.setReminderIntervalHours(this, hours);
        PrefsManager.getInstance(this).setDailyReminderEnabled(true);
        setSwitchCheckedSilently(true);

        String userId = AnkiDataBridge.resolveCurrentUserId(this);
        AnkiBackendFacade.getInstance().schedulePeriodicReminder(this, userId, hours);
        Toast.makeText(this,
                "Đã bật nhắc ôn tập định kỳ mỗi " + hours + " giờ.",
                Toast.LENGTH_SHORT).show();
    }

    private void handleTestReminderClick() {
        if (hasNotificationPermission()) {
            triggerImmediateReminderTest();
        } else {
            pendingPermissionAction = PENDING_TEST_IMMEDIATE;
            requestNotificationPermission();
        }
    }

    private void triggerImmediateReminderTest() {
        btnTestReminder.setEnabled(false);
        String userId = AnkiDataBridge.resolveCurrentUserId(this);
        UUID workId = AnkiBackendFacade.getInstance().triggerImmediateReminder(this, userId);

        WorkManager.getInstance(this).getWorkInfoByIdLiveData(workId).observe(this, workInfo -> {
            if (workInfo == null || !workInfo.getState().isFinished()) {
                return;
            }
            btnTestReminder.setEnabled(true);
            if (workInfo.getState() == WorkInfo.State.SUCCEEDED) {
                int dueCount = workInfo.getOutputData().getInt(StudyReminderWorker.KEY_DUE_COUNT, 0);
                if (dueCount <= 0) {
                    Toast.makeText(this,
                            "Hiện tại bạn không có thẻ nào đến hạn ôn tập (0 thẻ).",
                            Toast.LENGTH_LONG).show();
                } else {
                    Toast.makeText(this,
                            "Đã gửi thông báo nhắc ôn tập (" + dueCount + " thẻ đến hạn).",
                            Toast.LENGTH_LONG).show();
                }
            } else {
                Toast.makeText(this,
                        "Không thể kiểm tra thông báo lúc này.",
                        Toast.LENGTH_SHORT).show();
            }
        });
    }

    private boolean hasNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return true;
        }
        return ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
        }
    }

    private void setSwitchCheckedSilently(boolean checked) {
        suppressReminderSwitch = true;
        switchReminder.setChecked(checked);
        suppressReminderSwitch = false;
    }

    private static int parseIntOrFallback(@NonNull TextInputEditText et, int fallback) {
        String raw = et.getText() != null ? et.getText().toString().trim() : "";
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    @Nullable
    private static Integer parseInRange(@NonNull TextInputEditText et,
                                        @NonNull TextInputLayout til,
                                        int min,
                                        int max,
                                        @NonNull String errorMsg) {
        String raw = et.getText() != null ? et.getText().toString().trim() : "";
        try {
            int val = Integer.parseInt(raw);
            if (val < min || val > max) {
                til.setError(errorMsg);
                return null;
            }
            til.setError(null);
            return val;
        } catch (NumberFormatException e) {
            til.setError(errorMsg);
            return null;
        }
    }

    @Nullable
    private static Integer parseNonNegative(@NonNull TextInputEditText et,
                                            @NonNull TextInputLayout til,
                                            @NonNull String errorMsg) {
        String raw = et.getText() != null ? et.getText().toString().trim() : "";
        try {
            int val = Integer.parseInt(raw);
            if (val < 0) {
                til.setError(errorMsg);
                return null;
            }
            til.setError(null);
            return val;
        } catch (NumberFormatException e) {
            til.setError(errorMsg);
            return null;
        }
    }
}
