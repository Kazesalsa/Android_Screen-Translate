package com.dack.screentranslate.feature_anki.debug_sandbox;

import android.os.Bundle;
import android.util.Log;
import android.widget.EditText;
import android.widget.ScrollView;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.dack.screentranslate.common.model.Deck;
import com.dack.screentranslate.common.model.Flag;
import com.dack.screentranslate.common.model.User;
import com.dack.screentranslate.common.utils.DataCallback;
import com.dack.screentranslate.databinding.ActivityAnkiSandboxBinding;
import com.dack.screentranslate.feature_anki.data.repository.DeckRepository;
import com.dack.screentranslate.feature_anki.data.repository.FlagRepository;
import com.dack.screentranslate.feature_anki.data.repository.UserRepository;
import com.google.firebase.Timestamp;

import org.json.JSONException;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class AnkiSandboxActivity extends AppCompatActivity {

    private ActivityAnkiSandboxBinding binding;
    private UserRepository userRepository;
    private FlagRepository flagRepository;
    private DeckRepository deckRepository;

    private final StringBuilder consoleBuffer = new StringBuilder();
    private final SimpleDateFormat timeFormat = new SimpleDateFormat("HH:mm:ss.SSS", Locale.getDefault());

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityAnkiSandboxBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        userRepository = new UserRepository();
        flagRepository = new FlagRepository();
        deckRepository = new DeckRepository();

        setupListeners();
        log("Anki Sandbox initialized. Default test user: " + textOf(binding.etUserId));
    }

    private void setupListeners() {
        binding.btnSeedUser.setOnClickListener(v -> handleSeedUserWithDefaultFlags());
        binding.btnGetUser.setOnClickListener(v -> handleGetUserById());

        binding.btnListFlags.setOnClickListener(v -> handleListFlags());
        binding.btnCreateFlag.setOnClickListener(v -> handleCreateFlag());
        binding.btnUpdateFlag.setOnClickListener(v -> handleUpdateFlag());
        binding.btnDeleteFlag.setOnClickListener(v -> handleDeleteFlag());

        binding.btnCreateRootDeck.setOnClickListener(v -> handleCreateRootDeck());
        binding.btnCreateSubDeck.setOnClickListener(v -> handleCreateSubDeck());
        binding.btnListDecks.setOnClickListener(v -> handleListDecks());
        binding.btnUpdateDeck.setOnClickListener(v -> handleUpdateDeck());
        binding.btnDeleteDeck.setOnClickListener(v -> handleDeleteDeck());

        binding.btnClearConsole.setOnClickListener(v -> clearConsole());
    }

    private void handleSeedUserWithDefaultFlags() {
        String userId = textOf(binding.etUserId);
        String username = textOf(binding.etUsername);
        String fullName = textOf(binding.etFullName);
        String email = textOf(binding.etEmail);

        Timestamp now = Timestamp.now();
        User user = new User(
                userId.isEmpty() ? null : userId,
                username,
                fullName,
                email,
                null,
                User.DEFAULT_DAILY_NEW_LIMIT,
                User.DEFAULT_DAILY_REVIEW_LIMIT,
                now,
                now
        );

        log("Seeding user + 3 default flags (Blue, Green, Red)...");
        userRepository.createUserWithDefaultFlags(user, new DataCallback<User>() {
            @Override
            public void onSuccess(User result) {
                binding.etUserId.setText(result.getId());
                log("SUCCESS createUserWithDefaultFlags:\n" + formatUserJson(result));
            }

            @Override
            public void onError(Exception e) {
                logError("createUserWithDefaultFlags", e);
            }
        });
    }

    private void handleGetUserById() {
        String userId = textOf(binding.etUserId);
        log("Fetching user by ID: " + userId + "...");
        userRepository.getUserById(userId, new DataCallback<User>() {
            @Override
            public void onSuccess(User result) {
                if (result == null) {
                    log("User not found for ID: " + userId);
                } else {
                    log("SUCCESS getUserById:\n" + formatUserJson(result));
                }
            }

            @Override
            public void onError(Exception e) {
                logError("getUserById", e);
            }
        });
    }

    private void handleListFlags() {
        String userId = textOf(binding.etUserId);
        log("Listing flags for user: " + userId + "...");
        flagRepository.getFlagsByUser(userId, new DataCallback<List<Flag>>() {
            @Override
            public void onSuccess(List<Flag> flags) {
                log("SUCCESS getFlagsByUser (" + flags.size() + "):");
                for (Flag flag : flags) {
                    log(formatFlagJson(flag));
                }
                if (!flags.isEmpty() && textOf(binding.etTargetFlagId).isEmpty()) {
                    String lastId = flags.get(flags.size() - 1).getId();
                    if (lastId != null) {
                        binding.etTargetFlagId.setText(lastId);
                    }
                }
            }

            @Override
            public void onError(Exception e) {
                logError("getFlagsByUser", e);
            }
        });
    }

    private void handleCreateFlag() {
        String userId = textOf(binding.etUserId);
        String name = textOf(binding.etFlagName);
        String color = textOf(binding.etFlagColor);
        String desc = textOf(binding.etFlagDesc);

        Flag flag = new Flag(null, userId, name, color, desc.isEmpty() ? null : desc, false, Timestamp.now());
        log("Creating custom flag '" + name + "' (" + color + ")...");
        flagRepository.createFlag(flag, new DataCallback<Flag>() {
            @Override
            public void onSuccess(Flag created) {
                binding.etTargetFlagId.setText(created.getId());
                log("SUCCESS createFlag:\n" + formatFlagJson(created));
            }

            @Override
            public void onError(Exception e) {
                logError("createFlag", e);
            }
        });
    }

    private void handleUpdateFlag() {
        String flagId = textOf(binding.etTargetFlagId);
        String name = textOf(binding.etFlagName);
        String color = textOf(binding.etFlagColor);
        String desc = textOf(binding.etFlagDesc);

        Flag flag = new Flag();
        flag.setId(flagId);
        flag.setName(name);
        flag.setColorCode(color);
        flag.setDescription(desc.isEmpty() ? null : desc);

        log("Updating flag [" + flagId + "]...");
        flagRepository.updateFlag(flag, new DataCallback<Void>() {
            @Override
            public void onSuccess(Void unused) {
                log("SUCCESS updateFlag [" + flagId + "] -> name=" + name + ", color=" + color);
            }

            @Override
            public void onError(Exception e) {
                logError("updateFlag", e);
            }
        });
    }

    private void handleDeleteFlag() {
        String flagId = textOf(binding.etTargetFlagId);
        log("Deleting flag [" + flagId + "] (atomic card unlink + delete)...");
        flagRepository.deleteFlag(flagId, new DataCallback<Void>() {
            @Override
            public void onSuccess(Void unused) {
                log("SUCCESS deleteFlag [" + flagId + "] (linked cards flag_id set to null)");
                binding.etTargetFlagId.setText("");
            }

            @Override
            public void onError(Exception e) {
                logError("deleteFlag", e);
            }
        });
    }

    private void handleCreateRootDeck() {
        String userId = textOf(binding.etUserId);
        String name = textOf(binding.etRootDeckName);
        String desc = textOf(binding.etDeckDesc);

        Deck deck = new Deck(null, userId, null, name, desc.isEmpty() ? null : desc, Timestamp.now());
        log("Creating root deck '" + name + "'...");
        deckRepository.createDeck(deck, new DataCallback<Deck>() {
            @Override
            public void onSuccess(Deck created) {
                binding.etTargetDeckId.setText(created.getId());
                log("SUCCESS createRootDeck:\n" + formatDeckJson(created));
            }

            @Override
            public void onError(Exception e) {
                logError("createRootDeck", e);
            }
        });
    }

    private void handleCreateSubDeck() {
        String userId = textOf(binding.etUserId);
        String parentDeckId = textOf(binding.etTargetDeckId);
        String name = textOf(binding.etSubDeckName);
        String desc = textOf(binding.etDeckDesc);

        if (parentDeckId.isEmpty()) {
            log("ERROR createSubDeck: Set Target Deck ID first (or create a Root Deck).");
            return;
        }

        Deck subDeck = new Deck(null, userId, parentDeckId, name, desc.isEmpty() ? null : desc, Timestamp.now());
        log("Creating sub-deck '" + name + "' under parent [" + parentDeckId + "]...");
        deckRepository.createDeck(subDeck, new DataCallback<Deck>() {
            @Override
            public void onSuccess(Deck created) {
                log("SUCCESS createSubDeck:\n" + formatDeckJson(created));
            }

            @Override
            public void onError(Exception e) {
                logError("createSubDeck", e);
            }
        });
    }

    private void handleListDecks() {
        String userId = textOf(binding.etUserId);
        log("Listing deck hierarchy for user: " + userId + "...");
        deckRepository.getDecksByUser(userId, new DataCallback<List<Deck>>() {
            @Override
            public void onSuccess(List<Deck> decks) {
                log("SUCCESS getDecksByUser (" + decks.size() + "):");
                if (decks.isEmpty()) {
                    return;
                }
                Map<String, Deck> byId = new HashMap<>();
                Map<String, List<Deck>> childrenMap = new HashMap<>();
                for (Deck deck : decks) {
                    if (deck.getId() != null) {
                        byId.put(deck.getId(), deck);
                    }
                }
                List<Deck> roots = new ArrayList<>();
                for (Deck deck : decks) {
                    String parentId = deck.getParentDeckId();
                    if (parentId == null || !byId.containsKey(parentId)) {
                        roots.add(deck);
                    } else {
                        childrenMap.computeIfAbsent(parentId, k -> new ArrayList<>()).add(deck);
                    }
                }
                Set<String> printed = new HashSet<>();
                for (Deck root : roots) {
                    printDeckTree(root, childrenMap, printed, 0);
                }
                if (textOf(binding.etTargetDeckId).isEmpty() && !roots.isEmpty() && roots.get(0).getId() != null) {
                    binding.etTargetDeckId.setText(roots.get(0).getId());
                }
            }

            @Override
            public void onError(Exception e) {
                logError("getDecksByUser", e);
            }
        });
    }

    private void printDeckTree(Deck deck,
                               Map<String, List<Deck>> childrenMap,
                               Set<String> printed,
                               int depth) {
        String id = deck.getId();
        if (id != null && !printed.add(id)) {
            return;
        }
        StringBuilder indent = new StringBuilder();
        for (int i = 0; i < depth; i++) {
            indent.append("  ");
        }
        String prefix = depth == 0 ? "[ROOT] " : "|- ";
        log(indent + prefix + deck.getName() + " " + formatDeckJson(deck));

        List<Deck> children = childrenMap.get(id);
        if (children != null) {
            for (Deck child : children) {
                printDeckTree(child, childrenMap, printed, depth + 1);
            }
        }
    }

    private void handleUpdateDeck() {
        String deckId = textOf(binding.etTargetDeckId);
        String name = textOf(binding.etRootDeckName);
        String desc = textOf(binding.etDeckDesc);
        String newParentId = textOf(binding.etUpdateParentDeckId);

        Deck deck = new Deck();
        deck.setId(deckId);
        deck.setName(name);
        deck.setDescription(desc.isEmpty() ? null : desc);
        deck.setParentDeckId(newParentId.isEmpty() ? null : newParentId);

        log("Updating deck [" + deckId + "] -> name='" + name + "', parent=" + deck.getParentDeckId() + "...");
        deckRepository.updateDeck(deck, new DataCallback<Void>() {
            @Override
            public void onSuccess(Void unused) {
                log("SUCCESS updateDeck [" + deckId + "]");
            }

            @Override
            public void onError(Exception e) {
                logError("updateDeck", e);
            }
        });
    }

    private void handleDeleteDeck() {
        String deckId = textOf(binding.etTargetDeckId);
        log("Recursively deleting deck [" + deckId + "] and all sub-decks...");
        deckRepository.deleteDeck(deckId, new DataCallback<Void>() {
            @Override
            public void onSuccess(Void unused) {
                log("SUCCESS deleteDeck [" + deckId + "] (including all sub-decks)");
                binding.etTargetDeckId.setText("");
            }

            @Override
            public void onError(Exception e) {
                logError("deleteDeck", e);
            }
        });
    }

    private String formatUserJson(User user) {
        JSONObject json = new JSONObject();
        try {
            json.put("id", user.getId());
            json.put("username", user.getUsername());
            json.put("full_name", user.getFullName());
            json.put("email", user.getEmail());
            json.put("daily_new_limit", user.getDailyNewLimit());
            json.put("daily_review_limit", user.getDailyReviewLimit());
            json.put("created_at", user.getCreatedAt() != null ? user.getCreatedAt().toDate().toString() : JSONObject.NULL);
            return json.toString(2);
        } catch (JSONException e) {
            return String.valueOf(user.getId());
        }
    }

    private String formatFlagJson(Flag flag) {
        JSONObject json = new JSONObject();
        try {
            json.put("id", flag.getId());
            json.put("user_id", flag.getUserId());
            json.put("name", flag.getName());
            json.put("color_code", flag.getColorCode());
            json.put("description", flag.getDescription() != null ? flag.getDescription() : JSONObject.NULL);
            json.put("is_system_default", flag.isSystemDefault());
            return json.toString();
        } catch (JSONException e) {
            return String.valueOf(flag.getId());
        }
    }

    private String formatDeckJson(Deck deck) {
        JSONObject json = new JSONObject();
        try {
            json.put("id", deck.getId());
            json.put("user_id", deck.getUserId());
            json.put("parent_deck_id", deck.getParentDeckId() != null ? deck.getParentDeckId() : JSONObject.NULL);
            json.put("name", deck.getName());
            json.put("description", deck.getDescription() != null ? deck.getDescription() : JSONObject.NULL);
            return json.toString();
        } catch (JSONException e) {
            return String.valueOf(deck.getId());
        }
    }

    private String textOf(EditText editText) {
        return editText.getText() != null ? editText.getText().toString().trim() : "";
    }

    private void log(String message) {
        String line = "[" + timeFormat.format(new Date()) + "] " + message + "\n";
        consoleBuffer.append(line);
        binding.tvConsoleLog.setText(consoleBuffer.toString());
        binding.scrollConsole.post(() -> binding.scrollConsole.fullScroll(ScrollView.FOCUS_DOWN));
    }

    private void logError(String operation, Exception e) {
        log("ERROR " + operation + ": " + e.getMessage() + "\n" + Log.getStackTraceString(e));
    }

    private void clearConsole() {
        consoleBuffer.setLength(0);
        binding.tvConsoleLog.setText("");
    }
}
