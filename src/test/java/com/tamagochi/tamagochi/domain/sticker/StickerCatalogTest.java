package com.tamagochi.tamagochi.domain.sticker;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.tamagochi.tamagochi.domain.sticker.StickerCatalog.Pack;
import com.tamagochi.tamagochi.domain.sticker.StickerCatalog.Sticker;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 스티커 34장과 봉지 표(설계 3판 + 주인 결정 4판)의 데이터 테스트 */
class StickerCatalogTest {

    private final StickerCatalog catalog = StickerCatalog.load();
    private final Pack forest = catalog.pack("forest").orElseThrow();

    /**
     * 프론트 main(27749af) src/duel/dev/duelCore.ts 의 DUEL_RULE_DRAFT.cards(c · body · f) · DUEL_CARD_NAMES · DUEL_CARD_ICONS 를 옮겨 적은 것.
     * 프론트 값이 바뀌면 stickers.json 과 이 표를 같이 고친다
     */
    private static final Map<String, Object[]> FRONT = Map.ofEntries(
            Map.entry("border", new Object[]{"테두리", "🖍️", 5, null, "ns"}),
            Map.entry("eraser", new Object[]{"지우개", "🧽", 0, null, "me"}),
            Map.entry("giant", new Object[]{"거인 사냥", "🏹", 20, null, "jt"}),
            Map.entry("poison", new Object[]{"독 바르기", "🍄", 5, null, "ns"}),
            Map.entry("rust", new Object[]{"부식 바르기", "🔩", 0, null, "me"}),
            Map.entry("curse", new Object[]{"저주 걸기", "🔮", 10, null, "ds"}),
            Map.entry("ice", new Object[]{"얼음으로 바꾸기", "🧊", 0, null, "ds"}),
            Map.entry("blade", new Object[]{"검기", "✨", 5, null, "jt"}),
            Map.entry("shadow", new Object[]{"그림자", "🌙", 5, null, "ds"}),
            Map.entry("summon", new Object[]{"소환", "📯", 15, null, "ns"}),
            Map.entry("nemesis", new Object[]{"천적", "🎯", 15, null, "ds"}),
            Map.entry("triple", new Object[]{"삼단 변신", "🦋", 5, null, "me"}),
            Map.entry("glide", new Object[]{"활공", "🪽", 10, "FLY", "jt"}),
            Map.entry("push", new Object[]{"밀어붙이기", "🦏", 0, "TANK", "me"}),
            Map.entry("dash", new Object[]{"네발 달리기", "🐾", 0, "QUAD", "ns"}),
            Map.entry("slide", new Object[]{"미끄러지기", "🛝", 0, "LEGLESS", "ds"}),
            Map.entry("stA", new Object[]{"수비 자세", "🛡️", 15, null, "jt"}),
            Map.entry("stB", new Object[]{"균형 자세", "🍃", 5, null, "ns"}),
            Map.entry("stC", new Object[]{"공격 자세", "🔥", 5, null, "ds"}),
            Map.entry("skA", new Object[]{"한 방 모으기", "⚡", 10, null, null}),
            Map.entry("skB", new Object[]{"톡톡 치기", "👆", 10, null, null}),
            Map.entry("skC", new Object[]{"웅크리기", "🦔", 10, null, null}),
            Map.entry("hold", new Object[]{"버티기", "✊", 0, null, null}),
            Map.entry("shortcut", new Object[]{"지름길", "🛤️", 0, null, null}),
            Map.entry("scribble", new Object[]{"끄적끄적", "✏️", 5, null, null}),
            Map.entry("mirror", new Object[]{"거울", "🪞", 10, null, null}),
            Map.entry("confuse", new Object[]{"혼란 가루", "💫", 0, null, null}),
            Map.entry("bet", new Object[]{"한 판 걸기", "🎲", 5, null, null}),
            Map.entry("sip", new Object[]{"쪽쪽", "🧃", 5, null, null}),
            Map.entry("lastStand", new Object[]{"배수진", "🚩", 0, null, null}),
            Map.entry("sameInk", new Object[]{"같은 색 덧칠", "🎨", 0, null, null}),
            Map.entry("collector", new Object[]{"수집가", "🧺", 0, null, null}),
            Map.entry("tool", new Object[]{"도구 쓰기", "🔧", 0, "HUMAN", null}),
            Map.entry("roar", new Object[]{"쿵쿵 포효", "🦖", 0, "DINO", null}));

