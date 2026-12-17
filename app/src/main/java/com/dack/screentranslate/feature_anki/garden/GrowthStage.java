package com.dack.screentranslate.feature_anki.garden;

import androidx.annotation.NonNull;

/**
 * 5 giai đoạn sinh trưởng trực quan của mỗi loài cây trong Khu vườn từ vựng.
 */
public enum GrowthStage {
    SEED(0, "Hạt giống"),
    SPROUT(1, "Nảy mầm"),
    SAPLING(2, "Cây non"),
    MATURE(3, "Trưởng thành"),
    BLOOMING(4, "Nở rộ");

    private final int levelIndex;
    @NonNull
    private final String vietnameseTitle;

    GrowthStage(int levelIndex, @NonNull String vietnameseTitle) {
        this.levelIndex = levelIndex;
        this.vietnameseTitle = vietnameseTitle;
    }

    public int getLevelIndex() {
        return levelIndex;
    }

    @NonNull
    public String getVietnameseTitle() {
        return vietnameseTitle;
    }

    @NonNull
    public static GrowthStage fromProgress(int currentDrops, int dropsToBloom) {
        if (dropsToBloom <= 0 || currentDrops >= dropsToBloom) {
            return BLOOMING;
        }
        int safeDrops = Math.max(0, currentDrops);
        int pct = (safeDrops * 100) / dropsToBloom;
        if (pct < 20) {
            return SEED;
        }
        if (pct < 45) {
            return SPROUT;
        }
        if (pct < 75) {
            return SAPLING;
        }
        return MATURE;
    }
}
