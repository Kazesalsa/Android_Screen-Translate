package com.dack.screentranslate.feature_anki.ui;

import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.database.Cursor;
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
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.RadioButton;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.dack.screentranslate.R;
import com.dack.screentranslate.common.model.Card;
import com.dack.screentranslate.common.model.Deck;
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
import com.dack.screentranslate.feature_anki.srs.SrsConfig;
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
import com.google.android.material.switchmaterial.SwitchMaterial;
import com.google.firebase.Timestamp;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

public class FlashcardSessionActivity extends AppCompatActivity {

    public static final String EXTRA_DECK_ID = "extra_deck_id";
    public static final String EXTRA_DECK_NAME = "extra_deck_name";
    public static final String EXTRA_FLAG_ID = "extra_flag_id";
    public static final String EXTRA_INCLUDE_SUB_DECKS = "extra_include_sub_decks";
    public static final String EXTRA_QUICK_STUDY_ALL = "extra_quick_study_all";
    public static final String EXTRA_ORDERED_DECK_IDS = "extra_ordered_deck_ids";

    private TextView tvDeckTitle;
    private TextView tvCounter;
    private View layoutDewPill;
    private TextView tvDewEarned;
    private View layoutGardenMilestoneBanner;
    private TextView tvGardenMilestoneBanner;
    private ProgressBar progressSession;
    private ProgressBar progressLoading;
    private View layoutCardTools;
    private ImageButton btnFlashcardFlexible;
    private View btnFlashcardSuspend;
    private View layoutFlashcardFlexiblePanel;
    private SwitchMaterial switchFlashcardFlexible;
    private View layoutFlashcardFlexibleInput;
    private EditText etFlashcardFlexibleValue;
    private RadioButton rbFlashcardFlexibleHour;
    private RadioButton rbFlashcardFlexibleDay;
    private Button btnFlashcardFlexibleApply;
    private View layoutSessionStatusBar;
    private TextView tvSessionRemNew;
    private TextView tvSessionRemRelearn;
    private TextView tvSessionRemReview;

    private MaterialCardView cardFlashcard;
    private View layoutCardFlipSurface;
    private View layoutCardFrontFace;
    private View layoutCardBackFace;

    private TextView tvCardTypeBadge;
    private TextView tvCardStatusBadge;
    private TextView tvCardIntervalBadge;
    private View btnCardFlagFront;
    private ImageView ivCardFlagFrontIcon;
    private TextView tvCardFlagFrontLabel;
    private View btnFrontListeningSpeak;
    private View btnFrontSpeakCenter;
    private TextView tvCardFrontMain;
    private TextView tvCardFrontSub;
    private TextView tvCardFlipHint;

    private View btnCardFlagBack;
    private ImageView ivCardFlagBackIcon;
    private TextView tvCardFlagBackLabel;
    private View btnBackSpeakCenter;
    private View layoutTypedEvalBox;
    private TextView tvTypedUserDiff;
    private TextView tvTypedDiffArrow;
    private TextView tvTypedExpectedDiff;
    private TextView tvTypedEvalSummary;
    private TextView tvCardBackMeaning;
    private TextView tvCardBackSub;
    private TextView tvCardBackSecondaryMeaning;
    private View layoutCardBackExampleBox;
    private TextView tvCardBackExample;
    private TextView tvCardBackExampleMeaning;

    private View layoutSessionDone;
    private View viewSessionDoneIcon;
    private TreeArtworkView treeViewSessionDone;
    private ImageView ivSessionDoneMascot;
    private TextView tvSessionDoneTitle;
    private TextView tvSessionDoneDesc;
    private Button btnDoneBack;
    private Button btnSessionOpenGarden;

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
    private boolean includeSubDecks = true;
    private boolean isQuickStudyAll = false;
    private final List<String> orderedDeckIds = new ArrayList<>();
    @NonNull
    private String currentUserId = "local_user";

    private final Queue<Card> studyQueue = new ArrayDeque<>();
    private final List<Card> allActiveDeckCards = new ArrayList<>();
    private final Map<String, Note> noteMap = new HashMap<>();
    private final List<Flag> userFlags = new ArrayList<>();
    private final Set<String> rewardedCardIds = new HashSet<>();
    private final SrsScheduler localScheduler = new SrsScheduler();
    @NonNull
    private SrsConfig activeSrsConfig = SrsConfig.standard();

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
    private boolean isSubmittingRating = false;
    private boolean isSuspendingCard = false;
    private boolean hasMilestoneText = false;
    private boolean suppressFlexibleSwitch = false;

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
        includeSubDecks = getIntent().getBooleanExtra(EXTRA_INCLUDE_SUB_DECKS, true);
        isQuickStudyAll = getIntent().getBooleanExtra(EXTRA_QUICK_STUDY_ALL, false);
        ArrayList<String> passedDeckIds = getIntent().getStringArrayListExtra(EXTRA_ORDERED_DECK_IDS);
        if (passedDeckIds != null) {
            orderedDeckIds.addAll(passedDeckIds);
        }

