package com.tamagochi.tamagochi.domain.economy;

/**
 * 검은 잉크 벌이의 숫자 (economy.* 설정, EconomyConfig). 기본값(application.yml)은 2026-11 의 사냥 · 스파링 규칙에
 * 잉크 주머니(2026-12-12)를 더한 것이다. 운영의 값은 application-prod.yml · docker-compose.prod.yml 이 정한다.
 *
 * <ul>
 *   <li>huntPouchPerKill: 사냥 한 마리가 잉크 주머니에 넣는 잉크 (화가 회원 2배). 지갑에는 바로 들어가지 않고 홈에서 정산한다</li>
 *   <li>huntPouchCap: 잉크 주머니에 담기는 최대량. 가득 차면 사냥은 되지만 주머니에 더 들어가지 않는다</li>
 *   <li>huntPouchAdMultiplier: 광고를 보고 정산하면 주머니의 이만큼 배를 받는다</li>
 *   <li>huntDrainEvery: 가벼운 사냥은 이만큼 잡을 때마다 포만감 · 파워 1씩 (1이면 매 마리)</li>
 *   <li>huntLightKillsPerDay: 하루(한국 날짜) 이만큼까지 가벼운 사냥. 넘으면 예전 규칙(매 마리 1씩, 화가는 늘 2배). 0이면 늘 예전 규칙</li>
 *   <li>huntPainterDoubleKillsPerDay: 가벼운 사냥에서 화가 회원의 2배를 하루 이만큼까지. -1이면 모든 마리</li>
 *   <li>sparLightCost: 가벼운 스파링 한 판의 포만감 · 파워</li>
 *   <li>sparLightRoundsPerDay: 하루 이만큼까지 가벼운 스파링. 넘으면 예전 값(10). 0이면 늘 예전 값</li>
 *   <li>attendanceEnabled · questEnabled: 출석 · 잉크 퀘스트 (/api/today)</li>
 * </ul>
 */
public record EconomyRules(int huntPouchPerKill, int huntPouchCap, int huntPouchAdMultiplier,
                           int huntDrainEvery, int huntLightKillsPerDay, int huntPainterDoubleKillsPerDay,
                           int sparLightCost, int sparLightRoundsPerDay, boolean attendanceEnabled, boolean questEnabled) {

    /** 사냥 한 마리가 주머니에 넣는 잉크의 기본값 (화가 2배 전) */
    public static final int DEFAULT_POUCH_PER_KILL = 5;
    /** 잉크 주머니 최대량의 기본값 */
    public static final int DEFAULT_POUCH_CAP = 100;
    /** 광고 정산 배수의 기본값 */
    public static final int DEFAULT_POUCH_AD_MULTIPLIER = 3;
    /** 가벼운 사냥의 포만감 · 파워가 줄어드는 간격의 기본값 (다섯 마리에 1씩) */
    public static final int DEFAULT_DRAIN_EVERY = 5;
    /** 예전 규칙의 스파링 한 판 포만감 · 파워 */
    public static final int LEGACY_SPAR_COST = 10;

    /** 잘못 넣은 값으로 서버가 이상하게 돌지 않게 한다 (서버가 뜨지 않는다) */
    public EconomyRules {
        if (huntPouchPerKill < 0 || huntPouchPerKill > 1000) throw new IllegalArgumentException("economy.hunt.pouch-per-kill 는 0~1000: " + huntPouchPerKill);
        if (huntPouchCap < 1 || huntPouchCap > 100_000) throw new IllegalArgumentException("economy.hunt.pouch-cap 는 1~100000: " + huntPouchCap);
        if (huntPouchAdMultiplier < 1 || huntPouchAdMultiplier > 10) throw new IllegalArgumentException("economy.hunt.pouch-ad-multiplier 는 1~10: " + huntPouchAdMultiplier);
        if (huntDrainEvery < 1 || huntDrainEvery > 100) throw new IllegalArgumentException("economy.hunt.drain-every 는 1~100: " + huntDrainEvery);
        if (huntLightKillsPerDay < 0) throw new IllegalArgumentException("economy.hunt.light-kills-per-day 는 0 이상: " + huntLightKillsPerDay);
        if (huntPainterDoubleKillsPerDay < -1) throw new IllegalArgumentException("economy.hunt.painter-double-kills-per-day 는 -1 이상: " + huntPainterDoubleKillsPerDay);
        if (sparLightCost < 0 || sparLightCost > LEGACY_SPAR_COST) throw new IllegalArgumentException("economy.spar.light-cost 는 0~10: " + sparLightCost);
        if (sparLightRoundsPerDay < 0) throw new IllegalArgumentException("economy.spar.light-rounds-per-day 는 0 이상: " + sparLightRoundsPerDay);
    }

    /** application.yml 의 기본값: 가벼운 사냥 · 스파링은 꺼져 있고(2026-11 규칙), 사냥 잉크는 주머니로 (5 · 100 · 3배) */
    public static EconomyRules legacy() {
        return new EconomyRules(DEFAULT_POUCH_PER_KILL, DEFAULT_POUCH_CAP, DEFAULT_POUCH_AD_MULTIPLIER,
                DEFAULT_DRAIN_EVERY, 0, -1, LEGACY_SPAR_COST, 0, false, false);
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

    /** 오늘 n 마리째에 화가 회원의 2배가 붙는가. 예전 규칙 구간에서는 늘, 가벼운 사냥에서는 하루 painter-double 마리까지만 */
    public boolean huntPainterDouble(int n, boolean painter) {
        if (!painter) return false;
        int cap = huntPainterDoubleKillsPerDay;
        return !lightHunt(n) || cap < 0 || n <= cap;
    }

    /** 오늘 n 마리째가 주머니에 넣으려는 잉크 (주머니 상한은 부르는 쪽이 자른다) */
    public int huntPouchInk(int n, boolean painter) {
        return huntPainterDouble(n, painter) ? huntPouchPerKill * 2 : huntPouchPerKill;
    }

    /** 오늘 n 판째(1부터)의 스파링 포만감 · 파워 (각각). n 이 0 이면 모른다(세지 않았다) → 예전 값 */
    public int sparCost(int n) {
        return n >= 1 && n <= sparLightRoundsPerDay ? sparLightCost : LEGACY_SPAR_COST;
    }
}
