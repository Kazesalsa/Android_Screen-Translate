package com.dack.screentranslate.feature_anki.data.remote;

import com.dack.screentranslate.common.config.FirebaseConfig;
import com.google.firebase.firestore.FirebaseFirestore;

public class NoteRemoteDataSource {

    private final FirebaseFirestore firestore;

    public NoteRemoteDataSource() {
        this(FirebaseConfig.getInstance().getFirestore());
    }

    public NoteRemoteDataSource(FirebaseFirestore firestore) {
        this.firestore = firestore;
    }
}
