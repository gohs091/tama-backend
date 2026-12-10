package com.tamagochi.tamagochi.domain.invasion;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.tamagochi.tamagochi.domain.invasion.InvasionRules.Dept;
import com.tamagochi.tamagochi.domain.invasion.InvasionRules.Fight;
import com.tamagochi.tamagochi.domain.sticker.StickerCatalog;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 침공 규칙 표(지금 파일)와 셈: 연타 응원 · 악당 · 고를 카드 · 패시브 · 밤 */
class InvasionRulesTest {

    private static final StickerCatalog CATALOG = StickerCatalog.load();
    private static final InvasionRules RULES = InvasionRules.load(CATALOG);
    private static final List<String> FIRST = List.of("blade", "hold");

    private static Dept dept(String id) {
        return RULES.dept(id);
    }

    @Test
    @DisplayName("지금 표가 읽힌다: 부서 셋 · 패시브 아홉(가지마다 셋, 앞 노드가 이어진다) · 퀘스트 여덟. 깨진 값은 로딩에서 걸린다")
    void loads() throws Exception {
        assertThat(RULES.depts()).extracting(Dept::id).containsExactly("sales", "pickup", "lab");
        assertThat(RULES.passives().keySet()).containsExactly("tough", "vigor", "quick", "kit", "luck", "wide", "star", "late", "weak");
        assertThat(RULES.passives().get("tough").before()).isNull();
        assertThat(RULES.passives().get("vigor").before()).isEqualTo("tough");
        assertThat(RULES.passives().get("kit").before()).isNull();
        assertThat(RULES.quests()).hasSize(8);
        assertThat(RULES.firstCards(Map.of())).isEqualTo(FIRST);

        try (InputStream in = InvasionRules.class.getResourceAsStream(InvasionRules.RESOURCE)) {
            ObjectNode root = (ObjectNode) new ObjectMapper().readTree(in);
            ObjectNode noCard = root.deepCopy();
            noCard.putArray("firstCards").add("없는카드");
            assertThatThrownBy(() -> new InvasionRules(noCard, CATALOG)).isInstanceOf(IllegalStateException.class).hasMessageContaining("모르는 카드");
            ObjectNode badQuiet = root.deepCopy();
            badQuiet.putObject("quiet").put("from", 8).put("to", 23);
            assertThatThrownBy(() -> new InvasionRules(badQuiet, CATALOG)).isInstanceOf(IllegalStateException.class);
            ObjectNode badOdds = root.deepCopy();
            badOdds.putObject("tierOdds").put("BASIC", 0.5);
            assertThatThrownBy(() -> new InvasionRules(badOdds, CATALOG)).isInstanceOf(IllegalStateException.class).hasMessageContaining("tierOdds");
        }
    }

