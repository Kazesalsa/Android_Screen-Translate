package com.dack.screentranslate.feature_dictionary.viewmodel;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Callback bất đồng bộ dùng chung cho tầng Repository, Service và ViewModel của phân hệ Từ điển.
 *
 * @param <T> Kiểu dữ liệu kết quả khi thành công (có thể là {@link Void} hoặc nullable).
 */
public interface ResultCallback<T> {

    void onSuccess(@Nullable T data);

    void onError(@NonNull Exception e);
}
