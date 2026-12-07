package com.dack.screentranslate.feature_dictionary.viewmodel;

/**
 * Chế độ sắp xếp danh sách từ vựng trong phân hệ Từ điển.
 * Tên hằng số khớp trực tiếp với giá trị tham số {@code :sortMode} trong {@code NoteDao}.
 */
public enum SortMode {
    NEWEST,
    OLDEST,
    ALPHA_ASC,
    ALPHA_DESC,
    RECENTLY_UPDATED
}
