package com.tamagochi.tamagochi.service.inklook;

import java.util.List;
import java.util.Map;

public final class InkLookViews {

    private InkLookViews() {}

    public record Look(String id, String stage, String inkId, String status, int painted, int total, boolean canRetry,
                       String side, String back, String thumb, String facing) {}

    public record Offer(int price, boolean open, String stage, String inkId, Look look, boolean chosen, Map<String, Look> wearing) {}

    public record Job(String publicId, String stage, String inkId, String originRef, String baseRef, String kind, String faction, List<String> missing, String sideKey) {}
}
