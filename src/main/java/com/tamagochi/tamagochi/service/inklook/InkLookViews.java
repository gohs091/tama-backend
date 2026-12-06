package com.tamagochi.tamagochi.service.inklook;

import java.util.List;
import java.util.Map;

/** 잉크를 발라 진화한 모습을 앱 · 그리는 쪽과 주고받는 모양 */
public final class InkLookViews {

    private InkLookViews() {}

    /**
     * 모습 한 벌. status: PAINTING(그리는 중) · READY(입을 수 있다) · FAILED(그리다 멈췄다).
     * painted / total: 그린 그림 수(그리는 중의 진행). canRetry: 값 없이 다시 그릴 수 있다.
     * side · back · thumb: 그림 주소 (없으면 null). facing: 옆모습이 바라보는 쪽
     */
    public record Look(String id, String stage, String inkId, String status, int painted, int total, boolean canRetry,
                       String side, String back, String thumb, String facing) {}

    /**
     * 지금 끄적이가 잉크를 발라 자랄 수 있나.
     * price: 붉은 잉크 값. open: 지금 살 수 있다(그릴 준비가 됐다).
     * stage: 다음에 될 단계 (child · adult. 잉크를 바를 수 없는 끄적이 · 단계면 null). inkId: 넣어 둔 잉크 (없으면 null).
     * look: 그 잉크로 그 단계의 모습이 이미 있으면 그것 (READY 면 값 없이 다시 입는다). chosen: 다음 진화에 그 모습을 입기로 했다.
     * wearing: 지금 입고 있는 잉크 모습 (child · adult → 모습). 침공 화면이 뒷모습 · 큰 그림을 여기서 받는다
     */
    public record Offer(int price, boolean open, String stage, String inkId, Look look, boolean chosen, Map<String, Look> wearing) {}

    /**
     * 그릴 일감: 처음 그림(originRef) · 앞 단계의 옆모습(baseRef) · 아직 없는 그림 자리(missing) · 이미 그린 옆모습의 키(sideKey).
     * ref 는 저장소의 키, 또는 서버에 든 스타팅 그림이면 res:… (InkLook 의 설명)
     */
    public record Job(String publicId, String stage, String inkId, String originRef, String baseRef, String kind, String faction, List<String> missing, String sideKey) {}
}
