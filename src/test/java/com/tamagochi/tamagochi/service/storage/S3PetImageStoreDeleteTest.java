package com.tamagochi.tamagochi.service.storage;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** 탈퇴할 때의 그림 지우기: 서버가 만든 공개 ID(0-9a-f 32자)의 폴더만 지운다 */
class S3PetImageStoreDeleteTest {

    @Test
    @DisplayName("공개 ID 가 0-9a-f 32자일 때만 지울 수 있다: 빈 값 · 짧은 값 · 경로가 섞인 값은 지우지 않는다")
    void safePublicId() {
        assertThat(S3PetImageStore.safePublicId("0123456789abcdef0123456789abcdef")).isTrue();
        assertThat(S3PetImageStore.safePublicId(null)).isFalse();
        assertThat(S3PetImageStore.safePublicId("")).isFalse();
        assertThat(S3PetImageStore.safePublicId("0123456789abcdef")).isFalse();
        assertThat(S3PetImageStore.safePublicId("0123456789ABCDEF0123456789ABCDEF")).isFalse();
        assertThat(S3PetImageStore.safePublicId("../../0123456789abcdef0123456789ab")).isFalse();
        assertThat(S3PetImageStore.safePublicId("0123456789abcdef0123456789abcdef/")).isFalse();
    }

    @Test
    @DisplayName("저장소가 꺼져 있으면 S3 를 부르지 않고 0 을 돌려준다")
    void disabledStoreDeletesNothing() {
        S3PetImageStore store = new S3PetImageStore(false, "bucket", "ap-northeast-2", "");
        assertThat(store.deleteAll(List.of("0123456789abcdef0123456789abcdef"))).isZero();
    }
}
