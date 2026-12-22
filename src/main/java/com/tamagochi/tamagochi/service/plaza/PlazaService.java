package com.tamagochi.tamagochi.service.plaza;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.tamagochi.tamagochi.domain.spar.SparDrop;
import com.tamagochi.tamagochi.service.battle.MeetBattleService.Peer;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

@Slf4j
@Service
public class PlazaService {
    static final int CAP = 20;
    static final int FRIEND_EXTRA = 4;
    static final int FILL_TO = 9;
    static final int RECENT_MAX = 60;
    static final int MAX_IMAGE_CHARS = 72_000;
    static final long MOVE_GAP_MS = 120;
    static final long EMOTE_GAP_MS = 500;
    static final long SKILL_GAP_MS = 2500;
    static final double KB_PER_LEVEL = 0.02, KB_MIN = 0.7, KB_MAX = 1.4;
    static final long HIT_WINDOW_MS = 3000;
    static final int MAX_HITS_PER_CAST = 8;
    static final long ATK_GAP_MS = 450, JUMP_GAP_MS = 500;
    static final long CHAT_GAP_MS = 1500, CHAT_WINDOW_MS = 10_000;
    static final int CHAT_PER_WINDOW = 5;
    static final int CHAT_RAW_MAX = 200;
    static final long REPORT_GAP_MS = 10_000, BLOCK_GAP_MS = 500;
    static final int REPORT_LINES = 10, BLOCK_MAX = 200;
    static final Set<String> REPORT_WHYS = Set.of("chat", "name", "etc");
    static final int MAX_MOBS_PER_ATK = 4;
    static final long RESPAWN_MS = 6000;
    static final int QUEST_EVERY = 10;
    static final Set<String> ATK_DIRS = Set.of("u", "d", "l", "r");
    static final Set<String> EMOTES = Set.of("bow", "hi", "heart", "laugh");
    private static final String KEY_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    static final long DUEL_ASK_GAP_MS = 2000, DUEL_CHECK_MS = 10_000, DUEL_WAIT_MS = 30_000, DUEL_PLAY_MS = 20_000, DUEL_COOLDOWN_MS = 60_000;

    public record Profile(Long userId, String nickname, String petName, int level, String stage, String imageUrl, String publicId,
                          com.tamagochi.tamagochi.domain.battle.BattleSkill skill) {}

    public record Extras(String image64, String userCode, boolean huntOk, String huntWhy, Set<String> blocked, long mutedUntil) {
        public static final Extras NONE = new Extras(null, null, false, null, Set.of(), 0);
    }

    public record HuntResult(boolean ok, String why, int exp, int ink, int level, String stage, boolean lvUp, SparDrop drop, int satiety, int power,
                             com.tamagochi.tamagochi.domain.sticker.StickerHuntDrop sticker, Pouch pouch) {
        public HuntResult(boolean ok, String why, int exp, int ink, int level, String stage, boolean lvUp, SparDrop drop, int satiety, int power) {
            this(ok, why, exp, ink, level, stage, lvUp, drop, satiety, power, null, null);
        }

        public HuntResult(boolean ok, String why, int exp, int ink, int level, String stage, boolean lvUp, SparDrop drop, int satiety, int power,
                          com.tamagochi.tamagochi.domain.sticker.StickerHuntDrop sticker) {
            this(ok, why, exp, ink, level, stage, lvUp, drop, satiety, power, sticker, null);
        }
    }

    public record Pouch(int amount, int cap, boolean full) {}

    public interface Hunts {
        void kill(long userId, String enemyKey, boolean questTick, Consumer<HuntResult> done);
    }

    public interface Duels {
        void check(long askerUserId, long targetUserId, Consumer<DuelCheck> done);
        void play(String askId, long askerUserId, long targetUserId, Consumer<DuelPlayed> done);
    }

    public record DuelCheck(String who, String need, boolean error) {
        public static final DuelCheck OK = new DuelCheck(null, null, false);
        public static final DuelCheck ERROR = new DuelCheck(null, null, true);
    }

    public record DuelPlayed(String forAsker, String forTarget, String who, String need) {
        public static DuelPlayed failed() { return new DuelPlayed(null, null, null, null); }
    }

    static final class DuelAsk {
        final String id;
        final Member asker, target;
        String state = "check";
        long exp;
        boolean askerGone, targetGone;
        DuelAsk(String id, Member asker, Member target, long exp) { this.id = id; this.asker = asker; this.target = target; this.exp = exp; }
        boolean has(Member m) { return asker == m || target == m; }
    }

    static final class Mob {
        final String enemy;
        final int max;
        int hp;
        long respawnAt;
        final Set<String> hitters = new LinkedHashSet<>();
        Mob(String enemy, int max) { this.enemy = enemy; this.max = max; this.hp = max; }
        boolean dead() { return hp <= 0; }
    }

    static final class Member {
        final Peer peer;
        final Profile profile;
        final String id;
        Room room;
        String inviteKey;
        Extras extras = Extras.NONE;
        String image64;
        boolean v3;
        String image;
        String spareImage;
        String facing = "right";
        int x, y;
        long lastMove, lastEmote, lastSkill, lastAtk, lastJump;
        long lastDuelAsk = Long.MIN_VALUE / 2;
        final Set<String> blocked = new HashSet<>();
        long mutedUntil;
        long lastChat, lastReport;
        long lastBlock = Long.MIN_VALUE / 2;
        final Deque<Long> chatTimes = new ArrayDeque<>();
        final Deque<String> lines = new ArrayDeque<>();
        String stage;
        int level;
        boolean huntOk;
        String huntWhy;
        int kills;
        int chats;
        long enteredAt;
        boolean sleeping;
        Set<String> castHits;
        String castTo;
        Member(Peer peer, Profile profile, String id) { this.peer = peer; this.profile = profile; this.id = id; this.level = profile.level(); this.stage = profile.stage(); }
    }

