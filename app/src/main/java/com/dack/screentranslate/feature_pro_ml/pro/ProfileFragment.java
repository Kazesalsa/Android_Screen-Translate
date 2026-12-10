package com.dack.screentranslate.feature_pro_ml.pro;

import android.app.AlertDialog;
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
import androidx.fragment.app.Fragment;

import com.dack.screentranslate.R;
import com.dack.screentranslate.common.config.FirebaseConfig;
import com.dack.screentranslate.common.config.FirestoreSeeder;
import com.dack.screentranslate.common.contract.SubscriptionContract;
import com.dack.screentranslate.common.utils.PrefsManager;
import com.dack.screentranslate.feature_anki.AnkiBackendFacade;
import com.dack.screentranslate.feature_dictionary.DictionaryModule;
import com.dack.screentranslate.feature_dictionary.data.local.model.DeckWithNoteCount;
import com.dack.screentranslate.feature_dictionary.data.remote.RemoteSyncGateway;
import com.dack.screentranslate.feature_dictionary.ui.HistoryActivity;
import com.dack.screentranslate.feature_pro_ml.auth.LoginActivity;
import com.dack.screentranslate.feature_pro_ml.auth.RegisterActivity;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.firebase.auth.FirebaseUser;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Tab Hồ sơ &amp; Cài đặt chi tiết (TV2):
 * - Avatar chữ cái đầu tự động theo tên người dùng + nhãn FREE / PRO.
 * - 3 thẻ thống kê trực tiếp: số ngôn ngữ mở khóa, số từ vựng đã lưu (Room), hạn gói Pro.
 * - Banner nâng cấp Pro (PayOS VietQR) kèm mã đơn hàng gần nhất.
 * - Nhóm cài đặt: nhắc ôn tập Anki hằng ngày, lịch sử dịch, đồng bộ đám mây và đăng xuất có xác nhận.
 */
public class ProfileFragment extends Fragment {

    private TextView tvAvatarInitials;
    private TextView tvProfileName;
    private TextView tvProfileEmail;
    private TextView tvProfileTierPill;
    private View layoutGuestAuthButtons;

    private TextView tvStatLangCount;
    private TextView tvStatVocabCount;
    private TextView tvStatPlanExpiry;

    private TextView tvPlanStatus;
    private TextView tvLastOrder;
    private Button btnUpgradePro;

    private MaterialSwitch switchDailyReminder;
    private Button btnSyncCloud;
    private Button btnSeedSample;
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

        subscriptionManager = SubscriptionManager.getInstance(requireContext());
        prefsManager = PrefsManager.getInstance(requireContext());

        tvAvatarInitials = view.findViewById(R.id.tvProfileAvatarInitials);
        tvProfileName = view.findViewById(R.id.tvProfileName);
        tvProfileEmail = view.findViewById(R.id.tvProfileEmail);
        tvProfileTierPill = view.findViewById(R.id.tvProfileTierPill);
        layoutGuestAuthButtons = view.findViewById(R.id.layoutGuestAuthButtons);

        tvStatLangCount = view.findViewById(R.id.tvStatLangCount);
        tvStatVocabCount = view.findViewById(R.id.tvStatVocabCount);
        tvStatPlanExpiry = view.findViewById(R.id.tvStatPlanExpiry);

        tvPlanStatus = view.findViewById(R.id.tvProfilePlanStatus);
        tvLastOrder = view.findViewById(R.id.tvProfileLastOrder);
        btnUpgradePro = view.findViewById(R.id.btnProfileUpgradePro);

        switchDailyReminder = view.findViewById(R.id.switchDailyReminder);
        btnSyncCloud = view.findViewById(R.id.btnProfileSyncCloud);
        btnSeedSample = view.findViewById(R.id.btnProfileSeedSample);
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
        btnSeedSample.setOnClickListener(v -> seedSampleFirestore());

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

        observeLocalVocabCount();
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

