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

/**
 * 친구에게 한마디 남기기 (2026-12-17). 실시간 대화가 아니다: 남긴 말은 친구의 홈에 놀러 온 내 끄적이가 말풍선으로 하고 있고, 친구가 답을 남기면 내 홈의 친구 끄적이가 그 말을 한다.
 * 말은 광장 채팅과 같은 규칙으로 다듬고 거른다 (ChatRules: 30자 · 긴 숫자 가림 · 금칙어). 광장에서 말 못 함을 받은 사람은 여기서도 못 남긴다.
 * 남기면 친구에게 알림이 간다 (종류 friend-note. 콘솔 캠페인이 승인돼 push.kinds 에 적기 전까지는 가지 않는다. 하루 PUSH_DAILY 번까지, 보고 있는 사람 · 밤에는 안 간다).
 * 거절 코드: FRIEND_NOT_FOUND(친구가 아니다) · NOTE_EMPTY(남길 말이 없다) · NOTE_BANNED(보낼 수 없는 말) · NOTE_MUTED(말 못 함)
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FriendNoteService {

    static final String PUSH_KIND = "friend-note";
    /** 한 사람이 하루에 받는 한마디 알림 수 (임시값) */
    static final int PUSH_DAILY = 3;

    private final FriendNoteRepository notes;
    private final FriendshipRepository friendships;
    private final UserRepository users;
    private final TamagotchiRepository pets;
    private final PlazaModerationService moderation;
    private final PushService push;
    private final Clock clock;

    /** text: 다듬어져 남은 말 (앱은 이 말을 보여 준다) */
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

    /** 친구(code)가 남긴 한마디를 봤다 */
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

    /** 받는 사람에게 알린다. 알림은 덤이다: 못 보내도 한마디는 남는다 */
    private void notify(User me, User other, Instant now) {
        try {
            Tamagotchi theirs = pets.findActiveByUserId(other.getId()).orElse(null);
            if (theirs == null || theirs.isDead()) return;
            push.sendEvent(theirs, PUSH_KIND, me.getId() + ":" + now.toEpochMilli(), PUSH_DAILY, LocalDateTime.now(clock), whoSays(me));
        } catch (Exception e) {
            log.warn("한마디 알림: 실패 - from={}, to={}: {}", me.getId(), other.getId(), e.getMessage());
        }
    }

    /** 알림 글 "{{petName}} 한마디를 남겼어요" 에 들어갈 말: "지우네 나비가" (끄적이가 없으면 "지우님이") */
    String whoSays(User me) {
        Tamagotchi mine = pets.findActiveByUserId(me.getId()).orElse(null);
        String nickname = me.getNickname() == null || me.getNickname().isBlank() ? "친구" : me.getNickname();
        if (mine == null || mine.isDead() || mine.getName() == null || mine.getName().isBlank()) return nickname + "님이";
        return PushRules.withParticle(nickname + "네 " + mine.getName(), PushKind.Particle.SUBJECT);
    }
}