    static final class Room {
        final int no;
        final String key;
        final String kind;
        final Map<String, Member> members = new LinkedHashMap<>();
        Match match;
        Mob[] mobs;
        Room(int no, String key, String kind) { this.no = no; this.key = key; this.kind = kind; }
        boolean is3d() { return "3d".equals(kind); }
    }

    public record EventTimes(long period, long gather, long ready, long length, long shrink, double minScale) {
        static final EventTimes HOURLY = new EventTimes(3_600_000, 60_000, 3_000, 600_000, 480_000, 0.35);
    }

    static final class Match {
        final long no;
        String phase;
        boolean solo;
        final Set<String> players = new LinkedHashSet<>();
        final Set<String> alive = new LinkedHashSet<>();
        final Map<String, String> names = new LinkedHashMap<>();
        final List<String> winners = new ArrayList<>();
        String lastOut;
        Match(long no, String phase) { this.no = no; this.phase = phase; }
    }

    record Ghost(Long userId, String id, String nickname, String petName, int level, String stage, String image, String facing,
                 com.tamagochi.tamagochi.domain.battle.BattleSkill skill, String userCode, String image64) {}

    private final ObjectMapper om = new ObjectMapper();
    private final SecureRandom random = new SecureRandom();
    private final long ghostSalt = random.nextLong();
    private final LongSupplier clock;
    private final EventTimes times;
    private final List<PlazaMobs.Spawn> spawns;
    private final boolean chat;
    private Hunts hunts = (userId, enemyKey, questTick, done) -> { };
    private Moderation moderation = new Moderation() {
        @Override public void block(long userId, String targetCode, boolean on) { }
        @Override public void report(long reporterId, String targetCode, String why, List<String> lines, String roomKey) { }
    };
    private final Map<String, Member> byPeer = new LinkedHashMap<>();
    private final Map<Long, Member> byUser = new LinkedHashMap<>();
    private final Map<String, Room> rooms = new LinkedHashMap<>();
    private final Deque<Ghost> recent = new ArrayDeque<>();
    private Duels duels;
    private final Map<String, DuelAsk> duelAsks = new LinkedHashMap<>();
    private final Map<String, Long> duelCooldown = new java.util.HashMap<>();

    @Autowired
    public PlazaService(@Value("${plaza.event.period-ms:3600000}") long period, @Value("${plaza.event.gather-ms:60000}") long gather,
                        @Value("${plaza.event.length-ms:600000}") long length, @Value("${plaza.event.shrink-ms:480000}") long shrink,
                        @Value("${plaza.chat.enabled:true}") boolean chat) {
        this(System::currentTimeMillis, new EventTimes(period, gather, EventTimes.HOURLY.ready(), length, shrink, EventTimes.HOURLY.minScale()), PlazaMobs.load(), chat);
    }

    PlazaService(LongSupplier clock) { this(clock, EventTimes.HOURLY); }

    PlazaService(LongSupplier clock, EventTimes times) { this(clock, times, PlazaMobs.load()); }

    PlazaService(LongSupplier clock, EventTimes times, List<PlazaMobs.Spawn> spawns) { this(clock, times, spawns, true); }

    PlazaService(LongSupplier clock, EventTimes times, List<PlazaMobs.Spawn> spawns, boolean chat) {
        this.clock = clock; this.times = times; this.spawns = spawns; this.chat = chat;
    }

    public interface Moderation {
        void block(long userId, String targetCode, boolean on);
        void report(long reporterId, String targetCode, String why, List<String> lines, String roomKey);
    }

    public interface Visits {
        void left(long userId, String kind, long enteredAt, long leftAt, int kills, int chats);
    }

    private Visits visits = (userId, kind, enteredAt, leftAt, kills, chats) -> { };

    public synchronized void setVisits(Visits v) { this.visits = v; }

    public synchronized void setHunts(Hunts h) { this.hunts = h; }

    public synchronized void setModeration(Moderation m) { this.moderation = m; }

    public synchronized void setDuels(Duels d) { this.duels = d; }

    public synchronized void connect(Peer peer, Profile profile, String inviteKey) {
        connect(peer, profile, inviteKey, null);
    }

    public synchronized void connect(Peer peer, Profile profile, String inviteKey, String spareImage) {
        connect(peer, profile, inviteKey, spareImage, Extras.NONE);
    }

    public synchronized void connect(Peer peer, Profile profile, String inviteKey, String spareImage, Extras extras) {
        Member old = byUser.get(profile.userId());
        if (old != null) { remove(old, true); old.peer.close(); }
        Member m = new Member(peer, profile, newId());
        m.image = profile.imageUrl();
        m.spareImage = spareImage;
        m.inviteKey = inviteKey;
        m.extras = extras == null ? Extras.NONE : extras;
        m.huntOk = m.extras.huntOk();
        m.huntWhy = m.extras.huntWhy();
        if (m.extras.blocked() != null) m.blocked.addAll(m.extras.blocked());
        m.mutedUntil = m.extras.mutedUntil();
        m.room = pickRoom(inviteKey, "2d");
        byPeer.put(peer.id(), m);
        byUser.put(profile.userId(), m);
    }

