package com.tamagochi.tamagochi.domain.owndoodle;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 첫날 그린 알 속 아이의 밑그림 (2026-12-11 주인: 그림은 첫날, 알은 스타팅이 지키고, 사장을 이기면 깨어난다).
 * 한 사람에 하나. 값을 내기 전이라 그림은 만들지 않고 밑그림만 보관한다 (기기를 바꿔도 알이 남게).
 * 나만의 끄적이를 처음 사면(숨을 불어넣으면) 알이 깨어난 것이라 지운다.
 */
@Entity
@Table(name = "egg_sketch", uniqueConstraints = @UniqueConstraint(name = "uk_egg_sketch_user", columnNames = "user_id"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class EggSketch {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    /** 서버에 보낼 밑그림 (data URL, jpeg) */
    @Lob
    @Column(name = "sketch", nullable = false, columnDefinition = "LONGTEXT")   // 길이 없는 @Lob 은 MySQL 에서 tinytext(255바이트)가 된다 (12/16: 알 맡기기가 모두 실패했다)
    private String sketch;

    /** 화면에 보일 밑그림 (data URL, 도트 png) */
    @Lob
    @Column(name = "show_image", nullable = false, columnDefinition = "LONGTEXT")
    private String showImage;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    /** 사진으로 만든 알 (sketch 가 사진이다). 그린 알은 null */
    public static final String PHOTO = "photo";

    /** 어디서 온 알인가: null · "draw" 그렸다 / "photo" 사진을 골랐다 (2026-12-14) */
    @Column(name = "source", length = 10)
    private String source;

    public static EggSketch of(Long userId, String sketch, String showImage, LocalDateTime now) {
        return of(userId, sketch, showImage, null, now);
    }

    public static EggSketch of(Long userId, String sketch, String showImage, String source, LocalDateTime now) {
        EggSketch e = new EggSketch();
        e.userId = userId;
        e.keep(sketch, showImage, source, now);
        return e;
    }

    public void keep(String sketch, String showImage, LocalDateTime now) {
        keep(sketch, showImage, null, now);
    }

    public void keep(String sketch, String showImage, String source, LocalDateTime now) {
        this.sketch = sketch;
        this.showImage = showImage;
        this.source = PHOTO.equals(source) ? PHOTO : null;
        this.updatedAt = now;
    }

    public boolean isPhoto() {
        return PHOTO.equals(source);
    }
}
