package com.dack.screentranslate.common.utils;

import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.dack.screentranslate.R;
import com.dack.screentranslate.common.model.enums.CardStatus;
import com.dack.screentranslate.common.model.enums.CardType;

/**
 * Chuẩn hóa nhãn tiếng Việt thân thiện và màu huy hiệu (badge) cho trạng thái thẻ SRS &amp; chiều học Anki.
 */
public final class SrsUiFormatter {

    private SrsUiFormatter() {
    }

    @NonNull
    public static String formatCardStatus(@Nullable CardStatus status, boolean suspended) {
        if (suspended) {
            return "Tạm ẩn";
        }
        if (status == null) {
            return "Thẻ mới";
        }
        switch (status) {
            case REVIEW:
                return "Ôn tập";
            case RELEARNING:
                return "Học lại";
            case NEW:
            default:
                return "Thẻ mới";
        }
    }

    @NonNull
    public static String formatCardType(@Nullable CardType type) {
        if (type == null) {
            return "Từ vựng → Nghĩa";
        }
        switch (type) {
            case BACK_TO_FRONT:
                return "Nghĩa → Nhớ từ";
            case LISTENING:
                return "Nghe → Đoán từ";
            case FRONT_TO_BACK:
            default:
                return "Từ vựng → Nghĩa";
        }
    }

    public static void bindStatusBadge(@NonNull TextView badgeView,
                                       @Nullable CardStatus status,
                                       boolean suspended) {
        badgeView.setText(formatCardStatus(status, suspended));
        if (suspended) {
            badgeView.setBackgroundResource(R.drawable.bg_status_pill_neutral);
            badgeView.setTextColor(badgeView.getContext().getColor(R.color.text_secondary));
            return;
        }
        if (status == CardStatus.REVIEW) {
            badgeView.setBackgroundResource(R.drawable.bg_status_pill_success);
            badgeView.setTextColor(badgeView.getContext().getColor(R.color.status_success));
        } else if (status == CardStatus.RELEARNING) {
            badgeView.setBackgroundResource(R.drawable.bg_status_pill_warning);
            badgeView.setTextColor(badgeView.getContext().getColor(R.color.status_warning));
        } else {
            badgeView.setBackgroundResource(R.drawable.pro_badge_pill_free);
            badgeView.setTextColor(badgeView.getContext().getColor(R.color.brand_primary_dark));
        }
    }
}
