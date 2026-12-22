package com.dack.screentranslate.feature_anki.srs;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Locale;
import java.util.Objects;

/**
 * Cấu hình cá nhân hóa thuật toán lặp lại ngắt quãng (SRS) cho từng người dùng.
 * Cho phép chọn nhịp độ ôn tập (Ôn gấp / Chuẩn / Thong thả) hoặc tự tùy chỉnh
 * số ngày quay lại ban đầu (Khó / Tốt / Dễ), hệ số giãn cách và giới hạn ngày tối đa.
 */
public final class SrsConfig {

    public static final int MIN_INITIAL_DAYS = 1;
    public static final int MAX_HARD_DAYS = 30;
    public static final int MAX_MEDIUM_DAYS = 60;
    public static final int MAX_EASY_DAYS = 90;

    public static final double MIN_INTERVAL_MODIFIER = 0.50;
    public static final double MAX_INTERVAL_MODIFIER = 2.00;
    public static final double DEFAULT_INTERVAL_MODIFIER = 1.00;

    public static final int MIN_MAX_INTERVAL_DAYS = 7;
    public static final int MAX_MAX_INTERVAL_DAYS = 365;
    public static final int DEFAULT_MAX_INTERVAL_DAYS = 180;

    public static final int DEFAULT_HARD_DAYS = 1;
    public static final int DEFAULT_MEDIUM_DAYS = 3;
    public static final int DEFAULT_EASY_DAYS = 5;

    private static final double MODIFIER_EPSILON = 0.005;

    public enum PacePreset {
        INTENSIVE(
                "INTENSIVE",
                "Ôn gấp",
                "Ôn gấp · Thi cử",
                "Quay lại thường xuyên hơn để nhớ chắc trong thời gian ngắn",
                1, 2, 3, 0.70, 30
        ),
        STANDARD(
                "STANDARD",
                "Chuẩn",
                "Chuẩn · Cân bằng",
                "Cân bằng giữa khả năng ghi nhớ lâu dài và số thẻ mỗi ngày",
                1, 3, 5, 1.00, 180
        ),
        RELAXED(
                "RELAXED",
                "Thong thả",
                "Thong thả · Dài hạn",
                "Giãn khoảng ngày rộng hơn để học nhẹ nhàng, ít áp lực",
                2, 4, 7, 1.30, 365
        ),
        CUSTOM(
                "CUSTOM",
                "Tùy chỉnh",
                "Tự tùy chỉnh",
                "Cá nhân hóa số ngày quay lại và hệ số giãn cách theo nhu cầu riêng",
                DEFAULT_HARD_DAYS, DEFAULT_MEDIUM_DAYS, DEFAULT_EASY_DAYS,
                DEFAULT_INTERVAL_MODIFIER, DEFAULT_MAX_INTERVAL_DAYS
        );

        private final String key;
        private final String shortLabel;
        private final String displayName;
        private final String description;
        private final int hardDays;
        private final int mediumDays;
        private final int easyDays;
        private final double intervalModifier;
        private final int maxIntervalDays;

        PacePreset(String key,
                   String shortLabel,
                   String displayName,
                   String description,
                   int hardDays,
                   int mediumDays,
                   int easyDays,
                   double intervalModifier,
                   int maxIntervalDays) {
            this.key = key;
            this.shortLabel = shortLabel;
            this.displayName = displayName;
            this.description = description;
            this.hardDays = hardDays;
            this.mediumDays = mediumDays;
            this.easyDays = easyDays;
            this.intervalModifier = intervalModifier;
            this.maxIntervalDays = maxIntervalDays;
        }

        @NonNull
        public String getKey() {
            return key;
        }

        @NonNull
        public String getShortLabel() {
            return shortLabel;
        }

        @NonNull
        public String getDisplayName() {
            return displayName;
        }

        @NonNull
        public String getDescription() {
            return description;
        }

        public int getHardDays() {
            return hardDays;
        }

        public int getMediumDays() {
            return mediumDays;
        }

        public int getEasyDays() {
            return easyDays;
        }

        public double getIntervalModifier() {
            return intervalModifier;
        }

        public int getMaxIntervalDays() {
            return maxIntervalDays;
        }

        @NonNull
        public static PacePreset fromKey(@Nullable String rawKey) {
            if (rawKey == null || rawKey.trim().isEmpty()) {
                return STANDARD;
            }
            String normalized = rawKey.trim().toUpperCase(Locale.ROOT);
            for (PacePreset preset : values()) {
                if (preset.key.equals(normalized)) {
                    return preset;
                }
            }
            return STANDARD;
        }
    }

    private final PacePreset preset;
    private final int hardDays;
    private final int mediumDays;
    private final int easyDays;
    private final double intervalModifier;
    private final int maxIntervalDays;