    @Test
    @DisplayName("연타: 게이지를 카드의 무게대로 나눠 성질 차례로 터진다 (빠름 1 · 역전 2 · 마무리 3). 숫자 = 기본 + 터진 카드, 같으면 지켜 낸 것")
    void cheerMath() {
        // 낙서 · 처음 두 장(검기: 빠름 +7 · 버티기: 역전 +11, 밀릴 때 +22)으로 영업부 인턴(26 + 거인 사냥 22 × 0.5)을 만난다
        Fight f = RULES.fight(dept("sales"), 0, 0, FIRST, Map.of());
        assertThat(f.myBase()).isEqualTo(30);
        assertThat(f.foeBase()).isEqualTo(26);
        assertThat(f.cards()).extracting(InvasionRules.Card::id, InvasionRules.Card::kind, InvasionRules.Card::plus, InvasionRules.Card::behind, InvasionRules.Card::weight)
                .containsExactly(org.assertj.core.api.Assertions.tuple("blade", "fast", 7, 7, 1), org.assertj.core.api.Assertions.tuple("hold", "turn", 11, 22, 2));
        assertThat(f.fullTaps()).isEqualTo(18);   // 13 + 1.5 × 무게 3 (반올림)
        assertThat(InvasionRules.thresholds(f.cards(), f.fullTaps())).containsExactly(6, 18);
        assertThat(List.of(-3, 0, 5, 6, 17, 18, 99).stream().map(t -> InvasionRules.burstCount(t, f.cards(), f.fullTaps())).toList()).containsExactly(0, 0, 0, 1, 1, 2, 2);
        assertThat(InvasionRules.burstCount(99, List.of(), 13)).isZero();
        assertThat(f.foeCards()).extracting(InvasionRules.FoeCard::plus, InvasionRules.FoeCard::at).containsExactly(org.assertj.core.api.Assertions.tuple(11, 1740));
        assertThat(InvasionRules.result(f, 0)).isEqualTo(new InvasionRules.Result(0, 30, 37, false));
        assertThat(InvasionRules.result(f, 6)).isEqualTo(new InvasionRules.Result(1, 37, 37, true));     // 첫 침공은 한 장만 터뜨려도 지켜 낸다
        assertThat(InvasionRules.result(f, 99)).isEqualTo(new InvasionRules.Result(2, 48, 37, true));
        // 같으면 지켜 낸 것
        Fight tie = new Fight("sales", 0, 0, 37, 26, List.of(), f.foeCards(), 6000, 25, 37, false, null);
        assertThat(InvasionRules.result(tie, 0).won()).isTrue();
        // 가진 카드가 무거울수록 다 터뜨리는 데 드는 연타가 는다. 마무리 카드는 맨 끝에서 터진다
        Fight heavy = RULES.fight(dept("sales"), 0, 0, List.of("sip", "blade", "hold", "sameInk"), Map.of());
        assertThat(heavy.cards()).extracting(InvasionRules.Card::id).containsExactly("blade", "hold", "sip", "sameInk");   // 빠름 → 역전 → 마무리(작은 숫자부터)
        assertThat(heavy.cards()).extracting(InvasionRules.Card::plus).containsExactly(7, 11, 10, 21);
        assertThat(heavy.fullTaps()).isEqualTo(27);   // 13 + 1.5 × 무게 9 (반올림)
        assertThat(InvasionRules.thresholds(heavy.cards(), heavy.fullTaps())).containsExactly(3, 9, 18, 27);
    }

    @Test
    @DisplayName("역전 카드: 터진 그때 내 기세가 악당보다 낮으면 큰 숫자를 더한다. 터진 때가 없거나 말이 안 되면 작은 숫자만")
    void turnCard() {
        // 버티기(역전 +11, 밀릴 때 +22) 한 장으로 영업부 인턴을 만난다: 30 대 26 으로 시작하고, 악당 카드(+11)는 1.74초에 터진다
        Fight f = RULES.fight(dept("sales"), 0, 0, List.of("hold"), Map.of());
        assertThat(f.fullTaps()).isEqualTo(16);   // 13 + 1.5 × 무게 2
        // 악당이 카드를 쓴 뒤에 터졌다: 30 대 37 로 밀리는 중이라 +22
        assertThat(RULES.result(f, 16, List.of(3000))).isEqualTo(new InvasionRules.Result(1, 52, 37, true));
        // 악당이 카드를 쓰기 전에 터졌다: 30 대 26 으로 앞서는 중이라 +11
        assertThat(RULES.result(f, 16, List.of(1500))).isEqualTo(new InvasionRules.Result(1, 41, 37, true));
        // 터진 때를 안 알려 줬다 · 응원 시간 밖: 작은 숫자만
        assertThat(RULES.result(f, 16, null).myPow()).isEqualTo(41);
        assertThat(RULES.result(f, 16, List.of()).myPow()).isEqualTo(41);
        assertThat(RULES.result(f, 16, List.of(7000)).myPow()).isEqualTo(41);
        assertThat(InvasionRules.result(f, 16).myPow()).isEqualTo(41);
        // 두드린 수가 모자라면 터진 때를 보내도 터지지 않는다
        assertThat(RULES.result(f, 15, List.of(3000))).isEqualTo(new InvasionRules.Result(0, 30, 37, false));
        // 처음부터 밀리는 판(대리 47 대 낙서 30, 검기 +7 을 터뜨려도 밀린다): 순서가 거꾸로이거나 사람이 낼 수 없는 빠르기(18번째 연타가 0.5초에)면 인정하지 않는다. 0.9초면 된다(초당 20번)
        Fight behind = RULES.fight(dept("sales"), 0, 2, FIRST, Map.of());
        assertThat(behind.foeBase()).isEqualTo(47);
        assertThat(RULES.result(behind, 18, List.of(2000, 3000)).myPow()).isEqualTo(30 + 7 + 22);
        assertThat(RULES.result(behind, 18, List.of(3000, 2000)).myPow()).isEqualTo(30 + 7 + 11);
        assertThat(RULES.result(behind, 18, List.of(100, 500)).myPow()).isEqualTo(30 + 7 + 11);
        assertThat(RULES.result(behind, 18, List.of(100, 900)).myPow()).isEqualTo(30 + 7 + 22);
    }

