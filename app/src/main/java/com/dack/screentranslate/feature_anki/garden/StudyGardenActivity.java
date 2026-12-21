package com.dack.screentranslate.feature_anki.garden;

import android.content.Intent;
import android.database.Cursor;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.dack.screentranslate.R;
import com.dack.screentranslate.common.main.MainActivity;
import com.dack.screentranslate.common.utils.AppExecutors;
import com.dack.screentranslate.common.utils.WindowInsetsHelper;
import com.dack.screentranslate.feature_anki.ui.FlashcardSessionActivity;
import com.dack.screentranslate.feature_dictionary.data.local.dao.AppDatabase;
import com.google.android.material.card.MaterialCardView;

/**
 * Màn hình Khu vườn từ vựng ("Học để trồng cây"):
 * Cho phép người dùng theo dõi sự phát triển của cây đang trồng, thu hoạch cây nở rộ vào rừng,
 * chọn giữa 6 loài cây khác nhau và nhảy thẳng vào phiên ôn tập thẻ Anki để tưới sương cho cây.
 */
public class StudyGardenActivity extends AppCompatActivity {

    private StudyGardenManager gardenManager;

    private TextView tvTopDrops;
    private TreeArtworkView treeViewHero;
    private TextView tvHeroStageBadge;
    private TextView tvHeroSpeciesName;
    private TextView tvHeroTrait;
    private TextView tvHeroProgressLabel;
    private TextView tvDailyGoalLabel;
    private ProgressBar progressHero;
    private Button btnHarvestReplant;

    private TextView tvStatStreak;
    private TextView tvStatDrops;
    private TextView tvStatTrees;
    private TextView tvCollectionTitle;

