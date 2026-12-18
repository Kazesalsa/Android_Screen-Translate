package com.dack.screentranslate.feature_anki.ui.card_manage;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import com.dack.screentranslate.R;
import com.dack.screentranslate.common.model.Card;
import com.dack.screentranslate.common.model.Deck;
import com.dack.screentranslate.common.model.Note;
import com.dack.screentranslate.common.model.enums.CardType;
import com.dack.screentranslate.common.utils.DataCallback;
import com.dack.screentranslate.feature_anki.AnkiBackendFacade;
import com.dack.screentranslate.feature_anki.ui.AnkiDataBridge;
import com.dack.screentranslate.feature_dictionary.DictionaryModule;
import com.dack.screentranslate.feature_dictionary.data.repository.VocabRepository;
import com.dack.screentranslate.feature_dictionary.viewmodel.ResultCallback;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.Timestamp;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

public final class AnkiNoteEditorDialog {

    private AnkiNoteEditorDialog() {
    }

    public static void showCreate(@NonNull Context context,
                                  @NonNull List<Deck> decks,
                                  @Nullable String preselectedDeckId,
                                  @Nullable Runnable onSaved) {
        if (decks.isEmpty()) {
            Toast.makeText(context, "Vui lòng tạo ít nhất một bộ thẻ trước.", Toast.LENGTH_SHORT).show();
            return;
        }
        showInternal(context, decks, preselectedDeckId, null, onSaved);
    }

    public static void showEdit(@NonNull Context context,
                                @NonNull Note editingNote,
                                @Nullable Runnable onSaved) {
        showInternal(context, new ArrayList<>(), editingNote.getDeckId(), editingNote, onSaved);
    }

