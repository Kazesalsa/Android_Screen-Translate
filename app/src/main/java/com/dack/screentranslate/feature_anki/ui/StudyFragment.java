package com.dack.screentranslate.feature_anki.ui;

import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.os.Bundle;
import android.text.InputType;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.dack.screentranslate.R;
import com.dack.screentranslate.common.main.MainActivity;
import com.dack.screentranslate.common.model.Deck;
import com.dack.screentranslate.common.model.Flag;
import com.dack.screentranslate.common.model.User;
import com.dack.screentranslate.common.utils.AppExecutors;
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
import com.dack.screentranslate.feature_dictionary.DictionaryModule;
import com.dack.screentranslate.feature_dictionary.data.local.dao.AppDatabase;
import com.dack.screentranslate.feature_dictionary.viewmodel.ResultCallback;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.Timestamp;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Tab Học &amp; Trồng cây (TV4 + Khu vườn từ vựng):
 * Kết hợp danh sách cây bộ thẻ SRS (Mới · Học lại · Cần ôn) với tính năng nuôi lớn 6 loài cây
 * theo tiến độ ôn tập thẻ hằng ngày.
 */
public class StudyFragment extends Fragment {

    private TextView tvStreakCount;
    private TreeArtworkView treeViewHero;
    private TextView tvTreeName;
    private TextView tvTreeStageBadge;
    private TextView tvTreeProgressText;
    private ProgressBar progressTree;
    private TextView tvDailyGoalSub;
    private Button btnOpenGarden;

    private TextView tvTotalNew;
    private TextView tvTotalRelearn;
    private TextView tvTotalReview;
    private TextView tvLimitPill;

    private View cardInlineCreateDeck;
    private EditText etInlineDeckName;
    private Spinner spinnerParentDeck;

    private ProgressBar progressDecks;
    private View layoutEmpty;
    private DeckAdapter adapter;

    private final List<Deck> currentOrderedDecks = new ArrayList<>();
    private final List<Deck> currentRootDecks = new ArrayList<>();
    private final Map<String, DeckStudyStats> deckStatsMap = new HashMap<>();
    private final Map<String, Integer> deckDepthMap = new HashMap<>();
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
        tvTreeProgressText = view.findViewById(R.id.tvStudyTreeProgressText);
        progressTree = view.findViewById(R.id.progressStudyTree);
        tvDailyGoalSub = view.findViewById(R.id.tvStudyDailyGoalSub);
        btnOpenGarden = view.findViewById(R.id.btnStudyOpenGarden);

        tvTotalNew = view.findViewById(R.id.tvAnkiTotalNew);
        tvTotalRelearn = view.findViewById(R.id.tvAnkiTotalRelearn);
        tvTotalReview = view.findViewById(R.id.tvAnkiTotalReview);
        tvLimitPill = view.findViewById(R.id.tvAnkiLimitPill);

        cardInlineCreateDeck = view.findViewById(R.id.cardInlineCreateDeck);
        etInlineDeckName = view.findViewById(R.id.etInlineDeckName);
        spinnerParentDeck = view.findViewById(R.id.spinnerParentDeck);

        progressDecks = view.findViewById(R.id.progressAnkiDecks);
        layoutEmpty = view.findViewById(R.id.layoutAnkiEmpty);

        RecyclerView rvDecks = view.findViewById(R.id.rvAnkiDecks);
        rvDecks.setLayoutManager(new LinearLayoutManager(requireContext()));
        adapter = new DeckAdapter();
        rvDecks.setAdapter(adapter);

        View.OnClickListener openGardenListener = v ->
                startActivity(new Intent(requireContext(), StudyGardenActivity.class));
        view.findViewById(R.id.cardStudyGardenHero).setOnClickListener(openGardenListener);
        view.findViewById(R.id.layoutStudyStreakPill).setOnClickListener(openGardenListener);
        btnOpenGarden.setOnClickListener(openGardenListener);
        treeViewHero.setOnClickListener(v -> {
            treeViewHero.playWaterBurst();
            startActivity(new Intent(requireContext(), StudyGardenActivity.class));
        });

        view.findViewById(R.id.btnStudyWaterNow).setOnClickListener(v -> launchBestDueDeckSession());

