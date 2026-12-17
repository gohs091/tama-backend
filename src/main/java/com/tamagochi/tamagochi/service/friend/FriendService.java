package com.tamagochi.tamagochi.service.friend;

import com.tamagochi.tamagochi.domain.friend.Friendship;
import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.exception.CodedException;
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

import java.util.ArrayList;
import java.util.List;

/**
 * 친구 (2026-12-17). 초대 주소(자랑하기 · 광장 · 배틀 초대)에 보낸 사람의 유저 코드가 실려 있고, 그 주소로 들어온 사람이 이 코드를 내면 둘이 친구가 된다.
 * 친구의 끄적이는 내 홈에 놀러 온다. 지인끼리의 자리라 낙서 단계의 그림도 그대로 보인다 (광장과 다르다: Tamagotchi.notYetShown 을 거치지 않는다 — 주인 결정).
 * 거절 코드: FRIEND_NOT_FOUND(코드가 틀렸다 · 차단한 사이) · FRIEND_SELF(내 주소다) · FRIEND_FULL(친구가 가득 찼다)
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FriendService {

    /** 한 사람의 친구 수 (홈에 번갈아 놀러 오는 자리라 많을 까닭이 없다. 임시값) */
    static final int MAX_FRIENDS = 30;

    private final FriendshipRepository friendships;
    private final UserRepository users;
    private final TamagotchiRepository pets;
    private final PlazaBlockRepository blocks;
    private final PetThumbs thumbs;

    /** 친구의 끄적이 (없거나 떠났으면 Friend.pet 이 null). starter: 스타팅이면 그 id (그림은 앱이 가진 것을 쓴다), image: 작은 그림(data URL) 또는 주소 */
    public record Pet(String name, String stage, String starter, String image, String facing) {}

    /** code: 화면용 유저 코드(K7Q2-9XMA). 친구를 가리키는 값으로 쓴다 */
    public record Friend(String code, String nickname, Pet pet) {}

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
        if (mine && theirs) return new Accepted(view(other), false);
        if (!mine && friendships.countByUserId(me.getId()) >= MAX_FRIENDS) throw new CodedException("FRIEND_FULL", "친구가 가득 찼어요.");
        if (!theirs && friendships.countByUserId(other.getId()) >= MAX_FRIENDS) throw new CodedException("FRIEND_FULL", "그 친구는 친구가 가득 찼어요.");
        try {
            if (!mine) friendships.saveAndFlush(new Friendship(me.getId(), other.getId()));
            if (!theirs) friendships.saveAndFlush(new Friendship(other.getId(), me.getId()));
        } catch (DataIntegrityViolationException e) {
            // 같은 주소를 두 번 빠르게 눌렀다: 이미 들어간 줄이다
            log.info("친구: 같은 요청이 겹침 - me={}, other={}", me.getId(), other.getId());
            return new Accepted(view(other), false);
        }
        log.info("친구: 맺음 - {} ↔ {}", me.getId(), other.getId());
        return new Accepted(view(other), true);
    }

    /** 내 친구들과 그 끄적이 (새로 맺은 순서). 차단한 사람은 뺀다 */
    @Transactional(readOnly = true)
    public List<Friend> list(User me) {
        List<Friend> out = new ArrayList<>();
        for (Friendship f : friendships.findByUserIdOrderByIdDesc(me.getId())) {
            if (blocks.existsByUserIdAndBlockedUserId(me.getId(), f.getFriendUserId())) continue;
            users.findById(f.getFriendUserId()).ifPresent(u -> out.add(view(u)));
        }
        return out;
    }

    /** 친구 끊기 (서로 끊긴다). 친구가 아니어도 조용히 지나간다 */
    @Transactional
    public void remove(User me, String rawCode) {
        String code = NicknameRules.normalizeCode(rawCode);
        User other = code == null ? null : users.findByUserCode(code).orElse(null);
        if (other == null) return;
        friendships.deleteByUserIdAndFriendUserId(me.getId(), other.getId());
        friendships.deleteByUserIdAndFriendUserId(other.getId(), me.getId());
    }

    private Friend view(User u) {
        Tamagotchi p = pets.findActiveByUserId(u.getId()).orElse(null);
        return new Friend(NicknameRules.formatCode(u.getUserCode()), u.getNickname(), p == null || p.isDead() ? null : petOf(p));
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
