package com.dack.screentranslate.feature_anki.data.remote;

import com.dack.screentranslate.common.config.FirebaseConfig;
import com.google.firebase.firestore.FirebaseFirestore;

public class DeckRemoteDataSource {

    private final FirebaseFirestore firestore;

    public DeckRemoteDataSource() {
        this(FirebaseConfig.getInstance().getFirestore());
    }

    public DeckRemoteDataSource(FirebaseFirestore firestore) {
        this.firestore = firestore;
    }
}
