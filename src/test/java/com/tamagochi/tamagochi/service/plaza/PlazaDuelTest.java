package com.tamagochi.tamagochi.service.plaza;

import com.fasterxml.jackson.databind.JsonNode;
import com.tamagochi.tamagochi.service.plaza.PlazaService.DuelCheck;
import com.tamagochi.tamagochi.service.plaza.PlazaService.DuelPlayed;
import com.tamagochi.tamagochi.service.plaza.PlazaServiceTest.FakePeer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 광장의 카드 듀얼 1대1 흐름 (메모리, DB 쪽은 가짜): 신청 → 확인 → 신청이 감 → 수락 · 거절 · 30초 · 거둠 · 나감, 막히는 까닭들, 꺼져 있을 때.
 */
class PlazaDuelTest {

    /** DB 쪽 대신: 부른 것을 모아 두고 테스트가 답한다 */
    static final class FakeDuels implements PlazaService.Duels {
        final List<Consumer<DuelCheck>> checks = new ArrayList<>();
        final List<Consumer<DuelPlayed>> plays = new ArrayList<>();
        final List<String> playIds = new ArrayList<>();
        @Override public void check(long a, long b, Consumer<DuelCheck> done) { checks.add(done); }
        @Override public void play(String askId, long a, long b, Consumer<DuelPlayed> done) { playIds.add(askId); plays.add(done); }
    }

    private final AtomicLong now = new AtomicLong(1_000_000);
    private final PlazaService plaza = new PlazaService(now::get);
    private final FakeDuels duels = new FakeDuels();
    private long seq = 0;

    @BeforeEach
    void setUp() {
        plaza.setDuels(duels);
    }

    private FakePeer enter(String key, String stage) {
        long n = ++seq;
        FakePeer p = new FakePeer("p" + n);
        plaza.connect(p, new PlazaService.Profile(n, "닉" + n, "끄적" + n, 3, stage, "https://cdn.example/pet" + n + ".png", "pub" + n, null), key);
        plaza.onMessage(p, "{\"t\":\"hello\"}");
        return p;
    }

    private static String idOf(FakePeer p) {
        return p.last("room").path("me").asText();
    }

    private void ask(FakePeer from, FakePeer to) {
        plaza.onMessage(from, "{\"t\":\"duelAsk\",\"to\":\"" + idOf(to) + "\"}");
    }

    /** a 가 b 에게 걸고 확인이 통과해 신청이 간다. 신청 id */
    private String sent(FakePeer a, FakePeer b) {
        ask(a, b);
        duels.checks.get(duels.checks.size() - 1).accept(DuelCheck.OK);
        return a.last("duelSent").path("id").asText();
    }

    @Test
    @DisplayName("room 에 duel:true, 꺼져 있으면 칸이 없고 듀얼 메시지에 답이 없다")
    void onOff() {
        FakePeer a = enter(null, "CHILD");
        assertThat(a.last("room").path("duel").asBoolean()).isTrue();

        PlazaService off = new PlazaService(now::get);
        FakePeer x = new FakePeer("x"), y = new FakePeer("y");
        off.connect(x, new PlazaService.Profile(100L, "x", "x", 3, "CHILD", "https://cdn.example/x.png", "px", null), null);
        off.onMessage(x, "{\"t\":\"hello\"}");
        off.connect(y, new PlazaService.Profile(101L, "y", "y", 3, "CHILD", "https://cdn.example/y.png", "py", null), null);
        off.onMessage(y, "{\"t\":\"hello\"}");
        assertThat(x.last("room").has("duel")).isFalse();
        int before = x.got.size();
        off.onMessage(x, "{\"t\":\"duelAsk\",\"to\":\"" + idOf(y) + "\"}");
        assertThat(x.got).hasSize(before);
        assertThat(y.count("duelInvite")).isZero();
    }

    @Test
    @DisplayName("신청 → 확인 → 신청이 감 → 수락 → 두 사람에게 각자의 판")
    void acceptFlow() {
        FakePeer a = enter(null, "CHILD"), b = enter(null, "ADULT");
        ask(a, b);
        assertThat(duels.checks).hasSize(1);
        assertThat(b.count("duelInvite")).isZero();   // 확인 전에는 가지 않는다
        duels.checks.get(0).accept(DuelCheck.OK);

        JsonNode sentMsg = a.last("duelSent"), invite = b.last("duelInvite");
        String id = sentMsg.path("id").asText();
        assertThat(sentMsg.path("to").asText()).isEqualTo(idOf(b));
        assertThat(sentMsg.path("exp").asLong()).isEqualTo(now.get() + PlazaService.DUEL_WAIT_MS);
        assertThat(invite.path("id").asText()).isEqualTo(id);
        assertThat(invite.path("from").asText()).isEqualTo(idOf(a));
        assertThat(invite.path("nickname").asText()).isEqualTo("닉1");
        assertThat(invite.path("petName").asText()).isEqualTo("끄적1");

        // 신청한 사람은 답할 수 없다
        plaza.onMessage(a, "{\"t\":\"duelAnswer\",\"id\":\"" + id + "\",\"ok\":true}");
        assertThat(duels.plays).isEmpty();
        plaza.onMessage(b, "{\"t\":\"duelAnswer\",\"id\":\"" + id + "\",\"ok\":true}");
        assertThat(duels.playIds).containsExactly(id);
        duels.plays.get(0).accept(new DuelPlayed("{\"t\":\"duelMatch\",\"id\":\"" + id + "\",\"you\":0}", "{\"t\":\"duelMatch\",\"id\":\"" + id + "\",\"you\":1}", null, null));
        assertThat(a.last("duelMatch").path("you").asInt()).isZero();
        assertThat(b.last("duelMatch").path("you").asInt()).isEqualTo(1);
        // 끝났으니 다시 걸 수 있다
        now.addAndGet(PlazaService.DUEL_ASK_GAP_MS);
        ask(a, b);
        assertThat(duels.checks).hasSize(2);
    }

