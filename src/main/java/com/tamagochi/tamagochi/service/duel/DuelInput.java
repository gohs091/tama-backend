package com.tamagochi.tamagochi.service.duel;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.tamagochi.tamagochi.domain.duel.engine.DuelMatchView;
import com.tamagochi.tamagochi.domain.duel.engine.JudgePlayer;
import com.tamagochi.tamagochi.service.storage.PetImageUrls;

import java.util.ArrayList;
import java.util.List;

/**
 * 한 판에 들어간 한쪽의 계산 입력 저장본 (duel_match.a_input · b_input, 대회 신청의 출발 저장본에 JSON 으로 적는다).
 * player 는 판정 값 그대로(끄적이 · 가방 · 작전), looks 는 낙서 · 스케치 · 완성작 그림의 S3 키와 방향 (주소는 보일 때 붙인다).
 * 같은 저장본 둘과 같은 판 번호 · 규칙 판이면 같은 판이 나온다. 가방이 들어 있으니 밖으로 그대로 보내지 않는다.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record DuelInput(String petId, String name, Integer grown, JudgePlayer player, List<LookKey> looks) {

    /** 그림 한 장: S3 키(없으면 null)와 바라보는 쪽 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record LookKey(String key, String facing) {}

    /** 화면에 보이는 겉모습 (이름 · 그림 주소). 기술 연출(skill)은 싣지 않는다 */
    public DuelMatchView.Face face() {
        List<DuelMatchView.Look> out = new ArrayList<>();
        for (int k = 0; k < 3; k++) {
            LookKey l = looks != null && k < looks.size() ? looks.get(k) : null;
            out.add(l == null ? DuelMatchView.Look.EMPTY : new DuelMatchView.Look(PetImageUrls.of(l.key()), l.facing(), null));
        }
        return new DuelMatchView.Face(name == null ? "" : name, out);
    }
}
