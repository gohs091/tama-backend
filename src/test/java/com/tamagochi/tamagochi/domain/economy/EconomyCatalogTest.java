package com.tamagochi.tamagochi.domain.economy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tamagochi.tamagochi.domain.economy.InkQuestCatalog.Metric;
import com.tamagochi.tamagochi.domain.economy.InkQuestCatalog.Quest;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** economy/attendance.json · quests.json 의 데이터와 잘못된 파일 (서버가 뜨지 않는다) */
class EconomyCatalogTest {

    private final ObjectMapper om = new ObjectMapper();

    private JsonNode json(String s) throws Exception {
        return om.readTree(s.replace('\'', '"'));
    }

    @Test
    void 출석_도장판은_칸이_있고_잉크가_0보다_크고_extra_는_아직_null_이다() {
        AttendanceCatalog.Card card = AttendanceCatalog.card();
        assertThat(card.version()).isPositive();
        assertThat(card.size()).isGreaterThanOrEqualTo(1);
        for (AttendanceCatalog.Slot s : card.slots()) {
            assertThat(s.ink()).isPositive();
            assertThat(s.extra()).as("봉지 쿠폰을 넣는 날 이 테스트를 고친다").isNull();
        }
        // 지금 표 (주인이 숫자를 바꾸면 같이 고친다)
        assertThat(card.slots().stream().map(AttendanceCatalog.Slot::ink).toList()).containsExactly(50, 50, 80, 50, 80, 100, 200);
        assertThat(card.slot(7).big()).isTrue();
        assertThat(card.streakBonus().bonus(1)).isZero();
        assertThat(card.streakBonus().bonus(2)).isEqualTo(10);
        assertThat(card.streakBonus().bonus(4)).isEqualTo(30);
        assertThat(card.streakBonus().bonus(9)).isEqualTo(30);
    }

    @Test
    void 퀘스트_id_는_겹치지_않고_32자_이하고_d_w_로_시작한다() {
        InkQuestCatalog.Book book = InkQuestCatalog.book();
        assertThat(book.version()).isPositive();
        Set<String> ids = new HashSet<>();
        List<Quest> all = new ArrayList<>(book.daily());
        all.addAll(book.weekly());
        for (Quest q : all) {
            assertThat(ids.add(q.id())).as(q.id()).isTrue();
            assertThat(q.id().length()).isLessThanOrEqualTo(32);
            assertThat(q.need()).isPositive();
            assertThat(q.ink() > 0 || q.card() > 0).as(q.id() + " 보상 (잉크 또는 계책)").isTrue();
            if (q.metric() == Metric.CARD || q.card() > 0) assertThat(q.needs()).as(q.id()).isEqualTo("card");
            assertThat(q.go() == null || InkQuestCatalog.GO.contains(q.go())).isTrue();
        }
        book.daily().forEach(q -> assertThat(q.id()).startsWith("d-"));
        book.weekly().forEach(q -> assertThat(q.id()).startsWith("w-"));
        long counted = book.daily().stream().filter(q -> q.metric() != Metric.DAILY_DONE && q.needs() == null).count();
        book.daily().stream().filter(q -> q.metric() == Metric.DAILY_DONE).forEach(q -> assertThat(q.need()).isLessThanOrEqualTo((int) counted));
        assertThat(book.find("d-hunt-30")).isPresent();
        assertThat(book.find("nope")).isEmpty();
    }