    public synchronized void onMessage(Peer peer, String text) {
        Member m = byPeer.get(peer.id());
        if (m == null) return;
        JsonNode msg;
        try { msg = om.readTree(text); } catch (Exception e) { return; }
        String t = msg.path("t").asText("");
        switch (t) {
            case "hello" -> hello(m, msg);
            case "move" -> move(m, msg);
            case "emote" -> emote(m, msg);
            case "sleep" -> sleep(m, msg);
            case "skill" -> skill(m, msg);
            case "atk" -> atk(m, msg);
            case "jump" -> jump(m);
            case "chat" -> chat(m, msg);
            case "block" -> block(m, msg);
            case "report" -> report(m, msg);
            case "hit" -> hit(m, msg);
            case "join" -> join(m);
            case "out" -> out(m);
            case "duelAsk" -> duelAsk(m, msg);
            case "duelAnswer" -> duelAnswer(m, msg);
            case "duelCancel" -> duelCancel(m, msg);
            case "leave" -> { remove(m, true); m.peer.close(); }
            default -> { }
        }
    }

    public synchronized void disconnect(Peer peer) {
        Member m = byPeer.get(peer.id());
        if (m != null) remove(m, true);
    }

    private void hello(Member m, JsonNode msg) {
        if (m.room == null || m.room.members.containsKey(m.id)) return;
        if (msg.path("v").asInt(0) == 3) {
            Room held = m.room;
            m.v3 = true;
            m.room = null;
            if (seats(held) == 0) rooms.remove(held.key);
            m.room = pickRoom(m.inviteKey, "3d");
        }
        String sent = msg.path("image").asText("");
        String from = "서버";
        boolean sentOk = sent.length() <= MAX_IMAGE_CHARS && com.tamagochi.tamagochi.service.storage.PlazaImageCheck.accepts(sent);
        boolean sentBlank = sentOk && com.tamagochi.tamagochi.service.storage.PetThumbs.blank(sent);
        if (m.v3) m.image64 = m.extras.image64() != null ? m.extras.image64() : (sentOk && !sentBlank ? sent : null);
        if (m.image == null && sentOk && !sentBlank) { m.image = sent; from = "앱"; }
        if (m.image == null && m.spareImage != null) { m.image = m.spareImage; from = "원본 주소"; }
        log.info("광장 입장 - user={}, pet={}, 그림={}({}자), 앱이 보낸 그림={}자", m.profile.userId(), m.profile.publicId(), m.image == null ? "없음" : from,
                m.image == null ? 0 : m.image.length(), sent.length() + (sentBlank ? "(빈 그림)" : "") + (!sentOk && !sent.isEmpty() ? "(받지 않음: 종류 · 크기 · 길이 규칙 밖)" : ""));
        if (m.image == null) {
            m.peer.send("{\"t\":\"error\",\"message\":\"끄적이 그림을 불러오지 못했어요\"}");
            remove(m, false);
            m.peer.close();
            return;
        }
        if ("left".equals(msg.path("facing").asText())) m.facing = "left";
        ThreadLocalRandom r = ThreadLocalRandom.current();
        if (m.v3) {
            m.x = 167 + r.nextInt(91);
            m.y = 132 + r.nextInt(86);
        } else {
            m.x = 150 + r.nextInt(700);
            m.y = 450 + r.nextInt(450);
        }
        Room room = m.room;
        if (!rooms.containsKey(room.key)) rooms.put(room.key, room);
        ObjectNode enter = event("enter").put("gone", ghostId(m.profile.userId()));
        enter.set("m", json(m));
        broadcast(room, enter, null);
        room.members.put(m.id, m);
        m.enteredAt = clock.getAsLong();

        ObjectNode out = event("room");
        out.put("no", room.no).put("key", room.key).put("cap", CAP).put("me", m.id);
        ArrayNode members = out.putArray("members");
        room.members.values().forEach(o -> members.add(json(o)));
        ArrayNode ghosts = out.putArray("ghosts");
        ghostsFor(room).forEach(g -> ghosts.add(json(g, room.is3d())));
        out.set("ev", eventJson(room, clock.getAsLong()));
        if (duels != null) out.put("duel", true);
        if (room.is3d()) {
            out.put("v", 3).put("now", clock.getAsLong()).put("chat", chat);
            ArrayNode blocked = out.putArray("blocked");
            m.blocked.forEach(blocked::add);
            ArrayNode mobs = out.putArray("mobs");
            for (int i = 0; i < room.mobs.length; i++) mobs.add(mobJson(i, room.mobs[i]));
            ObjectNode hunt = out.putObject("hunt").put("ok", m.huntOk);
            if (!m.huntOk && m.huntWhy != null) hunt.put("why", m.huntWhy);
        }
        m.peer.send(out.toString());
    }

    private Room pickRoom(String inviteKey, String kind) {
        if (inviteKey != null) {
            Room invited = rooms.get(inviteKey.toUpperCase());
            if (invited != null && invited.kind.equals(kind) && seats(invited) < CAP + FRIEND_EXTRA) return invited;
        }
        return rooms.values().stream()
                .filter(r -> r.kind.equals(kind) && seats(r) < CAP)
                .max(Comparator.comparingInt(this::seats))
                .orElseGet(() -> {
                    Room r = new Room(freeRoomNo(), newKey(), kind);
                    if (r.is3d()) r.mobs = newMobs();
                    rooms.put(r.key, r);
                    return r;
                });
    }

    private Mob[] newMobs() {
        Mob[] mobs = new Mob[spawns.size()];
        for (int i = 0; i < mobs.length; i++) mobs[i] = new Mob(spawns.get(i).enemy(), PlazaMobs.kind(spawns.get(i).enemy()).hp());
        return mobs;
    }

    private int freeRoomNo() {
        for (int no = 1; ; no++) {
            int n = no;
            if (rooms.values().stream().noneMatch(r -> r.no == n)) return no;
        }
    }

