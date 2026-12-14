package com.dack.screentranslate.feature_anki.ui;

import android.app.AlertDialog;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.view.View;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.dack.screentranslate.R;
import com.dack.screentranslate.common.model.Card;
import com.dack.screentranslate.common.model.Flag;
import com.dack.screentranslate.common.model.Note;
import com.dack.screentranslate.common.model.User;
import com.dack.screentranslate.common.model.enums.CardStatus;
import com.dack.screentranslate.common.model.enums.CardType;
import com.dack.screentranslate.common.model.enums.Difficulty;
import com.dack.screentranslate.common.utils.AppExecutors;
import com.dack.screentranslate.common.utils.DataCallback;
import com.dack.screentranslate.feature_anki.AnkiBackendFacade;
import com.dack.screentranslate.feature_dictionary.DictionaryModule;
import com.dack.screentranslate.feature_dictionary.data.local.dao.AppDatabase;
import com.dack.screentranslate.feature_dictionary.data.local.entity.CardEntity;
import com.dack.screentranslate.feature_dictionary.data.local.entity.NoteEntity;
import com.dack.screentranslate.feature_dictionary.data.local.entity.SyncStatus;
import com.dack.screentranslate.feature_dictionary.data.mapper.DictionaryEntityMapper;
import com.google.firebase.Timestamp;

import android.database.Cursor;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Queue;

/**
 * Màn hình phiên ôn tập Flashcard theo thuật toán SRS (TV4).
 * Hỗ trợ lật thẻ 2 mặt (FRONT_TO_BACK / BACK_TO_FRONT / LISTENING), phát âm TTS,
 * gắn cờ màu (Flag), tạm ẩn thẻ (Suspend) và 4 mức chấm độ khó (Quên / Khó / Tốt / Dễ).
 */
public class FlashcardSessionActivity extends AppCompatActivity {

    public static final String EXTRA_DECK_ID = "extra_deck_id";
    public static final String EXTRA_DECK_NAME = "extra_deck_name";

    private static final int DAYS_AGAIN = 0;
    private static final int DAYS_HARD = 1;
    private static final int DAYS_MEDIUM = 3;
    private static final int DAYS_EASY = 7;

    private TextView tvDeckTitle;
    private TextView tvCounter;
    private ProgressBar progressSession;
    private ProgressBar progressLoading;
    private View layoutCardTools;
    private View cardFlashcard;
    private TextView tvCardTypeBadge;
    private TextView tvCardFrontMain;
    private TextView tvCardFrontSub;
    private View dividerCardAnswer;
    private View layoutCardBack;
    private TextView tvCardBackMeaning;
    private TextView tvCardBackExample;
    private TextView tvCardBackExampleMeaning;
    private View layoutSessionDone;
    private Button btnShowAnswer;
    private View layoutRatingButtons;

    private String deckId = "";
    private final Queue<Card> studyQueue = new ArrayDeque<>();
    private final Map<String, Note> noteMap = new HashMap<>();
    private final List<Flag> userFlags = new ArrayList<>();

    private int totalInitialCards = 0;
    private int completedCount = 0;
    @Nullable
    private Card currentCard;
    @Nullable
    private Note currentNote;
    private boolean isAnswerRevealed = false;

