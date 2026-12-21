package com.dack.screentranslate.feature_dictionary.ui;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.dack.screentranslate.R;
import com.dack.screentranslate.feature_dictionary.domain.tokenizer.WordToken;
import com.dack.screentranslate.feature_dictionary.domain.tokenizer.WordTokenizer;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.textfield.TextInputEditText;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Hộp thoại chọn văn bản sau khi quét OCR bằng Camera hoặc ảnh thư viện:
 * cho phép chỉnh sửa nhẹ câu nhận diện, chạm nhanh 1 từ để tra từ điển, hoặc dùng toàn bộ câu để dịch.
 */
public final class OcrTextPickerDialog {

    private static final int MAX_WORD_CHIPS = 40;

    private OcrTextPickerDialog() {
    }

    @NonNull
    public static BottomSheetDialog show(@NonNull Context context,
                                         @NonNull String recognizedText,
                                         @Nullable String fullTextButtonLabel,
                                         @Nullable Consumer<String> onSelectWord,
                                         @Nullable Consumer<String> onUseFullText) {
        BottomSheetDialog dialog = new BottomSheetDialog(context);
        View content = LayoutInflater.from(context).inflate(R.layout.dict_dialog_ocr_picker, null);
        dialog.setContentView(content);

        TextInputEditText etFullText = content.findViewById(R.id.etOcrFullText);
        TextView tvWordsLabel = content.findViewById(R.id.tvOcrWordChipsLabel);
        ChipGroup chipGroup = content.findViewById(R.id.chipGroupOcrWords);
        MaterialButton btnUseFull = content.findViewById(R.id.btnOcrUseFullText);
        View btnClose = content.findViewById(R.id.btnOcrPickerClose);

        etFullText.setText(recognizedText);
        btnClose.setOnClickListener(v -> dialog.dismiss());

        if (fullTextButtonLabel != null && !fullTextButtonLabel.trim().isEmpty()) {
            btnUseFull.setText(fullTextButtonLabel.trim());
        }
        if (onUseFullText == null) {
            btnUseFull.setVisibility(View.GONE);
        } else {
            btnUseFull.setOnClickListener(v -> {
                String value = etFullText.getText() != null ? etFullText.getText().toString().trim() : "";
                dialog.dismiss();
                if (!value.isEmpty()) {
                    onUseFullText.accept(value);
                }
            });
        }

        if (onSelectWord == null) {
            tvWordsLabel.setVisibility(View.GONE);
            chipGroup.setVisibility(View.GONE);
        } else {
            List<WordToken> tokens = WordTokenizer.tokenize(recognizedText);
            Set<String> uniqueWords = new LinkedHashSet<>();
            for (WordToken token : tokens) {
                String display = token.getDisplayText().trim();
                if (!display.isEmpty()) {
                    uniqueWords.add(display);
                }
                if (uniqueWords.size() >= MAX_WORD_CHIPS) {
                    break;
                }
            }
            if (uniqueWords.isEmpty()) {
                tvWordsLabel.setVisibility(View.GONE);
                chipGroup.setVisibility(View.GONE);
            } else {
                tvWordsLabel.setVisibility(View.VISIBLE);
                chipGroup.setVisibility(View.VISIBLE);
                for (String word : uniqueWords) {
                    Chip chip = new Chip(context);
                    chip.setText(word);
                    chip.setCheckable(false);
                    chip.setClickable(true);
                    chip.setEnsureMinTouchTargetSize(false);
                    chip.setOnClickListener(v -> {
                        dialog.dismiss();
                        onSelectWord.accept(word);
                    });
                    chipGroup.addView(chip);
                }
            }
        }

        dialog.show();
        dialog.getBehavior().setSkipCollapsed(true);
        dialog.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        return dialog;
    }
}
