package com.dack.screentranslate.common.main;

import android.os.Bundle;

import androidx.activity.EdgeToEdge;
import androidx.annotation.IdRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentTransaction;

import com.dack.screentranslate.R;
import com.dack.screentranslate.common.utils.PrefsManager;
import com.dack.screentranslate.common.utils.WindowInsetsHelper;
import com.dack.screentranslate.feature_anki.ui.StudyFragment;
import com.dack.screentranslate.feature_dictionary.DictionaryModule;
import com.dack.screentranslate.feature_dictionary.ui.DictionaryFragment;
import com.dack.screentranslate.feature_overlay.service.ScreenTranslateService;
import com.dack.screentranslate.feature_pro_ml.home.HomeFragment;
import com.dack.screentranslate.feature_pro_ml.ml.MlKitTranslateManager;
import com.dack.screentranslate.feature_pro_ml.pro.ProfileFragment;
import com.google.android.material.bottomnavigation.BottomNavigationView;

/**
 * Màn hình chính chứa thanh điều hướng 4 tab:
 * Trang chủ (TV2 + TV1) · Từ điển (TV3) · Học Anki (TV4) · Hồ sơ (TV2).
 */
public class MainActivity extends AppCompatActivity {

    public static final String EXTRA_OPEN_TAB_ID = "extra_open_tab_id";
    private static final String KEY_SELECTED_TAB = "selected_tab_id";
    private static final String TAG_HOME = "tab_home";
    private static final String TAG_DICTIONARY = "tab_dictionary";
    private static final String TAG_STUDY = "tab_study";
    private static final String TAG_PROFILE = "tab_profile";

    private BottomNavigationView bottomNavigationView;
    private MlKitTranslateManager sharedTranslator;

    @IdRes
    private int currentTabId = R.id.nav_home;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        PrefsManager.getInstance(this).applySavedTheme();
        super.onCreate(savedInstanceState);
        setContentView(R.layout.common_activity_main);

        // Nối bộ dịch ML Kit (TV2) vào DictionaryModule (TV3) để tra từ có dịch fallback offline
        sharedTranslator = new MlKitTranslateManager();
        DictionaryModule.getInstance(this).registerWordTranslator(sharedTranslator);

        bottomNavigationView = findViewById(R.id.bottomNavigationView);
        setupEdgeToEdge();

        bottomNavigationView.setOnItemSelectedListener(item -> {
            switchTab(item.getItemId());
            return true;
        });

        if (savedInstanceState != null) {
            currentTabId = savedInstanceState.getInt(KEY_SELECTED_TAB, R.id.nav_home);
        } else if (getIntent() != null && getIntent().hasExtra(EXTRA_OPEN_TAB_ID)) {
            currentTabId = getIntent().getIntExtra(EXTRA_OPEN_TAB_ID, R.id.nav_home);
        }
        bottomNavigationView.setSelectedItemId(currentTabId);
        switchTab(currentTabId);
    }

    @Override
    protected void onResume() {
        super.onResume();
        ScreenTranslateService.notifyAppVisibility(this, true);
    }

    @Override
    protected void onPause() {
        super.onPause();
        ScreenTranslateService.notifyAppVisibility(this, false);
    }

    private void setupEdgeToEdge() {
        EdgeToEdge.enable(this);
        WindowInsetsHelper.applyBottomInset(bottomNavigationView, false);
    }

    public void navigateToTab(@IdRes int tabId) {
        if (bottomNavigationView != null) {
            bottomNavigationView.setSelectedItemId(tabId);
        } else {
            switchTab(tabId);
        }
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(KEY_SELECTED_TAB, currentTabId);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (sharedTranslator != null) {
            DictionaryModule.getInstance(this).registerWordTranslator(null);
            sharedTranslator.close();
            sharedTranslator = null;
        }
    }

    private void switchTab(@IdRes int tabId) {
        currentTabId = tabId;
        String targetTag = resolveTag(tabId);

        FragmentTransaction tx = getSupportFragmentManager().beginTransaction();
        for (Fragment existing : getSupportFragmentManager().getFragments()) {
            if (existing != null && existing.isAdded() && !targetTag.equals(existing.getTag())) {
                tx.hide(existing);
            }
        }

        Fragment target = getSupportFragmentManager().findFragmentByTag(targetTag);
        if (target == null) {
            target = createFragmentForTab(tabId);
            tx.add(R.id.mainFragmentContainer, target, targetTag);
        } else {
            tx.show(target);
        }
        tx.commitAllowingStateLoss();
    }

    @NonNull
    private String resolveTag(@IdRes int tabId) {
        if (tabId == R.id.nav_dictionary) {
            return TAG_DICTIONARY;
        }
        if (tabId == R.id.nav_study) {
            return TAG_STUDY;
        }
        if (tabId == R.id.nav_profile) {
            return TAG_PROFILE;
        }
        return TAG_HOME;
    }

    @NonNull
    private Fragment createFragmentForTab(@IdRes int tabId) {
        if (tabId == R.id.nav_dictionary) {
            return new DictionaryFragment();
        }
        if (tabId == R.id.nav_study) {
            return new StudyFragment();
        }
        if (tabId == R.id.nav_profile) {
            return new ProfileFragment();
        }
        return new HomeFragment();
    }
}
