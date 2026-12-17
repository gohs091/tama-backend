package com.tamagochi.tamagochi.controller.dto;

import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionRules;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import lombok.Builder;
import lombok.Getter;

import java.time.LocalDateTime;

@Getter
@Builder
public class TamagotchiResponse {
    private Long id;
    private String publicId;       // 밖으로 보이는 끄적이 ID (그림 경로 등). 새로 시작하면 바뀐다
    private String name;
    private String evolutionStage;
    private String faction;
    private int hunger;
    private int strength;
    private int poopCount;
    private boolean sleeping;
    private boolean sleepImageUnlocked; // 자는 모습 이미지 값을 냈다 (이후 단계는 무료)
    private java.util.List<String> sleepImageStages; // 자는 모습을 이미 만든 단계 (BABY | CHILD | ADULT)
    private java.util.List<String> sleepImageRedoStages; // 이미지를 잃어버렸을 때 무료로 한 번 다시 만들 수 있는 단계
    private boolean sleepy;         // 피곤한데 깨어 있다 (피로 70 이상)
    private int fatigue;            // 피로 0~100
    private Long wakeInSeconds;     // 자는 중이면 혼자 깨기까지 남은 초
    private int sleepyStartHour;    // 졸린 시간대 시작 시각(0~23시, KST). 여기서부터 8시간 졸리다
    private boolean bathing;       // 잉크통 충전 중 (돌보기·훈련 불가)
    private boolean adventuring;    // 끄적랜드 모험 중 (돌보기·훈련 불가)
    private boolean hatchFree;      // 알일 때: 이번 알은 붉은 잉크 없이 깨운다(첫 알이거나, 알이 된 지 freeHatchAfterHours 가 지났다). 알이 아니면 뜻이 없다
    private int hatchRedInk;        // 첫 알이 아닐 때 알을 깨우는 데 드는 붉은 잉크
    private String hatchFreeBy;     // 알일 때 무료인 까닭: FIRST_EGG(첫 알) | WAITED(알이 된 지 오래됐다). 붉은 잉크가 들거나 알이 아니면 null
    private LocalDateTime freeHatchAt;   // 붉은 잉크가 드는 알이 무료가 되는 때 (서버 시각, KST). 첫 알 · 알이 아님 · 알이 된 시각을 모르면 null
    private Long freeHatchInSeconds;     // freeHatchAt 까지 남은 초 (서버가 잰다. 이미 지났으면 0). freeHatchAt 이 null 이면 null
    private int freeHatchAfterHours;     // 알이 된 뒤 이 시간이 지나면 붉은 잉크 없이 깨운다 (안내 문구용)
    /** 삐져서 나간 끄적이를 달랜 날 수 (Tamagotchi.SOOTHE_DAYS 번이면 데려올 수 있다) · 마지막으로 달랜 날(yyyy-MM-dd, 없으면 null) */
    private int sootheCount;
    private String soothedOn;
    private boolean dead;           // 떠난 끄적이. 완성작 전(낙서·스케치)에만 새로 true가 된다. 완성작은 떠나지 않는다 (2026-11-17)
    private java.util.List<String> debuffs; // 지금 걸린 디버프 (모든 단계): HUNGRY(포만감 20 이하) | WEAK(파워 20 미만) | DIRTY(응가 5개 이상). 없거나 알·떠난 끄적이면 빈 목록
    private int feedCount;
    private int evoGauge;          // 업데이트 전 앱용: 진화 가능 구간까지의 진행도를 예전 게이지 칸 수로 바꾼 값
    private int evoGaugeMax;       // 0이면 진화할 수 없는 단계(알·완성작)
    private int pendingEvoGain;    // 업데이트 전 앱용: 받을 수 있는 경험치를 예전 게이지 칸 수로 바꾼 값
    private boolean evolutionReady; // 진화 가능 구간이고 컨디션 조건을 만족해 지금 진화할 수 있음
    private int level;
    private int exp;               // 지금 레벨에서 쌓은 경험치
    private int expToNext;         // 다음 레벨까지 필요한 경험치
    private int pendingExp;        // 마지막 훈련으로 받을 수 있는 경험치 (광고를 보면 받는다)
    private int evolutionLevel;    // 이 레벨부터 진화할 수 있다. 0이면 진화할 수 없는 단계(알·완성작)
    private boolean inEvolutionZone; // 진화 가능 구간: 그려 둔 후보로 언제든 진화할 수 있다
    private int evolutionEndLevel;   // 진화 가능 구간의 마지막 레벨. 이 레벨을 넘기면 저절로 진화한다(진화 잉크가 있을 때만. 모자라면 레벨이 여기서 멈춘다). 0이면 진화할 수 없는 단계
    private Integer evolveInk;       // 다음 진화(스케치 · 완성작)에 드는 검은 잉크. 다음 진화가 없으면(알 · 완성작) null
    private int weightDg;          // 무게 (dg)
    private int might;             // 위력
    private int wins;              // 스파링 승
    private int losses;            // 스파링 패
    private int battleWins;        // 만나서 배틀 승 (이번 단계)
    private int battleLosses;      // 만나서 배틀 패 (이번 단계)
    private int championTier;      // 지금 진화하면 받는 배틀 등급 (0 없음, 1 챔피언 +15, 2 그랜드 챔피언 +30)
    private boolean legendGlow;    // 전설 잉크로 진화한 적이 있다 → 앱이 금테 + 반짝이를 바른다
    private LocalDateTime lastFedAt;
    private String currentImageBase64; // S3로 옮기기 전 그림 (옮긴 뒤에는 null)
    private String currentImageUrl;    // S3에 올린 지금 단계 그림 주소 (CDN). 있으면 이것을 쓴다
    private boolean imageUploadEnabled; // 앱이 단계 그림을 서버(S3)에 올려도 되는지
    private com.tamagochi.tamagochi.domain.battle.BattleSkill skill; // 지금 단계 배틀 기술 (아직 없으면 null → 앱이 /skill로 정해 달라고 한다)
    private String sketchImageUrl;     // 유저가 그린 원본 그림 주소 (CDN). 폰 저장소가 지워졌을 때 되살린다
    private String starterId;          // 스타팅 끄적이면 그 id (rabbit · tiger · train …). 원본 그림이 없다: 앱이 가진 그림으로 채운다. 아니면 null
    private String ownDoodleId;        // 값을 내고 그린 나만의 끄적이를 데려온 것이면 그 id (보관함 /api/own-doodles 의 id). 아니면 null
    private String facing;             // 지금 단계 그림이 바라보는 쪽: left | right | front (모르면 null)
    private boolean goddessBlessing;   // 여신의 가호: 완성작이면 true (포만감이 시간으로 줄지 않는다)
    private String blessingName;       // 가호 이름 ("여신의 가호"). 가호가 없으면 null

