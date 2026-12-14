package com.dack.screentranslate.feature_anki.debug_sandbox;

import android.Manifest;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.widget.EditText;
import android.widget.ScrollView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.work.WorkInfo;
import androidx.work.WorkManager;

import com.dack.screentranslate.common.model.Card;
import com.dack.screentranslate.common.model.Deck;
import com.dack.screentranslate.common.model.Flag;
import com.dack.screentranslate.common.model.Note;
import com.dack.screentranslate.common.model.User;
import com.dack.screentranslate.common.model.enums.CardType;
import com.dack.screentranslate.common.model.enums.Difficulty;
import com.dack.screentranslate.common.utils.DataCallback;
import com.dack.screentranslate.databinding.ActivityAnkiSandboxBinding;
import com.dack.screentranslate.feature_anki.AnkiBackendFacade;
import com.dack.screentranslate.feature_anki.worker.StudyReminderWorker;
import com.google.firebase.Timestamp;

import org.json.JSONException;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Date;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class AnkiSandboxActivity extends AppCompatActivity {

    private static final int REQUEST_POST_NOTIFICATIONS = 5001;

    private ActivityAnkiSandboxBinding binding;
    private AnkiBackendFacade ankiFacade;

    private final Map<String, Boolean> cardSuspendStates = new HashMap<>();
    private final Map<String, Note> studyNotesById = new HashMap<>();
    private final Deque<Card> studyQueue = new ArrayDeque<>();
    private boolean studyActionInFlight = false;
    private final StringBuilder consoleBuffer = new StringBuilder();
    private final SimpleDateFormat timeFormat = new SimpleDateFormat("HH:mm:ss.SSS", Locale.getDefault());
    private final SimpleDateFormat dateTimeFormat = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault());

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityAnkiSandboxBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        ankiFacade = AnkiBackendFacade.getInstance();

        setupListeners();
        renderCurrentStudyCard();
        log("Anki Sandbox initialized via AnkiBackendFacade. Default test user: " + textOf(binding.etUserId));
    }

    @Override
    public void onRequestPermissionsResult(int requestCode,
                                           @NonNull String[] permissions,
                                           @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_POST_NOTIFICATIONS) {
            boolean granted = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
            log("POST_NOTIFICATIONS permission " + (granted ? "GRANTED" : "DENIED") + ". Enqueueing reminder worker...");
            enqueueImmediateReminderWorker();
        }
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

        binding.btnCreateNoteWithCards.setOnClickListener(v -> handleCreateNoteWithCards());
        binding.btnListNotesInDeck.setOnClickListener(v -> handleListNotesInDeck());
        binding.btnUpdateNote.setOnClickListener(v -> handleUpdateNote());
        binding.btnDeleteNoteCascade.setOnClickListener(v -> handleDeleteNoteCascade());
        binding.btnListCardsInDeck.setOnClickListener(v -> handleListCardsInDeck());
        binding.btnListCardsByNote.setOnClickListener(v -> handleListCardsByNote());
        binding.btnAssignFlagToCard.setOnClickListener(v -> handleAssignFlagToCard());
        binding.btnRemoveFlagFromCard.setOnClickListener(v -> handleRemoveFlagFromCard());
        binding.btnToggleSuspendCard.setOnClickListener(v -> handleToggleSuspendCard());

        binding.btnLoadStudyQueue.setOnClickListener(v -> handleLoadStudyQueue());
        binding.btnStudyAgain.setOnClickListener(v -> handleSubmitDifficulty(Difficulty.AGAIN, 0));
        binding.btnStudyHard.setOnClickListener(v -> handleSubmitDifficulty(Difficulty.HARD, 1));
        binding.btnStudyMedium.setOnClickListener(v -> handleSubmitDifficulty(Difficulty.MEDIUM, 3));
        binding.btnStudyEasy.setOnClickListener(v -> handleSubmitDifficulty(Difficulty.EASY, 5));
        binding.btnStudyCorrect.setOnClickListener(v -> handleSubmitAnswer(true));
        binding.btnStudyWrong.setOnClickListener(v -> handleSubmitAnswer(false));

        binding.btnTriggerReminderNow.setOnClickListener(v -> handleTriggerReminderNow());
        binding.btnScheduleReminder.setOnClickListener(v -> handleSchedulePeriodicReminder());
        binding.btnCancelReminder.setOnClickListener(v -> handleCancelPeriodicReminder());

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
        ankiFacade.createUserWithDefaultFlags(user, new DataCallback<User>() {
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
        ankiFacade.getUserById(userId, new DataCallback<User>() {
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
        ankiFacade.getFlagsByUser(userId, new DataCallback<List<Flag>>() {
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
        ankiFacade.createFlag(flag, new DataCallback<Flag>() {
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
        ankiFacade.updateFlag(flag, new DataCallback<Void>() {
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
        ankiFacade.deleteFlag(flagId, new DataCallback<Void>() {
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
        ankiFacade.createDeck(deck, new DataCallback<Deck>() {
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
        ankiFacade.createDeck(subDeck, new DataCallback<Deck>() {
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
        ankiFacade.getDecksByUser(userId, new DataCallback<List<Deck>>() {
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
        ankiFacade.updateDeck(deck, new DataCallback<Void>() {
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
        ankiFacade.deleteDeck(deckId, new DataCallback<Void>() {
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

    private void handleCreateNoteWithCards() {
        String deckId = textOf(binding.etTargetDeckId);
        String word = textOf(binding.etNoteWord);
        String phonetic = textOf(binding.etNotePhonetic);
        String partOfSpeech = textOf(binding.etNotePartOfSpeech);
        String meaning = textOf(binding.etNoteMeaning);
        String exampleSentence = textOf(binding.etNoteExample);
        String exampleMeaning = textOf(binding.etNoteExampleMeaning);

        List<CardType> cardTypes = collectSelectedCardTypes();
        Timestamp now = Timestamp.now();
        Note note = new Note(
                null,
                deckId,
                word,
                phonetic.isEmpty() ? null : phonetic,
                partOfSpeech.isEmpty() ? null : partOfSpeech,
                meaning,
                exampleSentence.isEmpty() ? null : exampleSentence,
                exampleMeaning.isEmpty() ? null : exampleMeaning,
                null,
                null,
                now,
                now
        );

        log("Creating note '" + word + "' in deck [" + deckId + "] with cardTypes=" + cardTypes + "...");
        ankiFacade.createNoteWithCards(note, cardTypes, new DataCallback<Note>() {
            @Override
            public void onSuccess(Note created) {
                binding.etTargetNoteId.setText(created.getId());
                log("SUCCESS createNoteWithCards:\n" + formatNoteJson(created));
            }

            @Override
            public void onError(Exception e) {
                logError("createNoteWithCards", e);
            }
        });
    }

    private void handleListNotesInDeck() {
        String deckId = textOf(binding.etTargetDeckId);
        log("Listing notes in deck [" + deckId + "]...");
        ankiFacade.getNotesByDeck(deckId, new DataCallback<List<Note>>() {
            @Override
            public void onSuccess(List<Note> notes) {
                log("SUCCESS getNotesByDeck (" + notes.size() + "):");
                for (Note note : notes) {
                    log(formatNoteJson(note));
                }
                if (!notes.isEmpty() && textOf(binding.etTargetNoteId).isEmpty()) {
                    String firstId = notes.get(0).getId();
                    if (firstId != null) {
                        binding.etTargetNoteId.setText(firstId);
                    }
                }
            }

            @Override
            public void onError(Exception e) {
                logError("getNotesByDeck", e);
            }
        });
    }

    private void handleUpdateNote() {
        String noteId = textOf(binding.etTargetNoteId);
        String word = textOf(binding.etNoteWord);
        String phonetic = textOf(binding.etNotePhonetic);
        String partOfSpeech = textOf(binding.etNotePartOfSpeech);
        String meaning = textOf(binding.etNoteMeaning);
        String exampleSentence = textOf(binding.etNoteExample);
        String exampleMeaning = textOf(binding.etNoteExampleMeaning);

        Note note = new Note();
        note.setId(noteId);
        note.setWord(word);
        note.setPhonetic(phonetic.isEmpty() ? null : phonetic);
        note.setPartOfSpeech(partOfSpeech.isEmpty() ? null : partOfSpeech);
        note.setMeaning(meaning);
        note.setExampleSentence(exampleSentence.isEmpty() ? null : exampleSentence);
        note.setExampleMeaning(exampleMeaning.isEmpty() ? null : exampleMeaning);

        log("Updating note [" + noteId + "]...");
        ankiFacade.updateNote(note, new DataCallback<Void>() {
            @Override
            public void onSuccess(Void unused) {
                log("SUCCESS updateNote [" + noteId + "] -> word='" + word + "', meaning='" + meaning + "'");
            }

            @Override
            public void onError(Exception e) {
                logError("updateNote", e);
            }
        });
    }

    private void handleDeleteNoteCascade() {
        String noteId = textOf(binding.etTargetNoteId);
        log("Cascade deleting note [" + noteId + "] and all generated cards...");
        ankiFacade.deleteNoteCascade(noteId, new DataCallback<Void>() {
            @Override
            public void onSuccess(Void unused) {
                log("SUCCESS deleteNoteCascade [" + noteId + "] (note + associated cards deleted)");
                binding.etTargetNoteId.setText("");
            }

            @Override
            public void onError(Exception e) {
                logError("deleteNoteCascade", e);
            }
        });
    }

    private void handleListCardsInDeck() {
        String deckId = textOf(binding.etTargetDeckId);
        log("Listing all cards in deck [" + deckId + "]...");
        ankiFacade.getCardsByDeck(deckId, new DataCallback<List<Card>>() {
            @Override
            public void onSuccess(List<Card> cards) {
                logCardsList("getCardsByDeck", cards);
            }

            @Override
            public void onError(Exception e) {
                logError("getCardsByDeck", e);
            }
        });
    }

    private void handleListCardsByNote() {
        String noteId = textOf(binding.etTargetNoteId);
        log("Listing cards for note [" + noteId + "]...");
        ankiFacade.getCardsByNote(noteId, new DataCallback<List<Card>>() {
            @Override
            public void onSuccess(List<Card> cards) {
                logCardsList("getCardsByNote", cards);
            }

            @Override
            public void onError(Exception e) {
                logError("getCardsByNote", e);
            }
        });
    }

    private void handleAssignFlagToCard() {
        String cardId = textOf(binding.etTargetCardId);
        String flagId = textOf(binding.etTargetFlagId);
        if (flagId.isEmpty()) {
            log("ERROR assignFlagToCard: Set Target Flag ID first (list or create a Flag).");
            return;
        }
        log("Assigning flag [" + flagId + "] to card [" + cardId + "]...");
        ankiFacade.assignFlagToCard(cardId, flagId, new DataCallback<Void>() {
            @Override
            public void onSuccess(Void unused) {
                log("SUCCESS assignFlagToCard: card=" + cardId + ", flag_id=" + flagId);
            }

            @Override
            public void onError(Exception e) {
                logError("assignFlagToCard", e);
            }
        });
    }

    private void handleRemoveFlagFromCard() {
        String cardId = textOf(binding.etTargetCardId);
        log("Removing flag from card [" + cardId + "]...");
        ankiFacade.assignFlagToCard(cardId, null, new DataCallback<Void>() {
            @Override
            public void onSuccess(Void unused) {
                log("SUCCESS removeFlagFromCard: card=" + cardId + ", flag_id=null");
            }

            @Override
            public void onError(Exception e) {
                logError("removeFlagFromCard", e);
            }
        });
    }

    private void handleToggleSuspendCard() {
        String cardId = textOf(binding.etTargetCardId);
        boolean currentSuspended = Boolean.TRUE.equals(cardSuspendStates.get(cardId));
        boolean nextSuspended = !currentSuspended;
        log("Toggling suspend for card [" + cardId + "] -> is_suspended=" + nextSuspended + "...");
        ankiFacade.toggleSuspendCard(cardId, nextSuspended, new DataCallback<Void>() {
            @Override
            public void onSuccess(Void unused) {
                cardSuspendStates.put(cardId, nextSuspended);
                log("SUCCESS toggleSuspendCard: card=" + cardId + ", is_suspended=" + nextSuspended);
            }

            @Override
            public void onError(Exception e) {
                logError("toggleSuspendCard", e);
            }
        });
    }

    private void handleLoadStudyQueue() {
        String deckId = textOf(binding.etTargetDeckId);
        if (deckId.isEmpty()) {
            log("ERROR loadStudyQueue: Set Target Deck ID first.");
            return;
        }
        log("Loading study queue for deck [" + deckId + "]...");
        ankiFacade.getNotesByDeck(deckId, new DataCallback<List<Note>>() {
            @Override
            public void onSuccess(List<Note> notes) {
                studyNotesById.clear();
                for (Note note : notes) {
                    if (note.getId() != null) {
                        studyNotesById.put(note.getId(), note);
                    }
                }
                ankiFacade.getStudyQueue(
                        deckId,
                        User.DEFAULT_DAILY_NEW_LIMIT,
                        User.DEFAULT_DAILY_REVIEW_LIMIT,
                        new DataCallback<List<Card>>() {
                            @Override
                            public void onSuccess(List<Card> cards) {
                                studyQueue.clear();
                                studyQueue.addAll(cards);
                                log("SUCCESS loadStudyQueue: " + cards.size() + " due/new card(s) loaded.");
                                renderCurrentStudyCard();
                                Card top = studyQueue.peekFirst();
                                if (top != null) {
                                    log("Current top card:\n" + formatCardJson(top));
                                }
                            }

                            @Override
                            public void onError(Exception e) {
                                logError("getStudyQueue", e);
                            }
                        }
                );
            }

            @Override
            public void onError(Exception e) {
                logError("getNotesByDeck (study)", e);
            }
        });
    }

    private void handleSubmitDifficulty(Difficulty difficulty, int fixedDays) {
        if (studyActionInFlight) {
            return;
        }
        Card currentCard = studyQueue.peekFirst();
        if (currentCard == null) {
            log("Study queue is empty. Click 'Load Study Queue' first.");
            return;
        }
        studyActionInFlight = true;
        setStudyButtonsEnabled(false);

        log("Submitting difficulty=" + difficulty.name() + " (" + fixedDays + "d) for card [" + currentCard.getId() + "]...");
        ankiFacade.submitDifficultyReview(currentCard, difficulty, fixedDays, new DataCallback<Card>() {
            @Override
            public void onSuccess(Card updatedCard) {
                studyActionInFlight = false;
                studyQueue.pollFirst();
                boolean requeued = updatedCard.getDifficulty() == Difficulty.AGAIN && updatedCard.getInterval() == 0;
                if (requeued) {
                    studyQueue.addLast(updatedCard);
                }
                log("SUCCESS submitDifficultyReview [" + updatedCard.getId() + "] -> "
                        + "status=" + updatedCard.getStatus().name()
                        + ", difficulty=" + (updatedCard.getDifficulty() != null ? updatedCard.getDifficulty().name() : "null")
                        + ", interval=" + updatedCard.getInterval() + "d"
                        + ", dueDate=" + formatTimestamp(updatedCard.getDueDate())
                        + (requeued ? " (re-queued for relearning)" : ""));
                renderCurrentStudyCard();
            }

            @Override
            public void onError(Exception e) {
                studyActionInFlight = false;
                logError("submitDifficultyReview", e);
                renderCurrentStudyCard();
            }
        });
    }

    private void handleSubmitAnswer(boolean isCorrect) {
        if (studyActionInFlight) {
            return;
        }
        Card currentCard = studyQueue.peekFirst();
        if (currentCard == null) {
            log("Study queue is empty. Click 'Load Study Queue' first.");
            return;
        }
        studyActionInFlight = true;
        setStudyButtonsEnabled(false);

        log("Submitting answer=" + (isCorrect ? "CORRECT" : "WRONG") + " for card [" + currentCard.getId() + "]...");
        ankiFacade.submitAnswerReview(currentCard, isCorrect, new DataCallback<Card>() {
            @Override
            public void onSuccess(Card updatedCard) {
                studyActionInFlight = false;
                studyQueue.pollFirst();
                log("SUCCESS submitAnswerReview [" + updatedCard.getId() + "] -> "
                        + "status=" + updatedCard.getStatus().name()
                        + ", difficulty=" + (updatedCard.getDifficulty() != null ? updatedCard.getDifficulty().name() : "null")
                        + ", interval=" + updatedCard.getInterval() + "d"
                        + ", dueDate=" + formatTimestamp(updatedCard.getDueDate()));
                renderCurrentStudyCard();
            }

            @Override
            public void onError(Exception e) {
                studyActionInFlight = false;
                logError("submitAnswerReview", e);
                renderCurrentStudyCard();
            }
        });
    }

    private void handleTriggerReminderNow() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            log("Requesting POST_NOTIFICATIONS permission...");
            ActivityCompat.requestPermissions(
                    this,
                    new String[]{Manifest.permission.POST_NOTIFICATIONS},
                    REQUEST_POST_NOTIFICATIONS
            );
            return;
        }
        enqueueImmediateReminderWorker();
    }

    private void enqueueImmediateReminderWorker() {
        String userId = textOf(binding.etUserId);
        UUID workId = ankiFacade.triggerImmediateReminder(this, userId);
        log("Enqueued OneTimeWorkRequest for StudyReminderWorker (userId=" + userId + ", workId=" + workId + ")");

        WorkManager.getInstance(this)
                .getWorkInfoByIdLiveData(workId)
                .observe(this, workInfo -> {
                    if (workInfo == null) {
                        return;
                    }
                    WorkInfo.State state = workInfo.getState();
                    if (state == WorkInfo.State.SUCCEEDED) {
                        int dueCount = workInfo.getOutputData().getInt(StudyReminderWorker.KEY_DUE_COUNT, 0);
                        log("StudyReminderWorker SUCCEEDED -> due_count=" + dueCount
                                + (dueCount > 0 ? " (notification posted)" : " (no due cards, notification skipped)"));
                    } else if (state == WorkInfo.State.FAILED) {
                        log("StudyReminderWorker FAILED");
                    } else {
                        log("StudyReminderWorker state: " + state.name());
                    }
                });
    }

    private void handleSchedulePeriodicReminder() {
        String userId = textOf(binding.etUserId);
        UUID workId = ankiFacade.schedulePeriodicReminder(this, userId);
        log("Scheduled periodic StudyReminderWorker every 12h (userId=" + userId + ", workId=" + workId + ")");
    }

    private void handleCancelPeriodicReminder() {
        ankiFacade.cancelPeriodicReminder(this);
        log("Cancelled periodic StudyReminderWorker.");
    }

    private void renderCurrentStudyCard() {
        Card current = studyQueue.peekFirst();
        if (current == null) {
            binding.tvStudyCurrentCard.setText("Queue empty (0 remaining). Click 'Load Study Queue'.");
            setStudyButtonsEnabled(false);
            return;
        }
        Note note = studyNotesById.get(current.getNoteId());
        String word = note != null ? note.getWord() : "(unknown note: " + current.getNoteId() + ")";
        String meaning = note != null ? note.getMeaning() : "-";
        String difficultyText = current.getDifficulty() != null ? current.getDifficulty().name() : "null";

        String display = "Remaining: " + studyQueue.size()
                + "\nCard ID: " + current.getId()
                + "\nType: " + current.getCardType().name()
                + "\nWord: " + word
                + "\nMeaning: " + meaning
                + "\nStatus: " + current.getStatus().name()
                + " | Difficulty: " + difficultyText
                + "\nInterval: " + current.getInterval() + "d"
                + " | Due: " + formatTimestamp(current.getDueDate());
        binding.tvStudyCurrentCard.setText(display);
        setStudyButtonsEnabled(!studyActionInFlight);
    }

    private void setStudyButtonsEnabled(boolean enabled) {
        binding.btnStudyAgain.setEnabled(enabled);
        binding.btnStudyHard.setEnabled(enabled);
        binding.btnStudyMedium.setEnabled(enabled);
        binding.btnStudyEasy.setEnabled(enabled);
        binding.btnStudyCorrect.setEnabled(enabled);
        binding.btnStudyWrong.setEnabled(enabled);
    }

    private String formatTimestamp(@Nullable Timestamp timestamp) {
        return timestamp != null ? dateTimeFormat.format(timestamp.toDate()) : "null";
    }

    private void logCardsList(String operation, List<Card> cards) {
        log("SUCCESS " + operation + " (" + cards.size() + "):");
        for (Card card : cards) {
            if (card.getId() != null) {
                cardSuspendStates.put(card.getId(), card.isSuspended());
            }
            log(formatCardJson(card));
        }
        if (!cards.isEmpty() && textOf(binding.etTargetCardId).isEmpty()) {
            String firstId = cards.get(0).getId();
            if (firstId != null) {
                binding.etTargetCardId.setText(firstId);
            }
        }
    }

    private List<CardType> collectSelectedCardTypes() {
        List<CardType> types = new ArrayList<>();
        if (binding.cbFrontToBack.isChecked()) {
            types.add(CardType.FRONT_TO_BACK);
        }
        if (binding.cbBackToFront.isChecked()) {
            types.add(CardType.BACK_TO_FRONT);
        }
        if (binding.cbListening.isChecked()) {
            types.add(CardType.LISTENING);
        }
        return types;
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

    private String formatNoteJson(Note note) {
        JSONObject json = new JSONObject();
        try {
            json.put("id", note.getId());
            json.put("deck_id", note.getDeckId());
            json.put("word", note.getWord());
            json.put("phonetic", note.getPhonetic() != null ? note.getPhonetic() : JSONObject.NULL);
            json.put("part_of_speech", note.getPartOfSpeech() != null ? note.getPartOfSpeech() : JSONObject.NULL);
            json.put("meaning", note.getMeaning());
            json.put("example_sentence", note.getExampleSentence() != null ? note.getExampleSentence() : JSONObject.NULL);
            json.put("example_meaning", note.getExampleMeaning() != null ? note.getExampleMeaning() : JSONObject.NULL);
            json.put("updated_at", note.getUpdatedAt() != null ? note.getUpdatedAt().toDate().toString() : JSONObject.NULL);
            return json.toString(2);
        } catch (JSONException e) {
            return String.valueOf(note.getId());
        }
    }

    private String formatCardJson(Card card) {
        JSONObject json = new JSONObject();
        try {
            json.put("id", card.getId());
            json.put("note_id", card.getNoteId());
            json.put("deck_id", card.getDeckId());
            json.put("flag_id", card.getFlagId() != null ? card.getFlagId() : JSONObject.NULL);
            json.put("card_type", card.getCardType().name());
            json.put("status", card.getStatus().name());
            json.put("difficulty", card.getDifficulty() != null ? card.getDifficulty().name() : JSONObject.NULL);
            json.put("is_suspended", card.isSuspended());
            json.put("interval", card.getInterval());
            json.put("last_reviewed_at", card.getLastReviewedAt() != null ? card.getLastReviewedAt().toDate().toString() : JSONObject.NULL);
            json.put("due_date", card.getDueDate() != null ? card.getDueDate().toDate().toString() : JSONObject.NULL);
            return json.toString(2);
        } catch (JSONException e) {
            return String.valueOf(card.getId());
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