    private SrsConfig(@NonNull PacePreset preset,
                      int hardDays,
                      int mediumDays,
                      int easyDays,
                      double intervalModifier,
                      int maxIntervalDays) {
        int clampedMax = clampInt(maxIntervalDays, MIN_MAX_INTERVAL_DAYS, MAX_MAX_INTERVAL_DAYS);
        int clampedHard = clampInt(hardDays, MIN_INITIAL_DAYS, Math.min(MAX_HARD_DAYS, clampedMax));
        int clampedMedium = clampInt(Math.max(clampedHard, mediumDays), MIN_INITIAL_DAYS, Math.min(MAX_MEDIUM_DAYS, clampedMax));
        int clampedEasy = clampInt(Math.max(clampedMedium, easyDays), MIN_INITIAL_DAYS, Math.min(MAX_EASY_DAYS, clampedMax));
        double clampedModifier = roundToTwoDecimals(clampDouble(intervalModifier, MIN_INTERVAL_MODIFIER, MAX_INTERVAL_MODIFIER));

        this.hardDays = clampedHard;
        this.mediumDays = clampedMedium;
        this.easyDays = clampedEasy;
        this.intervalModifier = clampedModifier;
        this.maxIntervalDays = clampedMax;
        this.preset = resolvePreset(preset, clampedHard, clampedMedium, clampedEasy, clampedModifier, clampedMax);
    }

    @NonNull
    public static SrsConfig standard() {
        return fromPreset(PacePreset.STANDARD);
    }

    @NonNull
    public static SrsConfig fromPreset(@Nullable PacePreset preset) {
        PacePreset resolved = preset != null ? preset : PacePreset.STANDARD;
        return new SrsConfig(
                resolved,
                resolved.getHardDays(),
                resolved.getMediumDays(),
                resolved.getEasyDays(),
                resolved.getIntervalModifier(),
                resolved.getMaxIntervalDays()
        );
    }

    @NonNull
    public static SrsConfig custom(int hardDays,
                                   int mediumDays,
                                   int easyDays,
                                   double intervalModifier,
                                   int maxIntervalDays) {
        return new SrsConfig(
                PacePreset.CUSTOM,
                hardDays,
                mediumDays,
                easyDays,
                intervalModifier,
                maxIntervalDays
        );
    }

    @NonNull
    public static SrsConfig of(@Nullable String presetKey,
                               int hardDays,
                               int mediumDays,
                               int easyDays,
                               double intervalModifier,
                               int maxIntervalDays) {
        PacePreset parsed = PacePreset.fromKey(presetKey);
        return new SrsConfig(parsed, hardDays, mediumDays, easyDays, intervalModifier, maxIntervalDays);
    }

    @NonNull
    public PacePreset getPreset() {
        return preset;
    }

    public int getHardDays() {
        return hardDays;
    }

    public int getMediumDays() {
        return mediumDays;
    }

    public int getEasyDays() {
        return easyDays;
    }

    public double getIntervalModifier() {
        return intervalModifier;
    }

    public int getModifierPercent() {
        return (int) Math.round(intervalModifier * 100.0);
    }

    public int getMaxIntervalDays() {
        return maxIntervalDays;
    }

    public boolean isStandardDefault() {
        return preset == PacePreset.STANDARD;
    }

    @NonNull
    private static PacePreset resolvePreset(@NonNull PacePreset requested,
                                            int hardDays,
                                            int mediumDays,
                                            int easyDays,
                                            double intervalModifier,
                                            int maxIntervalDays) {
        for (PacePreset candidate : new PacePreset[]{PacePreset.INTENSIVE, PacePreset.STANDARD, PacePreset.RELAXED}) {
            if (matchesPreset(candidate, hardDays, mediumDays, easyDays, intervalModifier, maxIntervalDays)) {
                return candidate;
            }
        }
        return PacePreset.CUSTOM;
    }

    private static boolean matchesPreset(@NonNull PacePreset candidate,
                                         int hardDays,
                                         int mediumDays,
                                         int easyDays,
                                         double intervalModifier,
                                         int maxIntervalDays) {
        return candidate.getHardDays() == hardDays
                && candidate.getMediumDays() == mediumDays
                && candidate.getEasyDays() == easyDays
                && candidate.getMaxIntervalDays() == maxIntervalDays
                && Math.abs(candidate.getIntervalModifier() - intervalModifier) <= MODIFIER_EPSILON;
    }

    private static int clampInt(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static double clampDouble(double value, double min, double max) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return DEFAULT_INTERVAL_MODIFIER;
        }
        return Math.max(min, Math.min(max, value));
    }

    private static double roundToTwoDecimals(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof SrsConfig)) {
            return false;
        }
        SrsConfig that = (SrsConfig) o;
        return hardDays == that.hardDays
                && mediumDays == that.mediumDays
                && easyDays == that.easyDays
                && Double.compare(that.intervalModifier, intervalModifier) == 0
                && maxIntervalDays == that.maxIntervalDays
                && preset == that.preset;
    }

    @Override
    public int hashCode() {
        return Objects.hash(preset, hardDays, mediumDays, easyDays, intervalModifier, maxIntervalDays);
    }

    @NonNull
    @Override
    public String toString() {
        return "SrsConfig{"
                + "preset=" + preset.getKey()
                + ", hardDays=" + hardDays
                + ", mediumDays=" + mediumDays
                + ", easyDays=" + easyDays
                + ", intervalModifier=" + intervalModifier
                + ", maxIntervalDays=" + maxIntervalDays
                + '}';
    }
}
