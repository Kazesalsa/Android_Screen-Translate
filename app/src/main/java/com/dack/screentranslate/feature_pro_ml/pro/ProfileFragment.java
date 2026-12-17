package com.dack.screentranslate.feature_pro_ml.pro;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.fragment.app.Fragment;

import com.dack.screentranslate.R;
import com.dack.screentranslate.common.config.FirebaseConfig;
import com.dack.screentranslate.common.contract.SubscriptionContract;
import com.dack.screentranslate.common.utils.PrefsManager;
import com.dack.screentranslate.common.utils.WindowInsetsHelper;
import com.dack.screentranslate.feature_anki.AnkiBackendFacade;
import com.dack.screentranslate.feature_dictionary.DictionaryModule;
import com.dack.screentranslate.feature_dictionary.data.remote.RemoteSyncGateway;
import com.dack.screentranslate.feature_dictionary.ui.HistoryActivity;
import com.dack.screentranslate.feature_pro_ml.auth.LoginActivity;
import com.dack.screentranslate.feature_pro_ml.auth.RegisterActivity;
import com.google.android.material.chip.Chip;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.firebase.auth.FirebaseUser;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Tab Hồ sơ &amp; Cài đặt (TV2): thông tin tài khoản, gói PRO, chuyển giao diện Sáng/Tối và cài đặt chính.
 */
public class ProfileFragment extends Fragment {

    private TextView tvAvatarInitials;
    private TextView tvProfileName;
    private TextView tvProfileEmail;
    private TextView tvProfileTierPill;
    private View layoutGuestAuthButtons;

    private TextView tvPlanStatus;
    private TextView tvLastOrder;
    private Button btnUpgradePro;

    private Chip chipThemeSystem;
    private Chip chipThemeLight;
    private Chip chipThemeDark;

    private MaterialSwitch switchDailyReminder;
    private Button btnSyncCloud;
    private Button btnLogout;

    private SubscriptionManager subscriptionManager;
    private PrefsManager prefsManager;
    private boolean suppressReminderSwitch = false;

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

        tvAvatarInitials = view.findViewById(R.id.tvProfileAvatarInitials);
        tvProfileName = view.findViewById(R.id.tvProfileName);
        tvProfileEmail = view.findViewById(R.id.tvProfileEmail);
        tvProfileTierPill = view.findViewById(R.id.tvProfileTierPill);
        layoutGuestAuthButtons = view.findViewById(R.id.layoutGuestAuthButtons);

        tvPlanStatus = view.findViewById(R.id.tvProfilePlanStatus);
        tvLastOrder = view.findViewById(R.id.tvProfileLastOrder);
        btnUpgradePro = view.findViewById(R.id.btnProfileUpgradePro);

        chipThemeSystem = view.findViewById(R.id.chipThemeSystem);
        chipThemeLight = view.findViewById(R.id.chipThemeLight);
        chipThemeDark = view.findViewById(R.id.chipThemeDark);

        switchDailyReminder = view.findViewById(R.id.switchDailyReminder);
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

        btnLogout.setOnClickListener(v -> confirmLogout());
        btnSyncCloud.setOnClickListener(v -> syncCloudNow());

        chipThemeSystem.setOnClickListener(v -> prefsManager.setThemeMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM));
        chipThemeLight.setOnClickListener(v -> prefsManager.setThemeMode(AppCompatDelegate.MODE_NIGHT_NO));
        chipThemeDark.setOnClickListener(v -> prefsManager.setThemeMode(AppCompatDelegate.MODE_NIGHT_YES));

        switchDailyReminder.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (suppressReminderSwitch) {
                return;
            }
            prefsManager.setDailyReminderEnabled(isChecked);
            String userId = DictionaryModule.getInstance(requireContext())
                    .getUserSessionProvider()
                    .getCurrentUserId();
            if (isChecked) {
                AnkiBackendFacade.getInstance().schedulePeriodicReminder(requireContext(), userId);
                Toast.makeText(requireContext(),
                        "Đã bật nhắc ôn tập Anki hằng ngày.",
                        Toast.LENGTH_SHORT).show();
            } else {
                AnkiBackendFacade.getInstance().cancelPeriodicReminder(requireContext());
                Toast.makeText(requireContext(),
                        "Đã tắt nhắc ôn tập Anki.",
                        Toast.LENGTH_SHORT).show();
            }
        });
    }

    @Override
    public void onResume() {
        super.onResume();
        refreshProfileUi();
        subscriptionManager.refreshStatus(new SubscriptionContract.StatusCallback() {
            @Override
            public void onResult(boolean isPro) {
                if (isAdded()) {
                    updatePlanUi();
                }
            }

            @Override
            public void onError(@NonNull Exception e) {
                // Giữ cache cục bộ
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
            layoutGuestAuthButtons.setVisibility(View.GONE);
            btnLogout.setVisibility(View.VISIBLE);
        } else {
            tvProfileName.setText(R.string.profile_guest_name);
            tvProfileEmail.setText(R.string.profile_guest_email);
            tvAvatarInitials.setText("K");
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

        updatePlanUi();
    }

    private void updatePlanUi() {
        boolean isPro = subscriptionManager.isPro();
        if (isPro) {
            tvProfileTierPill.setText("PRO");
            tvProfileTierPill.setBackgroundResource(R.drawable.pro_badge_pill_pro);
            tvProfileTierPill.setTextColor(requireContext().getColor(R.color.brand_accent_pro_dark));
            btnUpgradePro.setText("Gia hạn gói PRO");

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
                tvLastOrder.setText("Mã đơn gần nhất: #" + lastOrder);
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
                .setTitle("Đăng xuất tài khoản?")
                .setMessage("Dữ liệu từ điển cục bộ trên thiết bị vẫn được giữ nguyên an toàn.")
                .setPositiveButton("Đăng xuất", (d, w) -> performLogout())
                .setNegativeButton(R.string.common_cancel, null)
                .show();
    }

    private void performLogout() {
        try {
            FirebaseConfig.getInstance().getAuth().signOut();
        } catch (Exception ignored) {
            // Bỏ qua nếu Firebase chưa khởi tạo
        }
        subscriptionManager.clearLocalCache();
        Toast.makeText(requireContext(), "Đã đăng xuất.", Toast.LENGTH_SHORT).show();
        refreshProfileUi();
    }

    private void syncCloudNow() {
        if (getCurrentFirebaseUserSafely() == null) {
            new MaterialAlertDialogBuilder(requireContext())
                    .setTitle("Đồng bộ dữ liệu đám mây")
                    .setMessage("Bạn đang ở chế độ Khách (Offline). Toàn bộ từ vựng & thẻ Anki đã lưu an toàn trên máy — hãy đăng nhập để sao lưu lên đám mây.")
                    .setPositiveButton(R.string.auth_btn_login, (d, w) ->
                            startActivity(new Intent(requireContext(), LoginActivity.class)))
                    .setNegativeButton(R.string.common_close, null)
                    .show();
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
                        Toast.makeText(requireContext(),
                                "Đã đồng bộ dữ liệu lên đám mây.",
                                Toast.LENGTH_SHORT).show();
                    }

                    @Override
                    public void onError(@NonNull Exception e) {
                        if (!isAdded()) {
                            return;
                        }
                        btnSyncCloud.setEnabled(true);
                        btnSyncCloud.setText(R.string.profile_btn_sync_cloud);
                        Toast.makeText(requireContext(),
                                "Chưa thể đồng bộ lúc này. Dữ liệu vẫn được giữ an toàn trên máy.",
                                Toast.LENGTH_SHORT).show();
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
