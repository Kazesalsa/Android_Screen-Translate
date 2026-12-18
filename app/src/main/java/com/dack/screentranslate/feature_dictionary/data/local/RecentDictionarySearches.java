package com.dack.screentranslate.feature_dictionary.data.local;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;

import com.dack.screentranslate.feature_dictionary.domain.tokenizer.WordTokenizer;

import org.json.JSONArray;
import org.json.JSONException;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Lưu các truy vấn gần đây theo người dùng và cặp ngôn ngữ, độc lập với cache API. */
public final class RecentDictionarySearches {

    private static final int LIMIT = 12;
    private final SharedPreferences preferences;
    private final String key;

    public RecentDictionarySearches(@NonNull Context context,
                                    @NonNull String userId,
                                    @NonNull String sourceLang,
                                    @NonNull String targetLang) {
        preferences = context.getApplicationContext()
                .getSharedPreferences("dictionary_recent_searches", Context.MODE_PRIVATE);
        key = userId + ":" + sourceLang.toLowerCase(Locale.ROOT)
                + ":" + targetLang.toLowerCase(Locale.ROOT);
    }

    @NonNull
    public List<String> getWords() {
        synchronized (RecentDictionarySearches.class) {
            return readWords();
        }
    }

    public void record(@NonNull String query) {
        String word = WordTokenizer.cleanLookupWord(query);
        if (!WordTokenizer.isValidLookupWord(word)) {
            return;
        }
        synchronized (RecentDictionarySearches.class) {
            List<String> words = readWords();
            words.remove(word);
            words.add(0, word);
            if (words.size() > LIMIT) {
                words = words.subList(0, LIMIT);
            }
            preferences.edit().putString(key, new JSONArray(words).toString()).apply();
        }
    }

    public void clear() {
        synchronized (RecentDictionarySearches.class) {
            preferences.edit().remove(key).apply();
        }
    }

    @NonNull
    private List<String> readWords() {
        List<String> words = new ArrayList<>();
        try {
            JSONArray entries = new JSONArray(preferences.getString(key, "[]"));
            for (int i = 0; i < Math.min(entries.length(), LIMIT); i++) {
                String word = WordTokenizer.cleanLookupWord(entries.optString(i));
                if (WordTokenizer.isValidLookupWord(word) && !words.contains(word)) {
                    words.add(word);
                }
            }
        } catch (JSONException ignored) {
            // Dữ liệu cục bộ không hợp lệ sẽ tự được thay thế khi người dùng tra từ tiếp theo.
        }
        return words;
    }
}
