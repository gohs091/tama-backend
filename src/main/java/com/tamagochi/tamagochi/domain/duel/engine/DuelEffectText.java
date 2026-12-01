package com.tamagochi.tamagochi.domain.duel.engine;

import java.util.Map;

/**
 * 고유 효과의 한 줄 문장 (화면용. 판정은 이 글을 보지 않는다). 프론트 src/duel/dev/effectText.ts 를 옮긴 것이고 낱말은 모두 임시다.
 * 효과 후보 표(ink-effect-draft.json)의 text 와 같은 글이 나오는지 DuelEffectTextTest 가 후보 전부로 맞춰 본다.
 */
public final class DuelEffectText {

    private DuelEffectText() {}

    /** 잉크 계열 28가지의 화면 이름 */
    static final Map<String, String> INK_FAMILY_LABELS = DuelRules.nullSafe(Map.ofEntries(
            Map.entry("beast", "짐승"), Map.entry("fish", "물고기"), Map.entry("insect", "곤충"), Map.entry("scale", "비늘"), Map.entry("reptile", "파충류"),
            Map.entry("shadow", "그림자"), Map.entry("tentacle", "촉수"), Map.entry("ice", "서리"), Map.entry("marine", "바다짐승"), Map.entry("steel", "강철"),
            Map.entry("fire", "불씨"), Map.entry("mask", "복면"), Map.entry("junk", "고물"), Map.entry("ghost", "으스스"), Map.entry("bird", "새"),
            Map.entry("heraldry", "문장"), Map.entry("stardust", "별가루"), Map.entry("spirit", "정령"), Map.entry("crustacean", "껍데기"), Map.entry("primate", "원숭이"),
            Map.entry("plant", "풀"), Map.entry("flower", "꽃"), Map.entry("engine", "엔진"), Map.entry("clockwork", "태엽"), Map.entry("electric", "번개"),
            Map.entry("wind", "바람"), Map.entry("cosmic", "우주"), Map.entry("sweet", "달콤이")));
    /** 집 구역의 화면 이름 (프론트 data/characterTags.ts 의 FACTION_LABELS 의 name) */
    static final Map<String, String> REGION_LABELS = DuelRules.nullSafe(Map.ofEntries(
            Map.entry("nature-spirits", "정령의 숲"), Map.entry("deep-savers", "깊은 바다"), Map.entry("nightmare-soldiers", "유령의집"),
            Map.entry("wind-guardians", "계곡"), Map.entry("metal-empire", "기계 왕국"), Map.entry("virus-busters", "기사들의 성"),
            Map.entry("dragons-roar", "용 둥지"), Map.entry("jungle-troopers", "정글 기지"), Map.entry("dark-area", "어둠의 세계"),
            Map.entry("trash", "매립지"), Map.entry("space", "우주 정거장"), Map.entry("desert", "사막"), Map.entry("snowfield", "설원"),
            Map.entry("volcano", "화산"), Map.entry("candy-land", "과자나라"), Map.entry("ninja", "이가닌자의 마을"), Map.entry("magic-school", "마법학교")));
    static final Map<String, String> TYPE_LABELS = DuelRules.nullSafe(Map.of("A", "수비형", "B", "밸런스형", "C", "공격형"));
    private static final Map<String, String> BODY_WORDS = DuelRules.nullSafe(Map.of("QUAD", "네발", "FLY", "큰 날개", "HUMAN", "사람형", "LEGLESS", "다리 없는", "DINO", "공룡 두발", "TANK", "바퀴"));
    private static final Map<String, String> STATUS_WORDS = DuelRules.nullSafe(Map.of("poison", "독", "rust", "부식", "curse", "저주", "ice", "얼음", "chaos", "카오스",
            "all", "나쁜 상태(독 · 부식 · 저주 · 얼음 · 카오스)"));
    private static final Map<String, String> RATIO_WORDS = DuelRules.nullSafe(Map.of("1/3", "3분의 1", "1/2", "절반", "2/3", "3분의 2"));
    private static final Map<String, String> STAGE_WORDS = DuelRules.nullSafe(Map.of("doodle", "낙서", "sketch", "스케치", "complete", "완성작", "up", "나보다 더 자란"));

