package com.dack.screentranslate.feature_dictionary.data.local.entity;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Ignore;
import androidx.room.Index;
import androidx.room.PrimaryKey;

import com.dack.screentranslate.common.model.enums.CardStatus;
import com.dack.screentranslate.common.model.enums.CardType;

/**
 * Thực thể Room lưu trữ thẻ học & trạng thái ôn tập SRS (ánh xạ bảng "cards").
 * Ràng buộc khóa ngoại tới bảng "notes" (CASCADE khi xóa Note).
 */
@Entity(
        tableName = "cards",
        foreignKeys = {
                @ForeignKey(
                        entity = NoteEntity.class,
                        parentColumns = "id",
                        childColumns = "note_id",
                        onDelete = ForeignKey.CASCADE
                )
        },
        indices = {
                @Index(value = {"note_id"}),
                @Index(value = {"deck_id"}),
                @Index(value = {"flag_id"}),
                @Index(value = {"status"})
        }
)
public class CardEntity {

    @PrimaryKey
    @NonNull
    @ColumnInfo(name = "id")
    private String id = "";

    @NonNull
    @ColumnInfo(name = "note_id")
    private String noteId = "";

    @NonNull
    @ColumnInfo(name = "deck_id")
    private String deckId = "";

    @Nullable
    @ColumnInfo(name = "flag_id")
    private String flagId;

    @NonNull
    @ColumnInfo(name = "card_type")
    private String cardType = CardType.FRONT_TO_BACK.name();

    @NonNull
    @ColumnInfo(name = "status")
    private String status = CardStatus.NEW.name();

    @Nullable
    @ColumnInfo(name = "difficulty")
    private String difficulty;

    @ColumnInfo(name = "is_suspended")
    private boolean isSuspended = false;

    @ColumnInfo(name = "is_flexible", defaultValue = "0")
    private boolean isFlexible = false;

    @ColumnInfo(name = "flexible_interval_value", defaultValue = "1")
    private int flexibleIntervalValue = 1;

    @NonNull
    @ColumnInfo(name = "flexible_interval_unit", defaultValue = "DAYS")
    private String flexibleIntervalUnit = "DAYS";

    @ColumnInfo(name = "interval")
    private int interval = 0;

    @Nullable
    @ColumnInfo(name = "last_reviewed_at")
    private Long lastReviewedAt;

    @ColumnInfo(name = "due_date")
    private long dueDate;

    @ColumnInfo(name = "sync_status")
    private int syncStatus = SyncStatus.SYNCED;

    public CardEntity() {
    }

    @Ignore
    public CardEntity(@NonNull String id,
                      @NonNull String noteId,
                      @NonNull String deckId,
                      @Nullable String flagId,
                      @NonNull String cardType,
                      @NonNull String status,
                      @Nullable String difficulty,
                      boolean isSuspended,
                      int interval,
                      @Nullable Long lastReviewedAt,
                      long dueDate,
                      int syncStatus) {
        this(id, noteId, deckId, flagId, cardType, status, difficulty, isSuspended,
                false, 1, "DAYS", interval, lastReviewedAt, dueDate, syncStatus);
    }

    @Ignore
    public CardEntity(@NonNull String id,
                      @NonNull String noteId,
                      @NonNull String deckId,
                      @Nullable String flagId,
                      @NonNull String cardType,
                      @NonNull String status,
                      @Nullable String difficulty,
                      boolean isSuspended,
                      boolean isFlexible,
                      int flexibleIntervalValue,
                      @Nullable String flexibleIntervalUnit,
                      int interval,
                      @Nullable Long lastReviewedAt,
                      long dueDate,
                      int syncStatus) {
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
        this.flexibleIntervalUnit = (flexibleIntervalUnit != null && "HOURS".equalsIgnoreCase(flexibleIntervalUnit.trim()))
                ? "HOURS"
                : "DAYS";
        this.interval = interval;
        this.lastReviewedAt = lastReviewedAt;
        this.dueDate = dueDate;
        this.syncStatus = syncStatus;
    }

    @NonNull
    public String getId() {
        return id;
    }

    public void setId(@NonNull String id) {
        this.id = id;
    }

    @NonNull
    public String getNoteId() {
        return noteId;
    }

    public void setNoteId(@NonNull String noteId) {
        this.noteId = noteId;
    }

    @NonNull
    public String getDeckId() {
        return deckId;
    }

    public void setDeckId(@NonNull String deckId) {
        this.deckId = deckId;
    }

    @Nullable
    public String getFlagId() {
        return flagId;
    }

    public void setFlagId(@Nullable String flagId) {
        this.flagId = flagId;
    }

    @NonNull
    public String getCardType() {
        return cardType;
    }

    public void setCardType(@NonNull String cardType) {
        this.cardType = cardType;
    }

    @NonNull
    public String getStatus() {
        return status;
    }

    public void setStatus(@NonNull String status) {
        this.status = status;
    }

    @Nullable
    public String getDifficulty() {
        return difficulty;
    }

    public void setDifficulty(@Nullable String difficulty) {
        this.difficulty = difficulty;
    }

    public boolean isSuspended() {
        return isSuspended;
    }

    public void setSuspended(boolean suspended) {
        isSuspended = suspended;
    }

    public boolean isFlexible() {
        return isFlexible;
    }

    public void setFlexible(boolean flexible) {
        isFlexible = flexible;
    }

    public int getFlexibleIntervalValue() {
        return flexibleIntervalValue;
    }

    public void setFlexibleIntervalValue(int flexibleIntervalValue) {
        this.flexibleIntervalValue = Math.max(1, flexibleIntervalValue);
    }

    @NonNull
    public String getFlexibleIntervalUnit() {
        return flexibleIntervalUnit;
    }

    public void setFlexibleIntervalUnit(@Nullable String flexibleIntervalUnit) {
        this.flexibleIntervalUnit = (flexibleIntervalUnit != null && "HOURS".equalsIgnoreCase(flexibleIntervalUnit.trim()))
                ? "HOURS"
                : "DAYS";
    }

    public int getInterval() {
        return interval;
    }

    public void setInterval(int interval) {
        this.interval = interval;
    }

    @Nullable
    public Long getLastReviewedAt() {
        return lastReviewedAt;
    }

    public void setLastReviewedAt(@Nullable Long lastReviewedAt) {
        this.lastReviewedAt = lastReviewedAt;
    }

    public long getDueDate() {
        return dueDate;
    }

    public void setDueDate(long dueDate) {
        this.dueDate = dueDate;
    }

    public int getSyncStatus() {
        return syncStatus;
    }

    public void setSyncStatus(int syncStatus) {
        this.syncStatus = syncStatus;
    }
}
