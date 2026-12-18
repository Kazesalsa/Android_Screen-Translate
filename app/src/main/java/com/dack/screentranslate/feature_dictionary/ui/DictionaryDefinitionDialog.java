package com.dack.screentranslate.feature_dictionary.ui;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.dack.screentranslate.R;
import com.dack.screentranslate.feature_dictionary.data.remote.DictionaryEntryDto;
import com.dack.screentranslate.feature_dictionary.domain.lookup.LookupResponse;
import com.dack.screentranslate.feature_dictionary.domain.tokenizer.WordTokenizer;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/** Cho phép đọc các định nghĩa gốc, chọn nghĩa và tra những từ liên quan theo từng nghĩa. */
final class DictionaryDefinitionDialog {

    @NonNull
    static AlertDialog show(@NonNull Context context, @NonNull LookupResponse result,
                     @NonNull Consumer<DictionaryEntryDto.MeaningDto> onSelectMeaning,
                     @NonNull Consumer<String> onLookupRelated) {
        RecyclerView definitions = new RecyclerView(context);
        float density = context.getResources().getDisplayMetrics().density;
        int spacing = Math.round(12 * density);
        int maxHeight = Math.min(Math.round(560 * density),
                Math.round(context.getResources().getDisplayMetrics().heightPixels * 0.64f));
        definitions.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, maxHeight));
        definitions.setPadding(spacing, spacing, spacing, 0);
        definitions.setClipToPadding(false);
        definitions.setLayoutManager(new LinearLayoutManager(context));

        AlertDialog dialog = new MaterialAlertDialogBuilder(context)
                .setTitle(context.getString(R.string.dict_explore_word, result.getMatchedWord()))
                .setView(definitions)
                .setNegativeButton(R.string.common_close, null)
                .create();
        definitions.setAdapter(new DefinitionAdapter(result,
                meaning -> {
                    dialog.dismiss();
                    onSelectMeaning.accept(meaning);
                }, related -> {
                    dialog.dismiss();
                    onLookupRelated.accept(related);
                }));
        dialog.show();
        return dialog;
    }

    private static final class DefinitionAdapter extends RecyclerView.Adapter<DefinitionHolder> {
        private final LookupResponse result;
        private final Consumer<DictionaryEntryDto.MeaningDto> onSelectMeaning;
        private final Consumer<String> onLookupRelated;

        DefinitionAdapter(LookupResponse result,
                          Consumer<DictionaryEntryDto.MeaningDto> onSelectMeaning,
                          Consumer<String> onLookupRelated) {
            this.result = result;
            this.onSelectMeaning = onSelectMeaning;
            this.onLookupRelated = onLookupRelated;
        }

        @NonNull
        @Override
        public DefinitionHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new DefinitionHolder(LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.dict_item_definition, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull DefinitionHolder holder, int position) {
            DictionaryEntryDto.MeaningDto sense = result.getMeanings().get(position);
            Context context = holder.itemView.getContext();
            String partOfSpeech = sense.getPartOfSpeech();
            holder.partOfSpeech.setText(partOfSpeech == null
                    ? context.getString(R.string.dict_definition_number, position + 1)
                    : context.getString(R.string.dict_definition_pos, position + 1, partOfSpeech));
            holder.definition.setText(sense.getDefinition());
            String example = sense.getExample();
            holder.example.setVisibility(example == null ? View.GONE : View.VISIBLE);
            holder.example.setText(example == null ? null : context.getString(R.string.dict_definition_example, example));
            bindRelated(holder.synonymsLayout, holder.synonyms, sense.getSynonyms());
            bindRelated(holder.antonymsLayout, holder.antonyms, sense.getAntonyms());
            holder.use.setOnClickListener(v -> onSelectMeaning.accept(sense));
        }

        private void bindRelated(View container, ChipGroup chips, List<String> words) {
            chips.removeAllViews();
            Set<String> uniqueWords = new LinkedHashSet<>();
            String current = WordTokenizer.cleanLookupWord(result.getMatchedWord());
            for (String value : words) {
                String word = WordTokenizer.cleanLookupWord(value);
                if (WordTokenizer.isValidLookupWord(word) && !word.equals(current)) {
                    uniqueWords.add(word);
                }
            }
            for (String word : uniqueWords) {
                Chip chip = new Chip(chips.getContext());
                chip.setText(word);
                chip.setCheckable(false);
                chip.setClickable(true);
                chip.setEnsureMinTouchTargetSize(true);
                chip.setContentDescription(chips.getContext().getString(R.string.dict_lookup_related, word));
                chip.setOnClickListener(v -> onLookupRelated.accept(word));
                chips.addView(chip);
            }
            container.setVisibility(uniqueWords.isEmpty() ? View.GONE : View.VISIBLE);
        }

        @Override
        public int getItemCount() {
            return result.getMeanings().size();
        }
    }

    private static final class DefinitionHolder extends RecyclerView.ViewHolder {
        final TextView partOfSpeech;
        final TextView definition;
        final TextView example;
        final View synonymsLayout;
        final View antonymsLayout;
        final ChipGroup synonyms;
        final ChipGroup antonyms;
        final View use;

        DefinitionHolder(@NonNull View itemView) {
            super(itemView);
            partOfSpeech = itemView.findViewById(R.id.tvDefinitionPos);
            definition = itemView.findViewById(R.id.tvDefinitionText);
            example = itemView.findViewById(R.id.tvDefinitionExample);
            synonymsLayout = itemView.findViewById(R.id.layoutDefinitionSynonyms);
            antonymsLayout = itemView.findViewById(R.id.layoutDefinitionAntonyms);
            synonyms = itemView.findViewById(R.id.groupDefinitionSynonyms);
            antonyms = itemView.findViewById(R.id.groupDefinitionAntonyms);
            use = itemView.findViewById(R.id.btnUseDefinition);
        }
    }
}
