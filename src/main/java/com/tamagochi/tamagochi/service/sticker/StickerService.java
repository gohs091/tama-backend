package com.tamagochi.tamagochi.service.sticker;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tamagochi.tamagochi.domain.point.PointWallet;
import com.tamagochi.tamagochi.domain.sticker.PackGrantReason;
import com.tamagochi.tamagochi.domain.sticker.PackPay;
import com.tamagochi.tamagochi.domain.sticker.StickerAccount;
import com.tamagochi.tamagochi.domain.sticker.StickerCatalog;
import com.tamagochi.tamagochi.domain.sticker.StickerCatalog.Pack;
import com.tamagochi.tamagochi.domain.sticker.StickerCatalog.Sticker;
import com.tamagochi.tamagochi.domain.sticker.StickerEvent;
import com.tamagochi.tamagochi.domain.sticker.StickerEventType;
import com.tamagochi.tamagochi.domain.sticker.StickerHuntDrop;
import com.tamagochi.tamagochi.domain.sticker.StickerPackCard;
import com.tamagochi.tamagochi.repository.sticker.StickerEventRepository;
import com.tamagochi.tamagochi.repository.sticker.StickerPackCardRepository;
import com.tamagochi.tamagochi.domain.sticker.StickerPackGrant;
import com.tamagochi.tamagochi.domain.sticker.StickerPackOpen;
import com.tamagochi.tamagochi.domain.sticker.StickerPackRoller;
import com.tamagochi.tamagochi.domain.sticker.StickerPackStock;
import com.tamagochi.tamagochi.domain.sticker.StickerSource;
import com.tamagochi.tamagochi.domain.sticker.StickerStock;
import com.tamagochi.tamagochi.domain.sticker.StickerTier;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.exception.CodedException;
import com.tamagochi.tamagochi.repository.point.PointWalletRepository;
import com.tamagochi.tamagochi.repository.sticker.StickerAccountRepository;
import com.tamagochi.tamagochi.repository.sticker.StickerPackGrantRepository;
import com.tamagochi.tamagochi.repository.sticker.StickerPackOpenRepository;
import com.tamagochi.tamagochi.repository.sticker.StickerPackStockRepository;
import com.tamagochi.tamagochi.repository.sticker.StickerStockRepository;
import com.tamagochi.tamagochi.service.point.PointService;
import com.tamagochi.tamagochi.service.sticker.StickerViews.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Function;
import java.util.random.RandomGenerator;
import java.util.stream.Collectors;

/**
 * 스티커 봉지 (설계 3판: sticker-pack-delta-v3.md): 수첩(처음 열면 첫 선물) · 문구점(확률 표) · 뜯기 · 별가루로 바꾸기, 그리고 광장 사냥의 덤.
 * tamagotchi.sticker.enabled 가 true 일 때만 만들어진다.
 *
 * - 봉지는 잉크 · 붉은 잉크 · 봉지 쿠폰 가운데 하나로, 한 번에 1봉지 또는 표의 multi 만큼 뜯는다. 어느 것이든 같은 표, 같은 뽑기다.
 * - 뽑기는 서버가 정한다. 봉지마다 결과 · 그때의 표 판 번호 · 천장이었나를 sticker_pack_open 에 남기고,
 *   같은 requestId 로 다시 오면 그 줄들을 그대로 돌려준다(값을 다시 받지 않는다).
 * - 값을 받는 것과 뽑은 결과를 넣는 것은 한 트랜잭션이다: 뜯기가 실패하면 잉크 · 붉은 잉크 · 쿠폰도 되돌려진다.
 *   거절할 수 있는 것(상한 · 모자람 · 없는 봉지)은 값을 받기 전에 다 본다.
 *   잉크는 PointService.usePoint, 붉은 잉크는 PointService.useRedInk(알 깨우기와 같은 방식: 멱등 키)로만 뺀다.
 * - 같은 사람의 일은 sticker_account 줄을 잠가(FOR UPDATE) 한 줄로 세운다: 값이 두 번 빠지거나 스티커가 두 번 나오지 않는다.
 * - 문구점 GET 은 아무것도 쓰지 않는다. 수첩 GET 은 첫 선물을 아직 안 받았을 때만 한 번 쓴다.
 * - 봉지 뜯기는 tamagotchi.sticker.open-enabled(STICKER_OPEN_ENABLED, 운영 기본 끔)가 켜져 있을 때만 된다. 꺼져 있으면 뜯기는
 *   무엇으로 내든 아무것도 보거나 쓰지 않고 PACK_OPEN_OFF 로 거절하고, 문구점의 값마다 block = PACK_OPEN_OFF 다.
 *   수첩 · 첫 선물 · 별가루로 바꾸기(별가루만 쓴다) · 광장 덤 · 화면 사건은 그대로다 (2026-12-01: 토스에서는 유료 뽑기를 팔지 않는다).
 */
@Slf4j
@Service
@ConditionalOnProperty(name = "tamagotchi.sticker.enabled", havingValue = "true")
public class StickerService {

    static final ZoneId KST = ZoneId.of("Asia/Seoul");
    /** 멱등 키("sticker-open-{유저}-{requestId}")가 useRedInk 의 80자를 넘지 않게 */
    static final int MAX_REQUEST_ID = 40;
    private static final ObjectMapper JSON = new ObjectMapper();

    private final StickerCatalog catalog;
    private final StickerAccountRepository accountRepository;
    private final StickerStockRepository stockRepository;
    private final StickerPackStockRepository packStockRepository;
    private final StickerPackOpenRepository openRepository;
    private final StickerPackGrantRepository grantRepository;
    private final StickerPackCardRepository cardRepository;
    private final StickerEventRepository eventRepository;
    private final PointWalletRepository walletRepository;
    private final PointService pointService;
    private final Clock clock;
    private final boolean huntEnabled;
    private final boolean openEnabled;
    private final TransactionTemplate tx;
    private final TransactionTemplate newTx;
    /** 뽑기 난수 (테스트가 바꿀 수 있다) */
    private volatile java.util.function.Supplier<RandomGenerator> random = ThreadLocalRandom::current;

