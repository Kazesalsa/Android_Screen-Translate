package com.dack.screentranslate.feature_dictionary.quicksave;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.dack.screentranslate.common.contract.VocabSaveContract;
import com.dack.screentranslate.common.model.Deck;
import com.dack.screentranslate.common.utils.AppExecutors;
import com.dack.screentranslate.feature_dictionary.data.repository.DictionaryLookupRepository;
import com.dack.screentranslate.feature_dictionary.data.repository.VocabRepository;
import com.dack.screentranslate.feature_dictionary.data.remote.DictionaryEntryDto;
import com.dack.screentranslate.feature_dictionary.domain.lookup.LookupResponse;
import com.dack.screentranslate.feature_dictionary.domain.tokenizer.WordToken;
import com.dack.screentranslate.feature_dictionary.domain.tokenizer.WordTokenizer;
import com.dack.screentranslate.feature_dictionary.viewmodel.ResultCallback;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Controller độc lập vòng đời (lifecycle-independent) phục vụ {@code QuickSaveWordDialogView}
 * chạy trong Overlay {@code ForegroundService} (không có {@code Activity}/{@code Fragment} lifecycle).
 * <p>
 * Sử dụng bộ đếm đơn điệu {@link AtomicLong} để hủy/bỏ qua mọi kết quả tra từ cũ (stale response)
 * khi người dùng chạm nhanh sang từ khác hoặc đóng hộp thoại tra cứu.
 */
public class QuickSaveController {

    @NonNull
    private final DictionaryLookupRepository lookupRepository;

    @NonNull
    private final VocabRepository vocabRepository;

    @NonNull
    private final VocabSaveContract vocabSaveContract;

    @NonNull
    private final AppExecutors executors;

    private final AtomicLong lookupSequence = new AtomicLong(0L);

    public QuickSaveController(@NonNull DictionaryLookupRepository lookupRepository,
                               @NonNull VocabRepository vocabRepository,
                               @NonNull VocabSaveContract vocabSaveContract,
                               @NonNull AppExecutors executors) {
        this.lookupRepository = Objects.requireNonNull(lookupRepository, "lookupRepository must not be null");
        this.vocabRepository = Objects.requireNonNull(vocabRepository, "vocabRepository must not be null");
        this.vocabSaveContract = Objects.requireNonNull(vocabSaveContract, "vocabSaveContract must not be null");
        this.executors = Objects.requireNonNull(executors, "executors must not be null");
    }

    /**
     * Tách một câu OCR thành danh sách {@link WordToken} sạch để hiển thị chip chạm từ trên Overlay.
     */
    @NonNull
    public List<WordToken> tokenize(@Nullable String sentence) {
        return WordTokenizer.tokenize(sentence);
    }

    /**
     * Tra cứu từ đơn không kèm câu ngữ cảnh (tự hủy phản hồi của yêu cầu tra trước đó nếu còn đang chạy).
     */
    public void lookup(@NonNull String word,
                       @NonNull String sourceLang,
                       @NonNull String targetLang,
                       @NonNull ResultCallback<LookupResponse> callback) {
        lookup(word, null, sourceLang, targetLang, callback);
    }

    /**
     * Tra cứu một từ kèm câu ngữ cảnh tùy chọn.
     * Nếu có lời gọi {@link #lookup} mới hơn hoặc {@link #cancelPendingLookup()} trước khi kết quả
     * trả về, phản hồi cũ sẽ bị bỏ qua hoàn toàn.
     */
    public void lookup(@NonNull String word,
                       @Nullable String contextSentence,
                       @NonNull String sourceLang,
                       @NonNull String targetLang,
                       @NonNull ResultCallback<LookupResponse> callback) {
        lookupRepository.lookupWordWithContext(
                word,
                contextSentence,
                sourceLang,
                targetLang,
                latestLookupCallback(callback)
        );
    }

    /** Dịch một nghĩa cụ thể và bỏ qua phản hồi nếu người dùng chuyển sang từ/nghĩa khác. */
    public void translateMeaning(@NonNull LookupResponse original,
                                 @NonNull DictionaryEntryDto.MeaningDto selected,
                                 @NonNull ResultCallback<LookupResponse> callback) {
        lookupRepository.translateMeaning(original, selected, latestLookupCallback(callback));
    }

    @NonNull
    private ResultCallback<LookupResponse> latestLookupCallback(@NonNull ResultCallback<LookupResponse> callback) {
        Objects.requireNonNull(callback, "callback must not be null");
        final long requestId = lookupSequence.incrementAndGet();
        return new ResultCallback<LookupResponse>() {
            @Override
            public void onSuccess(@Nullable LookupResponse data) {
                executors.mainThread().execute(() -> {
                    if (lookupSequence.get() == requestId) {
                        callback.onSuccess(data);
                    }
                });
            }

            @Override
            public void onError(@NonNull Exception e) {
                executors.mainThread().execute(() -> {
                    if (lookupSequence.get() == requestId) {
                        callback.onError(e);
                    }
                });
            }
        };
    }

    /**
     * Hủy mọi lượt tra cứu đang chờ xử lý (gọi khi đóng popup QuickSave hoặc chuyển ngữ cảnh).
     */
    public void cancelPendingLookup() {
        lookupSequence.incrementAndGet();
    }

    /**
     * Tải danh sách bộ thẻ ({@link Deck}) của người dùng hiện tại để hiển thị bộ chọn Deck.
     */
    public void loadDecks(@NonNull ResultCallback<List<Deck>> callback) {
        Objects.requireNonNull(callback, "callback must not be null");
        vocabRepository.getDecks(callback);
    }

    /**
     * Lưu nhanh từ vựng theo {@link VocabSaveContract.QuickSaveRequest}.
     */
    public void save(@NonNull VocabSaveContract.QuickSaveRequest request,
                     @NonNull VocabSaveContract.SaveCallback callback) {
        Objects.requireNonNull(callback, "callback must not be null");
        vocabSaveContract.saveQuickWord(request, callback);
    }

    /**
     * Kiểm tra từ đã tồn tại trong từ điển cá nhân hay chưa.
     */
    public void checkWordSaved(@NonNull String word,
                               @Nullable String deckId,
                               @NonNull VocabSaveContract.ExistsCallback callback) {
        Objects.requireNonNull(callback, "callback must not be null");
        vocabSaveContract.isWordSaved(word, deckId, callback);
    }

    /**
     * Ghi nhận một bản dịch màn hình vào lịch sử dịch cục bộ.
     */
    public void logTranslation(@NonNull VocabSaveContract.TranslationLogRequest request) {
        if (request == null) {
            return;
        }
        vocabSaveContract.logTranslationHistory(request);
    }
}
