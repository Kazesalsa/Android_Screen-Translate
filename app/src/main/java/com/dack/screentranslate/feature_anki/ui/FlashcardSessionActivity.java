package com.dack.screentranslate.feature_anki.ui;

import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Color;
import android.os.Bundle;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.View;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.dack.screentranslate.R;
import com.dack.screentranslate.common.main.MainActivity;
import com.dack.screentranslate.common.model.Card;
import com.dack.screentranslate.common.model.Flag;
import com.dack.screentranslate.common.model.Note;
import com.dack.screentranslate.common.model.enums.CardStatus;
import com.dack.screentranslate.common.model.enums.CardType;
import com.dack.screentranslate.common.model.enums.Difficulty;
import com.dack.screentranslate.common.utils.AppExecutors;
import com.dack.screentranslate.common.utils.DataCallback;
import com.dack.screentranslate.common.utils.PrefsManager;
import com.dack.screentranslate.common.utils.SrsUiFormatter;
import com.dack.screentranslate.common.utils.TtsLocaleHelper;
import com.dack.screentranslate.common.utils.WindowInsetsHelper;
import com.dack.screentranslate.feature_anki.AnkiBackendFacade;
import com.dack.screentranslate.feature_anki.audio.AnkiTtsManager;
import com.dack.screentranslate.feature_anki.garden.GrowthStage;
import com.dack.screentranslate.feature_anki.garden.StudyGardenActivity;
import com.dack.screentranslate.feature_anki.garden.StudyGardenManager;
import com.dack.screentranslate.feature_anki.garden.TreeArtworkView;
import com.dack.screentranslate.feature_anki.garden.TreeSpecies;
import com.dack.screentranslate.feature_anki.srs.SrsScheduler;
import com.dack.screentranslate.feature_anki.srs.TypedAnswerEvaluation;
import com.dack.screentranslate.feature_anki.srs.TypedReviewResult;
import com.dack.screentranslate.feature_dictionary.DictionaryModule;
import com.dack.screentranslate.feature_dictionary.data.local.dao.AppDatabase;
import com.dack.screentranslate.feature_dictionary.data.local.entity.CardEntity;
import com.dack.screentranslate.feature_dictionary.data.local.entity.NoteEntity;
import com.dack.screentranslate.feature_dictionary.data.local.entity.SyncStatus;
import com.dack.screentranslate.feature_dictionary.data.mapper.DictionaryEntityMapper;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.Timestamp;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Queue;
import java.util.Set;

/**
 * Màn hình ôn tập Flashcard SRS 2 mặt (TV4):
 * - Chạm vào bất kỳ đâu trên thẻ để lật 3D giữa Mặt trước và Mặt sau.
 * - Hỗ trợ nhập đáp án tự chọn (Typed Answer) tích hợp {@link AnkiBackendFacade#evaluateTypedAnswer},
 *   {@link AnkiBackendFacade#previewNextIntervalDays}, {@link AnkiBackendFacade#submitStudyReview}
 *   và {@link AnkiTtsManager}, kèm fallback Room Offline-First hoàn chỉnh.
 */
public class FlashcardSessionActivity extends AppCompatActivity {

    public static final String EXTRA_DECK_ID = "extra_deck_id";
    public static final String EXTRA_DECK_NAME = "extra_deck_name";
    public static final String EXTRA_FLAG_ID = "extra_flag_id";

    private TextView tvDeckTitle;
    private TextView tvCounter;
    private View layoutDewPill;
    private TextView tvDewEarned;
    private View layoutGardenMilestoneBanner;
    private TextView tvGardenMilestoneBanner;
    private ProgressBar progressSession;
    private ProgressBar progressLoading;
    private View layoutCardTools;
    private View btnFlashcardSuspend;

    private MaterialCardView cardFlashcard;
    private View layoutCardFlipSurface;
    private View layoutCardFrontFace;
    private View layoutCardBackFace;

    // Front face views
    private TextView tvCardTypeBadge;
    private View viewCardFlagDotFront;
    private View btnFrontListeningSpeak;
    private TextView tvCardFrontMain;
    private TextView tvCardFrontSub;
    private TextView tvCardFlipHint;

    // Back face views
    private View viewCardFlagDotBack;
    private View layoutTypedEvalBox;
    private TextView tvTypedUserDiff;
    private TextView tvTypedExpectedDiff;
    private TextView tvTypedEvalSummary;
    private TextView tvCardBackMeaning;
    private TextView tvCardBackSub;
    private TextView tvCardBackSecondaryMeaning;
    private TextView tvCardBackExample;
    private TextView tvCardBackExampleMeaning;
    private View btnCardCornerSpeak;

    // Session done & bottom controls
    private View layoutSessionDone;
    private TreeArtworkView treeViewSessionDone;
    private ImageView ivSessionDoneMascot;
    private TextView tvSessionDoneTitle;
    private TextView tvSessionDoneDesc;
    private Button btnSessionOpenGarden;
    private Button btnPracticeAllAgain;

    private View layoutPreFlipControls;
    private EditText etTypedAnswer;
    private Button btnCheckTypedAnswer;
    private Button btnShowAnswer;

    private View layoutRatingButtons;
    private Button btnRateAgain;
    private Button btnRateHard;
    private Button btnRateMedium;
    private Button btnRateEasy;

    private String deckId = "";
    @Nullable
    private String filterFlagId;
    @NonNull
    private String currentUserId = "local_user";

    private final Queue<Card> studyQueue = new ArrayDeque<>();
    private final List<Card> allActiveDeckCards = new ArrayList<>();
    private final Map<String, Note> noteMap = new HashMap<>();
    private final List<Flag> userFlags = new ArrayList<>();
    private final Set<String> rewardedCardIds = new java.util.HashSet<>();
    private final SrsScheduler localScheduler = new SrsScheduler();

    private int totalInitialCards = 0;
    private int completedCount = 0;
    private int sessionDropsEarned = 0;
    @Nullable
    private Card currentCard;
    @Nullable
    private Note currentNote;
    @Nullable
    private TypedAnswerEvaluation currentEvaluation;

    private boolean hasRevealedOnce = false;
    private boolean isShowingBackFace = false;
    private boolean isFlipping = false;
    private boolean isCramPracticeMode = false;
    private boolean isSuspendingCard = false;
    private boolean hasMilestoneText = false;

