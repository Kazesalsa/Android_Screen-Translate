package com.dack.screentranslate.feature_anki.ui.study;

import android.Manifest;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.widget.Button;
import android.widget.RadioButton;
import android.widget.RadioGroup;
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
import com.dack.screentranslate.common.utils.DataCallback;
import com.dack.screentranslate.common.utils.PrefsManager;
import com.dack.screentranslate.common.utils.WindowInsetsHelper;
import com.dack.screentranslate.feature_anki.AnkiBackendFacade;
import com.dack.screentranslate.feature_anki.ui.AnkiDataBridge;
import com.dack.screentranslate.feature_anki.ui.AnkiUiMotion;
import com.dack.screentranslate.feature_anki.worker.StudyReminderWorker;
import com.google.android.material.switchmaterial.SwitchMaterial;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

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

    private SwitchMaterial switchReminder;
    private RadioGroup rgInterval;
    private RadioButton rb12h;
    private RadioButton rb24h;
    private Button btnTestReminder;

    private boolean suppressReminderSwitch = false;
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

        switchReminder = findViewById(R.id.switchSettingsReminder);
        rgInterval = findViewById(R.id.rgSettingsReminderInterval);
        rb12h = findViewById(R.id.rbReminder12h);
        rb24h = findViewById(R.id.rbReminder24h);
        btnTestReminder = findViewById(R.id.btnSettingsTestReminder);

        findViewById(R.id.btnSettingsBack).setOnClickListener(v -> finish());
        btnSaveLimits.setOnClickListener(v -> saveDailyLimits());
        btnTestReminder.setOnClickListener(v -> handleTestReminderClick());

        AnkiUiMotion.attachPressBounce(btnSaveLimits, btnTestReminder);
        AnkiUiMotion.animateStaggeredEntrance(
                findViewById(R.id.cardSettingsLimits),
                findViewById(R.id.cardSettingsReminder)
        );

        bindInitialState();
        refreshUserLimitsFromRemote();
    }

    private void bindInitialState() {
        PrefsManager prefs = PrefsManager.getInstance(this);
        etDailyNew.setText(String.valueOf(prefs.getDailyNewLimit()));
        etDailyReview.setText(String.valueOf(prefs.getDailyReviewLimit()));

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
                    etDailyNew.setText(String.valueOf(user.getDailyNewLimit()));
                    etDailyReview.setText(String.valueOf(user.getDailyReviewLimit()));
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
