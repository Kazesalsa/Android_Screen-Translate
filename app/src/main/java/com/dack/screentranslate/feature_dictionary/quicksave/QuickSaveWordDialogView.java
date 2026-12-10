package com.dack.screentranslate.feature_dictionary.quicksave;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.PixelFormat;
import android.speech.tts.TextToSpeech;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.WindowManager;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ProgressBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.dack.screentranslate.R;
import com.dack.screentranslate.common.contract.VocabSaveContract;
import com.dack.screentranslate.common.model.Deck;
import com.dack.screentranslate.feature_dictionary.DictionaryModule;
import com.dack.screentranslate.feature_dictionary.domain.lookup.LookupResponse;
import com.dack.screentranslate.feature_dictionary.domain.tokenizer.WordToken;
import com.dack.screentranslate.feature_dictionary.viewmodel.ResultCallback;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Popup tách từ, tra từ điển và lưu nhanh vào Từ điển cá nhân (TV3).
 * Hoạt động linh hoạt cả trên Overlay ({@link WindowManager}) khi đang chạy Service
 * lẫn dạng {@link AlertDialog} khi mở từ Lịch sử dịch hoặc Tab Từ điển.
 */
public class QuickSaveWordDialogView extends FrameLayout {

    private final QuickSaveController controller;
    private final String contextSentence;
    private final String sourceLang;
    private final String targetLang;
    @Nullable
    private final Runnable onCloseAction;

    private final TextView tvContext;
    private final ChipGroup chipGroupTokens;
    private final ProgressBar progressLookup;
    private final View layoutLookupResult;
    private final TextView tvLookupWord;
    private final TextView tvLookupMeta;
    private final TextView tvLookupMeaning;
    private final TextView tvLookupExample;
    private final TextView tvSaveStatus;
    private final Spinner spinnerDeck;
    private final Button btnConfirmSave;

    private final List<Deck> availableDecks = new ArrayList<>();
    @Nullable
    private LookupResponse currentLookup;
    @Nullable
    private String currentWord;
    @Nullable
    private TextToSpeech textToSpeech;
    private boolean ttsReady = false;

    public QuickSaveWordDialogView(@NonNull Context context,
                                   @NonNull String contextSentence,
                                   @NonNull String sourceLang,
                                   @NonNull String targetLang,
                                   @Nullable Runnable onCloseAction) {
        super(wrapMaterialTheme(context));
        this.controller = DictionaryModule.getInstance(context).getQuickSaveController();
        this.contextSentence = contextSentence.trim();
        this.sourceLang = sourceLang;
        this.targetLang = targetLang;
        this.onCloseAction = onCloseAction;

        LayoutInflater.from(getContext()).inflate(R.layout.dict_dialog_quick_save, this, true);

        tvContext = findViewById(R.id.tvQuickSaveContext);
        chipGroupTokens = findViewById(R.id.chipGroupTokens);
        progressLookup = findViewById(R.id.progressQuickLookup);
        layoutLookupResult = findViewById(R.id.layoutQuickLookupResult);
        tvLookupWord = findViewById(R.id.tvQuickLookupWord);
        tvLookupMeta = findViewById(R.id.tvQuickLookupMeta);
        tvLookupMeaning = findViewById(R.id.tvQuickLookupMeaning);
        tvLookupExample = findViewById(R.id.tvQuickLookupExample);
        tvSaveStatus = findViewById(R.id.tvQuickSaveStatus);
        spinnerDeck = findViewById(R.id.spinnerQuickSaveDeck);
        btnConfirmSave = findViewById(R.id.btnQuickSaveConfirm);

        tvContext.setText(this.contextSentence);

        findViewById(R.id.btnQuickSaveClose).setOnClickListener(v -> dismiss());
        findViewById(R.id.btnQuickSpeak).setOnClickListener(v -> speakCurrentWord());
        btnConfirmSave.setOnClickListener(v -> saveSelectedWord());

        initTts(context.getApplicationContext());
        loadDecks();
        populateTokens();
    }