    @Nullable
    private TextToSpeech textToSpeech;
    private boolean ttsReady = false;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.anki_activity_flashcard);

        deckId = getIntent().getStringExtra(EXTRA_DECK_ID);
        String deckName = getIntent().getStringExtra(EXTRA_DECK_NAME);
        if (deckId == null || deckId.trim().isEmpty()) {
            Toast.makeText(this, "Không tìm thấy bộ thẻ để học.", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        bindViews();
        if (deckName != null && !deckName.trim().isEmpty()) {
            tvDeckTitle.setText(deckName);
        }
        bindEvents();
        initTts();
        loadSessionData();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (textToSpeech != null) {
            textToSpeech.stop();
            textToSpeech.shutdown();
            textToSpeech = null;
        }
    }

    private void bindViews() {
        tvDeckTitle = findViewById(R.id.tvFlashcardDeckTitle);
        tvCounter = findViewById(R.id.tvFlashcardCounter);
        progressSession = findViewById(R.id.progressFlashcardSession);
        progressLoading = findViewById(R.id.progressFlashcardLoading);
        layoutCardTools = findViewById(R.id.layoutCardTools);
        cardFlashcard = findViewById(R.id.cardFlashcard);
        tvCardTypeBadge = findViewById(R.id.tvCardTypeBadge);
        tvCardFrontMain = findViewById(R.id.tvCardFrontMain);
        tvCardFrontSub = findViewById(R.id.tvCardFrontSub);
        dividerCardAnswer = findViewById(R.id.dividerCardAnswer);
        layoutCardBack = findViewById(R.id.layoutCardBack);
        tvCardBackMeaning = findViewById(R.id.tvCardBackMeaning);
        tvCardBackExample = findViewById(R.id.tvCardBackExample);
        tvCardBackExampleMeaning = findViewById(R.id.tvCardBackExampleMeaning);
        layoutSessionDone = findViewById(R.id.layoutSessionDone);
        btnShowAnswer = findViewById(R.id.btnShowAnswer);
        layoutRatingButtons = findViewById(R.id.layoutRatingButtons);
    }

    private void bindEvents() {
        findViewById(R.id.btnFlashcardBack).setOnClickListener(v -> finish());
        findViewById(R.id.btnDoneBack).setOnClickListener(v -> finish());
        findViewById(R.id.btnFlashcardSpeak).setOnClickListener(v -> speakCurrentWord());
        findViewById(R.id.btnFlashcardFlag).setOnClickListener(v -> showFlagPickerDialog());
        findViewById(R.id.btnFlashcardSuspend).setOnClickListener(v -> suspendCurrentCard());

        View.OnClickListener revealListener = v -> revealAnswer();
        btnShowAnswer.setOnClickListener(revealListener);
        cardFlashcard.setOnClickListener(v -> {
            if (!isAnswerRevealed) {
                revealAnswer();
            } else {
                speakCurrentWord();
            }
        });

        findViewById(R.id.btnRateAgain).setOnClickListener(v -> submitRating(Difficulty.AGAIN, DAYS_AGAIN));
        findViewById(R.id.btnRateHard).setOnClickListener(v -> submitRating(Difficulty.HARD, DAYS_HARD));
        findViewById(R.id.btnRateMedium).setOnClickListener(v -> submitRating(Difficulty.MEDIUM, DAYS_MEDIUM));
        findViewById(R.id.btnRateEasy).setOnClickListener(v -> submitRating(Difficulty.EASY, DAYS_EASY));
    }

    private void initTts() {
        textToSpeech = new TextToSpeech(getApplicationContext(), status -> {
            if (status == TextToSpeech.SUCCESS && textToSpeech != null) {
                textToSpeech.setLanguage(Locale.US);
                ttsReady = true;
            }
        });
    }

    private void loadSessionData() {
        progressLoading.setVisibility(View.VISIBLE);
        String userId = DictionaryModule.getInstance(this)
                .getUserSessionProvider()
                .getCurrentUserId();

        try {
            AnkiBackendFacade facade = AnkiBackendFacade.getInstance();

            // Tải song song danh sách Flag của user để gắn cờ thẻ
            facade.getFlagsByUser(userId, new DataCallback<List<Flag>>() {
                @Override
                public void onSuccess(List<Flag> data) {
                    userFlags.clear();
                    if (data != null) {
                        userFlags.addAll(data);
                    }
                }

                @Override
                public void onError(Exception e) {
                    // Bỏ qua nếu chưa có cờ hoặc chạy offline
                }
            });

            // Bước 1: Tải Notes của bộ thẻ để hiển thị mặt trước / mặt sau
            facade.getNotesByDeck(deckId, new DataCallback<List<Note>>() {
                @Override
                public void onSuccess(List<Note> notes) {
                    if (notes == null || notes.isEmpty()) {
                        // Nếu bộ thẻ chỉ mới lưu cục bộ trong Room -> fallback đọc từ Room
                        loadSessionFromLocalRoom();
                        return;
                    }
                    noteMap.clear();
                    for (Note note : notes) {
                        if (note.getId() != null) {
                            noteMap.put(note.getId(), note);
                        }
                    }
                    // Bước 2: Tải hàng đợi thẻ cần học hôm nay theo hạn mức ngày
                    facade.getStudyQueue(
                            deckId,
                            User.DEFAULT_DAILY_NEW_LIMIT,
                            User.DEFAULT_DAILY_REVIEW_LIMIT,
                            new DataCallback<List<Card>>() {
                                @Override
                                public void onSuccess(List<Card> cards) {
                                    if (isFinishing()) {
                                        return;
                                    }
                                    progressLoading.setVisibility(View.GONE);
                                    studyQueue.clear();
                                    if (cards != null) {
                                        studyQueue.addAll(cards);
                                    }
                                    totalInitialCards = studyQueue.size();
                                    completedCount = 0;
                                    showNextCard();
                                }

                                @Override
                                public void onError(Exception e) {
                                    loadSessionFromLocalRoom();
                                }
                            }
                    );
                }

                @Override
                public void onError(Exception e) {
                    loadSessionFromLocalRoom();
                }
            });
        } catch (Exception e) {
            loadSessionFromLocalRoom();
        }
    }

    /**
     * Đọc phiên học Flashcard SRS trực tiếp từ cơ sở dữ liệu Room cục bộ khi chạy Offline
     * (hoặc khi chưa có file google-services.json / chưa đăng nhập Firebase).
     */
    private void loadSessionFromLocalRoom() {
        AppExecutors.getInstance().diskIO().execute(() -> {
            Map<String, Note> localNotes = new HashMap<>();
            List<Card> dueQueue = new ArrayList<>();
            try {
                AppDatabase db = AppDatabase.getInstance(getApplicationContext());
                List<String> noteIds = new ArrayList<>();
                try (Cursor cursor = db.query(
                        "SELECT id FROM notes WHERE deck_id = ? AND sync_status != 2 ORDER BY created_at ASC",
                        new Object[]{deckId}
                )) {
                    while (cursor.moveToNext()) {
                        String id = cursor.getString(0);
                        if (id != null && !id.isEmpty()) {
                            noteIds.add(id);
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
                    dueQueue = buildLocalStudyQueue(
                            DictionaryEntityMapper.toCardModels(cardEntities),
                            User.DEFAULT_DAILY_NEW_LIMIT,
                            User.DEFAULT_DAILY_REVIEW_LIMIT
                    );
                }
            } catch (Exception ignored) {
            }

            final List<Card> resolvedQueue = dueQueue;
            AppExecutors.getInstance().mainThread().execute(() -> {
                if (isFinishing()) {
                    return;
                }
                progressLoading.setVisibility(View.GONE);
                noteMap.clear();
                noteMap.putAll(localNotes);
                studyQueue.clear();
                studyQueue.addAll(resolvedQueue);
                totalInitialCards = studyQueue.size();
                completedCount = 0;
                showNextCard();
            });
        });
    }

    @NonNull
    private static List<Card> buildLocalStudyQueue(@NonNull List<Card> cards,
                                                   int dailyNewLimit,
                                                   int dailyReviewLimit) {
        Timestamp now = Timestamp.now();
        List<Card> relearningDue = new ArrayList<>();
        List<Card> reviewDue = new ArrayList<>();
        List<Card> newCards = new ArrayList<>();

        for (Card card : cards) {
            if (card == null || card.isSuspended()) {
                continue;
            }
            CardStatus status = card.getStatus();
            boolean due = card.getDueDate() == null || card.getDueDate().compareTo(now) <= 0;
            if (status == CardStatus.RELEARNING && due) {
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
        relearningDue.sort(dueDateAsc);
        reviewDue.sort(dueDateAsc);
        newCards.sort(dueDateAsc);

        List<Card> queue = new ArrayList<>();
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

    private void persistCardLocallyIfPresent(@NonNull Card card) {
        AppExecutors.getInstance().diskIO().execute(() -> {
            try {
                AppDatabase db = AppDatabase.getInstance(getApplicationContext());
                if (card.getNoteId() != null && db.noteDao().getByIdSync(card.getNoteId()) != null) {
                    db.cardDao().upsert(DictionaryEntityMapper.toEntity(card, SyncStatus.PENDING_UPSERT));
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
        isAnswerRevealed = false;

        updateProgressHeader();
        layoutSessionDone.setVisibility(View.GONE);
        layoutCardTools.setVisibility(View.VISIBLE);
        cardFlashcard.setVisibility(View.VISIBLE);
        dividerCardAnswer.setVisibility(View.GONE);
        layoutCardBack.setVisibility(View.GONE);
        btnShowAnswer.setVisibility(View.VISIBLE);
        layoutRatingButtons.setVisibility(View.GONE);

        CardType cardType = currentCard.getCardType() != null
                ? currentCard.getCardType()
                : CardType.FRONT_TO_BACK;

        String word = currentNote != null ? currentNote.getWord() : "(Không có dữ liệu từ)";
        String phonetic = currentNote != null && currentNote.getPhonetic() != null ? currentNote.getPhonetic() : "";
        String pos = currentNote != null && currentNote.getPartOfSpeech() != null ? currentNote.getPartOfSpeech() : "";
        String meaning = currentNote != null ? currentNote.getMeaning() : "";
        String example = currentNote != null && currentNote.getExampleSentence() != null ? currentNote.getExampleSentence() : "";
        String exampleMeaning = currentNote != null && currentNote.getExampleMeaning() != null ? currentNote.getExampleMeaning() : "";

        tvCardTypeBadge.setText(cardType.name() + "  •  " + currentCard.getStatusValue());

        if (cardType == CardType.BACK_TO_FRONT) {
            tvCardFrontMain.setText(meaning);
            tvCardFrontSub.setText("Hãy nhớ lại từ tiếng nước ngoài tương ứng");
            tvCardBackMeaning.setText(word + (phonetic.isEmpty() ? "" : "\n" + phonetic));
        } else if (cardType == CardType.LISTENING) {
            tvCardFrontMain.setText("🔊 Nghe và đoán từ");
            tvCardFrontSub.setText("Chạm nút “Nghe phát âm” ở góc trên");
            tvCardBackMeaning.setText(word + " — " + meaning);
            speakCurrentWord();
        } else {
            tvCardFrontMain.setText(word);
            StringBuilder sub = new StringBuilder(phonetic);
            if (!pos.isEmpty()) {
                if (sub.length() > 0) {
                    sub.append("  •  ");
                }
                sub.append(pos);
            }
            tvCardFrontSub.setText(sub.toString());
            tvCardBackMeaning.setText(meaning);
        }

        if (!example.isEmpty()) {
            tvCardBackExample.setVisibility(View.VISIBLE);
            tvCardBackExample.setText("“" + example + "”");
        } else {
            tvCardBackExample.setVisibility(View.GONE);
        }

        if (!exampleMeaning.isEmpty()) {
            tvCardBackExampleMeaning.setVisibility(View.VISIBLE);
            tvCardBackExampleMeaning.setText(exampleMeaning);
        } else {
            tvCardBackExampleMeaning.setVisibility(View.GONE);
        }
    }

    private void revealAnswer() {
        if (isAnswerRevealed) {
            return;
        }
        isAnswerRevealed = true;
        cardFlashcard.animate()
                .scaleX(0.97f)
                .scaleY(0.97f)
                .setDuration(90L)
                .withEndAction(() -> {
                    dividerCardAnswer.setVisibility(View.VISIBLE);
                    layoutCardBack.setVisibility(View.VISIBLE);
                    btnShowAnswer.setVisibility(View.GONE);
                    layoutRatingButtons.setVisibility(View.VISIBLE);
                    cardFlashcard.animate().scaleX(1f).scaleY(1f).setDuration(120L).start();
                })
                .start();
    }

    private void submitRating(@NonNull Difficulty difficulty, int fixedDays) {
        if (currentCard == null) {
            return;
        }
        final Card reviewedCard = currentCard;
        setRatingButtonsEnabled(false);

        AnkiBackendFacade.getInstance().submitDifficultyReview(
                reviewedCard,
                difficulty,
                fixedDays,
                new DataCallback<Card>() {
                    @Override
                    public void onSuccess(Card updatedCard) {
                        Card resolved = updatedCard != null ? updatedCard : reviewedCard;
                        persistCardLocallyIfPresent(resolved);
                        if (isFinishing()) {
                            return;
                        }
                        setRatingButtonsEnabled(true);
                        if (difficulty == Difficulty.AGAIN) {
                            // Nếu chọn Quên -> đẩy lại vào cuối hàng đợi để ôn lại trong phiên
                            studyQueue.offer(resolved);
                        } else {
                            completedCount++;
                        }
                        showNextCard();
                    }

                    @Override
                    public void onError(Exception e) {
                        // Vẫn lưu tiến độ SRS đã tính bởi SrsScheduler vào Room cục bộ khi chạy Offline
                        persistCardLocallyIfPresent(reviewedCard);
                        if (isFinishing()) {
                            return;
                        }
                        setRatingButtonsEnabled(true);
                        if (difficulty == Difficulty.AGAIN) {
                            studyQueue.offer(reviewedCard);
                        } else {
                            completedCount++;
                        }
                        showNextCard();
                    }
                }
        );
    }

    private void showFlagPickerDialog() {
        if (currentCard == null || currentCard.getId() == null) {
            return;
        }
        List<String> labels = new ArrayList<>();
        labels.add("Bỏ gắn cờ");
        for (Flag flag : userFlags) {
            labels.add(flag.getName() + " (" + flag.getColorCode() + ")");
        }

        new AlertDialog.Builder(this)
                .setTitle("Chọn cờ đánh dấu cho thẻ")
                .setItems(labels.toArray(new String[0]), (dialog, which) -> {
                    String flagId = (which == 0) ? null : userFlags.get(which - 1).getId();
                    final Card targetCard = currentCard;
                    AnkiBackendFacade.getInstance().assignFlagToCard(
                            targetCard.getId(),
                            flagId,
                            new DataCallback<Void>() {
                                @Override
                                public void onSuccess(Void data) {
                                    targetCard.setFlagId(flagId);
                                    persistCardLocallyIfPresent(targetCard);
                                    Toast.makeText(FlashcardSessionActivity.this,
                                            "Đã cập nhật cờ cho thẻ!", Toast.LENGTH_SHORT).show();
                                }

                                @Override
                                public void onError(Exception e) {
                                    targetCard.setFlagId(flagId);
                                    persistCardLocallyIfPresent(targetCard);
                                    Toast.makeText(FlashcardSessionActivity.this,
                                            "Đã cập nhật cờ cục bộ cho thẻ!", Toast.LENGTH_SHORT).show();
                                }
                            }
                    );
                })
                .show();
    }

    private void suspendCurrentCard() {
        if (currentCard == null || currentCard.getId() == null) {
            return;
        }
        final Card targetCard = currentCard;
        AnkiBackendFacade.getInstance().toggleSuspendCard(
                targetCard.getId(),
                true,
                new DataCallback<Void>() {
                    @Override
                    public void onSuccess(Void data) {
                        targetCard.setSuspended(true);
                        persistCardLocallyIfPresent(targetCard);
                        Toast.makeText(FlashcardSessionActivity.this,
                                "Đã tạm ẩn thẻ này khỏi hàng đợi ôn tập.", Toast.LENGTH_SHORT).show();
                        completedCount++;
                        showNextCard();
                    }

                    @Override
                    public void onError(Exception e) {
                        targetCard.setSuspended(true);
                        persistCardLocallyIfPresent(targetCard);
                        Toast.makeText(FlashcardSessionActivity.this,
                                "Đã tạm ẩn thẻ cục bộ khỏi hàng đợi ôn tập.", Toast.LENGTH_SHORT).show();
                        completedCount++;
                        showNextCard();
                    }
                }
        );
    }

    private void showSessionCompleted() {
        updateProgressHeader();
        layoutCardTools.setVisibility(View.GONE);
        cardFlashcard.setVisibility(View.GONE);
        btnShowAnswer.setVisibility(View.GONE);
        layoutRatingButtons.setVisibility(View.GONE);
        layoutSessionDone.setVisibility(View.VISIBLE);
    }

    private void updateProgressHeader() {
        int safeTotal = Math.max(totalInitialCards, completedCount);
        tvCounter.setText(completedCount + " / " + safeTotal);
        progressSession.setMax(Math.max(1, safeTotal));
        progressSession.setProgress(completedCount);
    }

    private void setRatingButtonsEnabled(boolean enabled) {
        findViewById(R.id.btnRateAgain).setEnabled(enabled);
        findViewById(R.id.btnRateHard).setEnabled(enabled);
        findViewById(R.id.btnRateMedium).setEnabled(enabled);
        findViewById(R.id.btnRateEasy).setEnabled(enabled);
    }

    private void speakCurrentWord() {
        if (currentNote == null || currentNote.getWord() == null || currentNote.getWord().trim().isEmpty()) {
            return;
        }
        if (ttsReady && textToSpeech != null) {
            textToSpeech.speak(currentNote.getWord(), TextToSpeech.QUEUE_FLUSH, null, "anki_tts");
        } else {
            Toast.makeText(this, "Trình phát âm TTS đang khởi tạo…", Toast.LENGTH_SHORT).show();
        }
    }
}
