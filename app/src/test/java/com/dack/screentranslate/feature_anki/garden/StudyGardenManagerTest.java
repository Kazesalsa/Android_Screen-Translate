package com.dack.screentranslate.feature_anki.garden;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.dack.screentranslate.common.model.enums.Difficulty;

import org.junit.Test;

import java.util.concurrent.atomic.AtomicLong;

public class StudyGardenManagerTest {

    @Test
    public void initialState_hasOakUnlockedAndSeedStage() {
        AtomicLong day = new AtomicLong(20_000L);
        StudyGardenManager garden = new StudyGardenManager(new StudyGardenManager.InMemoryStorage(), day::get);

        assertEquals(TreeSpecies.OAK_EMERALD, garden.getActiveSpecies());
        assertEquals(GrowthStage.SEED, garden.getSpeciesStage(TreeSpecies.OAK_EMERALD));
        assertEquals(0, garden.getTotalWaterDrops());
        assertEquals(0, garden.getStreakDays());
        assertEquals(1, garden.getUnlockedSpeciesCount());
        assertFalse(garden.isSpeciesUnlocked(TreeSpecies.SAKURA_BLOSSOM));
        assertFalse(garden.selectActiveSpecies(TreeSpecies.SAKURA_BLOSSOM));
    }

    @Test
    public void cardReviewsAndVocabSaves_growTreeUnlockSpeciesAndAllowHarvest() {
        AtomicLong day = new AtomicLong(20_000L);
        StudyGardenManager garden = new StudyGardenManager(new StudyGardenManager.InMemoryStorage(), day::get);

        // 1st review MEDIUM (+10) -> 10/50 (20% -> SPROUT)
        StudyGardenManager.WaterRewardResult r1 = garden.recordCardReview(Difficulty.MEDIUM, false);
        assertEquals(10, r1.getDropsAdded());
        assertEquals(GrowthStage.SPROUT, r1.getNewStage());
        assertTrue(r1.isStageLeveledUp());

        // 2nd review EASY + exact typed (+12 + 4 = +16) -> 26/50 (52% -> SAPLING)
        StudyGardenManager.WaterRewardResult r2 = garden.recordCardReview(Difficulty.EASY, true);
        assertEquals(16, r2.getDropsAdded());
        assertEquals(GrowthStage.SAPLING, r2.getNewStage());

        // Save vocab (+5) -> total 31 drops -> unlocks SAKURA_BLOSSOM (30 drops)!
        StudyGardenManager.WaterRewardResult r3 = garden.recordVocabSaved();
        assertEquals(5, r3.getDropsAdded());
        assertEquals(31, garden.getTotalWaterDrops());
        assertTrue(r3.getNewlyUnlockedSpecies().contains(TreeSpecies.SAKURA_BLOSSOM));
        assertTrue(garden.isSpeciesUnlocked(TreeSpecies.SAKURA_BLOSSOM));

        // Grow Oak past 50/50 (41 + 10 = 51 raw drops -> 50/50 BLOOMING + 1 overflow drop)
        garden.recordCardReview(Difficulty.MEDIUM, false); // 41/50 -> MATURE
        assertEquals(GrowthStage.MATURE, garden.getSpeciesStage(TreeSpecies.OAK_EMERALD));

        garden.recordCardReview(Difficulty.MEDIUM, false); // 51 raw -> 50/50 BLOOMING (+1 carry-over)
        assertEquals(GrowthStage.BLOOMING, garden.getSpeciesStage(TreeSpecies.OAK_EMERALD));
        assertEquals(1, garden.getSpeciesOverflowDrops(TreeSpecies.OAK_EMERALD));
        assertEquals(1, garden.getTotalBloomedTreesCount());

        // Switch to Sakura without losing Oak's blooming state
        assertTrue(garden.selectActiveSpecies(TreeSpecies.SAKURA_BLOSSOM));
        assertEquals(TreeSpecies.SAKURA_BLOSSOM, garden.getActiveSpecies());
        assertEquals(0, garden.getSpeciesDrops(TreeSpecies.SAKURA_BLOSSOM));
        assertEquals(50, garden.getSpeciesDrops(TreeSpecies.OAK_EMERALD));

        // Harvest Oak and replant a new seed cycle -> preserves the 1 overflow drop!
        assertTrue(garden.harvestAndReplant(TreeSpecies.OAK_EMERALD));
        assertEquals(1, garden.getHarvestedCount(TreeSpecies.OAK_EMERALD));
        assertEquals(1, garden.getSpeciesDrops(TreeSpecies.OAK_EMERALD));
        assertEquals(GrowthStage.SEED, garden.getSpeciesStage(TreeSpecies.OAK_EMERALD));
        assertEquals(1, garden.getTotalBloomedTreesCount());
    }

