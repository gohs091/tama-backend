package com.tamagochi.tamagochi.domain.spar;

import com.tamagochi.tamagochi.domain.land.LandCatalog;

public record SparDrop(String inkId, String emoji, String name, LandCatalog.Grade grade, int count, int need, boolean completed) {
}
