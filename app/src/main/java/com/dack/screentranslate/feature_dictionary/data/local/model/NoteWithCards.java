package com.dack.screentranslate.feature_dictionary.data.local.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.Embedded;
import androidx.room.Ignore;
import androidx.room.Relation;

import com.dack.screentranslate.feature_dictionary.data.local.entity.CardEntity;
import com.dack.screentranslate.feature_dictionary.data.local.entity.NoteEntity;
import com.dack.screentranslate.feature_dictionary.data.local.entity.SyncStatus;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Quan hệ Room 1-nhiều giữa một Note (từ vựng gốc) và danh sách các Card (thẻ ôn tập SRS) thuộc Note đó.
 */
public class NoteWithCards {

    @Embedded
    private NoteEntity note;

    @Relation(
            parentColumn = "id",
            entityColumn = "note_id"
    )
    private List<CardEntity> cards;

    public NoteWithCards() {
        this.cards = new ArrayList<>();
    }

    @Ignore
    public NoteWithCards(@NonNull NoteEntity note, @Nullable List<CardEntity> cards) {
        this.note = note;
        this.cards = cards != null ? new ArrayList<>(cards) : new ArrayList<>();
    }

    public NoteEntity getNote() {
        return note;
    }

    public void setNote(NoteEntity note) {
        this.note = note;
    }

    @NonNull
    public List<CardEntity> getCards() {
        return cards != null ? cards : Collections.emptyList();
    }

    public void setCards(@Nullable List<CardEntity> cards) {
        this.cards = cards != null ? new ArrayList<>(cards) : new ArrayList<>();
    }

    /**
     * Trả về danh sách các thẻ còn hiệu lực (loại bỏ thẻ đang ở trạng thái PENDING_DELETE).
     */
    @NonNull
    public List<CardEntity> resolveActiveCards() {
        if (cards == null || cards.isEmpty()) {
            return Collections.emptyList();
        }
        List<CardEntity> active = new ArrayList<>(cards.size());
        for (CardEntity card : cards) {
            if (card != null && card.getSyncStatus() != SyncStatus.PENDING_DELETE) {
                active.add(card);
            }
        }
        return active;
    }
}
