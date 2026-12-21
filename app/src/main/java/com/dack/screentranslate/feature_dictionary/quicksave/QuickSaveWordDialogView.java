package com.dack.screentranslate.feature_dictionary.quicksave;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.PixelFormat;
import android.speech.tts.TextToSpeech;
import android.util.DisplayMetrics;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatDelegate;

import com.dack.screentranslate.R;
import com.dack.screentranslate.common.contract.VocabSaveContract;
import com.dack.screentranslate.common.model.Deck;
import com.dack.screentranslate.common.utils.PrefsManager;
import com.dack.screentranslate.feature_dictionary.DictionaryModule;
import com.dack.screentranslate.feature_dictionary.domain.lookup.LookupResponse;
import com.dack.screentranslate.feature_dictionary.domain.tokenizer.WordToken;
import com.dack.screentranslate.feature_dictionary.viewmodel.ResultCallback;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;

import java.util.ArrayList;
import java.util.List;

/**
 * Popup tách từ, tra từ điển và lưu nhanh vào Từ điển cá nhân (TV3).
 * Hoạt động an toàn cả trên Overlay ({@link WindowManager} — dùng {@link ChipGroup} thay cho {@code Spinner}
 * để tránh {@code WindowManager$BadTokenException}, hỗ trợ chạm ra ngoài &amp; phím Back để đóng)
 * lẫn dạng hộp thoại Material 3 khi mở từ Lịch sử dịch hoặc Tab Từ điển.
 */
public class QuickSaveWordDialogView extends FrameLayout {

    private static final int MAX_TOKEN_CHIPS = 32;
    private static final int OVERLAY_SCRIM_COLOR = 0x73020617;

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
    private final ChipGroup chipGroupDecks;
    private final Button btnConfirmSave;

    private final List<Deck> availableDecks = new ArrayList<>();
    @Nullable
    private String selectedDeckId = null;
    @Nullable
    private LookupResponse currentLookup;
    @Nullable
    private String currentWord;
    @Nullable
    private TextToSpeech textToSpeech;
    private boolean ttsReady = false;
    private boolean dismissed = false;