    public StickerService(StickerCatalog catalog, StickerAccountRepository accountRepository, StickerStockRepository stockRepository,
                          StickerPackStockRepository packStockRepository, StickerPackOpenRepository openRepository,
                          StickerPackGrantRepository grantRepository, StickerPackCardRepository cardRepository,
                          StickerEventRepository eventRepository, PointWalletRepository walletRepository,
                          PointService pointService, Clock clock, PlatformTransactionManager txManager,
                          @Value("${tamagotchi.sticker.hunt-enabled:false}") boolean huntEnabled,
                          @Value("${tamagotchi.sticker.open-enabled:false}") boolean openEnabled) {
        this.catalog = catalog;
        this.cardRepository = cardRepository;
        this.eventRepository = eventRepository;
        this.accountRepository = accountRepository;
        this.stockRepository = stockRepository;
        this.packStockRepository = packStockRepository;
        this.openRepository = openRepository;
        this.grantRepository = grantRepository;
        this.walletRepository = walletRepository;
        this.pointService = pointService;
        this.clock = clock;
        this.huntEnabled = huntEnabled;
        this.openEnabled = openEnabled;
        this.tx = new TransactionTemplate(txManager);
        this.newTx = new TransactionTemplate(txManager);
        this.newTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public StickerCatalog catalog() { return catalog; }

    /** 봉지 뜯기(잉크 · 붉은 잉크 · 쿠폰)가 켜져 있나 */
    public boolean openEnabled() { return openEnabled; }

    /** 광장 덤이 켜져 있으면 표의 확률, 꺼져 있으면 0 */
    public BigDecimal huntCouponChance() { return huntEnabled ? catalog.hunt().couponChance() : BigDecimal.ZERO; }
    public BigDecimal huntStickerChance() { return huntEnabled ? catalog.hunt().stickerChance() : BigDecimal.ZERO; }

    void useRandom(java.util.function.Supplier<RandomGenerator> random) {
        this.random = random;
    }

    // ── 수첩 (처음 열면 첫 선물)

    public Album album(User user) {
        Long uid = user.getId();
        boolean given = !grantRepository.existsByRef(starterRef(uid)) && giveStarter(uid);
        return tx.execute(st -> {
            Map<String, StickerStock> owned = owned(uid);
            int dust = accountRepository.findByUserId(uid).map(StickerAccount::getDust).orElse(0);
            Map<String, StickerPackStock> stocks = packStocks(uid);
            List<AlbumSticker> list = catalog.stickers().stream().map(s -> {
                StickerStock have = owned.get(s.id());
                List<Pack> in = catalog.packsContaining(s.id());
                Integer exchangeCost = in.isEmpty() ? null : catalog.dust().costOf(s.tier());
                return new AlbumSticker(s.id(), s.name(), s.emoji(), s.tier().name(), s.cost(), s.group(), s.body(), s.faction(),
                        have != null, have == null ? 0 : have.getExtra(), have == null ? null : have.getSource().name(),
                        have == null ? null : have.getOwnedAt(), in.stream().map(p -> new PackRef(p.id(), p.name())).toList(),
                        catalog.inStarter(s.id()), exchangeCost, have == null && exchangeCost != null && dust >= exchangeCost);
            }).toList();
            List<PackCoupons> coupons = catalog.packs().stream()
                    .map(p -> new PackCoupons(p.id(), p.name(), p.emoji(), stocks.containsKey(p.id()) ? stocks.get(p.id()).getCoupons() : 0))
                    .toList();
            return new Album(catalog.stickers().size(), ownedCount(owned), dust, catalog.dust().name(), coupons, starterView(given),
                    tierViews(), dustRulesView(), list);
        });
    }

    /** 첫 선물(스티커 + 쿠폰)을 한 번 준다. 이번에 줬으면 true (이미 받았으면 false) */
    private boolean giveStarter(Long uid) {
        String ref = starterRef(uid);
        return locked(uid, account -> {
            if (grantRepository.existsByRef(ref)) return false;
            Instant now = clock.instant();
            Map<String, StickerStock> owned = owned(uid);
            int before = ownedCount(owned);
            for (Sticker s : catalog.starter().stickers()) {
                if (!owned.containsKey(s.id())) owned.put(s.id(), stockRepository.save(new StickerStock(uid, s.id(), StickerSource.GIFT, ref, now)));
            }
            Map<String, Integer> coupons = catalog.starter().coupons();
            int after = 0;
            for (Map.Entry<String, Integer> c : coupons.entrySet()) {
                StickerPackStock stock = packStock(uid, c.getKey());
                stock.addCoupons(c.getValue());
                after = stock.getCoupons();
            }
            // 선물 표시 한 줄 (ref 가 고유라 두 번 주지 않는다). 쿠폰이 여러 봉지면 첫 봉지 이름으로 적고 수는 합한다
            String packId = coupons.isEmpty() ? catalog.packs().get(0).id() : coupons.keySet().iterator().next();
            int total = coupons.values().stream().mapToInt(Integer::intValue).sum();
            grantRepository.save(new StickerPackGrant(uid, packId, total, PackGrantReason.GIFT, ref, null, null, after, now));
            eventRepository.save(new StickerEvent(uid, StickerEventType.STARTER, packId, null, total, null, now));
            milestones(uid, before, ownedCount(owned), now);
            log.info("스티커 첫 선물 - user: {}, stickers: {}, coupons: {}", uid, catalog.starter().stickers().size(), coupons);
            return true;
        });
    }

    private static String starterRef(Long uid) {
        return "starter-" + uid;
    }

    private StarterView starterView(boolean given) {
        return new StarterView(given, catalog.starter().stickers().stream().map(Sticker::id).toList(), catalog.starter().coupons());
    }

    // ── 문구점

    public Shop shop(User user) {
        return tx.execute(st -> {
            Long uid = user.getId();
            Map<String, StickerStock> owned = owned(uid);
            Map<String, StickerPackStock> stocks = packStocks(uid);
            int dust = accountRepository.findByUserId(uid).map(StickerAccount::getDust).orElse(0);
            int allCoupons = stocks.values().stream().mapToInt(StickerPackStock::getCoupons).sum();
            Wallet wallet = new Wallet(inkOf(uid), redInkOf(uid), allCoupons, dust);
            List<PackView> packs = catalog.packs().stream().map(p -> packView(uid, p, owned, stocks.get(p.id()), wallet)).toList();
            StickerCatalog.HuntRules h = catalog.hunt();
            HuntView hunt = new HuntView(huntEnabled && (h.couponChance().signum() > 0 || h.stickerChance().signum() > 0),
                    new HuntOdds(h.couponChance().stripTrailingZeros(), StickerCatalog.percent(h.couponChance()), h.couponDailyCap(),
                            (int) huntCouponsToday(uid)),
                    new HuntOdds(h.stickerChance().stripTrailingZeros(), StickerCatalog.percent(h.stickerChance()), h.stickerDailyCap(),
                            (int) huntStickersToday(uid)));
            return new Shop(catalog.version(), catalog.changedAt(), wallet, tierViews(), hunt, packs);
        });
    }

    private PackView packView(Long uid, Pack p, Map<String, StickerStock> owned, StickerPackStock stock, Wallet wallet) {
        int coupons = stock == null ? 0 : stock.getCoupons();
        int opened = stock == null ? 0 : stock.getOpened();
        int sinceTop = stock == null ? 0 : stock.getSinceTop();
        int inkToday = p.inkDailyCap() == null ? 0 : (int) inkOpensToday(uid, p.id());
        Integer inkLeft = p.inkDailyCap() == null ? null : Math.max(0, p.inkDailyCap() - inkToday);
        List<PriceView> prices = new ArrayList<>();
        for (PackPay pay : StickerCatalog.PAY_ORDER) {
            Integer unit = p.priceOf(pay);
            if (unit == null) continue;
            int have = switch (pay) {
                case INK -> wallet.ink();
                case RED_INK -> wallet.redInk();
                default -> coupons;
            };
            List<PriceOption> options = p.multi().stream().map(n -> {
                String block = !openEnabled ? "PACK_OPEN_OFF"
                        : pay == PackPay.INK && inkLeft != null && n > inkLeft ? "INK_DAILY_CAP"
                        : have < unit * n ? shortOf(pay) : null;
                return new PriceOption(n, unit * n, block == null, block);
            }).toList();
            prices.add(new PriceView(pay.name(), unit, options));
        }
        List<ContentSticker> contents = p.contents().stream()
                .map(s -> new ContentSticker(s.id(), s.name(), s.emoji(), s.tier().name(), owned.containsKey(s.id())))
                .toList();
        return new PackView(p.id(), p.name(), p.emoji(), p.size(), p.multi(), coupons, p.inkDailyCap(), inkToday, inkLeft, opened,
                prices, contents, rules(p), odds(p, sinceTop));
    }

    /** 확률 표: 등급은 드문 것부터(무지개 → 반짝 → 별 → 기본), 한 장씩은 스티커 표의 순서. 뽑기와 같은 {@link StickerCatalog#chance} */
    private Odds odds(Pack p, int sinceTop) {
        List<TierOdds> tiers = new ArrayList<>();
        for (StickerTier t : List.of(StickerTier.RAINBOW, StickerTier.SHINY, StickerTier.STAR, StickerTier.BASIC)) {
            if (!p.tierOdds().containsKey(t)) continue;
            List<StickerOdds> one = p.contents().stream().filter(s -> s.tier() == t)
                    .map(s -> {
                        BigDecimal c = StickerCatalog.chance(p, s);
                        return new StickerOdds(s.id(), s.name(), s.emoji(), t.name(), c.stripTrailingZeros(), StickerCatalog.percent(c));
                    }).toList();
            BigDecimal tc = StickerCatalog.tierChance(p, t);
            StickerCatalog.Tier tv = catalog.tier(t);
            tiers.add(new TierOdds(t.name(), tv.name() + " 계책", tv.emoji(), tc.stripTrailingZeros(), StickerCatalog.percent(tc), one.size(), one));
        }
        PityView pity = p.pity() == null ? null : new PityView(p.pity().tier().name(), p.pity().after(), p.pity().slot(),
                sinceTop, sinceTop >= p.pity().after());
        return new Odds(tiers, pity);
    }

    /** "무엇이 나오나요" 의 글 (설계 3판 2.1절의 다섯 줄). 숫자 · 이름은 모두 표에서 만든다 */
    List<String> rules(Pack p) {
        List<String> out = new ArrayList<>();
        out.add("한 봉지에 계책 " + count(p.size()) + " 장이 나와요. 확률은 한 장마다예요.");
        if (p.noRepeat() && p.size() > 1) {
            if (p.size() == 2) {
                out.add("한 봉지 안에서는 같은 계책이 두 번 나오지 않아요. 둘째 장은 첫 장으로 나온 계책을 빼고, 남은 계책 가운데 같은 비율로 나와요.");
            } else {
                List<String> later = new ArrayList<>();
                for (int i = 2; i <= p.size(); i++) later.add(ordinal(i));
                out.add("한 봉지 안에서는 같은 계책이 두 번 나오지 않아요. " + String.join(" · ", later)
                        + " 장은 앞에서 나온 계책을 빼고, 남은 계책 가운데 같은 비율로 나와요.");
            }
        }
        if (p.pity() != null) {
            String label = catalog.tier(p.pity().tier()).name() + " 계책";
            String slot = ordinal(p.pity().slot());
            List<Sticker> top = p.contents().stream().filter(s -> s.tier() == p.pity().tier()).toList();
            String names = top.stream().map(Sticker::name).collect(Collectors.joining(" · "));
            String each = StickerCatalog.percent(BigDecimal.ONE.divide(BigDecimal.valueOf(top.size()), MathContext.DECIMAL64));
            String before = p.pity().slot() == 2 ? "첫 장이 " + catalog.tier(p.pity().tier()).name() + "면"
                    : "앞의 장에서 " + catalog.tier(p.pity().tier()).name() + "가 나왔으면";
            out.add(count(p.pity().after()) + " 봉지를 뜯는 동안 " + label + "이 한 번도 안 나왔으면, 다음 봉지의 " + slot + " 장은 꼭 "
                    + label + "이에요. (그 " + slot + " 장은 " + names + josa(names, "이", "가") + " " + each + "씩이에요. "
                    + before + " " + slot + " 장은 위 표대로예요.)");
        }
        List<PackPay> pays = List.of(PackPay.INK, PackPay.RED_INK, PackPay.COUPON).stream().filter(p.price()::containsKey).toList();
        int maxMulti = p.multi().stream().mapToInt(Integer::intValue).max().orElse(1);
        String same = pays.size() > 1
                ? pays.stream().map(StickerService::payWord).collect(Collectors.joining(" · ")) + " 가운데 무엇으로 뜯어도 확률은 같아요."
                : "";
        String multi = maxMulti > 1 ? maxMulti + "봉지를 한 번에 뜯어도 한 봉지씩 뜯는 것과 같아요." : "";
        String line = (same + " " + multi).trim();
        if (!line.isEmpty()) out.add(line);
        String dust = List.of(StickerTier.BASIC, StickerTier.STAR, StickerTier.SHINY, StickerTier.RAINBOW).stream()
                .filter(t -> p.tierOdds().containsKey(t))
                .map(t -> (t == StickerTier.BASIC ? catalog.tier(t).name() : catalog.tier(t).emoji()) + " " + catalog.dust().dupeOf(t))
                .collect(Collectors.joining(" · "));
        out.add("이미 가진 계책이 나오면 " + catalog.dust().name() + josa(catalog.dust().name(), "이", "가") + " 돼요. (" + dust + ")");
        return out;
    }

    private static String payWord(PackPay pay) {
        return switch (pay) {
            case INK -> "잉크";
            case RED_INK -> "붉은 잉크";
            case COUPON -> "쿠폰";
            case HUNT -> "사냥";
            case QUEST -> "퀘스트";
        };
    }

    /** 받침이 있으면 a(이), 없으면 b(가) */
    static String josa(String word, String a, String b) {
        if (word == null || word.isEmpty()) return b;
        char c = word.charAt(word.length() - 1);
        return c >= 0xAC00 && c <= 0xD7A3 && (c - 0xAC00) % 28 != 0 ? a : b;
    }

    private static final String[] COUNTS = {"", "한", "두", "세", "네", "다섯", "여섯", "일곱", "여덟", "아홉", "열"};
    private static final String[] ORDINALS = {"", "첫째", "둘째", "셋째", "넷째", "다섯째", "여섯째", "일곱째", "여덟째", "아홉째", "열째"};

    static String count(int n) {
        return n > 0 && n < COUNTS.length ? COUNTS[n] : String.valueOf(n);
    }

    static String ordinal(int n) {
        return n > 0 && n < ORDINALS.length ? ORDINALS[n] : n + "번째";
    }

    // ── 뜯기

    /**
     * 봉지를 count 개(표의 multi 가운데 하나, 비우면 1) 뜯는다. pay = INK · RED_INK · COUPON (꼭 보낸다: 무엇으로 낼지는 유저가 고른다).
     * 같은 requestId 는 같은 결과(replay)를 돌려주고 아무것도 다시 받지 않는다. 오류면 아무것도 빠지지 않는다(한 트랜잭션).
     * count 봉지는 한 봉지씩 차례로 뽑으며 봉지마다 천장 세기를 고친다 (한 봉지씩 count 번 뜯은 것과 같다).
     * 뜯기가 꺼져 있으면(open-enabled=false) 맨 먼저 PACK_OPEN_OFF 로 거절한다: 잠그지도, 값을 받지도, 지난 결과를 돌려주지도 않는다
     */
    public OpenResult open(User user, String packId, String requestId, String payRaw, Integer countRaw) {
        if (!openEnabled) throw new CodedException("PACK_OPEN_OFF", "지금은 봉지를 뜯을 수 없어요.");
        String rid = requestId(requestId);
        Pack pack = catalog.pack(packId).orElseThrow(() -> new CodedException("UNKNOWN_PACK", "없는 봉지예요."));
        PackPay pay = pay(payRaw);
        int n = countRaw == null ? 1 : countRaw;
        if (!pack.multi().contains(n)) throw new CodedException("BAD_COUNT", "한 번에 뜯을 수 있는 봉지 수는 " + pack.multi() + " 가운데 하나예요.");
        Integer unit = pack.priceOf(pay);
        if (unit == null) throw new CodedException("PACK_NOT_FOR_SALE", "이것으로는 뜯을 수 없는 봉지예요.");
        int total = unit * n;
        Long uid = user.getId();
        return locked(uid, account -> {
            List<StickerPackOpen> done = openRepository.findByUserIdAndRequestIdOrderBySeqAsc(uid, rid);
            if (!done.isEmpty()) return result(uid, rid, done, true);

            StickerPackStock stock = packStock(uid, pack.id());
            // 값을 받기 전에 거절할 수 있는 것을 다 본다 (usePoint 는 Redis 에 키를 먼저 적어서, 그 뒤에 실패하면 같은 requestId 를 못 쓴다)
            String key = "sticker-open-" + uid + "-" + rid;
            String payRef = switch (pay) {   // point_transaction.idempotency_key 에 남는 글자
                case INK -> key;
                case RED_INK -> PointService.RED_USE_KEY_PREFIX + key;
                default -> null;
            };
            switch (pay) {
                case INK -> {
                    if (pack.inkDailyCap() != null && inkOpensToday(uid, pack.id()) + n > pack.inkDailyCap()) {
                        throw new CodedException("INK_DAILY_CAP", "잉크로는 하루 " + pack.inkDailyCap() + "봉지까지 뜯어요.");
                    }
                    if (inkOf(uid) < total) throw new CodedException("NOT_ENOUGH_INK", "잉크가 모자라요.");
                    try {
                        pointService.usePoint(user, total, key);
                    } catch (CodedException e) {
                        throw e;
                    } catch (IllegalStateException e) {   // 이미 처리된 키 (앞에서 실패한 requestId) · 그 사이 잔액이 줄었음
                        throw new CodedException("BUSY", e.getMessage() + " 새 요청으로 다시 해 주세요.");
                    }
                }
                case RED_INK -> {
                    if (redInkOf(uid) < total) throw new CodedException("NOT_ENOUGH_RED_INK", "붉은 잉크가 모자라요.");
                    // 알 깨우기와 같은 방식: 멱등 키(point_transaction 의 고유 키)로 한 번만 뺀다. 내역이 붉은 잉크 USE 로 남는다
                    pointService.useRedInk(user, total, key);
                }
                case COUPON -> {
                    if (stock.getCoupons() < n) throw new CodedException("NOT_ENOUGH_COUPON", "봉지 쿠폰이 모자라요.");
                    stock.spendCoupons(n);
                }
                default -> throw new CodedException("BAD_PAY", "pay 는 INK · RED_INK · COUPON 이에요.");
            }
            Map<String, StickerStock> owned = owned(uid);
            List<StickerPackOpen> rows = new ArrayList<>();
            RandomGenerator r = random.get();
            for (int seq = 1; seq <= n; seq++) {
                rows.add(openOne(uid, account, pack, stock, owned, rid, seq, n, pay, unit, payRef, r));
            }
            log.info("스티커 봉지 뜯기 - user: {}, pack: {}, pay: {} {} x{}, pity: {}, since: {}", uid, pack.id(), pay, unit, n,
                    rows.stream().filter(StickerPackOpen::isPity).count(), stock.getSinceTop());
            return result(uid, rid, rows, false);
        });
    }

    // ── 별가루로 바꾸기

    /** 봉지에 든 스티커 가운데 없는 것을 별가루로 바꾼다 (선물에만 있는 스티커는 대상이 아니다) */
    public ExchangeResult exchange(User user, String stickerId, String requestId) {
        String rid = requestId(requestId);
        Sticker sticker = catalog.sticker(stickerId).orElseThrow(() -> new CodedException("UNKNOWN_STICKER", "없는 계책이에요."));
        Long uid = user.getId();
        String ref = "dust-" + uid + "-" + rid;
        return locked(uid, account -> {
            Optional<StickerStock> done = stockRepository.findFirstByUserIdAndRef(uid, ref);
            if (done.isPresent()) {
                Sticker s = catalog.sticker(done.get().getStickerId()).orElse(sticker);
                return new ExchangeResult(rid, true, head(s), catalog.dust().costOf(s.tier()), account.getDust(),
                        ownedCount(owned(uid)), catalog.stickers().size());
            }
            if (catalog.packsContaining(sticker.id()).isEmpty()) throw new CodedException("NOT_EXCHANGEABLE", "봉지에 없는 계책은 바꾸지 않아요.");
            int cost = catalog.dust().costOf(sticker.tier());
            if (stockRepository.findByUserIdAndStickerId(uid, sticker.id()).isPresent()) {
                throw new CodedException("ALREADY_OWNED", "이미 가진 계책이에요.");
            }
            if (account.getDust() < cost) throw new CodedException("NOT_ENOUGH_DUST", catalog.dust().name() + "가 모자라요.");
            Map<String, StickerStock> owned = owned(uid);
            int before = ownedCount(owned);
            Instant now = clock.instant();
            account.spendDust(cost);
            owned.put(sticker.id(), stockRepository.save(new StickerStock(uid, sticker.id(), StickerSource.DUST, ref, now)));
            eventRepository.save(new StickerEvent(uid, StickerEventType.EXCHANGE, null, sticker.id(), cost, sticker.tier().name(), now));
            milestones(uid, before, ownedCount(owned), now);
            log.info("스티커 별가루로 바꾸기 - user: {}, sticker: {}, dust: -{} → {}", uid, sticker.id(), cost, account.getDust());
            return new ExchangeResult(rid, false, head(sticker), cost, account.getDust(), ownedCount(owned(uid)), catalog.stickers().size());
        });
    }

    // ── 광장 사냥의 덤 (StickerPackDropService 가 부른다)

    /**
     * 걸린 덤을 넣는다: coupon 이면 couponPack 의 쿠폰 한 장(하루 couponDailyCap 까지), sticker 면 stickerFrom 봉지의 한 장씩 확률로
     * 스티커 한 장(하루 stickerDailyCap 까지, 천장 세기는 건드리지 않는다). 둘 다 상한이면 아무것도 쓰지 않고 null.
     * DB 일은 모두 새 트랜잭션 안에서 한다: 사냥의 트랜잭션에 끼어든 읽기가 실패하면 사냥까지 되돌려지기 때문이다.
     * 하루 상한은 지갑 줄을 잠근 뒤 다시 센다. 같은 사람의 덤은 이 잠금으로 한 줄로 서고, 잠그기 전에 무엇도 읽지 않은 트랜잭션에서
     * 세므로(MySQL REPEATABLE READ 는 첫 읽기 때 본 것을 끝까지 본다) 앞사람이 넣고 커밋한 줄까지 센다.
     * pick: 스티커라면 어느 것인지 굴린 값
     */
    public StickerHuntDrop huntDrop(long userId, String enemy, boolean coupon, boolean sticker, double pick, Integer killNo) {
        StickerCatalog.HuntRules rules = catalog.hunt();
        // 잠그기 전에 먼저 본다(따로 짧은 트랜잭션): 줄 게 없으면 잠그지도 쓰지도 않는다
        Boolean any = newTx.execute(st -> (coupon && huntCouponsToday(userId) < rules.couponDailyCap())
                || (sticker && huntStickersToday(userId) < rules.stickerDailyCap()));
        if (!Boolean.TRUE.equals(any)) return null;
        return newTx.execute(st -> {
            // 기다리지 않고 잠근다(NOWAIT): 같은 사람이 잉크로 봉지를 뜯는 중이면 그쪽은 이 사냥의 지갑 줄을 기다리고 있을 수 있어
            // 여기서 기다리면 서로 기다린다. 잠겨 있으면 이번 한 마리 몫은 건너뛴다(예외 → 부른 쪽이 로그만 남긴다)
            // 이 트랜잭션의 첫 일이 잠금이어야 한다: 아래 세기가 잠근 뒤의 모습을 본다
            StickerAccount account = accountRepository.tryLockByUserId(userId)
                    .orElseGet(() -> accountRepository.saveAndFlush(new StickerAccount(userId)));
            boolean giveCoupon = coupon && huntCouponsToday(userId) < rules.couponDailyCap();
            boolean giveSticker = sticker && huntStickersToday(userId) < rules.stickerDailyCap();
            if (!giveCoupon && !giveSticker) return null;
            Instant now = clock.instant();
            String foe = enemy == null ? null : enemy.length() <= 40 ? enemy : enemy.substring(0, 40);
            StickerHuntDrop.Coupon c = null;
            StickerHuntDrop.Sticker s = null;
            if (giveCoupon) {
                StickerPackStock stock = packStock(userId, rules.couponPack());
                stock.addCoupons(1);
                grantRepository.save(new StickerPackGrant(userId, rules.couponPack(), 1, PackGrantReason.HUNT,
                        "hunt-" + userId + "-" + UUID.randomUUID(), foe, killNo, stock.getCoupons(), now));
                c = new StickerHuntDrop.Coupon(rules.couponPack(), stock.getCoupons());
                log.info("광장 덤: 봉지 쿠폰 - user: {}, enemy: {}, pack: {}, coupons: {}", userId, enemy, rules.couponPack(), stock.getCoupons());
            }
            if (giveSticker) {
                Pack pool = catalog.pack(rules.stickerFrom()).orElseThrow();
                Sticker one = StickerPackRoller.pickOne(pool, pick);
                Map<String, StickerStock> owned = owned(userId);
                int before = ownedCount(owned);
                String rid = "hunt-" + UUID.randomUUID();
                CardRecord card = apply(userId, account, owned, one, 1, StickerSource.HUNT, rid, now);
                int after = ownedCount(owned);
                StickerPackOpen row = openRepository.save(new StickerPackOpen(userId, pool.id(), catalog.version(), rid, 1, PackPay.HUNT, 0,
                        json(List.of(card)), false, card.dust(), 1, after, null, foe, killNo, now));
                saveCards(row, List.of(card), -1);
                milestones(userId, before, after, now);
                s = new StickerHuntDrop.Sticker(one.id(), one.name(), one.emoji(), one.tier().name(), card.isNew(), card.dust(), after,
                        catalog.stickers().size(), card.isNew() && tierCount(owned, one.tier()) == 1);
                log.info("광장 덤: 스티커 - user: {}, enemy: {}, sticker: {}, new: {}, dust: {}", userId, enemy, one.id(), card.isNew(), card.dust());
            }
            return c == null && s == null ? null : new StickerHuntDrop(c, s);
        });
    }

    // ── 퀘스트 보상 계책 한 장 (InkQuestService 가 부른다)

    /**
     * 계책 한 장을 준다 (rank-collect-design.md 4.3): 광장 덤과 같은 봉지 표(hunt.stickerFrom, 숲 봉지)의 등급 확률로 한 장, 이미 가졌으면 별가루.
     * 출처는 QUEST, 봉지 기록은 pay = QUEST 한 줄(사냥 하루 상한 · 퀘스트 CARD 세기에는 들지 않는다). ref 로 한 번만: 같은 ref 면 그때 준 장을 돌려준다.
     * 부른 쪽 트랜잭션에 함께 든다 (계정 줄을 잠근다): 퀘스트 받기가 되돌려지면 이 장도 되돌려진다.
     */
    public StickerHuntDrop.Sticker questCard(long userId, String ref) {
        Pack pool = catalog.pack(catalog.hunt().stickerFrom()).orElseThrow();
        return locked(userId, account -> {
            List<StickerPackOpen> done = openRepository.findByUserIdAndRequestIdOrderBySeqAsc(userId, ref);
            if (!done.isEmpty()) {
                OpenResult r = result(userId, ref, done, true);
                Card c = r.packs().get(0).cards().get(0);
                return new StickerHuntDrop.Sticker(c.id(), c.name(), c.emoji(), c.tier(), c.isNew(), c.dust(), r.owned(), r.total(), false);
            }
            Sticker one = StickerPackRoller.pickOne(pool, random.get().nextDouble());
            Instant now = clock.instant();
            Map<String, StickerStock> owned = owned(userId);
            int before = ownedCount(owned);
            CardRecord card = apply(userId, account, owned, one, 1, StickerSource.QUEST, ref, now);
            int after = ownedCount(owned);
            StickerPackOpen row = openRepository.save(new StickerPackOpen(userId, pool.id(), catalog.version(), ref, 1, PackPay.QUEST, 0,
                    json(List.of(card)), false, card.dust(), 1, after, null, null, null, now));
            saveCards(row, List.of(card), -1);
            milestones(userId, before, after, now);
            log.info("퀘스트 계책 - user: {}, ref: {}, sticker: {}, new: {}, dust: {}", userId, ref, one.id(), card.isNew(), card.dust());
            return new StickerHuntDrop.Sticker(one.id(), one.name(), one.emoji(), one.tier().name(), card.isNew(), card.dust(), after,
                    catalog.stickers().size(), card.isNew() && tierCount(owned, one.tier()) == 1);
        });
    }

    /** 가진 장수 (표에 있는 것만) */
    public int ownedCount(long userId) {
        return ownedCount(owned(userId));
    }

    /** 이 등급에서 가진 장수 */
    private int tierCount(Map<String, StickerStock> owned, StickerTier tier) {
        return (int) catalog.stickers().stream().filter(s -> s.tier() == tier && owned.containsKey(s.id())).count();
    }

    // ── 안쪽

    /** 한 봉지: 뽑고, 스티커와 별가루를 넣고, 천장 세기를 고치고, 봉지 한 줄 · 장마다 한 줄 · 절반/전부를 적는다 (잠근 트랜잭션 안에서) */
    private StickerPackOpen openOne(Long uid, StickerAccount account, Pack pack, StickerPackStock stock, Map<String, StickerStock> owned,
                                    String rid, int seq, int batch, PackPay pay, int unit, String payRef, RandomGenerator r) {
        int sinceTop = stock.getSinceTop();
        int before = ownedCount(owned);
        StickerPackRoller.Roll roll = StickerPackRoller.roll(pack, sinceTop, r);
        Instant now = clock.instant();
        List<CardRecord> cards = new ArrayList<>();
        int dust = 0;
        int slot = 1;
        for (Sticker s : roll.cards()) {
            CardRecord c = apply(uid, account, owned, s, slot++, StickerSource.PACK, "open-" + uid + "-" + rid, now);
            dust += c.dust();
            cards.add(c);
        }
        stock.opened(StickerPackRoller.nextSinceTop(pack, sinceTop, roll));
        int after = ownedCount(owned);
        StickerPackOpen row = openRepository.save(new StickerPackOpen(uid, pack.id(), catalog.version(), rid, seq, pay, unit, json(cards),
                roll.pity(), dust, batch, after, payRef, null, null, now));
        saveCards(row, cards, roll.pity() ? pack.pity().slot() : -1);
        milestones(uid, before, after, now);
        return row;
    }

    /** 장마다 한 줄 (sticker_pack_card). pitySlot: 천장으로 고른 장의 자리 (없으면 -1) */
    private void saveCards(StickerPackOpen row, List<CardRecord> cards, int pitySlot) {
        for (CardRecord c : cards) {
            cardRepository.save(new StickerPackCard(row.getId(), row.getUserId(), row.getPackId(), row.getPackVersion(), row.getPay(),
                    c.slot(), c.id(), StickerTier.valueOf(c.tier()), c.isNew(), c.dust(), c.slot() == pitySlot, row.getCreatedAt()));
        }
    }

    /** 가진 장수가 절반(전체의 반 올림) · 전부를 넘은 때를 한 번씩 적는다 (가진 스티커는 줄지 않으므로 넘는 것은 한 번뿐이다) */
    private void milestones(Long uid, int before, int after, Instant now) {
        int total = catalog.stickers().size();
        int half = (total + 1) / 2;
        if (before < half && after >= half) eventRepository.save(new StickerEvent(uid, StickerEventType.HALF, null, null, after, null, now));
        if (before < total && after >= total) eventRepository.save(new StickerEvent(uid, StickerEventType.FULL, null, null, after, null, now));
    }

    /** 한 장을 넣는다: 없던 것이면 수첩에, 가진 것이면 별가루로 */
    private CardRecord apply(Long uid, StickerAccount account, Map<String, StickerStock> owned, Sticker s, int slot,
                             StickerSource source, String ref, Instant now) {
        StickerStock have = owned.get(s.id());
        if (have == null) {
            owned.put(s.id(), stockRepository.save(new StickerStock(uid, s.id(), source, ref, now)));
            return new CardRecord(slot, s.id(), s.tier().name(), true, 0);
        }
        have.addExtra();
        int d = catalog.dust().dupeOf(s.tier());
        account.addDust(d);
        return new CardRecord(slot, s.id(), s.tier().name(), false, d);
    }

    private static String json(List<CardRecord> cards) {
        try {
            return JSON.writeValueAsString(cards);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("뜯은 결과를 적지 못했어요.", e);
        }
    }

    private OpenResult result(Long uid, String rid, List<StickerPackOpen> rows, boolean replay) {
        StickerPackOpen first = rows.get(0);
        List<OpenedPack> packs = new ArrayList<>();
        int dustGained = 0;
        for (StickerPackOpen row : rows) {
            List<CardRecord> recs;
            try {
                recs = JSON.readValue(row.getResult(), new TypeReference<List<CardRecord>>() {});
            } catch (JsonProcessingException e) {
                throw new IllegalStateException("뜯은 결과를 읽지 못했어요.", e);
            }
            List<Card> cards = recs.stream().map(c -> {
                Optional<Sticker> s = catalog.sticker(c.id());
                return new Card(c.slot(), c.id(), s.map(Sticker::name).orElse(c.id()), s.map(Sticker::emoji).orElse(""),
                        c.tier(), c.isNew(), c.dust());
            }).toList();
            packs.add(new OpenedPack(row.getSeq(), row.isPity(), cards));
            dustGained += row.getDust();
        }
        Optional<Pack> pack = catalog.pack(first.getPackId());
        PackHead head = new PackHead(first.getPackId(), pack.map(Pack::name).orElse(first.getPackId()), pack.map(Pack::emoji).orElse(""));
        Optional<StickerPackStock> stock = packStockRepository.findByUserIdAndPackId(uid, first.getPackId());
        int dust = accountRepository.findByUserId(uid).map(StickerAccount::getDust).orElse(0);
        Wallet wallet = new Wallet(inkOf(uid), redInkOf(uid), stock.map(StickerPackStock::getCoupons).orElse(0), dust);
        Integer cap = pack.map(Pack::inkDailyCap).orElse(null);
        Integer inkLeft = cap == null ? null : (int) Math.max(0, cap - inkOpensToday(uid, first.getPackId()));
        Integer pityAfter = pack.map(Pack::pity).map(StickerCatalog.Pity::after).orElse(null);
        int price = rows.stream().mapToInt(StickerPackOpen::getPrice).sum();
        return new OpenResult(rid, replay, head, first.getPay().name(), rows.size(), price, first.getPackVersion(), packs, dustGained,
                wallet, inkLeft, stock.map(StickerPackStock::getSinceTop).orElse(0), pityAfter, ownedCount(owned(uid)), catalog.stickers().size());
    }

    /** 계정 줄을 만들어 두고(없으면), 잠근 트랜잭션에서 일을 한다. 겹침 · 고유 키 충돌은 BUSY 로 알린다 */
    private <T> T locked(Long uid, Function<StickerAccount, T> work) {
        ensureAccount(uid);
        try {
            return tx.execute(st -> work.apply(accountRepository.lockByUserId(uid).orElseThrow()));
        } catch (DataIntegrityViolationException | PessimisticLockingFailureException | ObjectOptimisticLockingFailureException e) {
            log.warn("스티커 요청이 겹침 - user: {}", uid, e);
            throw new CodedException("BUSY", "요청이 겹쳤어요. 같은 요청을 다시 보내 주세요.");
        }
    }

    /** sticker_account 줄이 없으면 만든다 (따로 커밋: 동시에 만들면 한쪽이 고유 키에 걸리고 다시 읽는다) */
    void ensureAccount(Long uid) {
        if (accountRepository.findByUserId(uid).isPresent()) return;
        try {
            newTx.executeWithoutResult(st -> {
                if (accountRepository.findByUserId(uid).isEmpty()) accountRepository.saveAndFlush(new StickerAccount(uid));
            });
        } catch (DataIntegrityViolationException e) {
            log.debug("스티커 계정을 동시에 만듦 - user: {}", uid);
        }
    }

    private StickerPackStock packStock(Long uid, String packId) {
        return packStockRepository.findByUserIdAndPackId(uid, packId)
                .orElseGet(() -> packStockRepository.save(new StickerPackStock(uid, packId)));
    }

    private Map<String, StickerStock> owned(Long uid) {
        Map<String, StickerStock> out = new HashMap<>();
        for (StickerStock s : stockRepository.findByUserId(uid)) out.put(s.getStickerId(), s);
        return out;
    }

    private int ownedCount(Map<String, StickerStock> owned) {
        return (int) catalog.stickers().stream().filter(s -> owned.containsKey(s.id())).count();
    }

    private Map<String, StickerPackStock> packStocks(Long uid) {
        Map<String, StickerPackStock> out = new LinkedHashMap<>();
        for (StickerPackStock s : packStockRepository.findByUserId(uid)) out.put(s.getPackId(), s);
        return out;
    }

    private static String shortOf(PackPay pay) {
        return switch (pay) {
            case INK -> "NOT_ENOUGH_INK";
            case RED_INK -> "NOT_ENOUGH_RED_INK";
            default -> "NOT_ENOUGH_COUPON";
        };
    }

    private int inkOf(Long uid) {
        return walletRepository.findByUserId(uid).map(PointWallet::getBalance).orElse(0);
    }

    private int redInkOf(Long uid) {
        return walletRepository.findByUserId(uid).map(PointWallet::redInkBalance).orElse(0);
    }

    private Instant todayStart() {
        return ZonedDateTime.ofInstant(clock.instant(), KST).toLocalDate().atStartOfDay(KST).toInstant();
    }

    /** 오늘(한국 날짜) 이 봉지를 잉크로 뜯은 봉지 수 */
    private long inkOpensToday(Long uid, String packId) {
        return openRepository.countByUserIdAndPackIdAndPayAndCreatedAtGreaterThanEqual(uid, packId, PackPay.INK, todayStart());
    }

    /** 오늘 광장에서 받은 쿠폰 기록 수 */
    private long huntCouponsToday(Long uid) {
        return grantRepository.countByUserIdAndReasonAndCreatedAtGreaterThanEqual(uid, PackGrantReason.HUNT, todayStart());
    }

    /** 오늘 광장에서 그대로 떨어진 스티커 수 */
    private long huntStickersToday(Long uid) {
        return openRepository.countByUserIdAndPayAndCreatedAtGreaterThanEqual(uid, PackPay.HUNT, todayStart());
    }

    private List<TierView> tierViews() {
        List<TierView> out = new ArrayList<>();
        for (StickerTier t : StickerTier.values()) {
            StickerCatalog.Tier v = catalog.tier(t);
            out.add(new TierView(t.name(), v.name(), v.emoji()));
        }
        return out;
    }

    private DustRulesView dustRulesView() {
        Map<String, Integer> dupe = new LinkedHashMap<>();
        Map<String, Integer> cost = new LinkedHashMap<>();
        for (StickerTier t : StickerTier.values()) {
            dupe.put(t.name(), catalog.dust().dupeOf(t));
            cost.put(t.name(), catalog.dust().costOf(t));
        }
        return new DustRulesView(dupe, cost);
    }

    private static StickerHead head(Sticker s) {
        return new StickerHead(s.id(), s.name(), s.emoji(), s.tier().name());
    }

    private static String requestId(String raw) {
        if (raw == null || raw.isBlank() || raw.trim().length() > MAX_REQUEST_ID) {
            throw new CodedException("BAD_REQUEST_ID", "요청 번호(requestId)가 없거나 " + MAX_REQUEST_ID + "자를 넘어요.");
        }
        return raw.trim();
    }

    private static PackPay pay(String raw) {
        String v = raw == null ? "" : raw.trim().toUpperCase(Locale.ROOT);
        return switch (v) {
            case "INK" -> PackPay.INK;
            case "RED_INK" -> PackPay.RED_INK;
            case "COUPON" -> PackPay.COUPON;
            default -> throw new CodedException("BAD_PAY", "pay 는 INK · RED_INK · COUPON 가운데 하나예요.");
        };
    }
}
