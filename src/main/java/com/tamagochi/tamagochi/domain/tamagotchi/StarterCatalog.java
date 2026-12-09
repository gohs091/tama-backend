package com.tamagochi.tamagochi.domain.tamagotchi;

import com.tamagochi.tamagochi.domain.battle.BattleSkill;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 스타팅 끄적이: 미리 만들어 둔 아이들. 그리지 않고 받아서 키운다 (그림은 앱에 들어 있다: src/assets/starters/&lt;id&gt;).
 * 서버는 "이 끄적이는 어느 스타팅인가"만 기억한다. 그 덕에
 * <ul>
 *   <li>기기 저장소가 지워져도 앱이 그림을 다시 채울 수 있고 (원본 그림이 없어도 잃어버린 끄적이가 아니다),</li>
 *   <li>단계마다의 배틀 기술을 여기서 바로 준다 (그림을 보고 기술을 정하는 AI 를 부르지 않는다),</li>
 *   <li>알을 깨울 때 붉은 잉크를 받지 않는다 (그림을 새로 만들지 않으니 값이 들지 않는다).</li>
 * </ul>
 * 아이를 더하려면 아래 목록에 한 줄을 더하고, 앱에 같은 id 로 그림을 넣는다. 기술 이름 · 색은 임시다.
 */
public final class StarterCatalog {

    /** kind: 무슨 아이인지 (앱이 종족으로 보여 준다). skills: 낙서 · 스케치 · 완성작의 배틀 기술 */
    public record Starter(String id, String kind, List<BattleSkill> skills) {
        public Starter {
            if (skills.size() != 3) throw new IllegalArgumentException("기술은 세 단계에 하나씩이어야 해요: " + id);
        }
    }

    private static final Map<String, Starter> ALL = new LinkedHashMap<>();

    private static void add(String id, String kind, BattleSkill baby, BattleSkill child, BattleSkill adult) {
        ALL.put(id, new Starter(id, kind, List.of(baby, child, adult)));
    }

    private static BattleSkill skill(String template, String name, String main, String sub, String light, String particle) {
        return new BattleSkill(template, name, List.of(main, sub, light), particle);
    }

    static {
        add("cat", "고양이",
                skill("barrage", "꾹꾹 젤리", "#ffb3c7", "#e0708f", "#fff5f8", "heart"),
                skill("soundwave", "딸랑 방울", "#ffc93a", "#c98a12", "#fff6d8", "star"),
                skill("vortex", "달빛 꼬리", "#dfe3ff", "#7f86c8", "#ffffff", "star"));
        add("dog", "강아지",
                skill("dash", "멍멍 박치기", "#eaa564", "#8a4f2a", "#fff0dc", "circle"),
                skill("soundwave", "꼬마 호루라기", "#a4bd42", "#5c7a1e", "#fff6c8", "star"),
                skill("projectile", "정의의 별", "#ffc21a", "#4c7a2a", "#fff6d0", "star"));
        add("rabbit", "토끼",
                skill("charm", "깡총 하트", "#ff8fb0", "#d6517a", "#fff0f4", "heart"),
                skill("vortex", "목도리 회오리", "#e23b4a", "#a81f33", "#ffe3e8", "circle"),
                skill("slash", "분홍 검기", "#ff7fa8", "#b3204a", "#fff0f4", "spark"));
        add("tiger", "호랑이",
                skill("slash", "아기 발톱", "#ffb24a", "#d9632a", "#fff3d6", "spark"),
                skill("dash", "망토 돌진", "#ff9a2e", "#c4401f", "#fff3d6", "spark"),
                skill("soundwave", "호령", "#ffb020", "#b83a1a", "#fff6d8", "star"));
        add("train", "기차",
                skill("cloud", "뭉게 칙폭", "#dfe3f2", "#2c3a78", "#ffffff", "smoke"),
                skill("soundwave", "땡땡 종소리", "#ffc94a", "#2c3a78", "#fff6d8", "circle"),
                skill("dash", "은하 급행", "#3a4a9a", "#1c2250", "#ffd95a", "star"));
        add("dino", "공룡",
                skill("chomp", "꼬마 앙", "#b6dc4a", "#4f9a32", "#fff6dc", "circle"),
                skill("rain", "새싹 비", "#7cc440", "#2f7d32", "#f2ffd8", "leaf"),
                skill("shockwave", "숲의 포효", "#ff7f50", "#2f7d32", "#fff0d8", "leaf"));
        add("crow", "까마귀",
                skill("barrage", "콕콕 부리", "#8cc8ff", "#3f78c8", "#fff3a8", "feather"),
                skill("dash", "활강 비행", "#6db4f5", "#2f62b0", "#eaf6ff", "feather"),
                skill("vortex", "날개 폭풍", "#4a86d8", "#1f3f86", "#eaf6ff", "feather"));
    }

    private StarterCatalog() {}

    public static boolean has(String id) {
        return id != null && ALL.containsKey(id);
    }

    public static Optional<Starter> find(String id) {
        return id == null ? Optional.empty() : Optional.ofNullable(ALL.get(id));
    }

    public static List<Starter> all() {
        return List.copyOf(ALL.values());
    }

    /** 그 스타팅의 그 단계 기술. 스타팅이 아니거나 알이면 빈 값 */
    public static Optional<BattleSkill> skill(String id, EvolutionStage stage) {
        if (stage == null || stage == EvolutionStage.EGG) return Optional.empty();
        int at = switch (stage) {
            case BABY -> 0;
            case CHILD -> 1;
            case ADULT -> 2;
            default -> -1;
        };
        return at < 0 ? Optional.empty() : find(id).map(s -> s.skills().get(at));
    }
}
