package com.tamagochi.tamagochi.service.sticker;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tamagochi.tamagochi.domain.sticker.StickerCatalog;
import com.tamagochi.tamagochi.domain.sticker.StickerScrollClaim;
import com.tamagochi.tamagochi.domain.sticker.StickerStock;
import com.tamagochi.tamagochi.domain.sticker.StickerTier;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.exception.CodedException;
import com.tamagochi.tamagochi.repository.point.PointWalletRepository;
import com.tamagochi.tamagochi.repository.sticker.StickerScrollClaimRepository;
import com.tamagochi.tamagochi.repository.sticker.StickerStockRepository;
import com.tamagochi.tamagochi.service.point.PointService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.io.InputStream;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 두루마리 보상 (rank-collect-design.md 4.2, 표는 duel/scroll-rewards.json): 등급마다 절반 · 전부, 그리고 다 모음.
 * 가진 스티커는 줄지 않으므로 한 번 닿은 보상은 계속 받을 수 있다. 받으면 sticker_scroll_claim 한 줄(사람 · 보상마다 고유)과
 * 지급 키 scroll-{유저}-{보상}(붉은 잉크는 뒤에 -red)으로 두 번 주지 않는다.
 * 스티커(tamagotchi.sticker.enabled)와 두루마리 보상(tamagotchi.sticker.scroll-reward-enabled)이 둘 다 켜져 있을 때만 만들어진다.
 */
@Slf4j
@Service
@ConditionalOnProperty(name = {"tamagotchi.sticker.enabled", "tamagotchi.sticker.scroll-reward-enabled"}, havingValue = "true")
public class StickerScrollService {

    static final String RESOURCE = "/duel/scroll-rewards.json";
    public static final String ALL = "ALL";

    /** 받을 것 하나 (ink 검은 잉크 · redInk 붉은 잉크) */
    public record Prize(int ink, int redInk) {}

    public record TierPrizes(Prize half, Prize all) {}

    public record Table(int version, Map<StickerTier, TierPrizes> tiers, Prize all) {}

    // ── 응답 (rank-api-note.md 2절)

    public record RewardView(String id, int need, int ink, int redInk, boolean done, boolean claimed) {}

    public record TierView(String tier, String name, String emoji, int owned, int size, List<RewardView> rewards) {}

    public record Granted(String id, int ink, int redInk) {}

    public record Scroll(int owned, int total, List<TierView> tiers, RewardView all, Granted granted) {}

    private final StickerCatalog catalog;
    private final StickerStockRepository stocks;
    private final StickerScrollClaimRepository claims;
    private final PointService pointService;
    private final PointWalletRepository wallets;
    private final Clock clock;
    private final TransactionTemplate tx;
    private final Table table;

    public StickerScrollService(StickerCatalog catalog, StickerStockRepository stocks, StickerScrollClaimRepository claims,
                                PointService pointService, PointWalletRepository wallets, Clock clock, PlatformTransactionManager txManager) {
        this.catalog = catalog;
        this.stocks = stocks;
        this.claims = claims;
        this.pointService = pointService;
        this.wallets = wallets;
        this.clock = clock;
        this.tx = new TransactionTemplate(txManager);
        this.table = load();
    }

    static Table load() {
        ObjectMapper json = new ObjectMapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        try (InputStream in = StickerScrollService.class.getResourceAsStream(RESOURCE)) {
            if (in == null) throw new IllegalStateException(RESOURCE + " 가 없어요");
            Table t = json.readValue(in, Table.class);
            for (StickerTier tier : StickerTier.values()) {
                TierPrizes p = t.tiers() == null ? null : t.tiers().get(tier);
                if (p == null || p.half() == null || p.all() == null) throw new IllegalStateException(RESOURCE + ": " + tier + " 의 half · all 이 없어요");
            }
            if (t.all() == null) throw new IllegalStateException(RESOURCE + ": all 이 없어요");
            return t;
        } catch (IOException e) {
            throw new IllegalStateException(RESOURCE + " 를 읽지 못했어요", e);
        }
    }

    /** 보상 id: {등급}-half · {등급}-all · ALL */
    static String id(StickerTier tier, boolean all) {
        return tier.name() + (all ? "-all" : "-half");
    }

    /** 보상 하나의 정의 (없는 id 면 null) */
    private record Def(String id, StickerTier tier, int need, Prize prize) {}