    private void observeLocalVocabCount() {
        DictionaryModule.getInstance(requireContext())
                .getVocabRepository()
                .observeDecksWithCount()
                .observe(getViewLifecycleOwner(), (List<DeckWithNoteCount> decks) -> {
                    int total = 0;
                    if (decks != null) {
                        for (DeckWithNoteCount item : decks) {
                            total += item.getNoteCount();
                        }
                    }
                    tvStatVocabCount.setText(String.valueOf(total));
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

        suppressReminderSwitch = true;
        switchDailyReminder.setChecked(prefsManager.isDailyReminderEnabled());
        suppressReminderSwitch = false;

        updatePlanUi();
    }

    private void updatePlanUi() {
        boolean isPro = subscriptionManager.isPro();
        if (isPro) {
            tvProfileTierPill.setText("PRO ★");
            tvProfileTierPill.setBackgroundResource(R.drawable.pro_badge_pill_pro);
            tvProfileTierPill.setTextColor(requireContext().getColor(R.color.brand_accent_pro_dark));
            tvStatLangCount.setText("8 / 8");
            btnUpgradePro.setText("Gia hạn / Xem gói PRO");

            long expiresAt = subscriptionManager.getExpiresAtMillis();
            if (expiresAt > 0L) {
                String fullDate = new SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
                        .format(new Date(expiresAt));
                String shortDate = new SimpleDateFormat("dd/MM", Locale.getDefault())
                        .format(new Date(expiresAt));
                tvPlanStatus.setText(getString(
                        R.string.pro_status_active, subscriptionManager.getPlanCode(), fullDate));
                tvStatPlanExpiry.setText(shortDate);
            } else {
                tvPlanStatus.setText(getString(
                        R.string.pro_status_active_lifetime, subscriptionManager.getPlanCode()));
                tvStatPlanExpiry.setText("∞");
            }

            long lastOrder = subscriptionManager.getLastOrderCode();
            if (lastOrder > 0L) {
                tvLastOrder.setVisibility(View.VISIBLE);
                tvLastOrder.setText("Mã giao dịch PayOS gần nhất: #" + lastOrder);
            } else {
                tvLastOrder.setVisibility(View.GONE);
            }
        } else {
            tvProfileTierPill.setText("FREE");
            tvProfileTierPill.setBackgroundResource(R.drawable.pro_badge_pill_free);
            tvProfileTierPill.setTextColor(requireContext().getColor(R.color.brand_primary_dark));
            tvStatLangCount.setText("2 / 8");
            tvStatPlanExpiry.setText("Free");
            tvPlanStatus.setText(R.string.pro_status_free);
            tvLastOrder.setVisibility(View.GONE);
            btnUpgradePro.setText("Nâng cấp PRO chỉ từ 2.000đ");
        }
    }

    private void confirmLogout() {
        new AlertDialog.Builder(requireContext())
                .setTitle("Đăng xuất tài khoản?")
                .setMessage("Dữ liệu từ điển cục bộ trên thiết bị vẫn được giữ lại.")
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
        Toast.makeText(requireContext(), "Đã đăng xuất tài khoản.", Toast.LENGTH_SHORT).show();
        refreshProfileUi();
    }

    private void syncCloudNow() {
        btnSyncCloud.setEnabled(false);
        btnSyncCloud.setText("Đang đồng bộ đám mây…");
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
                                "Đồng bộ dữ liệu đám mây thành công!",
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
                                "Không thể đồng bộ: " + e.getMessage(),
                                Toast.LENGTH_SHORT).show();
                    }
                });
    }

    private void seedSampleFirestore() {
        btnSeedSample.setEnabled(false);
        FirestoreSeeder.seedSampleData(new FirestoreSeeder.SeedCallback() {
            @Override
            public void onSuccess() {
                if (!isAdded()) {
                    return;
                }
                btnSeedSample.setEnabled(true);
                Toast.makeText(requireContext(),
                        "Đã khởi tạo dữ liệu mẫu trên Firestore!",
                        Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onError(@NonNull Exception e) {
                if (!isAdded()) {
                    return;
                }
                btnSeedSample.setEnabled(true);
                Toast.makeText(requireContext(),
                        "Lỗi seed Firestore: " + e.getMessage(),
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
