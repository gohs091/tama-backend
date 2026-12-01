package com.tamagochi.tamagochi.service.sticker;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.tamagochi.tamagochi.domain.point.PointTransaction;
import com.tamagochi.tamagochi.domain.sticker.PackGrantReason;
import com.tamagochi.tamagochi.domain.sticker.PackPay;
import com.tamagochi.tamagochi.domain.sticker.StickerCatalog;
import com.tamagochi.tamagochi.domain.sticker.StickerEvent;
import com.tamagochi.tamagochi.domain.sticker.StickerEventType;
import com.tamagochi.tamagochi.domain.sticker.StickerHuntDrop;
import com.tamagochi.tamagochi.domain.sticker.StickerPackCard;
import com.tamagochi.tamagochi.domain.sticker.StickerPackOpen;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.repository.sticker.StickerPackCardRepository;
import com.tamagochi.tamagochi.service.point.PointService;
import com.tamagochi.tamagochi.service.sticker.StickerViews.*;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;

import java.io.InputStream;
import java.util.List;
import java.util.SplittableRandom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** 스티커 봉지 서비스: 첫 선물 · 문구점 · 뜯기(값 셋 · 5봉지 · 멱등 · 되돌림) · 바꾸기 · 광장 덤 · 기록 */
class StickerServiceTest extends StickerTestSupport {

    @Autowired StickerPackDropService dropService;
    @Autowired PointService pointService;
    @Autowired PlatformTransactionManager txManager;

    private long rows(User u) {
        return openRepository.findByUserIdOrderByIdAsc(u.getId()).size() + cardRepository.findByUserIdOrderByIdAsc(u.getId()).size()
                + grantRepository.findByUserIdOrderByIdAsc(u.getId()).size() + eventRepository.findByUserIdOrderByIdAsc(u.getId()).size()
                + stockRepository.findByUserId(u.getId()).size() + packStockRepository.findByUserId(u.getId()).size()
                + (accountRepository.findByUserId(u.getId()).isPresent() ? 1 : 0);
    }

    @Test
    @DisplayName("수첩을 처음 열면 첫 선물(스티커 다섯 장 + 쿠폰 세 장)을 한 번만 준다. 기록: 선물 줄 · STARTER 사건")
    void starterOnce() {
        User u = newUser(0, 0);
        Album first = stickerService.album(u);
        assertThat(first.starter().given()).isTrue();
        assertThat(first.owned()).isEqualTo(5);
        assertThat(first.coupons()).extracting(PackCoupons::count).containsExactly(3);
        assertThat(first.stickers()).hasSize(34);
        assertThat(first.stickers().stream().filter(AlbumSticker::owned).map(AlbumSticker::id))
                .containsExactlyInAnyOrder("border", "scribble", "skB", "shadow", "lastStand");
        AlbumSticker border = first.stickers().stream().filter(s -> s.id().equals("border")).findFirst().orElseThrow();
        assertThat(border.source()).isEqualTo("GIFT");
        assertThat(border.starter()).isTrue();
        assertThat(border.exchangeCost()).isNull();
        AlbumSticker mirror = first.stickers().stream().filter(s -> s.id().equals("mirror")).findFirst().orElseThrow();
        assertThat(mirror.from()).extracting(PackRef::id).containsExactly("forest");
        assertThat(mirror.exchangeCost()).isEqualTo(60);

        Album again = stickerService.album(u);
        assertThat(again.starter().given()).isFalse();
        assertThat(again.owned()).isEqualTo(5);
        assertThat(coupons(u)).isEqualTo(3);
        assertThat(grantRepository.findByUserIdOrderByIdAsc(u.getId())).singleElement()
                .satisfies(g -> {
                    assertThat(g.getReason()).isEqualTo(PackGrantReason.GIFT);
                    assertThat(g.getCoupons()).isEqualTo(3);
                    assertThat(g.getCouponsAfter()).isEqualTo(3);
                });
        assertThat(eventRepository.findByUserIdAndTypeOrderByIdAsc(u.getId(), StickerEventType.STARTER)).hasSize(1);
    }

