package com.tamagochi.tamagochi.domain.duel.engine;

import com.fasterxml.jackson.annotation.JsonProperty;

public record Skills(@JsonProperty("A") int A, @JsonProperty("B") int B, @JsonProperty("C") int C) {

    public int get(String k) {
        return switch (k) {
            case "A" -> A;
            case "B" -> B;
            case "C" -> C;
            default -> throw new IllegalArgumentException("기술 글자: " + k);
        };
    }
}