        String deckName = getIntent().getStringExtra(EXTRA_DECK_NAME);
        if (!isQuickStudyAll
                && (deckId == null || deckId.trim().isEmpty())
                && (filterFlagId == null || filterFlagId.trim().isEmpty())) {
            Toast.makeText(this, "Không tìm thấy bộ thẻ.", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        bindViews();
        float density = getResources().getDisplayMetrics().density;
        cardFlashcard.setCameraDistance(10000f * density);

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
        btnFlashcardFlexible = findViewById(R.id.btnFlashcardFlexible);
        btnFlashcardSuspend = findViewById(R.id.btnFlashcardSuspend);
        layoutFlashcardFlexiblePanel = findViewById(R.id.layoutFlashcardFlexiblePanel);
        switchFlashcardFlexible = findViewById(R.id.switchFlashcardFlexible);
        layoutFlashcardFlexibleInput = findViewById(R.id.layoutFlashcardFlexibleInput);
        etFlashcardFlexibleValue = findViewById(R.id.etFlashcardFlexibleValue);
        rbFlashcardFlexibleHour = findViewById(R.id.rbFlashcardFlexibleHour);
        rbFlashcardFlexibleDay = findViewById(R.id.rbFlashcardFlexibleDay);
        btnFlashcardFlexibleApply = findViewById(R.id.btnFlashcardFlexibleApply);
        layoutSessionStatusBar = findViewById(R.id.layoutSessionStatusBar);
        tvSessionRemNew = findViewById(R.id.tvSessionRemNew);
        tvSessionRemRelearn = findViewById(R.id.tvSessionRemRelearn);
        tvSessionRemReview = findViewById(R.id.tvSessionRemReview);

        cardFlashcard = findViewById(R.id.cardFlashcard);
        layoutCardFlipSurface = findViewById(R.id.layoutCardFlipSurface);
        layoutCardFrontFace = findViewById(R.id.layoutCardFrontFace);
        layoutCardBackFace = findViewById(R.id.layoutCardBackFace);

        tvCardTypeBadge = findViewById(R.id.tvCardTypeBadge);
        tvCardStatusBadge = findViewById(R.id.tvCardStatusBadge);
        tvCardIntervalBadge = findViewById(R.id.tvCardIntervalBadge);
        btnCardFlagFront = findViewById(R.id.btnCardFlagFront);
        ivCardFlagFrontIcon = findViewById(R.id.ivCardFlagFrontIcon);
        tvCardFlagFrontLabel = findViewById(R.id.tvCardFlagFrontLabel);
        btnFrontListeningSpeak = findViewById(R.id.btnFrontListeningSpeak);
        btnFrontSpeakCenter = findViewById(R.id.btnFrontSpeakCenter);
        tvCardFrontMain = findViewById(R.id.tvCardFrontMain);
        tvCardFrontSub = findViewById(R.id.tvCardFrontSub);
        tvCardFlipHint = findViewById(R.id.tvCardFlipHint);

        btnCardFlagBack = findViewById(R.id.btnCardFlagBack);
        ivCardFlagBackIcon = findViewById(R.id.ivCardFlagBackIcon);
        tvCardFlagBackLabel = findViewById(R.id.tvCardFlagBackLabel);
        btnBackSpeakCenter = findViewById(R.id.btnBackSpeakCenter);
        layoutTypedEvalBox = findViewById(R.id.layoutTypedEvalBox);
        tvTypedUserDiff = findViewById(R.id.tvTypedUserDiff);
        tvTypedDiffArrow = findViewById(R.id.tvTypedDiffArrow);
        tvTypedExpectedDiff = findViewById(R.id.tvTypedExpectedDiff);
        tvTypedEvalSummary = findViewById(R.id.tvTypedEvalSummary);
        tvCardBackMeaning = findViewById(R.id.tvCardBackMeaning);
        tvCardBackSub = findViewById(R.id.tvCardBackSub);
        tvCardBackSecondaryMeaning = findViewById(R.id.tvCardBackSecondaryMeaning);
        layoutCardBackExampleBox = findViewById(R.id.layoutCardBackExampleBox);
        tvCardBackExample = findViewById(R.id.tvCardBackExample);
        tvCardBackExampleMeaning = findViewById(R.id.tvCardBackExampleMeaning);

        layoutSessionDone = findViewById(R.id.layoutSessionDone);
        viewSessionDoneIcon = findViewById(R.id.viewSessionDoneIcon);
        treeViewSessionDone = findViewById(R.id.treeViewSessionDone);
        ivSessionDoneMascot = findViewById(R.id.ivSessionDoneMascot);
        tvSessionDoneTitle = findViewById(R.id.tvSessionDoneTitle);
        tvSessionDoneDesc = findViewById(R.id.tvSessionDoneDesc);
        btnDoneBack = findViewById(R.id.btnDoneBack);
        btnSessionOpenGarden = findViewById(R.id.btnSessionOpenGarden);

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
        btnDoneBack.setOnClickListener(v -> finish());
        btnFlashcardFlexible.setOnClickListener(v -> toggleFlexiblePanel());
        btnFlashcardSuspend.setOnClickListener(v -> suspendCurrentCard());
        switchFlashcardFlexible.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (suppressFlexibleSwitch || currentCard == null) {
                return;
            }
            layoutFlashcardFlexibleInput.setVisibility(isChecked ? View.VISIBLE : View.GONE);
            int val = parseFlexibleInputOrFallback(currentCard.getFlexibleIntervalValue());
            String unit = rbFlashcardFlexibleHour.isChecked()
                    ? Card.FLEXIBLE_UNIT_HOURS
                    : Card.FLEXIBLE_UNIT_DAYS;
            saveCurrentCardFlexible(isChecked, val, unit);
        });
        btnFlashcardFlexibleApply.setOnClickListener(v -> applyFlexibleCycleFromPanel());
        layoutDewPill.setOnClickListener(v ->
                startActivity(new Intent(this, StudyGardenActivity.class)));
        btnSessionOpenGarden.setOnClickListener(v ->
                startActivity(new Intent(this, StudyGardenActivity.class)));

        View.OnClickListener speakListener = v -> {
            AnkiUiMotion.animatePulse(v);
            speakCurrentWord();
        };
        btnFrontListeningSpeak.setOnClickListener(speakListener);
        btnFrontSpeakCenter.setOnClickListener(speakListener);
        btnBackSpeakCenter.setOnClickListener(speakListener);

        View.OnClickListener flagListener = v -> {
            hideKeyboard();
            showFlagPickerDialog();
        };
        btnCardFlagFront.setOnClickListener(flagListener);
        btnCardFlagBack.setOnClickListener(flagListener);