    private static void showInternal(@NonNull Context context,
                                     @NonNull List<Deck> decks,
                                     @Nullable String preselectedDeckId,
                                     @Nullable Note editingNote,
                                     @Nullable Runnable onSaved) {
        View view = LayoutInflater.from(context).inflate(R.layout.anki_dialog_note, null);

        View layoutDeckSection = view.findViewById(R.id.layoutNoteDeckSection);
        Spinner spinnerDeck = view.findViewById(R.id.spinnerNoteDialogDeck);

        TextInputLayout tilWord = view.findViewById(R.id.tilNoteWord);
        TextInputEditText etWord = view.findViewById(R.id.etNoteWord);
        TextInputEditText etPhonetic = view.findViewById(R.id.etNotePhonetic);
        TextInputEditText etPos = view.findViewById(R.id.etNotePartOfSpeech);
        TextInputLayout tilMeaning = view.findViewById(R.id.tilNoteMeaning);
        TextInputEditText etMeaning = view.findViewById(R.id.etNoteMeaning);
        TextInputEditText etExample = view.findViewById(R.id.etNoteExample);
        TextInputEditText etExampleMeaning = view.findViewById(R.id.etNoteExampleMeaning);

        TextView tvToggleMedia = view.findViewById(R.id.tvToggleMediaFields);
        View layoutMedia = view.findViewById(R.id.layoutNoteMediaFields);
        TextInputEditText etAudioUrl = view.findViewById(R.id.etNoteAudioUrl);
        TextInputEditText etImageUrl = view.findViewById(R.id.etNoteImageUrl);

        View layoutCardTypes = view.findViewById(R.id.layoutNoteCardTypes);
        CheckBox cbFrontToBack = view.findViewById(R.id.cbCardTypeFrontToBack);
        CheckBox cbBackToFront = view.findViewById(R.id.cbCardTypeBackToFront);
        CheckBox cbListening = view.findViewById(R.id.cbCardTypeListening);
        TextView tvCardTypeError = view.findViewById(R.id.tvCardTypeError);

        boolean isEdit = editingNote != null;

        tvToggleMedia.setOnClickListener(v -> {
            boolean show = layoutMedia.getVisibility() != View.VISIBLE;
            layoutMedia.setVisibility(show ? View.VISIBLE : View.GONE);
            tvToggleMedia.setText(show
                    ? "− Ẩn đường dẫn âm thanh / hình ảnh"
                    : "+ Thêm đường dẫn âm thanh / hình ảnh");
        });

        List<String> deckIds = new ArrayList<>();
        if (isEdit) {
            layoutDeckSection.setVisibility(View.GONE);
            layoutCardTypes.setVisibility(View.GONE);

            etWord.setText(editingNote.getWord());
            etPhonetic.setText(editingNote.getPhonetic());
            etPos.setText(editingNote.getPartOfSpeech());
            etMeaning.setText(editingNote.getMeaning());
            etExample.setText(editingNote.getExampleSentence());
            etExampleMeaning.setText(editingNote.getExampleMeaning());
            etAudioUrl.setText(editingNote.getAudioUrl());
            etImageUrl.setText(editingNote.getImageUrl());

            boolean hasMedia = (editingNote.getAudioUrl() != null && !editingNote.getAudioUrl().trim().isEmpty())
                    || (editingNote.getImageUrl() != null && !editingNote.getImageUrl().trim().isEmpty());
            if (hasMedia) {
                layoutMedia.setVisibility(View.VISIBLE);
                tvToggleMedia.setText("− Ẩn đường dẫn âm thanh / hình ảnh");
            }
        } else {
            layoutDeckSection.setVisibility(View.VISIBLE);
            layoutCardTypes.setVisibility(View.VISIBLE);

            List<String> deckLabels = new ArrayList<>();
            int selectedIdx = 0;
            for (Deck d : decks) {
                if (d == null || d.getId() == null) {
                    continue;
                }
                deckLabels.add(d.getName());
                deckIds.add(d.getId());
                if (preselectedDeckId != null && preselectedDeckId.equals(d.getId())) {
                    selectedIdx = deckIds.size() - 1;
                }
            }
            ArrayAdapter<String> deckAdapter = new ArrayAdapter<>(
                    context, android.R.layout.simple_spinner_dropdown_item, deckLabels);
            spinnerDeck.setAdapter(deckAdapter);
            if (!deckIds.isEmpty()) {
                spinnerDeck.setSelection(selectedIdx, false);
            }
        }

        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(context)
                .setTitle(isEdit ? "Sửa từ vựng" : "Thêm từ mới")
                .setView(view)
                .setPositiveButton(R.string.common_save, null)
                .setNegativeButton(R.string.common_cancel, null);

        if (!isEdit) {
            builder.setNeutralButton("Lưu & thêm tiếp", null);
        }

        AlertDialog dialog = builder.create();
        dialog.setOnShowListener(d -> {
            Button btnSave = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            Button btnSaveAndAddMore = dialog.getButton(AlertDialog.BUTTON_NEUTRAL);

            View.OnClickListener saveHandler = clickedBtn -> {
                boolean keepOpenForNext = !isEdit && clickedBtn == btnSaveAndAddMore;

                String word = textOf(etWord);
                String meaning = textOf(etMeaning);
                String phonetic = nullableTextOf(etPhonetic);
                String partOfSpeech = nullableTextOf(etPos);
                String example = nullableTextOf(etExample);
                String exampleMeaning = nullableTextOf(etExampleMeaning);
                String audioUrl = nullableTextOf(etAudioUrl);
                String imageUrl = nullableTextOf(etImageUrl);

                boolean valid = true;
                if (word.isEmpty()) {
                    tilWord.setError("Từ vựng không được để trống");
                    valid = false;
                } else {
                    tilWord.setError(null);
                }

                if (meaning.isEmpty()) {
                    tilMeaning.setError("Nghĩa không được để trống");
                    valid = false;
                } else {
                    tilMeaning.setError(null);
                }

                List<CardType> selectedTypes = new ArrayList<>();
                if (!isEdit) {
                    if (cbFrontToBack.isChecked()) {
                        selectedTypes.add(CardType.FRONT_TO_BACK);
                    }
                    if (cbBackToFront.isChecked()) {
                        selectedTypes.add(CardType.BACK_TO_FRONT);
                    }
                    if (cbListening.isChecked()) {
                        selectedTypes.add(CardType.LISTENING);
                    }
                    if (selectedTypes.isEmpty()) {
                        tvCardTypeError.setVisibility(View.VISIBLE);
                        valid = false;
                    } else {
                        tvCardTypeError.setVisibility(View.GONE);
                    }
                }

                if (!valid) {
                    return;
                }

                setButtonsEnabled(false, btnSave, btnSaveAndAddMore);

                if (isEdit) {
                    Note updated = new Note(
                            editingNote.getId(),
                            editingNote.getDeckId(),
                            word,
                            phonetic,
                            partOfSpeech,
                            meaning,
                            example,
                            exampleMeaning,
                            audioUrl,
                            imageUrl,
                            editingNote.getCreatedAt(),
                            Timestamp.now()
                    );
                    try {
                        AnkiBackendFacade.getInstance().updateNote(updated, new DataCallback<Void>() {
                            @Override
                            public void onSuccess(Void result) {
                                AnkiDataBridge.syncNoteUpsertLocal(context, updated);
                                dialog.dismiss();
                                Toast.makeText(context, "Đã cập nhật \"" + word + "\".", Toast.LENGTH_SHORT).show();
                                if (onSaved != null) {
                                    onSaved.run();
                                }
                            }

                            @Override
                            public void onError(Exception e) {
                                updateNoteOfflineFallback(context, updated, dialog, btnSave, onSaved);
                            }
                        });
                    } catch (Exception e) {
                        updateNoteOfflineFallback(context, updated, dialog, btnSave, onSaved);
                    }
                } else {
                    int pos = spinnerDeck.getSelectedItemPosition();
                    String targetDeckId = (pos >= 0 && pos < deckIds.size()) ? deckIds.get(pos) : deckIds.get(0);
                    Timestamp now = Timestamp.now();
                    Note newNote = new Note(
                            null,
                            targetDeckId,
                            word,
                            phonetic,
                            partOfSpeech,
                            meaning,
                            example,
                            exampleMeaning,
                            audioUrl,
                            imageUrl,
                            now,
                            now
                    );

                    Runnable handleCreatedSuccess = () -> {
                        AnkiDataBridge.setLastStudyDeckId(context, targetDeckId);
                        Toast.makeText(context,
                                "Đã thêm \"" + word + "\" (" + selectedTypes.size() + " thẻ).",
                                Toast.LENGTH_SHORT).show();
                        if (onSaved != null) {
                            onSaved.run();
                        }
                        if (keepOpenForNext) {
                            etWord.setText("");
                            etPhonetic.setText("");
                            etPos.setText("");
                            etMeaning.setText("");
                            etExample.setText("");
                            etExampleMeaning.setText("");
                            etAudioUrl.setText("");
                            etImageUrl.setText("");
                            etWord.requestFocus();
                            setButtonsEnabled(true, btnSave, btnSaveAndAddMore);
                        } else {
                            dialog.dismiss();
                        }
                    };

                    try {
                        AnkiBackendFacade.getInstance().createNoteWithCards(
                                newNote,
                                selectedTypes,
                                new DataCallback<Note>() {
                                    @Override
                                    public void onSuccess(Note created) {
                                        if (created != null && created.getId() != null) {
                                            AnkiBackendFacade.getInstance().getCardsByNote(
                                                    created.getId(),
                                                    new DataCallback<List<Card>>() {
                                                        @Override
                                                        public void onSuccess(List<Card> cards) {
                                                            AnkiDataBridge.syncNoteWithCardsLocal(context, created, cards);
                                                        }

                                                        @Override
                                                        public void onError(Exception e) {
                                                            AnkiDataBridge.syncNoteUpsertLocal(context, created);
                                                        }
                                                    }
                                            );
                                        }
                                        handleCreatedSuccess.run();
                                    }

                                    @Override
                                    public void onError(Exception e) {
                                        createNoteOfflineFallback(
                                                context, newNote, selectedTypes,
                                                handleCreatedSuccess, btnSave, btnSaveAndAddMore
                                        );
                                    }
                                }
                        );
                    } catch (Exception e) {
                        createNoteOfflineFallback(
                                context, newNote, selectedTypes,
                                handleCreatedSuccess, btnSave, btnSaveAndAddMore
                        );
                    }
                }
            };

            btnSave.setOnClickListener(saveHandler);
            if (btnSaveAndAddMore != null) {
                btnSaveAndAddMore.setOnClickListener(saveHandler);
            }
        });

        dialog.show();
    }

