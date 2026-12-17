package com.dack.screentranslate.feature_pro_ml.home;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.speech.tts.TextToSpeech;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.dack.screentranslate.R;
import com.dack.screentranslate.common.contract.WordTranslateContract;
import com.dack.screentranslate.common.utils.PrefsManager;
import com.dack.screentranslate.common.utils.TtsLocaleHelper;
import com.dack.screentranslate.feature_dictionary.DictionaryModule;
import com.dack.screentranslate.feature_dictionary.quicksave.QuickSaveWordDialogView;
import com.dack.screentranslate.feature_pro_ml.ml.MlKitTranslateManager;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.textfield.TextInputEditText;

import java.util.Locale;

/**
 * Bảng dịch nhanh văn bản / nội dung sao chép (Clipboard) ngay trong ứng dụng bằng ML Kit Offline,
 * cho phép nghe phát âm, sao chép bản dịch, lưu lịch sử tự động và tách từ lưu vào Anki.
 */
public final class QuickTextTranslateBottomSheet {

    private QuickTextTranslateBottomSheet() {
    }

    public static void show(@NonNull Context context,
                            @NonNull MlKitTranslateManager translateManager) {
        PrefsManager prefs = PrefsManager.getInstance(context);
        String sourceLang = prefs.getSourceLang();
        String targetLang = prefs.getTargetLang();

        BottomSheetDialog dialog = new BottomSheetDialog(context);
        View sheet = LayoutInflater.from(context).inflate(R.layout.home_sheet_quick_translate, null);
        dialog.setContentView(sheet);

        TextView tvLangPair = sheet.findViewById(R.id.tvQuickTextLangPair);
        TextInputEditText etInput = sheet.findViewById(R.id.etQuickTextInput);
        Button btnPaste = sheet.findViewById(R.id.btnQuickTextPaste);
        Button btnRun = sheet.findViewById(R.id.btnQuickTextRun);
        ProgressBar progress = sheet.findViewById(R.id.progressQuickText);
        View layoutResult = sheet.findViewById(R.id.layoutQuickTextResult);
        TextView tvOutput = sheet.findViewById(R.id.tvQuickTextOutput);
        Button btnCopy = sheet.findViewById(R.id.btnQuickTextCopy);
        Button btnSaveVocab = sheet.findViewById(R.id.btnQuickTextSaveVocab);

        tvLangPair.setText(sourceLang.toUpperCase(Locale.ROOT) + " → " + targetLang.toUpperCase(Locale.ROOT));

        final TextToSpeech[] ttsHolder = new TextToSpeech[1];
        final boolean[] ttsReady = {false};
        ttsHolder[0] = new TextToSpeech(context.getApplicationContext(), status -> {
            if (status == TextToSpeech.SUCCESS) {
                ttsReady[0] = true;
            }
        });
        dialog.setOnDismissListener(d -> {
            if (ttsHolder[0] != null) {
                ttsHolder[0].stop();
                ttsHolder[0].shutdown();
                ttsHolder[0] = null;
            }
        });

        sheet.findViewById(R.id.btnQuickTextClose).setOnClickListener(v -> dialog.dismiss());

        btnPaste.setOnClickListener(v -> {
            CharSequence clip = readClipboard(context);
            if (clip == null || clip.toString().trim().isEmpty()) {
                Toast.makeText(context, "Bộ nhớ tạm đang trống.", Toast.LENGTH_SHORT).show();
                return;
            }
            etInput.setText(clip.toString().trim());
            if (etInput.getText() != null) {
                etInput.setSelection(etInput.getText().length());
            }
        });

        sheet.findViewById(R.id.btnQuickTextSpeakSource).setOnClickListener(v -> {
            String text = etInput.getText() != null ? etInput.getText().toString().trim() : "";
            if (text.isEmpty()) {
                Toast.makeText(context, "Nhập câu cần nghe phát âm trước.", Toast.LENGTH_SHORT).show();
                return;
            }
            TtsLocaleHelper.speak(ttsHolder[0], ttsReady[0], text, sourceLang, "quick_text_tts");
        });

        final String[] lastSourceSentence = {""};
        final String[] lastTranslatedSentence = {""};

        btnRun.setOnClickListener(v -> {
            String input = etInput.getText() != null ? etInput.getText().toString().trim() : "";
            if (input.isEmpty()) {
                Toast.makeText(context, "Vui lòng nhập hoặc dán văn bản cần dịch.", Toast.LENGTH_SHORT).show();
                return;
            }
            btnRun.setEnabled(false);
            progress.setVisibility(View.VISIBLE);

            translateManager.translateText(input, sourceLang, targetLang, new WordTranslateContract.TranslateCallback() {
                @Override
                public void onSuccess(@NonNull String translatedText) {
                    if (!dialog.isShowing()) {
                        return;
                    }
                    btnRun.setEnabled(true);
                    progress.setVisibility(View.GONE);
                    lastSourceSentence[0] = input;
                    lastTranslatedSentence[0] = translatedText;
                    layoutResult.setVisibility(View.VISIBLE);
                    tvOutput.setText(translatedText);

                    // Lưu tự động vào lịch sử dịch
                    DictionaryModule.getInstance(context)
                            .getVocabSaveContract()
                            .logTranslationHistory(new com.dack.screentranslate.common.contract.VocabSaveContract.TranslationLogRequest(
                                    input, translatedText, sourceLang, targetLang
                            ));
                }

                @Override
                public void onError(@NonNull Exception e) {
                    if (!dialog.isShowing()) {
                        return;
                    }
                    btnRun.setEnabled(true);
                    progress.setVisibility(View.GONE);
                    Toast.makeText(context,
                            "Không thể dịch (hãy kiểm tra gói ngôn ngữ offline): " + e.getMessage(),
                            Toast.LENGTH_LONG).show();
                }
            });
        });

        btnCopy.setOnClickListener(v -> {
            if (lastTranslatedSentence[0].isEmpty()) {
                return;
            }
            ClipboardManager cm = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("translation", lastTranslatedSentence[0]));
                Toast.makeText(context, "Đã sao chép bản dịch.", Toast.LENGTH_SHORT).show();
            }
        });

        btnSaveVocab.setOnClickListener(v -> {
            String sentence = !lastSourceSentence[0].isEmpty()
                    ? lastSourceSentence[0]
                    : (etInput.getText() != null ? etInput.getText().toString().trim() : "");
            if (sentence.isEmpty()) {
                return;
            }
            QuickSaveWordDialogView.showInDialog(context, sentence, sourceLang, targetLang);
        });

        dialog.show();
    }

    @Nullable
    private static CharSequence readClipboard(@NonNull Context context) {
        ClipboardManager cm = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm == null || !cm.hasPrimaryClip() || cm.getPrimaryClip() == null) {
            return null;
        }
        if (cm.getPrimaryClip().getItemCount() <= 0) {
            return null;
        }
        return cm.getPrimaryClip().getItemAt(0).coerceToText(context);
    }
}