    @Test
    @DisplayName("거절: 둘 다 declined, 신청한 사람은 1분 동안 그 상대에게 못 건다 (다른 사람에게는 된다)")
    void decline() {
        FakePeer a = enter(null, "CHILD"), b = enter(null, "CHILD"), c = enter(null, "CHILD");
        String id = sent(a, b);
        plaza.onMessage(b, "{\"t\":\"duelAnswer\",\"id\":\"" + id + "\",\"ok\":false}");
        assertThat(a.last("duelEnd").path("why").asText()).isEqualTo("declined");
        assertThat(b.last("duelEnd").path("why").asText()).isEqualTo("declined");

        now.addAndGet(PlazaService.DUEL_ASK_GAP_MS);
        ask(a, b);
        JsonNode no = a.last("duelNo");
        assertThat(no.path("why").asText()).isEqualTo("COOLDOWN");
        assertThat(no.path("until").asLong()).isGreaterThan(now.get());
        // 받은 사람은 거꾸로 걸 수 있다
        ask(b, a);
        assertThat(duels.checks).hasSize(2);
        duels.checks.get(1).accept(DuelCheck.OK);
        plaza.onMessage(b, "{\"t\":\"duelCancel\",\"id\":\"" + b.last("duelSent").path("id").asText() + "\"}");
        // 1분 뒤에는 다시 된다 (tick 이 지난 거절 기록을 치운다)
        now.addAndGet(PlazaService.DUEL_COOLDOWN_MS);
        plaza.tick();
        ask(a, b);
        assertThat(duels.checks).hasSize(3);
        // 다른 사람에게는 처음부터 된다
        assertThat(c.count("duelNo")).isZero();
    }

    @Test
    @DisplayName("30초 동안 답이 없으면 timeout, 거두면 cancelled, 한쪽이 나가면 남은 쪽에 left")
    void timeoutCancelLeave() {
        FakePeer a = enter(null, "CHILD"), b = enter(null, "CHILD");
        sent(a, b);
        now.addAndGet(PlazaService.DUEL_WAIT_MS);
        plaza.tick();
        assertThat(a.last("duelEnd").path("why").asText()).isEqualTo("timeout");
        assertThat(b.last("duelEnd").path("why").asText()).isEqualTo("timeout");

        now.addAndGet(PlazaService.DUEL_ASK_GAP_MS);
        String id = sent(a, b);
        plaza.onMessage(a, "{\"t\":\"duelCancel\",\"id\":\"" + id + "\"}");
        assertThat(b.last("duelEnd").path("why").asText()).isEqualTo("cancelled");
        plaza.onMessage(b, "{\"t\":\"duelAnswer\",\"id\":\"" + id + "\",\"ok\":true}");
        assertThat(duels.plays).isEmpty();

        now.addAndGet(PlazaService.DUEL_ASK_GAP_MS);
        sent(a, b);
        plaza.onMessage(b, "{\"t\":\"leave\"}");
        assertThat(a.last("duelEnd").path("why").asText()).isEqualTo("left");
    }

    @Test
    @DisplayName("판 계산 중에 한쪽이 나가도 남은 쪽은 판을 받는다. 판이 너무 늦으면 failed")
    void leaveWhilePlaying() {
        FakePeer a = enter(null, "CHILD"), b = enter(null, "CHILD");
        String id = sent(a, b);
        plaza.onMessage(b, "{\"t\":\"duelAnswer\",\"id\":\"" + id + "\",\"ok\":true}");
        plaza.onMessage(a, "{\"t\":\"leave\"}");
        int aBefore = a.got.size();
        duels.plays.get(0).accept(new DuelPlayed("{\"t\":\"duelMatch\",\"you\":0}", "{\"t\":\"duelMatch\",\"you\":1}", null, null));
        assertThat(b.last("duelMatch").path("you").asInt()).isEqualTo(1);
        assertThat(a.got).hasSize(aBefore);

        FakePeer c = enter(null, "CHILD"), d = enter(null, "CHILD");
        String id2 = sent(c, d);
        plaza.onMessage(d, "{\"t\":\"duelAnswer\",\"id\":\"" + id2 + "\",\"ok\":true}");
        now.addAndGet(PlazaService.DUEL_PLAY_MS);
        plaza.tick();
        assertThat(c.last("duelEnd").path("why").asText()).isEqualTo("failed");
        duels.plays.get(1).accept(new DuelPlayed("{\"t\":\"duelMatch\"}", "{\"t\":\"duelMatch\"}", null, null));   // 늦게 온 판은 버린다
        assertThat(c.count("duelMatch")).isZero();
    }