    @Test
    void 잘못된_출석_표는_읽지_않는다() throws Exception {
        assertThatThrownBy(() -> AttendanceCatalog.parse(json("{'version':1,'slots':[],'streakBonus':{'perDay':10,'max':30}}")))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> AttendanceCatalog.parse(json("{'version':1,'slots':[{'ink':0}],'streakBonus':{'perDay':10,'max':30}}")))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> AttendanceCatalog.parse(json("{'version':1,'slots':[{'ink':5,'inc':1}],'streakBonus':{'perDay':10,'max':30}}")))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> AttendanceCatalog.parse(json("{'version':1,'slots':[{'ink':5}]}")))
                .isInstanceOf(IllegalStateException.class);
        assertThat(AttendanceCatalog.parse(json("{'_doc':'설명','version':2,'slots':[{'ink':5}],'streakBonus':{'perDay':0,'max':0}}")).size()).isEqualTo(1);
    }

    @Test
    void 잘못된_퀘스트_표는_읽지_않는다() throws Exception {
        String ok = "{'id':'d-a','emoji':'🐾','title':'잡기','metric':'HUNT','need':3,'ink':5}";
        assertThat(InkQuestCatalog.parse(json("{'version':1,'daily':[" + ok + "],'weekly':[]}")).daily()).hasSize(1);
        // 모르는 metric
        assertThatThrownBy(() -> InkQuestCatalog.parse(json("{'version':1,'daily':[" + ok.replace("HUNT", "JUMP") + "],'weekly':[]}")))
                .isInstanceOf(IllegalStateException.class);
        // 같은 id
        assertThatThrownBy(() -> InkQuestCatalog.parse(json("{'version':1,'daily':[" + ok + "," + ok + "],'weekly':[]}")))
                .isInstanceOf(IllegalStateException.class);
        // 주간인데 d-
        assertThatThrownBy(() -> InkQuestCatalog.parse(json("{'version':1,'daily':[],'weekly':[" + ok + "]}")))
                .isInstanceOf(IllegalStateException.class);
        // 33자
        assertThatThrownBy(() -> InkQuestCatalog.parse(json("{'version':1,'daily':[" + ok.replace("d-a", "d-" + "a".repeat(31)) + "],'weekly':[]}")))
                .isInstanceOf(IllegalStateException.class);
        // DAILY_DONE 의 need 가 셀 수 있는 수보다 크다
        String bonus = "{'id':'d-b','emoji':'🎁','title':'셋','metric':'DAILY_DONE','need':2,'ink':5}";
        assertThatThrownBy(() -> InkQuestCatalog.parse(json("{'version':1,'daily':[" + ok + "," + bonus + "],'weekly':[]}")))
                .isInstanceOf(IllegalStateException.class);
        // 모르는 go
        assertThatThrownBy(() -> InkQuestCatalog.parse(json("{'version':1,'daily':[" + ok.replace("'ink':5", "'ink':5,'go':'moon'") + "],'weekly':[]}")))
                .isInstanceOf(IllegalStateException.class);
        // need 0
        assertThatThrownBy(() -> InkQuestCatalog.parse(json("{'version':1,'daily':[" + ok.replace("'need':3", "'need':0") + "],'weekly':[]}")))
                .isInstanceOf(IllegalStateException.class);
        // 계책 보상: ink 0 이어도 되지만 needs card 여야 한다 (스위치가 꺼져 있으면 숨게)
        String card = "{'id':'w-c','emoji':'📜','title':'계책','metric':'CARD','need':10,'ink':0,'card':1,'needs':'card'}";
        Quest q = InkQuestCatalog.parse(json("{'version':2,'daily':[],'weekly':[" + card + "]}")).weekly().get(0);
        assertThat(q.card()).isEqualTo(1);
        assertThat(q.ink()).isZero();
        assertThat(q.needs()).isEqualTo("card");
        assertThatThrownBy(() -> InkQuestCatalog.parse(json("{'version':2,'daily':[],'weekly':[" + card.replace(",'needs':'card'", "") + "]}")))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> InkQuestCatalog.parse(json("{'version':2,'daily':[],'weekly':[" + card.replace("'card'}", "'rank'}") + "]}")))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> InkQuestCatalog.parse(json("{'version':2,'daily':[],'weekly':[" + card.replace("'card':1,", "") + "]}")))
                .as("보상이 없다").isInstanceOf(IllegalStateException.class);
    }
}
