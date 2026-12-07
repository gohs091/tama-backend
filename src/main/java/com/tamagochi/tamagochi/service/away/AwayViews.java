package com.tamagochi.tamagochi.service.away;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.tamagochi.tamagochi.domain.invasion.InvasionRules;

import java.util.List;

/** 하루 이야기가 앱에 주는 모양 (프론트 src/away/awayApi.ts 의 AwayDay 와 같은 뜻) */
public final class AwayViews {

    private AwayViews() {}

    /**
     * 만난 끄적이. image: 옆모습 그림의 주소 (없으면 null) · starter: 스타팅 끄적이면 그 id (앱이 가진 그림으로 그린다. stage 단계의 것)
     * · stage: 키운 단계 (0 낙서 · 1 스케치 · 2 완성작) · facing: 그림이 보는 쪽 (left · right. 모르면 null)
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Foe(String name, String image, String starter, int stage, String facing) {}

    /** 까닭이 된 계책 (이긴 쪽의 것) */
    public record CutCard(String id, String name) {}

    /** 다시 보기: 승부가 갈린 턴에 맞붙은 모습 [나, 상대] 과 까닭이 된 계책 (계책이 까닭이 아니면 null) */
    public record Cut(int[] stage, CutCard card) {}

    /** 한 판: 만난 끄적이 · 이겼는지 · 끄적이 말투 한 줄 · 다시 볼 장면 (맞붙은 턴이 없으면 null) */
    public record Meet(Foe foe, boolean won, String line, Cut cut) {}

    /** DB 에 적어 두는 그날의 이야기. found: 주워 온 응원카드의 id (없으면 null) */
    public record Stored(List<Meet> meets, String found) {}

    /**
     * 그날의 이야기. meets 가 비어 있으면 오늘은 이야기가 없다 (새 끄적이의 첫날).
     * found: 주워 온 응원카드 (없는 날이 더 많다) · seen: 이미 봤다 (주워 온 카드가 있었으면 받았다)
     */
    public record Day(String day, List<Meet> meets, InvasionRules.Card found, boolean seen) {}
}
