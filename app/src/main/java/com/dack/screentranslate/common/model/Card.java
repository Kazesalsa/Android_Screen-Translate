package com.dack.screentranslate.common.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.dack.screentranslate.common.config.FirestoreMapper;
import com.dack.screentranslate.common.model.enums.CardStatus;
import com.dack.screentranslate.common.model.enums.CardType;
import com.dack.screentranslate.common.model.enums.Difficulty;
import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentId;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.Exclude;
import com.google.firebase.firestore.PropertyName;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Model thẻ học & trạng thái ôn tập (SRS) ánh xạ với Collection "cards" trên Cloud Firestore.
 * Các trường Enum (cardType, status, difficulty) được lưu dưới dạng String trên Firestore
 * và chuyển đổi an toàn không gây NullPointerException hay IllegalArgumentException.
 */
public class Card {

    public static final String FIELD_NOTE_ID = "note_id";
    public static final String FIELD_DECK_ID = "deck_id";
    public static final String FIELD_FLAG_ID = "flag_id";
    public static final String FIELD_CARD_TYPE = "card_type";
    public static final String FIELD_STATUS = "status";
    public static final String FIELD_DIFFICULTY = "difficulty";
    public static final String FIELD_IS_SUSPENDED = "is_suspended";
    public static final String FIELD_IS_FLEXIBLE = "is_flexible";
    public static final String FIELD_FLEXIBLE_INTERVAL_VALUE = "flexible_interval_value";
    public static final String FIELD_FLEXIBLE_INTERVAL_UNIT = "flexible_interval_unit";
    public static final String FIELD_INTERVAL = "interval";
    public static final String FIELD_LAST_REVIEWED_AT = "last_reviewed_at";
    public static final String FIELD_DUE_DATE = "due_date";

    public static final String FLEXIBLE_UNIT_HOURS = "HOURS";
    public static final String FLEXIBLE_UNIT_DAYS = "DAYS";
    public static final int DEFAULT_FLEXIBLE_INTERVAL_VALUE = 1;

    @DocumentId
    private String id;

    private String noteId;
    private String deckId;

    @Nullable
    private String flagId;

    @NonNull
    private CardType cardType = CardType.FRONT_TO_BACK;

    @NonNull
    private CardStatus status = CardStatus.NEW;

    @Nullable
    private Difficulty difficulty;

    private boolean isSuspended = false;
    private boolean isFlexible = false;
    private int flexibleIntervalValue = DEFAULT_FLEXIBLE_INTERVAL_VALUE;
    @NonNull
    private String flexibleIntervalUnit = FLEXIBLE_UNIT_DAYS;
    private int interval = 0;

    @Nullable
    private Timestamp lastReviewedAt;

    @Nullable
    private Timestamp dueDate;

    /**
     * Constructor rỗng mặc định bắt buộc cho Cloud Firestore deserialization.
     */
    public Card() {
    }

    public Card(@Nullable String id,
                @NonNull String noteId,
                @NonNull String deckId,
                @Nullable String flagId,
                @NonNull CardType cardType,
                @NonNull CardStatus status,
                @Nullable Difficulty difficulty,
                boolean isSuspended,
                int interval,
                @Nullable Timestamp lastReviewedAt,
                @Nullable Timestamp dueDate) {
        this(id, noteId, deckId, flagId, cardType, status, difficulty, isSuspended,
                false, DEFAULT_FLEXIBLE_INTERVAL_VALUE, FLEXIBLE_UNIT_DAYS,
                interval, lastReviewedAt, dueDate);
    }

    public Card(@Nullable String id,
                @NonNull String noteId,
                @NonNull String deckId,
                @Nullable String flagId,
                @NonNull CardType cardType,
                @NonNull CardStatus status,
                @Nullable Difficulty difficulty,
                boolean isSuspended,
                boolean isFlexible,
                int flexibleIntervalValue,
                @Nullable String flexibleIntervalUnit,
                int interval,
                @Nullable Timestamp lastReviewedAt,
                @Nullable Timestamp dueDate) {
        this.id = id;
        this.noteId = noteId;
        this.deckId = deckId;
        this.flagId = flagId;
        this.cardType = cardType;
        this.status = status;
        this.difficulty = difficulty;
        this.isSuspended = isSuspended;
        this.isFlexible = isFlexible;
        this.flexibleIntervalValue = Math.max(1, flexibleIntervalValue);
        this.flexibleIntervalUnit = normalizeFlexibleUnit(flexibleIntervalUnit);
        this.interval = interval;
        this.lastReviewedAt = lastReviewedAt;
        this.dueDate = dueDate;
    }

    @NonNull
    public static String normalizeFlexibleUnit(@Nullable String rawUnit) {
        if (rawUnit != null && FLEXIBLE_UNIT_HOURS.equalsIgnoreCase(rawUnit.trim())) {
            return FLEXIBLE_UNIT_HOURS;
        }
        return FLEXIBLE_UNIT_DAYS;
    }