    private List<Def> defs() {
        Map<StickerTier, Integer> size = sizes();
        List<Def> out = new ArrayList<>();
        for (StickerTier t : StickerTier.values()) {
            int n = size.getOrDefault(t, 0);
            if (n == 0) continue;
            out.add(new Def(id(t, false), t, (n + 1) / 2, table.tiers().get(t).half()));
            out.add(new Def(id(t, true), t, n, table.tiers().get(t).all()));
        }
        out.add(new Def(ALL, null, catalog.stickers().size(), table.all()));
        return out;
    }

    private Map<StickerTier, Integer> sizes() {
        Map<StickerTier, Integer> out = new EnumMap<>(StickerTier.class);
        for (StickerCatalog.Sticker s : catalog.stickers()) out.merge(s.tier(), 1, Integer::sum);
        return out;
    }

    /** 등급마다 가진 장수 (표에 있는 것만) */
    private Map<StickerTier, Integer> owned(Long userId) {
        Set<String> have = stocks.findByUserId(userId).stream().map(StickerStock::getStickerId).collect(Collectors.toSet());
        Map<StickerTier, Integer> out = new EnumMap<>(StickerTier.class);
        for (StickerCatalog.Sticker s : catalog.stickers()) if (have.contains(s.id())) out.merge(s.tier(), 1, Integer::sum);
        return out;
    }

    private static int count(Map<StickerTier, Integer> owned, StickerTier tier) {
        if (tier != null) return owned.getOrDefault(tier, 0);
        return owned.values().stream().mapToInt(Integer::intValue).sum();
    }

    public Scroll view(User user) {
        return view(user.getId(), null);
    }

    private Scroll view(Long userId, Granted granted) {
        Map<StickerTier, Integer> owned = owned(userId);
        Map<StickerTier, Integer> size = sizes();
        Set<String> got = new HashSet<>();
        for (StickerScrollClaim c : claims.findByUserId(userId)) got.add(c.getRewardId());
        List<Def> defs = defs();
        List<TierView> tiers = new ArrayList<>();
        RewardView all = null;
        for (StickerTier t : StickerTier.values()) {
            if (size.getOrDefault(t, 0) == 0) continue;
            StickerCatalog.Tier info = catalog.tier(t);
            List<RewardView> list = defs.stream().filter(d -> d.tier() == t).map(d -> rewardView(d, owned, got)).toList();
            tiers.add(new TierView(t.name(), info.name(), info.emoji(), count(owned, t), size.get(t), list));
        }
        for (Def d : defs) if (d.tier() == null) all = rewardView(d, owned, got);
        return new Scroll(count(owned, null), catalog.stickers().size(), tiers, all, granted);
    }

    private static RewardView rewardView(Def d, Map<StickerTier, Integer> owned, Set<String> got) {
        return new RewardView(d.id(), d.need(), d.prize().ink(), d.prize().redInk(), count(owned, d.tier()) >= d.need(), got.contains(d.id()));
    }

    /** 닿은 보상을 받는다 (한 번만) */
    public Scroll claim(User user, String rewardId) {
        Long uid = user.getId();
        Def def = defs().stream().filter(d -> d.id().equals(rewardId)).findFirst()
                .orElseThrow(() -> new CodedException("UNKNOWN_REWARD", "없는 보상이에요."));
        if (claims.existsByUserIdAndRewardId(uid, def.id())) throw new CodedException("ALREADY_CLAIMED", "이미 받았어요.");
        int have = count(owned(uid), def.tier());
        if (have < def.need()) throw new CodedException("REWARD_NOT_DONE", "아직 다 모으지 않았어요.");
        if (wallets.findByUserId(uid).isEmpty()) throw new IllegalStateException("지갑이 존재하지 않습니다.");
        try {
            tx.executeWithoutResult(st -> {
                claims.saveAndFlush(new StickerScrollClaim(uid, def.id(), def.prize().ink(), def.prize().redInk(), have, LocalDateTime.now(clock)));
                String key = "scroll-" + uid + "-" + def.id();
                if (def.prize().ink() > 0) pointService.earnOnce(user, def.prize().ink(), key, false);
                if (def.prize().redInk() > 0) pointService.earnOnce(user, def.prize().redInk(), key + "-red", true);
            });
        } catch (DataIntegrityViolationException e) {   // 같은 보상을 동시에 받았다: 한쪽만 된다
            throw new CodedException("ALREADY_CLAIMED", "이미 받았어요.");
        }
        log.info("두루마리 보상 - user: {}, reward: {}, 가진 {}장, 잉크 {}, 붉은 잉크 {}", uid, def.id(), have, def.prize().ink(), def.prize().redInk());
        return view(uid, new Granted(def.id(), def.prize().ink(), def.prize().redInk()));
    }
}
