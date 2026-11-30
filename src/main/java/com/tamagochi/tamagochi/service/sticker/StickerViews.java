package com.tamagochi.tamagochi.service.sticker;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** 스티커 API 의 응답 모양 (프론트 메모: chat-scratch/sticker-pack-api-note.md) */
public final class StickerViews {

    private StickerViews() {}

    public record TierView(String id, String name, String emoji) {}

    /** 잉크 · 붉은 잉크 · 봉지 쿠폰(봉지를 하나로 보면 그 봉지의 쿠폰) · 별가루의 지금 수 */
    public record Wallet(int ink, int redInk, int coupons, int dust) {}

    // ── 수첩

    public record Album(int total, int owned, int dust, String dustName, List<PackCoupons> coupons, StarterView starter,
                        List<TierView> tiers, DustRulesView dustRules, List<AlbumSticker> stickers) {}

    /** 봉지마다 가진 쿠폰 */
    public record PackCoupons(String pack, String name, String emoji, int count) {}

    /** 첫 선물: given 은 이번 부름에서 줬는가 (앱이 "선물을 받았어요"를 한 번 띄운다) */
    public record StarterView(boolean given, List<String> stickers, Map<String, Integer> coupons) {}

    public record DustRulesView(Map<String, Integer> dupe, Map<String, Integer> cost) {}

    public record PackRef(String id, String name) {}

    public record AlbumSticker(String id, String name, String emoji, String tier, int cost, String group, String body, String faction,
                               boolean owned, int extra, String source, Instant ownedAt, List<PackRef> from, boolean starter,
                               Integer exchangeCost, boolean canExchange) {}

    // ── 문구점

    public record Shop(int version, LocalDate changedAt, Wallet wallet, List<TierView> tiers, HuntView hunt, List<PackView> packs) {}

    /** 광장 사냥의 덤: 한 마리마다 따로 굴리는 쿠폰 · 스티커 */
    public record HuntView(boolean on, HuntOdds coupon, HuntOdds sticker) {}

    /** chance 는 0 ~ 1 (꺼져 있으면 on=false, 숫자는 표의 값), today 는 오늘 받은 수 */
    public record HuntOdds(BigDecimal chance, String percent, int dailyCap, int today) {}

    public record PackView(String id, String name, String emoji, int size, List<Integer> multi, int coupons,
                           Integer inkDailyCap, int inkOpensToday, Integer inkOpensLeftToday, int opened,
                           List<PriceView> prices, List<ContentSticker> contents, List<String> rules, Odds odds) {}

    /** 값을 내는 것 하나 (pay = COUPON · INK · RED_INK, unit = 한 봉지 값). options 는 한 번에 뜯는 봉지 수마다 */
    public record PriceView(String pay, int unit, List<PriceOption> options) {}

    /** count 봉지를 amount 로. 못 뜯으면 block 에 까닭 코드 (오류 코드와 같다) */
    public record PriceOption(int count, int amount, boolean canBuy, String block) {}

    public record ContentSticker(String id, String name, String emoji, String tier, boolean owned) {}

    public record Odds(List<TierOdds> tiers, PityView pity) {}

    public record TierOdds(String tier, String name, String emoji, BigDecimal chance, String percent, int count, List<StickerOdds> stickers) {}

    public record StickerOdds(String id, String name, String emoji, String tier, BigDecimal chance, String percent) {}

    /** sinceTop: 천장 등급 없이 연달아 뜯은 봉지 수. nextIsPity: 다음 봉지의 slot 번째 장이 꼭 천장 등급 */
    public record PityView(String tier, int after, int slot, int sinceTop, boolean nextIsPity) {}

    // ── 뜯기

    public record OpenResult(String requestId, boolean replay, PackHead pack, String pay, int count, int price, int packVersion,
                             List<OpenedPack> packs, int dustGained, Wallet wallet, Integer inkOpensLeftToday,
                             int sinceRainbow, Integer pityAfter, int owned, int total) {}

    public record PackHead(String id, String name, String emoji) {}

    public record OpenedPack(int seq, boolean pity, List<Card> cards) {}

    public record Card(int slot, String id, String name, String emoji, String tier,
                       @JsonProperty("isNew") boolean isNew, int dust) {}

    /** sticker_pack_open.result 에 적는 한 장 (이름은 적지 않는다: 돌려줄 때 표에서 붙인다) */
    public record CardRecord(int slot, String id, String tier, @JsonProperty("isNew") boolean isNew, int dust) {}

    // ── 바꾸기

    public record ExchangeResult(String requestId, boolean replay, StickerHead sticker, int dustSpent, int dust, int owned, int total) {}

    public record StickerHead(String id, String name, String emoji, String tier) {}
}
