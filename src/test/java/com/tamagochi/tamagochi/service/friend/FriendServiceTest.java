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
import com.tamagochi.tamagochi.service.storage.PetThumbs;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class FriendServiceTest {

    private final FriendshipRepository friendships = mock(FriendshipRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final TamagotchiRepository pets = mock(TamagotchiRepository.class);
    private final PlazaBlockRepository blocks = mock(PlazaBlockRepository.class);
    private final PetThumbs thumbs = mock(PetThumbs.class);
    private final FriendService service = new FriendService(friendships, users, pets, blocks, thumbs);

    private User user(long id, String code, String nickname) {
        User u = mock(User.class);
        when(u.getId()).thenReturn(id);
        when(u.getUserCode()).thenReturn(code);
        when(u.getNickname()).thenReturn(nickname);
        when(users.findByUserCode(code)).thenReturn(Optional.of(u));
        when(users.findById(id)).thenReturn(Optional.of(u));
        return u;
    }

    private void pet(long userId, Tamagotchi pet) {
        when(pets.findActiveByUserId(userId)).thenReturn(Optional.of(pet));
    }

    @Test
    @DisplayName("초대 주소의 코드로 서로 친구가 된다: 두 줄이 들어가고, 친구의 끄적이(낙서 단계도)가 함께 온다")
    void accept() {
        User me = user(1, "AAAA2222", "나"), jiu = user(2, "K7Q29XMA", "지우");
        Tamagotchi nabi = Tamagotchi.builder().name("나비").evolutionStage(EvolutionStage.BABY).babyImageKey("public/pets/n/baby.png").babyFacing("left").hunger(50).strength(50).build();
        ReflectionTestUtils.setField(nabi, "ownDoodleId", "own7");
        pet(2, nabi);
        when(thumbs.of("public/pets/n/baby.png")).thenReturn(Optional.of("data:image/png;base64,AAAA"));

        FriendService.Accepted a = service.accept(me, "k7q2-9xma");   // 사람이 옮겨 적은 꼴이어도 된다

        assertThat(a.fresh()).isTrue();
        assertThat(a.friend().code()).isEqualTo("K7Q2-9XMA");
        assertThat(a.friend().nickname()).isEqualTo("지우");
        assertThat(a.friend().pet()).isEqualTo(new FriendService.Pet("나비", "BABY", null, "data:image/png;base64,AAAA", "left"));
        verify(friendships, times(2)).saveAndFlush(any(Friendship.class));
    }

    @Test
    @DisplayName("이미 친구면 다시 넣지 않는다 · 스타팅은 그림 대신 id, 끄적이가 없으면 pet 이 비어 있다")
    void acceptAgainAndViews() {
        User me = user(1, "AAAA2222", "나"), jiu = user(2, "K7Q29XMA", "지우"), min = user(3, "BBBB3333", "민");
        when(friendships.existsByUserIdAndFriendUserId(1L, 2L)).thenReturn(true);
        when(friendships.existsByUserIdAndFriendUserId(2L, 1L)).thenReturn(true);
        pet(2, Tamagotchi.builder().name("토토").evolutionStage(EvolutionStage.BABY).starterId("rabbit").hunger(50).strength(50).build());
        when(pets.findActiveByUserId(3L)).thenReturn(Optional.empty());

        FriendService.Accepted a = service.accept(me, "K7Q29XMA");
        assertThat(a.fresh()).isFalse();
        assertThat(a.friend().pet()).isEqualTo(new FriendService.Pet("토토", "BABY", "rabbit", null, null));
        verify(friendships, never()).saveAndFlush(any());

        when(friendships.findByUserIdOrderByIdDesc(1L)).thenReturn(List.of(new Friendship(1L, 3L), new Friendship(1L, 2L)));
        List<FriendService.Friend> list = service.list(me);
        assertThat(list).extracting(FriendService.Friend::nickname).containsExactly("민", "지우");
        assertThat(list.get(0).pet()).isNull();
        assertThat(jiu.getId()).isEqualTo(2L);
        assertThat(min.getId()).isEqualTo(3L);
    }

    @Test
    @DisplayName("거절: 틀린 코드 · 내 코드 · 차단한 사이(없는 사람처럼) · 가득 참")
    void rejects() {
        User me = user(1, "AAAA2222", "나");
        user(2, "K7Q29XMA", "지우");
        assertThatThrownBy(() -> service.accept(me, "없는코드")).isInstanceOf(CodedException.class).hasFieldOrPropertyWithValue("code", "FRIEND_NOT_FOUND");
        assertThatThrownBy(() -> service.accept(me, null)).isInstanceOf(CodedException.class).hasFieldOrPropertyWithValue("code", "FRIEND_NOT_FOUND");
        assertThatThrownBy(() -> service.accept(me, "AAAA-2222")).isInstanceOf(CodedException.class).hasFieldOrPropertyWithValue("code", "FRIEND_SELF");

        when(blocks.existsByUserIdAndBlockedUserId(2L, 1L)).thenReturn(true);
        assertThatThrownBy(() -> service.accept(me, "K7Q29XMA")).isInstanceOf(CodedException.class).hasFieldOrPropertyWithValue("code", "FRIEND_NOT_FOUND");
        when(blocks.existsByUserIdAndBlockedUserId(2L, 1L)).thenReturn(false);

        when(friendships.countByUserId(1L)).thenReturn((long) FriendService.MAX_FRIENDS);
        assertThatThrownBy(() -> service.accept(me, "K7Q29XMA")).isInstanceOf(CodedException.class).hasFieldOrPropertyWithValue("code", "FRIEND_FULL");
        verify(friendships, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("끊으면 서로 끊긴다")
    void remove() {
        User me = user(1, "AAAA2222", "나");
        user(2, "K7Q29XMA", "지우");
        service.remove(me, "K7Q2-9XMA");
        verify(friendships).deleteByUserIdAndFriendUserId(1L, 2L);
        verify(friendships).deleteByUserIdAndFriendUserId(2L, 1L);
        service.remove(me, "틀린코드");   // 조용히 지나간다
    }
}