        view.findViewById(R.id.btnAnkiNewDeck).setOnClickListener(v -> toggleInlineCreateDeck(null));
        view.findViewById(R.id.btnCancelCreateDeck).setOnClickListener(v -> {
            cardInlineCreateDeck.setVisibility(View.GONE);
            etInlineDeckName.setText("");
        });
        view.findViewById(R.id.btnConfirmCreateDeck).setOnClickListener(v -> submitInlineCreateDeck());

        view.findViewById(R.id.btnAnkiFlags).setOnClickListener(v -> showFlagsManagerSheet());
        view.findViewById(R.id.btnAnkiRefresh).setOnClickListener(v -> loadDecksAndStats());
        View limitTile = view.findViewById(R.id.layoutAnkiLimitTile);
        if (limitTile != null) {
            limitTile.setOnClickListener(v -> showDailyLimitsDialog());
        }
        tvLimitPill.setOnClickListener(v -> showDailyLimitsDialog());

        View btnOpenDict = view.findViewById(R.id.btnAnkiEmptyOpenDict);
        if (btnOpenDict != null) {
            btnOpenDict.setOnClickListener(v -> {
                if (getActivity() instanceof MainActivity) {
                    ((MainActivity) getActivity()).navigateToTab(R.id.nav_dictionary);
                }
            });
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        refreshGardenHeroUi();
        refreshDailyLimitPill();
        loadDecksAndStats();
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden && isAdded() && getView() != null) {
            refreshGardenHeroUi();
            refreshDailyLimitPill();
            loadDecksAndStats();
        }
    }

    private void refreshGardenHeroUi() {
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
        tvTreeProgressText.setText(speciesDrops + " / " + targetDrops + " giọt sương");
        progressTree.setProgress(pct);
        tvDailyGoalSub.setText("Hôm nay: " + garden.getTodayReviewedCards()
                + "/" + garden.getDailyGoalCards() + " thẻ · Tổng "
                + garden.getTotalWaterDrops() + " giọt");
        btnOpenGarden.setText(getString(
                R.string.garden_btn_open_collection,
                garden.getUnlockedSpeciesCount(),
                TreeSpecies.values().length
        ));
    }

    private void launchBestDueDeckSession() {
        if (currentOrderedDecks.isEmpty()) {
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).navigateToTab(R.id.nav_dictionary);
            }
            return;
        }
        Deck bestDueDeck = null;
        int bestDue = 0;
        Deck firstNonEmptyDeck = null;
        for (Deck d : currentOrderedDecks) {
            DeckStudyStats stats = d.getId() != null ? deckStatsMap.get(d.getId()) : null;
            int due = stats != null
                    ? (stats.getNewCount() + stats.getRelearningDueCount() + stats.getReviewDueCount())
                    : 0;
            int activeTotal = stats != null
                    ? Math.max(0, stats.getTotalCount() - stats.getSuspendedCount())
                    : 0;
            if (due > bestDue) {
                bestDue = due;
                bestDueDeck = d;
            }
            if (firstNonEmptyDeck == null && activeTotal > 0) {
                firstNonEmptyDeck = d;
            }
        }
        Deck targetDeck = bestDueDeck != null ? bestDueDeck : firstNonEmptyDeck;
        if (targetDeck == null) {
            Toast.makeText(requireContext(), "Thêm từ vựng vào bộ thẻ trước khi ôn tập.", Toast.LENGTH_SHORT).show();
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).navigateToTab(R.id.nav_dictionary);
            }
            return;
        }
        Intent intent = new Intent(requireContext(), FlashcardSessionActivity.class);
        intent.putExtra(FlashcardSessionActivity.EXTRA_DECK_ID, targetDeck.getId());
        intent.putExtra(FlashcardSessionActivity.EXTRA_DECK_NAME, targetDeck.getName());
        startActivity(intent);
    }

    private void refreshDailyLimitPill() {
        PrefsManager prefs = PrefsManager.getInstance(requireContext());
        tvLimitPill.setText(prefs.getDailyNewLimit() + "/" + prefs.getDailyReviewLimit());
    }

    @NonNull
    private String resolveCurrentUserId() {
        return DictionaryModule.getInstance(requireContext())
                .getUserSessionProvider()
                .getCurrentUserId();
    }

    private void toggleInlineCreateDeck(@Nullable String preselectedParentId) {
        if (cardInlineCreateDeck.getVisibility() == View.VISIBLE && preselectedParentId == null) {
            cardInlineCreateDeck.setVisibility(View.GONE);
            return;
        }
        List<String> labels = new ArrayList<>();
        labels.add("Bộ thẻ gốc");
        int selectedIdx = 0;
        for (int i = 0; i < currentRootDecks.size(); i++) {
            Deck root = currentRootDecks.get(i);
            labels.add("Con của: " + root.getName());
            if (preselectedParentId != null && preselectedParentId.equals(root.getId())) {
                selectedIdx = i + 1;
            }
        }
        ArrayAdapter<String> parentAdapter = new ArrayAdapter<>(
                requireContext(), R.layout.common_item_spinner_selected, labels);
        parentAdapter.setDropDownViewResource(R.layout.common_item_spinner_dropdown);
        spinnerParentDeck.setAdapter(parentAdapter);
        spinnerParentDeck.setSelection(selectedIdx, false);

        cardInlineCreateDeck.setVisibility(View.VISIBLE);
        etInlineDeckName.requestFocus();
    }

    private void submitInlineCreateDeck() {
        String name = etInlineDeckName.getText() != null
                ? etInlineDeckName.getText().toString().trim()
                : "";
        if (name.isEmpty()) {
            Toast.makeText(requireContext(), "Nhập tên bộ thẻ.", Toast.LENGTH_SHORT).show();
            return;
        }
        String parentId = null;
        int pos = spinnerParentDeck.getSelectedItemPosition();
        if (pos > 0 && pos - 1 < currentRootDecks.size()) {
            parentId = currentRootDecks.get(pos - 1).getId();
        }
        cardInlineCreateDeck.setVisibility(View.GONE);
        etInlineDeckName.setText("");
        createDeck(name, parentId, "");
    }

    private void loadDecksAndStats() {
        progressDecks.setVisibility(View.VISIBLE);
        String userId = resolveCurrentUserId();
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
                    refreshDailyLimitPill();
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
                }

                @Override
                public void onError(Exception e) {
                }
            });

            facade.getDecksByUser(userId, new DataCallback<List<Deck>>() {
                @Override
                public void onSuccess(List<Deck> remoteDecks) {
                    if (isAdded()) {
                        mergeWithLocalAndRender(userId, remoteDecks);
                    }
                }

                @Override
                public void onError(Exception e) {
                    if (isAdded()) {
                        mergeWithLocalAndRender(userId, null);
                    }
                }
            });
        } catch (Exception e) {
            mergeWithLocalAndRender(userId, null);
        }
    }

    private void mergeWithLocalAndRender(@NonNull String userId, @Nullable List<Deck> remoteDecks) {
        if (!isAdded()) {
            return;
        }
        Context appContext = requireContext().getApplicationContext();
        DictionaryModule.getInstance(requireContext()).getVocabRepository()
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
                        computeDeckTreeStatsAndRender(appContext, userId, new ArrayList<>(merged.values()));
                    }

                    @Override
                    public void onError(@NonNull Exception e) {
                        List<Deck> fallback = remoteDecks != null ? remoteDecks : new ArrayList<>();
                        computeDeckTreeStatsAndRender(appContext, userId, fallback);
                    }
                });
    }

    private void computeDeckTreeStatsAndRender(@NonNull Context appContext,
                                               @NonNull String userId,
                                               @NonNull List<Deck> allDecks) {
        AppExecutors.getInstance().diskIO().execute(() -> {
            Map<String, int[]> directCounts = new HashMap<>(); // [new, relearnDue, reviewDue, suspended, total]
            long nowMillis = System.currentTimeMillis();
            try {
                AppDatabase db = AppDatabase.getInstance(appContext);
                try (Cursor c = db.query(
                        "SELECT c.deck_id, c.status, c.is_suspended, c.due_date "
                                + "FROM cards c "
                                + "INNER JOIN notes n ON n.id = c.note_id "
                                + "INNER JOIN decks d ON d.id = c.deck_id "
                                + "WHERE d.user_id = ? AND d.sync_status != 2 "
                                + "AND n.sync_status != 2 AND c.sync_status != 2",
                        new Object[]{userId}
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
                        arr[4]++; // total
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
                        } else if ("REVIEW".equalsIgnoreCase(status)) {
                            if (dueDate <= nowMillis) {
                                arr[2]++;
                            }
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

            List<Deck> orderedDecks = new ArrayList<>();
            Map<String, Integer> depths = new HashMap<>();
            Map<String, DeckStudyStats> aggregatedStats = new HashMap<>();

            for (Deck root : roots) {
                flattenAndAggregate(root, 0, childrenMap, directCounts, orderedDecks, depths, aggregatedStats);
            }

            AppExecutors.getInstance().mainThread().execute(() -> {
                if (!isAdded()) {
                    return;
                }
                currentOrderedDecks.clear();
                currentOrderedDecks.addAll(orderedDecks);
                currentRootDecks.clear();
                currentRootDecks.addAll(roots);
                deckDepthMap.clear();
                deckDepthMap.putAll(depths);
                deckStatsMap.clear();
                deckStatsMap.putAll(aggregatedStats);

                fetchRemoteStatsIfEmptyAndRender(orderedDecks, roots);
            });
        });
    }

    @NonNull
    private static int[] flattenAndAggregate(@NonNull Deck current,
                                             int depth,
                                             @NonNull Map<String, List<Deck>> childrenMap,
                                             @NonNull Map<String, int[]> directCounts,
                                             @NonNull List<Deck> orderedOut,
                                             @NonNull Map<String, Integer> depthOut,
                                             @NonNull Map<String, DeckStudyStats> statsOut) {
        orderedOut.add(current);
        depthOut.put(current.getId(), depth);

        int[] own = directCounts.getOrDefault(current.getId(), new int[5]);
        int[] sum = new int[]{own[0], own[1], own[2], own[3], own[4]};

        List<Deck> children = childrenMap.get(current.getId());
        if (children != null) {
            for (Deck child : children) {
                int[] childSum = flattenAndAggregate(
                        child, depth + 1, childrenMap, directCounts, orderedOut, depthOut, statsOut);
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

    private void fetchRemoteStatsIfEmptyAndRender(@NonNull List<Deck> orderedDecks,
                                                  @NonNull List<Deck> roots) {
        int localTotal = 0;
        for (Deck root : roots) {
            DeckStudyStats s = deckStatsMap.get(root.getId());
            if (s != null) {
                localTotal += s.getTotalCount();
            }
        }
        renderDecks(orderedDecks, roots);

        if (localTotal == 0 && !orderedDecks.isEmpty()) {
            try {
                AnkiBackendFacade.getInstance().getStudyStatsForDecks(
                        orderedDecks,
                        new DataCallback<Map<String, DeckStudyStats>>() {
                            @Override
                            public void onSuccess(Map<String, DeckStudyStats> remoteStats) {
                                if (!isAdded() || remoteStats == null || remoteStats.isEmpty()) {
                                    return;
                                }
                                deckStatsMap.putAll(remoteStats);
                                renderDecks(orderedDecks, roots);
                            }

                            @Override
                            public void onError(Exception e) {
                            }
                        }
                );
            } catch (Exception ignored) {
            }
        }
    }

    private void renderDecks(@NonNull List<Deck> orderedDecks, @NonNull List<Deck> roots) {
        progressDecks.setVisibility(View.GONE);
        adapter.submitList(orderedDecks);

        int sumNew = 0;
        int sumRelearn = 0;
        int sumReview = 0;
        for (Deck root : roots) {
            DeckStudyStats s = deckStatsMap.get(root.getId());
            if (s != null) {
                sumNew += s.getNewCount();
                sumRelearn += s.getRelearningDueCount();
                sumReview += s.getReviewDueCount();
            }
        }

        tvTotalNew.setText(String.valueOf(sumNew));
        tvTotalRelearn.setText(String.valueOf(sumRelearn));
        tvTotalReview.setText(String.valueOf(sumReview));

        if (layoutEmpty != null) {
            layoutEmpty.setVisibility(orderedDecks.isEmpty() ? View.VISIBLE : View.GONE);
        }
    }

    private void createDeck(@NonNull String name, @Nullable String parentDeckId, @NonNull String desc) {
        DictionaryModule.getInstance(requireContext()).getVocabRepository()
                .createDeck(name, parentDeckId, desc, new ResultCallback<Deck>() {
                    @Override
                    public void onSuccess(@Nullable Deck data) {
                        if (isAdded()) {
                            loadDecksAndStats();
                        }
                    }

                    @Override
                    public void onError(@NonNull Exception e) {
                        if (isAdded()) {
                            createDeckRemoteFallback(name, parentDeckId, desc);
                        }
                    }
                });
    }

    private void createDeckRemoteFallback(@NonNull String name,
                                          @Nullable String parentDeckId,
                                          @NonNull String desc) {
        if (!isAdded()) {
            return;
        }
        String userId = resolveCurrentUserId();
        Deck deck = new Deck(null, userId, parentDeckId, name, desc, Timestamp.now());
        try {
            AnkiBackendFacade.getInstance().createDeck(deck, new DataCallback<Deck>() {
                @Override
                public void onSuccess(Deck data) {
                    if (isAdded()) {
                        loadDecksAndStats();
                    }
                }

                @Override
                public void onError(Exception e) {
                    if (isAdded()) {
                        Toast.makeText(requireContext(), e.getMessage(), Toast.LENGTH_SHORT).show();
                    }
                }
            });
        } catch (Exception e) {
            if (isAdded()) {
                Toast.makeText(requireContext(), e.getMessage(), Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void showDeckContextActions(@NonNull Deck deck) {
        List<String> actions = new ArrayList<>();
        boolean canHaveSubDeck = deck.getParentDeckId() == null || deck.getParentDeckId().trim().isEmpty();
        if (canHaveSubDeck) {
            actions.add("Thêm bộ thẻ con");
        }
        actions.add("Xóa bộ thẻ");

        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(deck.getName())
                .setItems(actions.toArray(new String[0]), (d, which) -> {
                    if (canHaveSubDeck && which == 0) {
                        toggleInlineCreateDeck(deck.getId());
                    } else {
                        confirmDeleteDeck(deck);
                    }
                })
                .show();
    }

    private void confirmDeleteDeck(@NonNull Deck deck) {
        if (deck.getId() == null) {
            return;
        }
        final Context appContext = requireContext().getApplicationContext();
        final String userId = resolveCurrentUserId();
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Xóa \"" + deck.getName() + "\"?")
                .setMessage("Toàn bộ từ và thẻ con trong bộ này sẽ bị xóa.")
                .setPositiveButton(R.string.common_delete, (d, w) -> {
                    try {
                        AnkiBackendFacade.getInstance().deleteDeck(deck.getId(), new DataCallback<Void>() {
                            @Override
                            public void onSuccess(Void data) {
                                deleteDeckSubtreeLocally(appContext, userId, deck.getId(), true);
                            }

                            @Override
                            public void onError(Exception e) {
                                deleteDeckSubtreeLocally(appContext, userId, deck.getId(), false);
                            }
                        });
                    } catch (Exception e) {
                        deleteDeckSubtreeLocally(appContext, userId, deck.getId(), false);
                    }
                })
                .setNegativeButton(R.string.common_cancel, null)
                .show();
    }

    private void deleteDeckSubtreeLocally(@NonNull Context appContext,
                                          @NonNull String userId,
                                          @NonNull String rootDeckId,
                                          boolean hardDeleteSynced) {
        AppExecutors.getInstance().diskIO().execute(() -> {
            try {
                AppDatabase db = AppDatabase.getInstance(appContext);
                List<String> subtreeIds = new ArrayList<>();
                java.util.Queue<String> queue = new java.util.ArrayDeque<>();
                subtreeIds.add(rootDeckId);
                queue.add(rootDeckId);
                while (!queue.isEmpty()) {
                    String current = queue.poll();
                    try (Cursor c = db.query(
                            "SELECT id FROM decks WHERE parent_deck_id = ? AND user_id = ?",
                            new Object[]{current, userId}
                    )) {
                        while (c.moveToNext()) {
                            String child = c.getString(0);
                            if (child != null && !child.isEmpty() && !subtreeIds.contains(child)) {
                                subtreeIds.add(child);
                                queue.add(child);
                            }
                        }
                    }
                }
                long now = System.currentTimeMillis();
                for (String id : subtreeIds) {
                    if (hardDeleteSynced) {
                        db.deckDao().deleteHardById(id);
                    } else {
                        db.deckDao().markPendingDelete(id, now);
                        db.getOpenHelper().getWritableDatabase().execSQL(
                                "UPDATE cards SET sync_status = 2 WHERE deck_id = ?",
                                new Object[]{id}
                        );
                        db.getOpenHelper().getWritableDatabase().execSQL(
                                "UPDATE notes SET sync_status = 2, updated_at = ? WHERE deck_id = ?",
                                new Object[]{now, id}
                        );
                    }
                }
            } catch (Exception ignored) {
            }
            AppExecutors.getInstance().mainThread().execute(() -> {
                if (isAdded()) {
                    loadDecksAndStats();
                }
            });
        });
    }

    private void showDailyLimitsDialog() {
        PrefsManager prefs = PrefsManager.getInstance(requireContext());
        float density = getResources().getDisplayMetrics().density;
        int padH = Math.round(20f * density);
        LinearLayout container = new LinearLayout(requireContext());
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(padH, Math.round(12f * density), padH, Math.round(4f * density));

        TextInputEditText etNew = createNumericField(container, "Thẻ mới tối đa / ngày", prefs.getDailyNewLimit(), 0);
        TextInputEditText etReview = createNumericField(container, "Thẻ ôn tối đa / ngày", prefs.getDailyReviewLimit(), 10);

        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Hạn mức học mỗi ngày")
                .setView(container)
                .setPositiveButton(R.string.common_save, (d, w) -> {
                    int newLim = parseNonNegativeInt(etNew, PrefsManager.DEFAULT_DAILY_NEW_LIMIT);
                    int revLim = parseNonNegativeInt(etReview, PrefsManager.DEFAULT_DAILY_REVIEW_LIMIT);
                    prefs.setDailyNewLimit(newLim);
                    prefs.setDailyReviewLimit(revLim);
                    refreshDailyLimitPill();

                    String userId = resolveCurrentUserId();
                    try {
                        AnkiBackendFacade.getInstance().updateDailyLimits(
                                userId, newLim, revLim, new DataCallback<Void>() {
                                    @Override
                                    public void onSuccess(Void data) {
                                    }

                                    @Override
                                    public void onError(Exception e) {
                                    }
                                }
                        );
                    } catch (Exception ignored) {
                    }
                })
                .setNegativeButton(R.string.common_cancel, null)
                .show();
    }

    private void showFlagsManagerSheet() {
        List<String> items = new ArrayList<>();
        List<String> flagIds = new ArrayList<>();
        if (!cachedFlags.isEmpty()) {
            for (Flag f : cachedFlags) {
                items.add("Ôn thẻ gắn cờ: " + f.getName() + " (" + f.getColorCode() + ")");
                flagIds.add(f.getId());
            }
        } else {
            items.add("Ôn thẻ gắn cờ: Quan trọng (Đỏ)");
            flagIds.add("flag_red");
            items.add("Ôn thẻ gắn cờ: Cần ôn kỹ (Cam)");
            flagIds.add("flag_orange");
            items.add("Ôn thẻ gắn cờ: Ngữ cảnh hay (Xanh)");
            flagIds.add("flag_blue");
        }
        items.add("+ Tạo cờ đánh dấu mới");

        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Cờ đánh dấu")
                .setItems(items.toArray(new String[0]), (d, which) -> {
                    if (which < flagIds.size()) {
                        Intent intent = new Intent(requireContext(), FlashcardSessionActivity.class);
                        intent.putExtra(FlashcardSessionActivity.EXTRA_FLAG_ID, flagIds.get(which));
                        intent.putExtra(FlashcardSessionActivity.EXTRA_DECK_NAME, items.get(which).replace("Ôn thẻ gắn cờ: ", ""));
                        startActivity(intent);
                    } else {
                        showCreateFlagDialog();
                    }
                })
                .show();
    }

    private void showCreateFlagDialog() {
        float density = getResources().getDisplayMetrics().density;
        int padH = Math.round(20f * density);
        LinearLayout container = new LinearLayout(requireContext());
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(padH, Math.round(12f * density), padH, Math.round(4f * density));

        TextInputLayout tilName = new TextInputLayout(requireContext(), null,
                com.google.android.material.R.attr.textInputOutlinedStyle);
        tilName.setHint("Tên cờ (vd: Khó nhớ)");
        TextInputEditText etName = new TextInputEditText(tilName.getContext());
        etName.setSingleLine(true);
        tilName.addView(etName);
        container.addView(tilName);

        TextInputLayout tilColor = new TextInputLayout(requireContext(), null,
                com.google.android.material.R.attr.textInputOutlinedStyle);
        tilColor.setHint("Mã màu Hex (#EF4444)");
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Math.round(10f * density);
        tilColor.setLayoutParams(lp);
        TextInputEditText etColor = new TextInputEditText(tilColor.getContext());
        etColor.setSingleLine(true);
        etColor.setText("#EF4444");
        tilColor.addView(etColor);
        container.addView(tilColor);

        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Tạo cờ mới")
                .setView(container)
                .setPositiveButton(R.string.common_save, (d, w) -> {
                    String name = etName.getText() != null ? etName.getText().toString().trim() : "";
                    String color = etColor.getText() != null ? etColor.getText().toString().trim() : "#EF4444";
                    if (name.isEmpty()) {
                        return;
                    }
                    Flag flag = new Flag(null, resolveCurrentUserId(), name, color, "", false, Timestamp.now());
                    try {
                        AnkiBackendFacade.getInstance().createFlag(flag, new DataCallback<Flag>() {
                            @Override
                            public void onSuccess(Flag created) {
                                if (isAdded() && created != null) {
                                    cachedFlags.add(created);
                                    Toast.makeText(requireContext(), "Đã tạo cờ \"" + name + "\".", Toast.LENGTH_SHORT).show();
                                }
                            }

                            @Override
                            public void onError(Exception e) {
                                if (isAdded()) {
                                    flag.setId("local_flag_" + System.currentTimeMillis());
                                    cachedFlags.add(flag);
                                    Toast.makeText(requireContext(), "Đã thêm cờ \"" + name + "\".", Toast.LENGTH_SHORT).show();
                                }
                            }
                        });
                    } catch (Exception ignored) {
                    }
                })
                .setNegativeButton(R.string.common_cancel, null)
                .show();
    }

    @NonNull
    private TextInputEditText createNumericField(@NonNull LinearLayout parent,
                                                 @NonNull String hint,
                                                 int initialValue,
                                                 int topMarginDp) {
        float density = getResources().getDisplayMetrics().density;
        TextInputLayout til = new TextInputLayout(
                requireContext(),
                null,
                com.google.android.material.R.attr.textInputOutlinedStyle
        );
        til.setHint(hint);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Math.round(topMarginDp * density);
        til.setLayoutParams(lp);

        TextInputEditText et = new TextInputEditText(til.getContext());
        et.setInputType(InputType.TYPE_CLASS_NUMBER);
        et.setSingleLine(true);
        et.setText(String.valueOf(initialValue));
        til.addView(et);
        parent.addView(til);
        return et;
    }

    private static int parseNonNegativeInt(@Nullable TextInputEditText et, int fallback) {
        if (et == null || et.getText() == null) {
            return fallback;
        }
        try {
            return Math.max(0, Integer.parseInt(et.getText().toString().trim()));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private final class DeckAdapter extends RecyclerView.Adapter<DeckViewHolder> {

        private final List<Deck> items = new ArrayList<>();

        void submitList(@NonNull List<Deck> newDecks) {
            items.clear();
            items.addAll(newDecks);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public DeckViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View itemView = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.anki_item_deck, parent, false);
            return new DeckViewHolder(itemView);
        }

        @Override
        public void onBindViewHolder(@NonNull DeckViewHolder holder, int position) {
            Context itemCtx = holder.itemView.getContext();
            Deck deck = items.get(position);
            int depth = deck.getId() != null && deckDepthMap.containsKey(deck.getId())
                    ? deckDepthMap.get(deck.getId()) : 0;
            int clampedDepth = Math.min(Math.max(0, depth), 2);

            float density = itemCtx.getResources().getDisplayMetrics().density;
            int startPad = Math.round((14f + clampedDepth * 16f) * density);
            int endPad = Math.round(14f * density);
            int vertPad = Math.round(12f * density);
            holder.layoutInner.setPadding(startPad, vertPad, endPad, vertPad);

            holder.tvName.setText(depth > 0 ? "↳  " + deck.getName() : deck.getName());

            DeckStudyStats stats = deck.getId() != null ? deckStatsMap.get(deck.getId()) : null;
            int newCount = stats != null ? stats.getNewCount() : 0;
            int relearnCount = stats != null ? stats.getRelearningDueCount() : 0;
            int reviewCount = stats != null ? stats.getReviewDueCount() : 0;
            int totalCards = stats != null ? stats.getTotalCount() : 0;
            int activeTotal = stats != null ? Math.max(0, totalCards - stats.getSuspendedCount()) : 0;
            int dueSum = newCount + relearnCount + reviewCount;
            int learnedCards = Math.max(0, activeTotal - newCount - relearnCount);
            int masteryPct = activeTotal > 0 ? Math.min(100, (learnedCards * 100) / activeTotal) : 0;

            if (activeTotal > 0 && dueSum == 0) {
                holder.viewIconBadge.setBackgroundResource(R.drawable.bg_icon_badge_emerald);
                holder.ivDeckIcon.setColorFilter(itemCtx.getColor(R.color.garden_accent));
            } else {
                holder.viewIconBadge.setBackgroundResource(R.drawable.bg_icon_badge_indigo);
                holder.ivDeckIcon.setColorFilter(itemCtx.getColor(R.color.brand_primary));
            }

            String desc = deck.getDescription();
            if (desc != null && !desc.trim().isEmpty()) {
                holder.tvDesc.setText(desc.trim());
            } else if (totalCards > 0) {
                holder.tvDesc.setText(totalCards + " thẻ · Thuộc " + masteryPct + "%");
            } else {
                holder.tvDesc.setText("Chưa có thẻ");
            }
            holder.progressMastery.setProgress(masteryPct);

            bindCountPill(itemCtx, holder.tvNew, newCount, R.drawable.pro_badge_pill_free, R.color.brand_primary_dark);
            bindCountPill(itemCtx, holder.tvRelearn, relearnCount, R.drawable.bg_status_pill_warning, R.color.status_warning);
            bindCountPill(itemCtx, holder.tvReview, reviewCount, R.drawable.bg_status_pill_success, R.color.status_success);

            View.OnClickListener openSession = v -> {
                if (!isAdded()) {
                    return;
                }
                Intent intent = new Intent(itemCtx, FlashcardSessionActivity.class);
                intent.putExtra(FlashcardSessionActivity.EXTRA_DECK_ID, deck.getId());
                intent.putExtra(FlashcardSessionActivity.EXTRA_DECK_NAME, deck.getName());
                startActivity(intent);
            };
            holder.layoutInner.setOnClickListener(openSession);
            holder.itemView.setOnClickListener(openSession);

            View.OnLongClickListener contextListener = v -> {
                if (isAdded()) {
                    showDeckContextActions(deck);
                }
                return true;
            };
            holder.layoutInner.setOnLongClickListener(contextListener);
            holder.itemView.setOnLongClickListener(contextListener);
        }

        private void bindCountPill(@NonNull Context ctx,
                                   @NonNull TextView tv,
                                   int count,
                                   int activeBgRes,
                                   int activeColorRes) {
            tv.setText(String.valueOf(count));
            if (count > 0) {
                tv.setBackgroundResource(activeBgRes);
                tv.setTextColor(ctx.getColor(activeColorRes));
            } else {
                tv.setBackgroundResource(R.drawable.bg_status_pill_neutral);
                tv.setTextColor(ctx.getColor(R.color.text_muted));
            }
        }

        @Override
        public int getItemCount() {
            return items.size();
        }
    }

    private static final class DeckViewHolder extends RecyclerView.ViewHolder {
        final View layoutInner;
        final View viewIconBadge;
        final ImageView ivDeckIcon;
        final TextView tvName;
        final TextView tvDesc;
        final ProgressBar progressMastery;
        final TextView tvNew;
        final TextView tvRelearn;
        final TextView tvReview;

        DeckViewHolder(@NonNull View itemView) {
            super(itemView);
            layoutInner = itemView.findViewById(R.id.layoutAnkiDeckRowInner);
            viewIconBadge = itemView.findViewById(R.id.viewDeckIconBadge);
            ivDeckIcon = itemView.findViewById(R.id.ivDeckIcon);
            tvName = itemView.findViewById(R.id.tvAnkiItemDeckName);
            tvDesc = itemView.findViewById(R.id.tvAnkiItemDeckDesc);
            progressMastery = itemView.findViewById(R.id.progressDeckMastery);
            tvNew = itemView.findViewById(R.id.tvDeckNewCount);
            tvRelearn = itemView.findViewById(R.id.tvDeckRelearnCount);
            tvReview = itemView.findViewById(R.id.tvDeckReviewCount);
        }
    }
}
