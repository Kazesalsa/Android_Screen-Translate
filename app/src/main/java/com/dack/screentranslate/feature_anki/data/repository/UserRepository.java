package com.dack.screentranslate.feature_anki.data.repository;

import com.dack.screentranslate.common.model.Flag;
import com.dack.screentranslate.common.model.User;
import com.dack.screentranslate.common.utils.DataCallback;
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
        if (isBlank(user.getUsername())) {
            callback.onError(new IllegalArgumentException("Username must not be empty"));
            return;
        }
        if (isBlank(user.getFullName())) {
            callback.onError(new IllegalArgumentException("Full name must not be empty"));
            return;
        }
        if (isBlank(user.getEmail())) {
            callback.onError(new IllegalArgumentException("Email must not be empty"));
            return;
        }

        if (user.getId() != null) {
            String trimmedId = user.getId().trim();
            user.setId(trimmedId.isEmpty() ? null : trimmedId);
        }
        user.setUsername(user.getUsername().trim());
        user.setFullName(user.getFullName().trim());
        user.setEmail(user.getEmail().trim());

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
        if (isBlank(userId)) {
            callback.onError(new IllegalArgumentException("User ID must not be empty"));
            return;
        }
        remoteDataSource.getUserById(userId.trim(), callback);
    }

    private List<Flag> buildDefaultFlags(String userId, Timestamp now) {
        List<Flag> flags = new ArrayList<>();
        String ownerId = userId != null ? userId : "";
        flags.add(new Flag(null, ownerId, "Blue", "#3B82F6", null, true, now));
        flags.add(new Flag(null, ownerId, "Green", "#22C55E", null, true, now));
        flags.add(new Flag(null, ownerId, "Red", "#EF4444", null, true, now));
        return flags;
    }

    private boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