    private int seats(Room room) {
        return (int) byPeer.values().stream().filter(m -> m.room == room).count();
    }

    private List<Ghost> ghostsFor(Room room) {
        int want = Math.max(0, FILL_TO - room.members.size());
        if (want == 0) return List.of();
        List<Ghost> pool = new ArrayList<>(recent.stream().filter(g -> !byUser.containsKey(g.userId())).toList());
        Collections.shuffle(pool, random);
        return pool.subList(0, Math.min(want, pool.size()));
    }

    private void move(Member m, JsonNode msg) {
        if (!inRoom(m)) return;
        long now = clock.getAsLong();
        if (now - m.lastMove < MOVE_GAP_MS) return;
        m.lastMove = now;
        m.x = clamp(msg.path("x").asInt(m.x), 20, 980);
        m.y = clamp(msg.path("y").asInt(m.y), 0, 1000);
        m.sleeping = false;
        broadcast(m.room, event("move").put("id", m.id).put("x", m.x).put("y", m.y), m);
    }

    private void emote(Member m, JsonNode msg) {
        if (!inRoom(m)) return;
        String k = msg.path("k").asText("");
        if (!EMOTES.contains(k)) return;
        long now = clock.getAsLong();
        if (now - m.lastEmote < EMOTE_GAP_MS) return;
        m.lastEmote = now;
        ObjectNode out = event("emote").put("id", m.id).put("k", k);
        String to = msg.path("to").asText("");
        if (!to.isEmpty() && to.length() <= 16) out.put("to", to);
        if (msg.path("re").asBoolean(false)) out.put("re", true);
        String json = out.toString();
        for (Member o : m.room.members.values()) {
            if (o == m) continue;
            if (m.room.is3d() && o.id.equals(to) && blocks(o, m)) continue;
            o.peer.send(json);
        }
    }

    private void sleep(Member m, JsonNode msg) {
        if (!inRoom(m)) return;
        boolean on = msg.path("on").asBoolean(false);
        if (on == m.sleeping) return;
        long now = clock.getAsLong();
        if (now - m.lastEmote < EMOTE_GAP_MS) return;
        m.lastEmote = now;
        m.sleeping = on;
        broadcast(m.room, event("sleep").put("id", m.id).put("on", on), m);
    }

    private static boolean spectator(Member m) {
        return "EGG".equals(m.stage);
    }

    private void skill(Member m, JsonNode msg) {
        if (!inRoom(m) || spectator(m)) return;
        Match match = fighting(m.room);
        if (match == null || !(match.solo || match.alive.contains(m.id))) return;
        long now = clock.getAsLong();
        if (now - m.lastSkill < SKILL_GAP_MS) return;
        m.lastSkill = now;
        m.x = clamp(msg.path("x").asInt(m.x), 20, 980);
        m.y = clamp(msg.path("y").asInt(m.y), 0, 1000);
        ObjectNode out = event("skill").put("id", m.id).put("x", m.x).put("y", m.y)
                .put("tx", clamp(msg.path("tx").asInt(m.x), 0, 1000)).put("ty", clamp(msg.path("ty").asInt(m.y), 0, 1000));
        int d = msg.path("d").asInt(0);
        if (d != 0) out.put("d", d > 0 ? 1 : -1);
        m.sleeping = false;
        m.castHits = new HashSet<>();
        m.castTo = null;
        String to = msg.path("to").asText("");
        if (!to.isEmpty() && to.length() <= 16 && !to.equals(m.id)) { out.put("to", to); m.castTo = to; }
        broadcast(m.room, out, null);
    }

    private void hit(Member m, JsonNode msg) {
        if (!inRoom(m)) return;
        if (spectator(m) && msg.path("id").asText("").isEmpty()) return;
        Match match = fighting(m.room);
        if (match == null) return;
        Member caster = m.room.members.get(msg.path("by").asText(""));
        if (caster == null || caster.castHits == null) return;
        if (clock.getAsLong() - caster.lastSkill > HIT_WINDOW_MS) return;
        String victim = m.id;
        if (caster == m) {
            String ghost = msg.path("id").asText("");
            if (ghost.isEmpty() && caster.castTo != null) ghost = caster.castTo;
            if (!ghost.startsWith(GHOST_PREFIX)) return;
            victim = ghost;
        }
        if (!victim.startsWith(GHOST_PREFIX) && !match.solo && !match.alive.contains(victim)) return;
        Integer level = levelOf(m.room, victim);
        if (level == null) return;
        if (caster.castHits.size() >= MAX_HITS_PER_CAST || !caster.castHits.add(victim)) return;
        Member hitMember = m.room.members.get(victim);
        if (hitMember != null) hitMember.sleeping = false;
        broadcast(m.room, event("knock").put("id", victim).put("by", caster.id)
                .put("kb", knockback(caster.level, level))
                .put("s", ThreadLocalRandom.current().nextInt(1, Integer.MAX_VALUE)), null);
    }

    private void atk(Member m, JsonNode msg) {
        if (!inRoom(m) || !m.room.is3d() || spectator(m)) return;
        String d = msg.path("d").asText("");
        if (!ATK_DIRS.contains(d)) return;
        long now = clock.getAsLong();
        if (now - m.lastAtk < ATK_GAP_MS) return;
        m.lastAtk = now;
        m.sleeping = false;
        broadcast(m.room, event("atk").put("id", m.id).put("d", d), m);
        if (!m.huntOk) return;
        Set<Integer> seen = new HashSet<>();
        int looked = 0;
        for (JsonNode e : msg.path("m")) {
            if (looked++ >= MAX_MOBS_PER_ATK) break;
            if (!e.isInt()) continue;
            int i = e.asInt();
            if (i < 0 || i >= m.room.mobs.length || !seen.add(i)) continue;
            hitMob(m, i, now);
        }
    }

