package com.tamagochi.tamagochi.domain.auth;

import com.tamagochi.tamagochi.domain.user.User;

/**
 * 스토어판(구글 플레이의 유료 앱)의 사용자 (2026-12-17). 토스 사용자와 같은 users 테이블을 쓰고, id 의 앞머리로 가른다 (toss_ · store_).
 * 유료 앱이라 붉은 잉크 · 광고가 없다: 나만의 끄적이는 값 없이 만들되 마릿수에 상한을 둔다 (그림 값이 앱 값 안에 들어오게).
 * 진화에도 검은 잉크를 받지 않는다: 광고로 잉크를 모을 길이 없어서, 자라는 것은 돌본 만큼(게이지 · 레벨)으로만 정한다.
 */
public final class StoreUsers {

    public static final String PREFIX = "store_";
    /** 한 사람이 만들 수 있는 나만의 끄적이 수 (앱 값 4,400원 · 한 마리를 완성작까지 그리는 값 약 350원. 임시값) */
    public static final int DOODLE_CAP = 5;

    private StoreUsers() {}

    public static boolean is(User user) {
        return user != null && is(user.getTossUserId());
    }

    public static boolean is(String userKey) {
        return userKey != null && userKey.startsWith(PREFIX);
    }
}
