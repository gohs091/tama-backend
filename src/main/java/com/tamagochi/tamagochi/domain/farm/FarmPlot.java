package com.tamagochi.tamagochi.domain.farm;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Embeddable
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class FarmPlot {

    @Column(name = "crop")
    private String crop;

    @Column(name = "grown", nullable = false)
    private long grown;

    @Column(name = "seq", nullable = false)
    private int seq;

    FarmPlot(String crop, long grown, int seq) {
        this.crop = crop;
        this.grown = grown;
        this.seq = seq;
    }

    static FarmPlot empty() {
        return new FarmPlot(null, 0, 0);
    }

    FarmPlot planted(String crop) {
        return new FarmPlot(crop, 0, seq + 1);
    }

    FarmPlot grownBy(long seconds, long max) {
        return new FarmPlot(crop, Math.min(max, grown + seconds), seq);
    }

    FarmPlot cleared() {
        return new FarmPlot(null, 0, seq);
    }

    FarmPlot full(long max) {
        return new FarmPlot(crop, max, seq);
    }
}