    private void hitMob(Member m, int i, long now) {
        Room room = m.room;
        Mob mob = room.mobs[i];
        if (mob.dead() || !PlazaMobs.near(m.x, m.y, spawns.get(i))) return;
        mob.hp = Math.max(0, mob.hp - PlazaMobs.damage(m.level, PlazaMobs.kind(mob.enemy)));
        mob.hitters.add(m.id);
        ObjectNode ev = event("mob").put("i", i).put("hp", mob.hp).put("by", m.id);
        if (mob.dead()) {
            mob.respawnAt = now + RESPAWN_MS;
            ev.put("at", mob.respawnAt);
        }
        broadcast(room, ev, null);
        if (!mob.dead()) return;
        List<String> paid = new ArrayList<>(mob.hitters);
        mob.hitters.clear();
        for (String id : paid) {
            Member h = room.members.get(id);
            if (h == null) continue;
            h.kills++;
            try {
                hunts.kill(h.profile.userId(), mob.enemy, h.kills % QUEST_EVERY == 0, r -> onLoot(id, i, r));
            } catch (RuntimeException e) {
                log.warn("광장 사냥 지급을 넣지 못함 - user: {}, enemy: {}", h.profile.userId(), mob.enemy, e);
            }
        }
    }

    public synchronized void onLoot(String memberId, int mobIndex, HuntResult r) {
        Member m = byPeer.values().stream().filter(o -> o.id.equals(memberId)).findFirst().orElse(null);
        if (m == null || !inRoom(m)) return;
        if (r.ok() && r.level() > 0) m.level = r.level();
        if (r.ok() && r.stage() != null) m.stage = r.stage();
        if (!r.ok() || r.why() != null) {
            m.huntOk = false;
            m.huntWhy = r.why();
        }
        ObjectNode out = event("loot").put("i", mobIndex).put("exp", r.exp()).put("ink", r.ink()).put("level", r.level())
                .put("stage", r.stage()).put("lvUp", r.lvUp()).put("hunger", r.satiety()).put("power", r.power()).put("ok", r.ok());
        if (r.drop() != null) out.set("drop", om.valueToTree(r.drop()));
        if (r.sticker() != null) {
            if (r.sticker().coupon() != null) out.set("cp", om.valueToTree(r.sticker().coupon()));
            if (r.sticker().sticker() != null) out.set("stk", om.valueToTree(r.sticker().sticker()));
        }
        if (r.pouch() != null) {
            out.put("pouch", r.pouch().amount()).put("pouchCap", r.pouch().cap()).put("pouchFull", r.pouch().full());
        }
        if (r.why() != null) out.put("why", r.why());
        m.peer.send(out.toString());
    }

    private static boolean blocks(Member o, Member m) {
        return m.extras.userCode() != null && o.blocked.contains(m.extras.userCode());
    }

    private void chat(Member m, JsonNode msg) {
        if (!inRoom(m) || !m.room.is3d() || spectator(m)) return;
        if (!chat) { chatNo(m, "off"); return; }
        long now = clock.getAsLong();
        if (m.mutedUntil > now) { chatNo(m, "muted"); return; }
        while (!m.chatTimes.isEmpty() && now - m.chatTimes.peekFirst() >= CHAT_WINDOW_MS) m.chatTimes.pollFirst();
        if (now - m.lastChat < CHAT_GAP_MS || m.chatTimes.size() >= CHAT_PER_WINDOW) { chatNo(m, "fast"); return; }
        String raw = msg.path("text").asText(null);
        if (raw != null && raw.codePointCount(0, raw.length()) > CHAT_RAW_MAX) raw = raw.substring(0, raw.offsetByCodePoints(0, CHAT_RAW_MAX));
        String text = ChatRules.clean(raw);
        if (text == null) return;
        m.lastChat = now;
        m.chatTimes.addLast(now);
        if (ChatRules.banned(text)) { chatNo(m, "word"); return; }
        m.sleeping = false;
        m.chats++;
        m.lines.addLast(text);
        while (m.lines.size() > REPORT_LINES) m.lines.pollFirst();
        ObjectNode out = event("chat").put("id", m.id);
        if (m.extras.userCode() != null) out.put("u", m.extras.userCode());
        out.put("text", text);
        String json = out.toString();
        for (Member o : m.room.members.values()) if (o == m || !blocks(o, m)) o.peer.send(json);
    }

    private void chatNo(Member m, String why) {
        m.peer.send(event("chatNo").put("why", why).toString());
    }

    private void block(Member m, JsonNode msg) {
        if (!inRoom(m) || !m.room.is3d()) return;
        String code = msg.path("u").asText("");
        if (code.isEmpty() || code.length() > 16 || code.equals(m.extras.userCode())) return;
        boolean on = msg.path("on").asBoolean(false);
        if (on == m.blocked.contains(code)) return;
        long now = clock.getAsLong();
        if (now - m.lastBlock < BLOCK_GAP_MS) return;
        if (on) {
            if (m.blocked.size() >= BLOCK_MAX && !m.blocked.contains(code)) return;
            m.blocked.add(code);
        } else {
            m.blocked.remove(code);
        }
        m.lastBlock = now;
        try {
            moderation.block(m.profile.userId(), code, on);
        } catch (RuntimeException e) {
            log.warn("광장 차단 저장을 넣지 못함 - user: {}", m.profile.userId(), e);
        }
    }