    @DocumentId
    @Nullable
    public String getId() {
        return id;
    }

    @DocumentId
    public void setId(@Nullable String id) {
        this.id = id;
    }

    @PropertyName(FIELD_NOTE_ID)
    public String getNoteId() {
        return noteId;
    }

    @PropertyName(FIELD_NOTE_ID)
    public void setNoteId(String noteId) {
        this.noteId = noteId;
    }

    @PropertyName(FIELD_DECK_ID)
    public String getDeckId() {
        return deckId;
    }

    @PropertyName(FIELD_DECK_ID)
    public void setDeckId(String deckId) {
        this.deckId = deckId;
    }

    @PropertyName(FIELD_FLAG_ID)
    @Nullable
    public String getFlagId() {
        return flagId;
    }

    @PropertyName(FIELD_FLAG_ID)
    public void setFlagId(@Nullable String flagId) {
        this.flagId = flagId;
    }

    // --- Enum: CardType (Firestore lưu String ở field "card_type") ---

    @Exclude
    @NonNull
    public CardType getCardType() {
        return cardType;
    }

    @Exclude
    public void setCardType(@Nullable CardType cardType) {
        this.cardType = cardType != null ? cardType : CardType.FRONT_TO_BACK;
    }

    @PropertyName(FIELD_CARD_TYPE)
    @NonNull
    public String getCardTypeValue() {
        return cardType.name();
    }

    @PropertyName(FIELD_CARD_TYPE)
    public void setCardTypeValue(@Nullable String value) {
        this.cardType = CardType.fromValueOrDefault(value, CardType.FRONT_TO_BACK);
    }

    // --- Enum: CardStatus (Firestore lưu String ở field "status") ---

    @Exclude
    @NonNull
    public CardStatus getStatus() {
        return status;
    }

    @Exclude
    public void setStatus(@Nullable CardStatus status) {
        this.status = status != null ? status : CardStatus.NEW;
    }

    @PropertyName(FIELD_STATUS)
    @NonNull
    public String getStatusValue() {
        return status.name();
    }

    @PropertyName(FIELD_STATUS)
    public void setStatusValue(@Nullable String value) {
        this.status = CardStatus.fromValueOrDefault(value, CardStatus.NEW);
    }

    // --- Enum: Difficulty (Firestore lưu String ở field "difficulty", nullable khi NEW) ---

    @Exclude
    @Nullable
    public Difficulty getDifficulty() {
        return difficulty;
    }

    @Exclude
    public void setDifficulty(@Nullable Difficulty difficulty) {
        this.difficulty = difficulty;
    }

    @PropertyName(FIELD_DIFFICULTY)
    @Nullable
    public String getDifficultyValue() {
        return FirestoreMapper.enumToString(difficulty);
    }

    @PropertyName(FIELD_DIFFICULTY)
    public void setDifficultyValue(@Nullable String value) {
        this.difficulty = Difficulty.fromValue(value);
    }

    @PropertyName(FIELD_IS_SUSPENDED)
    public boolean isSuspended() {
        return isSuspended;
    }

    @PropertyName(FIELD_IS_SUSPENDED)
    public void setSuspended(boolean suspended) {
        isSuspended = suspended;
    }

    @PropertyName(FIELD_IS_FLEXIBLE)
    public boolean isFlexible() {
        return isFlexible;
    }

    @PropertyName(FIELD_IS_FLEXIBLE)
    public void setFlexible(boolean flexible) {
        isFlexible = flexible;
    }

    @PropertyName(FIELD_FLEXIBLE_INTERVAL_VALUE)
    public int getFlexibleIntervalValue() {
        return Math.max(1, flexibleIntervalValue);
    }

    @PropertyName(FIELD_FLEXIBLE_INTERVAL_VALUE)
    public void setFlexibleIntervalValue(int flexibleIntervalValue) {
        this.flexibleIntervalValue = Math.max(1, flexibleIntervalValue);
    }

    @PropertyName(FIELD_FLEXIBLE_INTERVAL_UNIT)
    @NonNull
    public String getFlexibleIntervalUnit() {
        return normalizeFlexibleUnit(flexibleIntervalUnit);
    }

    @PropertyName(FIELD_FLEXIBLE_INTERVAL_UNIT)
    public void setFlexibleIntervalUnit(@Nullable String flexibleIntervalUnit) {
        this.flexibleIntervalUnit = normalizeFlexibleUnit(flexibleIntervalUnit);
    }

    @Exclude
    public boolean isFlexibleHourly() {
        return FLEXIBLE_UNIT_HOURS.equals(getFlexibleIntervalUnit());
    }

    @Exclude
    public long getFlexibleDurationMillis() {
        int safeValue = getFlexibleIntervalValue();
        if (isFlexibleHourly()) {
            return TimeUnit.HOURS.toMillis(safeValue);
        }
        return TimeUnit.DAYS.toMillis(safeValue);
    }

