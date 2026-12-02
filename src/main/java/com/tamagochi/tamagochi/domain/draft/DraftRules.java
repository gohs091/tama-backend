package com.tamagochi.tamagochi.domain.draft;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tamagochi.tamagochi.domain.duel.engine.DuelRules;
import com.tamagochi.tamagochi.domain.sticker.StickerCatalog;
import com.tamagochi.tamagochi.domain.sticker.StickerTier;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * 오늘의 드래프트 규칙 (draft/draft-rules.json 한 곳)과 계책 고르기의 세 장 (draft-api-note.md).
 * 세 장은 씨앗(날짜) · 칸 번호 · 몸 · 이미 고른 것으로 정해진다: 같은 것을 다시 물으면 같은 세 장. 상태가 없다.
 * 계책 등급은 스티커 표(stickers.json)의 등급, 판정이 아는 가방 계책만 (진화 · 합체 진화 빼고).
 */
public final class DraftRules {

    public static final String RESOURCE = "/draft/draft-rules.json";
    static final StickerTier[] TIERS = StickerTier.values();

    /** 드래프트에서 빼는 계책: 지름길은 진화값을 깎는 계책인데 드래프트 판은 진화가 연필심 0 이라 뜻이 없다 (주인 12/2) */
    static final java.util.Set<String> OUT = java.util.Set.of("shortcut");

    private final int picks, maxWins, maxLosses, lookbackDays;
    private final List<Map<StickerTier, Integer>> tierOdds;
    private final int[] rewardInk, rewardRedInk;
    private final Map<StickerTier, List<String>> pool;

    /** 세 장: 등급 · 계책 id 셋 */
    public record Offer(int n, StickerTier tier, List<String> cards) {}

    /** 승수 하나의 보상 */
    public record Reward(int ink, int redInk) {}

    DraftRules(int picks, int maxWins, int maxLosses, int lookbackDays, List<Map<StickerTier, Integer>> tierOdds,
               int[] rewardInk, int[] rewardRedInk, Map<StickerTier, List<String>> pool) {
        this.picks = picks;
        this.maxWins = maxWins;
        this.maxLosses = maxLosses;
        this.lookbackDays = lookbackDays;
        this.tierOdds = tierOdds;
        this.rewardInk = rewardInk;
        this.rewardRedInk = rewardRedInk;
        this.pool = pool;
    }

    public static DraftRules load(StickerCatalog catalog) {
        try (InputStream in = DraftRules.class.getResourceAsStream(RESOURCE)) {
            if (in == null) throw new IllegalStateException(RESOURCE + " 이 없어요");
            return parse(new ObjectMapper().readTree(in), catalog);
        } catch (IOException e) {
            throw new UncheckedIOException(RESOURCE + " 을 읽지 못했어요", e);
        }
    }

    /** 깨진 값은 예외를 던진다 */
    public static DraftRules parse(JsonNode root, StickerCatalog catalog) {
        int picks = root.path("picks").asInt(5), maxWins = root.path("maxWins").asInt(5), maxLosses = root.path("maxLosses").asInt(2);
        int lookback = root.path("lookbackDays").asInt(3);
        if (picks < 1 || maxWins < 1 || maxLosses < 1 || lookback < 0) throw new IllegalStateException("드래프트 규칙 숫자가 이상해요");
        List<Map<StickerTier, Integer>> odds = new ArrayList<>();
        for (JsonNode o : root.path("tierOdds")) {
            Map<StickerTier, Integer> m = new EnumMap<>(StickerTier.class);
            int sum = 0;
            for (StickerTier t : TIERS) {
                int w = o.path(t.name()).asInt(0);
                if (w < 0) throw new IllegalStateException("등급 확률이 음수예요");
                m.put(t, w);
                sum += w;
            }
            if (sum <= 0) throw new IllegalStateException("등급 확률의 합이 0이에요");
            odds.add(m);
        }
        if (odds.size() != picks) throw new IllegalStateException("tierOdds 는 칸 수(picks)만큼 있어야 해요");
        int[] ink = ints(root.path("rewardInk")), red = ints(root.path("rewardRedInk"));
        if (ink.length != maxWins + 1 || red.length != maxWins + 1) throw new IllegalStateException("보상 표는 승수 0 ~ maxWins 만큼 있어야 해요");
        Map<StickerTier, List<String>> pool = new EnumMap<>(StickerTier.class);
        for (StickerTier t : TIERS) pool.put(t, new ArrayList<>());
        for (StickerCatalog.Sticker s : catalog.stickers()) if (DuelRules.bagCard(s.id()) && !OUT.contains(s.id())) pool.get(s.tier()).add(s.id());
        return new DraftRules(picks, maxWins, maxLosses, lookback, odds, ink, red, pool);
    }

