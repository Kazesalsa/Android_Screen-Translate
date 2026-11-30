package com.dack.screentranslate.feature_anki.data.remote;

import com.dack.screentranslate.common.config.FirebaseConfig;
import com.google.firebase.firestore.FirebaseFirestore;

public class FlagRemoteDataSource {

    private final FirebaseFirestore firestore;

    public FlagRemoteDataSource() {
        this(FirebaseConfig.getInstance().getFirestore());
    }

    public FlagRemoteDataSource(FirebaseFirestore firestore) {
        this.firestore = firestore;
    }
}