    @Exclude
    @NonNull
    public String formatFlexibleCycleLabel() {
        int safeValue = getFlexibleIntervalValue();
        return safeValue + (isFlexibleHourly() ? " giờ" : " ngày");
    }

    @PropertyName(FIELD_INTERVAL)
    public int getInterval() {
        return interval;
    }

    @PropertyName(FIELD_INTERVAL)
    public void setInterval(int interval) {
        this.interval = interval;
    }

    @PropertyName(FIELD_LAST_REVIEWED_AT)
    @Nullable
    public Timestamp getLastReviewedAt() {
        return lastReviewedAt;
    }

    @PropertyName(FIELD_LAST_REVIEWED_AT)
    public void setLastReviewedAt(@Nullable Timestamp lastReviewedAt) {
        this.lastReviewedAt = lastReviewedAt;
    }

    @PropertyName(FIELD_DUE_DATE)
    @Nullable
    public Timestamp getDueDate() {
        return dueDate;
    }

    @PropertyName(FIELD_DUE_DATE)
    public void setDueDate(@Nullable Timestamp dueDate) {
        this.dueDate = dueDate;
    }

    /**
     * Chuyển đổi Object sang Map để ghi lên Firestore (không bao gồm Document ID).
     */
    @NonNull
    public Map<String, Object> toMap() {
        Map<String, Object> map = new HashMap<>();
        map.put(FIELD_NOTE_ID, noteId != null ? noteId : "");
        map.put(FIELD_DECK_ID, deckId != null ? deckId : "");
        map.put(FIELD_FLAG_ID, flagId);
        map.put(FIELD_CARD_TYPE, cardType.name());
        map.put(FIELD_STATUS, status.name());
        map.put(FIELD_DIFFICULTY, FirestoreMapper.enumToString(difficulty));
        map.put(FIELD_IS_SUSPENDED, isSuspended);
        map.put(FIELD_IS_FLEXIBLE, isFlexible);
        map.put(FIELD_FLEXIBLE_INTERVAL_VALUE, getFlexibleIntervalValue());
        map.put(FIELD_FLEXIBLE_INTERVAL_UNIT, getFlexibleIntervalUnit());
        map.put(FIELD_INTERVAL, interval);
        map.put(FIELD_LAST_REVIEWED_AT, lastReviewedAt);
        map.put(FIELD_DUE_DATE, dueDate != null ? dueDate : Timestamp.now());
        return map;
    }

    /**
     * Ánh xạ an toàn từ DocumentSnapshot sang Card.
     */
    @Nullable
    public static Card fromDocument(@Nullable DocumentSnapshot document) {
        if (document == null || !document.exists()) {
            return null;
        }
        return fromMap(document.getId(), document.getData());
    }

    /**
     * Ánh xạ an toàn từ Map dữ liệu Firestore sang Card.
     */
    @NonNull
    public static Card fromMap(@Nullable String id, @Nullable Map<String, Object> map) {
        Card card = new Card();
        card.setId(id);
        if (map == null) {
            return card;
        }
        card.setNoteId(FirestoreMapper.getStringOrDefault(map, FIELD_NOTE_ID, ""));
        card.setDeckId(FirestoreMapper.getStringOrDefault(map, FIELD_DECK_ID, ""));
        card.setFlagId(FirestoreMapper.getString(map, FIELD_FLAG_ID));
        card.setCardType(CardType.fromValueOrDefault(
                FirestoreMapper.getString(map, FIELD_CARD_TYPE),
                CardType.FRONT_TO_BACK
        ));
        card.setStatus(CardStatus.fromValueOrDefault(
                FirestoreMapper.getString(map, FIELD_STATUS),
                CardStatus.NEW
        ));
        card.setDifficulty(Difficulty.fromValue(FirestoreMapper.getString(map, FIELD_DIFFICULTY)));
        card.setSuspended(FirestoreMapper.getBoolean(map, FIELD_IS_SUSPENDED, false));
        card.setFlexible(FirestoreMapper.getBoolean(map, FIELD_IS_FLEXIBLE, false));
        card.setFlexibleIntervalValue(FirestoreMapper.getInt(
                map, FIELD_FLEXIBLE_INTERVAL_VALUE, DEFAULT_FLEXIBLE_INTERVAL_VALUE));
        card.setFlexibleIntervalUnit(FirestoreMapper.getStringOrDefault(
                map, FIELD_FLEXIBLE_INTERVAL_UNIT, FLEXIBLE_UNIT_DAYS));
        card.setInterval(FirestoreMapper.getInt(map, FIELD_INTERVAL, 0));
        card.setLastReviewedAt(FirestoreMapper.getTimestamp(map, FIELD_LAST_REVIEWED_AT));
        card.setDueDate(FirestoreMapper.getTimestampOrDefault(map, FIELD_DUE_DATE, Timestamp.now()));
        return card;
    }
}
