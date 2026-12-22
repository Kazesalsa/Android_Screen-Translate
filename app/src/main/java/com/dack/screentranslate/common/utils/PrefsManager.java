package com.dack.screentranslate.common.utils;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatDelegate;

import com.dack.screentranslate.feature_anki.srs.SrsConfig;

/**
 * Tiện ích lưu trữ các tùy chọn cấu hình cục bộ bằng {@link SharedPreferences}:
 * cặp ngôn ngữ nguồn/đích, chế độ Auto-Translate, nhắc ôn tập Anki, lịch SRS cá nhân hóa và giao diện Sáng/Tối.
 */
public final class PrefsManager {

    private static final String PREFS_NAME = "screen_translate_prefs";
    private static final String KEY_SOURCE_LANG = "source_lang";
    private static final String KEY_TARGET_LANG = "target_lang";
    private static final String KEY_AUTO_TRANSLATE = "auto_translate";
    private static final String KEY_AUTO_INTERVAL_MS = "auto_interval_ms";
    private static final String KEY_DAILY_REMINDER = "daily_reminder";
    private static final String KEY_THEME_MODE = "theme_mode";
    private static final String KEY_DAILY_NEW_LIMIT = "daily_new_limit";
    private static final String KEY_DAILY_REVIEW_LIMIT = "daily_review_limit";
    private static final String KEY_SRS_PACE_PRESET = "srs_pace_preset";
    private static final String KEY_SRS_HARD_DAYS = "srs_hard_days";
    private static final String KEY_SRS_MEDIUM_DAYS = "srs_medium_days";
    private static final String KEY_SRS_EASY_DAYS = "srs_easy_days";
    private static final String KEY_SRS_INTERVAL_MODIFIER_PCT = "srs_interval_modifier_pct";
    private static final String KEY_SRS_MAX_INTERVAL_DAYS = "srs_max_interval_days";

    public static final String DEFAULT_SOURCE_LANG = "en";
    public static final String DEFAULT_TARGET_LANG = "vi";
    public static final long DEFAULT_AUTO_INTERVAL_MS = 1_500L;
    public static final int DEFAULT_DAILY_NEW_LIMIT = 20;
    public static final int DEFAULT_DAILY_REVIEW_LIMIT = 200;

    private static volatile PrefsManager instance;
    private final SharedPreferences prefs;

    private PrefsManager(@NonNull Context context) {
        this.prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    @NonNull
    public static PrefsManager getInstance(@NonNull Context context) {
        if (instance == null) {
            synchronized (PrefsManager.class) {
                if (instance == null) {
                    instance = new PrefsManager(context);
                }
            }
        }
        return instance;
    }

    @NonNull
    public String getSourceLang() {
        return prefs.getString(KEY_SOURCE_LANG, DEFAULT_SOURCE_LANG);
    }

    public void setSourceLang(@NonNull String sourceLang) {
        prefs.edit().putString(KEY_SOURCE_LANG, sourceLang.trim()).apply();
    }

    @NonNull
    public String getTargetLang() {
        return prefs.getString(KEY_TARGET_LANG, DEFAULT_TARGET_LANG);
    }

    public void setTargetLang(@NonNull String targetLang) {
        prefs.edit().putString(KEY_TARGET_LANG, targetLang.trim()).apply();
    }

    public boolean isAutoTranslateEnabled() {
        return prefs.getBoolean(KEY_AUTO_TRANSLATE, false);
    }

    public void setAutoTranslateEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_AUTO_TRANSLATE, enabled).apply();
    }

    public long getAutoIntervalMs() {
        return prefs.getLong(KEY_AUTO_INTERVAL_MS, DEFAULT_AUTO_INTERVAL_MS);
    }

    public void setAutoIntervalMs(long intervalMs) {
        prefs.edit().putLong(KEY_AUTO_INTERVAL_MS, Math.max(500L, intervalMs)).apply();
    }

    public boolean isDailyReminderEnabled() {
        return prefs.getBoolean(KEY_DAILY_REMINDER, false);
    }

    public void setDailyReminderEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_DAILY_REMINDER, enabled).apply();
    }

    public int getDailyNewLimit() {
        return prefs.getInt(KEY_DAILY_NEW_LIMIT, DEFAULT_DAILY_NEW_LIMIT);
    }

    public void setDailyNewLimit(int limit) {
        prefs.edit().putInt(KEY_DAILY_NEW_LIMIT, Math.max(0, limit)).apply();
    }

    public int getDailyReviewLimit() {
        return prefs.getInt(KEY_DAILY_REVIEW_LIMIT, DEFAULT_DAILY_REVIEW_LIMIT);
    }

    public void setDailyReviewLimit(int limit) {
        prefs.edit().putInt(KEY_DAILY_REVIEW_LIMIT, Math.max(0, limit)).apply();
    }

    @NonNull
    public SrsConfig getSrsConfig() {
        String presetKey = prefs.getString(KEY_SRS_PACE_PRESET, SrsConfig.PacePreset.STANDARD.getKey());
        int hardDays = prefs.getInt(KEY_SRS_HARD_DAYS, SrsConfig.DEFAULT_HARD_DAYS);
        int mediumDays = prefs.getInt(KEY_SRS_MEDIUM_DAYS, SrsConfig.DEFAULT_MEDIUM_DAYS);
        int easyDays = prefs.getInt(KEY_SRS_EASY_DAYS, SrsConfig.DEFAULT_EASY_DAYS);
        int modifierPct = prefs.getInt(KEY_SRS_INTERVAL_MODIFIER_PCT, 100);
        int maxIntervalDays = prefs.getInt(KEY_SRS_MAX_INTERVAL_DAYS, SrsConfig.DEFAULT_MAX_INTERVAL_DAYS);
        return SrsConfig.of(presetKey, hardDays, mediumDays, easyDays, modifierPct / 100.0, maxIntervalDays);
    }

    public void setSrsConfig(@Nullable SrsConfig config) {
        SrsConfig resolved = config != null ? config : SrsConfig.standard();
        prefs.edit()
                .putString(KEY_SRS_PACE_PRESET, resolved.getPreset().getKey())
                .putInt(KEY_SRS_HARD_DAYS, resolved.getHardDays())
                .putInt(KEY_SRS_MEDIUM_DAYS, resolved.getMediumDays())
                .putInt(KEY_SRS_EASY_DAYS, resolved.getEasyDays())
                .putInt(KEY_SRS_INTERVAL_MODIFIER_PCT, resolved.getModifierPercent())
                .putInt(KEY_SRS_MAX_INTERVAL_DAYS, resolved.getMaxIntervalDays())
                .apply();
    }

    public int getThemeMode() {
        return prefs.getInt(KEY_THEME_MODE, AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
    }

    public void setThemeMode(int mode) {
        prefs.edit().putInt(KEY_THEME_MODE, mode).apply();
        AppCompatDelegate.setDefaultNightMode(mode);
    }

    public void applySavedTheme() {
        AppCompatDelegate.setDefaultNightMode(getThemeMode());
    }
}