    @Test
    @DisplayName("돌봄: 기본 숫자 = 단계의 숫자 + 소화한 양 × 0.06. 아프면 그 합의 0.7배만 나온다 (카드는 그대로)")
    void care() {
        assertThat(RULES.power(0, 0, false, Map.of())).isEqualTo(new InvasionRules.Power(30, 0, 30, 30, false));
        assertThat(RULES.power(1, 180, false, Map.of())).isEqualTo(new InvasionRules.Power(55, 10, 65, 65, false));   // 하루 내내 배가 차 있었다: +10
        assertThat(RULES.power(1, 180, true, Map.of())).isEqualTo(new InvasionRules.Power(55, 10, 65, 46, true));
        assertThat(RULES.power(2, 101, false, Map.of("vigor", 5)).stageBase()).isEqualTo(98);
        assertThat(RULES.power(2, 101, false, Map.of("vigor", 5)).digestPlus()).isEqualTo(6);
        assertThat(RULES.power(0, -5, false, Map.of()).digestPlus()).isZero();

        Fight well = RULES.fight(dept("sales"), 0, 0, FIRST, Map.of(), 300, false), ill = RULES.fight(dept("sales"), 0, 0, FIRST, Map.of(), 300, true);
        assertThat(well).extracting(Fight::myBase, Fight::fullBase, Fight::sick).containsExactly(48, 48, false);
        assertThat(ill).extracting(Fight::myBase, Fight::fullBase, Fight::sick).containsExactly(34, 48, true);
        assertThat(ill.cards()).isEqualTo(well.cards());
        assertThat(InvasionRules.result(well, 0).won()).isTrue();    // 48 대 37
        assertThat(InvasionRules.result(ill, 0).won()).isFalse();    // 34 대 37: 아프면 응원 없이는 진다
        assertThat(InvasionRules.result(ill, 13).won()).isTrue();    // 그래도 카드를 터뜨리면 만회한다
    }

    @Test
    @DisplayName("사람이 낼 수 있는 연타까지만 센다: 응원 시간과 판이 열린 뒤 흐른 시간 가운데 짧은 쪽 × 초당 20번")
    void tapCap() {
        Fight f = RULES.fight(dept("sales"), 0, 0, FIRST, Map.of());
        assertThat(RULES.tapCap(f, 0)).isZero();
        assertThat(RULES.tapCap(f, 1000)).isEqualTo(20);
        assertThat(RULES.tapCap(f, 60_000)).isEqualTo(120);
    }