    @Test
    @DisplayName("막히는 까닭: NOT_HERE · SELF · FAST · BUSY · THEM_BUSY · NOT_READY(알 · 확인 결과) · ERROR")
    void refusals() {
        FakePeer a = enter(null, "CHILD"), b = enter(null, "CHILD"), c = enter(null, "CHILD"), egg = enter(null, "EGG");
        plaza.onMessage(a, "{\"t\":\"duelAsk\",\"to\":\"nobody\"}");
        assertThat(a.last("duelNo").path("why").asText()).isEqualTo("NOT_HERE");
        plaza.onMessage(a, "{\"t\":\"duelAsk\",\"to\":\"g-abc\"}");
        assertThat(a.last("duelNo").path("why").asText()).isEqualTo("NOT_HERE");
        ask(a, a);
        assertThat(a.last("duelNo").path("why").asText()).isEqualTo("SELF");

        ask(a, b);   // 확인 중
        ask(a, c);
        assertThat(a.last("duelNo").path("why").asText()).isEqualTo("FAST");
        now.addAndGet(PlazaService.DUEL_ASK_GAP_MS);
        ask(a, c);
        assertThat(a.last("duelNo").path("why").asText()).isEqualTo("BUSY");
        ask(c, b);
        assertThat(c.last("duelNo").path("why").asText()).isEqualTo("THEM_BUSY");
        now.addAndGet(PlazaService.DUEL_ASK_GAP_MS);
        ask(c, a);
        assertThat(c.last("duelNo").path("why").asText()).isEqualTo("THEM_BUSY");
        // 확인 결과: 받을 사람의 가방이 덜 참
        duels.checks.get(0).accept(new DuelCheck("target", "BAG_NOT_READY", false));
        JsonNode no = a.last("duelNo");
        assertThat(no.path("why").asText()).isEqualTo("NOT_READY");
        assertThat(no.path("who").asText()).isEqualTo("them");
        assertThat(no.path("need").asText()).isEqualTo("BAG_NOT_READY");
        assertThat(b.count("duelInvite")).isZero();

        now.addAndGet(PlazaService.DUEL_ASK_GAP_MS);
        ask(a, egg);
        assertThat(a.last("duelNo").path("need").asText()).isEqualTo("EGG");
        assertThat(a.last("duelNo").path("who").asText()).isEqualTo("them");
        ask(egg, a);
        assertThat(egg.last("duelNo").path("who").asText()).isEqualTo("me");

        now.addAndGet(PlazaService.DUEL_ASK_GAP_MS);
        ask(a, b);
        duels.checks.get(duels.checks.size() - 1).accept(DuelCheck.ERROR);
        assertThat(a.last("duelNo").path("why").asText()).isEqualTo("ERROR");
        assertThat(duels.checks).hasSize(2);   // 알 · SELF 등은 DB 를 부르지 않는다
    }

    @Test
    @DisplayName("다른 방의 사람에게는 못 건다")
    void otherRoom() {
        FakePeer a = enter(null, "CHILD");
        String key = a.last("room").path("key").asText();
        FakePeer b = enter(null, "CHILD");
        assertThat(b.last("room").path("key").asText()).isEqualTo(key);   // 같은 방 (가장 북적이는 방)
        // 3D 앱은 다른 종류의 방이다
        FakePeer v3 = new FakePeer("v3");
        plaza.connect(v3, new PlazaService.Profile(500L, "닉3d", "끄3d", 3, "CHILD", "https://cdn.example/3d.png", "pub3d", null), null);
        plaza.onMessage(v3, "{\"t\":\"hello\",\"v\":3}");
        ask(a, v3);
        assertThat(a.last("duelNo").path("why").asText()).isEqualTo("NOT_HERE");
    }

    @Test
    @DisplayName("수락했는데 다시 떠 보니 못 나가면 둘 다 notReady (누가인지는 각자 기준)")
    void notReadyAfterAccept() {
        FakePeer a = enter(null, "CHILD"), b = enter(null, "CHILD");
        String id = sent(a, b);
        plaza.onMessage(b, "{\"t\":\"duelAnswer\",\"id\":\"" + id + "\",\"ok\":true}");
        duels.plays.get(0).accept(new DuelPlayed(null, null, "asker", "BAG_NOT_READY"));
        assertThat(a.last("duelEnd").path("why").asText()).isEqualTo("notReady");
        assertThat(a.last("duelEnd").path("who").asText()).isEqualTo("me");
        assertThat(b.last("duelEnd").path("who").asText()).isEqualTo("them");
        assertThat(b.last("duelEnd").path("need").asText()).isEqualTo("BAG_NOT_READY");
    }
}
