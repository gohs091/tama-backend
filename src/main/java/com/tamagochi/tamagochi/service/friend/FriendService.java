package com.tamagochi.tamagochi.service.friend;

import com.tamagochi.tamagochi.domain.friend.FriendNote;
import com.tamagochi.tamagochi.domain.friend.FriendTreat;
import com.tamagochi.tamagochi.domain.friend.Friendship;
import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.exception.CodedException;
import com.tamagochi.tamagochi.repository.friend.FriendNoteRepository;
import com.tamagochi.tamagochi.repository.friend.FriendTreatRepository;
import com.tamagochi.tamagochi.repository.friend.FriendshipRepository;
import com.tamagochi.tamagochi.repository.plaza.PlazaBlockRepository;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
import com.tamagochi.tamagochi.repository.user.UserRepository;
import com.tamagochi.tamagochi.service.storage.PetImageUrls;
import com.tamagochi.tamagochi.service.storage.PetThumbs;
import com.tamagochi.tamagochi.service.user.NicknameRules;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 친구 (2026-12-17). 초대 주소(자랑하기 · 광장 · 배틀 초대)에 보낸 사람의 유저 코드가 실려 있고, 그 주소로 들어온 사람이 이 코드를 내면 둘이 친구가 된다.
 * 친구의 끄적이는 내 홈에 놀러 온다. 지인끼리의 자리라 낙서 단계의 그림도 그대로 보인다 (광장과 다르다: Tamagotchi.notYetShown 을 거치지 않는다 — 주인 결정).
 * 거절 코드: FRIEND_NOT_FOUND(코드가 틀렸다 · 차단한 사이) · FRIEND_SELF(내 주소다) · FRIEND_FULL(친구가 가득 찼다)
 * 덤: 내 끄적이에게 고기 · 알약을 먹일 때 놀러 온 친구의 끄적이도 같이 먹는다 (값은 그대로. 친구 한 명에게 하루 DAILY_TREATS 번까지).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FriendService {

    /** 한 사람의 친구 수 (홈에 번갈아 놀러 오는 자리라 많을 까닭이 없다. 임시값) */
    static final int MAX_FRIENDS = 30;
    /** 친구 한 명에게 하루에 덤으로 먹일 수 있는 수 (고기 · 알약 합쳐서. 서로 끝없이 살려 주지 않게) */
    static final int DAILY_TREATS = 5;

    private final FriendshipRepository friendships;
    private final UserRepository users;
    private final TamagotchiRepository pets;
    private final PlazaBlockRepository blocks;
    private final PetThumbs thumbs;
    private final FriendTreatRepository treats;
    private final Clock clock;
    private final FriendNoteRepository notes;

    /** 친구의 끄적이 (없거나 떠났으면 Friend.pet 이 null). starter: 스타팅이면 그 id (그림은 앱이 가진 것을 쓴다), image: 작은 그림(data URL) 또는 주소 */
    public record Pet(String name, String stage, String starter, String image, String facing) {}

    /** 친구가 내 끄적이에게 덤으로 먹였는데 내가 아직 못 본 것 */
    public record Gave(int meat, int pill) {}

    /** 친구가 나에게 남긴 한마디. fresh: 아직 안 봤다 */
    public record Note(String text, boolean fresh) {}

    /** code: 화면용 유저 코드(K7Q2-9XMA). 친구를 가리키는 값으로 쓴다. gave: 이 친구가 준 것(못 본 것만), left: 오늘 이 친구에게 더 줄 수 있는 수, note: 이 친구가 남긴 한마디(없으면 null) */
    public record Friend(String code, String nickname, Pet pet, Gave gave, int left, Note note) {}

    /** ok: 친구가 먹었다. left: 오늘 이 친구에게 더 줄 수 있는 수 */
    public record Treated(boolean ok, int left) {}

    /** fresh: 이번에 새로 맺었다 (이미 친구였으면 false — 같은 주소를 또 눌러도 된다) */
    public record Accepted(Friend friend, boolean fresh) {}

    /** 초대 주소에 실려 온 코드의 주인과 친구가 된다 */
    @Transactional
    public Accepted accept(User me, String rawCode) {
        String code = NicknameRules.normalizeCode(rawCode);
        User other = code == null ? null : users.findByUserCode(code).orElse(null);
        if (other == null) throw new CodedException("FRIEND_NOT_FOUND", "친구를 찾지 못했어요.");
        if (other.getId().equals(me.getId())) throw new CodedException("FRIEND_SELF", "내가 보낸 주소예요.");
        // 차단한 사이는 "없는 사람"으로 답한다 (차단했다는 것을 알리지 않는다)
        if (blocks.existsByUserIdAndBlockedUserId(me.getId(), other.getId()) || blocks.existsByUserIdAndBlockedUserId(other.getId(), me.getId())) {
            throw new CodedException("FRIEND_NOT_FOUND", "친구를 찾지 못했어요.");
        }
        boolean mine = friendships.existsByUserIdAndFriendUserId(me.getId(), other.getId());
        boolean theirs = friendships.existsByUserIdAndFriendUserId(other.getId(), me.getId());
        if (mine && theirs) return new Accepted(view(me, other), false);
        if (!mine && friendships.countByUserId(me.getId()) >= MAX_FRIENDS) throw new CodedException("FRIEND_FULL", "친구가 가득 찼어요.");
        if (!theirs && friendships.countByUserId(other.getId()) >= MAX_FRIENDS) throw new CodedException("FRIEND_FULL", "그 친구는 친구가 가득 찼어요.");
        try {
            if (!mine) friendships.saveAndFlush(new Friendship(me.getId(), other.getId()));
            if (!theirs) friendships.saveAndFlush(new Friendship(other.getId(), me.getId()));
        } catch (DataIntegrityViolationException e) {
            // 같은 주소를 두 번 빠르게 눌렀다: 이미 들어간 줄이다
            log.info("친구: 같은 요청이 겹침 - me={}, other={}", me.getId(), other.getId());
            return new Accepted(view(me, other), false);
        }
        log.info("친구: 맺음 - {} ↔ {}", me.getId(), other.getId());
        return new Accepted(view(me, other), true);
    }

    /** 내 친구들과 그 끄적이 (새로 맺은 순서). 차단한 사람은 뺀다 */
    @Transactional(readOnly = true)
    public List<Friend> list(User me) {
        LocalDate today = LocalDate.now(clock);
        Map<Long, Integer> givenToday = new HashMap<>();
        for (FriendTreat t : treats.findByGiverIdAndDay(me.getId(), today)) givenToday.merge(t.getReceiverId(), t.total(), Integer::sum);
        Map<Long, int[]> unseen = new HashMap<>();
        for (FriendTreat t : treats.findByReceiverIdAndSeenFalse(me.getId())) {
            int[] sum = unseen.computeIfAbsent(t.getGiverId(), k -> new int[2]);
            sum[0] += t.getMeats();
            sum[1] += t.getPills();
        }
        Map<Long, Note> said = new HashMap<>();
        for (FriendNote n : notes.findByToUserId(me.getId())) said.put(n.getFromUserId(), new Note(n.getText(), !n.isSeen()));
        List<Friend> out = new ArrayList<>();
        for (Friendship f : friendships.findByUserIdOrderByIdDesc(me.getId())) {
            Long id = f.getFriendUserId();
            if (blocks.existsByUserIdAndBlockedUserId(me.getId(), id)) continue;
            int[] got = unseen.getOrDefault(id, new int[2]);
            users.findById(id).ifPresent(u -> out.add(view(u, new Gave(got[0], got[1]), Math.max(0, DAILY_TREATS - givenToday.getOrDefault(id, 0)), said.get(id))));
        }
        return out;
    }

    /** 내 끄적이에게 먹일 때 놀러 온 친구의 끄적이도 덤으로 먹는다 (kind: meat · pill). 친구가 아니거나 오늘 줄 만큼 줬거나 친구가 받을 수 없으면 ok=false 로 조용히 답한다 */
    @Transactional
    public Treated treat(User me, String rawCode, String kind) {
        boolean meat = !"pill".equals(kind);
        String code = NicknameRules.normalizeCode(rawCode);
        User other = code == null ? null : users.findByUserCode(code).orElse(null);
        if (other == null || other.getId().equals(me.getId()) || !friendships.existsByUserIdAndFriendUserId(me.getId(), other.getId())) return new Treated(false, 0);
        LocalDate today = LocalDate.now(clock);
        FriendTreat row = treats.findByGiverIdAndReceiverIdAndDay(me.getId(), other.getId(), today).orElse(null);
        int given = row == null ? 0 : row.total();
        if (given >= DAILY_TREATS) return new Treated(false, 0);
        Tamagotchi pet = pets.findActiveByUserId(other.getId()).orElse(null);
        if (pet == null || !pet.receiveTreat(meat)) return new Treated(false, DAILY_TREATS - given);
        if (row == null) row = new FriendTreat(me.getId(), other.getId(), today);
        row.add(meat);
        treats.save(row);
        return new Treated(true, DAILY_TREATS - row.total());
    }

    /** 친구들이 준 것을 봤다 (다음부터 gave 가 0 으로 온다) */
    @Transactional
    public void seenTreats(User me) {
        for (FriendTreat t : treats.findByReceiverIdAndSeenFalse(me.getId())) t.markSeen();
    }

    /** 친구 끊기 (서로 끊긴다). 친구가 아니어도 조용히 지나간다 */
    @Transactional
    public void remove(User me, String rawCode) {
        String code = NicknameRules.normalizeCode(rawCode);
        User other = code == null ? null : users.findByUserCode(code).orElse(null);
        if (other == null) return;
        friendships.deleteByUserIdAndFriendUserId(me.getId(), other.getId());
        friendships.deleteByUserIdAndFriendUserId(other.getId(), me.getId());
        // 서로 남긴 한마디도 지운다 (끊은 사람의 말이 남아 있지 않게)
        notes.deleteByFromUserIdAndToUserId(me.getId(), other.getId());
        notes.deleteByFromUserIdAndToUserId(other.getId(), me.getId());
    }

    /** 방금 맺은(또는 다시 누른) 친구: 준 것 · 남은 횟수는 지금 읽는다 */
    private Friend view(User me, User u) {
        LocalDate today = LocalDate.now(clock);
        int given = treats.findByGiverIdAndReceiverIdAndDay(me.getId(), u.getId(), today).map(FriendTreat::total).orElse(0);
        Note note = notes.findByFromUserIdAndToUserId(u.getId(), me.getId()).map(n -> new Note(n.getText(), !n.isSeen())).orElse(null);
        return view(u, new Gave(0, 0), Math.max(0, DAILY_TREATS - given), note);
    }

    private Friend view(User u, Gave gave, int left, Note note) {
        Tamagotchi p = pets.findActiveByUserId(u.getId()).orElse(null);
        return new Friend(NicknameRules.formatCode(u.getUserCode()), u.getNickname(), p == null || p.isDead() ? null : petOf(p), gave, left, note);
    }

    private Pet petOf(Tamagotchi p) {
        EvolutionStage stage = p.getEvolutionStage() == null ? EvolutionStage.EGG : p.getEvolutionStage();
        String facing = switch (stage) {
            case ADULT -> p.getAdultFacing();
            case CHILD -> p.getChildFacing();
            default -> p.getBabyFacing();
        };
        // 알은 그림이 없다 (앱이 알 모양을 그린다). 스타팅도 그림이 없다 (앱이 가진 그림)
        String key = stage == EvolutionStage.EGG || p.isStarter() ? null : p.getCurrentImageKey();
        String image = null;
        if (key != null && !key.isBlank()) {
            try {
                image = thumbs.of(key).orElse(null);
            } catch (Exception e) {
                log.warn("친구: 작은 그림을 만들지 못함 - pet={}: {}", p.getId(), e.getMessage());
            }
            if (image == null) image = PetImageUrls.of(key);
        }
        return new Pet(p.getName(), stage.name(), p.isStarter() ? p.getStarterId() : null, image,
                "left".equals(facing) || "right".equals(facing) ? facing : null);
    }
}