    private void report(Member m, JsonNode msg) {
        if (!inRoom(m) || !m.room.is3d()) return;
        String code = msg.path("u").asText("");
        if (code.isEmpty() || code.length() > 16 || code.equals(m.extras.userCode())) return;
        long now = clock.getAsLong();
        if (now - m.lastReport < REPORT_GAP_MS) return;
        m.lastReport = now;
        String why = msg.path("why").asText("");
        if (!REPORT_WHYS.contains(why)) why = "etc";
        List<String> lines = m.room.members.values().stream().filter(o -> code.equals(o.extras.userCode())).findFirst()
                .map(o -> List.copyOf(o.lines)).orElse(List.of());
        try {
            moderation.report(m.profile.userId(), code, why, lines, m.room.key);
        } catch (RuntimeException e) {
            log.warn("광장 신고 저장을 넣지 못함 - user: {}", m.profile.userId(), e);
        }
    }

    private void jump(Member m) {
        if (!inRoom(m) || !m.room.is3d()) return;
        long now = clock.getAsLong();
        if (now - m.lastJump < JUMP_GAP_MS) return;
        m.lastJump = now;
        broadcast(m.room, event("jump").put("id", m.id), m);
    }

    private void respawn(Room room, long now) {
        for (int i = 0; i < room.mobs.length; i++) {
            Mob mob = room.mobs[i];
            if (!mob.dead() || mob.respawnAt > now) continue;
            mob.hp = mob.max;
            broadcast(room, event("mob").put("i", i).put("hp", mob.hp).put("e", mob.enemy).put("max", mob.max), null);
        }
    }

    private ObjectNode mobJson(int i, Mob mob) {
        ObjectNode n = om.createObjectNode().put("i", i).put("e", mob.enemy).put("hp", mob.hp).put("max", mob.max);
        if (mob.dead()) n.put("at", mob.respawnAt);
        return n;
    }

    static double knockback(int attackerLevel, int targetLevel) {
        double kb = 1 + (attackerLevel - targetLevel) * KB_PER_LEVEL;
        return Math.round(Math.max(KB_MIN, Math.min(KB_MAX, kb)) * 100) / 100.0;
    }

    private Integer levelOf(Room room, String id) {
        Member member = room.members.get(id);
        if (member != null) return member.level;
        return recent.stream().filter(g -> g.id().equals(id)).findFirst().map(Ghost::level).orElse(null);
    }

    private void remove(Member m, boolean remember) {
        byPeer.remove(m.peer.id());
        byUser.remove(m.profile.userId(), m);
        duelLeft(m);
        Room room = m.room;
        m.room = null;
        if (room == null) return;
        if (room.members.remove(m.id) != null) {
            broadcast(room, event("leave").put("id", m.id), null);
            if (remember && m.image != null) remember(m);
            Match match = fighting(room);
            if (match != null && match.alive.remove(m.id)) { match.lastOut = m.id; settle(room, match); }
            try {
                visits.left(m.profile.userId(), room.kind, m.enteredAt, clock.getAsLong(), m.kills, m.chats);
            } catch (RuntimeException e) {
                log.warn("광장 방문 기록을 넣지 못함 - user: {}", m.profile.userId(), e);
            }
        }
        if (seats(room) == 0) rooms.remove(room.key);
    }

    private DuelAsk duelOf(Member m) {
        for (DuelAsk a : duelAsks.values()) if (a.has(m)) return a;
        return null;
    }

    private void duelNo(Member m, Member target, String why) {
        duelNo(m, target, why, null, null);
    }

    private void duelNo(Member m, Member target, String why, String who, String need) {
        ObjectNode out = event("duelNo");
        if (target != null) out.put("to", target.id);
        out.put("why", why);
        if (who != null) out.put("who", who);
        if (need != null) out.put("need", need);
        m.peer.send(out.toString());
    }

    private void duelAsk(Member m, JsonNode msg) {
        if (duels == null || !inRoom(m)) return;
        String to = msg.path("to").asText("");
        Member target = to.isEmpty() || to.length() > 16 ? null : m.room.members.get(to);
        if (target == m) { duelNo(m, null, "SELF"); return; }
        if (target == null) { m.peer.send(event("duelNo").put("to", to.length() > 16 ? "" : to).put("why", "NOT_HERE").toString()); return; }
        long now = clock.getAsLong();
        if (now - m.lastDuelAsk < DUEL_ASK_GAP_MS) { duelNo(m, target, "FAST"); return; }
        m.lastDuelAsk = now;
        if (duelOf(m) != null) { duelNo(m, target, "BUSY"); return; }
        if (duelOf(target) != null || blocks(target, m) || blocks(m, target)) { duelNo(m, target, "THEM_BUSY"); return; }
        Long until = duelCooldown.get(m.profile.userId() + ":" + target.profile.userId());
        if (until != null && until > now) {
            m.peer.send(event("duelNo").put("to", target.id).put("why", "COOLDOWN").put("until", until).toString());
            return;
        }
        if (spectator(m)) { duelNo(m, target, "NOT_READY", "me", "EGG"); return; }
        if (spectator(target)) { duelNo(m, target, "NOT_READY", "them", "EGG"); return; }
        DuelAsk ask = new DuelAsk(newId(), m, target, now + DUEL_CHECK_MS);
        duelAsks.put(ask.id, ask);
        try {
            duels.check(m.profile.userId(), target.profile.userId(), c -> onDuelChecked(ask.id, c));
        } catch (RuntimeException e) {
            log.warn("듀얼 신청 확인을 넣지 못함 - user: {}", m.profile.userId(), e);
            duelAsks.remove(ask.id);
            duelNo(m, target, "ERROR");
        }
    }