    @Test
    @DisplayName("스티커 34장: id · 이름 · 그림 · 값(연필심) · 몸 · 진영이 프론트의 표와 같다")
    void stickersMatchFrontend() {
        assertThat(catalog.stickers()).hasSize(34);
        assertThat(catalog.stickers().stream().map(Sticker::id).collect(Collectors.toSet())).isEqualTo(FRONT.keySet());
        for (Sticker s : catalog.stickers()) {
            Object[] f = FRONT.get(s.id());
            assertThat(s.name()).as(s.id()).isEqualTo(f[0]);
            assertThat(s.emoji()).as(s.id()).isEqualTo(f[1]);
            assertThat(s.cost()).as(s.id()).isEqualTo(f[2]);
            assertThat(s.body()).as(s.id()).isEqualTo(f[3]);
            assertThat(s.faction()).as(s.id()).isEqualTo(f[4]);
        }
    }

    @Test
    @DisplayName("등급: 기본 13(선물 5 + 봉지 8) · 별 10 · 반짝 7 · 무지개 4")
    void tierCounts() {
        Map<StickerTier, Long> byTier = catalog.stickers().stream().collect(Collectors.groupingBy(Sticker::tier, Collectors.counting()));
        assertThat(byTier).containsEntry(StickerTier.BASIC, 13L).containsEntry(StickerTier.STAR, 10L)
                .containsEntry(StickerTier.SHINY, 7L).containsEntry(StickerTier.RAINBOW, 4L);
        for (StickerTier t : StickerTier.values()) assertThat(catalog.tier(t)).isNotNull();
        assertThat(catalog.tier(StickerTier.RAINBOW).name()).isEqualTo("무지개");
    }

    @Test
    @DisplayName("숲 봉지 29장 + 첫 선물 5장 = 34장, 겹치지 않는다. 선물에는 몸 전용이 없다")
    void packAndStarterCoverAll() {
        assertThat(catalog.packs()).hasSize(1);
        assertThat(forest.contents()).hasSize(29);
        assertThat(catalog.starter().stickers()).hasSize(5);
        Set<String> pack = forest.contents().stream().map(Sticker::id).collect(Collectors.toSet());
        Set<String> starter = catalog.starter().stickers().stream().map(Sticker::id).collect(Collectors.toSet());
        assertThat(pack).doesNotContainAnyElementsOf(starter);
        Set<String> all = new HashSet<>(pack);
        all.addAll(starter);
        assertThat(all).hasSize(34);
        assertThat(starter).containsExactlyInAnyOrder("border", "scribble", "skB", "shadow", "lastStand");
        assertThat(catalog.starter().stickers()).allSatisfy(s -> assertThat(s.body()).isNull());
        assertThat(catalog.starter().coupons()).containsEntry("forest", 3);
        assertThat(StickerCatalog.tierCount(forest, StickerTier.BASIC)).isEqualTo(8);
    }

    @Test
    @DisplayName("등급 확률의 합은 1, 한 장씩 확률(29줄)의 합도 정확히 1. 기본 5% · 별 4% · 반짝 2.2% · 무지개 1.15%")
    void oddsSumToOne() {
        BigDecimal tiers = forest.tierOdds().values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(tiers.subtract(BigDecimal.ONE).abs()).isLessThanOrEqualTo(new BigDecimal("1e-9"));
        BigDecimal cards = forest.contents().stream().map(s -> StickerCatalog.chance(forest, s)).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(cards.compareTo(BigDecimal.ONE)).isZero();
        Map<StickerTier, String> one = Map.of(StickerTier.BASIC, "5%", StickerTier.STAR, "4%", StickerTier.SHINY, "2.2%", StickerTier.RAINBOW, "1.15%");
        for (Sticker s : forest.contents()) {
            assertThat(StickerCatalog.percent(StickerCatalog.chance(forest, s))).as(s.id()).isEqualTo(one.get(s.tier()));
        }
        assertThat(StickerCatalog.percent(StickerCatalog.tierChance(forest, StickerTier.RAINBOW))).isEqualTo("4.6%");
        assertThat(StickerCatalog.percent(StickerCatalog.tierChance(forest, StickerTier.SHINY))).isEqualTo("15.4%");
        assertThat(StickerCatalog.percent(StickerCatalog.tierChance(forest, StickerTier.STAR))).isEqualTo("40%");
    }

    @Test
    @DisplayName("값 셋(잉크 500 · 붉은 잉크 1 · 쿠폰 1), 잉크 하루 상한 없음, 1 · 5봉지, 천장 10봉지 뒤 둘째 장, 판 번호 5")
    void pricesAndRules() {
        assertThat(catalog.version()).isEqualTo(5);
        assertThat(catalog.changedAt()).isNotNull();
        assertThat(forest.size()).isEqualTo(2);
        assertThat(forest.noRepeat()).isTrue();
        assertThat(forest.priceOf(PackPay.INK)).isEqualTo(500);
        assertThat(forest.priceOf(PackPay.RED_INK)).isEqualTo(1);
        assertThat(forest.priceOf(PackPay.COUPON)).isEqualTo(1);
        assertThat(forest.inkDailyCap()).isNull();
        assertThat(forest.multi()).containsExactly(1, 5);
        assertThat(forest.pity()).isEqualTo(new StickerCatalog.Pity(StickerTier.RAINBOW, 10, 2));
        assertThat(catalog.dust().dupeOf(StickerTier.BASIC)).isEqualTo(1);
        assertThat(catalog.dust().costOf(StickerTier.BASIC)).isEqualTo(5);
        assertThat(catalog.dust().costOf(StickerTier.RAINBOW)).isEqualTo(60);
    }