    public static TamagotchiResponse from(Tamagotchi tamagotchi) {
        return from(tamagotchi, LocalDateTime.now());
    }

    /** 남은 초 (올림: 0 이면 정말 지났다). 지났으면 0 */
    private static long secondsUntil(LocalDateTime now, LocalDateTime at) {
        long ms = java.time.Duration.between(now, at).toMillis();
        return ms <= 0 ? 0 : (ms + 999) / 1000;
    }

    /** now: 서버 시각 (무료로 깨우기 판정 · 남은 초) */
    public static TamagotchiResponse from(Tamagotchi tamagotchi, LocalDateTime now) {
        LocalDateTime freeHatchAt = tamagotchi.freeHatchAt();
        boolean egg = tamagotchi.getEvolutionStage() == com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage.EGG;
        String hatchFreeBy = !egg ? null
                : tamagotchi.isStarter() ? "STARTER"
                : tamagotchi.hatchFree() ? "FIRST_EGG"
                : tamagotchi.hatchFreeByWait(now) ? "WAITED"
                : null;
        return TamagotchiResponse.builder()
                .id(tamagotchi.getId())
                .publicId(tamagotchi.getPublicId())
                .name(tamagotchi.getName())
                .evolutionStage(tamagotchi.getEvolutionStage().name())
                .faction(tamagotchi.getFaction())
                .hunger(tamagotchi.getHunger())
                .strength(tamagotchi.getStrength())
                .poopCount(tamagotchi.getPoopCount())
                .sleeping(tamagotchi.isSleeping())
                .sleepImageUnlocked(tamagotchi.isSleepImageUnlocked())
                .sleepImageStages(tamagotchi.sleepImageStages())
                .sleepImageRedoStages(tamagotchi.sleepImageRedoStages())
                .sleepy(tamagotchi.isSleepy(LocalDateTime.now()))
                .fatigue((int) Math.round(tamagotchi.fatigue()))
                .wakeInSeconds(tamagotchi.wakeAt() == null ? null : Math.max(0, java.time.Duration.between(LocalDateTime.now(), tamagotchi.wakeAt()).toSeconds()))
                .sleepyStartHour(tamagotchi.sleepyStartHour())
                .bathing(tamagotchi.isBathing())
                .adventuring(tamagotchi.isAdventuring())
                .hatchFree(tamagotchi.hatchFree(now))
                .hatchRedInk(Tamagotchi.HATCH_RED_INK)
                .hatchFreeBy(hatchFreeBy)
                .freeHatchAt(freeHatchAt)
                .freeHatchInSeconds(freeHatchAt == null ? null : secondsUntil(now, freeHatchAt))
                .freeHatchAfterHours((int) Tamagotchi.freeHatchAfter().toHours())
                .dead(tamagotchi.isDead())
                .sootheCount(tamagotchi.soothes())
                .soothedOn(tamagotchi.getSoothedOn() == null ? null : tamagotchi.getSoothedOn().toString())
                .debuffs(tamagotchi.debuffs().stream().map(Enum::name).toList())
                .feedCount(tamagotchi.getFeedCount())
                .evoGauge(tamagotchi.legacyEvoGauge())
                .evoGaugeMax(EvolutionRules.gaugeMax(tamagotchi.getEvolutionStage()))
                .pendingEvoGain(tamagotchi.legacyPendingEvoGain())
                .evolutionReady(tamagotchi.isEvolutionReady())
                .level(tamagotchi.level())
                .exp(tamagotchi.exp())
                .expToNext(tamagotchi.expToNext())
                .pendingExp(tamagotchi.pendingExp())
                .evolutionLevel(tamagotchi.evolutionLevel())
                .inEvolutionZone(tamagotchi.isInEvolutionZone())
                .evolutionEndLevel(tamagotchi.evolutionEndLevel())
                .evolveInk(evolveInk(tamagotchi))
                .weightDg(tamagotchi.weightDg())
                .might(tamagotchi.might())
                .wins(tamagotchi.wins())
                .losses(tamagotchi.losses())
                .battleWins(tamagotchi.battleWins())
                .battleLosses(tamagotchi.battleLosses())
                .championTier(tamagotchi.championTier())
                .legendGlow(tamagotchi.legendGlow())
                .lastFedAt(tamagotchi.getLastFedAt())
                .currentImageBase64(tamagotchi.getCurrentImageBase64())
                .currentImageUrl(com.tamagochi.tamagochi.service.storage.PetImageUrls.of(tamagotchi.getCurrentImageKey()))
                .imageUploadEnabled(com.tamagochi.tamagochi.service.storage.PetImageUrls.uploadEnabled())
                .skill(com.tamagochi.tamagochi.service.battle.BattleSkillService.current(tamagotchi).orElse(null))
                .sketchImageUrl(com.tamagochi.tamagochi.service.storage.PetImageUrls.of(tamagotchi.getSketchImageKey()))
                .starterId(tamagotchi.getStarterId())
                .ownDoodleId(tamagotchi.getOwnDoodleId())
                .facing(tamagotchi.getCurrentFacing())
                .goddessBlessing(tamagotchi.hasGoddessBlessing())
                .blessingName(tamagotchi.hasGoddessBlessing() ? Tamagotchi.GODDESS_BLESSING_NAME : null)
                .build();
    }

    /** 다음 진화에 드는 검은 잉크 (스케치 · 완성작으로 갈 때만. 아니면 null) */
    private static Integer evolveInk(Tamagotchi t) {
        var next = EvolutionRules.next(t.getEvolutionStage());
        boolean grows = next == com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage.CHILD || next == com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage.ADULT;
        return grows ? t.evolveInk(next) : null;   // 되사 온 아이는 닿았던 단계까지 싸다
    }
}
