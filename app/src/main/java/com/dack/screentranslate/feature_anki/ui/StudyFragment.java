package com.dack.screentranslate.feature_anki.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;

import com.dack.screentranslate.R;
import com.dack.screentranslate.common.model.Deck;
import com.dack.screentranslate.common.model.Flag;
import com.dack.screentranslate.common.model.User;
import com.dack.screentranslate.common.utils.DataCallback;
import com.dack.screentranslate.common.utils.PrefsManager;
import com.dack.screentranslate.common.utils.WindowInsetsHelper;
import com.dack.screentranslate.feature_anki.AnkiBackendFacade;
import com.dack.screentranslate.feature_anki.garden.GrowthStage;
import com.dack.screentranslate.feature_anki.garden.StudyGardenActivity;
import com.dack.screentranslate.feature_anki.garden.StudyGardenManager;
import com.dack.screentranslate.feature_anki.garden.TreeArtworkView;
import com.dack.screentranslate.feature_anki.garden.TreeSpecies;
import com.dack.screentranslate.feature_anki.srs.DeckStudyStats;
import com.dack.screentranslate.feature_anki.ui.card_manage.AnkiCardsActivity;
import com.dack.screentranslate.feature_anki.ui.card_manage.AnkiNoteEditorDialog;
import com.dack.screentranslate.feature_anki.ui.deck.AnkiDecksActivity;
import com.dack.screentranslate.feature_anki.ui.flag.AnkiFlagsActivity;
import com.dack.screentranslate.feature_anki.ui.study.AnkiSettingsActivity;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class StudyFragment extends Fragment {

    private TextView tvStreakCount;
    private TreeArtworkView treeViewHero;
    private TextView tvTreeName;
    private TextView tvTreeStageBadge;
    private ProgressBar progressTree;
    private TextView tvTreeProgressText;

    private TextView tvNewCount;
    private TextView tvRelearnCount;
    private TextView tvReviewCount;
    private TextView tvHubStatusPill;
    private MaterialButton btnQuickContinue;

    private ProgressBar progressHub;
    private View layoutError;
    private TextView tvError;

    private TextView tvTileStudyBadge;
    private TextView tvTileDecksBadge;
    private TextView tvTileCardsBadge;
    private TextView tvTileFlagsBadge;
    private TextView tvTileSettingsBadge;
    private boolean hasAnimatedEntrance = false;

    private final List<Deck> cachedOrderedDecks = new ArrayList<>();
    private final List<Deck> cachedRootDecks = new ArrayList<>();
    private final Map<String, List<Deck>> cachedChildrenMap = new HashMap<>();
    private final Map<String, DeckStudyStats> cachedStatsMap = new HashMap<>();
    private final List<Flag> cachedFlags = new ArrayList<>();

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.anki_fragment_study, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        View topBar = view.findViewById(R.id.topBarStudy);
        if (topBar != null) {
            WindowInsetsHelper.applyTopInset(topBar);
        }

        tvStreakCount = view.findViewById(R.id.tvStudyStreakCount);
        treeViewHero = view.findViewById(R.id.treeViewStudyHero);
        tvTreeName = view.findViewById(R.id.tvStudyTreeName);
        tvTreeStageBadge = view.findViewById(R.id.tvStudyTreeStageBadge);
        progressTree = view.findViewById(R.id.progressStudyTree);
        tvTreeProgressText = view.findViewById(R.id.tvStudyTreeProgressText);

        tvNewCount = view.findViewById(R.id.tvAnkiHubNewCount);
        tvRelearnCount = view.findViewById(R.id.tvAnkiHubRelearnCount);
        tvReviewCount = view.findViewById(R.id.tvAnkiHubReviewCount);
        tvHubStatusPill = view.findViewById(R.id.tvAnkiHubStatusPill);
        btnQuickContinue = view.findViewById(R.id.btnAnkiHubQuickContinue);

        progressHub = view.findViewById(R.id.progressAnkiHub);
        layoutError = view.findViewById(R.id.layoutAnkiHubError);
        tvError = view.findViewById(R.id.tvAnkiHubError);

        tvTileStudyBadge = view.findViewById(R.id.tvTileStudyBadge);
        tvTileDecksBadge = view.findViewById(R.id.tvTileDecksBadge);
        tvTileCardsBadge = view.findViewById(R.id.tvTileCardsBadge);
        tvTileFlagsBadge = view.findViewById(R.id.tvTileFlagsBadge);
        tvTileSettingsBadge = view.findViewById(R.id.tvTileSettingsBadge);

        View.OnClickListener openGardenListener = v ->
                startActivity(new Intent(requireContext(), StudyGardenActivity.class));
        View cardGarden = view.findViewById(R.id.cardStudyGardenHero);
        view.findViewById(R.id.layoutStudyStreakPill).setOnClickListener(openGardenListener);
        cardGarden.setOnClickListener(openGardenListener);
        treeViewHero.setOnClickListener(v -> {
            treeViewHero.playWaterBurst();
            startActivity(new Intent(requireContext(), StudyGardenActivity.class));
        });

        View btnRefresh = view.findViewById(R.id.btnAnkiHubRefresh);
        btnRefresh.setOnClickListener(v -> {
            AnkiUiMotion.animateRefreshSpin(btnRefresh);
            refreshGardenHeroUi();
            loadHubData();
        });
        view.findViewById(R.id.btnAnkiHubRetry).setOnClickListener(v -> loadHubData());

        View tileStudy = view.findViewById(R.id.tileAnkiStudy);
        View tileDecks = view.findViewById(R.id.tileAnkiDecks);
        View tileCards = view.findViewById(R.id.tileAnkiCards);
        View tileQuickAdd = view.findViewById(R.id.tileAnkiQuickAdd);
        View tileFlags = view.findViewById(R.id.tileAnkiFlags);
        View tileSettings = view.findViewById(R.id.tileAnkiSettings);

        tileStudy.setOnClickListener(v -> handleStudyTileClick());
        tileDecks.setOnClickListener(v -> openDecks());
        tileCards.setOnClickListener(v -> openCards());
        tileQuickAdd.setOnClickListener(v -> handleQuickAddClick());
        tileFlags.setOnClickListener(v -> openFlags());
        tileSettings.setOnClickListener(v -> openSettings());

        btnQuickContinue.setOnClickListener(v -> launchQuickStudyAll());

        AnkiUiMotion.attachPressBounce(
                btnQuickContinue, cardGarden,
                tileStudy, tileDecks, tileCards, tileQuickAdd, tileFlags, tileSettings
        );
        if (!hasAnimatedEntrance) {
            hasAnimatedEntrance = true;
            AnkiUiMotion.animateStaggeredEntrance(
                    view.findViewById(R.id.cardAnkiOverview),
                    cardGarden,
                    view.findViewById(R.id.rowAnkiTiles1),
                    view.findViewById(R.id.rowAnkiTiles2),
                    view.findViewById(R.id.rowAnkiTiles3)
            );
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        if (!isHidden()) {
            refreshGardenHeroUi();
            loadHubData();
        }
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden && isAdded() && getView() != null) {
            refreshGardenHeroUi();
            loadHubData();
        }
    }

    private void refreshGardenHeroUi() {
        if (!isAdded()) {
            return;
        }
        StudyGardenManager garden = StudyGardenManager.getInstance(requireContext());
        TreeSpecies active = garden.getActiveSpecies();
        GrowthStage stage = garden.getSpeciesStage(active);
        int speciesDrops = garden.getSpeciesDrops(active);
        int targetDrops = active.getDropsToBloom();
        int pct = garden.getSpeciesProgressPercent(active);

        tvStreakCount.setText(String.valueOf(garden.getStreakDays()));
        treeViewHero.setTreeState(active, stage, false);
        tvTreeName.setText(active.getDisplayName());
        tvTreeStageBadge.setText(stage.getVietnameseTitle());
        progressTree.setProgress(pct);
        tvTreeProgressText.setText(speciesDrops + " / " + targetDrops
                + " giọt sương · Mở vườn cây (" + garden.getUnlockedSpeciesCount()
                + "/" + TreeSpecies.values().length + ")");
    }

    private void loadHubData() {
        if (!isAdded()) {
            return;
        }
        refreshSettingsBadges();
        layoutError.setVisibility(View.GONE);
        progressHub.setVisibility(View.VISIBLE);

        String userId = AnkiDataBridge.resolveCurrentUserId(requireContext());
        try {
            AnkiBackendFacade facade = AnkiBackendFacade.getInstance();

            facade.getUserById(userId, new DataCallback<User>() {
                @Override
                public void onSuccess(User user) {
                    if (!isAdded() || user == null) {
                        return;
                    }
                    PrefsManager prefs = PrefsManager.getInstance(requireContext());
                    prefs.setDailyNewLimit(user.getDailyNewLimit());
                    prefs.setDailyReviewLimit(user.getDailyReviewLimit());
                    prefs.setSrsConfig(user.getSrsConfig());
                    refreshSettingsBadges();
                }

                @Override
                public void onError(Exception e) {
                }
            });

            facade.getFlagsByUser(userId, new DataCallback<List<Flag>>() {
                @Override
                public void onSuccess(List<Flag> flags) {
                    if (!isAdded()) {
                        return;
                    }
                    cachedFlags.clear();
                    if (flags != null) {
                        cachedFlags.addAll(flags);
                    }
                    tvTileFlagsBadge.setText(cachedFlags.size() + " cờ");
                }

                @Override
                public void onError(Exception e) {
                    if (isAdded()) {
                        tvTileFlagsBadge.setText(cachedFlags.size() + " cờ");
                    }
                }
            });
        } catch (Exception ignored) {
        }

        AnkiDataBridge.loadDeckTreeWithStats(requireContext(), userId, new AnkiDataBridge.DeckTreeCallback() {
            @Override
            public void onLoaded(@NonNull AnkiDataBridge.DeckTreeSnapshot snapshot) {
                if (!isAdded()) {
                    return;
                }
                progressHub.setVisibility(View.GONE);
                layoutError.setVisibility(View.GONE);

                cachedOrderedDecks.clear();
                cachedOrderedDecks.addAll(snapshot.orderedDecks);
                cachedRootDecks.clear();
                cachedRootDecks.addAll(snapshot.rootDecks);
                cachedChildrenMap.clear();
                cachedChildrenMap.putAll(snapshot.childrenMap);
                cachedStatsMap.clear();
                cachedStatsMap.putAll(snapshot.statsMap);

                renderHubStats();
            }

            @Override
            public void onError(@NonNull Exception e) {
                if (!isAdded()) {
                    return;
                }
                progressHub.setVisibility(View.GONE);
                layoutError.setVisibility(View.VISIBLE);
                tvError.setText(e.getMessage() != null ? e.getMessage() : "Không thể tải dữ liệu Anki.");
            }
        });
    }

    private void refreshSettingsBadges() {
        if (!isAdded()) {
            return;
        }
        PrefsManager prefs = PrefsManager.getInstance(requireContext());
        int newLimit = prefs.getDailyNewLimit();
        int reviewLimit = prefs.getDailyReviewLimit();
        String paceLabel = prefs.getSrsConfig().getPreset().getShortLabel();

        if (prefs.isDailyReminderEnabled()) {
            long hours = AnkiDataBridge.getReminderIntervalHours(requireContext());
            tvTileSettingsBadge.setText("SRS: " + paceLabel + " · Nhắc " + hours + "h");
        } else {
            tvTileSettingsBadge.setText("SRS: " + paceLabel + " · " + newLimit + "/" + reviewLimit);
        }
    }

    private void renderHubStats() {
        int sumNew = 0;
        int sumRelearn = 0;
        int sumReview = 0;
        int sumTotalCards = 0;

        for (Deck root : cachedRootDecks) {
            DeckStudyStats s = cachedStatsMap.get(root.getId());
            if (s != null) {
                sumNew += s.getNewCount();
                sumRelearn += s.getRelearningDueCount();
                sumReview += s.getReviewDueCount();
                sumTotalCards += s.getTotalCount();
            }
        }

        int totalReady = sumNew + sumRelearn + sumReview;

        AnkiUiMotion.animateNumberCount(tvNewCount, sumNew);
        AnkiUiMotion.animateNumberCount(tvRelearnCount, sumRelearn);
        AnkiUiMotion.animateNumberCount(tvReviewCount, sumReview);

        if (tvHubStatusPill != null) {
            if (cachedOrderedDecks.isEmpty()) {
                tvHubStatusPill.setText("Tạo bộ thẻ đầu tiên");
            } else if (totalReady == 0) {
                tvHubStatusPill.setText("Hoàn thành hôm nay");
            } else {
                tvHubStatusPill.setText("Sẵn sàng ôn tập");
            }
        }

        if (cachedOrderedDecks.isEmpty()) {
            tvTileStudyBadge.setText("Chưa có bộ thẻ");
            btnQuickContinue.setVisibility(View.GONE);
        } else {
            tvTileStudyBadge.setText(totalReady + " thẻ sẵn sàng");
            btnQuickContinue.setText("Học nhanh");
            btnQuickContinue.setVisibility(View.VISIBLE);
        }
        tvTileDecksBadge.setText(cachedOrderedDecks.size() + " bộ thẻ");
        tvTileCardsBadge.setText(sumTotalCards + " thẻ");
    }

    private void launchQuickStudyAll() {
        if (!isAdded()) {
            return;
        }
        if (cachedOrderedDecks.isEmpty()) {
            promptCreateFirstDeck("Tạo bộ thẻ đầu tiên để bắt đầu học từ vựng.");
            return;
        }
        ArrayList<String> orderedDeckIds = new ArrayList<>();
        for (Deck deck : cachedOrderedDecks) {
            if (deck != null && deck.getId() != null && !deck.getId().trim().isEmpty()) {
                orderedDeckIds.add(deck.getId().trim());
            }
        }
        if (orderedDeckIds.isEmpty()) {
            Toast.makeText(requireContext(), "Chưa có bộ thẻ hợp lệ.", Toast.LENGTH_SHORT).show();
            return;
        }
        Intent intent = new Intent(requireContext(), FlashcardSessionActivity.class);
        intent.putExtra(FlashcardSessionActivity.EXTRA_QUICK_STUDY_ALL, true);
        intent.putStringArrayListExtra(FlashcardSessionActivity.EXTRA_ORDERED_DECK_IDS, orderedDeckIds);
        intent.putExtra(FlashcardSessionActivity.EXTRA_DECK_NAME, "Học nhanh");
        startActivity(intent);
    }

    private void handleStudyTileClick() {
        if (cachedOrderedDecks.isEmpty()) {
            promptCreateFirstDeck("Bạn chưa có bộ thẻ nào. Hãy tạo bộ thẻ đầu tiên để bắt đầu ôn tập.");
            return;
        }
        showStudyDeckPickerDialog();
    }

    private void showStudyDeckPickerDialog() {
        float density = getResources().getDisplayMetrics().density;
        int padH = Math.round(18f * density);
        int padV = Math.round(10f * density);

        LinearLayout wrapper = new LinearLayout(requireContext());
        wrapper.setOrientation(LinearLayout.VERTICAL);
        wrapper.setPadding(padH, padV, padH, padV);

        CheckBox cbIncludeSub = new CheckBox(requireContext());
        cbIncludeSub.setText("Học gộp các bộ thẻ con");
        cbIncludeSub.setChecked(true);
        cbIncludeSub.setTextColor(requireContext().getColor(R.color.text_primary));
        wrapper.addView(cbIncludeSub);

        ScrollView scrollView = new ScrollView(requireContext());
        LinearLayout listContainer = new LinearLayout(requireContext());
        listContainer.setOrientation(LinearLayout.VERTICAL);
        listContainer.setPadding(0, Math.round(8f * density), 0, 0);
        AnkiUiMotion.enableSmoothLayoutTransition(listContainer);
        scrollView.addView(listContainer);
        wrapper.addView(scrollView);

        AlertDialog dialog = new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Chọn bộ thẻ để học")
                .setView(wrapper)
                .setNegativeButton(R.string.common_cancel, null)
                .create();

        Set<String> expandedIds = new HashSet<>();
        Runnable[] rebuildRef = new Runnable[1];
        rebuildRef[0] = () -> {
            listContainer.removeAllViews();
            Set<String> visited = new HashSet<>();
            for (Deck root : cachedRootDecks) {
                appendPickerDeckTree(
                        root, 0, expandedIds, visited, listContainer,
                        cbIncludeSub, dialog, rebuildRef[0], density
                );
            }
        };
        rebuildRef[0].run();

        dialog.show();
    }

    private void appendPickerDeckTree(@NonNull Deck deck,
                                      int depth,
                                      @NonNull Set<String> expandedIds,
                                      @NonNull Set<String> visited,
                                      @NonNull LinearLayout container,
                                      @NonNull CheckBox cbIncludeSub,
                                      @NonNull AlertDialog dialog,
                                      @NonNull Runnable onToggleExpand,
                                      float density) {
        if (deck.getId() == null || !visited.add(deck.getId())) {
            return;
        }
        List<Deck> children = cachedChildrenMap.get(deck.getId());
        boolean hasChildren = children != null && !children.isEmpty();
        boolean isExpanded = expandedIds.contains(deck.getId());

        View row = LayoutInflater.from(requireContext())
                .inflate(R.layout.anki_item_deck_picker, container, false);
        MaterialCardView card = row.findViewById(R.id.cardPickerDeck);
        View childStripe = row.findViewById(R.id.viewPickerChildStripe);
        ImageView ivIcon = row.findViewById(R.id.ivPickerDeckIcon);
        TextView tvName = row.findViewById(R.id.tvPickerDeckName);
        TextView tvChildTag = row.findViewById(R.id.tvPickerChildTag);
        TextView tvNew = row.findViewById(R.id.tvPickerNewCount);
        TextView tvRelearn = row.findViewById(R.id.tvPickerRelearnCount);
        TextView tvReview = row.findViewById(R.id.tvPickerReviewCount);
        View btnExpand = row.findViewById(R.id.btnPickerExpandToggle);
        TextView tvChildrenCount = row.findViewById(R.id.tvPickerChildrenCount);
        ImageView ivChevron = row.findViewById(R.id.ivPickerChevron);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Math.round(8f * density);
        lp.setMarginStart(Math.round(Math.min(depth, 4) * 20f * density));
        card.setLayoutParams(lp);

        if (depth == 0) {
            card.setCardBackgroundColor(requireContext().getColor(R.color.card_bg));
            card.setStrokeColor(requireContext().getColor(R.color.border_subtle));
            childStripe.setVisibility(View.GONE);
            ivIcon.setVisibility(View.VISIBLE);
            tvChildTag.setVisibility(View.GONE);
            tvName.setText(deck.getName());
            tvName.setTextSize(15.5f);
        } else {
            card.setCardBackgroundColor(requireContext().getColor(R.color.surface_subtle));
            card.setStrokeColor(requireContext().getColor(R.color.brand_primary_container));
            childStripe.setVisibility(View.VISIBLE);
            ivIcon.setVisibility(View.GONE);
            tvChildTag.setVisibility(View.VISIBLE);
            tvName.setText(deck.getName());
            tvName.setTextSize(14.5f);
        }

        DeckStudyStats stats = cachedStatsMap.get(deck.getId());
        int newCnt = stats != null ? stats.getNewCount() : 0;
        int relearnCnt = stats != null ? stats.getRelearningDueCount() : 0;
        int reviewCnt = stats != null ? stats.getReviewDueCount() : 0;
        tvNew.setText(newCnt + " mới");
        tvRelearn.setText(relearnCnt + " học lại");
        tvReview.setText(reviewCnt + " ôn");

        if (hasChildren) {
            btnExpand.setVisibility(View.VISIBLE);
            tvChildrenCount.setText(children.size() + " bộ con");
            ivChevron.setRotation(isExpanded ? 0f : -90f);
            btnExpand.setOnClickListener(v -> {
                if (expandedIds.contains(deck.getId())) {
                    expandedIds.remove(deck.getId());
                } else {
                    expandedIds.add(deck.getId());
                }
                onToggleExpand.run();
            });
        } else {
            btnExpand.setVisibility(View.GONE);
        }

        card.setOnClickListener(v -> {
            dialog.dismiss();
            launchFlashcardSession(deck, cbIncludeSub.isChecked());
        });

        container.addView(row);

        if (hasChildren && isExpanded) {
            for (Deck child : children) {
                appendPickerDeckTree(
                        child, depth + 1, expandedIds, visited, container,
                        cbIncludeSub, dialog, onToggleExpand, density
                );
            }
        }
    }

    private void launchFlashcardSession(@NonNull Deck deck, boolean includeSubDecks) {
        if (!isAdded() || deck.getId() == null) {
            return;
        }
        Intent intent = new Intent(requireContext(), FlashcardSessionActivity.class);
        intent.putExtra(FlashcardSessionActivity.EXTRA_DECK_ID, deck.getId());
        intent.putExtra(FlashcardSessionActivity.EXTRA_DECK_NAME, deck.getName());
        intent.putExtra(FlashcardSessionActivity.EXTRA_INCLUDE_SUB_DECKS, includeSubDecks);
        startActivity(intent);
    }

    private void handleQuickAddClick() {
        if (cachedOrderedDecks.isEmpty()) {
            promptCreateFirstDeck("Bạn cần tạo ít nhất một bộ thẻ trước khi thêm từ mới.");
            return;
        }
        String firstDeckId = cachedOrderedDecks.get(0).getId();
        AnkiNoteEditorDialog.showCreate(
                requireContext(),
                cachedOrderedDecks,
                firstDeckId,
                this::loadHubData
        );
    }

    private void promptCreateFirstDeck(@NonNull String message) {
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Chưa có bộ thẻ")
                .setMessage(message)
                .setPositiveButton("Tạo bộ thẻ", (d, w) ->
                        AnkiDecksActivity.showDeckEditorDialog(
                                requireContext(),
                                cachedOrderedDecks,
                                null,
                                null,
                                this::loadHubData
                        ))
                .setNegativeButton(R.string.common_cancel, null)
                .show();
    }

    private void openDecks() {
        startActivity(new Intent(requireContext(), AnkiDecksActivity.class));
    }

    private void openCards() {
        startActivity(new Intent(requireContext(), AnkiCardsActivity.class));
    }

    private void openFlags() {
        startActivity(new Intent(requireContext(), AnkiFlagsActivity.class));
    }

    private void openSettings() {
        startActivity(new Intent(requireContext(), AnkiSettingsActivity.class));
    }
}
