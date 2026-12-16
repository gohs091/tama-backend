package com.tamagochi.tamagochi.service.plaza;

import com.tamagochi.tamagochi.service.tamagotchi.PetNameRules;
import com.tamagochi.tamagochi.service.user.NicknameRules;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 이름도 광장 채팅의 금칙어로 거른다 (2026-12-16): 끄적이 이름 · 닉네임.
 * 흔한 반려동물 이름이 억울하게 걸리지 않는지, 서버가 짓는 무작위 닉네임이 걸리지 않는지도 본다.
 */
class NameBannedWordsTest {

    /** 금칙어 목록의 낱말과, 숫자 · 기호 · 띄어쓰기를 끼운 꼴 */
    private static final List<String> BAD = List.of("씨발놈", "씨1발놈", "씨.발", "시 발", "병신", "병 신", "ㅅㅂ", "fuck", "f.u.c.k");

    /** 강아지 · 고양이에 흔한 이름, 나만의 끄적이로 그릴 만한 것 */
    private static final List<String> COMMON = List.of(
            "콩이", "우리집 초코", "Max",
            "초코", "보리", "두부", "호두", "시루", "까미", "밤이", "뭉치", "사랑이", "코코", "루비", "쫑이", "똘이", "해피", "몽실", "구름", "별이", "달이", "시바", "개똥이",
            "시바견", "시바 이누", "시츄", "말티즈", "진돗개", "똥개", "멍멍이", "개냥이", "개구리", "미친개", "병아리", "쌍둥이", "섹시",
            "나비", "모모", "망고", "단비", "복실이", "백구", "누렁이", "바둑이", "땅콩", "거북이", "해파리", "까마귀", "호랑이", "토끼",
            "Coco", "Bella", "Luna", "Lucky", "Mochi", "Momo", "Dick", "Nigel");

    @Test
    @DisplayName("끄적이 이름: 금칙어(끼워 넣은 꼴도)는 거절하고, 흔한 이름은 그대로 통과한다")
    void petName() {
        for (String bad : BAD)
            assertThatThrownBy(() -> PetNameRules.clean(bad)).as(bad).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("쓸 수 없어요");
        for (String ok : COMMON) assertThat(PetNameRules.clean(ok)).as(ok).isEqualTo(ok);
    }

    @Test
    @DisplayName("닉네임: 금칙어(끼워 넣은 꼴도)는 거절하고, 흔한 이름은 그대로 통과한다")
    void nickname() {
        for (String bad : BAD)
            assertThatThrownBy(() -> NicknameRules.clean(bad)).as(bad).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("쓸 수 없어요");
        for (String ok : COMMON) assertThat(NicknameRules.clean(ok)).as(ok).isEqualTo(ok);
    }

    @Test
    @DisplayName("서버가 짓는 무작위 닉네임은 어느 조합도 금칙어에 걸리지 않는다 (clean 을 거치지 않고 바로 저장된다)")
    @SuppressWarnings("unchecked")
    void randomNicknamesAreClean() {
        List<String> adjectives = (List<String>) ReflectionTestUtils.getField(NicknameRules.class, "ADJECTIVES");
        List<String> nouns = (List<String>) ReflectionTestUtils.getField(NicknameRules.class, "NOUNS");
        List<String> hit = new ArrayList<>();
        for (String a : adjectives) for (String n : nouns) if (ChatRules.banned(a + " " + n + " 1234")) hit.add(a + " " + n);
        assertThat(hit).isEmpty();
    }
}
