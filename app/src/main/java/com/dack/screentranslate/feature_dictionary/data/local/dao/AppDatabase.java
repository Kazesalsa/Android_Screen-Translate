package com.dack.screentranslate.feature_dictionary.data.local.dao;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;

import com.dack.screentranslate.feature_dictionary.data.local.entity.CardEntity;
import com.dack.screentranslate.feature_dictionary.data.local.entity.DeckEntity;
import com.dack.screentranslate.feature_dictionary.data.local.entity.DictionaryCacheEntity;
import com.dack.screentranslate.feature_dictionary.data.local.entity.NoteEntity;
import com.dack.screentranslate.feature_dictionary.data.local.entity.TranslationHistoryEntity;

/**
 * Cơ sở dữ liệu Room cục bộ cho phân hệ Từ điển (feature_dictionary).
 * Lưu chỉ mục đọc/tìm kiếm offline cho decks/notes/cards (đồng bộ 2 chiều với Firestore)
 * cùng dữ liệu cục bộ thiết bị gồm translation_history và dictionary_cache.
 */
@Database(
        entities = {
                DeckEntity.class,
                NoteEntity.class,
                CardEntity.class,
                TranslationHistoryEntity.class,
                DictionaryCacheEntity.class
        },
        version = 1,
        exportSchema = false
)
public abstract class AppDatabase extends RoomDatabase {

    public static final String DATABASE_NAME = "screen_translate_dictionary.db";

    private static volatile AppDatabase instance;

    public abstract DeckDao deckDao();

    public abstract NoteDao noteDao();

    public abstract CardDao cardDao();

    public abstract TranslationHistoryDao translationHistoryDao();

    public abstract DictionaryCacheDao dictionaryCacheDao();

    /**
     * Lấy Singleton instance của AppDatabase (thread-safe double-checked locking).
     */
    @NonNull
    public static AppDatabase getInstance(@NonNull Context context) {
        if (instance == null) {
            synchronized (AppDatabase.class) {
                if (instance == null) {
                    instance = Room.databaseBuilder(
                                    context.getApplicationContext(),
                                    AppDatabase.class,
                                    DATABASE_NAME
                            )
                            .fallbackToDestructiveMigration()
                            .build();
                }
            }
        }
        return instance;
    }
}