    @Test
    @DisplayName("악당: 지켜 낼수록 직급 · 기본 숫자 · 카드 수 · 모습이 오른다. 부서마다 제 카드를 들고 쓰는 때가 다르다")
    void foe() {
        // 팀을 돌리며 하루에 한 명: 직급마다 부서 셋이 다 온 뒤 다음 직급, 이사 셋 다음 22번째(지켜 낸 21번 뒤)에 사장
        assertThat(List.of(0, 2, 3, 6, 9, 20, 21, 30).stream().map(RULES::rank).toList()).containsExactly("인턴", "인턴", "사원", "대리", "과장", "이사", "사장", "사장");
        assertThat(RULES.bossAt()).isEqualTo(21);
        assertThat(RULES.isBoss(20)).isFalse();
        assertThat(RULES.isBoss(21)).isTrue();
        assertThat(List.of(0, 2, 3, 8, 9, 27).stream().map(RULES::foeStage).toList()).containsExactly(0, 0, 1, 1, 2, 2);
        assertThat(RULES.fight(dept("sales"), 2, 9, FIRST, Map.of()).foeBase()).isEqualTo(26 + 90 + 12);   // 사장에서 멈추지 않고 계속, 갈수록 가파르게 세진다 (10 × 9 + 0.15 × 81)
        assertThat(List.of(0, 1, 10, 20, 30).stream().map(RULES::foeBase).toList()).containsExactly(26, 36, 141, 286, 461);
        for (Dept d : RULES.depts()) {
            assertThat(RULES.fight(d, 0, 0, FIRST, Map.of()).foeCards()).hasSize(1);
            Fight f = RULES.fight(d, 0, 7, FIRST, Map.of());
            assertThat(f.foeCards()).extracting(InvasionRules.FoeCard::id).containsExactlyElementsOf(d.cards().subList(0, 5));
            List<Integer> at = f.foeCards().stream().map(InvasionRules.FoeCard::at).toList();
            assertThat(at).isSorted().allMatch(t -> t > 0 && t < f.windowMs());
            if (d.pace().equals("early")) assertThat(at).allMatch(t -> t < f.windowMs() / 2);    // 영업부: 초반에 몰아 쓴다
            if (d.pace().equals("late")) assertThat(at).allMatch(t -> t >= f.windowMs() / 2);    // 수거부: 막판에 몰아 쓴다
        }
        // 맨 처음 침공은 첫 부서, 그 뒤로는 침공마다 뽑혀 세 부서가 다 나온다. 기다리는 동안은 바뀌지 않는다
        assertThat(RULES.dept(7L, 0, 0).id()).isEqualTo("sales");
        Set<String> seen = new HashSet<>();
        for (int runs = 0; runs < 6; runs++) for (int wins = 0; wins < 8; wins++) seen.add(RULES.dept(7L, runs, wins).id());
        assertThat(seen).containsExactlyInAnyOrder("sales", "pickup", "lab");
        assertThat(RULES.dept(7L, 2, 3)).isSameAs(RULES.dept(7L, 2, 3));
        // 직급마다 세 부서가 한 번씩 (차례는 섞인다)
        for (long user : List.of(7L, 8L, 99L)) for (int runs = 0; runs < 3; runs++) for (int level = 0; level < 8; level++) {
            Set<String> one = new HashSet<>();
            for (int i = 0; i < 3; i++) one.add(RULES.dept(user, runs, level * 3 + i).id());
            assertThat(one).containsExactlyInAnyOrder("sales", "pickup", "lab");
        }
    }

    @Test
    @DisplayName("패시브가 판에 반영된다: 긴 응원(응원 시간) · 기운(기본 숫자) · 빠른 손(드는 연타 수) · 빈틈(악당 카드) · 준비물 · 별 모으기")
    void passivesApply() {
        Fight plain = RULES.fight(dept("sales"), 1, 0, FIRST, Map.of());
        assertThat(RULES.fight(dept("sales"), 1, 0, FIRST, Map.of("tough", 5)).windowMs()).isEqualTo(plain.windowMs() + 2000);
        assertThat(RULES.fight(dept("sales"), 1, 0, FIRST, Map.of("vigor", 5)).myBase()).isEqualTo(Math.round(plain.myBase() * 1.15f));
        assertThat(RULES.fight(dept("sales"), 1, 0, FIRST, Map.of("vigor", 5)).foeBase()).isEqualTo(plain.foeBase());
        assertThat(RULES.fight(dept("sales"), 1, 0, FIRST, Map.of("quick", 3)).fullTaps()).isEqualTo(plain.fullTaps() - 6);
        assertThat(RULES.fight(dept("sales"), 1, 0, FIRST, Map.of("weak", 1)).foeCards()).isEmpty();   // 인턴은 카드가 한 장: 빈틈을 찍으면 없다
        assertThat(RULES.firstCards(Map.of("kit", 1))).containsExactly("blade", "hold", "shadow");
        assertThat(RULES.stars(3, 1, Map.of())).isEqualTo(4);
        assertThat(RULES.stars(3, 2, Map.of("star", 2))).isEqualTo(7);
    }