    private static void createNoteOfflineFallback(@NonNull Context context,
                                                  @NonNull Note note,
                                                  @NonNull List<CardType> selectedTypes,
                                                  @NonNull Runnable onSuccess,
                                                  @Nullable Button btnSave,
                                                  @Nullable Button btnNeutral) {
        Set<CardType> typeSet = EnumSet.copyOf(selectedTypes);
        VocabRepository.NoteCreateInput input = new VocabRepository.NoteCreateInput.Builder(
                note.getWord(),
                note.getMeaning()
        )
                .deckId(note.getDeckId())
                .phonetic(note.getPhonetic())
                .partOfSpeech(note.getPartOfSpeech())
                .exampleSentence(note.getExampleSentence())
                .exampleMeaning(note.getExampleMeaning())
                .audioUrl(note.getAudioUrl())
                .imageUrl(note.getImageUrl())
                .cardTypes(typeSet)
                .build();

        DictionaryModule.getInstance(context).getVocabRepository()
                .addNoteWithCards(input, new ResultCallback<Note>() {
                    @Override
                    public void onSuccess(@Nullable Note data) {
                        onSuccess.run();
                    }

                    @Override
                    public void onError(@NonNull Exception e) {
                        setButtonsEnabled(true, btnSave, btnNeutral);
                        Toast.makeText(context,
                                e.getMessage() != null ? e.getMessage() : "Không thể lưu từ mới.",
                                Toast.LENGTH_SHORT).show();
                    }
                });
    }