    @Nullable
    private AnkiTtsManager ttsManager;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.anki_activity_flashcard);
        WindowInsetsHelper.setupActivityEdgeToEdge(
                this,
                findViewById(R.id.topBarFlashcard),
                findViewById(R.id.bottomBarFlashcard)
        );

        deckId = getIntent().getStringExtra(EXTRA_DECK_ID);
        filterFlagId = getIntent().getStringExtra(EXTRA_FLAG_ID);
        String deckName = getIntent().getStringExtra(EXTRA_DECK_NAME);
        if ((deckId == null || deckId.trim().isEmpty()) && (filterFlagId == null || filterFlagId.trim().isEmpty())) {
            Toast.makeText(this, "Không tìm thấy bộ thẻ.", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        bindViews();
        float density = getResources().getDisplayMetrics().density;
        cardFlashcard.setCameraDistance(8000f * density);

        if (deckName != null && !deckName.trim().isEmpty()) {
            tvDeckTitle.setText(deckName);
        }
        ttsManager = new AnkiTtsManager(this);
        bindEvents();
        loadSessionData();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (ttsManager != null) {
            ttsManager.shutdown();
            ttsManager = null;
        }
    }

    private void bindViews() {
        tvDeckTitle = findViewById(R.id.tvFlashcardDeckTitle);
        tvCounter = findViewById(R.id.tvFlashcardCounter);
        layoutDewPill = findViewById(R.id.layoutFlashcardDewPill);
        tvDewEarned = findViewById(R.id.tvFlashcardDewEarned);
        layoutGardenMilestoneBanner = findViewById(R.id.layoutGardenMilestoneBanner);
        tvGardenMilestoneBanner = findViewById(R.id.tvGardenMilestoneBanner);
        progressSession = findViewById(R.id.progressFlashcardSession);
        progressLoading = findViewById(R.id.progressFlashcardLoading);
        layoutCardTools = findViewById(R.id.layoutCardTools);
        btnFlashcardSuspend = findViewById(R.id.btnFlashcardSuspend);

        cardFlashcard = findViewById(R.id.cardFlashcard);
        layoutCardFlipSurface = findViewById(R.id.layoutCardFlipSurface);
        layoutCardFrontFace = findViewById(R.id.layoutCardFrontFace);
        layoutCardBackFace = findViewById(R.id.layoutCardBackFace);
        btnCardCornerSpeak = findViewById(R.id.btnCardCornerSpeak);

        tvCardTypeBadge = findViewById(R.id.tvCardTypeBadge);
        viewCardFlagDotFront = findViewById(R.id.viewCardFlagDotFront);
        btnFrontListeningSpeak = findViewById(R.id.btnFrontListeningSpeak);
        tvCardFrontMain = findViewById(R.id.tvCardFrontMain);
        tvCardFrontSub = findViewById(R.id.tvCardFrontSub);
        tvCardFlipHint = findViewById(R.id.tvCardFlipHint);

        viewCardFlagDotBack = findViewById(R.id.viewCardFlagDotBack);
        layoutTypedEvalBox = findViewById(R.id.layoutTypedEvalBox);
        tvTypedUserDiff = findViewById(R.id.tvTypedUserDiff);
        tvTypedExpectedDiff = findViewById(R.id.tvTypedExpectedDiff);
        tvTypedEvalSummary = findViewById(R.id.tvTypedEvalSummary);
        tvCardBackMeaning = findViewById(R.id.tvCardBackMeaning);
        tvCardBackSub = findViewById(R.id.tvCardBackSub);
        tvCardBackSecondaryMeaning = findViewById(R.id.tvCardBackSecondaryMeaning);
        tvCardBackExample = findViewById(R.id.tvCardBackExample);
        tvCardBackExampleMeaning = findViewById(R.id.tvCardBackExampleMeaning);

        layoutSessionDone = findViewById(R.id.layoutSessionDone);
        treeViewSessionDone = findViewById(R.id.treeViewSessionDone);
        ivSessionDoneMascot = findViewById(R.id.ivSessionDoneMascot);
        tvSessionDoneTitle = findViewById(R.id.tvSessionDoneTitle);
        tvSessionDoneDesc = findViewById(R.id.tvSessionDoneDesc);
        btnSessionOpenGarden = findViewById(R.id.btnSessionOpenGarden);
        btnPracticeAllAgain = findViewById(R.id.btnPracticeAllAgain);

        layoutPreFlipControls = findViewById(R.id.layoutPreFlipControls);
        etTypedAnswer = findViewById(R.id.etFlashcardTypedAnswer);
        btnCheckTypedAnswer = findViewById(R.id.btnCheckTypedAnswer);
        btnShowAnswer = findViewById(R.id.btnShowAnswer);

        layoutRatingButtons = findViewById(R.id.layoutRatingButtons);
        btnRateAgain = findViewById(R.id.btnRateAgain);
        btnRateHard = findViewById(R.id.btnRateHard);
        btnRateMedium = findViewById(R.id.btnRateMedium);
        btnRateEasy = findViewById(R.id.btnRateEasy);
    }

    private void bindEvents() {
        findViewById(R.id.btnFlashcardBack).setOnClickListener(v -> finish());
        findViewById(R.id.btnDoneBack).setOnClickListener(v -> finish());
        findViewById(R.id.btnFlashcardSpeak).setOnClickListener(v -> speakCurrentWord());
        btnCardCornerSpeak.setOnClickListener(v -> speakCurrentWord());
        btnFrontListeningSpeak.setOnClickListener(v -> speakCurrentWord());
        findViewById(R.id.btnFlashcardFlag).setOnClickListener(v -> showFlagPickerDialog());
        btnFlashcardSuspend.setOnClickListener(v -> suspendCurrentCard());
        layoutDewPill.setOnClickListener(v ->
                startActivity(new Intent(this, StudyGardenActivity.class)));
        btnSessionOpenGarden.setOnClickListener(v ->
                startActivity(new Intent(this, StudyGardenActivity.class)));

        btnPracticeAllAgain.setOnClickListener(v -> {
            if (noteMap.isEmpty() || allActiveDeckCards.isEmpty()) {
                Intent openDict = new Intent(this, MainActivity.class);
                openDict.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                openDict.putExtra(MainActivity.EXTRA_OPEN_TAB_ID, R.id.nav_dictionary);
                startActivity(openDict);
                finish();
                return;
            }
            studyQueue.clear();
            for (Card c : allActiveDeckCards) {
                if (c != null && !c.isSuspended()) {
                    studyQueue.add(c);
                }
            }
            if (studyQueue.isEmpty()) {
                Toast.makeText(this, "Các thẻ trong bộ này đang tạm ẩn.", Toast.LENGTH_SHORT).show();
                return;
            }
            // Chế độ Luyện tự do (Cram Mode): không làm sai lệch lịch SRS SM-2 và không farm giọt sương
            isCramPracticeMode = true;
            totalInitialCards = studyQueue.size();
            completedCount = 0;
            showNextCard();
        });

        // Chạm vào bất kỳ vị trí nào trên thẻ để lật Mặt trước <-> Mặt sau
        View.OnClickListener cardTapListener = v -> handleCardTap();
        layoutCardFlipSurface.setOnClickListener(cardTapListener);
        cardFlashcard.setOnClickListener(cardTapListener);

        btnShowAnswer.setOnClickListener(v -> revealBackWithTypedOrSkipped(false));
        btnCheckTypedAnswer.setOnClickListener(v -> revealBackWithTypedOrSkipped(true));
        etTypedAnswer.setOnFocusChangeListener((v, hasFocus) -> updateCompactTypingState(hasFocus));
        etTypedAnswer.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                revealBackWithTypedOrSkipped(true);
                return true;
            }
            return false;
        });

        btnRateAgain.setOnClickListener(v -> submitRating(Difficulty.AGAIN));
        btnRateHard.setOnClickListener(v -> submitRating(Difficulty.HARD));
        btnRateMedium.setOnClickListener(v -> submitRating(Difficulty.MEDIUM));
        btnRateEasy.setOnClickListener(v -> submitRating(Difficulty.EASY));
    }

    private void updateCompactTypingState(boolean typingActive) {
        if (tvCardFlipHint != null) {
            tvCardFlipHint.setVisibility(typingActive ? View.GONE : View.VISIBLE);
        }
        if (layoutGardenMilestoneBanner != null && hasMilestoneText) {
            layoutGardenMilestoneBanner.setVisibility(typingActive ? View.GONE : View.VISIBLE);
        }
    }

    private void handleCardTap() {
        if (isFlipping || currentCard == null) {
            return;
        }
        if (!hasRevealedOnce) {
            revealBackWithTypedOrSkipped(false);
        } else {
            flipCardToFace(!isShowingBackFace);
        }
    }

    private void revealBackWithTypedOrSkipped(boolean requireCheckIfTyped) {
        if (isFlipping || currentCard == null) {
            return;
        }
        hideKeyboard();

        Note safeNote = currentNote != null ? currentNote : createFallbackNote();
        String typed = etTypedAnswer.getText() != null ? etTypedAnswer.getText().toString().trim() : "";

        if (!hasRevealedOnce) {
            AnkiBackendFacade facade = AnkiBackendFacade.getInstance();
            if (!typed.isEmpty() || requireCheckIfTyped) {
                if (typed.isEmpty()) {
                    currentEvaluation = facade.createSkippedEvaluation(currentCard, safeNote);
                } else {
                    currentEvaluation = facade.evaluateTypedAnswer(currentCard, safeNote, typed);
                }
            } else {
                currentEvaluation = facade.createSkippedEvaluation(currentCard, safeNote);
            }
            hasRevealedOnce = true;
            bindTypedEvaluationAndIntervals(currentCard, currentEvaluation);
        }

        layoutPreFlipControls.setVisibility(View.GONE);
        layoutRatingButtons.setVisibility(View.VISIBLE);
        if (!isShowingBackFace) {
            flipCardToFace(true);
        }
    }

    private void flipCardToFace(boolean showBack) {
        if (isFlipping || isShowingBackFace == showBack) {
            return;
        }
        isFlipping = true;
        final float outAngle = showBack ? 90f : -90f;
        final float inStartAngle = showBack ? -90f : 90f;

        cardFlashcard.animate()
                .rotationY(outAngle)
                .setDuration(110L)
                .setInterpolator(new AccelerateInterpolator())
                .withEndAction(() -> {
                    isShowingBackFace = showBack;
                    layoutCardFrontFace.setVisibility(showBack ? View.GONE : View.VISIBLE);
                    layoutCardBackFace.setVisibility(showBack ? View.VISIBLE : View.GONE);
                    if (showBack && btnCardCornerSpeak != null) {
                        btnCardCornerSpeak.setVisibility(View.VISIBLE);
                    }
                    applyCardFaceBorder(showBack);

                    cardFlashcard.setRotationY(inStartAngle);
                    cardFlashcard.animate()
                            .rotationY(0f)
                            .setDuration(130L)
                            .setInterpolator(new DecelerateInterpolator())
                            .withEndAction(() -> isFlipping = false)
                            .start();
                })
                .start();
    }

    private void applyCardFaceBorder(boolean isBack) {
        cardFlashcard.setStrokeWidth(0);
    }

    private void bindTypedEvaluationAndIntervals(@NonNull Card card,
                                                 @NonNull TypedAnswerEvaluation eval) {
        if (eval.isSkipped()) {
            layoutTypedEvalBox.setVisibility(View.GONE);
        } else {
            layoutTypedEvalBox.setVisibility(View.VISIBLE);
            int colorOk = getColor(R.color.status_success);
            int colorErr = getColor(R.color.status_danger);

            List<String> expected = eval.getExpectedGraphemes();
            boolean[] matched = eval.getMatchedPositions();
            List<String> wrongExtras = eval.getWrongTypedGraphemes();

            SpannableStringBuilder userLine = new SpannableStringBuilder();
            SpannableStringBuilder expectedLine = new SpannableStringBuilder();

            for (int i = 0; i < expected.size(); i++) {
                String g = expected.get(i);
                boolean ok = i < matched.length && matched[i];

                int uStart = userLine.length();
                userLine.append(ok ? g : "–");
                userLine.setSpan(new ForegroundColorSpan(ok ? colorOk : colorErr),
                        uStart, userLine.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

                int eStart = expectedLine.length();
                expectedLine.append(g);
                expectedLine.setSpan(new ForegroundColorSpan(ok ? colorOk : colorErr),
                        eStart, expectedLine.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }

            if (!wrongExtras.isEmpty()) {
                int extraStart = userLine.length();
                userLine.append(" ");
                for (String w : wrongExtras) {
                    userLine.append(w);
                }
                userLine.setSpan(new ForegroundColorSpan(colorErr),
                        extraStart, userLine.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }

            tvTypedUserDiff.setText(userLine);
            tvTypedExpectedDiff.setText(expectedLine);
            tvTypedExpectedDiff.setVisibility(eval.isExactMatch() ? View.GONE : View.VISIBLE);

            if (eval.isExactMatch()) {
                tvTypedEvalSummary.setText("Chính xác 100%");
                tvTypedEvalSummary.setTextColor(colorOk);
            } else {
                tvTypedEvalSummary.setText("Sai " + eval.getWrongChars() + "/" + eval.getTotalExpectedChars()
                        + " ký tự (" + eval.getErrorPercentage() + "%)");
                tvTypedEvalSummary.setTextColor(colorErr);
            }
        }

        // Hiển thị số ngày ôn tiếp theo động theo SrsScheduler / AnkiBackendFacade (hoặc nhãn Luyện tự do ở Cram Mode)
        if (isCramPracticeMode) {
            btnRateAgain.setText("Quên\nLặp lại");
            btnRateHard.setText("Khó\nQua thẻ");
            btnRateMedium.setText("Tốt\nQua thẻ");
            btnRateEasy.setText("Dễ\nQua thẻ");
            return;
        }
        AnkiBackendFacade facade = AnkiBackendFacade.getInstance();
        int daysHard = facade.previewNextIntervalDays(card, eval, Difficulty.HARD);
        int daysMedium = facade.previewNextIntervalDays(card, eval, Difficulty.MEDIUM);
        int daysEasy = facade.previewNextIntervalDays(card, eval, Difficulty.EASY);

        btnRateAgain.setText("Quên\nLặp lại");
        btnRateHard.setText("Khó\n" + formatIntervalLabel(daysHard));
        btnRateMedium.setText("Tốt\n" + formatIntervalLabel(daysMedium));
        btnRateEasy.setText("Dễ\n" + formatIntervalLabel(daysEasy));
    }

    @NonNull
    private static String formatIntervalLabel(int days) {
        if (days <= 0) {
            return "Lặp lại";
        }
        return days + " ngày";
    }

    private void loadSessionData() {
        isCramPracticeMode = false;
        isSuspendingCard = false;
        rewardedCardIds.clear();
        progressLoading.setVisibility(View.VISIBLE);
        PrefsManager prefs = PrefsManager.getInstance(this);
        int newLimit = prefs.getDailyNewLimit();
        int reviewLimit = prefs.getDailyReviewLimit();

        currentUserId = DictionaryModule.getInstance(this)
                .getUserSessionProvider()
                .getCurrentUserId();

        try {
            AnkiBackendFacade facade = AnkiBackendFacade.getInstance();
            facade.getFlagsByUser(currentUserId, new DataCallback<List<Flag>>() {
                @Override
                public void onSuccess(List<Flag> data) {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    userFlags.clear();
                    if (data != null) {
                        userFlags.addAll(data);
                    }
                    refreshFlagDots();
                }

                @Override
                public void onError(Exception e) {
                }
            });

            loadSessionFromLocalRoom(facade, currentUserId, newLimit, reviewLimit);
        } catch (Exception e) {
            loadSessionFromLocalRoom(null, currentUserId, newLimit, reviewLimit);
        }
    }

    private void loadSessionFromLocalRoom(@Nullable AnkiBackendFacade remoteFallbackFacade,
                                          @NonNull String userId,
                                          int dailyNewLimit,
                                          int dailyReviewLimit) {
        final int remainingNewLimit = Math.max(0, dailyNewLimit - getDailyQuotaUsedToday(userId, true));
        final int remainingReviewLimit = Math.max(0, dailyReviewLimit - getDailyQuotaUsedToday(userId, false));

        AppExecutors.getInstance().diskIO().execute(() -> {
            Map<String, Note> localNotes = new HashMap<>();
            List<Card> localActiveCards = new ArrayList<>();
            List<Card> dueQueue = new ArrayList<>();
            try {
                AppDatabase db = AppDatabase.getInstance(getApplicationContext());
                List<String> noteIds = new ArrayList<>();

                if (filterFlagId != null && !filterFlagId.trim().isEmpty()) {
                    try (Cursor cursor = db.query(
                            "SELECT DISTINCT c.note_id "
                                    + "FROM cards c "
                                    + "INNER JOIN notes n ON n.id = c.note_id "
                                    + "INNER JOIN decks d ON d.id = c.deck_id "
                                    + "WHERE d.user_id = ? AND d.sync_status != 2 "
                                    + "AND n.sync_status != 2 AND c.flag_id = ? AND c.sync_status != 2",
                            new Object[]{userId, filterFlagId.trim()}
                    )) {
                        while (cursor.moveToNext()) {
                            String id = cursor.getString(0);
                            if (id != null && !id.isEmpty()) {
                                noteIds.add(id);
                            }
                        }
                    }
                } else if (deckId != null && !deckId.trim().isEmpty()) {
                    List<String> targetDeckIds = collectLocalDeckTreeIds(db, deckId.trim(), userId);
                    for (String dId : targetDeckIds) {
                        try (Cursor cursor = db.query(
                                "SELECT id FROM notes WHERE deck_id = ? AND sync_status != 2 ORDER BY created_at ASC",
                                new Object[]{dId}
                        )) {
                            while (cursor.moveToNext()) {
                                String id = cursor.getString(0);
                                if (id != null && !id.isEmpty()) {
                                    noteIds.add(id);
                                }
                            }
                        }
                    }
                }

                if (!noteIds.isEmpty()) {
                    List<NoteEntity> noteEntities = db.noteDao().getByIdsSync(noteIds);
                    for (Note note : DictionaryEntityMapper.toNoteModels(noteEntities)) {
                        if (note.getId() != null) {
                            localNotes.put(note.getId(), note);
                        }
                    }
                    List<CardEntity> cardEntities = db.cardDao().getCardsByNoteIdsSync(noteIds);
                    for (Card c : DictionaryEntityMapper.toCardModels(cardEntities)) {
                        if (c == null || c.isSuspended()) {
                            continue;
                        }
                        if (filterFlagId != null && !filterFlagId.trim().isEmpty()
                                && !filterFlagId.trim().equals(c.getFlagId())) {
                            continue;
                        }
                        localActiveCards.add(c);
                    }
                    dueQueue = buildLocalStudyQueue(localActiveCards, remainingNewLimit, remainingReviewLimit);
                }
            } catch (Exception ignored) {
            }

            final List<Card> resolvedQueue = dueQueue;
            AppExecutors.getInstance().mainThread().execute(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                if (!localNotes.isEmpty()) {
                    progressLoading.setVisibility(View.GONE);
                    noteMap.clear();
                    noteMap.putAll(localNotes);
                    allActiveDeckCards.clear();
                    allActiveDeckCards.addAll(localActiveCards);
                    studyQueue.clear();
                    studyQueue.addAll(resolvedQueue);
                    totalInitialCards = studyQueue.size();
                    completedCount = 0;
                    showNextCard();
                } else if (remoteFallbackFacade != null && deckId != null && !deckId.trim().isEmpty()) {
                    loadSessionFromRemote(remoteFallbackFacade, remainingNewLimit, remainingReviewLimit);
                } else {
                    progressLoading.setVisibility(View.GONE);
                    noteMap.clear();
                    allActiveDeckCards.clear();
                    studyQueue.clear();
                    totalInitialCards = 0;
                    completedCount = 0;
                    showSessionCompleted();
                }
            });
        });
    }

    @NonNull
    private static List<String> collectLocalDeckTreeIds(@NonNull AppDatabase db,
                                                        @NonNull String rootDeckId,
                                                        @NonNull String userId) {
        Set<String> visited = new LinkedHashSet<>();
        Queue<String> frontier = new ArrayDeque<>();
        try (Cursor rootCursor = db.query(
                "SELECT id FROM decks WHERE id = ? AND user_id = ? AND sync_status != 2",
                new Object[]{rootDeckId, userId}
        )) {
            if (rootCursor.moveToFirst()) {
                visited.add(rootDeckId);
                frontier.add(rootDeckId);
            }
        } catch (Exception ignored) {
        }

        while (!frontier.isEmpty()) {
            String current = frontier.poll();
            try (Cursor cursor = db.query(
                    "SELECT id FROM decks WHERE parent_deck_id = ? AND user_id = ? AND sync_status != 2",
                    new Object[]{current, userId}
            )) {
                while (cursor.moveToNext()) {
                    String childId = cursor.getString(0);
                    if (childId != null && !childId.isEmpty() && visited.add(childId)) {
                        frontier.add(childId);
                    }
                }
            } catch (Exception ignored) {
            }
        }
        return new ArrayList<>(visited);
    }

    private void loadSessionFromRemote(@NonNull AnkiBackendFacade facade,
                                       int dailyNewLimit,
                                       int dailyReviewLimit) {
        facade.getStudyQueue(deckId, dailyNewLimit, dailyReviewLimit, true, new DataCallback<List<Card>>() {
            @Override
            public void onSuccess(List<Card> queueCards) {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                List<Card> safeCards = queueCards != null ? queueCards : new ArrayList<>();
                Set<String> deckIds = new LinkedHashSet<>();
                deckIds.add(deckId);
                for (Card c : safeCards) {
                    if (c != null && c.getDeckId() != null && !c.getDeckId().isEmpty()) {
                        deckIds.add(c.getDeckId());
                    }
                }
                facade.getNotesByDecks(new ArrayList<>(deckIds), new DataCallback<List<Note>>() {
                    @Override
                    public void onSuccess(List<Note> notes) {
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }
                        progressLoading.setVisibility(View.GONE);
                        noteMap.clear();
                        if (notes != null) {
                            for (Note n : notes) {
                                if (n != null && n.getId() != null) {
                                    noteMap.put(n.getId(), n);
                                }
                            }
                        }
                        allActiveDeckCards.clear();
                        allActiveDeckCards.addAll(safeCards);
                        studyQueue.clear();
                        studyQueue.addAll(safeCards);
                        totalInitialCards = studyQueue.size();
                        completedCount = 0;
                        showNextCard();
                    }

                    @Override
                    public void onError(Exception e) {
                        if (!isFinishing() && !isDestroyed()) {
                            progressLoading.setVisibility(View.GONE);
                            showSessionCompleted();
                        }
                    }
                });
            }

            @Override
            public void onError(Exception e) {
                if (!isFinishing() && !isDestroyed()) {
                    progressLoading.setVisibility(View.GONE);
                    showSessionCompleted();
                }
            }
        });
    }

    @NonNull
    private static List<Card> buildLocalStudyQueue(@NonNull List<Card> cards,
                                                   int dailyNewLimit,
                                                   int dailyReviewLimit) {
        Timestamp now = Timestamp.now();
        List<Card> immediateRelearning = new ArrayList<>();
        List<Card> relearningDue = new ArrayList<>();
        List<Card> reviewDue = new ArrayList<>();
        List<Card> newCards = new ArrayList<>();

        for (Card card : cards) {
            if (card == null || card.isSuspended()) {
                continue;
            }
            CardStatus status = card.getStatus();
            boolean due = card.getDueDate() == null || card.getDueDate().compareTo(now) <= 0;
            if (status == CardStatus.RELEARNING && card.getInterval() == 0 && due) {
                immediateRelearning.add(card);
            } else if (status == CardStatus.RELEARNING && due) {
                relearningDue.add(card);
            } else if (status == CardStatus.REVIEW && due) {
                reviewDue.add(card);
            } else if (status == CardStatus.NEW) {
                newCards.add(card);
            }
        }

        Comparator<Card> dueDateAsc = Comparator.comparingLong(
                c -> c.getDueDate() != null ? c.getDueDate().toDate().getTime() : 0L
        );
        immediateRelearning.sort(dueDateAsc);
        relearningDue.sort(dueDateAsc);
        reviewDue.sort(dueDateAsc);
        newCards.sort(dueDateAsc);

        List<Card> queue = new ArrayList<>(immediateRelearning);
        int reviewsAdded = 0;
        for (Card card : relearningDue) {
            if (reviewsAdded >= dailyReviewLimit) {
                break;
            }
            queue.add(card);
            reviewsAdded++;
        }
        for (Card card : reviewDue) {
            if (reviewsAdded >= dailyReviewLimit) {
                break;
            }
            queue.add(card);
            reviewsAdded++;
        }
        int newAdded = 0;
        for (Card card : newCards) {
            if (newAdded >= dailyNewLimit) {
                break;
            }
            queue.add(card);
            newAdded++;
        }
        return queue;
    }

    private int getDailyQuotaUsedToday(@NonNull String userId, boolean newCardsQuota) {
        android.content.SharedPreferences sp = getSharedPreferences("anki_daily_quota_prefs", Context.MODE_PRIVATE);
        long todayEpoch = localEpochDay();
        String scope = resolveQuotaScopeKey(userId);
        long savedDay = sp.getLong(scope + "_day", -1L);
        if (savedDay != todayEpoch) {
            return 0;
        }
        return Math.max(0, sp.getInt(scope + (newCardsQuota ? "_new" : "_rev"), 0));
    }

    private void recordDailyQuotaUsedToday(@NonNull String userId, boolean wasNewCard) {
        android.content.SharedPreferences sp = getSharedPreferences("anki_daily_quota_prefs", Context.MODE_PRIVATE);
        long todayEpoch = localEpochDay();
        String scope = resolveQuotaScopeKey(userId);
        long savedDay = sp.getLong(scope + "_day", -1L);
        int curNew = savedDay == todayEpoch ? Math.max(0, sp.getInt(scope + "_new", 0)) : 0;
        int curRev = savedDay == todayEpoch ? Math.max(0, sp.getInt(scope + "_rev", 0)) : 0;
        if (wasNewCard) {
            curNew++;
        } else {
            curRev++;
        }
        sp.edit()
                .putLong(scope + "_day", todayEpoch)
                .putInt(scope + "_new", curNew)
                .putInt(scope + "_rev", curRev)
                .apply();
    }

    @NonNull
    private String resolveQuotaScopeKey(@NonNull String userId) {
        String target = (deckId != null && !deckId.trim().isEmpty())
                ? "d_" + deckId.trim()
                : "f_" + (filterFlagId != null ? filterFlagId.trim() : "all");
        return "u_" + userId + "_" + target;
    }

    private static long localEpochDay() {
        long now = System.currentTimeMillis();
        long offset = java.util.TimeZone.getDefault().getOffset(now);
        return java.util.concurrent.TimeUnit.MILLISECONDS.toDays(now + offset);
    }

    private void persistCardLocallyIfPresent(@NonNull Card card, int requestedSyncStatus) {
        AppExecutors.getInstance().diskIO().execute(() -> {
            try {
                AppDatabase db = AppDatabase.getInstance(getApplicationContext());
                if (card.getNoteId() != null && db.noteDao().getByIdSync(card.getNoteId()) != null) {
                    int finalSyncStatus = requestedSyncStatus;
                    if (requestedSyncStatus == SyncStatus.PENDING_UPSERT && card.getId() != null) {
                        CardEntity existing = db.cardDao().getByIdSync(card.getId());
                        if (existing != null && existing.getSyncStatus() == SyncStatus.PENDING_SRS_REVIEW) {
                            finalSyncStatus = SyncStatus.PENDING_SRS_REVIEW;
                        }
                    }
                    db.cardDao().upsert(DictionaryEntityMapper.toEntity(card, finalSyncStatus));
                }
            } catch (Exception ignored) {
            }
        });
    }

    private void showNextCard() {
        currentCard = studyQueue.poll();
        if (currentCard == null) {
            showSessionCompleted();
            return;
        }

        currentNote = noteMap.get(currentCard.getNoteId());
        currentEvaluation = null;
        hasRevealedOnce = false;
        isShowingBackFace = false;
        isFlipping = false;
        isSuspendingCard = false;

        cardFlashcard.animate().cancel();
        cardFlashcard.setRotationY(0f);
        applyCardFaceBorder(false);

        updateProgressHeader();
        layoutSessionDone.setVisibility(View.GONE);
        layoutCardTools.setVisibility(View.VISIBLE);
        btnFlashcardSuspend.setEnabled(true);
        cardFlashcard.setVisibility(View.VISIBLE);
        layoutCardFrontFace.setVisibility(View.VISIBLE);
        layoutCardBackFace.setVisibility(View.GONE);
        layoutTypedEvalBox.setVisibility(View.GONE);

        etTypedAnswer.setText("");
        etTypedAnswer.clearFocus();
        updateCompactTypingState(false);
        layoutPreFlipControls.setVisibility(View.VISIBLE);
        layoutRatingButtons.setVisibility(View.GONE);
        setRatingButtonsEnabled(true);

        CardType cardType = currentCard.getCardType() != null
                ? currentCard.getCardType()
                : CardType.FRONT_TO_BACK;

        String word = currentNote != null && currentNote.getWord() != null ? currentNote.getWord() : "";
        String phonetic = currentNote != null && currentNote.getPhonetic() != null ? currentNote.getPhonetic().trim() : "";
        String pos = currentNote != null && currentNote.getPartOfSpeech() != null ? currentNote.getPartOfSpeech().trim() : "";
        String meaning = currentNote != null && currentNote.getMeaning() != null ? currentNote.getMeaning() : "";
        String example = currentNote != null && currentNote.getExampleSentence() != null ? currentNote.getExampleSentence().trim() : "";
        String exampleMeaning = currentNote != null && currentNote.getExampleMeaning() != null ? currentNote.getExampleMeaning().trim() : "";

        String phoneticAndPos = joinMeta(phonetic, pos);

        tvCardTypeBadge.setText(SrsUiFormatter.formatCardType(cardType));
        refreshFlagDots();

        if (cardType == CardType.BACK_TO_FRONT) {
            // Mặt trước: Nghĩa -> Mặt sau: Từ vựng + Phiên âm/Từ loại
            btnFrontListeningSpeak.setVisibility(View.GONE);
            btnCardCornerSpeak.setVisibility(View.GONE);
            tvCardFrontMain.setText(meaning);
            tvCardFrontSub.setVisibility(View.GONE);

            tvCardBackMeaning.setText(word);
            bindOptionalText(tvCardBackSub, phoneticAndPos);
            bindOptionalText(tvCardBackSecondaryMeaning, meaning);
        } else if (cardType == CardType.LISTENING) {
            // Mặt trước: Nút loa phát âm -> Mặt sau: Từ vựng + Nghĩa
            btnFrontListeningSpeak.setVisibility(View.VISIBLE);
            btnCardCornerSpeak.setVisibility(View.VISIBLE);
            tvCardFrontMain.setText("Nghe phát âm");
            bindOptionalText(tvCardFrontSub, phonetic);

            tvCardBackMeaning.setText(word);
            bindOptionalText(tvCardBackSub, phoneticAndPos);
            bindOptionalText(tvCardBackSecondaryMeaning, meaning);
            speakCurrentWord();
        } else {
            // FRONT_TO_BACK: Mặt trước: Từ vựng + Phiên âm/Từ loại -> Mặt sau: Nghĩa
            btnFrontListeningSpeak.setVisibility(View.GONE);
            btnCardCornerSpeak.setVisibility(View.VISIBLE);
            tvCardFrontMain.setText(word);
            bindOptionalText(tvCardFrontSub, phoneticAndPos);

            tvCardBackMeaning.setText(meaning);
            bindOptionalText(tvCardBackSub, joinMeta(word, phonetic));
            tvCardBackSecondaryMeaning.setVisibility(View.GONE);
        }

        bindOptionalText(tvCardBackExample, example.isEmpty() ? "" : "“" + example + "”");
        bindOptionalText(tvCardBackExampleMeaning, exampleMeaning);
    }

    private void refreshFlagDots() {
        if (currentCard == null) {
            return;
        }
        String flagId = currentCard.getFlagId();
        if (flagId == null || flagId.trim().isEmpty()) {
            viewCardFlagDotFront.setVisibility(View.GONE);
            viewCardFlagDotBack.setVisibility(View.GONE);
            return;
        }
        int resolvedColor = getColor(R.color.status_warning);
        for (Flag f : userFlags) {
            if (f != null && flagId.equals(f.getId()) && f.getColorCode() != null) {
                try {
                    resolvedColor = Color.parseColor(f.getColorCode());
                } catch (IllegalArgumentException ignored) {
                }
                break;
            }
        }
        ColorStateList tint = ColorStateList.valueOf(resolvedColor);
        viewCardFlagDotFront.setBackgroundTintList(tint);
        viewCardFlagDotBack.setBackgroundTintList(tint);
        viewCardFlagDotFront.setVisibility(View.VISIBLE);
        viewCardFlagDotBack.setVisibility(View.VISIBLE);
    }

    @NonNull
    private static String joinMeta(@NonNull String first, @NonNull String second) {
        if (!first.isEmpty() && !second.isEmpty()) {
            return first + "  ·  " + second;
        }
        return !first.isEmpty() ? first : second;
    }

    private static void bindOptionalText(@NonNull TextView tv, @NonNull String value) {
        if (value.isEmpty()) {
            tv.setVisibility(View.GONE);
        } else {
            tv.setVisibility(View.VISIBLE);
            tv.setText(value);
        }
    }

    @NonNull
    private Note createFallbackNote() {
        Note note = new Note();
        note.setWord("");
        note.setMeaning("");
        return note;
    }

    private void submitRating(@NonNull Difficulty difficulty) {
        if (currentCard == null || isSuspendingCard) {
            return;
        }
        final Card reviewedCard = currentCard;
        final boolean wasNewCard = reviewedCard.getStatus() == CardStatus.NEW;
        final TypedAnswerEvaluation eval = currentEvaluation != null
                ? currentEvaluation
                : AnkiBackendFacade.getInstance().createSkippedEvaluation(
                        reviewedCard,
                        currentNote != null ? currentNote : createFallbackNote()
                );
        final boolean exactTyped = !eval.isSkipped() && eval.isExactMatch();

        // Chế độ Luyện tự do (Cram Mode): ôn nhanh toàn bộ thẻ mà không ghi đè lịch SM-2 và không farm giọt sương
        if (isCramPracticeMode) {
            if (difficulty == Difficulty.AGAIN) {
                studyQueue.offer(reviewedCard);
            } else {
                completedCount++;
            }
            showNextCard();
            return;
        }

        setRatingButtonsEnabled(false);
        btnFlashcardSuspend.setEnabled(false);

        AnkiBackendFacade.getInstance().submitStudyReview(
                reviewedCard,
                eval,
                difficulty,
                new DataCallback<TypedReviewResult>() {
                    @Override
                    public void onSuccess(TypedReviewResult result) {
                        Card resolved = result != null && result.getUpdatedCard() != null
                                ? result.getUpdatedCard()
                                : reviewedCard;
                        persistCardLocallyIfPresent(resolved, SyncStatus.SYNCED);
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }
                        handleResolvedSrsReview(resolved, wasNewCard, difficulty, exactTyped);
                    }

                    @Override
                    public void onError(Exception e) {
                        // Offline fallback: áp dụng SrsScheduler cục bộ & đánh dấu PENDING_SRS_REVIEW để đẩy đầy đủ khi có mạng
                        localScheduler.applyCombinedReview(reviewedCard, eval, difficulty);
                        persistCardLocallyIfPresent(reviewedCard, SyncStatus.PENDING_SRS_REVIEW);
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }
                        handleResolvedSrsReview(reviewedCard, wasNewCard, difficulty, exactTyped);
                    }
                }
        );
    }

    private void handleResolvedSrsReview(@NonNull Card resolved,
                                         boolean wasNewCard,
                                         @NonNull Difficulty difficulty,
                                         boolean exactTyped) {
        setRatingButtonsEnabled(true);
        btnFlashcardSuspend.setEnabled(true);
        if (resolved.getInterval() > 0) {
            recordDailyQuotaUsedToday(currentUserId, wasNewCard);
            String cardId = resolved.getId();
            if (cardId == null || rewardedCardIds.add(cardId)) {
                rewardTreeWaterOnReview(difficulty, exactTyped);
            }
        }
        advanceAfterReview(resolved);
    }

    private void rewardTreeWaterOnReview(@NonNull Difficulty difficulty, boolean exactTypedMatch) {
        StudyGardenManager.WaterRewardResult reward = StudyGardenManager.getInstance(this)
                .recordCardReview(difficulty, exactTypedMatch);
        sessionDropsEarned += reward.getDropsAdded();
        tvDewEarned.setText("+" + sessionDropsEarned);

        layoutDewPill.animate().cancel();
        layoutDewPill.setScaleX(1.22f);
        layoutDewPill.setScaleY(1.22f);
        layoutDewPill.animate()
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(240L)
                .setInterpolator(new DecelerateInterpolator())
                .start();

        String milestoneMsg = null;
        if (!reward.getNewlyUnlockedSpecies().isEmpty()) {
            TreeSpecies unlocked = reward.getNewlyUnlockedSpecies().get(0);
            milestoneMsg = "Mở khóa cây mới: " + unlocked.getDisplayName() + "!";
        } else if (reward.isStageLeveledUp()) {
            milestoneMsg = reward.getActiveSpecies().getDisplayName()
                    + " đã lớn lên cấp " + reward.getNewStage().getVietnameseTitle() + "!";
        } else if (reward.isDailyGoalJustCompleted()) {
            milestoneMsg = "Hoàn thành mục tiêu ngày · Thưởng +" + StudyGardenManager.DROPS_DAILY_GOAL_BONUS + " giọt sương!";
        }

        if (milestoneMsg != null) {
            hasMilestoneText = true;
            tvGardenMilestoneBanner.setText(milestoneMsg);
            if (!etTypedAnswer.hasFocus()) {
                layoutGardenMilestoneBanner.setAlpha(0f);
                layoutGardenMilestoneBanner.setVisibility(View.VISIBLE);
                layoutGardenMilestoneBanner.animate()
                        .alpha(1f)
                        .setDuration(220L)
                        .start();
            }
        }
    }

    private void advanceAfterReview(@NonNull Card updatedCard) {
        if (updatedCard.getInterval() == 0) {
            studyQueue.offer(updatedCard);
        } else {
            completedCount++;
        }
        showNextCard();
    }

    private void showFlagPickerDialog() {
        if (currentCard == null || currentCard.getId() == null) {
            return;
        }
        List<String> labels = new ArrayList<>();
        List<String> flagIds = new ArrayList<>();
        labels.add("Gỡ cờ");
        flagIds.add(null);
        if (!userFlags.isEmpty()) {
            for (Flag flag : userFlags) {
                if (flag == null) {
                    continue;
                }
                String flagName = flag.getName() != null && !flag.getName().trim().isEmpty()
                        ? flag.getName().trim()
                        : "Cờ đánh dấu";
                labels.add(flagName);
                flagIds.add(flag.getId());
            }
        } else {
            labels.add("Quan trọng (Đỏ)");
            flagIds.add("flag_red");
            labels.add("Cần ôn kỹ (Cam)");
            flagIds.add("flag_orange");
            labels.add("Ngữ cảnh hay (Xanh)");
            flagIds.add("flag_blue");
        }

        new MaterialAlertDialogBuilder(this)
                .setTitle("Đánh dấu cờ")
                .setItems(labels.toArray(new String[0]), (dialog, which) -> {
                    if (which < 0 || which >= flagIds.size() || currentCard == null || currentCard.getId() == null) {
                        return;
                    }
                    String flagId = flagIds.get(which);
                    final Card targetCard = currentCard;
                    AnkiBackendFacade.getInstance().assignFlagToCard(
                            targetCard.getId(),
                            flagId,
                            new DataCallback<Void>() {
                                @Override
                                public void onSuccess(Void data) {
                                    targetCard.setFlagId(flagId);
                                    persistCardLocallyIfPresent(targetCard, SyncStatus.SYNCED);
                                    if (!isFinishing() && !isDestroyed()) {
                                        refreshFlagDots();
                                    }
                                }

                                @Override
                                public void onError(Exception e) {
                                    targetCard.setFlagId(flagId);
                                    persistCardLocallyIfPresent(targetCard, SyncStatus.PENDING_UPSERT);
                                    if (!isFinishing() && !isDestroyed()) {
                                        refreshFlagDots();
                                    }
                                }
                            }
                    );
                })
                .show();
    }

    private void suspendCurrentCard() {
        if (currentCard == null || currentCard.getId() == null || isSuspendingCard) {
            return;
        }
        isSuspendingCard = true;
        btnFlashcardSuspend.setEnabled(false);
        setRatingButtonsEnabled(false);
        final Card targetCard = currentCard;
        AnkiBackendFacade.getInstance().toggleSuspendCard(
                targetCard.getId(),
                true,
                new DataCallback<Void>() {
                    @Override
                    public void onSuccess(Void data) {
                        targetCard.setSuspended(true);
                        persistCardLocallyIfPresent(targetCard, SyncStatus.SYNCED);
                        onSuspendCompleted(targetCard);
                    }

                    @Override
                    public void onError(Exception e) {
                        targetCard.setSuspended(true);
                        persistCardLocallyIfPresent(targetCard, SyncStatus.PENDING_UPSERT);
                        onSuspendCompleted(targetCard);
                    }
                }
        );
    }

    private void onSuspendCompleted(@NonNull Card targetCard) {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        isSuspendingCard = false;
        Toast.makeText(FlashcardSessionActivity.this, "Đã tạm ẩn thẻ.", Toast.LENGTH_SHORT).show();
        if (currentCard == targetCard) {
            completedCount++;
            showNextCard();
        } else {
            studyQueue.remove(targetCard);
            btnFlashcardSuspend.setEnabled(true);
            setRatingButtonsEnabled(true);
        }
    }

    private void showSessionCompleted() {
        updateProgressHeader();
        layoutCardTools.setVisibility(View.GONE);
        cardFlashcard.setVisibility(View.GONE);
        layoutPreFlipControls.setVisibility(View.GONE);
        layoutRatingButtons.setVisibility(View.GONE);
        layoutSessionDone.setVisibility(View.VISIBLE);

        StudyGardenManager garden = StudyGardenManager.getInstance(this);
        TreeSpecies active = garden.getActiveSpecies();
        GrowthStage stage = garden.getSpeciesStage(active);
        treeViewSessionDone.setTreeState(active, stage, false);

        if (noteMap.isEmpty() || allActiveDeckCards.isEmpty()) {
            treeViewSessionDone.setVisibility(View.GONE);
            ivSessionDoneMascot.setImageResource(R.drawable.ic_mascot_sprout);
            tvSessionDoneTitle.setText(R.string.anki_deck_empty_title);
            tvSessionDoneDesc.setText(R.string.anki_deck_empty_desc);
            btnSessionOpenGarden.setVisibility(View.GONE);
            btnPracticeAllAgain.setText(R.string.anki_btn_open_dict);
        } else {
            treeViewSessionDone.setVisibility(View.VISIBLE);
            treeViewSessionDone.playWaterBurst();
            ivSessionDoneMascot.setImageResource(R.drawable.ic_mascot_celebrate);
            tvSessionDoneTitle.setText(R.string.anki_session_done_title);
            String desc = sessionDropsEarned > 0
                    ? "Đã tưới +" + sessionDropsEarned + " giọt sương cho " + active.getDisplayName()
                    + " (" + stage.getVietnameseTitle() + ")."
                    : getString(R.string.anki_session_done_desc);
            tvSessionDoneDesc.setText(desc);
            btnSessionOpenGarden.setVisibility(View.VISIBLE);
            btnPracticeAllAgain.setText(R.string.anki_btn_practice_all);
        }
    }

    private void updateProgressHeader() {
        int safeTotal = Math.max(totalInitialCards, completedCount);
        tvCounter.setText(completedCount + " / " + safeTotal);
        progressSession.setMax(Math.max(1, safeTotal));
        progressSession.setProgress(completedCount);
    }

    private void setRatingButtonsEnabled(boolean enabled) {
        btnRateAgain.setEnabled(enabled);
        btnRateHard.setEnabled(enabled);
        btnRateMedium.setEnabled(enabled);
        btnRateEasy.setEnabled(enabled);
    }

    private void speakCurrentWord() {
        if (ttsManager == null || currentNote == null
                || currentNote.getWord() == null || currentNote.getWord().trim().isEmpty()) {
            return;
        }
        String word = currentNote.getWord().trim();
        String fallbackLang = PrefsManager.getInstance(this).getSourceLang();
        Locale bestLocale = TtsLocaleHelper.resolveBestLocale(word, fallbackLang);
        ttsManager.setLanguage(bestLocale);
        ttsManager.speak(word);
    }

    private void hideKeyboard() {
        View focus = getCurrentFocus();
        if (focus != null) {
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.hideSoftInputFromWindow(focus.getWindowToken(), 0);
            }
        }
    }
}
