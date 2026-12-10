package com.dack.screentranslate.feature_dictionary.data.local.entity;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.Ignore;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/**
 * Thực thể Room lưu trữ cục bộ bộ thẻ / thư mục từ vựng (ánh xạ bảng "decks").
 * Đồng bộ 2 chiều với Collection "decks" trên Cloud Firestore.
 */
@Entity(
        tableName = "decks",
        indices = {
                @Index(value = {"user_id"}),
                @Index(value = {"parent_deck_id"})
        }
)
public class DeckEntity {

    @PrimaryKey
    @NonNull
    @ColumnInfo(name = "id")
    private String id = "";

    @NonNull
    @ColumnInfo(name = "user_id")
    private String userId = "";

    @Nullable
    @ColumnInfo(name = "parent_deck_id")
    private String parentDeckId;

    @NonNull
    @ColumnInfo(name = "name")
    private String name = "";

    @Nullable
    @ColumnInfo(name = "description")
    private String description;

    @ColumnInfo(name = "created_at")
    private long createdAt;

    @ColumnInfo(name = "updated_at")
    private long updatedAt;

    @ColumnInfo(name = "sync_status")
    private int syncStatus = SyncStatus.SYNCED;

    public DeckEntity() {
    }

    @Ignore
    public DeckEntity(@NonNull String id,
                      @NonNull String userId,
                      @Nullable String parentDeckId,
                      @NonNull String name,
                      @Nullable String description,
                      long createdAt,
                      long updatedAt,
                      int syncStatus) {
        this.id = id;
        this.userId = userId;
        this.parentDeckId = parentDeckId;
        this.name = name;
        this.description = description;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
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
    public String getUserId() {
        return userId;
    }

    public void setUserId(@NonNull String userId) {
        this.userId = userId;
    }

    @Nullable
    public String getParentDeckId() {
        return parentDeckId;
    }

    public void setParentDeckId(@Nullable String parentDeckId) {
        this.parentDeckId = parentDeckId;
    }

    @NonNull
    public String getName() {
        return name;
    }

    public void setName(@NonNull String name) {
        this.name = name;
    }

    @Nullable
    public String getDescription() {
        return description;
    }

    public void setDescription(@Nullable String description) {
        this.description = description;
    }

    public long getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(long createdAt) {
        this.createdAt = createdAt;
    }

    public long getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(long updatedAt) {
        this.updatedAt = updatedAt;
    }

    public int getSyncStatus() {
        return syncStatus;
    }

    public void setSyncStatus(int syncStatus) {
        this.syncStatus = syncStatus;
    }
}
