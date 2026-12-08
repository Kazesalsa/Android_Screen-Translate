package com.dack.screentranslate.feature_anki.data.repository;

import com.dack.screentranslate.common.model.Deck;
import com.dack.screentranslate.feature_anki.data.remote.DeckRemoteDataSource;

public class DeckRepository {

    private final DeckRemoteDataSource remoteDataSource;

    public DeckRepository() {
        this(new DeckRemoteDataSource());
    }

    public DeckRepository(DeckRemoteDataSource remoteDataSource) {
        this.remoteDataSource = remoteDataSource;
    }
}
