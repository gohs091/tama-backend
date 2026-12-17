package com.tamagochi.tamagochi.service.owndoodle;

import java.util.List;
import java.util.Map;

/** 나만의 끄적이: 앱에 돌려주는 모양과, 그리는 쪽에 넘기는 일감 */
public final class OwnDoodleViews {

    private OwnDoodleViews() {}

    /** 한 단계의 그림 주소 (없으면 null). facing: 옆모습이 바라보는 쪽 */
    public record Look(String side, String back, String thumb, String facing) {}

    /**
     * 그린 끄적이 한 마리. status: PAINTING(그리는 중) · READY(데려갈 수 있다) · FAILED(그리다 멈췄다).
     * looks: 낙서 · 스케치 · 완성작 (아직 자라지 않은 단계는 비어 있다). painted / total: 지금까지 그릴 것 가운데 그린 수(그리는 중의 진행). canRetry: 값 없이 다시 그릴 수 있다.
     * why: 그리다 멈춘 까닭 (FAILED 일 때만, 앞 120자. 2026-12-16: 운영에서 사진 알이 멈췄는데 까닭을 볼 길이 없었다 — 앱이 화면에 찍는다)
     */
    public record Item(String id, String status, String kind, String sketch, List<Look> looks, int painted, int total, boolean canRetry, String why) {}

    /** 고른 사진으로 끄적이를 만들 수 있나. ok 가 false 면 reject: person(사람이 주인공) · no_subject · many_subjects · unsafe. kind: 읽은 이름 (한글, 모르면 null) */
    public record PhotoCheck(boolean ok, String reject, String kind) {}

    /** 자랑하기 미리보기 그림의 주소 (공유 주소에 붙인다. 1200×630) */
    public record ShareCard(String url) {}

    /** 밑그림을 무엇으로 읽었나 (한글 이름. 못 알아보면 null) */
    public record Read(String kind) {}

    /** price: 붉은 잉크 값 (첫 한 마리면 0). open: 지금 살 수 있다(그릴 준비가 됐다). doodles: 내가 그린 끄적이들 (새것부터). locked: 예전 앱을 위해 남긴 칸, 늘 false (12/12 이야기 잠금을 뺐다) */
    public record Shelf(int price, boolean open, List<Item> doodles, boolean locked) {}

    /** 첫날 그린 알 속 아이의 밑그림 (sketch: 서버에 보낼 jpeg data URL · show: 화면에 보일 도트 png data URL · drawnAt: 마지막으로 그린 때, 한국 시각 ISO. 다음 날 아침부터 깨어난다) */
    public record Egg(String sketch, String show, String drawnAt) {}

    /**
     * 그릴 일감: 밑그림(sketchKey, 저장소가 꺼져 있으면 sketchData)과 아직 없는 그림 자리(missing).
     * have: 이미 그린 그림의 키 (다음 단계는 앞 단계의 그림을 보고 그린다). kind: 알아본 이름 (아직이면 null)
     */
    public record Job(String publicId, Long userId, String sketchKey, String sketchData, List<String> missing, Map<String, String> have, String kind, String faction, boolean photo) {
        public Job(String publicId, Long userId, String sketchKey, String sketchData, List<String> missing, Map<String, String> have, String kind, String faction) {
            this(publicId, userId, sketchKey, sketchData, missing, have, kind, faction, false);
        }
    }
}