    public synchronized void onDuelChecked(String askId, DuelCheck c) {
        DuelAsk ask = duelAsks.get(askId);
        if (ask == null || !"check".equals(ask.state)) return;
        if (c == null || c.error()) { duelAsks.remove(askId); duelNo(ask.asker, ask.target, "ERROR"); return; }
        if (c.need() != null) {
            duelAsks.remove(askId);
            duelNo(ask.asker, ask.target, "NOT_READY", "asker".equals(c.who()) ? "me" : "them", c.need());
            return;
        }
        ask.state = "wait";
        ask.exp = clock.getAsLong() + DUEL_WAIT_MS;
        ask.asker.peer.send(event("duelSent").put("id", ask.id).put("to", ask.target.id).put("exp", ask.exp).toString());
        ask.target.peer.send(event("duelInvite").put("id", ask.id).put("from", ask.asker.id).put("nickname", ask.asker.profile.nickname())
                .put("petName", ask.asker.profile.petName()).put("exp", ask.exp).toString());
    }

    private void duelAnswer(Member m, JsonNode msg) {
        if (duels == null) return;
        DuelAsk ask = duelAsks.get(msg.path("id").asText(""));
        if (ask == null || ask.target != m || !"wait".equals(ask.state)) return;
        if (!msg.path("ok").asBoolean(false)) {
            duelAsks.remove(ask.id);
            duelCooldown.put(ask.asker.profile.userId() + ":" + ask.target.profile.userId(), clock.getAsLong() + DUEL_COOLDOWN_MS);
            duelEnd(ask, "declined");
            return;
        }
        ask.state = "play";
        ask.exp = clock.getAsLong() + DUEL_PLAY_MS;
        try {
            duels.play(ask.id, ask.asker.profile.userId(), ask.target.profile.userId(), p -> onDuelPlayed(ask.id, p));
        } catch (RuntimeException e) {
            log.warn("듀얼 판 계산을 넣지 못함 - user: {}, {}", ask.asker.profile.userId(), ask.target.profile.userId(), e);
            duelAsks.remove(ask.id);
            duelEnd(ask, "failed");
        }
    }

    public synchronized void onDuelPlayed(String askId, DuelPlayed p) {
        DuelAsk ask = duelAsks.remove(askId);
        if (ask == null) return;
        if (p != null && p.forAsker() != null && p.forTarget() != null) {
            if (!ask.askerGone) ask.asker.peer.send(p.forAsker());
            if (!ask.targetGone) ask.target.peer.send(p.forTarget());
            return;
        }
        if (p != null && p.need() != null) {
            boolean asker = "asker".equals(p.who());
            if (!ask.askerGone) ask.asker.peer.send(event("duelEnd").put("id", ask.id).put("why", "notReady").put("who", asker ? "me" : "them").put("need", p.need()).toString());
            if (!ask.targetGone) ask.target.peer.send(event("duelEnd").put("id", ask.id).put("why", "notReady").put("who", asker ? "them" : "me").put("need", p.need()).toString());
            return;
        }
        duelEnd(ask, "failed");
    }

    private void duelCancel(Member m, JsonNode msg) {
        if (duels == null) return;
        DuelAsk ask = duelAsks.get(msg.path("id").asText(""));
        if (ask == null || ask.asker != m || "play".equals(ask.state)) return;
        duelAsks.remove(ask.id);
        if ("wait".equals(ask.state)) duelEnd(ask, "cancelled");
        else m.peer.send(event("duelEnd").put("id", ask.id).put("why", "cancelled").toString());
    }

    private void duelEnd(DuelAsk ask, String why) {
        String json = event("duelEnd").put("id", ask.id).put("why", why).toString();
        if (!ask.askerGone) ask.asker.peer.send(json);
        if (!ask.targetGone) ask.target.peer.send(json);
    }

    private void duelLeft(Member m) {
        for (DuelAsk ask : new ArrayList<>(duelAsks.values())) {
            if (!ask.has(m)) continue;
            if (ask.asker == m) ask.askerGone = true;
            if (ask.target == m) ask.targetGone = true;
            if ("play".equals(ask.state)) continue;
            duelAsks.remove(ask.id);
            if ("wait".equals(ask.state)) duelEnd(ask, "left");
            else if (!ask.askerGone) duelNo(ask.asker, ask.target, "NOT_HERE");
        }
    }

    private void duelExpire(long now) {
        if (duelAsks.isEmpty() && duelCooldown.isEmpty()) return;
        for (DuelAsk ask : new ArrayList<>(duelAsks.values())) {
            if (now < ask.exp) continue;
            duelAsks.remove(ask.id);
            switch (ask.state) {
                case "check" -> { if (!ask.askerGone) duelNo(ask.asker, ask.target, "ERROR"); }
                case "wait" -> duelEnd(ask, "timeout");
                default -> duelEnd(ask, "failed");
            }
        }
        duelCooldown.values().removeIf(until -> until <= now);
    }

    @Scheduled(fixedRate = 500)
    public synchronized void tick() {
        long now = clock.getAsLong(), no = now / times.period(), t = now % times.period();
        for (Room room : new ArrayList<>(rooms.values())) {
            Match match = room.match;
            if (match == null || match.no != no) {
                if (t >= times.length()) { room.match = null; continue; }
                match = room.match = new Match(no, t < times.gather() ? "gather" : "fight");
                match.solo = !"gather".equals(match.phase);
                broadcast(room, eventJson(room, now), null);
                continue;
            }
            switch (match.phase) {
                case "gather" -> {
                    if (t >= times.gather()) { match.phase = "ready"; broadcast(room, eventJson(room, now), null); }
                }
                case "ready" -> {
                    if (t >= times.gather() + times.ready()) {
                        match.players.removeIf(id -> !room.members.containsKey(id));
                        match.alive.addAll(match.players);
                        match.solo = match.players.size() < 2;
                        match.phase = "fight";
                        broadcast(room, eventJson(room, now), null);
                    }
                }
                case "fight" -> {
                    if (t >= times.length()) finish(room, match);
                }
                default -> { }
            }
        }
        for (Room room : rooms.values()) if (room.is3d()) respawn(room, now);
        duelExpire(now);
    }

