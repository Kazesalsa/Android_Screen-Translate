package com.dack.screentranslate.feature_pro_ml.pro;

import android.Manifest;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.fragment.app.Fragment;

import com.dack.screentranslate.R;
import com.dack.screentranslate.common.config.FirebaseConfig;
import com.dack.screentranslate.common.contract.SubscriptionContract;
import com.dack.screentranslate.common.utils.DataCallback;
import com.dack.screentranslate.common.utils.PermissionHelper;
import com.dack.screentranslate.common.utils.PrefsManager;
import com.dack.screentranslate.common.utils.WindowInsetsHelper;
import com.dack.screentranslate.feature_anki.AnkiBackendFacade;
import com.dack.screentranslate.feature_anki.garden.GrowthStage;
import com.dack.screentranslate.feature_anki.garden.StudyGardenActivity;
import com.dack.screentranslate.feature_anki.garden.StudyGardenManager;
import com.dack.screentranslate.feature_anki.garden.TreeArtworkView;
import com.dack.screentranslate.feature_anki.garden.TreeSpecies;
import com.dack.screentranslate.feature_dictionary.DictionaryModule;
import com.dack.screentranslate.feature_dictionary.data.remote.RemoteSyncGateway;
import com.dack.screentranslate.feature_dictionary.ui.HistoryActivity;
import com.dack.screentranslate.feature_pro_ml.auth.LoginActivity;
import com.dack.screentranslate.feature_pro_ml.auth.RegisterActivity;
import com.google.android.material.chip.Chip;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.auth.FirebaseUser;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Tab Hồ sơ &amp; Tùy chọn (TV2 + kết nối thành tích Khu vườn từ vựng &amp; cài đặt Anki TV4).
 */
public class ProfileFragment extends Fragment {

    private View ivMascotAvatar;
    private TextView tvAvatarInitials;
    private TextView tvProfileName;
    private TextView tvProfileEmail;
    private TextView tvProfileTierPill;
    private View layoutGuestAuthButtons;

    private TextView tvPlanStatus;
    private TextView tvLastOrder;
    private Button btnUpgradePro;

    private TreeArtworkView treeViewMini;
    private TextView tvActiveTreeName;
    private TextView tvActiveTreeMeta;
    private TextView tvStatStreak;
    private TextView tvStatDrops;
    private TextView tvStatTrees;

    private Chip chipThemeSystem;
    private Chip chipThemeLight;
    private Chip chipThemeDark;

    private MaterialSwitch switchDailyReminder;
    private TextView tvDailyLimitValue;
    private Button btnSyncCloud;
    private Button btnLogout;

    private SubscriptionManager subscriptionManager;
    private PrefsManager prefsManager;
    private boolean suppressReminderSwitch = false;

