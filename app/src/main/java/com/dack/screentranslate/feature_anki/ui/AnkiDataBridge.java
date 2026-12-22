package com.dack.screentranslate.feature_anki.ui;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.dack.screentranslate.R;
import com.dack.screentranslate.common.model.Card;
import com.dack.screentranslate.common.model.Deck;
import com.dack.screentranslate.common.model.Flag;
import com.dack.screentranslate.common.model.Note;
import com.dack.screentranslate.common.utils.AppExecutors;
import com.dack.screentranslate.common.utils.DataCallback;
import com.dack.screentranslate.feature_anki.AnkiBackendFacade;
import com.dack.screentranslate.feature_anki.srs.DeckStudyStats;
import com.dack.screentranslate.feature_dictionary.DictionaryModule;
import com.dack.screentranslate.feature_dictionary.data.local.dao.AppDatabase;
import com.dack.screentranslate.feature_dictionary.data.local.entity.SyncStatus;
import com.dack.screentranslate.feature_dictionary.data.mapper.DictionaryEntityMapper;
import com.dack.screentranslate.feature_dictionary.viewmodel.ResultCallback;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class AnkiDataBridge {

    private static final String ANKI_PREFS_NAME = "anki_ui_prefs";
    private static final String KEY_LAST_STUDY_DECK_ID = "last_study_deck_id";
    private static final String KEY_REMINDER_INTERVAL_HOURS = "reminder_interval_hours";
    public static final long DEFAULT_REMINDER_HOURS = 12L;

    public static final class DeckTreeSnapshot {
        public final List<Deck> orderedDecks;
        public final List<Deck> rootDecks;
        public final Map<String, Integer> depthMap;
        public final Map<String, DeckStudyStats> statsMap;
        public final Map<String, List<Deck>> childrenMap;

        public DeckTreeSnapshot(@NonNull List<Deck> orderedDecks,
                                @NonNull List<Deck> rootDecks,
                                @NonNull Map<String, Integer> depthMap,
                                @NonNull Map<String, DeckStudyStats> statsMap,
                                @NonNull Map<String, List<Deck>> childrenMap) {
            this.orderedDecks = orderedDecks;
            this.rootDecks = rootDecks;
            this.depthMap = depthMap;
            this.statsMap = statsMap;
            this.childrenMap = childrenMap;
        }
    }

    public interface DeckTreeCallback {
        void onLoaded(@NonNull DeckTreeSnapshot snapshot);
        void onError(@NonNull Exception e);
    }

    public interface FlagPickCallback {
        void onFlagSelected(@Nullable String flagId);
    }

    private AnkiDataBridge() {
    }

    @NonNull
    public static String resolveCurrentUserId(@NonNull Context context) {
        return DictionaryModule.getInstance(context)
                .getUserSessionProvider()
                .getCurrentUserId();
    }

    @Nullable
    public static String getLastStudyDeckId(@NonNull Context context) {
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(ANKI_PREFS_NAME, Context.MODE_PRIVATE);
        return prefs.getString(KEY_LAST_STUDY_DECK_ID, null);
    }

    public static void setLastStudyDeckId(@NonNull Context context, @Nullable String deckId) {
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(ANKI_PREFS_NAME, Context.MODE_PRIVATE);
        if (deckId == null || deckId.trim().isEmpty()) {
            prefs.edit().remove(KEY_LAST_STUDY_DECK_ID).apply();
        } else {
            prefs.edit().putString(KEY_LAST_STUDY_DECK_ID, deckId.trim()).apply();
        }
    }

    public static long getReminderIntervalHours(@NonNull Context context) {
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(ANKI_PREFS_NAME, Context.MODE_PRIVATE);
        return prefs.getLong(KEY_REMINDER_INTERVAL_HOURS, DEFAULT_REMINDER_HOURS);
    }

    public static void setReminderIntervalHours(@NonNull Context context, long hours) {
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(ANKI_PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putLong(KEY_REMINDER_INTERVAL_HOURS, Math.max(1L, hours)).apply();
    }

    public static int parseHexOrDefault(@Nullable String hex, int fallbackColor) {
        if (hex == null || hex.trim().isEmpty()) {
            return fallbackColor;
        }
        try {
            return Color.parseColor(hex.trim());
        } catch (IllegalArgumentException e) {
            return fallbackColor;
        }
    }

    @NonNull
    public static GradientDrawable createCircleDrawable(int fillColor) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.OVAL);
        drawable.setColor(fillColor);
        return drawable;
    }

    @NonNull
    public static GradientDrawable createSoftCircleDrawable(int baseColor) {
        int softColor = Color.argb(36, Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor));
        return createCircleDrawable(softColor);
    }

    public static void showFlagPickerDialog(@NonNull Context context,
                                            @NonNull List<Flag> userFlags,
                                            @Nullable String currentFlagId,
                                            @NonNull FlagPickCallback callback) {
        final List<Flag> items = new ArrayList<>();
        items.add(null);
        items.addAll(userFlags);

        ArrayAdapter<Flag> adapter = new ArrayAdapter<Flag>(context, R.layout.anki_item_flag_picker, items) {
            @NonNull
            @Override
            public View getView(int position, @Nullable View convertView, @NonNull ViewGroup parent) {
                View row = convertView != null
                        ? convertView
                        : LayoutInflater.from(getContext()).inflate(R.layout.anki_item_flag_picker, parent, false);

                ImageView ivIcon = row.findViewById(R.id.ivFlagPickerIcon);
                TextView tvName = row.findViewById(R.id.tvFlagPickerName);
                TextView tvCheck = row.findViewById(R.id.tvFlagPickerCheck);

                Flag flag = getItem(position);
                if (flag == null) {
                    ivIcon.setImageResource(R.drawable.ic_close);
                    ivIcon.setImageTintList(ColorStateList.valueOf(context.getColor(R.color.text_muted)));
                    tvName.setText("Gỡ cờ");
                    boolean selected = currentFlagId == null || currentFlagId.trim().isEmpty();
                    tvName.setTypeface(null, selected ? Typeface.BOLD : Typeface.NORMAL);
                    tvCheck.setVisibility(selected ? View.VISIBLE : View.GONE);
                } else {
                    int flagColor = parseHexOrDefault(flag.getColorCode(), context.getColor(R.color.status_warning));
                    ivIcon.setImageResource(R.drawable.ic_flag);
                    ivIcon.setImageTintList(ColorStateList.valueOf(flagColor));
                    tvName.setText(flag.getName());
                    boolean selected = currentFlagId != null && currentFlagId.equals(flag.getId());
                    tvName.setTypeface(null, selected ? Typeface.BOLD : Typeface.NORMAL);
                    tvCheck.setVisibility(selected ? View.VISIBLE : View.GONE);
                }
                return row;
            }
        };

        new MaterialAlertDialogBuilder(context)
                .setTitle("Đặt cờ cho thẻ")
                .setAdapter(adapter, (dialog, which) -> {
                    Flag chosen = items.get(which);
                    callback.onFlagSelected(chosen != null ? chosen.getId() : null);
                })
                .setNegativeButton(R.string.common_cancel, null)
                .show();
    }

    public static void loadDeckTreeWithStats(@NonNull Context context,
                                             @NonNull String userId,
                                             @NonNull DeckTreeCallback callback) {
        Context appContext = context.getApplicationContext();
        try {
            AnkiBackendFacade.getInstance().getDecksByUser(userId, new DataCallback<List<Deck>>() {
                @Override
                public void onSuccess(List<Deck> remoteDecks) {
                    mergeLocalAndComputeStats(appContext, remoteDecks, callback);
                }

                @Override
                public void onError(Exception e) {
                    mergeLocalAndComputeStats(appContext, null, callback);
                }
            });
        } catch (Exception e) {
            mergeLocalAndComputeStats(appContext, null, callback);
        }
    }

    private static void mergeLocalAndComputeStats(@NonNull Context appContext,
                                                  @Nullable List<Deck> remoteDecks,
                                                  @NonNull DeckTreeCallback callback) {
        DictionaryModule.getInstance(appContext).getVocabRepository()
                .getDecks(new ResultCallback<List<Deck>>() {
                    @Override
                    public void onSuccess(@Nullable List<Deck> localDecks) {
                        Map<String, Deck> merged = new LinkedHashMap<>();
                        if (localDecks != null) {
                            for (Deck d : localDecks) {
                                if (d != null && d.getId() != null) {
                                    merged.put(d.getId(), d);
                                }
                            }
                        }
                        if (remoteDecks != null) {
                            for (Deck d : remoteDecks) {
                                if (d != null && d.getId() != null && !merged.containsKey(d.getId())) {
                                    merged.put(d.getId(), d);
                                }
                            }
                        }
                        computeStatsAndEmit(appContext, new ArrayList<>(merged.values()), callback);
                    }

                    @Override
                    public void onError(@NonNull Exception e) {
                        List<Deck> fallback = remoteDecks != null ? remoteDecks : new ArrayList<>();
                        computeStatsAndEmit(appContext, fallback, callback);
                    }
                });
    }

    private static void computeStatsAndEmit(@NonNull Context appContext,
                                            @NonNull List<Deck> allDecks,
                                            @NonNull DeckTreeCallback callback) {
        AppExecutors.getInstance().diskIO().execute(() -> {
            Map<String, int[]> directCounts = new HashMap<>();
            long nowMillis = System.currentTimeMillis();
            try {
                AppDatabase db = AppDatabase.getInstance(appContext);
                try (Cursor c = db.query(
                        "SELECT deck_id, status, is_suspended, due_date FROM cards WHERE sync_status != 2",
                        null
                )) {
                    while (c.moveToNext()) {
                        String deckId = c.getString(0);
                        if (deckId == null) {
                            continue;
                        }
                        String status = c.getString(1);
                        boolean suspended = c.getInt(2) != 0;
                        long dueDate = c.isNull(3) ? 0L : c.getLong(3);

                        int[] arr = directCounts.computeIfAbsent(deckId, k -> new int[5]);
                        arr[4]++;
                        if (suspended) {
                            arr[3]++;
                            continue;
                        }
                        if ("NEW".equalsIgnoreCase(status)) {
                            arr[0]++;
                        } else if ("RELEARNING".equalsIgnoreCase(status)) {
                            if (dueDate <= nowMillis) {
                                arr[1]++;
                            }
                        } else if (dueDate <= nowMillis) {
                            arr[2]++;
                        }
                    }
                }
            } catch (Exception ignored) {
            }

            Map<String, Deck> byId = new LinkedHashMap<>();
            for (Deck d : allDecks) {
                if (d != null && d.getId() != null) {
                    byId.put(d.getId(), d);
                }
            }

            Comparator<Deck> createdOrderAsc = (a, b) -> {
                long timeA = a.getCreatedAt() != null ? a.getCreatedAt().toDate().getTime() : Long.MAX_VALUE;
                long timeB = b.getCreatedAt() != null ? b.getCreatedAt().toDate().getTime() : Long.MAX_VALUE;
                int cmp = Long.compare(timeA, timeB);
                if (cmp != 0) {
                    return cmp;
                }
                String nameA = a.getName() != null ? a.getName() : "";
                String nameB = b.getName() != null ? b.getName() : "";
                return nameA.compareToIgnoreCase(nameB);
            };

            List<Deck> roots = new ArrayList<>();
            Map<String, List<Deck>> childrenMap = new HashMap<>();
            for (Deck d : byId.values()) {
                String pId = d.getParentDeckId();
                if (pId != null && !pId.trim().isEmpty() && byId.containsKey(pId.trim())) {
                    childrenMap.computeIfAbsent(pId.trim(), k -> new ArrayList<>()).add(d);
                } else {
                    roots.add(d);
                }
            }
            roots.sort(createdOrderAsc);
            for (List<Deck> childList : childrenMap.values()) {
                childList.sort(createdOrderAsc);
            }

            List<Deck> orderedDecks = new ArrayList<>();
            Map<String, Integer> depths = new HashMap<>();
            Map<String, DeckStudyStats> aggregatedStats = new HashMap<>();
            Set<String> visited = new HashSet<>();

            for (Deck root : new ArrayList<>(roots)) {
                flattenAndAggregate(root, 0, childrenMap, directCounts, visited, orderedDecks, depths, aggregatedStats);
            }
            for (Deck d : byId.values()) {
                if (!visited.contains(d.getId())) {
                    roots.add(d);
                    flattenAndAggregate(d, 0, childrenMap, directCounts, visited, orderedDecks, depths, aggregatedStats);
                }
            }

            AppExecutors.getInstance().mainThread().execute(() -> {
                DeckTreeSnapshot localSnapshot = new DeckTreeSnapshot(
                        orderedDecks, roots, depths, aggregatedStats, childrenMap);
                callback.onLoaded(localSnapshot);

                if (!orderedDecks.isEmpty()) {
                    try {
                        AnkiBackendFacade.getInstance().getStudyStatsForDecks(
                                orderedDecks,
                                new DataCallback<Map<String, DeckStudyStats>>() {
                                    @Override
                                    public void onSuccess(Map<String, DeckStudyStats> remoteStats) {
                                        if (remoteStats != null && !remoteStats.isEmpty()) {
                                            Map<String, DeckStudyStats> mergedStats = new HashMap<>(aggregatedStats);
                                            boolean changed = false;
                                            for (Map.Entry<String, DeckStudyStats> entry : remoteStats.entrySet()) {
                                                DeckStudyStats remote = entry.getValue();
                                                DeckStudyStats local = mergedStats.get(entry.getKey());
                                                if (remote != null && (local == null
                                                        || local.getTotalCount() == 0
                                                        || remote.getTotalCount() > local.getTotalCount())) {
                                                    mergedStats.put(entry.getKey(), remote);
                                                    changed = true;
                                                }
                                            }
                                            if (changed) {
                                                callback.onLoaded(new DeckTreeSnapshot(
                                                        orderedDecks, roots, depths, mergedStats, childrenMap));
                                            }
                                        }
                                    }

                                    @Override
                                    public void onError(Exception e) {
                                    }
                                }
                        );
                    } catch (Exception ignored) {
                    }
                }
            });
        });
    }

    @NonNull
    private static int[] flattenAndAggregate(@NonNull Deck current,
                                             int depth,
                                             @NonNull Map<String, List<Deck>> childrenMap,
                                             @NonNull Map<String, int[]> directCounts,
                                             @NonNull Set<String> visited,
                                             @NonNull List<Deck> orderedOut,
                                             @NonNull Map<String, Integer> depthOut,
                                             @NonNull Map<String, DeckStudyStats> statsOut) {
        if (!visited.add(current.getId())) {
            return new int[5];
        }
        orderedOut.add(current);
        depthOut.put(current.getId(), depth);

        int[] own = directCounts.getOrDefault(current.getId(), new int[5]);
        int[] sum = new int[]{own[0], own[1], own[2], own[3], own[4]};

        List<Deck> children = childrenMap.get(current.getId());
        if (children != null) {
            for (Deck child : children) {
                int[] childSum = flattenAndAggregate(
                        child, depth + 1, childrenMap, directCounts, visited, orderedOut, depthOut, statsOut);
                for (int i = 0; i < 5; i++) {
                    sum[i] += childSum[i];
                }
            }
        }

        statsOut.put(current.getId(), new DeckStudyStats(
                current.getId(), sum[0], sum[1], sum[2], sum[3], sum[4]
        ));
        return sum;
    }

    public static void syncDeckUpsertLocal(@NonNull Context context, @NonNull Deck deck) {
        Context appContext = context.getApplicationContext();
        AppExecutors.getInstance().diskIO().execute(() -> {
            try {
                AppDatabase.getInstance(appContext).deckDao()
                        .upsert(DictionaryEntityMapper.toEntity(deck, SyncStatus.SYNCED));
            } catch (Exception ignored) {
            }
        });
    }

    public static void syncDeckDeletedLocal(@NonNull Context context, @NonNull String deckId) {
        Context appContext = context.getApplicationContext();
        AppExecutors.getInstance().diskIO().execute(() -> {
            try {
                AppDatabase db = AppDatabase.getInstance(appContext);
                long now = System.currentTimeMillis();
                List<String> toDelete = new ArrayList<>();
                Set<String> visited = new HashSet<>();
                toDelete.add(deckId);
                visited.add(deckId);
                int idx = 0;
                while (idx < toDelete.size()) {
                    String current = toDelete.get(idx++);
                    try (Cursor c = db.query(
                            "SELECT id FROM decks WHERE parent_deck_id = ? AND sync_status != 2",
                            new Object[]{current}
                    )) {
                        while (c.moveToNext()) {
                            String childId = c.getString(0);
                            if (childId != null && visited.add(childId)) {
                                toDelete.add(childId);
                            }
                        }
                    }
                }
                for (String id : toDelete) {
                    db.getOpenHelper().getWritableDatabase().execSQL(
                            "UPDATE cards SET sync_status = 2 WHERE deck_id = ?", new Object[]{id});
                    db.getOpenHelper().getWritableDatabase().execSQL(
                            "UPDATE notes SET sync_status = 2, updated_at = ? WHERE deck_id = ?", new Object[]{now, id});
                    db.deckDao().markPendingDelete(id, now);
                }
            } catch (Exception ignored) {
            }
        });
    }

    public static void syncNoteUpsertLocal(@NonNull Context context, @NonNull Note note) {
        Context appContext = context.getApplicationContext();
        AppExecutors.getInstance().diskIO().execute(() -> {
            try {
                AppDatabase db = AppDatabase.getInstance(appContext);
                if (note.getDeckId() != null && db.deckDao().getByIdSync(note.getDeckId()) != null) {
                    db.noteDao().upsert(DictionaryEntityMapper.toEntity(note, SyncStatus.SYNCED));
                }
            } catch (Exception ignored) {
            }
        });
    }

    public static void syncNoteWithCardsLocal(@NonNull Context context,
                                              @NonNull Note note,
                                              @Nullable List<Card> cards) {
        Context appContext = context.getApplicationContext();
        AppExecutors.getInstance().diskIO().execute(() -> {
            try {
                AppDatabase db = AppDatabase.getInstance(appContext);
                if (note.getDeckId() != null && db.deckDao().getByIdSync(note.getDeckId()) != null) {
                    db.noteDao().upsert(DictionaryEntityMapper.toEntity(note, SyncStatus.SYNCED));
                    if (cards != null && !cards.isEmpty()) {
                        db.cardDao().upsertAll(DictionaryEntityMapper.toCardEntities(cards, SyncStatus.SYNCED));
                    }
                }
            } catch (Exception ignored) {
            }
        });
    }

    public static void syncNoteDeletedLocal(@NonNull Context context, @NonNull String noteId) {
        Context appContext = context.getApplicationContext();
        AppExecutors.getInstance().diskIO().execute(() -> {
            try {
                AppDatabase db = AppDatabase.getInstance(appContext);
                db.cardDao().markPendingDeleteByNoteId(noteId);
                db.noteDao().markPendingDelete(noteId, System.currentTimeMillis());
            } catch (Exception ignored) {
            }
        });
    }

    public static void syncCardUpsertLocal(@NonNull Context context, @NonNull Card card) {
        Context appContext = context.getApplicationContext();
        AppExecutors.getInstance().diskIO().execute(() -> {
            try {
                AppDatabase db = AppDatabase.getInstance(appContext);
                if (card.getNoteId() != null && db.noteDao().getByIdSync(card.getNoteId()) != null) {
                    db.cardDao().upsert(DictionaryEntityMapper.toEntity(card, SyncStatus.SYNCED));
                }
            } catch (Exception ignored) {
            }
        });
    }

    public static void updateLocalCardFlag(@NonNull Context context,
                                           @NonNull String cardId,
                                           @Nullable String flagId) {
        Context appContext = context.getApplicationContext();
        AppExecutors.getInstance().diskIO().execute(() -> {
            try {
                AppDatabase.getInstance(appContext).getOpenHelper().getWritableDatabase().execSQL(
                        "UPDATE cards SET flag_id = ? WHERE id = ?",
                        new Object[]{flagId, cardId}
                );
            } catch (Exception ignored) {
            }
        });
    }

    public static void updateLocalCardSuspend(@NonNull Context context,
                                              @NonNull String cardId,
                                              boolean isSuspended) {
        Context appContext = context.getApplicationContext();
        AppExecutors.getInstance().diskIO().execute(() -> {
            try {
                AppDatabase.getInstance(appContext).getOpenHelper().getWritableDatabase().execSQL(
                        "UPDATE cards SET is_suspended = ? WHERE id = ?",
                        new Object[]{isSuspended ? 1 : 0, cardId}
                );
            } catch (Exception ignored) {
            }
        });
    }

    public static void updateLocalCardFlexible(@NonNull Context context,
                                               @NonNull String cardId,
                                               boolean isFlexible,
                                               int intervalValue,
                                               @Nullable String intervalUnit,
                                               boolean pendingSync) {
        Context appContext = context.getApplicationContext();
        int safeValue = Math.max(1, intervalValue);
        String safeUnit = Card.normalizeFlexibleUnit(intervalUnit);
        AppExecutors.getInstance().diskIO().execute(() -> {
            try {
                if (pendingSync) {
                    AppDatabase.getInstance(appContext).getOpenHelper().getWritableDatabase().execSQL(
                            "UPDATE cards SET is_flexible = ?, flexible_interval_value = ?, flexible_interval_unit = ?, "
                                    + "sync_status = CASE WHEN sync_status = 3 THEN 3 ELSE 1 END WHERE id = ?",
                            new Object[]{isFlexible ? 1 : 0, safeValue, safeUnit, cardId}
                    );
                } else {
                    AppDatabase.getInstance(appContext).getOpenHelper().getWritableDatabase().execSQL(
                            "UPDATE cards SET is_flexible = ?, flexible_interval_value = ?, flexible_interval_unit = ? WHERE id = ?",
                            new Object[]{isFlexible ? 1 : 0, safeValue, safeUnit, cardId}
                    );
                }
            } catch (Exception ignored) {
            }
        });
    }

    public static void clearLocalFlagOnCards(@NonNull Context context, @NonNull String flagId) {
        Context appContext = context.getApplicationContext();
        AppExecutors.getInstance().diskIO().execute(() -> {
            try {
                AppDatabase.getInstance(appContext).getOpenHelper().getWritableDatabase()
                        .execSQL("UPDATE cards SET flag_id = NULL WHERE flag_id = ?", new Object[]{flagId});
            } catch (Exception ignored) {
            }
        });
    }
}
