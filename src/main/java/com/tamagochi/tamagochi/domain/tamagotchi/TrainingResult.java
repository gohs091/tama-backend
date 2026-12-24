package com.tamagochi.tamagochi.domain.tamagotchi;

import com.tamagochi.tamagochi.domain.promotion.PromotionOutcome;
import com.tamagochi.tamagochi.domain.spar.SparDrop;
import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class TrainingResult {
    private int clickCount;
    private int reward;
    private int evoGain;
    private int evoGauge;
    private boolean win;
    private int enemyTaps;
    private int expGain;
    private int winBonus;
    private int pendingExp;
    private int mightGain;
    private int wins;
    private int losses;
    private int level;
    private int exp;
    private int expToNext;
    private boolean inEvolutionZone;
    private PromotionOutcome promotion;
    private SparDrop drop;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private Integer cost;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private Integer lightLeft;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private Boolean rescued;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private Integer rescueLeft;
}