    @Test
    @DisplayName("패시브 배우기: 앞 노드를 배워야 다음이 열리고, 별이 넉넉해야 하고, 다 배우면 더 못 배운다. 쓴 별을 센다")
    void passiveTree() {
        assertThat(RULES.canLearn(Map.of(), 0, "tough")).isFalse();
        assertThat(RULES.canLearn(Map.of(), 1, "tough")).isTrue();
        assertThat(RULES.canLearn(Map.of(), 9, "vigor")).isFalse();
        assertThat(RULES.canLearn(Map.of("tough", 1), 9, "vigor")).isTrue();
        assertThat(RULES.canLearn(Map.of("tough", 5), 99, "tough")).isFalse();
        assertThat(RULES.canLearn(Map.of(), 99, "없는것")).isFalse();
        assertThat(RULES.nextCost(Map.of("tough", 2), "tough")).isEqualTo(2);
        assertThat(RULES.nextCost(Map.of("wide", 1), "wide")).isNull();
        assertThat(RULES.spentStars(Map.of("tough", 3, "kit", 1))).isEqualTo(1 + 1 + 2 + 1);
        assertThat(RULES.level(Map.of("tough", 99), "tough")).isEqualTo(5);
    }

    @Test
    @DisplayName("고를 카드: 성질이 다른 세 장(빠름 · 역전 · 마무리, 넓은 눈이면 한 장 더) · 안 가진 것 · 몸에 맞는 것만 · 같은 씨앗이면 같은 카드 · 행운은 흔한 등급을 줄인다")
    void offer() {
        List<String> three = RULES.offer(1, "rabbit", FIRST, Map.of());
        assertThat(three).hasSize(3).doesNotHaveDuplicates().doesNotContainAnyElementsOf(FIRST);
        for (long seed = 0; seed < 200; seed++) {
            assertThat(RULES.offer(seed, "rabbit", FIRST, Map.of())).extracting(RULES::kind).as("씨앗 %d", seed).containsExactly("fast", "turn", "heavy");
            assertThat(RULES.offer(seed, "tiger", List.of(), Map.of())).extracting(RULES::kind).containsExactly("fast", "turn", "heavy");
        }
        // 한 성질을 거의 다 가졌어도(빠름은 몸에 맞는 것이 가장 적다) 세 장이 나온다
        List<String> fastOwned = List.of("scribble", "skB", "blade", "stC", "shadow", "confuse", "dash", "shortcut");
        assertThat(RULES.offer(3, "rabbit", fastOwned, Map.of())).extracting(RULES::kind).containsExactly("fast", "turn", "heavy");   // 남은 빠름: 소환
        assertThat(RULES.offer(1, "rabbit", FIRST, Map.of())).isEqualTo(three);
        assertThat(RULES.offer(1, "rabbit", FIRST, Map.of("wide", 1))).hasSize(4);
        for (long seed = 0; seed < 200; seed++) {
            for (String id : RULES.offer(seed, "rabbit", List.of(), Map.of())) {
                String body = CATALOG.sticker(id).orElseThrow().body();
                assertThat(body == null || body.equals("QUAD")).as("토끼에게 %s (%s)", id, body).isTrue();
            }
        }
        assertThat(commons(3)).isLessThan(commons(0));
    }

    private static int commons(int luck) {
        int n = 0;
        for (long seed = 0; seed < 400; seed++) {
            String first = RULES.offer(seed, "rabbit", List.of(), Map.of("luck", luck)).get(0);
            if (RULES.card(first).grade().equals("c")) n++;
        }
        return n;
    }

    @Test
    @DisplayName("침공은 하루에 한 번, 저녁 8시에 온다: 30분 넘게 남은 가장 가까운 8시. 간격을 정해 주면(로컬 · 테스트) 그만큼 뒤에")
    void daily() {
        LocalDateTime eight = LocalDateTime.of(2026, 12, 6, 20, 0);
        assertThat(RULES.nextInvasion(LocalDateTime.of(2026, 12, 6, 10, 0), 0)).isEqualTo(eight);
        assertThat(RULES.nextInvasion(LocalDateTime.of(2026, 12, 6, 19, 29), 0)).isEqualTo(eight);
        assertThat(RULES.nextInvasion(LocalDateTime.of(2026, 12, 6, 19, 30), 0)).isEqualTo(eight.plusDays(1));   // 30분도 안 남았다: 내일
        assertThat(RULES.nextInvasion(LocalDateTime.of(2026, 12, 6, 20, 5), 0)).isEqualTo(eight.plusDays(1));    // 오늘 것을 지켜 낸 뒤
        assertThat(RULES.nextInvasion(LocalDateTime.of(2026, 12, 7, 9, 0), 0)).isEqualTo(eight.plusDays(1));     // 어제 것을 아침에 지켜 냈으면 오늘 저녁에 또 온다
        assertThat(RULES.nextInvasion(LocalDateTime.of(2026, 12, 6, 10, 0), 100)).isEqualTo(LocalDateTime.of(2026, 12, 6, 10, 1, 40));
    }

