package com.tamagochi.tamagochi.controller.tamagotchi;

import com.tamagochi.tamagochi.controller.dto.*;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.domain.tamagotchi.TrainingResult;
import com.tamagochi.tamagochi.domain.tamagotchi.TrainingSession;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.service.auth.UserIdentity;
import com.tamagochi.tamagochi.service.tamagotchi.EvolutionGaugeClaimService;
import com.tamagochi.tamagochi.service.tamagotchi.RedrawService;
import com.tamagochi.tamagochi.service.promotion.EvolutionPromotionService;
import lombok.extern.slf4j.Slf4j;
import com.tamagochi.tamagochi.service.tamagotchi.TamagotchiService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/tamagotchi")
@RequiredArgsConstructor
@Slf4j
public class TamagotchiController {

    private final TamagotchiService tamagotchiService;
    private final com.tamagochi.tamagochi.service.push.PushService pushService;
    private final EvolutionGaugeClaimService evolutionGaugeClaimService;
    private final UserIdentity userIdentity;
    private final RedrawService redrawService;
    private final EvolutionPromotionService evolutionPromotionService;
    private final com.tamagochi.tamagochi.service.storage.PetImageService petImageService;
    private final com.tamagochi.tamagochi.service.battle.BattleSkillService battleSkillService;
    private final com.tamagochi.tamagochi.service.quest.StarterQuestService starterQuestService;
    private final com.tamagochi.tamagochi.service.usage.UsageRecorder usageRecorder;

    /** 진화 달성 보상(스케치 10원·완성작 50원). 보상 기록이 실패해도 진화 응답은 그대로 돌려준다 */
    private void rewardEvolution(User user, Tamagotchi tamagotchi) {
        // 첫걸음 퀘스트 "진화시키기" (직접 고른 진화·구간 끝 자동 진화 모두 여기를 지난다)
        starterQuestService.markDone(user, com.tamagochi.tamagochi.domain.quest.StarterQuest.EVOLVE);
        try {
            evolutionPromotionService.onEvolved(user, tamagotchi.getEvolutionStage());
        } catch (Exception e) {
            log.warn("진화 달성 보상 기록 실패 - userId: {}", user.getId(), e);
        }
    }

    /** 삐져서 나간 끄적이를 오늘 달랜다 (하루 한 번). 답의 sootheCount · soothedOn 으로 얼마나 달랬는지 안다 */
    @PostMapping("/soothe")
    public ResponseEntity<?> soothe(@RequestBody CreateTamagotchiRequest request) {
        User user = userIdentity.resolve(request.getTossUserId());
        return ResponseEntity.ok(TamagotchiResponse.from(tamagotchiService.soothe(user)));
    }

    /** 삐진 끄적이를 데려온다 (via=ad: 광고를 보고 바로. 아니면 사흘 달랬어야 한다). 거절: NOT_SULKING · NOT_SOOTHED */
    @PostMapping("/come-back")
    public ResponseEntity<?> comeBack(@RequestBody CreateTamagotchiRequest request, @RequestParam(name = "via", required = false) String via) {
        User user = userIdentity.resolve(request.getTossUserId());
        return ResponseEntity.ok(TamagotchiResponse.from(tamagotchiService.comeBack(user, "ad".equals(via))));
    }

    @PostMapping("/reset")
    public ResponseEntity<?> reset(@RequestBody CreateTamagotchiRequest request) {
        User user = userIdentity.resolve(request.getTossUserId());
        Tamagotchi tamagotchi = tamagotchiService.reset(user);
        return ResponseEntity.ok(TamagotchiResponse.from(tamagotchi));
    }

    /** 오늘 남은 다시 그리기 횟수 */
    /** 진화 후보 다시 그리기 남은 횟수 */
    @GetMapping("/candidate-redraw/{tossUserId}")
    public ResponseEntity<?> candidateRedrawStatus(@PathVariable String tossUserId) {
        return ResponseEntity.ok(redrawService.candidateStatus(userIdentity.resolve(tossUserId)));
    }