    private final ActivityResultLauncher<String> notifPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (!isAdded()) {
                    return;
                }
                if (granted) {
                    enableReminderAndSchedule();
                } else {
                    suppressReminderSwitch = true;
                    switchDailyReminder.setChecked(false);
                    suppressReminderSwitch = false;
                    prefsManager.setDailyReminderEnabled(false);
                    Toast.makeText(requireContext(), "Cần quyền thông báo để nhắc học.", Toast.LENGTH_SHORT).show();
                }
            });

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.pro_fragment_profile, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        View topBar = view.findViewById(R.id.topBarProfile);
        if (topBar != null) {
            WindowInsetsHelper.applyTopInset(topBar);
        }

        subscriptionManager = SubscriptionManager.getInstance(requireContext());
        prefsManager = PrefsManager.getInstance(requireContext());

        ivMascotAvatar = view.findViewById(R.id.ivProfileMascotAvatar);
        tvAvatarInitials = view.findViewById(R.id.tvProfileAvatarInitials);
        tvProfileName = view.findViewById(R.id.tvProfileName);
        tvProfileEmail = view.findViewById(R.id.tvProfileEmail);
        tvProfileTierPill = view.findViewById(R.id.tvProfileTierPill);
        layoutGuestAuthButtons = view.findViewById(R.id.layoutGuestAuthButtons);

        tvPlanStatus = view.findViewById(R.id.tvProfilePlanStatus);
        tvLastOrder = view.findViewById(R.id.tvProfileLastOrder);
        btnUpgradePro = view.findViewById(R.id.btnProfileUpgradePro);

        treeViewMini = view.findViewById(R.id.treeViewProfileMini);
        tvActiveTreeName = view.findViewById(R.id.tvProfileActiveTreeName);
        tvActiveTreeMeta = view.findViewById(R.id.tvProfileActiveTreeMeta);
        tvStatStreak = view.findViewById(R.id.tvProfileStatStreak);
        tvStatDrops = view.findViewById(R.id.tvProfileStatDrops);
        tvStatTrees = view.findViewById(R.id.tvProfileStatTrees);

        chipThemeSystem = view.findViewById(R.id.chipThemeSystem);
        chipThemeLight = view.findViewById(R.id.chipThemeLight);
        chipThemeDark = view.findViewById(R.id.chipThemeDark);

        switchDailyReminder = view.findViewById(R.id.switchDailyReminder);
        tvDailyLimitValue = view.findViewById(R.id.tvProfileDailyLimitValue);
        btnSyncCloud = view.findViewById(R.id.btnProfileSyncCloud);
        btnLogout = view.findViewById(R.id.btnProfileLogout);

        view.findViewById(R.id.btnProfileLogin).setOnClickListener(v ->
                startActivity(new Intent(requireContext(), LoginActivity.class)));
        view.findViewById(R.id.btnProfileRegister).setOnClickListener(v ->
                startActivity(new Intent(requireContext(), RegisterActivity.class)));
        btnUpgradePro.setOnClickListener(v ->
                startActivity(new Intent(requireContext(), ProUpgradeActivity.class)));
        view.findViewById(R.id.btnProfileHistory).setOnClickListener(v ->
                startActivity(new Intent(requireContext(), HistoryActivity.class)));
        view.findViewById(R.id.rowProfileDailyLimits).setOnClickListener(v -> showDailyLimitsDialog());

        View.OnClickListener openGarden = v ->
                startActivity(new Intent(requireContext(), StudyGardenActivity.class));
        View cardGarden = view.findViewById(R.id.cardProfileGardenShowcase);
        if (cardGarden != null) {
            cardGarden.setOnClickListener(openGarden);
        }
        View btnGarden = view.findViewById(R.id.btnProfileOpenGarden);
        if (btnGarden != null) {
            btnGarden.setOnClickListener(openGarden);
        }

        btnLogout.setOnClickListener(v -> confirmLogout());
        btnSyncCloud.setOnClickListener(v -> syncCloudNow());

        chipThemeSystem.setOnClickListener(v -> prefsManager.setThemeMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM));
        chipThemeLight.setOnClickListener(v -> prefsManager.setThemeMode(AppCompatDelegate.MODE_NIGHT_NO));
        chipThemeDark.setOnClickListener(v -> prefsManager.setThemeMode(AppCompatDelegate.MODE_NIGHT_YES));

        switchDailyReminder.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (suppressReminderSwitch) {
                return;
            }
            if (isChecked) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                        && !PermissionHelper.hasNotificationPermission(requireContext())) {
                    notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
                } else {
                    enableReminderAndSchedule();
                }
            } else {
                prefsManager.setDailyReminderEnabled(false);
                AnkiBackendFacade.getInstance().cancelPeriodicReminder(requireContext());
            }
        });
    }

    private void enableReminderAndSchedule() {
        prefsManager.setDailyReminderEnabled(true);
        String userId = DictionaryModule.getInstance(requireContext())
                .getUserSessionProvider()
                .getCurrentUserId();
        AnkiBackendFacade.getInstance().schedulePeriodicReminder(requireContext(), userId);
        Toast.makeText(requireContext(), "Đã bật nhắc ôn tập hằng ngày.", Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onResume() {
        super.onResume();
        refreshProfileAndSubscription();
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden && isAdded() && getView() != null) {
            refreshProfileAndSubscription();
        }
    }

    private void refreshProfileAndSubscription() {
        refreshProfileUi();
        subscriptionManager.refreshStatus(new SubscriptionContract.StatusCallback() {
            @Override
            public void onResult(boolean isPro) {
                if (isAdded() && getView() != null) {
                    updatePlanUi();
                }
            }

            @Override
            public void onError(@NonNull Exception e) {
            }
        });
    }

    private void refreshProfileUi() {
        FirebaseUser currentUser = getCurrentFirebaseUserSafely();
        if (currentUser != null) {
            String displayName = currentUser.getDisplayName();
            String email = currentUser.getEmail();
            String resolvedName = (displayName != null && !displayName.trim().isEmpty())
                    ? displayName.trim()
                    : "Thành viên";
            tvProfileName.setText(resolvedName);
            tvProfileEmail.setText(email != null ? email : currentUser.getUid());
            tvAvatarInitials.setText(extractInitials(resolvedName));
            tvAvatarInitials.setVisibility(View.VISIBLE);
            if (ivMascotAvatar != null) {
                ivMascotAvatar.setVisibility(View.GONE);
            }
            layoutGuestAuthButtons.setVisibility(View.GONE);
            btnLogout.setVisibility(View.VISIBLE);
        } else {
            tvProfileName.setText(R.string.profile_guest_name);
            tvProfileEmail.setText(R.string.profile_guest_email);
            tvAvatarInitials.setVisibility(View.GONE);
            if (ivMascotAvatar != null) {
                ivMascotAvatar.setVisibility(View.VISIBLE);
            }
            layoutGuestAuthButtons.setVisibility(View.VISIBLE);
            btnLogout.setVisibility(View.GONE);
        }

        int savedTheme = prefsManager.getThemeMode();
        if (savedTheme == AppCompatDelegate.MODE_NIGHT_NO) {
            chipThemeLight.setChecked(true);
        } else if (savedTheme == AppCompatDelegate.MODE_NIGHT_YES) {
            chipThemeDark.setChecked(true);
        } else {
            chipThemeSystem.setChecked(true);
        }

        suppressReminderSwitch = true;
        switchDailyReminder.setChecked(prefsManager.isDailyReminderEnabled());
        suppressReminderSwitch = false;

        tvDailyLimitValue.setText(prefsManager.getDailyNewLimit() + " / " + prefsManager.getDailyReviewLimit());
        refreshGardenStats();
        updatePlanUi();
    }

    private void refreshGardenStats() {
        if (!isAdded() || treeViewMini == null) {
            return;
        }
        StudyGardenManager garden = StudyGardenManager.getInstance(requireContext());
        TreeSpecies active = garden.getActiveSpecies();
        GrowthStage stage = garden.getSpeciesStage(active);
        treeViewMini.setAmbientAnimationEnabled(false);
        treeViewMini.setTreeState(active, stage, false);
        tvActiveTreeName.setText(active.getDisplayName());
        tvActiveTreeMeta.setText(stage.getVietnameseTitle()
                + " · " + garden.getSpeciesDrops(active) + "/" + active.getDropsToBloom()
                + " giọt · Mở " + garden.getUnlockedSpeciesCount() + "/" + TreeSpecies.values().length + " cây");
        tvStatStreak.setText(garden.getStreakDays() + " ngày");
        tvStatDrops.setText(String.valueOf(garden.getTotalWaterDrops()));
        tvStatTrees.setText(garden.getTotalBloomedTreesCount() + " cây");
    }

    private void showDailyLimitsDialog() {
        float density = getResources().getDisplayMetrics().density;
        int padH = Math.round(20f * density);
        LinearLayout container = new LinearLayout(requireContext());
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(padH, Math.round(12f * density), padH, Math.round(4f * density));

        TextInputEditText etNew = createNumericField(container, "Thẻ mới tối đa / ngày", prefsManager.getDailyNewLimit(), 0);
        TextInputEditText etRev = createNumericField(container, "Thẻ ôn tối đa / ngày", prefsManager.getDailyReviewLimit(), 10);

        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Giới hạn học mỗi ngày")
                .setView(container)
                .setPositiveButton(R.string.common_save, (d, w) -> {
                    int newLim = parseNonNegative(etNew, PrefsManager.DEFAULT_DAILY_NEW_LIMIT);
                    int revLim = parseNonNegative(etRev, PrefsManager.DEFAULT_DAILY_REVIEW_LIMIT);
                    prefsManager.setDailyNewLimit(newLim);
                    prefsManager.setDailyReviewLimit(revLim);
                    tvDailyLimitValue.setText(newLim + " / " + revLim);

                    String userId = DictionaryModule.getInstance(requireContext())
                            .getUserSessionProvider()
                            .getCurrentUserId();
                    try {
                        AnkiBackendFacade.getInstance().updateDailyLimits(userId, newLim, revLim, new DataCallback<Void>() {
                            @Override
                            public void onSuccess(Void data) {
                            }

                            @Override
                            public void onError(Exception e) {
                            }
                        });
                    } catch (Exception ignored) {
                    }
                })
                .setNegativeButton(R.string.common_cancel, null)
                .show();
    }

    @NonNull
    private TextInputEditText createNumericField(@NonNull LinearLayout parent,
                                                 @NonNull String hint,
                                                 int initialValue,
                                                 int topMarginDp) {
        float density = getResources().getDisplayMetrics().density;
        TextInputLayout til = new TextInputLayout(
                requireContext(),
                null,
                com.google.android.material.R.attr.textInputOutlinedStyle
        );
        til.setHint(hint);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Math.round(topMarginDp * density);
        til.setLayoutParams(lp);

        TextInputEditText et = new TextInputEditText(til.getContext());
        et.setInputType(InputType.TYPE_CLASS_NUMBER);
        et.setSingleLine(true);
        et.setText(String.valueOf(initialValue));
        til.addView(et);
        parent.addView(til);
        return et;
    }

    private static int parseNonNegative(@Nullable TextInputEditText et, int fallback) {
        if (et == null || et.getText() == null) {
            return fallback;
        }
        try {
            return Math.max(0, Integer.parseInt(et.getText().toString().trim()));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private void updatePlanUi() {
        boolean isPro = subscriptionManager.isPro();
        if (isPro) {
            tvProfileTierPill.setText("PRO");
            tvProfileTierPill.setBackgroundResource(R.drawable.pro_badge_pill_pro);
            tvProfileTierPill.setTextColor(requireContext().getColor(R.color.brand_accent_pro_dark));
            btnUpgradePro.setText("Gia hạn PRO");

            long expiresAt = subscriptionManager.getExpiresAtMillis();
            if (expiresAt > 0L) {
                String fullDate = new SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
                        .format(new Date(expiresAt));
                tvPlanStatus.setText(getString(
                        R.string.pro_status_active, subscriptionManager.getPlanCode(), fullDate));
            } else {
                tvPlanStatus.setText(getString(
                        R.string.pro_status_active_lifetime, subscriptionManager.getPlanCode()));
            }

            long lastOrder = subscriptionManager.getLastOrderCode();
            if (lastOrder > 0L) {
                tvLastOrder.setVisibility(View.VISIBLE);
                tvLastOrder.setText("Đơn #" + lastOrder);
            } else {
                tvLastOrder.setVisibility(View.GONE);
            }
        } else {
            tvProfileTierPill.setText("FREE");
            tvProfileTierPill.setBackgroundResource(R.drawable.pro_badge_pill_free);
            tvProfileTierPill.setTextColor(requireContext().getColor(R.color.brand_primary_dark));
            tvPlanStatus.setText(R.string.pro_status_free);
            tvLastOrder.setVisibility(View.GONE);
            btnUpgradePro.setText(R.string.pro_upgrade_title);
        }
    }

    private void confirmLogout() {
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Đăng xuất?")
                .setPositiveButton("Đăng xuất", (d, w) -> performLogout())
                .setNegativeButton(R.string.common_cancel, null)
                .show();
    }

    private void performLogout() {
        try {
            FirebaseConfig.getInstance().getAuth().signOut();
        } catch (Exception ignored) {
        }
        subscriptionManager.clearLocalCache();
        if (prefsManager.isDailyReminderEnabled()) {
            String fallbackUserId = DictionaryModule.getInstance(requireContext())
                    .getUserSessionProvider()
                    .getCurrentUserId();
            AnkiBackendFacade.getInstance().schedulePeriodicReminder(requireContext(), fallbackUserId);
        }
        Toast.makeText(requireContext(), "Đã đăng xuất.", Toast.LENGTH_SHORT).show();
        refreshProfileUi();
    }

    private void syncCloudNow() {
        if (!FirebaseConfig.isAvailable(requireContext())) {
            Toast.makeText(requireContext(),
                    "Chế độ cục bộ: chưa cấu hình đồng bộ đám mây (Firebase).",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        if (getCurrentFirebaseUserSafely() == null) {
            startActivity(new Intent(requireContext(), LoginActivity.class));
            return;
        }
        btnSyncCloud.setEnabled(false);
        btnSyncCloud.setText("Đang đồng bộ…");
        DictionaryModule.getInstance(requireContext()).getVocabRepository()
                .syncNow(new RemoteSyncGateway.SyncCallback() {
                    @Override
                    public void onSuccess() {
                        if (!isAdded()) {
                            return;
                        }
                        btnSyncCloud.setEnabled(true);
                        btnSyncCloud.setText(R.string.profile_btn_sync_cloud);
                        Toast.makeText(requireContext(), "Đã đồng bộ đám mây.", Toast.LENGTH_SHORT).show();
                    }

                    @Override
                    public void onError(@NonNull Exception e) {
                        if (!isAdded()) {
                            return;
                        }
                        btnSyncCloud.setEnabled(true);
                        btnSyncCloud.setText(R.string.profile_btn_sync_cloud);
                        Toast.makeText(requireContext(), "Chưa thể đồng bộ lúc này.", Toast.LENGTH_SHORT).show();
                    }
                });
    }

    @NonNull
    private static String extractInitials(@NonNull String name) {
        String[] parts = name.trim().split("\\s+");
        if (parts.length == 0 || parts[0].isEmpty()) {
            return "U";
        }
        if (parts.length == 1) {
            return parts[0].substring(0, 1).toUpperCase(Locale.ROOT);
        }
        String first = parts[0].substring(0, 1);
        String last = parts[parts.length - 1].substring(0, 1);
        return (first + last).toUpperCase(Locale.ROOT);
    }

    @Nullable
    private FirebaseUser getCurrentFirebaseUserSafely() {
        try {
            return FirebaseConfig.getInstance().getAuth().getCurrentUser();
        } catch (Exception e) {
            return null;
        }
    }
}
