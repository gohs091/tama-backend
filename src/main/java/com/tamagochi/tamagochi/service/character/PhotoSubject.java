package com.tamagochi.tamagochi.service.character;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record PhotoSubject(boolean ok, String reject, String subject, String kind, Boolean living, String subjectKo, String look) {

    public boolean isLiving() {
        return living == null || living;
    }

    public boolean usable() {
        return ok && !"person".equalsIgnoreCase(kind) && subject != null && !subject.isBlank() && look != null && !look.isBlank();
    }

    public String rejectReason() {
        if (usable()) return null;
        if ("person".equalsIgnoreCase(kind)) return "person";
        return reject == null || reject.isBlank() ? "no_subject" : reject.trim().toLowerCase();
    }

    public String species() {
        return subjectKo == null || subjectKo.isBlank() ? null : subjectKo.trim();
    }
}