    /** 진화 후보 다시 그리기 한 번 쓰기 (쓴 뒤 앱이 새 후보를 그린다) */
    @PostMapping("/candidate-redraw")
    public ResponseEntity<?> candidateRedraw(@RequestBody EvolveRequest request) {
        return ResponseEntity.ok(redrawService.candidateRedraw(userIdentity.resolve(request.getTossUserId())));
    }

    @GetMapping("/redraw/{tossUserId}")
    public ResponseEntity<?> redrawStatus(@PathVariable String tossUserId) {
        return ResponseEntity.ok(redrawService.status(userIdentity.resolve(tossUserId)));
    }

    /** 갓 태어난 끄적이가 마음에 안 들면 알로 되돌린다 (하루 2번). 응답은 남은 횟수 */
    @PostMapping("/redraw")
    public ResponseEntity<?> redraw(@RequestBody EvolveRequest request) {
        return ResponseEntity.ok(redrawService.redraw(userIdentity.resolve(request.getTossUserId())));
    }

    @PostMapping("/create")
    public ResponseEntity<?> create(@RequestBody CreateTamagotchiRequest request) {
        User user = userIdentity.resolve(request.getTossUserId());

        Tamagotchi tamagotchi = tamagotchiService.create(user, request.getName(), request.getFaction());
        return ResponseEntity.ok(TamagotchiResponse.from(tamagotchi));
    }

    @lombok.Getter
    @lombok.NoArgsConstructor
    public static class StarterRequest {
        private String tossUserId;
        private String starterId;
    }

    /** 지금 알을 스타팅 끄적이로 정하고 바로 깨운다 (그리기 대신 만난 아이: 알을 두드리지 않는다). 알일 때만 된다. 응답의 starterId 로 앱이 그림을 채운다 */
    @PostMapping("/starter")
    public ResponseEntity<?> starter(@RequestBody StarterRequest request) {
        User user = userIdentity.resolve(request.getTossUserId());
        return ResponseEntity.ok(TamagotchiResponse.from(tamagotchiService.adoptStarter(user, request.getStarterId())));
    }

    @lombok.Getter
    @lombok.NoArgsConstructor
    public static class RenameRequest {
        private String tossUserId;
        private String name;
    }

    /** 지금 키우는 끄적이 이름 짓기·바꾸기 (1~10글자, 다른 끄적이와 같아도 된다) */
    @PostMapping("/name")
    public ResponseEntity<?> rename(@RequestBody RenameRequest request) {
        User user = userIdentity.resolve(request.getTossUserId());
        return ResponseEntity.ok(TamagotchiResponse.from(tamagotchiService.rename(user, request.getName())));
    }

    @PostMapping("/image")
    public ResponseEntity<?> saveImage(@RequestBody SaveImageRequest request) {
        User user = userIdentity.resolve(request.getTossUserId());
        petImageService.saveImage(user, request.getStage(), request.getImageBase64());
        return ResponseEntity.ok().build();
    }

    @lombok.Getter
    @lombok.NoArgsConstructor
    static class FacingRequest {
        private String tossUserId;
        /** 폰이 알고 있는 방향 (left | right | front). 모르면 비운다 */
        private String facing;
        /** 폰이 방향을 모를 때 분석할 지금 단계 그림 (없으면 서버에 저장된 그림으로 분석한다) */
        private String imageBase64;
    }

    /** 지금 단계 그림이 바라보는 쪽이 서버에 없으면 채운다 (폰이 아는 값, 없으면 그림 분석). 이미 있으면 그대로 돌려준다 */
    @PostMapping("/facing")
    public ResponseEntity<?> fillFacing(@RequestBody FacingRequest request) {
        User user = userIdentity.resolve(request.getTossUserId());
        return ResponseEntity.ok(TamagotchiResponse.from(petImageService.fillFacing(user, request.getFacing(), request.getImageBase64())));
    }

