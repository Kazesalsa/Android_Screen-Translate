package com.dack.screentranslate.feature_dictionary.ui;

import android.app.AlertDialog;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.Spinner;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;

import com.dack.screentranslate.R;
import com.dack.screentranslate.common.model.enums.CardType;
import com.dack.screentranslate.common.utils.PrefsManager;
import com.dack.screentranslate.common.utils.TtsLocaleHelper;
import com.dack.screentranslate.common.utils.WindowInsetsHelper;
import com.dack.screentranslate.feature_dictionary.DictionaryModule;
import com.dack.screentranslate.feature_dictionary.data.local.entity.CardEntity;
import com.dack.screentranslate.feature_dictionary.data.local.entity.NoteEntity;
import com.dack.screentranslate.feature_dictionary.data.local.model.DeckWithNoteCount;
import com.dack.screentranslate.feature_dictionary.data.local.model.NoteWithCards;
import com.dack.screentranslate.feature_dictionary.data.repository.VocabRepository;
import com.dack.screentranslate.feature_dictionary.viewmodel.VocabDetailViewModel;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.textfield.TextInputEditText;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Màn hình Chi tiết &amp; Chỉnh sửa từ vựng (TV3): sửa nội dung, đổi bộ thẻ,
 * bật/tắt chiều thẻ học Anki, tạm ẩn thẻ (Suspend), nghe TTS và xóa từ.
 */
public class VocabDetailActivity extends AppCompatActivity {

    public static final String EXTRA_NOTE_ID = "extra_note_id";

    private VocabDetailViewModel viewModel;

    private TextInputEditText etWord;
    private TextInputEditText etPhonetic;
    private TextInputEditText etPos;
    private TextInputEditText etMeaning;
    private TextInputEditText etExample;
    private TextInputEditText etExampleMeaning;
    private Spinner spinnerDeck;
    private CheckBox cbFrontToBack;
    private CheckBox cbBackToFront;
    private CheckBox cbListening;
    private MaterialSwitch switchSuspend;

    private final List<DeckWithNoteCount> decks = new ArrayList<>();
    @Nullable
    private NoteWithCards currentDetail;
    private String noteId = "";
    private boolean suppressUiCallbacks = false;
    private boolean pendingDeleteFinish = false;

