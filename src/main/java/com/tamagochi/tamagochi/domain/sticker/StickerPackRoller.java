package com.tamagochi.tamagochi.domain.sticker;

import com.tamagochi.tamagochi.domain.sticker.StickerCatalog.Pack;
import com.tamagochi.tamagochi.domain.sticker.StickerCatalog.Pity;
import com.tamagochi.tamagochi.domain.sticker.StickerCatalog.Sticker;

import java.util.ArrayList;
import java.util.List;
import java.util.random.RandomGenerator;

/**
 * 봉지 하나를 뜯는다 (순수 함수: DB 없음. 난수는 부르는 쪽이 준다). 값(잉크 · 붉은 잉크 · 쿠폰)을 받지 않는다:
 * 무엇으로 뜯어도 뽑기는 같다.
 *
 * 한 장마다 풀의 스티커를 {@link StickerCatalog#chance}(확률 화면이 보여 주는 한 장씩 확률)의 무게로 고른다.
 * noRepeat 면 한 봉지 안에서 이미 나온 스티커를 빼고 남은 것 가운데 같은 비율로 고른다
 * (설계의 "등급을 먼저 뽑고 등급 안에서 고르게, 이미 나온 것이면 처음부터 다시"와 같은 분포다).
 * 천장: 이 봉지 전에 pity.after 봉지 동안 pity.tier 가 한 번도 안 나왔고(sinceTop ≥ after) 그 앞 장들에서도 아직 안 나왔으면,
 * pity.slot 번째 장은 그 등급 안에서(남은 것 가운데 같은 비율로) 고른다.
 */
public final class StickerPackRoller {

    private StickerPackRoller() {}

    /** 뜯은 결과. pity 는 천장으로 고른 장이 있었는가, top 은 천장 등급이 하나라도 나왔는가 */
    public record Roll(List<Sticker> cards, boolean pity, boolean top) {}

    /** sinceTop: 이 사람이 이 봉지를 천장 등급 없이 연달아 뜯은 수 (이번 것은 빼고) */
    public static Roll roll(Pack pack, int sinceTop, RandomGenerator random) {
        Pity pity = pack.pity();
        boolean pityDue = pity != null && sinceTop >= pity.after();
        List<Sticker> left = new ArrayList<>(pack.contents());
        List<Sticker> out = new ArrayList<>(pack.size());
        boolean usedPity = false;
        boolean top = false;
        for (int slot = 1; slot <= pack.size(); slot++) {
            boolean force = pityDue && !top && slot == pity.slot();
            List<Sticker> from = force ? left.stream().filter(s -> s.tier() == pity.tier()).toList() : left;
            if (from.isEmpty()) from = left;   // 그 등급이 남지 않았으면(풀이 작을 때만) 보통으로
            else if (force) usedPity = true;
            Sticker s = pick(pack, from, random.nextDouble());
            out.add(s);
            if (pity != null && s.tier() == pity.tier()) top = true;
            if (pack.noRepeat()) left.remove(s);
        }
        return new Roll(List.copyOf(out), usedPity, top);
    }

    /** 뜯은 뒤의 천장 세기: 천장 등급이 나왔으면 0, 아니면 +1 (천장이 없는 봉지는 늘 0) */
    public static int nextSinceTop(Pack pack, int sinceTop, Roll roll) {
        if (pack.pity() == null) return 0;
        return roll.top() ? 0 : sinceTop + 1;
    }

    /** 봉지 풀 전체에서 한 장 (광장 사냥의 스티커 덤: 봉지의 첫 장과 같은 비율, 천장 없음) */
    public static Sticker pickOne(Pack pack, double u) {
        return pick(pack, pack.contents(), u);
    }

    /** u(0 이상 1 미만)로 후보 가운데 하나를 한 장씩 확률의 무게로 고른다 */
    static Sticker pick(Pack pack, List<Sticker> from, double u) {
        double total = 0;
        for (Sticker s : from) total += StickerCatalog.chance(pack, s).doubleValue();
        double x = u * total;
        for (Sticker s : from) {
            x -= StickerCatalog.chance(pack, s).doubleValue();
            if (x < 0) return s;
        }
        return from.get(from.size() - 1);   // 부동소수 끝자리
    }
}
