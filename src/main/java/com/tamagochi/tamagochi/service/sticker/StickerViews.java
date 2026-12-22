package com.tamagochi.tamagochi.service.sticker;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public final class StickerViews {

    private StickerViews() {}

    public record TierView(String id, String name, String emoji) {}

    public record Wallet(int ink, int redInk, int coupons, int dust) {}

    public record Album(int total, int owned, int dust, String dustName, List<PackCoupons> coupons, StarterView starter,
                        List<TierView> tiers, DustRulesView dustRules, List<AlbumSticker> stickers) {}

    public record PackCoupons(String pack, String name, String emoji, int count) {}

    public record StarterView(boolean given, List<String> stickers, Map<String, Integer> coupons) {}

    public record DustRulesView(Map<String, Integer> dupe, Map<String, Integer> cost) {}

    public record PackRef(String id, String name) {}

    public record AlbumSticker(String id, String name, String emoji, String tier, int cost, String group, String body, String faction,
                               boolean owned, int extra, String source, Instant ownedAt, List<PackRef> from, boolean starter,
                               Integer exchangeCost, boolean canExchange) {}

    public record Shop(int version, LocalDate changedAt, Wallet wallet, List<TierView> tiers, HuntView hunt, List<PackView> packs) {}

    public record HuntView(boolean on, HuntOdds coupon, HuntOdds sticker) {}

    public record HuntOdds(BigDecimal chance, String percent, int dailyCap, int today) {}

    public record PackView(String id, String name, String emoji, int size, List<Integer> multi, int coupons,
                           Integer inkDailyCap, int inkOpensToday, Integer inkOpensLeftToday, int opened,
                           List<PriceView> prices, List<ContentSticker> contents, List<String> rules, Odds odds) {}

    public record PriceView(String pay, int unit, List<PriceOption> options) {}

    public record PriceOption(int count, int amount, boolean canBuy, String block) {}

    public record ContentSticker(String id, String name, String emoji, String tier, boolean owned) {}

    public record Odds(List<TierOdds> tiers, PityView pity) {}

    public record TierOdds(String tier, String name, String emoji, BigDecimal chance, String percent, int count, List<StickerOdds> stickers) {}

    public record StickerOdds(String id, String name, String emoji, String tier, BigDecimal chance, String percent) {}

    public record PityView(String tier, int after, int slot, int sinceTop, boolean nextIsPity) {}

    public record OpenResult(String requestId, boolean replay, PackHead pack, String pay, int count, int price, int packVersion,
                             List<OpenedPack> packs, int dustGained, Wallet wallet, Integer inkOpensLeftToday,
                             int sinceRainbow, Integer pityAfter, int owned, int total) {}

    public record PackHead(String id, String name, String emoji) {}

    public record OpenedPack(int seq, boolean pity, List<Card> cards) {}

    public record Card(int slot, String id, String name, String emoji, String tier,
                       @JsonProperty("isNew") boolean isNew, int dust) {}

    public record CardRecord(int slot, String id, String tier, @JsonProperty("isNew") boolean isNew, int dust) {}

    public record ExchangeResult(String requestId, boolean replay, StickerHead sticker, int dustSpent, int dust, int owned, int total) {}

    public record StickerHead(String id, String name, String emoji, String tier) {}
}