        AnkiUiMotion.attachPressBounce(
                btnCardFlagFront, btnCardFlagBack,
                btnCheckTypedAnswer, btnShowAnswer,
                btnRateAgain, btnRateHard, btnRateMedium, btnRateEasy,
                btnDoneBack, btnSessionOpenGarden
        );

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
        if (isFlipping || isSubmittingRating || currentCard == null) {
            return;
        }
        if (!hasRevealedOnce) {
            revealBackWithTypedOrSkipped(false);
        } else if (isShowingBackFace) {
            submitRating(Difficulty.MEDIUM);
        } else {
            flipCardToFace(true);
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
            if (requireCheckIfTyped && !typed.isEmpty()) {
                currentEvaluation = facade.evaluateTypedAnswer(currentCard, safeNote, typed);
            } else {
                currentEvaluation = facade.createSkippedEvaluation(currentCard, safeNote);
            }
            hasRevealedOnce = true;
            bindTypedEvaluationAndIntervals(currentCard, currentEvaluation);
        }

        layoutPreFlipControls.setVisibility(View.GONE);
        AnkiUiMotion.animateSlideUpControls(layoutRatingButtons);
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
                .scaleX(0.96f)
                .scaleY(0.96f)
                .setDuration(125L)
                .setInterpolator(new AccelerateInterpolator(1.3f))
                .withEndAction(() -> {
                    isShowingBackFace = showBack;
                    layoutCardFrontFace.setVisibility(showBack ? View.GONE : View.VISIBLE);
                    layoutCardBackFace.setVisibility(showBack ? View.VISIBLE : View.GONE);
                    applyCardFaceBorder(showBack);

                    cardFlashcard.setRotationY(inStartAngle);
                    cardFlashcard.animate()
                            .rotationY(0f)
                            .scaleX(1f)
                            .scaleY(1f)
                            .setDuration(165L)
                            .setInterpolator(new DecelerateInterpolator(1.5f))
                            .withEndAction(() -> isFlipping = false)
                            .start();
                })
                .start();
    }

    private void applyCardFaceBorder(boolean isBack) {
        float density = getResources().getDisplayMetrics().density;
        if (isBack) {
            cardFlashcard.setStrokeWidth(Math.max(2, Math.round(1.5f * density)));
            cardFlashcard.setStrokeColor(getColor(R.color.brand_primary));
        } else {
            cardFlashcard.setStrokeWidth(Math.max(1, Math.round(1f * density)));
            cardFlashcard.setStrokeColor(getColor(R.color.border_subtle));
        }
    }

    private void bindTypedEvaluationAndIntervals(@NonNull Card card,
                                                 @NonNull TypedAnswerEvaluation eval) {
        int colorOk = getColor(R.color.status_success);
        int colorMissing = getColor(R.color.brand_primary);
        int colorErr = getColor(R.color.status_danger);

        layoutTypedEvalBox.setVisibility(View.VISIBLE);
        if (eval.isSkipped()) {
            tvTypedUserDiff.setVisibility(View.GONE);
            tvTypedDiffArrow.setVisibility(View.GONE);
            tvTypedExpectedDiff.setVisibility(View.GONE);
            String expected = eval.getExpectedAnswer() != null ? eval.getExpectedAnswer() : "";
            tvTypedEvalSummary.setText("Đã bỏ qua (0% lỗi) · Đáp án: " + expected);
            tvTypedEvalSummary.setTextColor(colorOk);
        } else {
            tvTypedUserDiff.setVisibility(View.VISIBLE);

            List<String> expected = eval.getExpectedGraphemes();
            boolean[] matched = eval.getMatchedPositions();
            List<String> wrongExtras = eval.getWrongTypedGraphemes();

            SpannableStringBuilder userLine = new SpannableStringBuilder();
            SpannableStringBuilder expectedLine = new SpannableStringBuilder();

            for (int i = 0; i < expected.size(); i++) {
                String g = expected.get(i);
                boolean ok = i < matched.length && matched[i];

                int uStart = userLine.length();
                userLine.append(ok ? g : "-");
                userLine.setSpan(new ForegroundColorSpan(ok ? colorOk : colorMissing),
                        uStart, userLine.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

                int eStart = expectedLine.length();
                expectedLine.append(g);
                expectedLine.setSpan(new ForegroundColorSpan(ok ? colorOk : colorMissing),
                        eStart, expectedLine.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }

            if (!wrongExtras.isEmpty()) {
                int extraStart = userLine.length();
                for (String w : wrongExtras) {
                    userLine.append(w);
                }
                userLine.setSpan(new ForegroundColorSpan(colorErr),
                        extraStart, userLine.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }

            tvTypedUserDiff.setText(userLine);
            tvTypedExpectedDiff.setText(expectedLine);
            boolean exact = eval.isExactMatch();
            tvTypedDiffArrow.setVisibility(exact ? View.GONE : View.VISIBLE);
            tvTypedExpectedDiff.setVisibility(exact ? View.GONE : View.VISIBLE);

            if (exact) {
                tvTypedEvalSummary.setText("Chính xác 100% (0% lỗi)");
                tvTypedEvalSummary.setTextColor(colorOk);
            } else {
                String tierLabel = eval.getSeverityTier() != null
                        ? eval.getSeverityTier().getRangeLabel()
                        : "";
                tvTypedEvalSummary.setText("Sai " + eval.getWrongChars() + "/" + eval.getTotalExpectedChars()
                        + " ký tự (" + eval.getErrorPercentage() + "% · mức " + tierLabel + ")");
                tvTypedEvalSummary.setTextColor(colorErr);
            }
        }

        refreshRatingButtonLabels(card, eval);
    }

    private void refreshRatingButtonLabels(@NonNull Card card, @NonNull TypedAnswerEvaluation eval) {
        AnkiBackendFacade facade = AnkiBackendFacade.getInstance();
        String labelAgain = facade.previewNextIntervalLabel(card, eval, Difficulty.AGAIN, activeSrsConfig);
        String labelHard = facade.previewNextIntervalLabel(card, eval, Difficulty.HARD, activeSrsConfig);
        String labelMedium = facade.previewNextIntervalLabel(card, eval, Difficulty.MEDIUM, activeSrsConfig);
        String labelEasy = facade.previewNextIntervalLabel(card, eval, Difficulty.EASY, activeSrsConfig);

        btnRateAgain.setText("Quên\n" + labelAgain);
        btnRateHard.setText("Khó\n" + labelHard);
        btnRateMedium.setText("Tốt\n" + labelMedium);
        btnRateEasy.setText("Dễ\n" + labelEasy);
    }

    private void loadSessionData() {
        progressLoading.setVisibility(View.VISIBLE);
        PrefsManager prefs = PrefsManager.getInstance(this);
        activeSrsConfig = prefs.getSrsConfig();
        currentUserId = DictionaryModule.getInstance(this)
                .getUserSessionProvider()
                .getCurrentUserId();

        int remainingNewLimit = Math.max(0, prefs.getDailyNewLimit() - getDailyQuotaUsedToday(currentUserId, true));
        int remainingReviewLimit = Math.max(0, prefs.getDailyReviewLimit() - getDailyQuotaUsedToday(currentUserId, false));

        AnkiBackendFacade facade = null;
        try {
            facade = AnkiBackendFacade.getInstance();
            facade.getFlagsByUser(currentUserId, new DataCallback<List<Flag>>() {
                @Override
                public void onSuccess(List<Flag> data) {
                    userFlags.clear();
                    if (data != null) {
                        userFlags.addAll(data);
                    }
                    if (!isFinishing() && !isDestroyed()) {
                        refreshFlagViews();
                    }
                }

                @Override
                public void onError(Exception e) {
                }
            });
        } catch (Exception ignored) {
        }

        if (isQuickStudyAll) {
            loadQuickStudyAllSession(facade, currentUserId, remainingNewLimit, remainingReviewLimit);
        } else {
            loadSessionFromLocalRoom(facade, remainingNewLimit, remainingReviewLimit);
        }
    }

    private void loadQuickStudyAllSession(@Nullable AnkiBackendFacade facade,
                                          @NonNull String userId,
                                          int dailyNewLimit,
                                          int dailyReviewLimit) {
        if (orderedDeckIds.isEmpty()) {
            AnkiDataBridge.loadDeckTreeWithStats(this, userId, new AnkiDataBridge.DeckTreeCallback() {
                private boolean handled = false;

                @Override
                public void onLoaded(@NonNull AnkiDataBridge.DeckTreeSnapshot snapshot) {
                    if (handled || isFinishing() || isDestroyed()) {
                        return;
                    }
                    handled = true;
                    orderedDeckIds.clear();
                    for (Deck d : snapshot.orderedDecks) {
                        if (d != null && d.getId() != null && !d.getId().trim().isEmpty()) {
                            orderedDeckIds.add(d.getId().trim());
                        }
                    }
                    loadQuickStudyCardsInDeckOrder(facade, dailyNewLimit, dailyReviewLimit);
                }

                @Override
                public void onError(@NonNull Exception e) {
                    if (!isFinishing() && !isDestroyed()) {
                        progressLoading.setVisibility(View.GONE);
                        showSessionCompleted();
                    }
                }
            });
            return;
        }
        loadQuickStudyCardsInDeckOrder(facade, dailyNewLimit, dailyReviewLimit);
    }

    private void loadQuickStudyCardsInDeckOrder(@Nullable AnkiBackendFacade facade,
                                                int dailyNewLimit,
                                                int dailyReviewLimit) {
        if (orderedDeckIds.isEmpty()) {
            progressLoading.setVisibility(View.GONE);
            showSessionCompleted();
            return;
        }
        final List<String> deckOrderSnapshot = new ArrayList<>(orderedDeckIds);

        AppExecutors.getInstance().diskIO().execute(() -> {
            Map<String, Note> mergedNotes = new LinkedHashMap<>();
            Map<String, Card> mergedCards = new LinkedHashMap<>();
            try {
                AppDatabase db = AppDatabase.getInstance(getApplicationContext());
                List<String> localNoteIds = new ArrayList<>();
                for (String dId : deckOrderSnapshot) {
                    try (Cursor cursor = db.query(
                            "SELECT id FROM notes WHERE deck_id = ? AND sync_status != 2 ORDER BY created_at ASC",
                            new Object[]{dId}
                    )) {
                        while (cursor.moveToNext()) {
                            String nId = cursor.getString(0);
                            if (nId != null && !nId.isEmpty()) {
                                localNoteIds.add(nId);
                            }
                        }
                    }
                }
                if (!localNoteIds.isEmpty()) {
                    for (Note n : DictionaryEntityMapper.toNoteModels(db.noteDao().getByIdsSync(localNoteIds))) {
                        if (n != null && n.getId() != null) {
                            mergedNotes.put(n.getId(), n);
                        }
                    }
                    for (Card c : DictionaryEntityMapper.toCardModels(db.cardDao().getCardsByNoteIdsSync(localNoteIds))) {
                        if (c != null && c.getId() != null && !c.isSuspended()) {
                            mergedCards.put(c.getId(), c);
                        }
                    }
                }
            } catch (Exception ignored) {
            }

            AppExecutors.getInstance().mainThread().execute(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                if (facade == null) {
                    applyQuickStudyData(deckOrderSnapshot, mergedNotes, mergedCards, dailyNewLimit, dailyReviewLimit);
                    return;
                }
                AtomicInteger pending = new AtomicInteger(1 + deckOrderSnapshot.size());
                Runnable onAllRemoteDone = () -> {
                    if (pending.decrementAndGet() == 0 && !isFinishing() && !isDestroyed()) {
                        applyQuickStudyData(deckOrderSnapshot, mergedNotes, mergedCards, dailyNewLimit, dailyReviewLimit);
                    }
                };

                facade.getNotesByDecks(deckOrderSnapshot, new DataCallback<List<Note>>() {
                    @Override
                    public void onSuccess(List<Note> notes) {
                        if (notes != null) {
                            for (Note n : notes) {
                                if (n != null && n.getId() != null) {
                                    mergedNotes.put(n.getId(), n);
                                }
                            }
                        }
                        onAllRemoteDone.run();
                    }

                    @Override
                    public void onError(Exception e) {
                        onAllRemoteDone.run();
                    }
                });

                for (String dId : deckOrderSnapshot) {
                    facade.getCardsByDeck(dId, new DataCallback<List<Card>>() {
                        @Override
                        public void onSuccess(List<Card> cards) {
                            if (cards != null) {
                                for (Card c : cards) {
                                    if (c != null && c.getId() != null && !c.isSuspended()) {
                                        mergedCards.put(c.getId(), c);
                                    }
                                }
                            }
                            onAllRemoteDone.run();
                        }

                        @Override
                        public void onError(Exception e) {
                            onAllRemoteDone.run();
                        }
                    });
                }
            });
        });
    }

    private void applyQuickStudyData(@NonNull List<String> deckOrder,
                                     @NonNull Map<String, Note> notes,
                                     @NonNull Map<String, Card> cardsMap,
                                     int dailyNewLimit,
                                     int dailyReviewLimit) {
        progressLoading.setVisibility(View.GONE);

        Map<String, List<Card>> cardsByDeck = new HashMap<>();
        for (Card c : cardsMap.values()) {
            if (c != null && !c.isSuspended() && c.getDeckId() != null) {
                cardsByDeck.computeIfAbsent(c.getDeckId(), k -> new ArrayList<>()).add(c);
            }
        }

        List<Card> orderedAllActive = new ArrayList<>();
        List<Card> quickQueue = new ArrayList<>();
        int remainingReviews = Math.max(0, dailyReviewLimit);
        int remainingNew = Math.max(0, dailyNewLimit);

        for (String dId : deckOrder) {
            List<Card> deckCards = cardsByDeck.get(dId);
            if (deckCards == null || deckCards.isEmpty()) {
                continue;
            }
            orderedAllActive.addAll(deckCards);
            List<Card> deckQueue = buildLocalStudyQueue(deckCards, remainingNew, remainingReviews);
            for (Card card : deckQueue) {
                quickQueue.add(card);
                if (card.getStatus() == CardStatus.NEW) {
                    remainingNew = Math.max(0, remainingNew - 1);
                } else if (!(card.getStatus() == CardStatus.RELEARNING && card.getInterval() == 0)) {
                    remainingReviews = Math.max(0, remainingReviews - 1);
                }
            }
        }

        noteMap.clear();
        noteMap.putAll(notes);
        allActiveDeckCards.clear();
        allActiveDeckCards.addAll(orderedAllActive);
        studyQueue.clear();
        studyQueue.addAll(quickQueue);
        totalInitialCards = studyQueue.size();
        completedCount = 0;
        showNextCard();
    }

    private void loadSessionFromLocalRoom(@Nullable AnkiBackendFacade remoteFallbackFacade,
                                          int dailyNewLimit,
                                          int dailyReviewLimit) {
        AppExecutors.getInstance().diskIO().execute(() -> {
            Map<String, Note> localNotes = new HashMap<>();
            List<Card> localActiveCards = new ArrayList<>();
            List<Card> dueQueue = new ArrayList<>();
            try {
                AppDatabase db = AppDatabase.getInstance(getApplicationContext());
                List<String> noteIds = new ArrayList<>();

                if (filterFlagId != null && !filterFlagId.trim().isEmpty()) {
                    try (Cursor cursor = db.query(
                            "SELECT DISTINCT note_id FROM cards WHERE flag_id = ? AND sync_status != 2",
                            new Object[]{filterFlagId.trim()}
                    )) {
                        while (cursor.moveToNext()) {
                            String id = cursor.getString(0);
                            if (id != null && !id.isEmpty()) {
                                noteIds.add(id);
                            }
                        }
                    }
                } else if (deckId != null && !deckId.trim().isEmpty()) {
                    List<String> targetDeckIds = includeSubDecks
                            ? collectLocalDeckTreeIds(db, deckId.trim())
                            : Collections.singletonList(deckId.trim());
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
                    dueQueue = buildLocalStudyQueue(localActiveCards, dailyNewLimit, dailyReviewLimit);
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
                    loadSessionFromRemote(remoteFallbackFacade, dailyNewLimit, dailyReviewLimit);
                } else if (remoteFallbackFacade != null && filterFlagId != null && !filterFlagId.trim().isEmpty()) {
                    loadFlagSessionFromRemote(remoteFallbackFacade, dailyNewLimit, dailyReviewLimit);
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
    private static List<String> collectLocalDeckTreeIds(@NonNull AppDatabase db, @NonNull String rootDeckId) {
        Set<String> visited = new LinkedHashSet<>();
        Queue<String> frontier = new ArrayDeque<>();
        visited.add(rootDeckId);
        frontier.add(rootDeckId);

        while (!frontier.isEmpty()) {
            String current = frontier.poll();
            try (Cursor cursor = db.query(
                    "SELECT id FROM decks WHERE parent_deck_id = ? AND sync_status != 2 ORDER BY created_at ASC",
                    new Object[]{current}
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
        facade.getStudyQueue(deckId, dailyNewLimit, dailyReviewLimit, includeSubDecks, new DataCallback<List<Card>>() {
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

    private void loadFlagSessionFromRemote(@NonNull AnkiBackendFacade facade,
                                           int dailyNewLimit,
                                           int dailyReviewLimit) {
        if (filterFlagId == null || filterFlagId.trim().isEmpty()) {
            progressLoading.setVisibility(View.GONE);
            showSessionCompleted();
            return;
        }
        facade.getCardsByFlag(filterFlagId.trim(), new DataCallback<List<Card>>() {
            @Override
            public void onSuccess(List<Card> flaggedCards) {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                List<Card> activeFlagCards = new ArrayList<>();
                Set<String> deckIds = new LinkedHashSet<>();
                if (flaggedCards != null) {
                    for (Card c : flaggedCards) {
                        if (c != null && !c.isSuspended()) {
                            activeFlagCards.add(c);
                            if (c.getDeckId() != null && !c.getDeckId().isEmpty()) {
                                deckIds.add(c.getDeckId());
                            }
                        }
                    }
                }
                if (activeFlagCards.isEmpty() || deckIds.isEmpty()) {
                    progressLoading.setVisibility(View.GONE);
                    showSessionCompleted();
                    return;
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
                        allActiveDeckCards.addAll(activeFlagCards);
                        List<Card> queue = buildLocalStudyQueue(activeFlagCards, dailyNewLimit, dailyReviewLimit);
                        studyQueue.clear();
                        studyQueue.addAll(queue);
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
        String target;
        if (isQuickStudyAll) {
            target = "quick_all";
        } else if (deckId != null && !deckId.trim().isEmpty()) {
            target = "d_" + deckId.trim();
        } else {
            target = "f_" + (filterFlagId != null ? filterFlagId.trim() : "all");
        }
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
        isSubmittingRating = false;
        isSuspendingCard = false;

        cardFlashcard.animate().cancel();
        cardFlashcard.setRotationY(0f);
        applyCardFaceBorder(false);

        updateProgressHeader();
        layoutSessionDone.setVisibility(View.GONE);
        layoutCardTools.setVisibility(View.VISIBLE);
        layoutFlashcardFlexiblePanel.setVisibility(View.GONE);
        btnFlashcardFlexible.setEnabled(true);
        btnFlashcardSuspend.setEnabled(true);
        layoutSessionStatusBar.setVisibility(View.VISIBLE);
        cardFlashcard.setVisibility(View.VISIBLE);
        layoutCardFrontFace.setVisibility(View.VISIBLE);
        layoutCardBackFace.setVisibility(View.GONE);
        layoutTypedEvalBox.setVisibility(View.GONE);

        etTypedAnswer.setText("");
        layoutRatingButtons.setVisibility(View.GONE);
        AnkiUiMotion.animateCardEntrance(cardFlashcard);
        AnkiUiMotion.animateSlideUpControls(layoutPreFlipControls);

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
        SrsUiFormatter.bindStatusBadge(tvCardStatusBadge, currentCard.getStatus(), currentCard.isSuspended());
        refreshFlexibleUi();
        refreshFlagViews();

        if (cardType == CardType.BACK_TO_FRONT) {
            btnFrontListeningSpeak.setVisibility(View.GONE);
            btnFrontSpeakCenter.setVisibility(View.GONE);
            tvCardFrontMain.setText(meaning);
            tvCardFrontSub.setVisibility(View.GONE);

            tvCardBackMeaning.setText(word);
            bindOptionalText(tvCardBackSub, phoneticAndPos);
            bindOptionalText(tvCardBackSecondaryMeaning, meaning);
        } else if (cardType == CardType.LISTENING) {
            btnFrontListeningSpeak.setVisibility(View.VISIBLE);
            btnFrontSpeakCenter.setVisibility(View.GONE);
            tvCardFrontMain.setText("Nghe phát âm");
            bindOptionalText(tvCardFrontSub, phonetic);

            tvCardBackMeaning.setText(word);
            bindOptionalText(tvCardBackSub, phoneticAndPos);
            bindOptionalText(tvCardBackSecondaryMeaning, meaning);
            speakCurrentWord();
        } else {
            btnFrontListeningSpeak.setVisibility(View.GONE);
            btnFrontSpeakCenter.setVisibility(View.VISIBLE);
            tvCardFrontMain.setText(word);
            bindOptionalText(tvCardFrontSub, phoneticAndPos);

            tvCardBackMeaning.setText(meaning);
            bindOptionalText(tvCardBackSub, joinMeta(word, phonetic));
            tvCardBackSecondaryMeaning.setVisibility(View.GONE);
        }

        boolean hasExample = !example.isEmpty() || !exampleMeaning.isEmpty();
        if (layoutCardBackExampleBox != null) {
            layoutCardBackExampleBox.setVisibility(hasExample ? View.VISIBLE : View.GONE);
        }
        bindOptionalText(tvCardBackExample, example.isEmpty() ? "" : "“" + example + "”");
        bindOptionalText(tvCardBackExampleMeaning, exampleMeaning);
    }

    private void refreshFlagViews() {
        if (currentCard == null) {
            return;
        }
        String flagId = currentCard.getFlagId();
        if (flagId == null || flagId.trim().isEmpty()) {
            int muted = getColor(R.color.text_secondary);
            applyFlagButtonStyle(ivCardFlagFrontIcon, tvCardFlagFrontLabel, muted, "Đặt cờ");
            applyFlagButtonStyle(ivCardFlagBackIcon, tvCardFlagBackLabel, muted, "Đặt cờ");
            return;
        }

        int resolvedColor = getColor(R.color.status_warning);
        String resolvedName = "Đặt cờ";
        for (Flag f : userFlags) {
            if (f != null && flagId.equals(f.getId())) {
                resolvedColor = AnkiDataBridge.parseHexOrDefault(f.getColorCode(), resolvedColor);
                if (f.getName() != null && !f.getName().trim().isEmpty()) {
                    resolvedName = f.getName().trim();
                }
                break;
            }
        }
        applyFlagButtonStyle(ivCardFlagFrontIcon, tvCardFlagFrontLabel, resolvedColor, resolvedName);
        applyFlagButtonStyle(ivCardFlagBackIcon, tvCardFlagBackLabel, resolvedColor, resolvedName);
    }

    private static void applyFlagButtonStyle(@NonNull ImageView icon,
                                             @NonNull TextView label,
                                             int color,
                                             @NonNull String text) {
        icon.setImageTintList(ColorStateList.valueOf(color));
        label.setText(text);
        label.setTextColor(color);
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
        if (currentCard == null || isSubmittingRating || isSuspendingCard) {
            return;
        }
        isSubmittingRating = true;
        final Card reviewedCard = currentCard;
        final CardStatus previousStatus = reviewedCard.getStatus();
        final boolean wasNewCard = previousStatus == CardStatus.NEW;
        final TypedAnswerEvaluation eval = currentEvaluation != null
                ? currentEvaluation
                : AnkiBackendFacade.getInstance().createSkippedEvaluation(
                        reviewedCard,
                        currentNote != null ? currentNote : createFallbackNote()
                );
        final boolean exactTyped = !eval.isSkipped() && eval.isExactMatch();

        setRatingButtonsEnabled(false);
        btnFlashcardSuspend.setEnabled(false);

        AnkiBackendFacade.getInstance().submitStudyReview(
                reviewedCard,
                eval,
                difficulty,
                activeSrsConfig,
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
                        handleResolvedSrsReview(previousStatus, resolved, wasNewCard, difficulty, exactTyped);
                    }

                    @Override
                    public void onError(Exception e) {
                        localScheduler.applyCombinedReview(reviewedCard, eval, difficulty, activeSrsConfig);
                        persistCardLocallyIfPresent(reviewedCard, SyncStatus.PENDING_SRS_REVIEW);
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }
                        handleResolvedSrsReview(previousStatus, reviewedCard, wasNewCard, difficulty, exactTyped);
                    }
                }
        );
    }

    private void handleResolvedSrsReview(@Nullable CardStatus previousStatus,
                                         @NonNull Card resolved,
                                         boolean wasNewCard,
                                         @NonNull Difficulty difficulty,
                                         boolean exactTyped) {
        isSubmittingRating = false;
        setRatingButtonsEnabled(true);
        btnFlashcardFlexible.setEnabled(true);
        btnFlashcardSuspend.setEnabled(true);
        boolean scheduledForward = resolved.isFlexible()
                ? (difficulty != Difficulty.AGAIN)
                : (resolved.getInterval() > 0);
        if (scheduledForward) {
            recordDailyQuotaUsedToday(currentUserId, wasNewCard);
            String cardId = resolved.getId();
            if (cardId == null || rewardedCardIds.add(cardId)) {
                rewardTreeWaterOnReview(difficulty, exactTyped);
            }
        }
        advanceAfterReview(previousStatus, resolved, difficulty);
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

    private void advanceAfterReview(@Nullable CardStatus previousStatus,
                                    @NonNull Card updatedCard,
                                    @NonNull Difficulty difficulty) {
        boolean repeatInSession;
        if (updatedCard.isFlexible()) {
            repeatInSession = (difficulty == Difficulty.AGAIN);
        } else {
            repeatInSession = (previousStatus == CardStatus.NEW || updatedCard.getInterval() == 0);
        }
        if (repeatInSession) {
            studyQueue.offer(updatedCard);
        } else {
            completedCount++;
        }
        showNextCard();
    }

    private void toggleFlexiblePanel() {
        if (currentCard == null) {
            return;
        }
        hideKeyboard();
        boolean nextVisible = layoutFlashcardFlexiblePanel.getVisibility() != View.VISIBLE;
        if (nextVisible) {
            refreshFlexibleUi();
            layoutFlashcardFlexiblePanel.setVisibility(View.VISIBLE);
        } else {
            layoutFlashcardFlexiblePanel.setVisibility(View.GONE);
        }
    }

    private void refreshFlexibleUi() {
        if (currentCard == null) {
            return;
        }
        boolean flexible = currentCard.isFlexible();
        int iconTint = getColor(flexible ? R.color.garden_accent : R.color.text_secondary);
        btnFlashcardFlexible.setImageTintList(ColorStateList.valueOf(iconTint));

        if (flexible) {
            tvCardIntervalBadge.setText("Linh động · " + currentCard.formatFlexibleCycleLabel());
        } else {
            tvCardIntervalBadge.setText(currentCard.getInterval() <= 0
                    ? "0 ngày"
                    : currentCard.getInterval() + " ngày");
        }

        suppressFlexibleSwitch = true;
        try {
            switchFlashcardFlexible.setChecked(flexible);
            layoutFlashcardFlexibleInput.setVisibility(flexible ? View.VISIBLE : View.GONE);
            etFlashcardFlexibleValue.setText(String.valueOf(currentCard.getFlexibleIntervalValue()));
            if (currentCard.isFlexibleHourly()) {
                rbFlashcardFlexibleHour.setChecked(true);
            } else {
                rbFlashcardFlexibleDay.setChecked(true);
            }
        } finally {
            suppressFlexibleSwitch = false;
        }

        if (hasRevealedOnce && currentEvaluation != null) {
            refreshRatingButtonLabels(currentCard, currentEvaluation);
        }
    }

    private void applyFlexibleCycleFromPanel() {
        if (currentCard == null) {
            return;
        }
        String raw = etFlashcardFlexibleValue.getText() != null
                ? etFlashcardFlexibleValue.getText().toString().trim()
                : "";
        int val;
        try {
            val = Integer.parseInt(raw);
        } catch (NumberFormatException e) {
            val = 0;
        }
        if (val < 1 || val > 365) {
            etFlashcardFlexibleValue.setError("Nhập 1–365");
            return;
        }
        etFlashcardFlexibleValue.setError(null);
        hideKeyboard();
        String unit = rbFlashcardFlexibleHour.isChecked()
                ? Card.FLEXIBLE_UNIT_HOURS
                : Card.FLEXIBLE_UNIT_DAYS;
        saveCurrentCardFlexible(true, val, unit);
    }

    private int parseFlexibleInputOrFallback(int fallback) {
        String raw = etFlashcardFlexibleValue.getText() != null
                ? etFlashcardFlexibleValue.getText().toString().trim()
                : "";
        try {
            int val = Integer.parseInt(raw);
            return val >= 1 ? Math.min(val, 365) : Math.max(1, fallback);
        } catch (NumberFormatException e) {
            return Math.max(1, fallback);
        }
    }

    private void saveCurrentCardFlexible(boolean isFlexible, int value, @NonNull String unit) {
        if (currentCard == null || currentCard.getId() == null) {
            return;
        }
        final Card targetCard = currentCard;
        final int safeValue = Math.max(1, value);
        final String safeUnit = Card.normalizeFlexibleUnit(unit);
        switchFlashcardFlexible.setEnabled(false);
        btnFlashcardFlexibleApply.setEnabled(false);

        Runnable finishUi = () -> {
            targetCard.setFlexible(isFlexible);
            targetCard.setFlexibleIntervalValue(safeValue);
            targetCard.setFlexibleIntervalUnit(safeUnit);
            if (!isFinishing() && !isDestroyed()) {
                switchFlashcardFlexible.setEnabled(true);
                btnFlashcardFlexibleApply.setEnabled(true);
                if (currentCard == targetCard) {
                    refreshFlexibleUi();
                }
                String msg = isFlexible
                        ? "Đã bật học linh động: mỗi " + targetCard.formatFlexibleCycleLabel() + "."
                        : "Đã tắt học linh động · Quay về thuật toán SRS.";
                Toast.makeText(FlashcardSessionActivity.this, msg, Toast.LENGTH_SHORT).show();
            }
        };

        try {
            AnkiBackendFacade.getInstance().updateCardFlexibleSchedule(
                    targetCard.getId(),
                    isFlexible,
                    safeValue,
                    safeUnit,
                    new DataCallback<Void>() {
                        @Override
                        public void onSuccess(Void data) {
                            AnkiDataBridge.updateLocalCardFlexible(
                                    FlashcardSessionActivity.this,
                                    targetCard.getId(),
                                    isFlexible,
                                    safeValue,
                                    safeUnit,
                                    false
                            );
                            finishUi.run();
                        }

                        @Override
                        public void onError(Exception e) {
                            AnkiDataBridge.updateLocalCardFlexible(
                                    FlashcardSessionActivity.this,
                                    targetCard.getId(),
                                    isFlexible,
                                    safeValue,
                                    safeUnit,
                                    true
                            );
                            finishUi.run();
                        }
                    }
            );
        } catch (Exception e) {
            AnkiDataBridge.updateLocalCardFlexible(
                    FlashcardSessionActivity.this,
                    targetCard.getId(),
                    isFlexible,
                    safeValue,
                    safeUnit,
                    true
            );
            finishUi.run();
        }
    }

    private void showFlagPickerDialog() {
        if (currentCard == null || currentCard.getId() == null) {
            return;
        }
        final Card targetCard = currentCard;
        AnkiDataBridge.showFlagPickerDialog(this, userFlags, targetCard.getFlagId(), newFlagId -> {
            AnkiBackendFacade.getInstance().assignFlagToCard(
                    targetCard.getId(),
                    newFlagId,
                    new DataCallback<Void>() {
                        @Override
                        public void onSuccess(Void data) {
                            targetCard.setFlagId(newFlagId);
                            persistCardLocallyIfPresent(targetCard, SyncStatus.SYNCED);
                            if (!isFinishing() && !isDestroyed()) {
                                refreshFlagViews();
                            }
                        }

                        @Override
                        public void onError(Exception e) {
                            targetCard.setFlagId(newFlagId);
                            persistCardLocallyIfPresent(targetCard, SyncStatus.PENDING_UPSERT);
                            if (!isFinishing() && !isDestroyed()) {
                                refreshFlagViews();
                            }
                        }
                    }
            );
        });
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
        layoutFlashcardFlexiblePanel.setVisibility(View.GONE);
        layoutSessionStatusBar.setVisibility(View.GONE);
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
            ivSessionDoneMascot.setVisibility(View.VISIBLE);
            tvSessionDoneTitle.setText(R.string.anki_deck_empty_title);
            tvSessionDoneDesc.setText(R.string.anki_deck_empty_desc);
            btnSessionOpenGarden.setVisibility(View.GONE);
            AnkiUiMotion.animateCelebration(viewSessionDoneIcon, tvSessionDoneTitle, tvSessionDoneDesc, btnDoneBack);
        } else {
            treeViewSessionDone.setVisibility(View.VISIBLE);
            ivSessionDoneMascot.setVisibility(View.GONE);
            treeViewSessionDone.playWaterBurst();
            tvSessionDoneTitle.setText(R.string.anki_session_done_title);
            if (sessionDropsEarned > 0 && completedCount > 0) {
                tvSessionDoneDesc.setText("Đã hoàn thành " + completedCount + " thẻ và tưới +"
                        + sessionDropsEarned + " giọt sương cho " + active.getDisplayName() + ".");
            } else if (completedCount > 0) {
                tvSessionDoneDesc.setText("Đã hoàn thành " + completedCount + " thẻ trong phiên học này.");
            } else {
                tvSessionDoneDesc.setText(R.string.anki_session_done_desc);
            }
            btnSessionOpenGarden.setVisibility(View.VISIBLE);
            AnkiUiMotion.animateCelebration(
                    viewSessionDoneIcon, tvSessionDoneTitle, tvSessionDoneDesc, btnDoneBack, btnSessionOpenGarden);
        }
    }

    private void updateProgressHeader() {
        int safeTotal = Math.max(totalInitialCards, completedCount);
        int remaining = studyQueue.size() + (currentCard != null ? 1 : 0);
        tvCounter.setText("Còn " + remaining + " · " + completedCount + "/" + safeTotal);
        progressSession.setMax(Math.max(1, safeTotal) * 100);
        AnkiUiMotion.animateSmoothProgress(progressSession, completedCount * 100);

        int remNew = 0;
        int remRelearn = 0;
        int remReview = 0;

        if (currentCard != null) {
            CardStatus st = currentCard.getStatus();
            if (st == CardStatus.NEW) {
                remNew++;
            } else if (st == CardStatus.RELEARNING) {
                remRelearn++;
            } else if (st == CardStatus.REVIEW) {
                remReview++;
            }
        }
        for (Card c : studyQueue) {
            if (c == null) {
                continue;
            }
            CardStatus st = c.getStatus();
            if (st == CardStatus.NEW) {
                remNew++;
            } else if (st == CardStatus.RELEARNING) {
                remRelearn++;
            } else if (st == CardStatus.REVIEW) {
                remReview++;
            }
        }

        tvSessionRemNew.setText("Mới: " + remNew);
        tvSessionRemRelearn.setText("Học lại: " + remRelearn);
        tvSessionRemReview.setText("Ôn tập: " + remReview);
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