    private static int[] ints(JsonNode a) {
        int[] out = new int[a.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = a.get(i).asInt();
            if (out[i] < 0) throw new IllegalStateException("보상이 음수예요");
        }
        return out;
    }

    public int picks() { return picks; }
    public int maxWins() { return maxWins; }
    public int maxLosses() { return maxLosses; }
    public int lookbackDays() { return lookbackDays; }

    /** 승수의 보상 (0 ~ maxWins) */
    public Reward reward(int wins) {
        int w = Math.max(0, Math.min(maxWins, wins));
        return new Reward(rewardInk[w], rewardRedInk[w]);
    }

    public List<Reward> rewards() {
        List<Reward> out = new ArrayList<>();
        for (int w = 0; w <= maxWins; w++) out.add(reward(w));
        return out;
    }

    /** 오늘 씨앗: 날짜 하나에 하나 (모두 같은 출발선) */
    public static int daySeed(LocalDate day) {
        return day.getYear() * 10000 + day.getMonthValue() * 100 + day.getDayOfMonth();
    }

    /** 이 계책의 등급 (표에 없으면 null) */
    public StickerTier tierOf(String card) {
        for (StickerTier t : TIERS) if (pool.get(t).contains(card)) return t;
        return null;
    }

    /**
     * n 번째(0부터) 칸의 세 장. 등급을 굴리고 그 등급에서 몸에 맞고 아직 안 고른 것 셋. 모자라면 가까운 등급(아래 먼저)에서 채운다.
     * 고를 것이 셋이 안 되면 있는 만큼 (빈 목록일 수도 있다)
     */
    public Offer offer(int seed, int n, String body, List<String> taken) {
        Rng r = new Rng(mix(seed, 101, n));
        StickerTier tier = roll(r, tierOdds.get(Math.max(0, Math.min(n, tierOdds.size() - 1))));
        List<String> first = shuffle(r, fits(tier, body, taken));
        List<String> out = new ArrayList<>(first.subList(0, Math.min(3, first.size())));
        int at = tier.ordinal();
        for (int d = 1; out.size() < 3 && d < TIERS.length; d++) {
            for (int idx : new int[]{at - d, at + d}) {
                if (idx < 0 || idx >= TIERS.length) continue;
                for (String c : shuffle(r, fits(TIERS[idx], body, taken))) if (out.size() < 3 && !out.contains(c)) out.add(c);
            }
        }
        return new Offer(n, tier, List.copyOf(out));
    }

    private List<String> fits(StickerTier t, String body, List<String> taken) {
        List<String> out = new ArrayList<>();
        for (String c : pool.get(t)) {
            String need = DuelRules.card(c).body();
            if ((need == null || need.equals(body)) && !taken.contains(c)) out.add(c);
        }
        return out;
    }

    private static StickerTier roll(Rng r, Map<StickerTier, Integer> odds) {
        int sum = 0;
        for (int w : odds.values()) sum += w;
        int x = (int) Math.floor(r.next() * sum);
        StickerTier last = null;
        for (StickerTier t : TIERS) {
            int w = odds.get(t);
            if (w <= 0) continue;
            last = t;
            if (x < w) return t;
            x -= w;
        }
        return last;
    }

    private static <T> List<T> shuffle(Rng r, List<T> xs) {
        List<T> a = new ArrayList<>(xs);
        for (int i = a.size() - 1; i > 0; i--) {
            int j = (int) Math.floor(r.next() * (i + 1));
            T tmp = a.get(i);
            a.set(i, a.get(j));
            a.set(j, tmp);
        }
        return a;
    }

    /** 정수 몇 개를 하나로 (시안 draftData.ts 의 mix 와 같은 식) */
    public static int mix(int... xs) {
        int h = 0x2F6B3C1D;
        for (int x : xs) h = (h ^ x) * 0x9E3779B1;
        return h;
    }

    /** 작은 운 (mulberry32, 시안 rng 와 같은 식): 0 이상 1 미만 */
    static final class Rng {
        private int a;

        Rng(int seed) {
            this.a = seed;
        }

        double next() {
            a += 0x6D2B79F5;
            int t = a;
            t = (t ^ (t >>> 15)) * (t | 1);
            t ^= t + (t ^ (t >>> 7)) * (t | 61);
            return ((t ^ (t >>> 14)) & 0xFFFFFFFFL) / 4294967296.0;
        }
    }
}