    /** 마지막 글자의 받침 번호 (0이면 받침 없음, 8이면 ㄹ). 한글이 아니면 0 */
    static int jong(String word) {
        if (word == null || word.isEmpty()) return 0;
        char c = word.charAt(word.length() - 1);
        return c >= 0xAC00 && c <= 0xD7A3 ? (c - 0xAC00) % 28 : 0;
    }

    private static String eulReul(String w) {
        return w + (jong(w) != 0 ? "을" : "를");
    }

    private static String euRo(String w) {
        return w + (jong(w) == 0 || jong(w) == 8 ? "로" : "으로");
    }

    private static String iGa(String w) {
        return jong(w) != 0 ? "이" : "가";
    }

    private static String nz(Object v) {
        return v == null ? "undefined" : String.valueOf(v);
    }

    static String inkFamilyName(String k) {
        return k == null || k.isEmpty() ? "" : INK_FAMILY_LABELS.getOrDefault(k, k);
    }

    static String regionName(String k) {
        return k == null || k.isEmpty() ? "" : REGION_LABELS.getOrDefault(k, k);
    }

    private static String card(String id) {
        return id == null || id.isEmpty() ? "" : DuelRules.CARD_NAMES.getOrDefault(id, id);
    }

    private static String or(String v, String d) {
        return v == null ? d : v;
    }