    /**
     * Hiển thị popup trực tiếp dưới dạng cửa sổ nổi ({@code TYPE_APPLICATION_OVERLAY}) từ Overlay Service.
     */
    @NonNull
    public static QuickSaveWordDialogView showAsOverlay(@NonNull Context serviceContext,
                                                        @NonNull String sentence,
                                                        @NonNull String sourceLang,
                                                        @NonNull String targetLang,
                                                        @Nullable Runnable onDismissed) {
        WindowManager windowManager = (WindowManager) serviceContext.getSystemService(Context.WINDOW_SERVICE);
        final QuickSaveWordDialogView[] holder = new QuickSaveWordDialogView[1];

        Runnable closeRunnable = () -> {
            QuickSaveWordDialogView view = holder[0];
            if (view != null && windowManager != null) {
                try {
                    windowManager.removeView(view);
                } catch (IllegalArgumentException ignored) {
                    // View đã bị gỡ trước đó
                }
            }
            if (onDismissed != null) {
                onDismissed.run();
            }
        };

        QuickSaveWordDialogView dialogView = new QuickSaveWordDialogView(
                serviceContext, sentence, sourceLang, targetLang, closeRunnable);
        holder[0] = dialogView;

        if (windowManager != null) {
            int screenWidth = serviceContext.getResources().getDisplayMetrics().widthPixels;
            int width = (int) (screenWidth * 0.92f);
            WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                    width,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_DIM_BEHIND,
                    PixelFormat.TRANSLUCENT
            );
            params.gravity = Gravity.CENTER;
            params.dimAmount = 0.45f;
            windowManager.addView(dialogView, params);
        }

