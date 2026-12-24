package com.tamagochi.tamagochi.domain.auth;

import com.tamagochi.tamagochi.domain.user.User;

public final class StoreUsers {

    public static final String PREFIX = "store_";
    public static final int DOODLE_CAP = 5;

    private StoreUsers() {}

    public static boolean is(User user) {
        return user != null && is(user.getTossUserId());
    }

    public static boolean is(String userKey) {
        return userKey != null && userKey.startsWith(PREFIX);
    }
}