    /** 효과 한 줄 (가방 화면 · 듀얼 화면의 상세) */
    public static String text(DuelFx f) {
        String x = nz(f.x());
        switch (f.t()) {
            case "fam-bane": return inkFamilyName(f.family()) + " 친구를 만나면 더 세져요 (위력 +" + x + ")";
            case "fam-shield": return inkFamilyName(f.family()) + " 친구에게 지면 덜 아파요 (하트 " + x + " 덜 잃음)";
            case "body-lock": {
                String c = card(DuelEffects.BODY_STK.get(or(f.body(), "")));
                return or(BODY_WORDS.get(or(f.body(), "")), nz(f.body())) + " 친구의 '" + c + "'" + iGa(c) + " 나한테는 안 통해요";
            }
            case "region-rival": return regionName(f.region()) + "에서 온 친구를 이기면 더 아프게 해요 (상대 하트 " + x + " 더 잃음)";
            case "type-bane": return TYPE_LABELS.get(DuelEffects.TYPE_KEY.get(or(f.type(), "bal"))) + " 친구를 만나면 더 세져요 (위력 +" + x + ")";
            case "stage-bane": return STAGE_WORDS.get(or(f.stage(), "up")) + " 친구를 이기면 신나서 기운이 나요 (하트 +" + x + ")";
            case "evo-heal": return "하트가 줄어 있을 때 이 모습으로 진화하면 기운이 나요 (하트 +" + x + ", 한 판에 한 번)";
            case "win-heal": return "이기면 기운이 조금 돌아와요 (하트 +" + x + ")";
            case "soft-fall": return "져도 덜 아파요 (하트 " + x + " 덜 잃음)";
            case "thorns": return "나를 이긴 친구도 따끔해요 (상대 하트 " + x + " 잃음)";
            case "bounce-back": return "져서 낙서로 돌아가도 금방 다시 자라요 (이 모습으로 다시 진화할 때 연필심 " + x + " 덜 냄)";
            case "regrow": return "이 모습이면 " + nz(f.n()) + "턴째부터 턴마다 기운이 돋아요 (하트 +" + x + ")";
            case "sticker-damp":
                return "0".equals(f.ratio()) ? "상대가 스티커로 올린 힘이 나한테는 안 통해요"
                        : "상대가 스티커로 올린 힘을 " + euRo(or(RATIO_WORDS.get(or(f.ratio(), "")), or(f.ratio(), ""))) + " 줄여요";
            case "status-touch": {
                String s = or(STATUS_WORDS.get(or(f.status(), "")), or(f.status(), ""));
                String once = f.turns() != null && f.turns() == 1 ? " (한 턴 동안)" : "";
                if ("lose".equals(f.when())) return "나를 이긴 친구에게 " + eulReul(s) + " 남겨요" + once;
                return ("first".equals(f.when()) ? "첫 턴" : "이긴 턴") + "에 상대에게 " + eulReul(s) + " 묻혀요" + once;
            }
            case "status-proof": return or(STATUS_WORDS.get(or(f.status(), "")), nz(f.status())) + "에 걸리지 않아요";
            case "sticker-seal": {
                String c = card(f.sticker());
                return "상대의 '" + c + "'" + iGa(c) + " 나한테는 안 통해요";
            }
            case "sticker-burn": {
                String c = card(f.sticker());
                String what = "any".equals(f.sticker()) ? "가방 맨 뒤 스티커를" : "가방의 '" + c + "'" + (jong(c) != 0 ? "을" : "를");
                return "질 것 같은 턴에 " + what + " 버리고 크게 한 방! (위력 +" + x + ", 한 판에 한 번)";
            }
            case "sticker-buddy": {
                String c = card(f.sticker());
                return "가방에 '" + c + "'" + iGa(c) + " 있으면 더 세져요 (위력 +" + x + ")";
            }
            case "sticker-boost": {
                if ("any".equals(f.sticker())) return "cd".equals(f.how()) ? "내 스티커들이 한 턴씩 덜 쉬어요" : "횟수가 정해진 내 스티커를 한 번씩 더 쓸 수 있어요";
                String c = card(f.sticker());
                return "cd".equals(f.how()) ? "내 '" + c + "'" + iGa(c) + " 한 턴 덜 쉬어요" : "내 '" + c + "'" + (jong(c) != 0 ? "을" : "를") + " 한 번 더 쓸 수 있어요";
            }
            case "pierce": {
                String r = or(RATIO_WORDS.get(or(f.ratio(), "")), or(f.ratio(), ""));
                return "내 필살기는 방어에 막혀도 " + r + (jong(r) != 0 ? "은" : "는") + " 들어가요";
            }
            case "fav-skill": {
                String sk = DuelCore.SKILL_LABELS.get(or(f.skill(), "C"));
                return "first".equals(f.when()) ? "첫 턴에는 꼭 " + euRo(sk) + " 싸워요" : "하트가 30 아래로 내려가면 한 번 꼭 " + euRo(sk) + " 싸워요 (한 판에 한 번)";
            }
            case "type-shift": {
                String label = TYPE_LABELS.get(DuelEffects.TYPE_KEY.getOrDefault(or(f.type(), "bal"), "B"));
                if ("first".equals(f.when())) {
                    return "same".equals(f.type()) ? "첫 턴에는 상대와 같은 타입이 돼요"
                            : "beat".equals(f.type()) ? "첫 턴에는 상대 타입을 이기는 타입이 돼요" : "첫 턴에는 " + euRo(label) + " 바뀌어요";
                }
                String to = "same".equals(f.type()) ? "상대와 같은 타입" : "beat".equals(f.type()) ? "상대 타입을 이기는 타입" : label;
                return "하트가 " + (f.low() != null ? f.low() : 30) + " 아래면 " + euRo(to) + " 바뀌어요";
            }
            case "counter": return "내 방어가 상대 필살기를 막으면 되받아쳐요 (상대 하트 " + x + " 잃음)";
            case "first-strike": return "첫 턴에 이기면 더 아프게 해요 (상대 하트 " + x + " 더 잃음)";
            case "last-snack": return "하트가 30 아래로 내려가면 한 번 기운을 차려요 (하트 +" + x + ")";
            case "doodle-dodge": return "이 모습으로 지면 숨을 고르고 연필심을 더 받아요 (연필심 +" + x + ")";
            case "coin-flip": return "턴마다 동전 던지기! 앞면이면 위력 +" + x + ", 뒷면이면 −" + nz(f.y());
            case "jackpot": return "열 번에 " + nz(f.n()) + " 번쯤 대박이 터져요 (위력 ×" + (f.mult() == null ? "undefined" : DuelNumbers.js(f.mult())) + ")";
            default: return DuelEffects.FX_NAMES.getOrDefault(f.t(), "");
        }
    }

    /** 상세에만 붙이는 덧말 (없으면 빈 글) */
    public static String more(DuelFx f) {
        return f.is("thorns") || f.is("counter") ? "상대 하트가 1은 남아요" : "";
    }

    /** 효과가 켜지려면 가방에 있어야 하는 스티커 (단짝 스티커 · 이름이 정해진 스티커 키우기 · 스티커 태우기). 없으면 null */
    public static String needs(DuelFx f) {
        if ((f.is("sticker-buddy") || f.is("sticker-boost") || f.is("sticker-burn")) && f.sticker() != null && !f.sticker().isEmpty() && !"any".equals(f.sticker())) {
            return f.sticker();
        }
        return null;
    }
}
