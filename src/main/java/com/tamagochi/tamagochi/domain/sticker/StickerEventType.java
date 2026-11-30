package com.tamagochi.tamagochi.domain.sticker;

import java.util.Set;

/**
 * 스티커 사건 (sticker_event.type). 서버가 적는 것(첫 선물 · 절반 · 전부 · 별가루로 바꾸기)과 앱이 보내는 화면 사건이 있다.
 * details 는 앱이 보낼 수 있는 detail 값 (빈 집합이면 detail 을 받지 않는다).
 */
public enum StickerEventType {
    // ── 서버가 뜯기 · 바꾸기와 같은 트랜잭션에서 적는다
    /** 첫 선물을 받았다 (amount = 받은 쿠폰 수) */
    STARTER(false, Set.of()),
    /** 가진 스티커가 절반(전체의 반 올림)을 넘었다 (amount = 그때 가진 장수) */
    HALF(false, Set.of()),
    /** 다 모았다 (amount = 전체 장수) */
    FULL(false, Set.of()),
    /** 별가루로 바꿨다 (sticker_id, amount = 쓴 별가루, detail = 등급) */
    EXCHANGE(false, Set.of()),

    // ── 앱이 보낸다 (POST /api/stickers/events). 실패해도 흐름을 막지 않는다
    /** 문구점을 열었다 */
    SHOP_OPEN(true, Set.of()),
    /** 확률 화면을 봤다: TIERS(무엇이 나오나요) · CARDS(한 장씩 확률) · CONTENTS(봉지에 든 스티커) */
    ODDS_VIEW(true, Set.of("TIERS", "CARDS", "CONTENTS")),
    /** 사는 버튼을 눌렀다가 그만뒀다 (붉은 잉크 확인 창의 그만 등): detail = 값, amount = 봉지 수 */
    BUY_CANCEL(true, Set.of("INK", "RED_INK", "COUPON")),
    /** 수첩을 열었다 */
    ALBUM_OPEN(true, Set.of()),
    /** 뜯기 연출: SKIP(건너뜀) · FULL(끝까지 봄), amount = 봉지 수 */
    OPEN_SHOW(true, Set.of("SKIP", "FULL"));

    private final boolean fromApp;
    private final Set<String> details;

    StickerEventType(boolean fromApp, Set<String> details) {
        this.fromApp = fromApp;
        this.details = details;
    }

    public boolean fromApp() {
        return fromApp;
    }

    public Set<String> details() {
        return details;
    }
}