        return dialogView;
    }

    /**
     * Hiển thị popup dạng {@link AlertDialog} trong Activity/Fragment (Lịch sử dịch, Từ điển).
     */
    public static void showInDialog(@NonNull Context activityContext,
                                    @NonNull String sentence,
                                    @NonNull String sourceLang,
                                    @NonNull String targetLang) {
        AlertDialog.Builder builder = new AlertDialog.Builder(activityContext);
        final AlertDialog[] dialogRef = new AlertDialog[1];
        QuickSaveWordDialogView contentView = new QuickSaveWordDialogView(
                activityContext,
                sentence,
                sourceLang,
                targetLang,
                () -> {
                    if (dialogRef[0] != null) {
                        dialogRef[0].dismiss();
                    }
                }
        );
        builder.setView(contentView);
        AlertDialog dialog = builder.create();
        dialog.setOnDismissListener(d -> contentView.releaseResources());
        dialogRef[0] = dialog;
        dialog.show();
    }

    public void dismiss() {
        releaseResources();
        if (onCloseAction != null) {
            onCloseAction.run();
        }
    }

    public void releaseResources() {
        controller.cancelPendingLookup();
        if (textToSpeech != null) {
            textToSpeech.stop();
            textToSpeech.shutdown();
            textToSpeech = null;
            ttsReady = false;
        }
    }

    private void initTts(@NonNull Context appContext) {
        textToSpeech = new TextToSpeech(appContext, status -> {
            if (status == TextToSpeech.SUCCESS && textToSpeech != null) {
                Locale locale = resolveLocale(sourceLang);
                textToSpeech.setLanguage(locale);
                ttsReady = true;
            }
        });
    }

    private void speakCurrentWord() {
        if (currentWord == null || currentWord.isEmpty()) {
            return;
        }
        if (ttsReady && textToSpeech != null) {
            textToSpeech.speak(currentWord, TextToSpeech.QUEUE_FLUSH, null, "quick_save_tts");
        } else {
            Toast.makeText(getContext(), "Trình phát âm TTS chưa sẵn sàng.", Toast.LENGTH_SHORT).show();
        }
    }

    private void populateTokens() {
        chipGroupTokens.removeAllViews();
        List<WordToken> tokens = controller.tokenize(contextSentence);
        if (tokens.isEmpty() && !contextSentence.isEmpty()) {
            Chip fallbackChip = createTokenChip(contextSentence);
            chipGroupTokens.addView(fallbackChip);
            fallbackChip.setChecked(true);
            lookupWord(contextSentence);
            return;
        }

        Chip firstChip = null;
        String firstWord = null;
        for (WordToken token : tokens) {
            String display = token.getDisplayText();
            if (display.trim().isEmpty()) {
                continue;
            }
            Chip chip = createTokenChip(display);
            chipGroupTokens.addView(chip);
            if (firstChip == null) {
                firstChip = chip;
                firstWord = display;
            }
        }

        if (firstChip != null && firstWord != null) {
            firstChip.setChecked(true);
            lookupWord(firstWord);
        }
    }

    @NonNull
    private Chip createTokenChip(@NonNull String word) {
        Chip chip = new Chip(getContext());
        chip.setText(word);
        chip.setCheckable(true);
        chip.setOnClickListener(v -> lookupWord(word));
        return chip;
    }

    private void lookupWord(@NonNull String word) {
        currentWord = word;
        currentLookup = null;
        btnConfirmSave.setEnabled(false);
        tvSaveStatus.setVisibility(GONE);
        layoutLookupResult.setVisibility(GONE);
        progressLookup.setVisibility(VISIBLE);

        controller.lookup(word, contextSentence, sourceLang, targetLang, new ResultCallback<LookupResponse>() {
            @Override
            public void onSuccess(@Nullable LookupResponse data) {
                progressLookup.setVisibility(GONE);
                if (data == null) {
                    showSaveStatus("Không tìm thấy nghĩa cho từ \"" + word + "\".", false);
                    return;
                }
                currentLookup = data;
                renderLookupResult(data);
            }

            @Override
            public void onError(@NonNull Exception e) {
                progressLookup.setVisibility(GONE);
                showSaveStatus("Lỗi tra từ: " + e.getMessage(), false);
            }
        });
    }

    private void renderLookupResult(@NonNull LookupResponse response) {
        layoutLookupResult.setVisibility(VISIBLE);
        String wordTitle = response.getMatchedWord() != null && !response.getMatchedWord().isEmpty()
                ? response.getMatchedWord()
                : response.getQueriedWord();
        tvLookupWord.setText(wordTitle);

        StringBuilder meta = new StringBuilder();
        if (response.getPhonetic() != null && !response.getPhonetic().isEmpty()) {
            meta.append(response.getPhonetic());
        }
        if (response.getPartOfSpeech() != null && !response.getPartOfSpeech().isEmpty()) {
            if (meta.length() > 0) {
                meta.append("  •  ");
            }
            meta.append(response.getPartOfSpeech());
        }
        tvLookupMeta.setText(meta.toString());
        tvLookupMeta.setVisibility(meta.length() > 0 ? VISIBLE : GONE);

        String meaning = response.getBestDisplayMeaning();
        tvLookupMeaning.setText(meaning != null && !meaning.isEmpty()
                ? meaning
                : "Chưa có nghĩa tiếng Việt (nhấn lưu để chỉnh sửa sau)");

        if (response.getExampleSentence() != null && !response.getExampleSentence().isEmpty()) {
            tvLookupExample.setVisibility(VISIBLE);
            tvLookupExample.setText("VD: " + response.getExampleSentence());
        } else {
            tvLookupExample.setVisibility(GONE);
        }

        if (response.isAlreadySaved()) {
            showSaveStatus("Từ này đã có trong Từ điển (bấm Lưu để cập nhật).", true);
        }
        btnConfirmSave.setEnabled(true);
    }

    private void loadDecks() {
        controller.loadDecks(new ResultCallback<List<Deck>>() {
            @Override
            public void onSuccess(@Nullable List<Deck> data) {
                availableDecks.clear();
                List<String> names = new ArrayList<>();
                if (data != null && !data.isEmpty()) {
                    availableDecks.addAll(data);
                    for (Deck deck : data) {
                        names.add(deck.getName());
                    }
                } else {
                    names.add("Từ vựng mặc định (Tự tạo)");
                }
                ArrayAdapter<String> adapter = new ArrayAdapter<>(
                        getContext(), android.R.layout.simple_spinner_dropdown_item, names);
                spinnerDeck.setAdapter(adapter);
            }

            @Override
            public void onError(@NonNull Exception e) {
                List<String> fallback = new ArrayList<>();
                fallback.add("Từ vựng mặc định (Tự tạo)");
                spinnerDeck.setAdapter(new ArrayAdapter<>(
                        getContext(), android.R.layout.simple_spinner_dropdown_item, fallback));
            }
        });
    }

    private void saveSelectedWord() {
        if (currentLookup == null || currentWord == null) {
            return;
        }
        btnConfirmSave.setEnabled(false);

        String wordToSave = currentLookup.getMatchedWord() != null && !currentLookup.getMatchedWord().isEmpty()
                ? currentLookup.getMatchedWord()
                : currentWord;
        String meaning = currentLookup.getBestDisplayMeaning();
        if (meaning == null || meaning.trim().isEmpty()) {
            meaning = currentWord;
        }

        String selectedDeckId = null;
        int pos = spinnerDeck.getSelectedItemPosition();
        if (pos >= 0 && pos < availableDecks.size()) {
            selectedDeckId = availableDecks.get(pos).getId();
        }

        String example = currentLookup.getExampleSentence();
        if (example == null || example.trim().isEmpty()) {
            example = contextSentence;
        }

        VocabSaveContract.QuickSaveRequest request = new VocabSaveContract.QuickSaveRequest.Builder(wordToSave, meaning)
                .deckId(selectedDeckId)
                .phonetic(currentLookup.getPhonetic())
                .partOfSpeech(currentLookup.getPartOfSpeech())
                .exampleSentence(example)
                .exampleMeaning(currentLookup.getExampleMeaning())
                .audioUrl(currentLookup.getAudioUrl())
                .duplicatePolicy(VocabSaveContract.DuplicatePolicy.UPDATE_EXISTING)
                .build();

        controller.save(request, new VocabSaveContract.SaveCallback() {
            @Override
            public void onSuccess(@NonNull VocabSaveContract.SaveResult result) {
                btnConfirmSave.setEnabled(true);
                if (result.getStatus() == VocabSaveContract.SaveResult.Status.UPDATED) {
                    showSaveStatus("Đã cập nhật từ \"" + wordToSave + "\" trong Từ điển!", true);
                } else {
                    showSaveStatus("Đã lưu từ \"" + wordToSave + "\" vào Từ điển & tạo thẻ Anki!", true);
                }
            }

            @Override
            public void onError(@NonNull Exception e) {
                btnConfirmSave.setEnabled(true);
                showSaveStatus("Lưu thất bại: " + e.getMessage(), false);
            }
        });
    }

    private void showSaveStatus(@NonNull String message, boolean positive) {
        tvSaveStatus.setVisibility(VISIBLE);
        tvSaveStatus.setText(message);
        tvSaveStatus.setTextColor(getContext().getColor(
                positive ? R.color.status_success : R.color.status_danger));
    }

    @NonNull
    private static Context wrapMaterialTheme(@NonNull Context context) {
        return new ContextThemeWrapper(context,
                com.google.android.material.R.style.Theme_Material3_DayNight_NoActionBar);
    }

    @NonNull
    private static Locale resolveLocale(@NonNull String langCode) {
        String code = langCode.toLowerCase(Locale.ROOT);
        if (code.startsWith("ja")) {
            return Locale.JAPANESE;
        }
        if (code.startsWith("ko")) {
            return Locale.KOREAN;
        }
        if (code.startsWith("zh")) {
            return Locale.CHINESE;
        }
        if (code.startsWith("fr")) {
            return Locale.FRENCH;
        }
        if (code.startsWith("de")) {
            return Locale.GERMAN;
        }
        return Locale.US;
    }
}