    @Test
    @DisplayName("덤 침공: 사흘에 한 번쯤, 낮 10시 ~ 저녁 6시 사이에. 같은 사람 · 같은 날이면 같은 답. 패시브 late 는 더 자주 오게 한다")
    void bonusDays() {
        LocalDate d0 = LocalDate.of(2026, 12, 6);
        int came = 0, cameLate = 0;
        for (int i = 0; i < 600; i++) {
            LocalDateTime at = RULES.bonusAt(42L, d0.plusDays(i), Map.of());
            assertThat(RULES.bonusAt(42L, d0.plusDays(i), Map.of())).isEqualTo(at);
            if (at != null) {
                came++;
                assertThat(at.toLocalDate()).isEqualTo(d0.plusDays(i));
                assertThat(at.getHour()).isBetween(10, 17);
            }
            if (RULES.bonusAt(42L, d0.plusDays(i), Map.of("late", 3)) != null) cameLate++;
        }
        assertThat(came).isBetween(150, 250);         // 0.33
        assertThat(cameLate).isBetween(320, 440);     // 0.63
        assertThat(RULES.bonusAt(43L, d0, Map.of()) == null && RULES.bonusAt(44L, d0, Map.of()) == null && RULES.bonusAt(45L, d0, Map.of()) == null
                && RULES.bonusAt(46L, d0, Map.of()) == null && RULES.bonusAt(47L, d0, Map.of()) == null && RULES.bonusAt(48L, d0, Map.of()) == null
                && RULES.bonusAt(49L, d0, Map.of()) == null && RULES.bonusAt(50L, d0, Map.of()) == null && RULES.bonusAt(51L, d0, Map.of()) == null
                && RULES.bonusAt(52L, d0, Map.of()) == null && RULES.bonusAt(53L, d0, Map.of()) == null && RULES.bonusAt(54L, d0, Map.of()) == null).as("사람마다 오는 날이 다르다").isFalse();
        assertThat(RULES.depts()).contains(RULES.bonusDept(42L, d0));
    }

    @Test
    @DisplayName("덤 침공의 보상 카드: 열 번에 세 번쯤 열리고, 높은 등급(r · sr)에서만 · 안 가진 것 · 몸에 맞는 것으로 세 장까지")
    void bonusCards() {
        int opened = 0;
        for (long seed = 0; seed < 600; seed++) {
            List<String> offer = RULES.bonusOffer(seed, "rabbit", FIRST, Map.of());
            assertThat(RULES.bonusOffer(seed, "rabbit", FIRST, Map.of())).isEqualTo(offer);
            if (offer.isEmpty()) continue;
            opened++;
            assertThat(offer).hasSizeLessThanOrEqualTo(3).doesNotHaveDuplicates().doesNotContainAnyElementsOf(FIRST);
            for (String id : offer) {
                assertThat(RULES.card(id).grade()).isIn("r", "sr");
                String body = CATALOG.sticker(id).orElseThrow().body();
                assertThat(body == null || body.equals("QUAD")).isTrue();
            }
        }
        assertThat(opened).isBetween(130, 230);   // 0.3
        assertThat(RULES.bonusInk()).isEqualTo(20);
    }

