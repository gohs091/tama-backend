package com.tamagochi.tamagochi.service.invasion;

import com.tamagochi.tamagochi.domain.battle.BattleSkill;
import com.tamagochi.tamagochi.domain.invasion.InvasionRules;

import java.util.List;
import java.util.Map;

/** 침공 응답. 앱의 src/invasion/loopApi.ts (InvasionHome · InvasionFight) 와 같은 모양이다 */
public final class InvasionViews {

    private InvasionViews() {}

    public record QuestView(String id, String name, int value, int goal, int ink, boolean claimed) {}

    /**
     * 내 기본 숫자와 몸 상태. stageBase: 단계의 숫자 · digestPlus: 소화해서 쌓은 숫자 · full: 둘의 합 · base: 지금 침공이 오면 쓰는 숫자 (아프면 full 보다 작다).
     * sick: none 건강 · sick 아픔(알약이 더 필요하다) · mend 낫는 중(mendLeftSeconds 뒤에 낫는다)
     */
    /** 방금 끝난 판의 결과 (끝내기 응답에만 실린다). kind: daily 그날의 침공 · bonus 덤 침공 · boss 사장을 처음 이겨 스타팅이 쓰러졌다(phase fallen). ink: 받은 검은 잉크. card: 보상 카드 고르기가 열렸다 */
    public record ResultView(String kind, boolean won, int ink, boolean card) {}

    public record PowerView(int stageBase, int digestPlus, int full, int base, String sick, long mendLeftSeconds) {}

    /**
     * 홈의 침공 상태. phase: wait(기다리는 중. nextAt 이 지났으면 침공이 와 있다) · pick(지켜 냈다: offer 중 한 장을 고른다) · captured(잡혀갔다) · fallen(사장을 처음 이기고 쓰러졌다: 남은 알에 그림을 그려 restart(own:…)).
     * bossBeaten: 사장을 이긴 적이 있다(2부: 잉크 진화 · 그리기가 열림). freeDraw: 다음 나만의 끄적이를 값 없이 그린다(사장을 이겼고 아직 그린 적이 없다). bossIn: 사장까지 남은 침공 수(0 이면 다음이 사장). deptId 가 boss 면 사장의 그림.
     * nextAt 은 ms(1970년부터). stage · foeStage 는 0 낙서 · 1 스케치 · 2 완성작. deptId 는 악당 그림을 고르는 데 쓴다(sales · pickup · lab).
     * fighting: 맞서기를 눌러 놓고 끝내지 않은 판이 있다 (다시 맞서기를 누르면 그 판이 이어진다).
     * granted: 이번 요청으로 받은 검은 잉크 (퀘스트 보상을 받았을 때만). passiveRule: 패시브의 값 (드는 별 · 효과의 크기). power: 내 기본 숫자와 몸 상태.
     * winInk: 기술 싸움으로 다음 침공을 지켜 내면 받는 검은 잉크.
     * skillRun: 기술 싸움의 판 (앱의 Run 을 JSON 글로. 아직 없으면 null: 앱이 새로 만든다).
     * bonusAt: 오늘 덤 침공이 오는 시각 (ms. 없으면 0. 지났으면 와 있다: 맞서거나 보낼 수 있다). offerBonus: 지금 고르는 카드가 덤 침공의 보상이다. notice: 보지 못한 채 일어난 일의 알림(new_pet · left_won · left_lost · left_bonus_won · left_bonus_lost. 없으면 null: 앱이 보여 주고 notice-ack 로 지운다). result: 방금 끝난 판의 결과
     */
    public record Home(String starter, int stage, List<InvasionRules.Card> cards, long nextAt, int wins, String dept, String deptId, String rank, int foeStage,
                       boolean canPostpone, String phase, List<InvasionRules.Card> offer, int stars, int gained, Map<String, Integer> passives,
                       List<QuestView> quests, boolean fighting, int granted, InvasionRules.PassiveRule passiveRule, PowerView power,
                       long bonusAt, boolean offerBonus, ResultView result, String notice, boolean bossBeaten, boolean freeDraw, int bossIn,
                       String skillRun, int winInk) {}

    public record Foe(String name, String deptId) {}

    /**
     * 맞붙을 판: 양쪽 기본 숫자 base [나, 악당] · 내 카드(터지는 순서) · 악당의 카드(쓰는 때 at ms) · 응원 시간 · 다 터뜨리는 데 드는 연타 수.
     * skills: 결판을 내는 기술 [나, 악당]. sick: 아픈 채로 맞선다 (base[0] 이 깎였다. fullBase 는 아프지 않았다면의 숫자).
     * bonus: 덤 침공이다 (져도 잡혀가지 않는다).
     * acts: 세 합으로 나눈 판 (합의 이름 → 악당의 카드 → 내 응원 시간). 새 앱은 이것으로 배틀을 보여 주고 끝내기에 tapsByAct 를 보낸다. 예전 앱은 windowMs · fullTaps 로 한 번에 두드린다
     */
    public record Fight(Foe foe, String foeTag, int stage, int foeStage, List<Integer> base, List<InvasionRules.Card> cards, List<InvasionRules.FoeCard> foeCards,
                        int windowMs, int fullTaps, List<BattleSkill> skills, boolean sick, int fullBase, boolean bonus,
                        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) List<InvasionRules.Act> acts) {}
}