    private SpeciesAdapter speciesAdapter;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.anki_activity_garden);
        WindowInsetsHelper.setupActivityEdgeToEdge(
                this,
                findViewById(R.id.topBarGarden),
                findViewById(R.id.scrollGardenBody)
        );

        gardenManager = StudyGardenManager.getInstance(this);
        bindViews();
        bindEvents();
    }

    @Override
    protected void onResume() {
        super.onResume();
        renderGardenState();
    }

    private void bindViews() {
        tvTopDrops = findViewById(R.id.tvGardenTopDrops);
        treeViewHero = findViewById(R.id.treeViewGardenHero);
        tvHeroStageBadge = findViewById(R.id.tvGardenHeroStageBadge);
        tvHeroSpeciesName = findViewById(R.id.tvGardenHeroSpeciesName);
        tvHeroTrait = findViewById(R.id.tvGardenHeroTrait);
        tvHeroProgressLabel = findViewById(R.id.tvGardenHeroProgressLabel);
        tvDailyGoalLabel = findViewById(R.id.tvGardenDailyGoalLabel);
        progressHero = findViewById(R.id.progressGardenHero);
        btnHarvestReplant = findViewById(R.id.btnGardenHarvestReplant);

        tvStatStreak = findViewById(R.id.tvGardenStatStreak);
        tvStatDrops = findViewById(R.id.tvGardenStatDrops);
        tvStatTrees = findViewById(R.id.tvGardenStatTrees);
        tvCollectionTitle = findViewById(R.id.tvGardenCollectionTitle);

        RecyclerView rvSpecies = findViewById(R.id.rvGardenSpecies);
        rvSpecies.setLayoutManager(new GridLayoutManager(this, 2));
        speciesAdapter = new SpeciesAdapter();
        rvSpecies.setAdapter(speciesAdapter);
    }

    private void bindEvents() {
        findViewById(R.id.btnGardenBack).setOnClickListener(v -> finish());
        treeViewHero.setOnClickListener(v -> treeViewHero.playWaterBurst());

        findViewById(R.id.btnGardenStudyNow).setOnClickListener(v -> launchBestStudyDeckOrDictionary());

        btnHarvestReplant.setOnClickListener(v -> {
            TreeSpecies active = gardenManager.getActiveSpecies();
            if (gardenManager.harvestAndReplant(active)) {
                treeViewHero.playWaterBurst();
                renderGardenState();
                Toast.makeText(this,
                        "Đã thu hoạch " + active.getDisplayName() + " vào vườn và gieo hạt mới!",
                        Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void renderGardenState() {
        TreeSpecies active = gardenManager.getActiveSpecies();
        GrowthStage stage = gardenManager.getSpeciesStage(active);
        int currentDrops = gardenManager.getSpeciesDrops(active);
        int targetDrops = active.getDropsToBloom();
        int pct = gardenManager.getSpeciesProgressPercent(active);
        int totalDrops = gardenManager.getTotalWaterDrops();
        int streak = gardenManager.getStreakDays();
        int totalTrees = gardenManager.getTotalBloomedTreesCount();
        int todayCards = gardenManager.getTodayReviewedCards();
        int goalCards = gardenManager.getDailyGoalCards();

        tvTopDrops.setText(String.valueOf(totalDrops));
        treeViewHero.setTreeState(active, stage, false);
        tvHeroStageBadge.setText("Cấp " + (stage.getLevelIndex() + 1) + " · " + stage.getVietnameseTitle());
        tvHeroSpeciesName.setText(active.getDisplayName());
        tvHeroTrait.setText(active.getTraitLabel());

        tvHeroProgressLabel.setText(currentDrops + " / " + targetDrops + " giọt sương");
        tvDailyGoalLabel.setText("Hôm nay: " + todayCards + "/" + goalCards + " thẻ");
        progressHero.setProgress(pct);

        btnHarvestReplant.setVisibility(stage == GrowthStage.BLOOMING ? View.VISIBLE : View.GONE);

        tvStatStreak.setText(streak + " ngày");
        tvStatDrops.setText(String.valueOf(totalDrops));
        tvStatTrees.setText(totalTrees + " cây");

        int unlockedCount = gardenManager.getUnlockedSpeciesCount();
        tvCollectionTitle.setText(getString(R.string.garden_collection_heading)
                + " (" + unlockedCount + "/" + TreeSpecies.values().length + ")");

        speciesAdapter.notifyDataSetChanged();
    }

    /**
     * Tìm bộ thẻ của tài khoản hiện tại có thẻ cần ôn (hoặc bộ thẻ có ít nhất 1 thẻ hoạt động)
     * để nhảy thẳng vào phiên học tưới cây; nếu chưa có từ nào thì mở tab Từ điển để thêm từ.
     */
    private void launchBestStudyDeckOrDictionary() {
        final String userId = com.dack.screentranslate.feature_dictionary.DictionaryModule
                .getInstance(getApplicationContext())
                .getUserSessionProvider()
                .getCurrentUserId();
        AppExecutors.getInstance().diskIO().execute(() -> {
            String bestDeckId = null;
            String bestDeckName = null;
            long now = System.currentTimeMillis();
            try {
                AppDatabase db = AppDatabase.getInstance(getApplicationContext());
                // Ưu tiên bộ thẻ có nhiều thẻ đến hạn hoặc thẻ mới nhất của đúng user hiện tại
                try (Cursor c = db.query(
                        "SELECT d.id, d.name, COUNT(c.id) AS due_cnt "
                                + "FROM decks d "
                                + "INNER JOIN notes n ON n.deck_id = d.id "
                                + "INNER JOIN cards c ON c.note_id = n.id "
                                + "WHERE d.user_id = ? AND d.sync_status != 2 "
                                + "AND n.sync_status != 2 AND c.sync_status != 2 AND c.is_suspended = 0 "
                                + "AND (c.status = 'NEW' OR c.due_date IS NULL OR c.due_date <= ?) "
                                + "GROUP BY d.id HAVING due_cnt > 0 ORDER BY due_cnt DESC LIMIT 1",
                        new Object[]{userId, now}
                )) {
                    if (c.moveToFirst()) {
                        bestDeckId = c.getString(0);
                        bestDeckName = c.getString(1);
                    }
                }
                // Nếu đã ôn hết thẻ đến hạn, mở bộ thẻ đầu tiên có ít nhất 1 thẻ hoạt động (không mở bộ rỗng 0 thẻ)
                if (bestDeckId == null) {
                    try (Cursor c = db.query(
                            "SELECT d.id, d.name, COUNT(c.id) AS active_cnt "
                                    + "FROM decks d "
                                    + "INNER JOIN notes n ON n.deck_id = d.id "
                                    + "INNER JOIN cards c ON c.note_id = n.id "
                                    + "WHERE d.user_id = ? AND d.sync_status != 2 "
                                    + "AND n.sync_status != 2 AND c.sync_status != 2 AND c.is_suspended = 0 "
                                    + "GROUP BY d.id HAVING active_cnt > 0 "
                                    + "ORDER BY d.created_at ASC LIMIT 1",
                            new Object[]{userId}
                    )) {
                        if (c.moveToFirst()) {
                            bestDeckId = c.getString(0);
                            bestDeckName = c.getString(1);
                        }
                    }
                }
            } catch (Exception ignored) {
            }

            final String targetId = bestDeckId;
            final String targetName = bestDeckName;
            AppExecutors.getInstance().mainThread().execute(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                if (targetId != null && !targetId.isEmpty()) {
                    Intent session = new Intent(this, FlashcardSessionActivity.class);
                    session.putExtra(FlashcardSessionActivity.EXTRA_DECK_ID, targetId);
                    session.putExtra(FlashcardSessionActivity.EXTRA_DECK_NAME, targetName);
                    startActivity(session);
                } else {
                    Intent main = new Intent(this, MainActivity.class);
                    main.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                    main.putExtra(MainActivity.EXTRA_OPEN_TAB_ID, R.id.nav_dictionary);
                    startActivity(main);
                    finish();
                }
            });
        });
    }

    private final class SpeciesAdapter extends RecyclerView.Adapter<SpeciesViewHolder> {

        private final TreeSpecies[] allSpecies = TreeSpecies.values();

        @NonNull
        @Override
        public SpeciesViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.anki_item_tree_species, parent, false);
            return new SpeciesViewHolder(v);
        }

        @Override
        public void onBindViewHolder(@NonNull SpeciesViewHolder holder, int position) {
            TreeSpecies item = allSpecies[position];
            TreeSpecies active = gardenManager.getActiveSpecies();
            boolean unlocked = gardenManager.isSpeciesUnlocked(item);
            boolean isActive = item == active;
            GrowthStage stage = gardenManager.getSpeciesStage(item);
            int pct = gardenManager.getSpeciesProgressPercent(item);
            int harvested = gardenManager.getHarvestedCount(item);

            holder.treeView.setAmbientAnimationEnabled(false);
            holder.treeView.setTreeState(item, stage, !unlocked);
            holder.tvName.setText(item.getDisplayName());

            float density = holder.itemView.getResources().getDisplayMetrics().density;
            if (isActive) {
                holder.card.setStrokeWidth(Math.max(2, Math.round(2f * density)));
                holder.card.setStrokeColor(getColor(R.color.garden_accent));
            } else {
                holder.card.setStrokeWidth(Math.max(1, Math.round(1f * density)));
                holder.card.setStrokeColor(getColor(R.color.border_subtle));
            }

            if (unlocked) {
                holder.ivLock.setVisibility(View.GONE);
                int totalGrown = harvested + (stage == GrowthStage.BLOOMING ? 1 : 0);
                if (totalGrown > 0) {
                    holder.tvHarvestBadge.setVisibility(View.VISIBLE);
                    holder.tvHarvestBadge.setText("×" + totalGrown);
                } else {
                    holder.tvHarvestBadge.setVisibility(View.GONE);
                }
                holder.tvStage.setText(stage.getVietnameseTitle()
                        + " · " + gardenManager.getSpeciesDrops(item) + "/" + item.getDropsToBloom());
                holder.progress.setProgress(pct);

                if (isActive) {
                    holder.tvActionPill.setText("Đang trồng");
                    holder.tvActionPill.setBackgroundResource(R.drawable.bg_garden_pill);
                    holder.tvActionPill.setTextColor(getColor(R.color.garden_ink_primary));
                } else {
                    holder.tvActionPill.setText("Chọn trồng");
                    holder.tvActionPill.setBackgroundResource(R.drawable.bg_status_pill_neutral);
                    holder.tvActionPill.setTextColor(getColor(R.color.text_primary));
                }
            } else {
                holder.ivLock.setVisibility(View.VISIBLE);
                holder.tvHarvestBadge.setVisibility(View.GONE);
                int remaining = Math.max(1, item.getUnlockTotalDrops() - gardenManager.getTotalWaterDrops());
                holder.tvStage.setText("Cần thêm " + remaining + " giọt");
                int unlockPct = Math.min(99, (gardenManager.getTotalWaterDrops() * 100) / Math.max(1, item.getUnlockTotalDrops()));
                holder.progress.setProgress(unlockPct);
                holder.tvActionPill.setText("Mở ở " + item.getUnlockTotalDrops() + " giọt");
                holder.tvActionPill.setBackgroundResource(R.drawable.bg_status_pill_neutral);
                holder.tvActionPill.setTextColor(getColor(R.color.text_muted));
            }

            holder.card.setOnClickListener(v -> {
                if (!unlocked) {
                    int remaining = Math.max(1, item.getUnlockTotalDrops() - gardenManager.getTotalWaterDrops());
                    Toast.makeText(StudyGardenActivity.this,
                            "Ôn thẻ hoặc lưu từ để tích thêm " + remaining + " giọt sương mở khóa " + item.getDisplayName() + "!",
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                if (!isActive) {
                    gardenManager.selectActiveSpecies(item);
                    renderGardenState();
                    treeViewHero.playWaterBurst();
                } else {
                    treeViewHero.playWaterBurst();
                }
            });
        }

        @Override
        public int getItemCount() {
            return allSpecies.length;
        }
    }

    private static final class SpeciesViewHolder extends RecyclerView.ViewHolder {
        final MaterialCardView card;
        final TreeArtworkView treeView;
        final TextView tvHarvestBadge;
        final View ivLock;
        final TextView tvName;
        final TextView tvStage;
        final ProgressBar progress;
        final TextView tvActionPill;

        SpeciesViewHolder(@NonNull View itemView) {
            super(itemView);
            card = itemView.findViewById(R.id.cardTreeSpeciesItem);
            treeView = itemView.findViewById(R.id.treeViewSpeciesItem);
            tvHarvestBadge = itemView.findViewById(R.id.tvSpeciesHarvestBadge);
            ivLock = itemView.findViewById(R.id.ivSpeciesLockBadge);
            tvName = itemView.findViewById(R.id.tvSpeciesItemName);
            tvStage = itemView.findViewById(R.id.tvSpeciesItemStage);
            progress = itemView.findViewById(R.id.progressSpeciesItem);
            tvActionPill = itemView.findViewById(R.id.tvSpeciesActionPill);
        }
    }
}
