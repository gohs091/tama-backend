package com.tamagochi.tamagochi.service.friend;

import com.tamagochi.tamagochi.domain.friend.FriendNote;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.exception.CodedException;
import com.tamagochi.tamagochi.repository.friend.FriendNoteRepository;
import com.tamagochi.tamagochi.repository.friend.FriendshipRepository;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
import com.tamagochi.tamagochi.repository.user.UserRepository;
import com.tamagochi.tamagochi.service.plaza.ChatRules;
import com.tamagochi.tamagochi.service.plaza.PlazaModerationService;
import com.tamagochi.tamagochi.service.push.PushKind;
import com.tamagochi.tamagochi.service.push.PushRules;
import com.tamagochi.tamagochi.service.push.PushService;
import com.tamagochi.tamagochi.service.user.NicknameRules;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;

@Slf4j
@Service
@RequiredArgsConstructor
public class FriendNoteService {

    static final String PUSH_KIND = "friend-note";
    static final int PUSH_DAILY = 3;

    private final FriendNoteRepository notes;
    private final FriendshipRepository friendships;
    private final UserRepository users;
    private final TamagotchiRepository pets;
    private final PlazaModerationService moderation;
    private final PushService push;
    private final Clock clock;

    public record Left(String text) {}

    @Transactional
    public Left leave(User me, String rawCode, String raw) {
        User other = friendOf(me, rawCode);
        Instant now = Instant.now(clock);
        if (moderation.mutedUntil(me.getId()) > now.toEpochMilli()) throw new CodedException("NOTE_MUTED", "지금은 한마디를 남길 수 없어요.");
        String text = ChatRules.clean(raw);
        if (text == null) throw new CodedException("NOTE_EMPTY", "남길 말을 적어 주세요.");
        if (ChatRules.banned(text)) throw new CodedException("NOTE_BANNED", "보낼 수 없는 말이 들어 있어요.");

        FriendNote note = notes.findByFromUserIdAndToUserId(me.getId(), other.getId()).orElse(null);
        if (note == null) note = new FriendNote(me.getId(), other.getId(), text, now);
        else note.write(text, now);
        notes.save(note);
        notify(me, other, now);
        return new Left(text);
    }

    @Transactional
    public void seen(User me, String rawCode) {
        String code = NicknameRules.normalizeCode(rawCode);
        User other = code == null ? null : users.findByUserCode(code).orElse(null);
        if (other == null) return;
        notes.findByFromUserIdAndToUserId(other.getId(), me.getId()).ifPresent(FriendNote::markSeen);
    }

    private User friendOf(User me, String rawCode) {
        String code = NicknameRules.normalizeCode(rawCode);
        User other = code == null ? null : users.findByUserCode(code).orElse(null);
        if (other == null || other.getId().equals(me.getId()) || !friendships.existsByUserIdAndFriendUserId(me.getId(), other.getId())) {
            throw new CodedException("FRIEND_NOT_FOUND", "친구를 찾지 못했어요.");
        }
        return other;
    }

    private void notify(User me, User other, Instant now) {
        try {
            Tamagotchi theirs = pets.findActiveByUserId(other.getId()).orElse(null);
            if (theirs == null || theirs.isDead()) return;
            push.sendEvent(theirs, PUSH_KIND, me.getId() + ":" + now.toEpochMilli(), PUSH_DAILY, LocalDateTime.now(clock), whoSays(me));
        } catch (Exception e) {
            log.warn("한마디 알림: 실패 - from={}, to={}: {}", me.getId(), other.getId(), e.getMessage());
        }
    }

    String whoSays(User me) {
        Tamagotchi mine = pets.findActiveByUserId(me.getId()).orElse(null);
        String nickname = me.getNickname() == null || me.getNickname().isBlank() ? "친구" : me.getNickname();
        if (mine == null || mine.isDead() || mine.getName() == null || mine.getName().isBlank()) return nickname + "님이";
        return PushRules.withParticle(nickname + "네 " + mine.getName(), PushKind.Particle.SUBJECT);
    }
}
