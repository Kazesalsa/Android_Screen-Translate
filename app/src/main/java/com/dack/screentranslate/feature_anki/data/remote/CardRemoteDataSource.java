package com.dack.screentranslate.feature_anki.data.remote;

import com.dack.screentranslate.common.config.FirebaseConfig;
import com.google.firebase.firestore.FirebaseFirestore;

public class CardRemoteDataSource {

    private final FirebaseFirestore firestore;

    public CardRemoteDataSource() {
        this(FirebaseConfig.getInstance().getFirestore());
    }

    public CardRemoteDataSource(FirebaseFirestore firestore) {
        this.firestore = firestore;
    }
}
