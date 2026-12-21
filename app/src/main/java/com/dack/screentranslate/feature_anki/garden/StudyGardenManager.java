package com.dack.screentranslate.feature_anki.garden;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.dack.screentranslate.common.model.enums.Difficulty;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

/**
 * Bộ quản lý trạng thái "Học để trồng cây" (Study-to-Grow Virtual Garden):
 * <ul>
 *     <li>Tích lũy Giọt sương khi ôn thẻ Anki hoặc lưu từ vựng mới.</li>
 *     <li>Nuôi lớn cây đang trồng qua 5 cấp ({@link GrowthStage}) và mở khóa 6 loài cây ({@link TreeSpecies}).</li>
 *     <li>Tính chuỗi ngày học liên tiếp (Daily Streak) và mục tiêu số thẻ ôn mỗi ngày.</li>
 * </ul>
 */
public final class StudyGardenManager {

    public static final int DEFAULT_DAILY_GOAL_CARDS = 15;
    public static final int DROPS_PER_SAVED_VOCAB = 5;
    public static final int DROPS_DAILY_GOAL_BONUS = 15;
    public static final int DROPS_TYPED_EXACT_BONUS = 4;

    private static final String PREFS_NAME = "screen_translate_study_garden";
    private static final String KEY_TOTAL_DROPS = "total_water_drops";
    private static final String KEY_ACTIVE_SPECIES = "active_species_id";
    private static final String KEY_STREAK_DAYS = "streak_days";
    private static final String KEY_LAST_STUDY_DAY = "last_study_epoch_day";
    private static final String KEY_TODAY_CARDS_DAY = "today_cards_epoch_day";
    private static final String KEY_TODAY_CARDS_COUNT = "today_cards_count";
    private static final String KEY_DAILY_GOAL_CARDS = "daily_goal_cards";
    private static final String KEY_PREFIX_SPECIES_DROPS = "species_drops_";
    private static final String KEY_PREFIX_HARVESTED = "species_harvested_";

    private static volatile StudyGardenManager instance;

    /**
     * Lớp trừu tượng lưu trữ để chạy mượt cả trên Android {@link SharedPreferences} lẫn JUnit JVM.
     */
    public interface Storage {
        int getInt(@NonNull String key, int defaultValue);

        void putInt(@NonNull String key, int value);

        long getLong(@NonNull String key, long defaultValue);

        void putLong(@NonNull String key, long value);

        @Nullable
        String getString(@NonNull String key, @Nullable String defaultValue);

        void putString(@NonNull String key, @NonNull String value);
    }

    /**
     * Kết quả trả về sau mỗi lần tưới cây (ôn thẻ hoặc lưu từ mới).
     */
    public static final class WaterRewardResult {
        private final int dropsAdded;
        private final int totalDrops;
        @NonNull
        private final TreeSpecies activeSpecies;
        @NonNull
        private final GrowthStage previousStage;
        @NonNull
        private final GrowthStage newStage;
        private final boolean dailyGoalJustCompleted;
        @NonNull
        private final List<TreeSpecies> newlyUnlockedSpecies;
        private final int streakDays;

        public WaterRewardResult(int dropsAdded,
                                 int totalDrops,
                                 @NonNull TreeSpecies activeSpecies,
                                 @NonNull GrowthStage previousStage,
                                 @NonNull GrowthStage newStage,
                                 boolean dailyGoalJustCompleted,
                                 @NonNull List<TreeSpecies> newlyUnlockedSpecies,
                                 int streakDays) {
            this.dropsAdded = dropsAdded;
            this.totalDrops = totalDrops;
            this.activeSpecies = activeSpecies;
            this.previousStage = previousStage;
            this.newStage = newStage;
            this.dailyGoalJustCompleted = dailyGoalJustCompleted;
            this.newlyUnlockedSpecies = Collections.unmodifiableList(new ArrayList<>(newlyUnlockedSpecies));
            this.streakDays = streakDays;
        }

        public int getDropsAdded() {
            return dropsAdded;
        }

        public int getTotalDrops() {
            return totalDrops;
        }

        @NonNull
        public TreeSpecies getActiveSpecies() {
            return activeSpecies;
        }

        @NonNull
        public GrowthStage getPreviousStage() {
            return previousStage;
        }

        @NonNull
        public GrowthStage getNewStage() {
            return newStage;
        }

        public boolean isStageLeveledUp() {
            return newStage.getLevelIndex() > previousStage.getLevelIndex();
        }

