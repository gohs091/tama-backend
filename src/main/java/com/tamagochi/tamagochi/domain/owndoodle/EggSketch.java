package com.tamagochi.tamagochi.domain.owndoodle;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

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

    @Lob
    @Column(name = "sketch", nullable = false, columnDefinition = "LONGTEXT")
    private String sketch;

    @Lob
    @Column(name = "show_image", nullable = false, columnDefinition = "LONGTEXT")
    private String showImage;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public static final String PHOTO = "photo";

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
