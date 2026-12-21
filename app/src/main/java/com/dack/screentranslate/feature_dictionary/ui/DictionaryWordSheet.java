package com.dack.screentranslate.feature_dictionary.ui;

import android.content.Context;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.dack.screentranslate.R;
import com.dack.screentranslate.common.contract.VocabSaveContract;
import com.dack.screentranslate.common.utils.AudioPlaybackHelper;
import com.dack.screentranslate.common.utils.PrefsManager;
import com.dack.screentranslate.feature_anki.garden.StudyGardenManager;
import com.dack.screentranslate.feature_dictionary.DictionaryModule;
import com.dack.screentranslate.feature_dictionary.data.local.RecentDictionarySearches;
import com.dack.screentranslate.feature_dictionary.data.local.model.DeckWithNoteCount;
import com.dack.screentranslate.feature_dictionary.data.remote.DictionaryEntryDto;
import com.dack.screentranslate.feature_dictionary.data.repository.VocabRepository;
import com.dack.screentranslate.feature_dictionary.domain.lookup.LookupResponse;
import com.dack.screentranslate.feature_dictionary.domain.tokenizer.WordTokenizer;
import com.dack.screentranslate.feature_dictionary.quicksave.QuickSaveController;
import com.dack.screentranslate.feature_dictionary.viewmodel.ResultCallback;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.textfield.TextInputEditText;

import java.util.ArrayList;
import java.util.List;

/** Một form dùng chung cho tra cứu và thêm từ vựng thủ công. */
public final class DictionaryWordSheet extends BottomSheetDialog {

    public interface WordAction {
        void accept(@NonNull String value);
    }

    public interface SavedAction {
        void accept(@NonNull VocabSaveContract.SaveResult result, @NonNull String message);
    }

    private final Context appContext;
    private final QuickSaveController controller;
    private final PrefsManager prefs;
    private final AudioPlaybackHelper audioPlayer = new AudioPlaybackHelper();
    private final SavedAction onSaved;
    private final WordAction onOpenWord;
    @Nullable
    private String contextSentence;
    private final TextInputEditText word;
    private final TextInputEditText meaning;
    private final TextInputEditText phonetic;
    private final TextInputEditText pos;
    private final TextInputEditText example;
    private final TextInputEditText exampleMeaning;
    private final MaterialButton deckButton;
    private final MaterialButton existingButton;
    private final TextView title;
    private final TextView message;
    private final TextView meta;
    private final View progress;
    private final View close;
    private final View speak;
    private final MaterialButton lookup;
    private final MaterialButton save;
    private final MaterialButton explore;
    private final List<String> deckIds = new ArrayList<>();
    private final List<String> deckNames = new ArrayList<>();
    private int selectedDeckIndex;
    private boolean deckExplicitlyChosen;
    @Nullable private LookupResponse response;
    @Nullable private AlertDialog definitionDialog;
    private boolean applyingLookup;
    private boolean saving;
    private boolean lookingUp;

    public DictionaryWordSheet(@NonNull Context context, @NonNull List<DeckWithNoteCount> decks,
                               @Nullable String selectedDeckId, @NonNull String initialWord,
                               @NonNull WordAction onSpeak, @NonNull SavedAction onSaved,
                               @NonNull WordAction onOpenWord) {
        this(context, decks, selectedDeckId, initialWord, null, onSpeak, onSaved, onOpenWord);
    }

