package com.tamagochi.tamagochi.service.user;

import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.service.storage.PetImageStore;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 탈퇴의 작은 규칙들: 유저 행이 묘비가 되는 꼴, 저장소가 꺼져 있을 때의 그림 지우기 */
class UserWithdrawalRulesTest {

    @Test
    @DisplayName("탈퇴하면 tossUserId 는 withdrawn_{번호}_{시각}, 닉네임은 '탈퇴한 사용자', 알림 동의는 꺼지고, 유저 코드는 남는다")
    void tombstone() {
        User u = User.builder().id(7L).tossUserId("toss_abc").nickname("무야호").userCode("K7Q29XMA").pushAgreed(true).build();
        LocalDateTime now = LocalDateTime.of(2026, 12, 7, 18, 0);

        u.withdraw(now);

        assertThat(u.isWithdrawn()).isTrue();
        assertThat(u.getWithdrawnAt()).isEqualTo(now);
        assertThat(u.getTossUserId()).matches("withdrawn_7_\\d+").doesNotContain("toss_abc");
        assertThat(u.getNickname()).isEqualTo(User.WITHDRAWN_NICKNAME);
        assertThat(u.isPushAgreed()).isFalse();
        assertThat(u.getUserCode()).isEqualTo("K7Q29XMA");
    }

    @Test
    @DisplayName("같은 유저가 다른 때 탈퇴한 것처럼 만들어도 tossUserId 가 겹치지 않는다 (유저 번호가 들어간다)")
    void tombstoneIsUniquePerUser() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 7, 18, 0);
        User a = User.builder().id(7L).tossUserId("toss_a").nickname("a").build();
        User b = User.builder().id(8L).tossUserId("toss_b").nickname("b").build();
        a.withdraw(now);
        b.withdraw(now);
        assertThat(a.getTossUserId()).isNotEqualTo(b.getTossUserId());
    }

    @Test
    @DisplayName("이미 탈퇴한 유저는 다시 탈퇴시킬 수 없다")
    void twice() {
        User u = User.builder().id(7L).tossUserId("toss_abc").nickname("무야호").build();
        u.withdraw(LocalDateTime.of(2026, 12, 7, 18, 0));
        assertThatThrownBy(() -> u.withdraw(LocalDateTime.of(2026, 12, 8, 18, 0))).isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("그림 저장소가 지우기를 따로 만들지 않았으면(꺼진 저장소 · 테스트용) 아무것도 지우지 않고 0 을 돌려준다")
    void defaultDeleteAllDoesNothing() {
        PetImageStore store = new PetImageStore() {
            @Override
            public boolean enabled() {
                return false;
            }

            @Override
            public String put(String publicId, String stage, com.tamagochi.tamagochi.service.storage.PetImage image) {
                throw new IllegalStateException("꺼져 있어요");
            }

            @Override
            public Optional<String> url(String key) {
                return Optional.empty();
            }
        };
        assertThat(store.deleteAll(List.of("0123456789abcdef0123456789abcdef"))).isZero();
    }
}
