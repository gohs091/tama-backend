package com.tamagochi.tamagochi.service.tamagotchi;

import java.text.Normalizer;

public final class PetNameRules {

    private PetNameRules() {
    }

    public static final int MAX_LENGTH = 10;

    public static String clean(String raw) {
        if (raw == null) throw new IllegalArgumentException("이름을 입력해 주세요.");
        String s = Normalizer.normalize(raw, Normalizer.Form.NFC).strip().replaceAll("\\s+", " ");
        if (s.isEmpty()) throw new IllegalArgumentException("이름을 입력해 주세요.");
        if (s.codePointCount(0, s.length()) > MAX_LENGTH) throw new IllegalArgumentException("이름은 " + MAX_LENGTH + "글자까지 지을 수 있어요.");
        if (s.codePoints().anyMatch(c -> Character.isISOControl(c) || c == '<' || c == '>' || c == '​'))
            throw new IllegalArgumentException("이름에 쓸 수 없는 글자가 있어요.");
        if (com.tamagochi.tamagochi.service.plaza.ChatRules.banned(s)) throw new IllegalArgumentException("이 이름은 쓸 수 없어요. 다른 이름을 지어 주세요.");
        return s;
    }
}