    @Test
    @DisplayName("광장 덤 (5판): 쿠폰은 떨어지지 않는다(0% · 하루 0) · 스티커 3% · 하루 3장")
    void huntRules() {
        StickerCatalog.HuntRules h = catalog.hunt();
        assertThat(h.couponChance()).isEqualByComparingTo("0");
        assertThat(h.stickerChance()).isEqualByComparingTo("0.03");
        assertThat(h.couponDailyCap()).isZero();
        assertThat(h.stickerDailyCap()).isEqualTo(3);
        assertThat(h.couponPack()).isEqualTo("forest");
        assertThat(h.stickerFrom()).isEqualTo("forest");
    }

    // ── 깨진 표는 로딩이 거절한다

    private static ObjectNode read(String resource) throws Exception {
        try (InputStream in = StickerCatalog.class.getResourceAsStream(resource)) {
            return (ObjectNode) new ObjectMapper().readTree(in);
        }
    }

    private static ObjectNode forestOf(ObjectNode packs) {
        return (ObjectNode) packs.withArray("packs").get(0);
    }

    @Test
    @DisplayName("깨진 표: 확률 합이 1 이 아님 · 모르는 칸 · 등급이 다른 스티커 · 모르는 값 칸 · 없는 스티커는 거절한다. 상한 0 은 상한 없음")
    void rejectsBrokenTables() throws Exception {
        ObjectNode stickers = read(StickerCatalog.STICKERS);

        ObjectNode a = read(StickerCatalog.PACKS);
        ((ObjectNode) forestOf(a).get("tierOdds")).put("RAINBOW", 0.05);
        assertThatThrownBy(() -> StickerCatalog.parse(stickers, a)).hasMessageContaining("합이 1");

        ObjectNode b = read(StickerCatalog.PACKS);
        forestOf(b).put("discount", 10);
        assertThatThrownBy(() -> StickerCatalog.parse(stickers, b)).hasMessageContaining("모르는 칸");

        ObjectNode c = read(StickerCatalog.PACKS);
        ((com.fasterxml.jackson.databind.node.ArrayNode) forestOf(c).get("stickers").get("STAR")).add("mirror");
        assertThatThrownBy(() -> StickerCatalog.parse(stickers, c)).hasMessageContaining("RAINBOW");

        ObjectNode d = read(StickerCatalog.PACKS);
        ((ObjectNode) forestOf(d).get("price")).put("won", 1000);
        assertThatThrownBy(() -> StickerCatalog.parse(stickers, d)).hasMessageContaining("모르는 칸");

        ObjectNode e = read(StickerCatalog.PACKS);
        ((com.fasterxml.jackson.databind.node.ArrayNode) forestOf(e).get("stickers").get("STAR")).add("nope");
        assertThatThrownBy(() -> StickerCatalog.parse(stickers, e)).hasMessageContaining("없는 스티커");

        ObjectNode f = read(StickerCatalog.PACKS);
        forestOf(f).put("inkDailyCap", 0);
        assertThat(StickerCatalog.parse(stickers, f).pack("forest").orElseThrow().inkDailyCap()).isNull();

        ObjectNode g = read(StickerCatalog.PACKS);
        forestOf(g).put("inkDailyCap", 3);
        assertThat(StickerCatalog.parse(stickers, g).pack("forest").orElseThrow().inkDailyCap()).isEqualTo(3);
    }

    @Test
    @DisplayName("percent: 끝나는 소수는 반올림하지 않는다")
    void percentText() {
        assertThat(StickerCatalog.percent(new BigDecimal("0.0115"))).isEqualTo("1.15%");
        assertThat(StickerCatalog.percent(new BigDecimal("0.4"))).isEqualTo("40%");
        assertThat(StickerCatalog.percent(new BigDecimal("0.004"))).isEqualTo("0.4%");
        assertThat(StickerCatalog.percent(new BigDecimal("0.25"))).isEqualTo("25%");
        assertThat(StickerCatalog.percent(BigDecimal.ONE.divide(new BigDecimal(3), java.math.MathContext.DECIMAL64))).isEqualTo("33.3333%");
        assertThat(List.of(1)).isNotEmpty();
    }
}
