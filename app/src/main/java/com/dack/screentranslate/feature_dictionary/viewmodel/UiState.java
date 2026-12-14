package com.dack.screentranslate.feature_dictionary.viewmodel;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Objects;

/**
 * Lớp bao bọc trạng thái bất biến (immutable) cho các thao tác bất đồng bộ trên tầng ViewModel.
 *
 * @param <T> Kiểu dữ liệu mang theo khi thành công.
 */
public final class UiState<T> {

    public enum Status {
        IDLE,
        LOADING,
        SUCCESS,
        ERROR
    }

    private static final UiState<?> IDLE_INSTANCE = new UiState<>(Status.IDLE, null, null);
    private static final UiState<?> LOADING_INSTANCE = new UiState<>(Status.LOADING, null, null);

    @NonNull
    private final Status status;

    @Nullable
    private final T data;

    @Nullable
    private final String errorMessage;

    private UiState(@NonNull Status status, @Nullable T data, @Nullable String errorMessage) {
        this.status = Objects.requireNonNull(status, "status must not be null");
        this.data = data;
        this.errorMessage = errorMessage;
    }

    @SuppressWarnings("unchecked")
    @NonNull
    public static <T> UiState<T> idle() {
        return (UiState<T>) IDLE_INSTANCE;
    }

    @SuppressWarnings("unchecked")
    @NonNull
    public static <T> UiState<T> loading() {
        return (UiState<T>) LOADING_INSTANCE;
    }

    @NonNull
    public static <T> UiState<T> success(@Nullable T data) {
        return new UiState<>(Status.SUCCESS, data, null);
    }

    @NonNull
    public static <T> UiState<T> error(@NonNull String errorMessage) {
        String message = errorMessage != null && !errorMessage.trim().isEmpty()
                ? errorMessage.trim()
                : "Unknown error";
        return new UiState<>(Status.ERROR, null, message);
    }

    @NonNull
    public Status getStatus() {
        return status;
    }

    @Nullable
    public T getData() {
        return data;
    }

    @Nullable
    public String getErrorMessage() {
        return errorMessage;
    }

    public boolean isIdle() {
        return status == Status.IDLE;
    }

    public boolean isLoading() {
        return status == Status.LOADING;
    }

    public boolean isSuccess() {
        return status == Status.SUCCESS;
    }

    public boolean isError() {
        return status == Status.ERROR;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof UiState<?>)) {
            return false;
        }
        UiState<?> uiState = (UiState<?>) o;
        return status == uiState.status
                && Objects.equals(data, uiState.data)
                && Objects.equals(errorMessage, uiState.errorMessage);
    }

    @Override
    public int hashCode() {
        return Objects.hash(status, data, errorMessage);
    }

    @NonNull
    @Override
    public String toString() {
        return "UiState{"
                + "status=" + status
                + ", data=" + data
                + ", errorMessage='" + errorMessage + '\''
                + '}';
    }
}
