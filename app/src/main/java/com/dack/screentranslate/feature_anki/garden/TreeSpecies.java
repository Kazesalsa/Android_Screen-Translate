package com.dack.screentranslate.feature_anki.garden;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Bộ sưu tập 6 loài cây trong Khu vườn từ vựng, mở khóa dần theo tổng Giọt sương tích lũy khi học tiếng Anh.
 */
public enum TreeSpecies {
    OAK_EMERALD(
            "oak_emerald",
            "Sồi Ngọc Lục Bảo",
            "Tán tròn xanh mướt · Khởi đầu",
            0,
            50,
            0xFF059669,
            0xFF34D399,
            0xFF78350F,
            0xFFF59E0B
    ),
    SAKURA_BLOSSOM(
            "sakura_blossom",
            "Anh Đào Sakura",
            "Hoa hồng phấn bay trong gió",
            30,
            80,
            0xFFEC4899,
            0xFFF9A8D4,
            0xFF573326,
            0xFFFDF2F8
    ),
    BAMBOO_JADE(
            "bamboo_jade",
            "Trúc Ngọc Thanh Khiết",
            "Thân đốt vươn cao bền bỉ",
            80,
            100,
            0xFF0D9488,
            0xFF5EEAD4,
            0xFF0F766E,
            0xFFFDE047
    ),
    SUNFLOWER_SOLAR(
            "sunflower_solar",
            "Hướng Dương Tỏa Nắng",
            "Đài hoa rực rỡ hướng mặt trời",
            140,
            120,
            0xFF16A34A,
            0xFF4ADE80,
            0xFF15803D,
            0xFFF59E0B
    ),
    NORDIC_PINE(
            "nordic_pine",
            "Thông Tuyết Bắc Âu",
            "Tán tháp xanh lam phủ tuyết",
            220,
            150,
            0xFF0F766E,
            0xFF2DD4BF,
            0xFF451A03,
            0xFFE0F2FE
    ),
    GOLDEN_BONSAI(
            "golden_bonsai",
            "Bonsai Cổ Thụ Ánh Kim",
            "Dáng bonsai huyền thoại · Quý hiếm",
            320,
            200,
            0xFFD97706,
            0xFFFCD34D,
            0xFF5C2D16,
            0xFFFEF08A
    );

    @NonNull
    private final String id;
    @NonNull
    private final String displayName;
    @NonNull
    private final String traitLabel;
    private final int unlockTotalDrops;
    private final int dropsToBloom;
    private final int canopyPrimaryColor;
    private final int canopyHighlightColor;
    private final int trunkColor;
    private final int bloomAccentColor;

    TreeSpecies(@NonNull String id,
                @NonNull String displayName,
                @NonNull String traitLabel,
                int unlockTotalDrops,
                int dropsToBloom,
                int canopyPrimaryColor,
                int canopyHighlightColor,
                int trunkColor,
                int bloomAccentColor) {
        this.id = id;
        this.displayName = displayName;
        this.traitLabel = traitLabel;
        this.unlockTotalDrops = unlockTotalDrops;
        this.dropsToBloom = dropsToBloom;
        this.canopyPrimaryColor = canopyPrimaryColor;
        this.canopyHighlightColor = canopyHighlightColor;
        this.trunkColor = trunkColor;
        this.bloomAccentColor = bloomAccentColor;
    }

    @NonNull
    public String getId() {
        return id;
    }

    @NonNull
    public String getDisplayName() {
        return displayName;
    }

    @NonNull
    public String getTraitLabel() {
        return traitLabel;
    }

    public int getUnlockTotalDrops() {
        return unlockTotalDrops;
    }

    public int getDropsToBloom() {
        return dropsToBloom;
    }

    public int getCanopyPrimaryColor() {
        return canopyPrimaryColor;
    }

    public int getCanopyHighlightColor() {
        return canopyHighlightColor;
    }

    public int getTrunkColor() {
        return trunkColor;
    }

    public int getBloomAccentColor() {
        return bloomAccentColor;
    }

    @NonNull
    public static TreeSpecies fromId(@Nullable String rawId) {
        if (rawId != null) {
            for (TreeSpecies species : values()) {
                if (species.id.equalsIgnoreCase(rawId.trim())) {
                    return species;
                }
            }
        }
        return OAK_EMERALD;
    }
}