    @Test
    @DisplayName("밤(11시 ~ 아침 8시)에 걸린 침공은 아침 8시로 민다")
    void quiet() {
        LocalDateTime day = LocalDateTime.of(2026, 12, 3, 22, 59);
        assertThat(RULES.afterQuiet(day)).isEqualTo(day);
        assertThat(RULES.afterQuiet(LocalDateTime.of(2026, 12, 3, 8, 0))).isEqualTo(LocalDateTime.of(2026, 12, 3, 8, 0));
        assertThat(RULES.afterQuiet(LocalDateTime.of(2026, 12, 3, 23, 0))).isEqualTo(LocalDateTime.of(2026, 12, 4, 8, 0));
        assertThat(RULES.afterQuiet(LocalDateTime.of(2026, 12, 3, 3, 30))).isEqualTo(LocalDateTime.of(2026, 12, 3, 8, 0));
    }

    @Test
    @DisplayName("표: 내 단계 × 지켜 낸 횟수마다 카드 몇 장을 터뜨려야 이기나 (카드는 처음 두 장에 지킬 때마다 흔한 것 한 장씩)")
    void table() {
        List<String> deck = List.of("blade", "hold", "shadow", "sip", "sameInk", "giant", "bet", "border");
        List<String> rows = new ArrayList<>();
        for (int stage = 0; stage < 3; stage++) {
            for (int wins : new int[]{0, 1, 2, 3, 5, 7, 9}) {
                Fight f = RULES.fight(RULES.dept(1L, 1, wins), stage, wins, deck.subList(0, Math.min(8, 2 + wins)), Map.of());
                Integer need = null;
                for (int j = 0; j <= f.cards().size() && need == null; j++) {
                    if (InvasionRules.result(f, j == 0 ? 0 : InvasionRules.thresholds(f.cards(), f.fullTaps())[j - 1]).won()) need = j;
                }
                InvasionRules.Result none = InvasionRules.result(f, 0), all = InvasionRules.result(f, 999);
                rows.add("단계 " + stage + " · " + RULES.dept(f.deptId()).name() + " " + RULES.rank(wins) + ": 응원 없이 " + none.myPow() + " 대 " + none.foePow()
                        + " → 다 터뜨리면 " + all.myPow() + " 대 " + all.foePow() + " · " + (need == null ? "못 이김" : need == 0 ? "응원 없이도 이김" : "카드 " + need + "장부터 이김"));
            }
        }
        System.out.println(String.join("\n", rows));
        assertThat(rows).hasSize(21);
        // 완성작도 언젠가는 잡혀간다
        Fight far = RULES.fight(dept("lab"), 2, 30, deck, Map.of());
        assertThat(InvasionRules.result(far, 999).won()).isFalse();
    }

    @Test
    void 세_합으로_나눈_판_빠름은_1합_역전은_2합_마무리는_결판() {
        // 프론트 cheer.ts 의 makeActs · actsResult 와 같은 값 (fakeInvasion.test.ts 의 같은 예)
        Fight f = RULES.fight(dept("lab"), 2, 7, List.of("blade", "hold", "giant", "shadow", "sip", "sameInk", "border", "bet"), Map.of());
        assertThat(f.acts()).extracting(InvasionRules.Act::name).containsExactly("1합", "2합", "결판");
        // 내 카드 · 악당 카드가 빠짐없이 한 번씩 들어간다
        assertThat(f.acts().stream().flatMap(a -> a.mine().stream()).sorted().toList()).containsExactlyElementsOf(java.util.stream.IntStream.range(0, f.cards().size()).boxed().toList());
        assertThat(f.acts().stream().flatMap(a -> a.foe().stream()).toList()).containsExactlyElementsOf(java.util.stream.IntStream.range(0, f.foeCards().size()).boxed().toList());
        for (InvasionRules.Act a : f.acts()) {
            for (int i : a.mine()) assertThat(f.cards().get(i).kind()).isEqualTo(List.of("fast", "turn", "heavy").get(f.acts().indexOf(a)));
            assertThat(a.windowMs()).isEqualTo(a.mine().isEmpty() ? 0 : Math.min(5000, 3000 + 500 * a.mine().size()));
            assertThat(a.fullTaps()).isEqualTo(a.mine().isEmpty() ? 0 : (int) Math.round(5 + 1.5 * a.mine().stream().mapToInt(i -> f.cards().get(i).weight()).sum()));
        }
        // 악당의 버릇: 영업부는 앞의 두 합, 수거부는 뒤의 두 합, 연구소는 고르게
        assertThat(List.of(0, 1, 2, 3).stream().map(i -> InvasionRules.foeActOf("early", i, 4)).toList()).containsExactly(0, 0, 1, 1);
        assertThat(List.of(0, 1, 2, 3).stream().map(i -> InvasionRules.foeActOf("late", i, 4)).toList()).containsExactly(1, 1, 2, 2);
        assertThat(List.of(0, 1, 2).stream().map(i -> InvasionRules.foeActOf("even", i, 3)).toList()).containsExactly(0, 1, 2);
        // 카드가 적은 판은 합도 적다: 처음(검기 · 버티기, 인턴 한 장) = 두 합
        Fight first = RULES.fight(dept("sales"), 0, 0, List.of("blade", "hold"), Map.of());
        assertThat(first.acts()).extracting(InvasionRules.Act::name).containsExactly("1합", "결판");
        assertThat(first.acts().get(0).mine()).containsExactly(0);
        assertThat(first.acts().get(0).foe()).containsExactly(0);
        assertThat(first.acts().get(1).mine()).containsExactly(1);
    }