    private static void updateNoteOfflineFallback(@NonNull Context context,
                                                  @NonNull Note updated,
                                                  @NonNull AlertDialog dialog,
                                                  @Nullable Button btnSave,
                                                  @Nullable Runnable onSaved) {
        VocabRepository.NoteUpdateInput input = new VocabRepository.NoteUpdateInput.Builder(
                updated.getId(),
                updated.getWord(),
                updated.getMeaning()
        )
                .phonetic(updated.getPhonetic())
                .partOfSpeech(updated.getPartOfSpeech())
                .exampleSentence(updated.getExampleSentence())
                .exampleMeaning(updated.getExampleMeaning())
                .audioUrl(updated.getAudioUrl())
                .imageUrl(updated.getImageUrl())
                .build();

        DictionaryModule.getInstance(context).getVocabRepository()
                .updateNote(input, new ResultCallback<Note>() {
                    @Override
                    public void onSuccess(@Nullable Note data) {
                        dialog.dismiss();
                        Toast.makeText(context, "Đã cập nhật \"" + updated.getWord() + "\".", Toast.LENGTH_SHORT).show();
                        if (onSaved != null) {
                            onSaved.run();
                        }
                    }

                    @Override
                    public void onError(@NonNull Exception e) {
                        setButtonsEnabled(true, btnSave, null);
                        Toast.makeText(context,
                                e.getMessage() != null ? e.getMessage() : "Không thể cập nhật từ.",
                                Toast.LENGTH_SHORT).show();
                    }
                });
    }

    private static void setButtonsEnabled(boolean enabled, @Nullable Button... buttons) {
        if (buttons == null) {
            return;
        }
        for (Button b : buttons) {
            if (b != null) {
                b.setEnabled(enabled);
            }
        }
    }

    @NonNull
    private static String textOf(@NonNull TextInputEditText et) {
        return et.getText() != null ? et.getText().toString().trim() : "";
    }

    @Nullable
    private static String nullableTextOf(@NonNull TextInputEditText et) {
        String s = textOf(et);
        return s.isEmpty() ? null : s;
    }
}
