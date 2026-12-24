package com.tamagochi.tamagochi.domain.character;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Entity
@Table(name = "doodle_origin")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DoodleOrigin {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "toss_user_id", nullable = false, unique = true)
    private String tossUserId;

    @Column(length = 200)
    private String subject;
    @Column(length = 40)
    private String kind;
    @Column(name = "subject_ko", length = 80)
    private String subjectKo;
    @Column(length = 600)
    private String parts;
    @Column(length = 600)
    private String traits;
    @Column(name = "body_plan", length = 40)
    private String bodyPlan;
    @Column(length = 20)
    private String attach;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    public DoodleOrigin(String tossUserId) {
        this.tossUserId = tossUserId;
    }

    public void update(String subject, String kind, String subjectKo, String parts, String traits, String bodyPlan) {
        update(subject, kind, subjectKo, parts, traits, bodyPlan, null);
    }

    public void update(String subject, String kind, String subjectKo, String parts, String traits, String bodyPlan, String attach) {
        this.subject = cut(subject, 200);
        this.kind = cut(kind, 40);
        this.subjectKo = cut(subjectKo, 80);
        this.parts = cut(parts, 600);
        this.traits = cut(traits, 600);
        this.bodyPlan = cut(bodyPlan, 40);
        this.attach = cut(attach, 20);
        this.updatedAt = LocalDateTime.now();
    }

    private static String cut(String s, int max) {
        if (s == null) return null;
        return s.length() <= max ? s : s.substring(0, max);
    }
}
