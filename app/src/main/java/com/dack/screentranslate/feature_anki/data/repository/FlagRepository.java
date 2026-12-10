package com.dack.screentranslate.feature_anki.data.repository;

import com.dack.screentranslate.common.model.Flag;
import com.dack.screentranslate.common.utils.DataCallback;
import com.dack.screentranslate.feature_anki.data.remote.FlagRemoteDataSource;
import com.google.firebase.Timestamp;

import java.util.List;

public class FlagRepository {

    private final FlagRemoteDataSource remoteDataSource;

    public FlagRepository() {
        this(new FlagRemoteDataSource());
    }

    public FlagRepository(FlagRemoteDataSource remoteDataSource) {
        this.remoteDataSource = remoteDataSource;
    }

    public void getFlagsByUser(String userId, DataCallback<List<Flag>> callback) {
        if (isBlank(userId)) {
            callback.onError(new IllegalArgumentException("User ID must not be empty"));
            return;
        }
        remoteDataSource.getFlagsByUser(userId.trim(), callback);
    }

    public void createFlag(Flag flag, DataCallback<Flag> callback) {
        if (flag == null) {
            callback.onError(new IllegalArgumentException("Flag must not be null"));
            return;
        }
        if (isBlank(flag.getUserId())) {
            callback.onError(new IllegalArgumentException("User ID must not be empty"));
            return;
        }
        if (isBlank(flag.getName())) {
            callback.onError(new IllegalArgumentException("Flag name must not be empty"));
            return;
        }
        if (isBlank(flag.getColorCode())) {
            callback.onError(new IllegalArgumentException("Flag color code must not be empty"));
            return;
        }
        flag.setUserId(flag.getUserId().trim());
        flag.setName(flag.getName().trim());
        flag.setColorCode(flag.getColorCode().trim());
        if (flag.getCreatedAt() == null) {
            flag.setCreatedAt(Timestamp.now());
        }
        remoteDataSource.createFlag(flag, callback);
    }

    public void updateFlag(Flag flag, DataCallback<Void> callback) {
        if (flag == null || isBlank(flag.getId())) {
            callback.onError(new IllegalArgumentException("Flag ID must not be empty"));
            return;
        }
        if (isBlank(flag.getName())) {
            callback.onError(new IllegalArgumentException("Flag name must not be empty"));
            return;
        }
        if (isBlank(flag.getColorCode())) {
            callback.onError(new IllegalArgumentException("Flag color code must not be empty"));
            return;
        }
        flag.setId(flag.getId().trim());
        flag.setName(flag.getName().trim());
        flag.setColorCode(flag.getColorCode().trim());
        remoteDataSource.updateFlag(flag, callback);
    }

    public void deleteFlag(String flagId, DataCallback<Void> callback) {
        if (isBlank(flagId)) {
            callback.onError(new IllegalArgumentException("Flag ID must not be empty"));
            return;
        }
        remoteDataSource.deleteFlag(flagId.trim(), callback);
    }

    private boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