    public DictionaryWordSheet(@NonNull Context context, @NonNull List<DeckWithNoteCount> decks,
                               @Nullable String selectedDeckId, @NonNull String initialWord,
                               @Nullable String initialContextSentence,
                               @NonNull WordAction onSpeak, @NonNull SavedAction onSaved,
                               @NonNull WordAction onOpenWord) {
        super(context);
        appContext = context.getApplicationContext();
        controller = DictionaryModule.getInstance(context).createQuickSaveController();
        prefs = PrefsManager.getInstance(context);
        this.contextSentence = initialContextSentence != null && !initialContextSentence.trim().isEmpty()
                ? initialContextSentence.trim()
                : null;
        this.onSaved = onSaved;
        this.onOpenWord = onOpenWord;

        View content = LayoutInflater.from(getContext()).inflate(R.layout.dict_sheet_word, null);
        setContentView(content);
        if (getWindow() != null) {
            getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                    | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        }

        word = content.findViewById(R.id.etDictSheetWord);
        meaning = content.findViewById(R.id.etDictSheetMeaning);
        phonetic = content.findViewById(R.id.etDictSheetPhonetic);
        pos = content.findViewById(R.id.etDictSheetPos);
        example = content.findViewById(R.id.etDictSheetExample);
        exampleMeaning = content.findViewById(R.id.etDictSheetExampleMeaning);
        deckButton = content.findViewById(R.id.btnDictSheetDeck);
        existingButton = content.findViewById(R.id.btnDictSheetExisting);
        title = content.findViewById(R.id.tvDictSheetTitle);
        message = content.findViewById(R.id.tvDictSheetMessage);
        meta = content.findViewById(R.id.tvDictSheetMeta);
        progress = content.findViewById(R.id.progressDictSheet);
        close = content.findViewById(R.id.btnDictSheetClose);
        speak = content.findViewById(R.id.btnDictSheetSpeak);
        lookup = content.findViewById(R.id.btnDictSheetLookup);
        save = content.findViewById(R.id.btnDictSheetSave);
        explore = content.findViewById(R.id.btnDictExplore);
        MaterialButton detailsButton = content.findViewById(R.id.btnDictSheetDetails);
        View details = content.findViewById(R.id.layoutDictSheetDetails);
        detailsButton.setOnClickListener(v -> {
            boolean expand = details.getVisibility() != View.VISIBLE;
            details.setVisibility(expand ? View.VISIBLE : View.GONE);
            detailsButton.setText(expand ? R.string.dict_hide_details : R.string.dict_more_details);
        });
        configureDecks(decks, selectedDeckId);
        deckButton.setOnClickListener(v -> chooseDeck());
        existingButton.setOnClickListener(v -> {
            if (response != null && response.getExistingNoteId() != null) {
                String noteId = response.getExistingNoteId();
                dismiss();
                onOpenWord.accept(noteId);
            }
        });
        word.setText(initialWord);
        word.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void afterTextChanged(Editable s) {}
            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                word.setError(null);
                if (applyingLookup) {
                    return;
                }
                DictionaryWordSheet.this.contextSentence = null;
                controller.cancelPendingLookup();
                if (response != null) {
                    if (textOf(meaning).equals(response.getBestDisplayMeaning())) {
                        meaning.setText("");
                    }
                    response = null;
                    phonetic.setText("");
                    pos.setText("");
                    example.setText("");
                    exampleMeaning.setText("");
                    renderMeta();
                }
                renderExplore();
                existingButton.setVisibility(View.GONE);
                setLookingUp(false);
                showMessage(null);
            }
        });
        meaning.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                meaning.setError(null);
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        word.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                lookupWord();
                return true;
            }
            return false;
        });
        close.setOnClickListener(v -> dismiss());
        lookup.setOnClickListener(v -> lookupWord());
        explore.setOnClickListener(v -> {
            if (response != null && definitionDialog == null && !lookingUp && !saving) {
                hideKeyboard();
                definitionDialog = DictionaryDefinitionDialog.show(getContext(), response,
                        this::selectMeaning, this::lookupRelated);
                definitionDialog.setOnDismissListener(dialog -> definitionDialog = null);
            }
        });
        speak.setOnClickListener(v -> {
            String value = textOf(word);
            if (value.isEmpty()) {
                word.setError(getContext().getString(R.string.dict_word_required));
                word.requestFocus();
            } else {
                String audioUrl = response != null ? response.getAudioUrl() : null;
                audioPlayer.playUrlWithFallback(audioUrl, () -> onSpeak.accept(value));
            }
        });
        save.setOnClickListener(v -> saveWord());
        content.requestFocus();
    }

    public void show(boolean autoLookup) {
        title.setText(autoLookup ? R.string.dict_sheet_title : R.string.dict_btn_add_vocab);
        super.show();
        getBehavior().setSkipCollapsed(true);
        getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        if (autoLookup) {
            lookupWord();
        }
    }

    public void showWithLookup(@NonNull LookupResponse preloaded) {
        title.setText(R.string.dict_sheet_title);
        super.show();
        getBehavior().setSkipCollapsed(true);
        getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        applyLookup(preloaded);
        if (preloaded.isAlreadySaved()) {
            showMessage(getContext().getString(R.string.dict_lookup_already_saved));
        }
    }

    private void configureDecks(List<DeckWithNoteCount> decks, @Nullable String selectedDeckId) {
        deckExplicitlyChosen = selectedDeckId != null;
        String defaultId = null;
        for (DeckWithNoteCount item : decks) {
            if (item.getDeck() == null) {
                continue;
            }
            deckNames.add(item.getDeck().getName());
            deckIds.add(item.getDeck().getId());
            if (VocabRepository.DEFAULT_DECK_NAME.equals(item.getDeck().getName())) {
                defaultId = item.getDeck().getId();
            }
        }
        if (defaultId == null) {
            deckNames.add(0, getContext().getString(R.string.dict_default_deck));
            deckIds.add(0, null);
        }
        int selected = deckIds.indexOf(selectedDeckId != null ? selectedDeckId : defaultId);
        selectDeck(Math.max(0, selected));
    }

    private void selectDeck(int index) {
        selectedDeckIndex = index;
        deckButton.setText(deckNames.get(index));
        deckButton.setContentDescription(getContext().getString(R.string.dict_deck_selection, deckNames.get(index)));
    }

    private void chooseDeck() {
        new MaterialAlertDialogBuilder(getContext())
                .setTitle(R.string.dict_filter_title)
                .setSingleChoiceItems(deckNames.toArray(new String[0]), selectedDeckIndex, (dialog, which) -> {
                    deckExplicitlyChosen = true;
                    selectDeck(which);
                    dialog.dismiss();
                })
                .setNegativeButton(R.string.common_cancel, null)
                .show();
    }

    private void lookupWord() {
        String query = textOf(word);
        if (query.isEmpty()) {
            word.setError(getContext().getString(R.string.dict_word_required));
            word.requestFocus();
            return;
        }
        if (!WordTokenizer.isValidLookupWord(query)) {
            word.setError(getContext().getString(R.string.dict_invalid_lookup_word));
            word.requestFocus();
            return;
        }
        String source = prefs.getSourceLang();
        String target = prefs.getTargetLang();
        new RecentDictionarySearches(getContext(),
                DictionaryModule.getInstance(getContext()).getUserSessionProvider().getCurrentUserId(),
                source, target).record(query);
        hideKeyboard();
        word.clearFocus();
        setLookingUp(true);
        existingButton.setVisibility(View.GONE);
        showMessage(getContext().getString(R.string.dict_lookup_loading));
        String lookupContext = contextSentence;
        controller.lookup(query, lookupContext, source, target,
                new ResultCallback<LookupResponse>() {
                    @Override
                    public void onSuccess(@Nullable LookupResponse data) {
                        if (!isShowing()) {
                            return;
                        }
                        setLookingUp(false);
                        if (data == null || data.getBestDisplayMeaning() == null) {
                            showMessage(getContext().getString(R.string.dict_lookup_missing));
                            if (data == null) {
                                return;
                            }
                        } else {
                            showMessage(data.isAlreadySaved()
                                    ? getContext().getString(R.string.dict_lookup_already_saved)
                                    : null);
                        }
                        applyLookup(data);
                    }

                    @Override
                    public void onError(@NonNull Exception e) {
                        if (isShowing()) {
                            setLookingUp(false);
                            showMessage(getContext().getString(R.string.dict_lookup_missing));
                        }
                    }
                });
    }

    private void applyLookup(@NonNull LookupResponse data) {
        response = data;
        boolean alreadySaved = data.isAlreadySaved() && data.getExistingNoteId() != null;
        existingButton.setVisibility(alreadySaved ? View.VISIBLE : View.GONE);
        if (alreadySaved && !deckExplicitlyChosen && data.getExistingDeckId() != null) {
            int existingIndex = deckIds.indexOf(data.getExistingDeckId());
            if (existingIndex >= 0) {
                selectDeck(existingIndex);
            }
        }
        applyingLookup = true;
        word.setText(data.getMatchedWord());
        applyingLookup = false;
        if (data.getBestDisplayMeaning() != null) {
            meaning.setText(data.getBestDisplayMeaning());
        }
        phonetic.setText(data.getPhonetic());
        pos.setText(data.getPartOfSpeech());
        example.setText(data.getExampleSentence());
        exampleMeaning.setText(data.getExampleMeaning());
        renderMeta();
        renderExplore();
    }

    private void renderExplore() {
        int count = response == null ? 0 : response.getMeanings().size();
        explore.setVisibility(count == 0 ? View.GONE : View.VISIBLE);
        if (count > 0) {
            explore.setText(getContext().getString(R.string.dict_explore_count, count));
        }
    }

    private void selectMeaning(@NonNull DictionaryEntryDto.MeaningDto selected) {
        if (!isShowing() || saving || lookingUp || response == null) {
            return;
        }
        setLookingUp(true);
        showMessage(getContext().getString(R.string.dict_sense_loading));
        controller.translateMeaning(response, selected, new ResultCallback<LookupResponse>() {
            @Override
            public void onSuccess(@Nullable LookupResponse data) {
                if (!isShowing()) {
                    return;
                }
                setLookingUp(false);
                if (data != null) {
                    response = data;
                    meaning.setText(data.getBestDisplayMeaning());
                    pos.setText(data.getPartOfSpeech());
                    example.setText(data.getExampleSentence());
                    exampleMeaning.setText(data.getExampleMeaning());
                    renderMeta();
                    renderExplore();
                    showMessage(getContext().getString(data.isTranslationFound()
                            ? R.string.dict_sense_selected : R.string.dict_sense_fallback));
                } else {
                    showMessage(getContext().getString(R.string.dict_sense_error));
                }
            }

            @Override
            public void onError(@NonNull Exception e) {
                if (isShowing()) {
                    setLookingUp(false);
                    showMessage(getContext().getString(R.string.dict_sense_error));
                }
            }
        });
    }

    private void lookupRelated(@NonNull String related) {
        if (!isShowing() || response == null || saving || lookingUp) {
            return;
        }
        boolean edited = !textOf(meaning).equals(clean(response.getBestDisplayMeaning()))
                || !textOf(phonetic).equals(clean(response.getPhonetic()))
                || !textOf(pos).equals(clean(response.getPartOfSpeech()))
                || !textOf(example).equals(clean(response.getExampleSentence()))
                || !textOf(exampleMeaning).equals(clean(response.getExampleMeaning()));
        if (edited) {
            new MaterialAlertDialogBuilder(getContext())
                    .setTitle(getContext().getString(R.string.dict_related_replace_title, related))
                    .setMessage(R.string.dict_related_replace_message)
                    .setNegativeButton(R.string.common_cancel, null)
                    .setPositiveButton(R.string.dict_btn_quick_lookup, (d, w) -> replaceWord(related))
                    .show();
        } else {
            replaceWord(related);
        }
    }

    private void replaceWord(String related) {
        contextSentence = null;
        word.setText(related);
        meaning.setText("");
        phonetic.setText("");
        pos.setText("");
        example.setText("");
        exampleMeaning.setText("");
        lookupWord();
    }

    private void setLookingUp(boolean active) {
        lookingUp = active;
        progress.setVisibility(active ? View.VISIBLE : View.GONE);
        lookup.setEnabled(!active && !saving);
        for (View field : new View[]{meaning, phonetic, pos, example, exampleMeaning, explore, existingButton}) {
            field.setEnabled(!active && !saving);
        }
        save.setEnabled(!active && !saving);
    }

    private void renderMeta() {
        String text = formatMeta(textOf(phonetic), textOf(pos));
        meta.setText(text);
        meta.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void saveWord() {
        if (saving || lookingUp) {
            return;
        }
        String value = textOf(word);
        String definition = textOf(meaning);
        if (value.isEmpty()) {
            word.setError(getContext().getString(R.string.dict_word_required));
            word.requestFocus();
            return;
        }
        if (definition.isEmpty()) {
            meaning.setError(getContext().getString(R.string.dict_meaning_required));
            meaning.requestFocus();
            return;
        }
        String deckId = deckIds.get(selectedDeckIndex);
        VocabSaveContract.QuickSaveRequest request =
                new VocabSaveContract.QuickSaveRequest.Builder(value, definition)
                        .deckId(deckId)
                        .phonetic(textOf(phonetic))
                        .partOfSpeech(textOf(pos))
                        .exampleSentence(textOf(example))
                        .exampleMeaning(textOf(exampleMeaning))
                        .audioUrl(response != null ? response.getAudioUrl() : null)
                        .duplicatePolicy(VocabSaveContract.DuplicatePolicy.REJECT_WITH_EXISTING)
                        .build();
        submitSave(request);
    }

    private void submitSave(@NonNull VocabSaveContract.QuickSaveRequest request) {
        if (saving || lookingUp || !isShowing()) {
            return;
        }
        hideKeyboard();
        setSaving(true);
        showMessage(getContext().getString(R.string.dict_saving));
        controller.save(request, new VocabSaveContract.SaveCallback() {
            @Override
            public void onSuccess(@NonNull VocabSaveContract.SaveResult result) {
                int reward = 0;
                if (result.getStatus() == VocabSaveContract.SaveResult.Status.SAVED) {
                    reward = StudyGardenManager.getInstance(appContext).recordVocabSaved().getDropsAdded();
                }
                if (!isShowing()) {
                    return;
                }
                setSaving(false);
                if (result.getStatus() == VocabSaveContract.SaveResult.Status.DUPLICATE_FOUND) {
                    showMessage(getContext().getString(R.string.dict_duplicate_message));
                    new MaterialAlertDialogBuilder(getContext())
                            .setTitle(R.string.dict_duplicate_title)
                            .setMessage(R.string.dict_duplicate_message)
                            .setPositiveButton(R.string.dict_view_word, (d, w) -> {
                                dismiss();
                                onOpenWord.accept(result.getNoteId());
                            })
                            .setNeutralButton(R.string.dict_update_saved_word, (d, w) ->
                                    new MaterialAlertDialogBuilder(getContext())
                                            .setTitle(R.string.dict_update_saved_title)
                                            .setMessage(R.string.dict_update_saved_message)
                                            .setNegativeButton(R.string.common_cancel, null)
                                            .setPositiveButton(R.string.dict_update_saved_word, (confirm, button) ->
                                                    submitSave(request.toBuilder()
                                                            .duplicatePolicy(VocabSaveContract.DuplicatePolicy.UPDATE_EXISTING)
                                                            .build()))
                                            .show())
                            .setNegativeButton(R.string.common_cancel, null)
                            .show();
                    return;
                }
                String feedback = reward > 0
                        ? getContext().getString(R.string.dict_saved_reward, request.getWord(), reward)
                        : getContext().getString(result.getStatus() == VocabSaveContract.SaveResult.Status.UPDATED
                                ? R.string.dict_updated_feedback : R.string.dict_saved_feedback, request.getWord());
                dismiss();
                onSaved.accept(result, feedback);
            }

            @Override
            public void onError(@NonNull Exception e) {
                if (isShowing()) {
                    setSaving(false);
                    String error = getContext().getString(R.string.dict_save_error);
                    showMessage(error);
                    Snackbar.make(save, error, Snackbar.LENGTH_LONG).show();
                }
            }
        });
    }

    private void setSaving(boolean active) {
        saving = active;
        setCancelable(!active);
        setCanceledOnTouchOutside(!active);
        getBehavior().setDraggable(!active);
        for (View field : new View[]{word, meaning, phonetic, pos, example, exampleMeaning,
                deckButton, existingButton, close, speak, lookup, explore, save}) {
            field.setEnabled(!active);
        }
        save.setText(active ? R.string.dict_saving : R.string.dict_save_word);
    }

    private void showMessage(@Nullable String value) {
        message.setText(value);
        message.setVisibility(value == null || value.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void hideKeyboard() {
        WindowInsetsControllerCompat insets = ViewCompat.getWindowInsetsController(word);
        if (insets != null) {
            insets.hide(WindowInsetsCompat.Type.ime());
        }
    }

    @Override
    protected void onStop() {
        controller.cancelPendingLookup();
        audioPlayer.release();
        if (definitionDialog != null) {
            definitionDialog.dismiss();
            definitionDialog = null;
        }
        super.onStop();
    }

    @NonNull
    public static String formatMeta(@Nullable String phonetic, @Nullable String pos) {
        String pronunciation = phonetic != null ? phonetic.trim() : "";
        String part = pos != null ? pos.trim() : "";
        if (pronunciation.isEmpty()) {
            return part;
        }
        return part.isEmpty() ? pronunciation : pronunciation + " · " + part;
    }

    @NonNull
    private static String textOf(TextInputEditText field) {
        return field.getText() != null ? field.getText().toString().trim() : "";
    }

    @NonNull
    private static String clean(@Nullable String value) {
        return value != null ? value.trim() : "";
    }
}
