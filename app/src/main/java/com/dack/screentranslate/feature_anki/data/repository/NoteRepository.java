package com.dack.screentranslate.feature_anki.data.repository;

import com.dack.screentranslate.common.model.Note;
import com.dack.screentranslate.feature_anki.data.remote.NoteRemoteDataSource;

public class NoteRepository {

    private final NoteRemoteDataSource remoteDataSource;

    public NoteRepository() {
        this(new NoteRemoteDataSource());
    }

    public NoteRepository(NoteRemoteDataSource remoteDataSource) {
        this.remoteDataSource = remoteDataSource;
    }
}