    public QuickSaveWordDialogView(@NonNull Context context,
                                   @NonNull String contextSentence,
                                   @NonNull String sourceLang,
                                   @NonNull String targetLang,
                                   @Nullable Runnable onCloseAction) {
        super(wrapMaterialTheme(context));
        this.controller = DictionaryModule.getInstance(context).createQuickSaveController();
        this.contextSentence = contextSentence.trim();
        this.sourceLang = sourceLang;
        this.targetLang = targetLang;
        this.onCloseAction = onCloseAction;

        setClickable(true);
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
        chipGroupDecks = findViewById(R.id.chipGroupQuickSaveDecks);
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
     * Hiển thị popup trực tiếp dưới dạng cửa sổ nổi ({@code TYPE_APPLICATION_OVERLAY}) từ Overlay Service,
     * bọc trong lớp nền mờ toàn màn hình hỗ trợ chạm ra ngoài và bấm phím Back để đóng an toàn.
     */
    @NonNull
    public static QuickSaveWordDialogView showAsOverlay(@NonNull Context serviceContext,
                                                        @NonNull String sentence,
                                                        @NonNull String sourceLang,
                                                        @NonNull String targetLang,
                                                        @Nullable Runnable onDismissed) {
        WindowManager windowManager = (WindowManager) serviceContext.getSystemService(Context.WINDOW_SERVICE);
        final View[] overlayRootHolder = new View[1];
        final QuickSaveWordDialogView[] dialogHolder = new QuickSaveWordDialogView[1];

        Runnable closeRunnable = () -> {
            View root = overlayRootHolder[0];
            overlayRootHolder[0] = null;
            if (root != null && windowManager != null) {
                try {
                    windowManager.removeView(root);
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
        dialogHolder[0] = dialogView;

        FrameLayout scrimContainer = new FrameLayout(dialogView.getContext()) {
            @Override
            public boolean dispatchKeyEvent(KeyEvent event) {
                if (event != null && event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
                    if (event.getAction() == KeyEvent.ACTION_UP && dialogHolder[0] != null) {
                        dialogHolder[0].dismiss();
                    }
                    return true;
                }
                return super.dispatchKeyEvent(event);
            }
        };
        scrimContainer.setBackgroundColor(OVERLAY_SCRIM_COLOR);
        scrimContainer.setClickable(true);
        scrimContainer.setFocusable(true);
        scrimContainer.setFocusableInTouchMode(true);
        scrimContainer.setOnClickListener(v -> dialogView.dismiss());

        DisplayMetrics dm = dialogView.getResources().getDisplayMetrics();
        int maxCardWidth = Math.min(Math.round(dm.widthPixels * 0.92f), Math.round(420f * dm.density));
        int marginV = Math.round(28f * dm.density);
        FrameLayout.LayoutParams cardLp = new FrameLayout.LayoutParams(
                maxCardWidth,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
        );
        cardLp.topMargin = marginV;
        cardLp.bottomMargin = marginV;
        scrimContainer.addView(dialogView, cardLp);
        overlayRootHolder[0] = scrimContainer;

        if (windowManager != null) {
            WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                    PixelFormat.TRANSLUCENT
            );
            params.gravity = Gravity.CENTER;
            try {
                windowManager.addView(scrimContainer, params);
                scrimContainer.requestFocus();
            } catch (RuntimeException ignored) {
            }
        }

        return dialogView;
    }

    /**
     * Hiển thị popup dạng hộp thoại Material 3 trong Activity/Fragment (Lịch sử dịch, Từ điển, Bản ghi).
     */
    public static void showInDialog(@NonNull Context activityContext,
                                    @NonNull String sentence,
                                    @NonNull String sourceLang,
                                    @NonNull String targetLang) {
        showInDialog(activityContext, sentence, sourceLang, targetLang, null);
    }

    public static void showInDialog(@NonNull Context activityContext,
                                    @NonNull String sentence,
                                    @NonNull String sourceLang,
                                    @NonNull String targetLang,
                                    @Nullable Runnable onDismissed) {
        com.google.android.material.dialog.MaterialAlertDialogBuilder builder =
                new com.google.android.material.dialog.MaterialAlertDialogBuilder(activityContext);
        final androidx.appcompat.app.AlertDialog[] dialogRef = new androidx.appcompat.app.AlertDialog[1];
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
        androidx.appcompat.app.AlertDialog dialog = builder.create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }
        dialog.setOnDismissListener(d -> {
            contentView.releaseResources();
            if (onDismissed != null) {
                onDismissed.run();
            }
        });
        dialogRef[0] = dialog;
        dialog.show();
    }

    public void dismiss() {
        if (dismissed) {
            return;
        }
        dismissed = true;
        releaseResources();
        if (onCloseAction != null) {
            onCloseAction.run();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        releaseResources();
    }

    public void releaseResources() {
        controller.cancelPendingLookup();
        if (textToSpeech != null) {
            try {
                textToSpeech.stop();
                textToSpeech.shutdown();
            } catch (Exception ignored) {
            }
            textToSpeech = null;
            ttsReady = false;
        }
    }

    private void initTts(@NonNull Context appContext) {
        textToSpeech = new TextToSpeech(appContext, status -> {
            if (dismissed || textToSpeech == null) {
                return;
            }
            if (status == TextToSpeech.SUCCESS) {
                ttsReady = true;
            }
        });
    }

    private void speakCurrentWord() {
        if (currentWord == null || currentWord.isEmpty()) {
            return;
        }
        if (!com.dack.screentranslate.common.utils.TtsLocaleHelper.speak(
                textToSpeech, ttsReady, currentWord, sourceLang, "quick_save_tts")) {
            Toast.makeText(getContext(), "Trình phát âm TTS chưa sẵn sàng.", Toast.LENGTH_SHORT).show();
        }
    }

    private void populateTokens() {
        chipGroupTokens.removeAllViews();
        List<WordToken> tokens = controller.tokenize(contextSentence);
        if (tokens.isEmpty() && !contextSentence.isEmpty()) {
            String snippet = contextSentence.length() > 64
                    ? contextSentence.substring(0, 64).trim()
                    : contextSentence;
            Chip fallbackChip = createTokenChip(snippet);
            chipGroupTokens.addView(fallbackChip);
            fallbackChip.setChecked(true);
            lookupWord(snippet);
            return;
        }

        Chip firstChip = null;
        String firstWord = null;
        int addedCount = 0;
        for (WordToken token : tokens) {
            if (addedCount >= MAX_TOKEN_CHIPS) {
                break;
            }
            String display = token.getDisplayText();
            if (display.trim().isEmpty()) {
                continue;
            }
            Chip chip = createTokenChip(display);
            chipGroupTokens.addView(chip);
            addedCount++;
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
        if (dismissed) {
            return;
        }
        currentWord = word;
        currentLookup = null;
        btnConfirmSave.setEnabled(false);
        tvSaveStatus.setVisibility(GONE);
        layoutLookupResult.setVisibility(GONE);
        progressLookup.setVisibility(VISIBLE);

        controller.lookup(word, contextSentence, sourceLang, targetLang, new ResultCallback<LookupResponse>() {
            @Override
            public void onSuccess(@Nullable LookupResponse data) {
                if (dismissed) {
                    return;
                }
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
                if (dismissed) {
                    return;
                }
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
                if (dismissed) {
                    return;
                }
                availableDecks.clear();
                if (data != null && !data.isEmpty()) {
                    availableDecks.addAll(data);
                }
                renderDeckChips();
            }

            @Override
            public void onError(@NonNull Exception e) {
                if (dismissed) {
                    return;
                }
                availableDecks.clear();
                renderDeckChips();
            }
        });
    }

    private void renderDeckChips() {
        chipGroupDecks.removeAllViews();
        selectedDeckId = null;
        if (availableDecks.isEmpty()) {
            Chip defaultChip = new Chip(getContext());
            defaultChip.setText("Từ vựng mặc định (Tự tạo)");
            defaultChip.setCheckable(true);
            defaultChip.setChecked(true);
            chipGroupDecks.addView(defaultChip);
            return;
        }
        for (int i = 0; i < availableDecks.size(); i++) {
            Deck deck = availableDecks.get(i);
            Chip chip = new Chip(getContext());
            chip.setText(deck.getName());
            chip.setCheckable(true);
            final String deckId = deck.getId();
            chip.setOnClickListener(v -> selectedDeckId = deckId);
            chipGroupDecks.addView(chip);
            if (i == 0) {
                chip.setChecked(true);
                selectedDeckId = deckId;
            }
        }
    }

    private void saveSelectedWord() {
        if (dismissed || currentLookup == null || currentWord == null) {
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
                if (dismissed) {
                    return;
                }
                btnConfirmSave.setEnabled(true);
                if (result.getStatus() == VocabSaveContract.SaveResult.Status.SAVED) {
                    com.dack.screentranslate.feature_anki.garden.StudyGardenManager
                            .getInstance(getContext()).recordVocabSaved();
                    showSaveStatus("Đã lưu \"" + wordToSave + "\" vào Anki (+5 giọt sương)!", true);
                } else if (result.getStatus() == VocabSaveContract.SaveResult.Status.UPDATED) {
                    showSaveStatus("Đã cập nhật \"" + wordToSave + "\" trong Anki!", true);
                } else {
                    showSaveStatus("Từ \"" + wordToSave + "\" đã có trong bộ thẻ.", true);
                }
            }

            @Override
            public void onError(@NonNull Exception e) {
                if (dismissed) {
                    return;
                }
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
        Context configured = context;
        try {
            int themeMode = PrefsManager.getInstance(context).getThemeMode();
            if (themeMode == AppCompatDelegate.MODE_NIGHT_YES
                    || themeMode == AppCompatDelegate.MODE_NIGHT_NO) {
                Configuration config = new Configuration(context.getResources().getConfiguration());
                int nightFlag = themeMode == AppCompatDelegate.MODE_NIGHT_YES
                        ? Configuration.UI_MODE_NIGHT_YES
                        : Configuration.UI_MODE_NIGHT_NO;
                config.uiMode = (config.uiMode & ~Configuration.UI_MODE_NIGHT_MASK) | nightFlag;
                configured = context.createConfigurationContext(config);
            }
        } catch (Exception ignored) {
        }
        return new ContextThemeWrapper(configured, R.style.Theme_ScreenTranslate);
    }
}
