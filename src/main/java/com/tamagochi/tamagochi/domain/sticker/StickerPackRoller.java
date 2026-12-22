package com.tamagochi.tamagochi.domain.sticker;

import com.tamagochi.tamagochi.domain.sticker.StickerCatalog.Pack;
import com.tamagochi.tamagochi.domain.sticker.StickerCatalog.Pity;
import com.tamagochi.tamagochi.domain.sticker.StickerCatalog.Sticker;

import java.util.ArrayList;
import java.util.List;
import java.util.random.RandomGenerator;

public final class StickerPackRoller {

    private StickerPackRoller() {}

    public record Roll(List<Sticker> cards, boolean pity, boolean top) {}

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
            if (from.isEmpty()) from = left;
            else if (force) usedPity = true;
            Sticker s = pick(pack, from, random.nextDouble());
            out.add(s);
            if (pity != null && s.tier() == pity.tier()) top = true;
            if (pack.noRepeat()) left.remove(s);
        }
        return new Roll(List.copyOf(out), usedPity, top);
    }

    public static int nextSinceTop(Pack pack, int sinceTop, Roll roll) {
        if (pack.pity() == null) return 0;
        return roll.top() ? 0 : sinceTop + 1;
    }

    public static Sticker pickOne(Pack pack, double u) {
        return pick(pack, pack.contents(), u);
    }

    static Sticker pick(Pack pack, List<Sticker> from, double u) {
        double total = 0;
        for (Sticker s : from) total += StickerCatalog.chance(pack, s).doubleValue();
        double x = u * total;
        for (Sticker s : from) {
            x -= StickerCatalog.chance(pack, s).doubleValue();
            if (x < 0) return s;
        }
        return from.get(from.size() - 1);
    }
}
