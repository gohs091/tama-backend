package com.tamagochi.tamagochi.service.economy;

import com.tamagochi.tamagochi.exception.CodedException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

/** 잉크 퀘스트: 서버가 센다 (오늘 = 하루 칸의 오늘 줄, 이번 주 = 월요일 ~ 일요일의 합) */
class InkQuestServiceTest extends TodayTestBase {

    @Autowired InkQuestService questService;
    @Autowired AttendanceService attendanceService;
    @Autowired DailyPlayService dailyPlayService;

    private InkQuestService.QuestView daily(String id) {
        return questService.board(user.getId()).daily().stream().filter(v -> v.id().equals(id)).findFirst().orElseThrow();
    }

    private InkQuestService.QuestView weekly(String id) {
        return questService.board(user.getId()).weekly().stream().filter(v -> v.id().equals(id)).findFirst().orElseThrow();
    }

    private String code(Runnable r) {
        try {
            r.run();
        } catch (CodedException e) {
            return e.getCode();
        }
        return null;
    }

    @Test
    void 서른_마리_전에는_못_받고_서른_마리_뒤에_한_번_받는다() {
        played("2026-12-02", 29, 0, 0);
        assertThat(daily("d-hunt-30").count()).isEqualTo(29);
        assertThat(daily("d-hunt-30").done()).isFalse();
        assertThat(code(() -> questService.claim(user, "d-hunt-30"))).isEqualTo("QUEST_NOT_DONE");

        played("2026-12-02", 1, 0, 0);
        int before = ink();
        assertThat(questService.claim(user, "d-hunt-30")).isEqualTo(30);
        assertThat(ink() - before).isEqualTo(30);
        assertThat(daily("d-hunt-30").claimed()).isTrue();
        assertThat(code(() -> questService.claim(user, "d-hunt-30"))).isEqualTo("QUEST_ALREADY_CLAIMED");
        assertThat(ink() - before).isEqualTo(30);
        assertThat(hasTransaction("quest-" + user.getId() + "-2026-12-02-d-hunt-30")).isTrue();
        assertThat(transactionsStartingWith("quest-" + user.getId() + "-")).isEqualTo(1);

        clock.plusDays(1);   // 다음 날은 다시 0
        InkQuestService.QuestView next = daily("d-hunt-30");
        assertThat(next.count()).isZero();
        assertThat(next.claimed()).isFalse();
        assertThat(code(() -> questService.claim(user, "d-hunt-30"))).isEqualTo("QUEST_NOT_DONE");
    }

    @Test
    void 보이는_수는_need_에서_멈춘다() {
        played("2026-12-02", 250, 0, 0);
        assertThat(daily("d-hunt-30").count()).isEqualTo(30);
        assertThat(daily("d-hunt-100").count()).isEqualTo(100);
        assertThat(weekly("w-hunt-300").count()).isEqualTo(250);
    }

    @Test
    void 오늘의_퀘스트_셋을_끝내면_받지_않았어도_보너스가_끝난다() {
        played("2026-12-02", 30, 3, 0);
        assertThat(daily("d-bonus").count()).isEqualTo(2);
        assertThat(code(() -> questService.claim(user, "d-bonus"))).isEqualTo("QUEST_NOT_DONE");
        played("2026-12-02", 0, 0, 5);
        assertThat(daily("d-bonus").done()).isTrue();
        assertThat(questService.claim(user, "d-bonus")).isEqualTo(30);
        assertThat(InkQuestService.claimable(questService.board(user.getId()))).isEqualTo(3);   // 사냥 · 스파링 · 먹이기는 아직 안 받았다
    }

    @Test
    void 주간은_여러_날의_합이고_일요일_밤과_월요일_0시는_다른_주다() {
        clock.setKst("2026-11-30T10:00:00");   // 월요일
        played("2026-11-30", 100, 5, 0);
        played("2026-12-02", 150, 5, 0);
        clock.setKst("2026-12-06T23:59:00");   // 일요일
        played("2026-12-06", 50, 10, 0);
        assertThat(weekly("w-hunt-300").done()).isTrue();
        assertThat(weekly("w-spar-20").count()).isEqualTo(20);
        assertThat(questService.claim(user, "w-hunt-300")).isEqualTo(100);
        assertThat(hasTransaction("quest-" + user.getId() + "-2026-11-30-w-hunt-300")).isTrue();

        clock.setKst("2026-12-07T00:00:00");   // 월요일 0시: 새 주
        assertThat(weekly("w-hunt-300").count()).isZero();
        assertThat(weekly("w-hunt-300").claimed()).isFalse();
        assertThat(code(() -> questService.claim(user, "w-spar-20"))).as("지난주에 못 받은 것은 사라진다").isEqualTo("QUEST_NOT_DONE");
    }

    @Test
    void 이번_주에_다섯_날_찍으면_출석_퀘스트가_끝난다() {
        for (int d = 0; d < 5; d++) {
            clock.setKst("2026-11-30T10:00:00");   // 월요일부터 닷새
            clock.plusDays(d);
            attendanceService.stamp(user);
        }
        assertThat(weekly("w-attend-5").count()).isEqualTo(5);
        int before = ink();
        assertThat(questService.claim(user, "w-attend-5")).isEqualTo(100);
        assertThat(ink() - before).isEqualTo(100);
    }

    @Test
    void 없는_퀘스트는_거절하고_화가_회원도_두_배가_아니다() {
        assertThatThrownBy(() -> questService.claim(user, "d-nope")).isInstanceOf(IllegalArgumentException.class).hasMessage("없는 퀘스트예요.");
        when(membershipService.isPainter(user.getId())).thenReturn(true);
        played("2026-12-02", 0, 3, 0);
        int before = ink();
        assertThat(questService.claim(user, "d-spar-3")).isEqualTo(30);
        assertThat(ink() - before).isEqualTo(30);
    }

    @Test
    void 사냥_스파링_먹이기가_실제로_세어진다() {
        // 하루 칸은 사냥 · 스파링 · 먹이기가 올린다 (DailyPlayServiceTest). 여기서는 같은 서비스를 거쳐 퀘스트가 읽는지만 본다
        DailyPlayService dps = dailyPlayService;
        for (int i = 0; i < 3; i++) dps.addSpar(user.getId());
        assertThat(daily("d-spar-3").done()).isTrue();
    }
}
