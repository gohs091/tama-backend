package com.tamagochi.tamagochi.service.owndoodle;

public interface OwnDoodlePainter {
    boolean ready();

    void paint(String doodlePublicId);

    String read(com.tamagochi.tamagochi.service.storage.PetImage sketch);

    default com.tamagochi.tamagochi.service.character.PhotoSubject readPhoto(com.tamagochi.tamagochi.service.storage.PetImage photo) {
        return null;
    }
}