        public boolean isDailyGoalJustCompleted() {
            return dailyGoalJustCompleted;
        }

        @NonNull
        public List<TreeSpecies> getNewlyUnlockedSpecies() {
            return newlyUnlockedSpecies;
        }

        public int getStreakDays() {
            return streakDays;
        }
    }

    @NonNull
    private final Storage storage;
    @NonNull
    private final LongSupplier epochDaySupplier;
    @NonNull
    private final java.util.function.Supplier<String> userIdSupplier;

    public StudyGardenManager(@NonNull Storage storage, @NonNull LongSupplier epochDaySupplier) {
        this(storage, epochDaySupplier, () -> "local_user");
    }

    public StudyGardenManager(@NonNull Storage storage,
                              @NonNull LongSupplier epochDaySupplier,
                              @NonNull java.util.function.Supplier<String> userIdSupplier) {
        this.storage = storage;
        this.epochDaySupplier = epochDaySupplier;
        this.userIdSupplier = userIdSupplier;
    }

    @NonNull
    public static StudyGardenManager getInstance(@NonNull Context context) {
        if (instance == null) {
            synchronized (StudyGardenManager.class) {
                if (instance == null) {
                    final Context appCtx = context.getApplicationContext();
                    SharedPreferences prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
                    instance = new StudyGardenManager(
                            new SharedPrefsStorage(prefs),
                            StudyGardenManager::currentLocalEpochDay,
                            () -> {
                                try {
                                    return com.dack.screentranslate.feature_dictionary.DictionaryModule
                                            .getInstance(appCtx)
                                            .getUserSessionProvider()
                                            .getCurrentUserId();
                                } catch (Exception e) {
                                    return "local_user";
                                }
                            }
                    );
                }
            }
        }
        return instance;
    }

    @NonNull
    private String scopedKey(@NonNull String baseKey) {
        String uid = userIdSupplier.get();
        if (uid == null) {
            return baseKey;
        }
        String trimmed = uid.trim();
        if (trimmed.isEmpty() || "local_user".equals(trimmed)) {
            return baseKey;
        }
        return "u_" + trimmed + "_" + baseKey;
    }

    private static long currentLocalEpochDay() {
        long now = System.currentTimeMillis();
        long offset = TimeZone.getDefault().getOffset(now);
        return TimeUnit.MILLISECONDS.toDays(now + offset);
    }

    public synchronized int getTotalWaterDrops() {
        return Math.max(0, storage.getInt(scopedKey(KEY_TOTAL_DROPS), 0));
    }

    public synchronized int getStreakDays() {
        long today = epochDaySupplier.getAsLong();
        long lastDay = storage.getLong(scopedKey(KEY_LAST_STUDY_DAY), -1L);
        if (lastDay < 0L || today - lastDay > 1L) {
            return 0;
        }
        return Math.max(0, storage.getInt(scopedKey(KEY_STREAK_DAYS), 0));
    }

    public synchronized int getTodayReviewedCards() {
        long today = epochDaySupplier.getAsLong();
        long recordedDay = storage.getLong(scopedKey(KEY_TODAY_CARDS_DAY), -1L);
        if (recordedDay != today) {
            return 0;
        }
        return Math.max(0, storage.getInt(scopedKey(KEY_TODAY_CARDS_COUNT), 0));
    }

    public synchronized int getDailyGoalCards() {
        return Math.max(5, storage.getInt(scopedKey(KEY_DAILY_GOAL_CARDS), DEFAULT_DAILY_GOAL_CARDS));
    }

    public synchronized void setDailyGoalCards(int goalCards) {
        storage.putInt(scopedKey(KEY_DAILY_GOAL_CARDS), Math.max(5, Math.min(200, goalCards)));
    }

    @NonNull
    public synchronized TreeSpecies getActiveSpecies() {
        TreeSpecies saved = TreeSpecies.fromId(
                storage.getString(scopedKey(KEY_ACTIVE_SPECIES), TreeSpecies.OAK_EMERALD.getId()));
        if (!isSpeciesUnlocked(saved)) {
            return TreeSpecies.OAK_EMERALD;
        }
        return saved;
    }

    public synchronized boolean selectActiveSpecies(@NonNull TreeSpecies species) {
        if (!isSpeciesUnlocked(species)) {
            return false;
        }
        storage.putString(scopedKey(KEY_ACTIVE_SPECIES), species.getId());
        return true;
    }

    public synchronized boolean isSpeciesUnlocked(@NonNull TreeSpecies species) {
        return getTotalWaterDrops() >= species.getUnlockTotalDrops();
    }