    @Nullable
    private TextToSpeech textToSpeech;
    private boolean ttsReady = false;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.dict_activity_vocab_detail);
        WindowInsetsHelper.setupActivityEdgeToEdge(
                this,
                findViewById(R.id.topBarVocabDetail),
                findViewById(R.id.scrollVocabDetail)
        );

        noteId = getIntent().getStringExtra(EXTRA_NOTE_ID);
        if (noteId == null || noteId.trim().isEmpty()) {
            Toast.makeText(this, "Không tìm thấy mã từ vựng.", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        DictionaryModule module = DictionaryModule.getInstance(this);
        viewModel = new ViewModelProvider(this, module.getViewModelFactory())
                .get(VocabDetailViewModel.class);

        bindViews();
        bindEvents();
        initTts();
        observeViewModel();
        viewModel.loadNote(noteId);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (textToSpeech != null) {
            textToSpeech.stop();
            textToSpeech.shutdown();
            textToSpeech = null;
        }
    }

    private void bindViews() {
        etWord = findViewById(R.id.etDetailWord);
        etPhonetic = findViewById(R.id.etDetailPhonetic);
        etPos = findViewById(R.id.etDetailPos);
        etMeaning = findViewById(R.id.etDetailMeaning);
        etExample = findViewById(R.id.etDetailExample);
        etExampleMeaning = findViewById(R.id.etDetailExampleMeaning);
        spinnerDeck = findViewById(R.id.spinnerDetailDeck);
        cbFrontToBack = findViewById(R.id.cbCardFrontToBack);
        cbBackToFront = findViewById(R.id.cbCardBackToFront);
        cbListening = findViewById(R.id.cbCardListening);
        switchSuspend = findViewById(R.id.switchDetailSuspend);
    }

    private void bindEvents() {
        findViewById(R.id.btnDetailBack).setOnClickListener(v -> finish());
        findViewById(R.id.btnDetailSpeak).setOnClickListener(v -> speakCurrentWord());
        findViewById(R.id.btnDetailSave).setOnClickListener(v -> saveNoteEdits());
        findViewById(R.id.btnDetailDelete).setOnClickListener(v -> confirmDelete());

        cbFrontToBack.setOnCheckedChangeListener((b, checked) -> onCardTypeToggled(CardType.FRONT_TO_BACK, checked));
        cbBackToFront.setOnCheckedChangeListener((b, checked) -> onCardTypeToggled(CardType.BACK_TO_FRONT, checked));
        cbListening.setOnCheckedChangeListener((b, checked) -> onCardTypeToggled(CardType.LISTENING, checked));

        switchSuspend.setOnCheckedChangeListener((b, checked) -> {
            if (!suppressUiCallbacks) {
                viewModel.setSuspended(checked);
            }
        });

        spinnerDeck.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (suppressUiCallbacks || currentDetail == null || currentDetail.getNote() == null) {
                    return;
                }
                if (position >= 0 && position < decks.size() && decks.get(position).getDeck() != null) {
                    String targetDeckId = decks.get(position).getDeck().getId();
                    if (targetDeckId != null && !targetDeckId.equals(currentDetail.getNote().getDeckId())) {
                        viewModel.moveToDeck(targetDeckId);
                    }
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
                // No-op
            }
        });
    }

    private void initTts() {
        textToSpeech = new TextToSpeech(getApplicationContext(), status -> {
            if (status == TextToSpeech.SUCCESS) {
                ttsReady = true;
            }
        });
    }

    private void observeViewModel() {
        viewModel.getNoteDetail().observe(this, detail -> {
            if (detail == null || detail.getNote() == null) {
                return;
            }
            currentDetail = detail;
            renderDetail(detail);
        });

        viewModel.getAvailableDecks().observe(this, deckList -> {
            decks.clear();
            List<String> names = new ArrayList<>();
            if (deckList != null) {
                decks.addAll(deckList);
                for (DeckWithNoteCount item : deckList) {
                    names.add(item.getDeck() != null ? item.getDeck().getName() : "");
                }
            }
            suppressUiCallbacks = true;
            ArrayAdapter<String> deckAdapter = new ArrayAdapter<>(
                    this, R.layout.common_item_spinner_selected, names);
            deckAdapter.setDropDownViewResource(R.layout.common_item_spinner_dropdown);
            spinnerDeck.setAdapter(deckAdapter);
            syncSelectedDeckSpinner();
            suppressUiCallbacks = false;
        });

        viewModel.getSaveState().observe(this, state -> {
            if (state == null || state.isIdle() || state.isLoading()) {
                return;
            }
            if (state.isSuccess()) {
                Toast.makeText(this, "Đã lưu thay đổi từ vựng!", Toast.LENGTH_SHORT).show();
            } else if (state.isError()) {
                Toast.makeText(this, state.getErrorMessage(), Toast.LENGTH_SHORT).show();
            }
        });

        viewModel.getActionState().observe(this, state -> {
            if (state == null || state.isIdle() || state.isLoading()) {
                return;
            }
            if (state.isSuccess() && pendingDeleteFinish) {
                Toast.makeText(this, "Đã xóa từ vựng.", Toast.LENGTH_SHORT).show();
                finish();
            } else if (state.isError()) {
                pendingDeleteFinish = false;
                Toast.makeText(this, state.getErrorMessage(), Toast.LENGTH_SHORT).show();
                if (currentDetail != null) {
                    renderDetail(currentDetail);
                }
            }
        });
    }

    private void renderDetail(@NonNull NoteWithCards detail) {
        NoteEntity note = detail.getNote();
        suppressUiCallbacks = true;

        etWord.setText(note.getWord());
        etPhonetic.setText(note.getPhonetic());
        etPos.setText(note.getPartOfSpeech());
        etMeaning.setText(note.getMeaning());
        etExample.setText(note.getExampleSentence());
        etExampleMeaning.setText(note.getExampleMeaning());

        List<CardEntity> cards = detail.resolveActiveCards();
        Set<CardType> types = EnumSet.noneOf(CardType.class);
        boolean allSuspended = !cards.isEmpty();
        for (CardEntity card : cards) {
            CardType type = CardType.fromValue(card.getCardType());
            if (type != null) {
                types.add(type);
            }
            if (!card.isSuspended()) {
                allSuspended = false;
            }
        }

        cbFrontToBack.setChecked(types.contains(CardType.FRONT_TO_BACK));
        cbBackToFront.setChecked(types.contains(CardType.BACK_TO_FRONT));
        cbListening.setChecked(types.contains(CardType.LISTENING));
        switchSuspend.setChecked(allSuspended);

        syncSelectedDeckSpinner();
        suppressUiCallbacks = false;
    }

    private void syncSelectedDeckSpinner() {
        if (currentDetail == null || currentDetail.getNote() == null) {
            return;
        }
        String currentDeckId = currentDetail.getNote().getDeckId();
        for (int i = 0; i < decks.size(); i++) {
            if (decks.get(i).getDeck() != null && currentDeckId.equals(decks.get(i).getDeck().getId())) {
                spinnerDeck.setSelection(i, false);
                return;
            }
        }
    }

    private void saveNoteEdits() {
        String word = textOf(etWord);
        String meaning = textOf(etMeaning);
        if (word.isEmpty() || meaning.isEmpty()) {
            Toast.makeText(this, "Từ vựng và nghĩa không được để trống.", Toast.LENGTH_SHORT).show();
            return;
        }

        VocabRepository.NoteUpdateInput input = new VocabRepository.NoteUpdateInput.Builder(noteId, word, meaning)
                .phonetic(textOf(etPhonetic))
                .partOfSpeech(textOf(etPos))
                .exampleSentence(textOf(etExample))
                .exampleMeaning(textOf(etExampleMeaning))
                .build();
        viewModel.updateNote(input);
    }

    private void onCardTypeToggled(@NonNull CardType cardType, boolean checked) {
        if (suppressUiCallbacks) {
            return;
        }
        if (checked) {
            viewModel.addCardType(cardType);
        } else {
            viewModel.removeCardType(cardType);
        }
    }

    private void confirmDelete() {
        new MaterialAlertDialogBuilder(this)
                .setTitle("Xóa từ vựng này?")
                .setMessage("Toàn bộ thẻ Flashcard gắn với từ này cũng sẽ bị xóa.")
                .setPositiveButton(R.string.common_delete, (d, w) -> {
                    pendingDeleteFinish = true;
                    viewModel.deleteNote();
                })
                .setNegativeButton(R.string.common_cancel, null)
                .show();
    }

    private void speakCurrentWord() {
        String word = textOf(etWord);
        if (!word.isEmpty() && !TtsLocaleHelper.speak(
                textToSpeech, ttsReady, word, PrefsManager.getInstance(this).getSourceLang(), "detail_tts")) {
            Toast.makeText(this, "Trình phát âm đang khởi tạo…", Toast.LENGTH_SHORT).show();
        }
    }

    @NonNull
    private String textOf(@Nullable TextInputEditText editText) {
        if (editText == null || editText.getText() == null) {
            return "";
        }
        return editText.getText().toString().trim();
    }
}