    @Test
    @DisplayName("문구점은 아무것도 쓰지 않는다. 값 셋 · 1/5봉지 · 확률 표(29줄 합 100%) · 규칙 다섯 줄 · 천장 · 판 번호")
    void shop() {
        User u = newUser(1200, 3);
        long before = rows(u);
        Shop shop = stickerService.shop(u);
        assertThat(rows(u)).isEqualTo(before);

        assertThat(shop.version()).isEqualTo(5);
        assertThat(shop.wallet()).isEqualTo(new Wallet(1200, 3, 0, 0));
        assertThat(shop.hunt().on()).isTrue();
        assertThat(shop.hunt().coupon().percent()).isEqualTo("0%");
        assertThat(shop.hunt().sticker().percent()).isEqualTo("3%");
        PackView p = shop.packs().get(0);
        assertThat(p.id()).isEqualTo("forest");
        assertThat(p.inkDailyCap()).isNull();
        assertThat(p.inkOpensLeftToday()).isNull();
        assertThat(p.prices()).extracting(PriceView::pay).containsExactly("COUPON", "INK", "RED_INK");
        PriceView ink = p.prices().get(1);
        assertThat(ink.unit()).isEqualTo(500);
        assertThat(ink.options()).containsExactly(new PriceOption(1, 500, true, null), new PriceOption(5, 2500, false, "NOT_ENOUGH_INK"));
        assertThat(p.prices().get(0).options().get(0).block()).isEqualTo("NOT_ENOUGH_COUPON");
        assertThat(p.prices().get(2).options()).containsExactly(new PriceOption(1, 1, true, null), new PriceOption(5, 5, false, "NOT_ENOUGH_RED_INK"));

        assertThat(p.odds().tiers()).extracting(TierOdds::tier).containsExactly("RAINBOW", "SHINY", "STAR", "BASIC");
        assertThat(p.odds().tiers()).extracting(TierOdds::percent).containsExactly("4.6%", "15.4%", "40%", "40%");
        assertThat(p.odds().tiers()).extracting(TierOdds::count).containsExactly(4, 7, 10, 8);
        List<StickerOdds> one = p.odds().tiers().stream().flatMap(t -> t.stickers().stream()).toList();
        assertThat(one).hasSize(29);
        assertThat(one.stream().map(StickerOdds::chance).reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add)).isEqualByComparingTo("1");
        assertThat(p.odds().pity()).isEqualTo(new PityView("RAINBOW", 10, 2, 0, false));