    public synchronized int getUnlockedSpeciesCount() {
        int count = 0;
        int total = getTotalWaterDrops();
        for (TreeSpecies s : TreeSpecies.values()) {
            if (total >= s.getUnlockTotalDrops()) {
                count++;
            }
        }
        return count;
    }

    private int getRawSpeciesDrops(@NonNull TreeSpecies species) {
        return Math.max(0, storage.getInt(scopedKey(KEY_PREFIX_SPECIES_DROPS + species.getId()), 0));
    }

    public synchronized int getSpeciesDrops(@NonNull TreeSpecies species) {
        return Math.min(getRawSpeciesDrops(species), species.getDropsToBloom());
    }

    public synchronized int getSpeciesOverflowDrops(@NonNull TreeSpecies species) {
        return Math.max(0, getRawSpeciesDrops(species) - species.getDropsToBloom());
    }

    @NonNull
    public synchronized GrowthStage getSpeciesStage(@NonNull TreeSpecies species) {
        return GrowthStage.fromProgress(getSpeciesDrops(species), species.getDropsToBloom());
    }

    public synchronized int getSpeciesProgressPercent(@NonNull TreeSpecies species) {
        int goal = Math.max(1, species.getDropsToBloom());
        return Math.min(100, (getSpeciesDrops(species) * 100) / goal);
    }

    public synchronized int getHarvestedCount(@NonNull TreeSpecies species) {
        return Math.max(0, storage.getInt(scopedKey(KEY_PREFIX_HARVESTED + species.getId()), 0));
    }

    /**
     * Tổng số cây đã nuôi nở rộ thành công trong khu vườn (bao gồm cây đã thu hoạch vào rừng + cây đang nở rộ).
     */
    public synchronized int getTotalBloomedTreesCount() {
        int total = 0;
        for (TreeSpecies s : TreeSpecies.values()) {
            total += getHarvestedCount(s);
            if (getSpeciesStage(s) == GrowthStage.BLOOMING) {
                total += 1;
            }
        }
        return total;
    }

    /**
     * Khi cây hiện tại đã đạt cấp {@link GrowthStage#BLOOMING}, lưu cây vào rừng sưu tập và gieo hạt mới cùng loài,
     * đồng thời bảo toàn lượng giọt sương dư ra trong phiên học cho hạt giống mới!
     */
    public synchronized boolean harvestAndReplant(@NonNull TreeSpecies species) {
        if (getSpeciesStage(species) != GrowthStage.BLOOMING) {
            return false;
        }
        int harvested = getHarvestedCount(species) + 1;
        int carryOverDrops = Math.max(0, getRawSpeciesDrops(species) - species.getDropsToBloom());
        storage.putInt(scopedKey(KEY_PREFIX_HARVESTED + species.getId()), harvested);
        storage.putInt(scopedKey(KEY_PREFIX_SPECIES_DROPS + species.getId()), carryOverDrops);
        return true;
    }

    /**
     * Ghi nhận 1 lượt đánh giá thẻ Anki và tưới cây đang trồng.
     */
    @NonNull
    public synchronized WaterRewardResult recordCardReview(@NonNull Difficulty difficulty, boolean exactTypedMatch) {
        int baseDrops;
        switch (difficulty) {
            case AGAIN:
                baseDrops = 6;
                break;
            case HARD:
                baseDrops = 8;
                break;
            case EASY:
                baseDrops = 12;
                break;
            case MEDIUM:
            default:
                baseDrops = 10;
                break;
        }
        if (exactTypedMatch) {
            baseDrops += DROPS_TYPED_EXACT_BONUS;
        }

        long today = epochDaySupplier.getAsLong();
        int prevTodayCount = getTodayReviewedCards();
        int newTodayCount = prevTodayCount + 1;
        storage.putLong(scopedKey(KEY_TODAY_CARDS_DAY), today);
        storage.putInt(scopedKey(KEY_TODAY_CARDS_COUNT), newTodayCount);

        int goal = getDailyGoalCards();
        boolean goalJustCompleted = prevTodayCount < goal && newTodayCount >= goal;
        if (goalJustCompleted) {
            baseDrops += DROPS_DAILY_GOAL_BONUS;
        }

        return applyWaterDropsInternal(baseDrops, goalJustCompleted);
    }

