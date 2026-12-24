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

@Slf4j
@Service
@RequiredArgsConstructor
public class FriendService {
    static final int MAX_FRIENDS = 30;
    static final int DAILY_TREATS = 5;

    private final FriendshipRepository friendships;
    private final UserRepository users;
    private final TamagotchiRepository pets;
    private final PlazaBlockRepository blocks;
    private final PetThumbs thumbs;
    private final FriendTreatRepository treats;
    private final Clock clock;
    private final FriendNoteRepository notes;

    public record Pet(String name, String stage, String starter, String image, String facing) {}

    public record Gave(int meat, int pill) {}

    public record Note(String text, boolean fresh) {}

    public record Friend(String code, String nickname, Pet pet, Gave gave, int left, Note note) {}

    public record Treated(boolean ok, int left) {}

    public record Accepted(Friend friend, boolean fresh) {}

    @Transactional
    public Accepted accept(User me, String rawCode) {
        String code = NicknameRules.normalizeCode(rawCode);
        User other = code == null ? null : users.findByUserCode(code).orElse(null);
        if (other == null) throw new CodedException("FRIEND_NOT_FOUND", "친구를 찾지 못했어요.");
        if (other.getId().equals(me.getId())) throw new CodedException("FRIEND_SELF", "내가 보낸 주소예요.");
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
            log.info("친구: 같은 요청이 겹침 - me={}, other={}", me.getId(), other.getId());
            return new Accepted(view(me, other), false);
        }
        log.info("친구: 맺음 - {} ↔ {}", me.getId(), other.getId());
        return new Accepted(view(me, other), true);
    }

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

    @Transactional
    public void seenTreats(User me) {
        for (FriendTreat t : treats.findByReceiverIdAndSeenFalse(me.getId())) t.markSeen();
    }

    @Transactional
    public void remove(User me, String rawCode) {
        String code = NicknameRules.normalizeCode(rawCode);
        User other = code == null ? null : users.findByUserCode(code).orElse(null);
        if (other == null) return;
        friendships.deleteByUserIdAndFriendUserId(me.getId(), other.getId());
        friendships.deleteByUserIdAndFriendUserId(other.getId(), me.getId());
        notes.deleteByFromUserIdAndToUserId(me.getId(), other.getId());
        notes.deleteByFromUserIdAndToUserId(other.getId(), me.getId());
    }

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
