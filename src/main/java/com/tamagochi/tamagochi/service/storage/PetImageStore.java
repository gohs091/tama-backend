package com.tamagochi.tamagochi.service.storage;

import java.util.Optional;

/**
 * 끄적이 그림 저장소. 켜져 있으면(S3) 그림을 올리고 키를 돌려준다. 꺼져 있으면(로컬·테스트) 아무것도 하지 않고,
 * 그림은 예전처럼 DB에 남는다.
 */
public interface PetImageStore {

    boolean enabled();

    /**
     * 그림을 올리고 S3 키를 돌려준다. 키: public/pets/{publicId}/{stage}.  (stage: baby·child·adult, 유저가 그린 원본은 sketch) {내용 해시 8자}.{png|jpg}
     * 같은 그림은 같은 키라서 다시 올려도 덮어쓰기만 된다. 그림이 바뀌면 키도 바뀌어 CDN 캐시를 지울 필요가 없다.
     */
    String put(String publicId, String stage, PetImage image);

    /** 키 → 앱이 쓰는 주소 (CDN 주소 + 키). 키가 없으면 빈 값 */
    Optional<String> url(String key);

    /**
     * 이 publicId 들의 그림(public/pets/{publicId}/ 아래 모두)을 지운다. 탈퇴할 때 쓴다.
     * 지운 파일 수를 돌려준다. 꺼져 있으면 0. 지우다 실패하면 던지지 않고 로그만 남긴다(탈퇴는 이미 끝났다).
     */
    default int deleteAll(java.util.Collection<String> publicIds) {
        return 0;
    }
}
