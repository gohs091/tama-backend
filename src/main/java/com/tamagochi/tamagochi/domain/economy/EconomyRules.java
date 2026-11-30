package com.tamagochi.tamagochi.domain.economy;

/**
 * 검은 잉크 벌이의 숫자 (economy.* 설정, EconomyConfig). 기본값은 2026-11 의 동작 그대로다 — 배포만으로는 아무것도 바뀌지 않고,
 * 환경 변수로 새 숫자를 켠다 (ink-economy-design.md).
 *
 * <ul>
 *   <li>huntInkPerKill: 가벼운 사냥 한 마리의 잉크</li>
 *   <li>huntDrainEvery: 가벼운 사냥은 이만큼 잡을 때마다 포만감 · 파워 1씩 (1이면 매 마리)</li>
 *   <li>huntLightKillsPerDay: 하루(한국 날짜) 이만큼까지 가벼운 사냥. 넘으면 예전 규칙(잉크 1, 매 마리 1씩). 0이면 늘 예전 규칙</li>
 *   <li>huntPainterDoubleKillsPerDay: 가벼운 사냥에서 화가 회원의 잉크 2배를 하루 이만큼까지. -1이면 모든 마리</li>
 *   <li>sparLightCost: 가벼운 스파링 한 판의 포만감 · 파워</li>
 *   <li>sparLightRoundsPerDay: 하루 이만큼까지 가벼운 스파링. 넘으면 예전 값(10). 0이면 늘 예전 값</li>
 *   <li>attendanceEnabled · questEnabled: 출석 · 잉크 퀘스트 (/api/today)</li>
 * </ul>
 */
public record EconomyRules(int huntInkPerKill, int huntDrainEvery, int huntLightKillsPerDay, int huntPainterDoubleKillsPerDay,
                           int sparLightCost, int sparLightRoundsPerDay, boolean attendanceEnabled, boolean questEnabled) {

    /** 예전 규칙의 사냥 한 마리 잉크 (화가 2배 전) */
    public static final int LEGACY_HUNT_INK = 1;
    /** 예전 규칙의 스파링 한 판 포만감 · 파워 */
    public static final int LEGACY_SPAR_COST = 10;

    /** 잘못 넣은 값으로 서버가 이상하게 돌지 않게 한다 (서버가 뜨지 않는다) */
    public EconomyRules {
        if (huntInkPerKill < 0 || huntInkPerKill > 100) throw new IllegalArgumentException("economy.hunt.ink-per-kill 는 0~100: " + huntInkPerKill);
        if (huntDrainEvery < 1 || huntDrainEvery > 100) throw new IllegalArgumentException("economy.hunt.drain-every 는 1~100: " + huntDrainEvery);
        if (huntLightKillsPerDay < 0) throw new IllegalArgumentException("economy.hunt.light-kills-per-day 는 0 이상: " + huntLightKillsPerDay);
        if (huntPainterDoubleKillsPerDay < -1) throw new IllegalArgumentException("economy.hunt.painter-double-kills-per-day 는 -1 이상: " + huntPainterDoubleKillsPerDay);
        if (sparLightCost < 0 || sparLightCost > LEGACY_SPAR_COST) throw new IllegalArgumentException("economy.spar.light-cost 는 0~10: " + sparLightCost);
        if (sparLightRoundsPerDay < 0) throw new IllegalArgumentException("economy.spar.light-rounds-per-day 는 0 이상: " + sparLightRoundsPerDay);
    }

    /** 2026-11 의 동작 (설정의 기본값과 같다) */
    public static EconomyRules legacy() {
        return new EconomyRules(LEGACY_HUNT_INK, 1, 0, -1, LEGACY_SPAR_COST, 0, false, false);
    }

    /** 가벼운 사냥이 켜져 있는가. 꺼져 있으면 "오늘 몇 마리째"가 숫자에 쓰이지 않는다 (HuntService 가 커밋 뒤에 센다) */
    public boolean huntLightOn() {
        return huntLightKillsPerDay > 0;
    }

    /** 가벼운 스파링이 켜져 있는가. 꺼져 있으면 "오늘 몇 판째"가 숫자에 쓰이지 않는다 (TamagotchiService 가 커밋 뒤에 센다) */
    public boolean sparLightOn() {
        return sparLightRoundsPerDay > 0;
    }

    /** 오늘 n 마리째(1부터)가 가벼운 사냥인가. n 이 0 이면 모른다(세지 않았다) → 예전 규칙 */
    public boolean lightHunt(int n) {
        return n >= 1 && n <= huntLightKillsPerDay;
    }

    /** 오늘 n 마리째에 줄어드는 포만감 · 파워 (각각). 예전 규칙이면 매 마리 legacyCost,가벼운 사냥이면 drain-every 마리에 한 번 */
    public int huntCost(int n, int legacyCost) {
        if (!lightHunt(n)) return legacyCost;
        return n % huntDrainEvery == 0 ? legacyCost : 0;
    }

    /** 오늘 n 마리째의 잉크. 예전 규칙 구간에서 화가 회원은 지금처럼 늘 2배, 가벼운 사냥에서는 하루 painter-double 마리까지만 2배 */
    public int huntInk(int n, boolean painter) {
        boolean light = lightHunt(n);
        int base = light ? huntInkPerKill : LEGACY_HUNT_INK;
        int cap = huntPainterDoubleKillsPerDay;
        boolean doubled = painter && (!light || cap < 0 || n <= cap);
        return doubled ? base * 2 : base;
    }

    /** 오늘 n 판째(1부터)의 스파링 포만감 · 파워 (각각). n 이 0 이면 모른다(세지 않았다) → 예전 값 */
    public int sparCost(int n) {
        return n >= 1 && n <= sparLightRoundsPerDay ? sparLightCost : LEGACY_SPAR_COST;
    }
}