    @PostMapping("/hatch")
    public ResponseEntity<?> hatch(@RequestBody com.tamagochi.tamagochi.controller.dto.HatchRequest request) {
        User user = userIdentity.resolve(request.getTossUserId());

        tamagotchiService.hatch(user, request.getIdempotencyKey(), Boolean.TRUE.equals(request.getRedInk()));
        Tamagotchi tamagotchi = tamagotchiService.getByUserId(user.getId());
        return ResponseEntity.ok(TamagotchiResponse.from(tamagotchi));
    }

    @PostMapping("/evolve")
    public ResponseEntity<?> evolve(@RequestBody EvolveRequest request) {
        User user = userIdentity.resolve(request.getTossUserId());

        Tamagotchi tamagotchi = tamagotchiService.evolve(user);
        rewardEvolution(user, tamagotchi);
        return ResponseEntity.ok(TamagotchiResponse.from(tamagotchi));
    }

    /** 광고를 본 뒤, 마지막 훈련으로 받을 수 있게 된 진화 게이지를 받는다 (광고 1번 = 훈련 1번의 게이지) */
    @PostMapping("/evo-gauge/claim")
    public ResponseEntity<?> claimEvoGauge(@RequestBody EvolveRequest request) {
        User user = userIdentity.resolve(request.getTossUserId());
        com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage before = tamagotchiService.getByUserId(user.getId()).getEvolutionStage();
        Tamagotchi after = evolutionGaugeClaimService.claim(user);
        if (after.getEvolutionStage() != before) rewardEvolution(user, after); // 구간 끝을 넘겨 저절로 진화했을 때도 진화 보상
        return ResponseEntity.ok(TamagotchiResponse.from(after));
    }

    @PostMapping("/feed")
    public ResponseEntity<?> feed(@RequestBody FeedRequest request) {
        User user = userIdentity.resolve(request.getTossUserId());

        tamagotchiService.feed(user, request.getIdempotencyKey());
        Tamagotchi tamagotchi = tamagotchiService.getByUserId(user.getId());
        return ResponseEntity.ok(TamagotchiResponse.from(tamagotchi));
    }

    /**
     * 앱이 폰 저장소가 지워진 걸 발견했는데 서버에도 원본 그림이 없어 되살릴 수 없을 때 부른다.
     * 앱은 문의를 안내하고, 운영자는 이 로그를 유저 코드로 찾아 확인한다.
     */
    @PostMapping("/local-missing")
    public ResponseEntity<?> localMissing(@RequestBody EvolveRequest request) {
        User user = userIdentity.resolve(request.getTossUserId());
        Tamagotchi t = tamagotchiService.getByUserId(user.getId());
        log.warn("끄적이 폰 정보 없음(문의 대기) - userCode={}, user={}, pet={}, stage={}, level={}, dead={}, imageKeys(baby/child/adult/sketch)={}/{}/{}/{}",
                user.getUserCode(), user.getId(), t.getPublicId(), t.getEvolutionStage(), t.level(), t.isDead(),
                t.getBabyImageKey() != null, t.getChildImageKey() != null, t.getAdultImageKey() != null, t.getSketchImageKey() != null);
        return ResponseEntity.ok().build();
    }

