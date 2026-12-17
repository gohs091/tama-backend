package com.tamagochi.tamagochi.service.friend;

import com.tamagochi.tamagochi.domain.friend.FriendNote;
import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.exception.CodedException;
import com.tamagochi.tamagochi.repository.friend.FriendNoteRepository;
import com.tamagochi.tamagochi.repository.friend.FriendshipRepository;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
import com.tamagochi.tamagochi.repository.user.UserRepository;
import com.tamagochi.tamagochi.service.plaza.PlazaModerationService;
import com.tamagochi.tamagochi.service.push.PushService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class FriendNoteServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-17T03:00:00Z");

    private final FriendNoteRepository notes = mock(FriendNoteRepository.class);
    private final FriendshipRepository friendships = mock(FriendshipRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final TamagotchiRepository pets = mock(TamagotchiRepository.class);
    private final PlazaModerationService moderation = mock(PlazaModerationService.class);
    private final PushService push = mock(PushService.class);
    private final FriendNoteService service = new FriendNoteService(notes, friendships, users, pets, moderation, push, Clock.fixed(NOW, ZoneId.of("Asia/Seoul")));

    private User user(long id, String code, String nickname) {
        User u = mock(User.class);
        when(u.getId()).thenReturn(id);
        when(u.getUserCode()).thenReturn(code);
        when(u.getNickname()).thenReturn(nickname);
        when(users.findByUserCode(code)).thenReturn(Optional.of(u));
        return u;
    }

    private Tamagotchi pet(long userId, String name) {
        Tamagotchi p = Tamagotchi.builder().name(name).evolutionStage(EvolutionStage.BABY).hunger(50).strength(50).build();
        when(pets.findActiveByUserId(userId)).thenReturn(Optional.of(p));
        return p;
    }

    @Test
    @DisplayName("친구에게 한마디를 남긴다: 다듬어서 적고, 받는 사람의 끄적이 앞으로 \"지우네 나비가\" 알림을 부탁한다. 다시 남기면 덮어쓰고 새 말이 된다")
    void leave() {
        User me = user(1, "AAAA2222", "지우"), other = user(2, "K7Q29XMA", "민");
        when(friendships.existsByUserIdAndFriendUserId(1L, 2L)).thenReturn(true);
        pet(1, "나비");
        Tamagotchi theirs = pet(2, "토토");

        assertThat(service.leave(me, "K7Q2-9XMA", "  뭐해?  ")).isEqualTo(new FriendNoteService.Left("뭐해?"));
        ArgumentCaptor<FriendNote> saved = ArgumentCaptor.forClass(FriendNote.class);
        verify(notes).save(saved.capture());
        assertThat(saved.getValue().getFromUserId()).isEqualTo(1L);
        assertThat(saved.getValue().getToUserId()).isEqualTo(2L);
        assertThat(saved.getValue().getText()).isEqualTo("뭐해?");
        assertThat(saved.getValue().isSeen()).isFalse();
        verify(push).sendEvent(eq(theirs), eq("friend-note"), eq("1:" + NOW.toEpochMilli()), eq(FriendNoteService.PUSH_DAILY), any(), eq("지우네 나비가"));

        // 받은 사람이 본 뒤에 다시 남기면 덮어쓰고, 다시 안 본 말이 된다
        FriendNote old = saved.getValue();
        old.markSeen();
        when(notes.findByFromUserIdAndToUserId(1L, 2L)).thenReturn(Optional.of(old));
        service.leave(me, "K7Q29XMA", "놀자!");
        assertThat(old.getText()).isEqualTo("놀자!");
        assertThat(old.isSeen()).isFalse();
        assertThat(other.getId()).isEqualTo(2L);
    }

    @Test
    @DisplayName("거절: 친구가 아니다 · 빈 말 · 금칙어 · 말 못 함. 알림을 못 보내도 한마디는 남는다")
    void rejects() {
        User me = user(1, "AAAA2222", "지우");
        user(2, "K7Q29XMA", "민");
        assertThatThrownBy(() -> service.leave(me, "K7Q29XMA", "뭐해?")).isInstanceOf(CodedException.class).hasFieldOrPropertyWithValue("code", "FRIEND_NOT_FOUND");
        assertThatThrownBy(() -> service.leave(me, "AAAA2222", "뭐해?")).isInstanceOf(CodedException.class).hasFieldOrPropertyWithValue("code", "FRIEND_NOT_FOUND");
        when(friendships.existsByUserIdAndFriendUserId(1L, 2L)).thenReturn(true);

        assertThatThrownBy(() -> service.leave(me, "K7Q29XMA", "   ")).isInstanceOf(CodedException.class).hasFieldOrPropertyWithValue("code", "NOTE_EMPTY");
        assertThatThrownBy(() -> service.leave(me, "K7Q29XMA", "씨발")).isInstanceOf(CodedException.class).hasFieldOrPropertyWithValue("code", "NOTE_BANNED");
        when(moderation.mutedUntil(1L)).thenReturn(NOW.toEpochMilli() + 60_000);
        assertThatThrownBy(() -> service.leave(me, "K7Q29XMA", "뭐해?")).isInstanceOf(CodedException.class).hasFieldOrPropertyWithValue("code", "NOTE_MUTED");
        verify(notes, never()).save(any());

        when(moderation.mutedUntil(1L)).thenReturn(0L);
        pet(2, "토토");
        when(push.sendEvent(any(), anyString(), anyString(), anyInt(), any(), anyString())).thenThrow(new IllegalStateException("알림 서버 터짐"));
        assertThat(service.leave(me, "K7Q29XMA", "뭐해?").text()).isEqualTo("뭐해?");
        verify(notes).save(any());
    }

    @Test
    @DisplayName("본 것으로 적는다 · 끄적이가 없으면 알림 글은 \"지우님이\"")
    void seenAndWho() {
        User me = user(1, "AAAA2222", "지우");
        user(2, "K7Q29XMA", "민");
        FriendNote toMe = new FriendNote(2L, 1L, "뭐해?", NOW);
        when(notes.findByFromUserIdAndToUserId(2L, 1L)).thenReturn(Optional.of(toMe));
        service.seen(me, "K7Q2-9XMA");
        assertThat(toMe.isSeen()).isTrue();
        service.seen(me, "틀린코드");   // 조용히 지나간다

        when(pets.findActiveByUserId(1L)).thenReturn(Optional.empty());
        assertThat(service.whoSays(me)).isEqualTo("지우님이");
    }
}
