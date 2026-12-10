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
import androidx.fragment.app.Fragment;

import com.dack.screentranslate.R;
import com.dack.screentranslate.common.config.FirebaseConfig;
import com.dack.screentranslate.common.config.FirestoreSeeder;
import com.dack.screentranslate.common.contract.SubscriptionContract;
import com.dack.screentranslate.common.utils.PrefsManager;
import com.dack.screentranslate.feature_anki.AnkiBackendFacade;
import com.dack.screentranslate.feature_dictionary.DictionaryModule;
import com.dack.screentranslate.feature_dictionary.data.remote.RemoteSyncGateway;
import com.dack.screentranslate.feature_pro_ml.auth.LoginActivity;
import com.dack.screentranslate.feature_pro_ml.auth.RegisterActivity;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.firebase.auth.FirebaseUser;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Tab Hồ sơ &amp; Cài đặt: quản lý tài khoản Firebase Auth, trạng thái gói Free/Pro,
 * nhắc ôn tập Anki hằng ngày và đồng bộ dữ liệu đám mây.
 */
public class ProfileFragment extends Fragment {

    private TextView tvProfileName;
    private TextView tvProfileEmail;
    private View layoutGuestAuthButtons;
    private Button btnLogout;
    private TextView tvPlanStatus;
    private MaterialSwitch switchDailyReminder;
    private Button btnSyncCloud;
    private Button btnSeedSample;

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

        tvProfileName = view.findViewById(R.id.tvProfileName);
        tvProfileEmail = view.findViewById(R.id.tvProfileEmail);
        layoutGuestAuthButtons = view.findViewById(R.id.layoutGuestAuthButtons);
        btnLogout = view.findViewById(R.id.btnProfileLogout);
        tvPlanStatus = view.findViewById(R.id.tvProfilePlanStatus);
        switchDailyReminder = view.findViewById(R.id.switchDailyReminder);
        btnSyncCloud = view.findViewById(R.id.btnProfileSyncCloud);
        btnSeedSample = view.findViewById(R.id.btnProfileSeedSample);

        view.findViewById(R.id.btnProfileLogin).setOnClickListener(v ->
                startActivity(new Intent(requireContext(), LoginActivity.class)));
        view.findViewById(R.id.btnProfileRegister).setOnClickListener(v ->
                startActivity(new Intent(requireContext(), RegisterActivity.class)));
        view.findViewById(R.id.btnProfileUpgradePro).setOnClickListener(v ->
                startActivity(new Intent(requireContext(), ProUpgradeActivity.class)));

        btnLogout.setOnClickListener(v -> performLogout());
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
            tvProfileName.setText(displayName != null && !displayName.trim().isEmpty()
                    ? displayName : "Thành viên Screen Translate");
            tvProfileEmail.setText(email != null ? email : currentUser.getUid());
            layoutGuestAuthButtons.setVisibility(View.GONE);
            btnLogout.setVisibility(View.VISIBLE);
        } else {
            tvProfileName.setText(R.string.profile_guest_name);
            tvProfileEmail.setText(R.string.profile_guest_email);
            layoutGuestAuthButtons.setVisibility(View.VISIBLE);
            btnLogout.setVisibility(View.GONE);
        }

        suppressReminderSwitch = true;
        switchDailyReminder.setChecked(prefsManager.isDailyReminderEnabled());
        suppressReminderSwitch = false;

        updatePlanUi();
    }

    private void updatePlanUi() {
        if (subscriptionManager.isPro()) {
            long expiresAt = subscriptionManager.getExpiresAtMillis();
            if (expiresAt > 0L) {
                String dateStr = new SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
                        .format(new Date(expiresAt));
                tvPlanStatus.setText(getString(
                        R.string.pro_status_active, subscriptionManager.getPlanCode(), dateStr));
            } else {
                tvPlanStatus.setText(getString(
                        R.string.pro_status_active_lifetime, subscriptionManager.getPlanCode()));
            }
        } else {
            tvPlanStatus.setText(R.string.pro_status_free);
        }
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
        DictionaryModule.getInstance(requireContext()).getVocabRepository()
                .syncNow(new RemoteSyncGateway.SyncCallback() {
                    @Override
                    public void onSuccess() {
                        if (!isAdded()) {
                            return;
                        }
                        btnSyncCloud.setEnabled(true);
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

    @Nullable
    private FirebaseUser getCurrentFirebaseUserSafely() {
        try {
            return FirebaseConfig.getInstance().getAuth().getCurrentUser();
        } catch (Exception e) {
            return null;
        }
    }
}