    /**
     * 원본 그림을 data URL로 돌려준다. CDN에 CORS가 없어 앱이 직접 받아 데이터로 쓸 수 없으므로 서버가 대신 받는다.
     * 폰 저장소가 지워진 앱이 원본을 되살려 다음 진화에 쓴다. 원본이 없으면 404
     */
    @GetMapping("/sketch/{tossUserId}")
    public ResponseEntity<?> sketch(@PathVariable String tossUserId) {
        User user = userIdentity.resolve(tossUserId);
        Tamagotchi t = tamagotchiService.getByUserId(user.getId());
        String url = com.tamagochi.tamagochi.service.storage.PetImageUrls.of(t.getSketchImageKey());
        if (url == null) return ResponseEntity.notFound().build();
        try {
            java.net.http.HttpResponse<byte[]> res = SKETCH_HTTP.send(
                    java.net.http.HttpRequest.newBuilder(java.net.URI.create(url)).timeout(java.time.Duration.ofSeconds(10)).build(),
                    java.net.http.HttpResponse.BodyHandlers.ofByteArray());
            if (res.statusCode() != 200) {
                log.warn("원본 그림을 받지 못했어요 - user={}, status={}", user.getId(), res.statusCode());
                return ResponseEntity.status(502).build();
            }
            String type = url.endsWith(".png") ? "image/png" : "image/jpeg";
            return ResponseEntity.ok(java.util.Map.of("imageBase64",
                    "data:" + type + ";base64," + java.util.Base64.getEncoder().encodeToString(res.body())));
        } catch (Exception e) {
            log.warn("원본 그림을 받지 못했어요 - user={}", user.getId(), e);
            return ResponseEntity.status(502).build();
        }
    }

    /**
     * 지금 단계 그림을 data URL로 돌려준다 (원본 그림과 같은 이유: CDN에 CORS가 없어 앱이 직접 받으면 주소로만 쓸 수 있다).
     * 폰 저장소가 지워진 앱이 이 그림으로 되살린다. 예전에 S3에 올라간 낙서 그림은 구멍을 채우기 전 그림이라 여기서 채워서 준다
     * (스케치·완성작은 몸 안 틈이 진짜 배경일 수 있어 그대로 준다). 그림이 없으면 404
     */
    @GetMapping("/stage-image/{tossUserId}")
    public ResponseEntity<?> stageImage(@PathVariable String tossUserId) {
        User user = userIdentity.resolve(tossUserId);
        Tamagotchi t = tamagotchiService.getByUserId(user.getId());
        String url = com.tamagochi.tamagochi.service.storage.PetImageUrls.of(t.getCurrentImageKey());
        if (url == null) return ResponseEntity.notFound().build();
        try {
            java.net.http.HttpResponse<byte[]> res = SKETCH_HTTP.send(
                    java.net.http.HttpRequest.newBuilder(java.net.URI.create(url)).timeout(java.time.Duration.ofSeconds(10)).build(),
                    java.net.http.HttpResponse.BodyHandlers.ofByteArray());
            if (res.statusCode() != 200) {
                log.warn("단계 그림을 받지 못했어요 - user={}, status={}", user.getId(), res.statusCode());
                return ResponseEntity.status(502).build();
            }
            boolean png = url.endsWith(".png");
            boolean baby = t.getEvolutionStage() == com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage.EGG
                    || t.getEvolutionStage() == com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage.BABY;
            byte[] body = png && baby ? com.tamagochi.tamagochi.service.character.SpriteHoles.fillWhite(res.body()) : res.body();
            return ResponseEntity.ok(java.util.Map.of("imageBase64",
                    "data:" + (png ? "image/png" : "image/jpeg") + ";base64," + java.util.Base64.getEncoder().encodeToString(body)));
        } catch (Exception e) {
            log.warn("단계 그림을 받지 못했어요 - user={}", user.getId(), e);
            return ResponseEntity.status(502).build();
        }
    }

    private static final java.net.http.HttpClient SKETCH_HTTP = java.net.http.HttpClient.newBuilder()
            .connectTimeout(java.time.Duration.ofSeconds(5)).build();

