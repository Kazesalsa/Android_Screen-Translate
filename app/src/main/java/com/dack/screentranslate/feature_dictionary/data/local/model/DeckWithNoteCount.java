package com.dack.screentranslate.feature_dictionary.data.local.model;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Embedded;
import androidx.room.Ignore;

import com.dack.screentranslate.feature_dictionary.data.local.entity.DeckEntity;

/**
 * Projection Room kết hợp thông tin bộ thẻ (DeckEntity) kèm số lượng từ vựng hiện có (không tính bản ghi chờ xóa).
 */
public class DeckWithNoteCount {

    @Embedded
    private DeckEntity deck;

    @ColumnInfo(name = "note_count")
    private int noteCount;

    public DeckWithNoteCount() {
    }

    @Ignore
    public DeckWithNoteCount(@NonNull DeckEntity deck, int noteCount) {
        this.deck = deck;
        this.noteCount = noteCount;
    }

    public DeckEntity getDeck() {
        return deck;
    }

    public void setDeck(DeckEntity deck) {
        this.deck = deck;
    }

    public int getNoteCount() {
        return noteCount;
    }

    public void setNoteCount(int noteCount) {
        this.noteCount = noteCount;
    }
}
