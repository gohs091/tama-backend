package com.tamagochi.tamagochi.domain.duel.engine;

/** 숫자를 글로 바꿀 때 자바스크립트와 같게 (정수 값의 double 은 "2" 이지 "2.0" 이 아니다) */
final class DuelNumbers {

    private DuelNumbers() {}

    static String js(double v) {
        if (v == Math.rint(v) && Math.abs(v) < 1e15) return Long.toString((long) v);
        return Double.toString(v);
    }
}
