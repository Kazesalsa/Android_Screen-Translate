package com.dack.screentranslate.feature_anki.data.repository;

import com.dack.screentranslate.common.model.Flag;
import com.dack.screentranslate.common.utils.DataCallback;
import com.dack.screentranslate.common.utils.ValidationUtils;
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
        if (ValidationUtils.isBlank(userId)) {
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
        if (ValidationUtils.isBlank(flag.getUserId())) {
            callback.onError(new IllegalArgumentException("User ID must not be empty"));
            return;
        }
        if (ValidationUtils.isBlank(flag.getName())) {
            callback.onError(new IllegalArgumentException("Flag name must not be empty"));
            return;
        }
        if (!ValidationUtils.isValidHexColor(flag.getColorCode())) {
            callback.onError(new IllegalArgumentException("Flag color code must be a valid #RRGGBB hex value"));
            return;
        }
        flag.setUserId(flag.getUserId().trim());
        flag.setName(flag.getName().trim());
        flag.setColorCode(ValidationUtils.normalizeHexColor(flag.getColorCode()));
        flag.setDescription(ValidationUtils.normalizeNullable(flag.getDescription()));
        if (flag.getCreatedAt() == null) {
            flag.setCreatedAt(Timestamp.now());
        }
        remoteDataSource.createFlag(flag, callback);
    }

    public void updateFlag(Flag flag, DataCallback<Void> callback) {
        if (flag == null || ValidationUtils.isBlank(flag.getId())) {
            callback.onError(new IllegalArgumentException("Flag ID must not be empty"));
            return;
        }
        if (ValidationUtils.isBlank(flag.getName())) {
            callback.onError(new IllegalArgumentException("Flag name must not be empty"));
            return;
        }
        if (!ValidationUtils.isValidHexColor(flag.getColorCode())) {
            callback.onError(new IllegalArgumentException("Flag color code must be a valid #RRGGBB hex value"));
            return;
        }
        flag.setId(flag.getId().trim());
        flag.setName(flag.getName().trim());
        flag.setColorCode(ValidationUtils.normalizeHexColor(flag.getColorCode()));
        flag.setDescription(ValidationUtils.normalizeNullable(flag.getDescription()));
        remoteDataSource.updateFlag(flag, callback);
    }

    public void deleteFlag(String flagId, DataCallback<Void> callback) {
        if (ValidationUtils.isBlank(flagId)) {
            callback.onError(new IllegalArgumentException("Flag ID must not be empty"));
            return;
        }
        remoteDataSource.deleteFlag(flagId.trim(), callback);
    }
}
