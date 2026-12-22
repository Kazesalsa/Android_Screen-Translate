package com.dack.screentranslate.feature_anki.data.repository;

import com.dack.screentranslate.common.model.Flag;
import com.dack.screentranslate.common.model.User;
import com.dack.screentranslate.common.utils.DataCallback;
import com.dack.screentranslate.common.utils.ValidationUtils;
import com.dack.screentranslate.feature_anki.data.remote.UserRemoteDataSource;
import com.google.firebase.Timestamp;

import java.util.ArrayList;
import java.util.List;

public class UserRepository {

    private final UserRemoteDataSource remoteDataSource;

    public UserRepository() {
        this(new UserRemoteDataSource());
    }

    public UserRepository(UserRemoteDataSource remoteDataSource) {
        this.remoteDataSource = remoteDataSource;
    }

    public void createUserWithDefaultFlags(User user, DataCallback<User> callback) {
        if (user == null) {
            callback.onError(new IllegalArgumentException("User must not be null"));
            return;
        }
        if (ValidationUtils.isBlank(user.getUsername())) {
            callback.onError(new IllegalArgumentException("Username must not be empty"));
            return;
        }
        if (ValidationUtils.isBlank(user.getFullName())) {
            callback.onError(new IllegalArgumentException("Full name must not be empty"));
            return;
        }
        if (ValidationUtils.isBlank(user.getEmail())) {
            callback.onError(new IllegalArgumentException("Email must not be empty"));
            return;
        }

        user.setId(ValidationUtils.normalizeNullable(user.getId()));
        user.setUsername(user.getUsername().trim());
        user.setFullName(user.getFullName().trim());
        user.setEmail(user.getEmail().trim());
        if (user.getDailyNewLimit() < 0) {
            user.setDailyNewLimit(User.DEFAULT_DAILY_NEW_LIMIT);
        }
        if (user.getDailyReviewLimit() < 0) {
            user.setDailyReviewLimit(User.DEFAULT_DAILY_REVIEW_LIMIT);
        }

        Timestamp now = Timestamp.now();
        if (user.getCreatedAt() == null) {
            user.setCreatedAt(now);
        }
        if (user.getUpdatedAt() == null) {
            user.setUpdatedAt(now);
        }

        List<Flag> defaultFlags = buildDefaultFlags(user.getId(), now);
        remoteDataSource.saveUserWithFlagsBatch(user, defaultFlags, callback);
    }

    public void getUserById(String userId, DataCallback<User> callback) {
        if (ValidationUtils.isBlank(userId)) {
            callback.onError(new IllegalArgumentException("User ID must not be empty"));
            return;
        }
        remoteDataSource.getUserById(userId.trim(), callback);
    }

    public void updateDailyLimits(String userId,
                                  int dailyNewLimit,
                                  int dailyReviewLimit,
                                  DataCallback<Void> callback) {
        if (ValidationUtils.isBlank(userId)) {
            callback.onError(new IllegalArgumentException("User ID must not be empty"));
            return;
        }
        if (dailyNewLimit < 0 || dailyReviewLimit < 0) {
            callback.onError(new IllegalArgumentException("Daily limits must be non-negative"));
            return;
        }
        remoteDataSource.updateDailyLimits(userId.trim(), dailyNewLimit, dailyReviewLimit, callback);
    }

    public void updateSrsConfig(String userId,
                                com.dack.screentranslate.feature_anki.srs.SrsConfig config,
                                DataCallback<Void> callback) {
        if (ValidationUtils.isBlank(userId)) {
            callback.onError(new IllegalArgumentException("User ID must not be empty"));
            return;
        }
        com.dack.screentranslate.feature_anki.srs.SrsConfig resolved =
                config != null ? config : com.dack.screentranslate.feature_anki.srs.SrsConfig.standard();
        remoteDataSource.updateSrsConfig(userId.trim(), resolved, callback);
    }

    private List<Flag> buildDefaultFlags(String userId, Timestamp now) {
        List<Flag> flags = new ArrayList<>();
        String ownerId = userId != null ? userId : "";
        flags.add(new Flag(null, ownerId, "Blue", "#3B82F6", null, true, now));
        flags.add(new Flag(null, ownerId, "Green", "#22C55E", null, true, now));
        flags.add(new Flag(null, ownerId, "Red", "#EF4444", null, true, now));
        return flags;
    }
}