    /**
     * Ghi nhận hành động lưu từ vựng mới vào Từ điển / Anki (+5 giọt sương).
     */
    @NonNull
    public synchronized WaterRewardResult recordVocabSaved() {
        return applyWaterDropsInternal(DROPS_PER_SAVED_VOCAB, false);
    }

    @NonNull
    private WaterRewardResult applyWaterDropsInternal(int dropsToAdd, boolean goalJustCompleted) {
        int safeAdd = Math.max(1, dropsToAdd);
        int oldTotal = getTotalWaterDrops();
        int newTotal = oldTotal + safeAdd;
        storage.putInt(scopedKey(KEY_TOTAL_DROPS), newTotal);

        int updatedStreak = touchStudyStreak();

        TreeSpecies active = getActiveSpecies();
        GrowthStage prevStage = getSpeciesStage(active);
        int oldRawDrops = getRawSpeciesDrops(active);
        int newRawDrops = oldRawDrops + safeAdd;
        storage.putInt(scopedKey(KEY_PREFIX_SPECIES_DROPS + active.getId()), newRawDrops);
        int clampedDrops = Math.min(active.getDropsToBloom(), newRawDrops);
        GrowthStage nextStage = GrowthStage.fromProgress(clampedDrops, active.getDropsToBloom());

        List<TreeSpecies> unlockedNow = new ArrayList<>();
        for (TreeSpecies candidate : TreeSpecies.values()) {
            int req = candidate.getUnlockTotalDrops();
            if (req > oldTotal && req <= newTotal) {
                unlockedNow.add(candidate);
            }
        }

        return new WaterRewardResult(
                safeAdd,
                newTotal,
                active,
                prevStage,
                nextStage,
                goalJustCompleted,
                unlockedNow,
                updatedStreak
        );
    }

    private int touchStudyStreak() {
        long today = epochDaySupplier.getAsLong();
        long lastDay = storage.getLong(scopedKey(KEY_LAST_STUDY_DAY), -1L);
        int currentStreak = Math.max(0, storage.getInt(scopedKey(KEY_STREAK_DAYS), 0));

        int nextStreak;
        if (lastDay == today) {
            nextStreak = Math.max(1, currentStreak);
        } else if (lastDay == today - 1L) {
            nextStreak = currentStreak + 1;
        } else {
            nextStreak = 1;
        }
        storage.putLong(scopedKey(KEY_LAST_STUDY_DAY), today);
        storage.putInt(scopedKey(KEY_STREAK_DAYS), nextStreak);
        return nextStreak;
    }

    /**
     * Bộ nhớ tạm trong RAM phục vụ Unit Test độc lập không phụ thuộc Android framework.
     */
    public static final class InMemoryStorage implements Storage {
        private final Map<String, Object> map = new HashMap<>();

        @Override
        public int getInt(@NonNull String key, int defaultValue) {
            Object v = map.get(key);
            return v instanceof Integer ? (Integer) v : defaultValue;
        }

        @Override
        public void putInt(@NonNull String key, int value) {
            map.put(key, value);
        }

        @Override
        public long getLong(@NonNull String key, long defaultValue) {
            Object v = map.get(key);
            return v instanceof Long ? (Long) v : defaultValue;
        }

        @Override
        public void putLong(@NonNull String key, long value) {
            map.put(key, value);
        }

        @Nullable
        @Override
        public String getString(@NonNull String key, @Nullable String defaultValue) {
            Object v = map.get(key);
            return v instanceof String ? (String) v : defaultValue;
        }

        @Override
        public void putString(@NonNull String key, @NonNull String value) {
            map.put(key, value);
        }
    }

    private static final class SharedPrefsStorage implements Storage {
        @NonNull
        private final SharedPreferences prefs;

        SharedPrefsStorage(@NonNull SharedPreferences prefs) {
            this.prefs = prefs;
        }

        @Override
        public int getInt(@NonNull String key, int defaultValue) {
            return prefs.getInt(key, defaultValue);
        }

        @Override
        public void putInt(@NonNull String key, int value) {
            prefs.edit().putInt(key, value).apply();
        }

        @Override
        public long getLong(@NonNull String key, long defaultValue) {
            return prefs.getLong(key, defaultValue);
        }

        @Override
        public void putLong(@NonNull String key, long value) {
            prefs.edit().putLong(key, value).apply();
        }

        @Nullable
        @Override
        public String getString(@NonNull String key, @Nullable String defaultValue) {
            return prefs.getString(key, defaultValue);
        }

        @Override
        public void putString(@NonNull String key, @NonNull String value) {
            prefs.edit().putString(key, value).apply();
        }
    }
}
