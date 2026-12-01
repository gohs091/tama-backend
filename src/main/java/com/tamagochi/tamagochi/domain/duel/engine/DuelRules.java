package com.tamagochi.tamagochi.domain.duel.engine;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 카드 듀얼의 임시 숫자 (프론트 판정 40판 = 계산판 sim40 과 같은 값). 밸런스를 다시 잡으면 프론트 계산판 · 기대값 파일과 함께 여기를 바꾸고 {@link #RULE_VERSION} 을 올린다.
 * 출처 (tama-frontend src/duel/dev): duelCore.ts 의 DUEL_RULE_DRAFT · DUEL_CARD_NAMES · DUEL_CARD_ICONS,
 * effects.ts 의 EFFECT_RULE, skillRules.ts 의 SKILL_RULE, duelBrain.ts 의 PLANS · BRAIN.
 * 기대값 파일(reference-duels-40.json)의 rule 과 같은지 DuelReferenceTest 가 본다.
 */
public final class DuelRules {

    private DuelRules() {}

    /** 읽기 전용 표. null 열쇠로 찾아도 예외 없이 null (Map.of 는 null 열쇠에 예외를 던진다) */
    static <K, V> Map<K, V> nullSafe(Map<K, V> m) {
        return Collections.unmodifiableMap(new java.util.HashMap<>(m));
    }

    /** 판정 규칙 판 (계산판 번호. 40: 딱지를 번갈아 켠다) */
    public static final String RULE_VERSION = "40";

    /** 턴 플레이어(먼저 켜거나 넘기는 쪽)를 정하는 법: ALT 턴마다 번갈아 · LOSER 지난 턴에 진 쪽 · WINNER 이긴 쪽 (1턴은 운, 아무도 잃지 않은 턴 뒤는 번갈아) */
    public enum Lead { ALT, LOSER, WINNER }

    /** 켜기가 끝나는 법: BOTH 두 쪽이 잇달아 넘기면 · LEAD 턴 플레이어가 넘기면 (상대가 한 번이라도 고른 뒤) */
    public enum ArmEnd { BOTH, LEAD }

    /** 주인 결정(2026-12-01): 이긴 쪽이 먼저 내보이고 진 쪽이 보고 맞선다 */
    public static final Lead LEAD = Lead.WINNER;
    /** 운의 자리: 1턴의 턴 플레이어 */
    public static final int LEAD_SALT = 61;
    public static final ArmEnd END = ArmEnd.BOTH;

    public static final int START_LIFE = 100;
    public static final int MEM_START = 30, MEM_INCOME = 5, MEM_CAP = 40, MEM_LOSE_BONUS = 5;
    public static final int SUMMON_POWER = 65;
    public static final int DASH_TURNS = 2;
    public static final int LAP = 10;
    public static final int MAX_TURNS = 60;
    public static final int FACTION_DISCOUNT = 5;
    public static final int DISCOUNT_FROM = 10;
    /** 방어가 필살기를 막을 때 그래도 들어가는 몫 [막는 쪽이 낙서 · 스케치 · 완성작] */
    public static final double[] GUARD_LEAK = {0.5, 0, 0};
    public static final int BORDER_FLOOR = 6;
    public static final int ICE_REST = 3;
    public static final int POISON_TURNS = 2;
    public static final int CURSE_TURNS = 3;
    public static final int RUST_MAX = 3;
    public static final int FUSION_BELOW = 936, FUSION_WINNER_LOSS = 30, FUSION_EXTRA_LOSS = 5;
    public static final int CONFUSE_SALT = 31, SUMMON_SALT = 50, FUSION_SALT = 77;
    /** 계열 면역: 그 상태 이상이 안 듣는 계열 */
    public static final Map<String, String> IMMUNE = DuelRules.nullSafe(Map.of("poison", "plant", "rust", "steel", "curse", "ghost", "ice", "ice"));

    /**
     * 스티커 하나의 규칙. c 값 · cd 쉬는 턴 · max 최대 횟수(0은 제한 없음) · p 효과 크기 · p2 둘째 크기 · life 배수진 금 · need 수집가 조건
     * passive 늘 붙음 · body 이 몸만 · f 진영(값 할인) · to 자세가 바꾸는 타입 · sk 기술 바꾸기가 바꾸는 기술 · kind
     */
    public record CardRule(int c, int cd, int max, Double p, Double p2, Integer life, Integer need, boolean passive,
                           String body, String f, String to, String sk, String kind) {}

    private static CardRule card(int c, int cd, int max, Double p, boolean passive, String body, String f) {
        return new CardRule(c, cd, max, p, null, null, null, passive, body, f, null, null, null);
    }

    private static CardRule kind(int c, int cd, int max, Double p, boolean passive, String body, String kind) {
        return new CardRule(c, cd, max, p, null, null, null, passive, body, null, null, null, kind);
    }

    public static final Map<String, CardRule> CARDS;

    static {
        Map<String, CardRule> m = new LinkedHashMap<>();
        m.put("evo", card(0, 0, 0, null, true, null, null));
        m.put("border", card(5, 0, 0, 10.0, false, null, "ns"));
        m.put("eraser", card(0, 1, 3, null, false, null, "me"));
        m.put("giant", card(20, 1, 0, 30.0, false, null, "jt"));
        m.put("poison", card(5, 2, 0, 6.0, false, null, "ns"));
        m.put("rust", card(0, 0, 3, 6.0, false, null, "me"));
        m.put("curse", card(10, 2, 0, 0.15, false, null, "ds"));
        m.put("ice", card(0, 2, 3, null, false, null, "ds"));
        m.put("blade", card(5, 0, 0, 15.0, true, null, "jt"));
        m.put("shadow", card(5, 1, 0, 10.0, false, null, "ds"));
        m.put("summon", card(15, 0, 1, null, false, null, "ns"));
        m.put("nemesis", card(15, 1, 0, 1.5, false, null, "ds"));
        m.put("triple", card(5, 0, 0, 1.2, true, null, "me"));
        m.put("glide", card(10, 0, 0, 5.0, true, "FLY", "jt"));
        m.put("push", card(0, 0, 0, 0.5, true, "TANK", "me"));
        m.put("dash", card(0, 0, 0, 15.0, true, "QUAD", "ns"));
        m.put("slide", card(0, 0, 2, null, false, "LEGLESS", "ds"));
        m.put("stA", new CardRule(15, 1, 0, null, null, null, null, false, null, "jt", "A", null, null));
        m.put("stB", new CardRule(5, 1, 0, null, null, null, null, false, null, "ns", "B", null, null));
        m.put("stC", new CardRule(5, 1, 0, null, null, null, null, false, null, "ds", "C", null, null));
        m.put("fusion", card(0, 0, 0, 60.0, true, null, "me"));
        m.put("skA", new CardRule(10, 1, 3, null, null, null, null, false, null, null, null, "A", "sticker"));
        m.put("skB", new CardRule(10, 1, 3, null, null, null, null, false, null, null, null, "B", "sticker"));
        m.put("skC", new CardRule(10, 2, 2, null, null, null, null, false, null, null, null, "C", "sticker"));
        m.put("hold", kind(0, 0, 1, 0.5, false, null, "sticker"));
        m.put("shortcut", kind(0, 0, 0, 0.5, true, null, "sticker"));
        m.put("scribble", kind(5, 0, 0, 1.3, false, null, "sticker"));
        m.put("mirror", kind(10, 2, 2, null, false, null, "sticker"));
        m.put("confuse", kind(0, 1, 3, null, false, null, "sticker"));
        m.put("bet", kind(5, 2, 2, 2.0, false, null, "sticker"));
        m.put("sip", kind(5, 1, 3, 1.0, false, null, "sticker"));
        m.put("lastStand", new CardRule(0, 0, 0, 15.0, null, 20, null, true, null, null, null, null, "sticker"));
        m.put("sameInk", new CardRule(0, 0, 0, 10.0, 20.0, null, null, true, null, null, null, null, "sticker"));
        m.put("collector", new CardRule(0, 0, 0, 15.0, null, null, 1, false, null, null, null, null, "sticker"));
        m.put("tool", kind(0, 2, 2, null, false, "HUMAN", "body"));
        m.put("roar", kind(0, 0, 2, 99.0, false, "DINO", "body"));
        CARDS = Collections.unmodifiableMap(m);
    }

    /** 스티커 규칙 (모르는 id 면 예외: 가방은 판정이 아는 스티커만 들고 와야 한다) */
    public static CardRule card(String id) {
        CardRule c = CARDS.get(id);
        if (c == null) throw new IllegalArgumentException("판정이 모르는 스티커: " + id);
        return c;
    }

    /** 가방에 넣을 수 있는 스티커 (진화 · 합체 진화는 가방에 넣지 않는다) */
    public static boolean bagCard(String id) {
        return id != null && CARDS.containsKey(id) && !"evo".equals(id) && !"fusion".equals(id);
    }

    public static final Map<String, String> CARD_NAMES = DuelRules.nullSafe(Map.ofEntries(
            Map.entry("evo", "진화"), Map.entry("border", "테두리"), Map.entry("eraser", "지우개"), Map.entry("giant", "거인 사냥"),
            Map.entry("poison", "독 바르기"), Map.entry("rust", "부식 바르기"), Map.entry("curse", "저주 걸기"), Map.entry("ice", "얼음으로 바꾸기"),
            Map.entry("blade", "검기"), Map.entry("shadow", "그림자"), Map.entry("summon", "소환"), Map.entry("nemesis", "천적"),
            Map.entry("triple", "삼단 변신"), Map.entry("glide", "활공"), Map.entry("push", "밀어붙이기"), Map.entry("dash", "네발 달리기"),
            Map.entry("slide", "미끄러지기"), Map.entry("stA", "수비 자세"), Map.entry("stB", "균형 자세"), Map.entry("stC", "공격 자세"),
            Map.entry("fusion", "합체 진화"), Map.entry("skA", "한 방 모으기"), Map.entry("skB", "톡톡 치기"), Map.entry("skC", "웅크리기"),
            Map.entry("hold", "버티기"), Map.entry("shortcut", "지름길"), Map.entry("scribble", "끄적끄적"), Map.entry("mirror", "거울"),
            Map.entry("confuse", "혼란 가루"), Map.entry("bet", "한 판 걸기"), Map.entry("sip", "쪽쪽"), Map.entry("lastStand", "배수진"),
            Map.entry("sameInk", "같은 색 덧칠"), Map.entry("collector", "수집가"), Map.entry("tool", "도구 쓰기"), Map.entry("roar", "쿵쿵 포효")));

    public static final Map<String, String> CARD_ICONS = DuelRules.nullSafe(Map.ofEntries(
            Map.entry("evo", "🌱"), Map.entry("triple", "🦋"), Map.entry("fusion", "🌈"), Map.entry("stA", "🛡️"), Map.entry("stB", "🍃"),
            Map.entry("stC", "🔥"), Map.entry("eraser", "🧽"), Map.entry("ice", "🧊"), Map.entry("poison", "🍄"), Map.entry("rust", "🔩"),
            Map.entry("curse", "🔮"), Map.entry("giant", "🏹"), Map.entry("blade", "✨"), Map.entry("shadow", "🌙"), Map.entry("nemesis", "🎯"),
            Map.entry("summon", "📯"), Map.entry("border", "🖍️"), Map.entry("glide", "🪽"), Map.entry("push", "🦏"), Map.entry("dash", "🐾"),
            Map.entry("slide", "🛝"), Map.entry("skA", "⚡"), Map.entry("skB", "👆"), Map.entry("skC", "🦔"), Map.entry("hold", "✊"),
            Map.entry("shortcut", "🛤️"), Map.entry("scribble", "✏️"), Map.entry("mirror", "🪞"), Map.entry("confuse", "💫"), Map.entry("bet", "🎲"),
            Map.entry("sip", "🧃"), Map.entry("lastStand", "🚩"), Map.entry("sameInk", "🎨"), Map.entry("collector", "🧺"), Map.entry("tool", "🔧"),
            Map.entry("roar", "🦖")));

    public static String cardName(String id) {
        return CARD_NAMES.getOrDefault(id, id);
    }

    // ── 고유 효과 (effects.ts 의 EFFECT_RULE) ──
    /** 하트가 적을 때의 금 */
    public static final int FX_LOW = 30;
    public static final int FX_COIN_SALT = 91, FX_JACK_SALT = 92;
    /** 덜 잃기의 바닥 */
    public static final int FX_FLOOR = 6;
    /** 등급별로 효과가 붙을 확률(%) */
    public static final Map<String, Integer> FX_ATTACH = DuelRules.nullSafe(Map.of("COMMON", 30, "RARE", 55, "LEGEND", 85));
    /** 등급별 단계 가중치 [단계 1, 2, 3] */
    public static final Map<String, int[]> FX_WEIGHT = DuelRules.nullSafe(Map.of("COMMON", new int[]{85, 15, 0}, "RARE", new int[]{40, 60, 0}, "LEGEND", new int[]{5, 50, 45}));
    /** 단계별로 깎는 기술 숫자(%) [단계 1, 2, 3] */
    public static final int[] FX_CUT = {1, 3, 5};
    /** 깎는 틀 (틀 id 또는 fxKey) */
    public static final Map<String, Integer> FX_CUT_ON = DuelRules.nullSafe(Map.of("coin-flip", 1, "regrow", 1));

    // ── 끄적이마다의 숫자 (skillRules.ts 의 SKILL_RULE) ──
    /** 모습별 기본 기술 숫자 [A, B, C] */
    public static final int[][] SKILL_BASE = {{36, 30, 24}, {54, 45, 36}, {78, 65, 52}};
    public static final Map<String, Integer> SKILL_GRADE = DuelRules.nullSafe(Map.of("COMMON", 10, "RARE", 20, "LEGEND", 30));
    public static final double INK_SCALE = 1.5;
    public static final int TWICE_UP = 15, TWICE_DOWN = 10;
    public static final double AURA = 0.7, GROW = 0.3, LEAN = 0.45;
    /** 잃는 하트 [낙서에게, 스케치에게, 완성작에게] (잉크 몫이 기운 쪽: A · B · C · even) */
    public static final Map<String, int[]> LOST_POINTS = DuelRules.nullSafe(Map.of("A", new int[]{40, 14, 6}, "B", new int[]{28, 24, 8}, "C", new int[]{20, 20, 20}, "even", new int[]{30, 20, 10}));
    public static final double NO_ZERO_BONUS = 1.25;
    public static final int[] EVO_BASE = {5, 10}, EVO_PER_OVR = {10, 20};
    public static final int EVO_MIN = 1;

    // ── 두뇌 (duelBrain.ts 의 PLANS · BRAIN) ──
    /** 작전의 무게 (정수: 하트의 1/100) */
    public record PlanWeights(int mem, int memLate, int myLow, int oppLow, int use, int waste, int strong, int strongLate, int match) {}

    public static final Map<String, PlanWeights> PLANS;

    static {
        Map<String, PlanWeights> m = new LinkedHashMap<>();
        m.put("allin", new PlanWeights(0, 0, -99, -99, 0, 0, 600, 600, 0));
        m.put("save", new PlanWeights(150, 0, 50, 40, 300, 30, 0, 600, 0));
        m.put("counter", new PlanWeights(50, 50, -99, -99, 100, 80, 0, 0, 600));
        PLANS = Collections.unmodifiableMap(m);
    }

    public static final List<String> PLAN_NAMES = List.of("allin", "save", "counter");

    public static final int BRAIN_FOE_ON = 60, BRAIN_UNKNOWN = 3, BRAIN_KILL = 6000, BRAIN_SECOND = 400, BRAIN_KEEP = 100,
            BRAIN_POISON = 300, BRAIN_RUST = 200, BRAIN_CURSE = 200, BRAIN_RAMP = 15, BRAIN_TOP = 60;
}
