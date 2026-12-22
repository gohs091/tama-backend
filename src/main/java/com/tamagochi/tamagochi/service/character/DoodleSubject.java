package com.tamagochi.tamagochi.service.character;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record DoodleSubject(String subject, String kind, String parts, String subjectKo, String traits, String bodyPlan, String attach, String look) {

    public DoodleSubject(String subject, String kind, String parts, String subjectKo, String traits, String bodyPlan, String attach) {
        this(subject, kind, parts, subjectKo, traits, bodyPlan, attach, null);
    }

    public DoodleSubject(String subject, String kind, String parts, String subjectKo, String traits, String bodyPlan) {
        this(subject, kind, parts, subjectKo, traits, bodyPlan, null, null);
    }

    public DoodleSubject(String subject, String kind, String parts, String subjectKo) {
        this(subject, kind, parts, subjectKo, null, null, null, null);
    }

    public DoodleSubject(String subject, String kind, String parts) {
        this(subject, kind, parts, null, null, null, null, null);
    }

    public boolean isTool() {
        return "tool".equalsIgnoreCase(kind);
    }

    public String species() {
        if (isAbstract() || subjectKo == null || subjectKo.isBlank()) return null;
        return subjectKo.trim();
    }

    public boolean isAbstract() {
        return kind == null || kind.isBlank() || "abstract".equalsIgnoreCase(kind);
    }
}
