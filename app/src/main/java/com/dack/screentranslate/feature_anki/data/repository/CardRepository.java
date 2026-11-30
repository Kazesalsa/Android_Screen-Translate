package com.dack.screentranslate.feature_anki.data.repository;

import com.dack.screentranslate.common.model.Card;
import com.dack.screentranslate.feature_anki.data.remote.CardRemoteDataSource;

public class CardRepository {

    private final CardRemoteDataSource remoteDataSource;

    public CardRepository() {
        this(new CardRemoteDataSource());
    }

    public CardRepository(CardRemoteDataSource remoteDataSource) {
        this.remoteDataSource = remoteDataSource;
    }
}
