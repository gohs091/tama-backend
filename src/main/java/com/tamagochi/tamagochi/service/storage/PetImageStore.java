package com.tamagochi.tamagochi.service.storage;

import java.util.Optional;

public interface PetImageStore {

    boolean enabled();

    String put(String publicId, String stage, PetImage image);

    Optional<String> url(String key);

    default int deleteAll(java.util.Collection<String> publicIds) {
        return 0;
    }
}