    /**
     * 지금 단계 배틀 기술. 없으면 그림을 보고 정해 저장한다(단계마다 한 번). 알이거나 정하지 못하면 204 (앱은 기본 기술로 연출)
     */
    @PostMapping("/skill")
    public ResponseEntity<?> skill(@RequestBody SkillRequest request) {
        User user = userIdentity.resolve(request.getTossUserId());
        Tamagotchi t = tamagotchiService.getByUserId(user.getId());
        return battleSkillService.ensure(t.getId(), request.getImageBase64())
                .<ResponseEntity<?>>map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @GetMapping("/{tossUserId}")
    public ResponseEntity<?> get(@PathVariable String tossUserId) {
        User user = userIdentity.resolve(tossUserId);
        pushService.seen(user.getId());   // 지금 앱을 보고 있다: 알림을 보내지 않는다
        usageRecorder.visited(user.getId());   // 일별 접속 기록 (하루에 한 줄). 실패해도 조회는 그대로다

        Tamagotchi tamagotchi = tamagotchiService.getByUserId(user.getId());
        return ResponseEntity.ok(TamagotchiResponse.from(tamagotchi));
    }
    @PostMapping("/sleep")
    public ResponseEntity<?> sleep(@RequestBody SleepRequest request) {
        User user = userIdentity.resolve(request.getTossUserId());

        tamagotchiService.sleep(user);
        return ResponseEntity.ok(TamagotchiResponse.from(tamagotchiService.getByUserId(user.getId())));
    }

    @PostMapping("/wakeup")
    public ResponseEntity<?> wakeUp(@RequestBody SleepRequest request) {
        User user = userIdentity.resolve(request.getTossUserId());

        tamagotchiService.wakeUp(user);
        return ResponseEntity.ok(TamagotchiResponse.from(tamagotchiService.getByUserId(user.getId())));
    }

    @PostMapping("/clean")
    public ResponseEntity<?> clean(@RequestBody CleanRequest request) {
        User user = userIdentity.resolve(request.getTossUserId());

        tamagotchiService.clean(user, request.getIdempotencyKey());
        Tamagotchi tamagotchi = tamagotchiService.getByUserId(user.getId());
        return ResponseEntity.ok(TamagotchiResponse.from(tamagotchi));
    }

    @PostMapping("/training/start")
    public ResponseEntity<?> trainingStart(@RequestBody TrainingStartRequest request) {
        User user = userIdentity.resolve(request.getTossUserId());
        TrainingSession session = tamagotchiService.startTraining(user, request.getRematchSessionId());
        return ResponseEntity.ok(TrainingStartResponse.of(session));
    }

    @PostMapping("/training")
    public ResponseEntity<?> training(@RequestBody TrainingRequest request) {
        User user = userIdentity.resolve(request.getTossUserId());

        com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage before = tamagotchiService.getByUserId(user.getId()).getEvolutionStage();
        TrainingResult result = tamagotchiService.training(
                user,
                request.getSessionId(),
                request.getClickCount(),
                request.getIdempotencyKey()
        );
        Tamagotchi after = tamagotchiService.getByUserId(user.getId());
        if (after.getEvolutionStage() != before) rewardEvolution(user, after); // 구간 끝을 넘겨 저절로 진화했을 때도 진화 보상
        return ResponseEntity.ok(result);
    }

    /** 한 판만큼 회복 (고기·알약 각각 최대 4개, 먹인 만큼만 잉크) */
    @PostMapping("/recover")
    public ResponseEntity<?> recover(@RequestBody PillRequest request) {
        User user = userIdentity.resolve(request.getTossUserId());
        return ResponseEntity.ok(TamagotchiResponse.from(tamagotchiService.recover(user, request.getIdempotencyKey())));
    }

    @PostMapping("/pill")
    public ResponseEntity<?> eatPill(@RequestBody PillRequest request) {
        User user = userIdentity.resolve(request.getTossUserId());

        tamagotchiService.eatPill(user, request.getIdempotencyKey());
        Tamagotchi tamagotchi = tamagotchiService.getByUserId(user.getId());
        return ResponseEntity.ok(TamagotchiResponse.from(tamagotchi));
    }

}