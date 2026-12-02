package com.tamagochi.tamagochi.domain.economy;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static com.tamagochi.tamagochi.domain.economy.EconomyJson.*;

/**
 * 잉크 퀘스트 (resources/economy/quests.json). 오늘의 퀘스트(한국 날짜 0시에 새로)와 이번 주 퀘스트(월요일 0시에 새로).
 * 서버가 뜰 때 읽고(InkQuestService), 잘못된 파일이면 뜨지 않는다. 세기는 모두 서버가 한다 (앱이 알리는 항목은 없다).
 */
public final class InkQuestCatalog {

    private InkQuestCatalog() {}

    static final String RESOURCE = "/economy/quests.json";
    public static final int MAX_ID_LENGTH = 32;   // quest_claim.quest_id
    public static final Set<String> GO = Set.of("plaza", "train", "care");
    /** 퀘스트가 보이려면 켜져 있어야 하는 기능: card(두루마리 보상 · 계책 퀘스트) */
    public static final Set<String> NEEDS = Set.of("card");

    /**
     * HUNT 광장에서 잡은 수 · SPAR 스파링 판 수 · CARE 고기+알약 · DAILY_DONE 끝낸 오늘의 퀘스트 수(DAILY_DONE 은 빼고) · ATTEND 이번 주 출석한 날
     * · CARD 사냥에서 주운 계책 (rank-collect-design.md 4.3)
     */
    public enum Metric { HUNT, SPAR, CARE, DAILY_DONE, ATTEND, CARD }

    public enum Period { DAILY, WEEKLY }

    /** ink: 검은 잉크 보상 · card: 계책 장 수 보상 (둘 중 하나 이상). needs: 켜져 있어야 보이는 기능 (없으면 null) */
    public record Quest(String id, String emoji, String title, Metric metric, int need, int ink, String go, Period period, int card, String needs) {
        public Quest(String id, String emoji, String title, Metric metric, int need, int ink, String go, Period period) {
            this(id, emoji, title, metric, need, ink, go, period, 0, null);
        }
    }

    public record Book(int version, List<Quest> daily, List<Quest> weekly, Map<String, Quest> byId) {
        public Optional<Quest> find(String id) {
            return id == null ? Optional.empty() : Optional.ofNullable(byId.get(id));
        }
    }

    private static final Book BOOK = parse(read(RESOURCE));

    public static Book book() {
        return BOOK;
    }

    /** 파일을 읽는 것과 테스트가 같이 쓴다 */
    static Book parse(JsonNode root) {
        String file = "economy/quests.json";
        requireObject(root, file);
        requireKnownFields(root, Set.of("version", "daily", "weekly"), file);
        int version = positiveInt(root, "version", file);
        Map<String, Quest> byId = new LinkedHashMap<>();
        List<Quest> daily = list(root, "daily", Period.DAILY, byId);
        List<Quest> weekly = list(root, "weekly", Period.WEEKLY, byId);

        long counted = daily.stream().filter(q -> q.metric() != Metric.DAILY_DONE && q.needs() == null).count();   // 스위치로 숨는 퀘스트는 빼고 센다
        for (Quest q : daily) {
            if (q.metric() == Metric.DAILY_DONE && q.need() > counted) {
                throw new IllegalStateException(q.id() + " 의 need(" + q.need() + ")가 셀 수 있는 오늘의 퀘스트 수(" + counted + ")보다 커요");
            }
        }
        for (Quest q : weekly) {
            if (q.metric() == Metric.DAILY_DONE) throw new IllegalStateException(q.id() + ": DAILY_DONE 은 오늘의 퀘스트에만 쓸 수 있어요");
        }
        return new Book(version, daily, weekly, Collections.unmodifiableMap(byId));
    }

    private static List<Quest> list(JsonNode root, String field, Period period, Map<String, Quest> byId) {
        JsonNode list = required(root, field, "economy/quests.json");
        if (!list.isArray()) throw new IllegalStateException("economy/quests.json 의 " + field + " 는 배열이어야 해요");
        String prefix = period == Period.DAILY ? "d-" : "w-";
        List<Quest> out = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            String where = field + "[" + i + "]";
            JsonNode n = list.get(i);
            requireObject(n, where);
            requireKnownFields(n, Set.of("id", "emoji", "title", "metric", "need", "ink", "go", "card", "needs"), where);
            String id = text(n, "id", where);
            if (!id.startsWith(prefix)) throw new IllegalStateException(where + " 의 id 는 " + prefix + " 로 시작해야 해요: " + id);
            if (id.length() > MAX_ID_LENGTH) throw new IllegalStateException(where + " 의 id 가 " + MAX_ID_LENGTH + "자보다 길어요: " + id);
            if (byId.containsKey(id)) throw new IllegalStateException("economy/quests.json 에 같은 id 가 두 번 있어요: " + id);
            Metric metric;
            String rawMetric = text(n, "metric", where);
            try {
                metric = Metric.valueOf(rawMetric);
            } catch (IllegalArgumentException e) {
                throw new IllegalStateException(where + " 의 metric 을 몰라요: " + rawMetric);
            }
            String go = optionalText(n, "go", where);
            if (go != null && !GO.contains(go)) throw new IllegalStateException(where + " 의 go 를 몰라요: " + go);
            int card = n.has("card") ? nonNegativeInt(n, "card", where) : 0;
            int ink = card > 0 ? nonNegativeInt(n, "ink", where) : positiveInt(n, "ink", where);
            String needs = optionalText(n, "needs", where);
            if (needs != null && !NEEDS.contains(needs)) throw new IllegalStateException(where + " 의 needs 를 몰라요: " + needs);
            if ((metric == Metric.CARD || card > 0) && !"card".equals(needs)) {
                throw new IllegalStateException(where + ": CARD 퀘스트 · 계책 보상 퀘스트는 needs 가 card 여야 해요 (스위치가 꺼져 있으면 안 보이게)");
            }
            Quest q = new Quest(id, text(n, "emoji", where), text(n, "title", where), metric,
                    positiveInt(n, "need", where), ink, go, period, card, needs);
            out.add(q);
            byId.put(id, q);
        }
        return List.copyOf(out);
    }
}