    @Test
    void 세_합의_끝_합마다_악당이_먼저_쓰고_나는_그_합에서_두드린_만큼() {
        Fight f = RULES.fight(dept("sales"), 0, 0, List.of("blade", "hold"), Map.of());
        int foe = f.foeBase() + f.foeCards().stream().mapToInt(InvasionRules.FoeCard::plus).sum();
        InvasionRules.Card blade = f.cards().get(0), hold = f.cards().get(1);
        // 가만히 있으면 악당만 쓴다
        assertThat(InvasionRules.actsResult(f, List.of())).isEqualTo(new InvasionRules.Result(0, f.myBase(), foe, false));
        assertThat(InvasionRules.actsResult(f, null).burst()).isZero();
        // 1합에서 아무리 두드려도 결판의 카드는 터지지 않는다
        assertThat(InvasionRules.actsResult(f, List.of(99, 0))).isEqualTo(new InvasionRules.Result(1, f.myBase() + blade.plus(), foe, f.myBase() + blade.plus() >= foe));
        // 다 터뜨림: 역전 카드(버티기)는 그 합에서 내가 밀리고 있으면 큰 숫자
        int afterBlade = f.myBase() + blade.plus();
        int gain = afterBlade < foe ? hold.behind() : hold.plus();
        assertThat(InvasionRules.actsResult(f, List.of(99, 99))).isEqualTo(new InvasionRules.Result(2, afterBlade + gain, foe, afterBlade + gain >= foe));
        // 사람이 낼 수 없는 연타는 깎는다: 합마다 그 합의 응원 시간만큼, 모두 합쳐 흐른 시간만큼 (뒤의 합부터)
        InvasionRules.Act a0 = f.acts().get(0), a1 = f.acts().get(1);
        assertThat(RULES.capActTaps(f, List.of(9999, 9999), 60_000)).containsExactly(RULES.actTapCap(a0), RULES.actTapCap(a1));
        assertThat(RULES.capActTaps(f, List.of(10, 10), 0)).containsExactly(0, 0);
        assertThat(RULES.capActTaps(f, List.of(10, 10), 600)).containsExactly(10, 2);   // 0.6초 = 12번까지
        assertThat(RULES.capActTaps(f, java.util.Arrays.asList(-5, null), 60_000)).containsExactly(0, 0);
        assertThat(RULES.capActTaps(f, null, 60_000)).containsExactly(0, 0);
    }

    @Test
    void 세_합의_패시브_긴_응원은_합마다_시간을_빠른_손은_합마다_연타를_줄인다() {
        Fight plain = RULES.fight(dept("sales"), 0, 0, List.of("blade", "hold"), Map.of());
        Fight eased = RULES.fight(dept("sales"), 0, 0, List.of("blade", "hold"), Map.of("tough", 2, "quick", 1));
        for (int a = 0; a < plain.acts().size(); a++) {
            assertThat(eased.acts().get(a).windowMs()).isEqualTo(plain.acts().get(a).windowMs() + 800);
            assertThat(eased.acts().get(a).fullTaps()).isEqualTo(Math.max(1, plain.acts().get(a).fullTaps() - 2));
        }
    }
}
