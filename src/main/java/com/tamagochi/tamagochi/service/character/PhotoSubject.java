package com.tamagochi.tamagochi.service.character;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * 사진에서 찾은 주인공 (2026-12-14 주인: "이미지를 받아서 추출", "아무 이미지에서 뽑는 쪽").
 * 손그림(DoodleSubject)과 달리 사진에는 배경 · 손 · 가구가 같이 찍혀 있어, 끄적이로 만들 하나를 먼저 고른다.
 * ok=false 면 reject 에 까닭: person(사람이 주인공) · no_subject(풍경 · 문서처럼 주인공이 없다) · many_subjects · unsafe.
 * living: 몸과 얼굴이 있는 생물로 다시 디자인한다(동물 · 인형 · 그려진 캐릭터) / false 면 물건 그 자체가 살아난다(자동차 · 컵 · 화분).
 * look: 다시 디자인할 사람에게 주는 한 줄 (무엇인지 · 몸 · 부위마다의 색과 무늬 · 소품 · 그 아이만의 것).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record PhotoSubject(boolean ok, String reject, String subject, String kind, Boolean living, String subjectKo, String look) {

    public boolean isLiving() {
        return living == null || living;
    }

    /** 끄적이로 만들 수 있다: 읽기가 괜찮다고 했고, 사람이 아니고, 그릴 말(subject · look)이 있다 */
    public boolean usable() {
        return ok && !"person".equalsIgnoreCase(kind) && subject != null && !subject.isBlank() && look != null && !look.isBlank();
    }

    /** 만들 수 없는 까닭 (만들 수 있으면 null) */
    public String rejectReason() {
        if (usable()) return null;
        if ("person".equalsIgnoreCase(kind)) return "person";
        return reject == null || reject.isBlank() ? "no_subject" : reject.trim().toLowerCase();
    }

    /** 앱에 보여 줄 이름 (모르면 null) */
    public String species() {
        return subjectKo == null || subjectKo.isBlank() ? null : subjectKo.trim();
    }
}