    @Test
    public void dailyStreakAndDailyGoalBonus_trackConsecutiveDaysAndResetOnGap() {
        AtomicLong day = new AtomicLong(20_100L);
        StudyGardenManager garden = new StudyGardenManager(new StudyGardenManager.InMemoryStorage(), day::get);
        garden.setDailyGoalCards(5);

        // Day 1: complete 5 cards -> hits daily goal on 5th card (+15 bonus)
        for (int i = 0; i < 4; i++) {
            StudyGardenManager.WaterRewardResult res = garden.recordCardReview(Difficulty.AGAIN, false);
            assertFalse(res.isDailyGoalJustCompleted());
        }
        StudyGardenManager.WaterRewardResult fifth = garden.recordCardReview(Difficulty.AGAIN, false);
        assertTrue(fifth.isDailyGoalJustCompleted());
        assertEquals(6 + StudyGardenManager.DROPS_DAILY_GOAL_BONUS, fifth.getDropsAdded());
        assertEquals(1, garden.getStreakDays());
        assertEquals(5, garden.getTodayReviewedCards());

        // Next consecutive day -> todayReviewedCards resets to 0, studying increments streak to 2
        day.set(20_101L);
        assertEquals(0, garden.getTodayReviewedCards());
        assertEquals(1, garden.getStreakDays());
        garden.recordCardReview(Difficulty.HARD, false);
        assertEquals(2, garden.getStreakDays());
        assertEquals(1, garden.getTodayReviewedCards());

        // Skip 2 days -> streak expires to 0, then restarts at 1 upon studying
        day.set(20_104L);
        assertEquals(0, garden.getStreakDays());
        garden.recordVocabSaved();
        assertEquals(1, garden.getStreakDays());
    }

    @Test
    public void overflowDropsWhileBlooming_carryOverIntoNewSeedCycleAfterHarvest() {
        AtomicLong day = new AtomicLong(20_200L);
        StudyGardenManager garden = new StudyGardenManager(new StudyGardenManager.InMemoryStorage(), day::get);

        // Accumulate 70 drops on Oak (50 to bloom + 20 overflow while user keeps studying)
        for (int i = 0; i < 7; i++) {
            garden.recordCardReview(Difficulty.MEDIUM, false);
        }
        assertEquals(GrowthStage.BLOOMING, garden.getSpeciesStage(TreeSpecies.OAK_EMERALD));
        assertEquals(50, garden.getSpeciesDrops(TreeSpecies.OAK_EMERALD));
        assertEquals(20, garden.getSpeciesOverflowDrops(TreeSpecies.OAK_EMERALD));

        assertTrue(garden.harvestAndReplant(TreeSpecies.OAK_EMERALD));
        assertEquals(1, garden.getHarvestedCount(TreeSpecies.OAK_EMERALD));
        assertEquals(20, garden.getSpeciesDrops(TreeSpecies.OAK_EMERALD));
        assertEquals(0, garden.getSpeciesOverflowDrops(TreeSpecies.OAK_EMERALD));
        assertEquals(GrowthStage.SPROUT, garden.getSpeciesStage(TreeSpecies.OAK_EMERALD));
    }

    @Test
    public void userScopedStorage_isolatesSignedInAccountsAndGuestMode() {
        AtomicLong day = new AtomicLong(20_300L);
        java.util.concurrent.atomic.AtomicReference<String> activeUser =
                new java.util.concurrent.atomic.AtomicReference<>("local_user");
        StudyGardenManager.InMemoryStorage sharedStorage = new StudyGardenManager.InMemoryStorage();
        StudyGardenManager garden = new StudyGardenManager(sharedStorage, day::get, activeUser::get);

        // Guest earns 10 drops
        garden.recordCardReview(Difficulty.MEDIUM, false);
        assertEquals(10, garden.getTotalWaterDrops());
        assertEquals(1, garden.getStreakDays());

        // Switch to signed-in user "uid_alice" -> starts fresh at 0 drops
        activeUser.set("uid_alice");
        assertEquals(0, garden.getTotalWaterDrops());
        assertEquals(0, garden.getStreakDays());
        garden.recordCardReview(Difficulty.EASY, true); // +16 drops
        garden.recordCardReview(Difficulty.EASY, true); // +16 drops -> 32 total
        assertEquals(32, garden.getTotalWaterDrops());
        assertTrue(garden.isSpeciesUnlocked(TreeSpecies.SAKURA_BLOSSOM));
        assertTrue(garden.selectActiveSpecies(TreeSpecies.SAKURA_BLOSSOM));

        // Switch to signed-in user "uid_bob" -> completely isolated from Alice and Guest
        activeUser.set("uid_bob");
        assertEquals(0, garden.getTotalWaterDrops());
        assertEquals(TreeSpecies.OAK_EMERALD, garden.getActiveSpecies());
        assertFalse(garden.isSpeciesUnlocked(TreeSpecies.SAKURA_BLOSSOM));

        // Return to Guest -> still has 10 drops
        activeUser.set("local_user");
        assertEquals(10, garden.getTotalWaterDrops());
    }
}