        assertThat(p.rules()).containsExactly(
                "한 봉지에 스티커 두 장이 나와요. 확률은 한 장마다예요.",
                "한 봉지 안에서는 같은 스티커가 두 번 나오지 않아요. 둘째 장은 첫 장으로 나온 스티커를 빼고, 남은 스티커 가운데 같은 비율로 나와요.",
                "열 봉지를 뜯는 동안 무지개 스티커가 한 번도 안 나왔으면, 다음 봉지의 둘째 장은 꼭 무지개 스티커예요. (그 둘째 장은 거울 · 소환 · 천적 · 거인 사냥이 25%씩이에요. 첫 장이 무지개면 둘째 장은 위 표대로예요.)",
                "잉크 · 붉은 잉크 · 쿠폰 가운데 무엇으로 뜯어도 확률은 같아요. 5봉지를 한 번에 뜯어도 한 봉지씩 뜯는 것과 같아요.",
                "이미 가진 스티커가 나오면 별가루가 돼요. (기본 1 · ⭐ 1 · ✨ 3 · 🌈 8)");
    }

    @Test
    @DisplayName("쿠폰으로 뜯기: 쿠폰 −1, 두 장은 서로 다르다. 같은 requestId 는 같은 결과이고 쿠폰이 다시 빠지지 않는다. 기록: 봉지 한 줄 · 장마다 한 줄")
    void openWithCouponAndReplay() {
        User u = newUser(0, 0);
        stickerService.album(u);   // 첫 선물: 쿠폰 3
        String rid = rid();
        OpenResult r = stickerService.open(u, "forest", rid, "COUPON", null);
        assertThat(r.replay()).isFalse();
        assertThat(r.count()).isEqualTo(1);
        assertThat(r.price()).isEqualTo(1);
        assertThat(r.packVersion()).isEqualTo(5);
        assertThat(r.packs()).singleElement().satisfies(p -> {
            assertThat(p.seq()).isEqualTo(1);
            assertThat(p.cards()).hasSize(2);
            assertThat(p.cards().get(0).id()).isNotEqualTo(p.cards().get(1).id());
        });
        assertThat(r.wallet().coupons()).isEqualTo(2);
        assertThat(coupons(u)).isEqualTo(2);

        OpenResult again = stickerService.open(u, "forest", rid, "COUPON", null);
        assertThat(again.replay()).isTrue();
        assertThat(again.packs()).isEqualTo(r.packs());
        assertThat(coupons(u)).isEqualTo(2);

        List<StickerPackOpen> opens = openRepository.findByUserIdOrderByIdAsc(u.getId());
        assertThat(opens).singleElement().satisfies(o -> {
            assertThat(o.getPay()).isEqualTo(PackPay.COUPON);
            assertThat(o.getPrice()).isEqualTo(1);
            assertThat(o.getBatch()).isEqualTo(1);
            assertThat(o.getPackVersion()).isEqualTo(5);
            assertThat(o.getOwnedAfter()).isEqualTo(r.owned());
            assertThat(o.getPayRef()).isNull();
        });
        List<StickerPackCard> cards = cardRepository.findByUserIdOrderByIdAsc(u.getId());
        assertThat(cards).hasSize(2);
        assertThat(cards).extracting(StickerPackCard::getStickerId)
                .containsExactly(r.packs().get(0).cards().get(0).id(), r.packs().get(0).cards().get(1).id());
        assertThat(cards).allSatisfy(c -> assertThat(c.getOpenId()).isEqualTo(opens.get(0).getId()));
    }

    @Test
    @DisplayName("잉크로 5봉지: 잉크 2,500 이 한 번에 빠지고 다섯 줄(seq 1 ~ 5, batch 5). 값의 키가 point_transaction 과 같다")
    void openFiveWithInk() {
        User u = newUser(3000, 0);
        String rid = rid();
        OpenResult r = stickerService.open(u, "forest", rid, "INK", 5);
        assertThat(r.price()).isEqualTo(2500);
        assertThat(r.packs()).extracting(OpenedPack::seq).containsExactly(1, 2, 3, 4, 5);
        assertThat(ink(u)).isEqualTo(500);
        assertThat(r.wallet().ink()).isEqualTo(500);
        List<StickerPackOpen> opens = openRepository.findByUserIdOrderByIdAsc(u.getId());
        assertThat(opens).hasSize(5).allSatisfy(o -> {
            assertThat(o.getBatch()).isEqualTo(5);
            assertThat(o.getPrice()).isEqualTo(500);
            assertThat(o.getPayRef()).isEqualTo("sticker-open-" + u.getId() + "-" + rid);
        });
        PointTransaction tx = transactionRepository.findByIdempotencyKey(opens.get(0).getPayRef()).orElseThrow();
        assertThat(tx.getAmount()).isEqualTo(2500);
        assertThat(cardRepository.findByUserIdOrderByIdAsc(u.getId())).hasSize(10);
        assertThat(opens.get(4).getOwnedAfter()).isEqualTo(r.owned());

        // 같은 requestId: 잉크가 다시 빠지지 않는다
        OpenResult again = stickerService.open(u, "forest", rid, "INK", 5);
        assertThat(again.replay()).isTrue();
        assertThat(ink(u)).isEqualTo(500);
    }

    @Test
    @DisplayName("붉은 잉크로 뜯기: 붉은 잉크 −1, 기록의 키가 붉은 잉크 USE 내역과 이어진다. 모자라면 아무것도 바뀌지 않는다")
    void openWithRedInk() {
        User u = newUser(0, 1);
        String rid = rid();
        stickerService.open(u, "forest", rid, "RED_INK", 1);
        assertThat(red(u)).isZero();
        StickerPackOpen o = openRepository.findByUserIdOrderByIdAsc(u.getId()).get(0);
        assertThat(o.getPayRef()).isEqualTo("reduse-sticker-open-" + u.getId() + "-" + rid);
        PointTransaction tx = transactionRepository.findByIdempotencyKey(o.getPayRef()).orElseThrow();
        assertThat(tx.getCurrency()).isEqualTo(PointTransaction.RED_INK);
        assertThat(tx.getAmount()).isEqualTo(1);

        long before = rows(u);
        assertCode(() -> stickerService.open(u, "forest", rid(), "RED_INK", 1), "NOT_ENOUGH_RED_INK");
        assertCode(() -> stickerService.open(u, "forest", rid(), "COUPON", 5), "NOT_ENOUGH_COUPON");
        assertCode(() -> stickerService.open(u, "forest", rid(), "INK", 1), "NOT_ENOUGH_INK");
        assertThat(red(u)).isZero();
        assertThat(rows(u)).isEqualTo(before);
    }

    @Test
    @DisplayName("잘못된 요청은 아무것도 바꾸지 않고 코드로 거절한다")
    void badRequests() {
        User u = newUser(1000, 5);
        assertCode(() -> stickerService.open(u, "forest", rid(), "GOLD", 1), "BAD_PAY");
        assertCode(() -> stickerService.open(u, "forest", rid(), null, 1), "BAD_PAY");
        assertCode(() -> stickerService.open(u, "forest", rid(), "INK", 3), "BAD_COUNT");
        assertCode(() -> stickerService.open(u, "forest", "", "INK", 1), "BAD_REQUEST_ID");
        assertCode(() -> stickerService.open(u, "forest", "x".repeat(41), "INK", 1), "BAD_REQUEST_ID");
        assertCode(() -> stickerService.open(u, "nope", rid(), "INK", 1), "UNKNOWN_PACK");
        assertThat(ink(u)).isEqualTo(1000);
        assertThat(red(u)).isEqualTo(5);
    }

    @Test
    @DisplayName("값 셋의 뽑기는 같다(같은 난수 → 같은 장), 5봉지는 1봉지 다섯 번과 같다(천장 세기도 봉지마다)")
    void payDoesNotChangeTheDraw() {
        List<List<OpenedPack>> byPay = new java.util.ArrayList<>();
        for (String pay : List.of("INK", "RED_INK", "COUPON")) {
            User u = newUser(1000, 5);
            if (pay.equals("COUPON")) stickerService.album(u);
            stickerService.useRandom(() -> new SplittableRandom(42L));
            byPay.add(stickerService.open(u, "forest", rid(), pay, 1).packs());
        }
        assertThat(byPay.get(1)).isEqualTo(byPay.get(0));
        assertThat(byPay.get(2)).extracting(p -> p.cards().stream().map(Card::id).toList())
                .isEqualTo(byPay.get(0).stream().map(p -> p.cards().stream().map(Card::id).toList()).toList());

        User five = newUser(0, 5);
        stickerService.useRandom(() -> new SplittableRandom(43L));
        List<OpenedPack> together = stickerService.open(five, "forest", rid(), "RED_INK", 5).packs();
        User ones = newUser(0, 5);
        SplittableRandom shared = new SplittableRandom(43L);
        stickerService.useRandom(() -> shared);
        List<List<String>> oneByOne = new java.util.ArrayList<>();
        for (int i = 0; i < 5; i++) {
            oneByOne.add(stickerService.open(ones, "forest", rid(), "RED_INK", 1).packs().get(0).cards().stream().map(Card::id).toList());
        }
        assertThat(together.stream().map(p -> p.cards().stream().map(Card::id).toList()).toList()).isEqualTo(oneByOne);
        assertThat(sinceTop(five)).isEqualTo(sinceTop(ones));
    }

    @Test
    @DisplayName("열 봉지 동안 무지개가 없으면 열한 번째 봉지에 무지개가 있다 (실제 뜯기, 값 섞어서). 무지개가 나오면 세기 0")
    void pityThroughService() {
        User u = newUser(100_000, 100);
        int since = 0;
        for (int i = 0; i < 60; i++) {
            OpenResult r = stickerService.open(u, "forest", rid(), i % 2 == 0 ? "INK" : "RED_INK", 1);
            boolean rainbow = r.packs().get(0).cards().stream().anyMatch(c -> c.tier().equals("RAINBOW"));
            if (since >= 10) assertThat(rainbow).isTrue();
            since = rainbow ? 0 : since + 1;
            assertThat(r.sinceRainbow()).isEqualTo(since);
            assertThat(sinceTop(u)).isEqualTo(since);
        }
    }

    @Test
    @DisplayName("잉크 하루 상한(표에 숫자를 넣었을 때): 넷째는 INK_DAILY_CAP 이고 잉크가 빠지지 않는다. 다음 날에는 다시. 붉은 잉크 · 쿠폰은 상한 없음")
    void inkDailyCapWhenSet() throws Exception {
        ObjectMapper om = new ObjectMapper();
        ObjectNode packs;
        try (InputStream in = getClass().getResourceAsStream("/duel/sticker-packs.json")) { packs = (ObjectNode) om.readTree(in); }
        ((ObjectNode) packs.withArray("packs").get(0)).put("inkDailyCap", 3);
        StickerCatalog capped;
        try (InputStream in = getClass().getResourceAsStream("/duel/stickers.json")) { capped = StickerCatalog.parse(om.readTree(in), packs); }
        StickerService service = new StickerService(capped, accountRepository, stockRepository, packStockRepository, openRepository,
                grantRepository, cardRepository, eventRepository, walletRepository, pointService, clock, txManager, false, true);

        User u = newUser(5000, 5);
        service.open(u, "forest", rid(), "INK", 1);
        assertCode(() -> service.open(u, "forest", rid(), "INK", 5), "INK_DAILY_CAP");   // 1 + 5 > 3: 통째로 거절
        service.open(u, "forest", rid(), "INK", 1);
        service.open(u, "forest", rid(), "INK", 1);
        assertThat(ink(u)).isEqualTo(3500);
        assertThat(service.shop(u).packs().get(0).inkOpensLeftToday()).isZero();
        assertCode(() -> service.open(u, "forest", rid(), "INK", 1), "INK_DAILY_CAP");
        assertThat(ink(u)).isEqualTo(3500);
        service.open(u, "forest", rid(), "RED_INK", 5);   // 붉은 잉크는 상한 없음
        clock.advanceDays(1);
        service.open(u, "forest", rid(), "INK", 1);
        assertThat(ink(u)).isEqualTo(3000);
    }

    @Test
    @DisplayName("뜯기가 중간에 실패하면 값(붉은 잉크 · 쿠폰)이 되돌려지고 아무 기록도 남지 않는다")
    void failureRollsBack() {
        StickerPackCardRepository broken = mock(StickerPackCardRepository.class);
        when(broken.save(any())).thenThrow(new IllegalStateException("디스크가 가득 참"));
        StickerService service = new StickerService(stickerService.catalog(), accountRepository, stockRepository, packStockRepository,
                openRepository, grantRepository, broken, eventRepository, walletRepository, pointService, clock, txManager, false, true);
        User u = newUser(1000, 2);
        stickerService.album(u);   // 쿠폰 3
        long before = rows(u);
        String rid = rid();
        assertThatThrownBy(() -> service.open(u, "forest", rid, "RED_INK", 1)).hasMessageContaining("디스크");
        assertThatThrownBy(() -> service.open(u, "forest", rid(), "COUPON", 1)).hasMessageContaining("디스크");
        assertThat(red(u)).isEqualTo(2);
        assertThat(coupons(u)).isEqualTo(3);
        assertThat(rows(u)).isEqualTo(before);
        assertThat(transactionRepository.findByIdempotencyKey("reduse-sticker-open-" + u.getId() + "-" + rid)).isEmpty();
        // 붉은 잉크는 Redis 를 쓰지 않으므로 같은 requestId 로 다시 하면 된다
        OpenResult ok = stickerService.open(u, "forest", rid, "RED_INK", 1);
        assertThat(ok.replay()).isFalse();
        assertThat(red(u)).isEqualTo(1);
    }

    @Test
    @DisplayName("별가루로 바꾸기: 봉지의 스티커만, 이미 가졌으면 거절, 모자라면 거절, 같은 requestId 는 같은 결과. 기록: EXCHANGE · HALF · FULL 한 번씩")
    void exchangeAndMilestones() {
        User u = newUser(0, 0);
        stickerService.album(u);   // 선물 5장
        assertCode(() -> stickerService.exchange(u, "border", rid()), "NOT_EXCHANGEABLE");
        assertCode(() -> stickerService.exchange(u, "mirror", rid()), "NOT_ENOUGH_DUST");
        assertCode(() -> stickerService.exchange(u, "nope", rid()), "UNKNOWN_STICKER");
        giveDust(u, 10_000);
        String rid = rid();
        ExchangeResult r = stickerService.exchange(u, "mirror", rid);
        assertThat(r.dustSpent()).isEqualTo(60);
        assertThat(r.dust()).isEqualTo(9940);
        assertThat(stickerService.exchange(u, "mirror", rid).replay()).isTrue();
        assertThat(dust(u)).isEqualTo(9940);
        assertCode(() -> stickerService.exchange(u, "mirror", rid()), "ALREADY_OWNED");

        for (var s : stickerService.catalog().pack("forest").orElseThrow().contents()) {
            if (!s.id().equals("mirror")) stickerService.exchange(u, s.id(), rid());
        }
        assertThat(stickerService.album(u).owned()).isEqualTo(34);
        assertThat(eventRepository.findByUserIdAndTypeOrderByIdAsc(u.getId(), StickerEventType.EXCHANGE)).hasSize(29)
                .first().satisfies(e -> {
                    assertThat(e.getStickerId()).isEqualTo("mirror");
                    assertThat(e.getAmount()).isEqualTo(60);
                    assertThat(e.getDetail()).isEqualTo("RAINBOW");
                });
        assertThat(eventRepository.findByUserIdAndTypeOrderByIdAsc(u.getId(), StickerEventType.HALF)).singleElement()
                .extracting(StickerEvent::getAmount).isEqualTo(17);
        assertThat(eventRepository.findByUserIdAndTypeOrderByIdAsc(u.getId(), StickerEventType.FULL)).singleElement()
                .extracting(StickerEvent::getAmount).isEqualTo(34);
    }

    @Test
    @DisplayName("광장 덤 (5판): 스티커 3% · 하루 3장 (천장 세기는 그대로), 쿠폰은 떨어지지 않고 가진 쿠폰은 그대로. 기록에 적 · 그날 몇 마리째. 다음 날 다시")
    void huntDrops() {
        User u = newUser(0, 0);
        long id = u.getId();
        stickerService.album(u);   // 첫 선물: 쿠폰 3장
        long before = rows(u);
        assertThat(dropService.roll(id, "snail", 0.0, 0.03, 0.5)).isNull();   // 쿠폰은 0%, 스티커는 3% 밖: DB 없음
        assertThat(rows(u)).isEqualTo(before);

        StickerHuntDrop s = dropService.roll(id, "boar", 0.0, 0.0299, 0.5);
        assertThat(s.coupon()).isNull();
        assertThat(s.sticker()).isNotNull();
        assertThat(sinceTop(u)).isZero();
        StickerPackOpen row = openRepository.findByUserIdOrderByIdAsc(id).get(0);
        assertThat(row.getPay()).isEqualTo(PackPay.HUNT);
        assertThat(row.getEnemy()).isEqualTo("boar");
        assertThat(row.getKillNo()).isEqualTo(2);
        assertThat(row.getPrice()).isZero();
        assertThat(cardRepository.findByUserIdOrderByIdAsc(id)).singleElement().extracting(StickerPackCard::getPay).isEqualTo(PackPay.HUNT);

        assertThat(dropService.roll(id, "boar", 0.0, 0.0, 0.1)).isNotNull();
        assertThat(dropService.roll(id, "boar", 0.0, 0.0, 0.9)).isNotNull();
        assertThat(dropService.roll(id, "boar", 0.0, 0.0, 0.5)).isNull();   // 오늘 스티커 3장을 다 받음
        assertThat(stickerService.huntDrop(id, "boar", true, false, 0.5, null)).isNull();   // 쿠폰이 걸려도 하루 0장
        assertThat(openRepository.findByUserIdOrderByIdAsc(id)).hasSize(3);
        assertThat(grantRepository.findByUserIdOrderByIdAsc(id)).extracting(g -> g.getReason()).containsExactly(PackGrantReason.GIFT);
        assertThat(coupons(u)).isEqualTo(3);
        assertThat(stickerService.shop(u).hunt().sticker().today()).isEqualTo(3);

        clock.advanceDays(1);
        StickerHuntDrop next = dropService.roll(id, "boar", 0.0, 0.0, 0.5);
        assertThat(next.coupon()).isNull();
        assertThat(next.sticker()).isNotNull();
        assertThat(sinceTop(u)).isZero();
        assertThat(coupons(u)).isEqualTo(3);
    }
}