    private void join(Member m) {
        if (!inRoom(m) || spectator(m)) return;
        Match match = current(m.room);
        if (match == null || !"ready".equals(match.phase)) return;
        match.players.add(m.id);
        match.names.put(m.id, m.profile.nickname());
    }

    private void out(Member m) {
        if (!inRoom(m)) return;
        Match match = fighting(m.room);
        if (match == null || match.solo || !match.alive.remove(m.id)) return;
        match.lastOut = m.id;
        broadcast(m.room, event("out").put("id", m.id).put("left", match.alive.size()), null);
        settle(m.room, match);
    }

    private void settle(Room room, Match match) {
        if (!match.solo && match.alive.size() <= 1) finish(room, match);
    }

    private void finish(Room room, Match match) {
        match.phase = "done";
        if (!match.solo) {
            match.winners.addAll(match.alive);
            if (match.winners.isEmpty() && match.lastOut != null) match.winners.add(match.lastOut);
        }
        broadcast(room, eventJson(room, clock.getAsLong()), null);
    }

    private Match current(Room room) {
        Match match = room.match;
        return match != null && match.no == clock.getAsLong() / times.period() ? match : null;
    }

    private Match fighting(Room room) {
        Match match = current(room);
        return match != null && "fight".equals(match.phase) ? match : null;
    }

    private ObjectNode eventJson(Room room, long now) {
        long start = now - now % times.period();
        Match match = room.match != null && room.match.no == now / times.period() ? room.match : null;
        ObjectNode n = event("ev").put("phase", match == null ? "idle" : match.phase)
                .put("now", now).put("start", start).put("next", start + times.period())
                .put("gather", times.gather()).put("ready", times.ready()).put("length", times.length())
                .put("shrink", times.shrink()).put("min", times.minScale());
        if (match == null) return n;
        n.put("solo", match.solo);
        ArrayNode players = n.putArray("players"), alive = n.putArray("alive"), winners = n.putArray("winners");
        match.players.forEach(players::add);
        match.alive.forEach(alive::add);
        for (String id : match.winners) winners.addObject().put("id", id).put("name", match.names.getOrDefault(id, ""));
        return n;
    }

    private void remember(Member m) {
        recent.removeIf(g -> g.userId().equals(m.profile.userId()));
        recent.addFirst(new Ghost(m.profile.userId(), ghostId(m.profile.userId()), m.profile.nickname(), m.profile.petName(), m.level, m.stage, m.image, m.facing, m.profile.skill(), m.extras.userCode(), m.image64));
        while (recent.size() > RECENT_MAX) recent.removeLast();
    }

    private boolean inRoom(Member m) {
        return m.room != null && m.room.members.containsKey(m.id);
    }

    private void broadcast(Room room, ObjectNode msg, Member except) {
        String json = msg.toString();
        for (Member o : room.members.values()) if (o != except) o.peer.send(json);
    }

    private ObjectNode event(String t) {
        return om.createObjectNode().put("t", t);
    }

    private ObjectNode json(Member m) {
        ObjectNode n = om.createObjectNode();
        n.put("id", m.id).put("nickname", m.profile.nickname()).put("petName", m.profile.petName())
                .put("level", m.level).put("stage", m.stage)
                .put("image", m.v3 && m.image64 != null ? m.image64 : m.image).put("facing", m.facing).put("x", m.x).put("y", m.y);
        if (m.profile.skill() != null) n.set("skill", om.valueToTree(m.profile.skill()));
        if (m.sleeping) n.put("sleep", true);
        if (m.v3 && m.extras.userCode() != null) n.put("u", m.extras.userCode());
        return n;
    }

    private ObjectNode json(Ghost g, boolean in3d) {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        ObjectNode n = om.createObjectNode();
        n.put("id", g.id()).put("nickname", g.nickname()).put("petName", g.petName())
                .put("level", g.level()).put("stage", g.stage())
                .put("image", g.image()).put("facing", g.facing()).put("x", 80 + r.nextInt(840)).put("y", 420 + r.nextInt(520));
        if (g.skill() != null) n.set("skill", om.valueToTree(g.skill()));
        if (in3d) {
            if (g.image64() != null) n.put("image", g.image64());
            if (g.userCode() != null) n.put("u", g.userCode());
        }
        return n;
    }

    private String newId() {
        return Long.toString(random.nextLong() & Long.MAX_VALUE, 36);
    }

    static final String GHOST_PREFIX = "g-";

    private String ghostId(Long userId) {
        return GHOST_PREFIX + Long.toString((userId * 0x9E3779B97F4A7C15L ^ ghostSalt) & Long.MAX_VALUE, 36);
    }

    private String newKey() {
        for (;;) {
            StringBuilder sb = new StringBuilder(6);
            for (int i = 0; i < 6; i++) sb.append(KEY_CHARS.charAt(random.nextInt(KEY_CHARS.length())));
            if (!rooms.containsKey(sb.toString())) return sb.toString();
        }
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    synchronized int roomCount() { return rooms.size(); }
    synchronized int recentCount() { return recent.size(); }
}
