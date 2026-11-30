package com.dack.screentranslate.feature_anki.data.repository;

import com.dack.screentranslate.common.model.Flag;
import com.dack.screentranslate.feature_anki.data.remote.FlagRemoteDataSource;

public class FlagRepository {

    private final FlagRemoteDataSource remoteDataSource;

    public FlagRepository() {
        this(new FlagRemoteDataSource());
    }

    public FlagRepository(FlagRemoteDataSource remoteDataSource) {
        this.remoteDataSource = remoteDataSource;
    }
}
