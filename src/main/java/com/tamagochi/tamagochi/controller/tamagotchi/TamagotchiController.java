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

    private void rewardEvolution(User user, Tamagotchi tamagotchi) {
        starterQuestService.markDone(user, com.tamagochi.tamagochi.domain.quest.StarterQuest.EVOLVE);
        try {
            evolutionPromotionService.onEvolved(user, tamagotchi.getEvolutionStage());
        } catch (Exception e) {
            log.warn("진화 달성 보상 기록 실패 - userId: {}", user.getId(), e);
        }
    }

    @PostMapping("/soothe")
    public ResponseEntity<?> soothe(@RequestBody CreateTamagotchiRequest request) {
        User user = userIdentity.resolve(request.getTossUserId());
        return ResponseEntity.ok(TamagotchiResponse.from(tamagotchiService.soothe(user)));
    }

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

    @GetMapping("/candidate-redraw/{tossUserId}")
    public ResponseEntity<?> candidateRedrawStatus(@PathVariable String tossUserId) {
        return ResponseEntity.ok(redrawService.candidateStatus(userIdentity.resolve(tossUserId)));
    }

    @PostMapping("/candidate-redraw")
    public ResponseEntity<?> candidateRedraw(@RequestBody EvolveRequest request) {
        return ResponseEntity.ok(redrawService.candidateRedraw(userIdentity.resolve(request.getTossUserId())));
    }

    @GetMapping("/redraw/{tossUserId}")
    public ResponseEntity<?> redrawStatus(@PathVariable String tossUserId) {
        return ResponseEntity.ok(redrawService.status(userIdentity.resolve(tossUserId)));
    }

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
        private String facing;
        private String imageBase64;
    }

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

    @PostMapping("/evo-gauge/claim")
    public ResponseEntity<?> claimEvoGauge(@RequestBody EvolveRequest request) {
        User user = userIdentity.resolve(request.getTossUserId());
        com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage before = tamagotchiService.getByUserId(user.getId()).getEvolutionStage();
        Tamagotchi after = evolutionGaugeClaimService.claim(user);
        if (after.getEvolutionStage() != before) rewardEvolution(user, after);
        return ResponseEntity.ok(TamagotchiResponse.from(after));
    }

    @PostMapping("/feed")
    public ResponseEntity<?> feed(@RequestBody FeedRequest request) {
        User user = userIdentity.resolve(request.getTossUserId());

        tamagotchiService.feed(user, request.getIdempotencyKey());
        Tamagotchi tamagotchi = tamagotchiService.getByUserId(user.getId());
        return ResponseEntity.ok(TamagotchiResponse.from(tamagotchi));
    }

    @PostMapping("/local-missing")
    public ResponseEntity<?> localMissing(@RequestBody EvolveRequest request) {
        User user = userIdentity.resolve(request.getTossUserId());
        Tamagotchi t = tamagotchiService.getByUserId(user.getId());
        log.warn("끄적이 폰 정보 없음(문의 대기) - userCode={}, user={}, pet={}, stage={}, level={}, dead={}, imageKeys(baby/child/adult/sketch)={}/{}/{}/{}",
                user.getUserCode(), user.getId(), t.getPublicId(), t.getEvolutionStage(), t.level(), t.isDead(),
                t.getBabyImageKey() != null, t.getChildImageKey() != null, t.getAdultImageKey() != null, t.getSketchImageKey() != null);
        return ResponseEntity.ok().build();
    }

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
        pushService.seen(user.getId());
        usageRecorder.visited(user.getId());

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
        return ResponseEntity.ok(TrainingStartResponse.of(session, request.isHero() ? tamagotchiService.rescueLeft(user) : null));
    }

    @PostMapping("/training")
    public ResponseEntity<?> training(@RequestBody TrainingRequest request) {
        User user = userIdentity.resolve(request.getTossUserId());

        com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage before = tamagotchiService.getByUserId(user.getId()).getEvolutionStage();
        TrainingResult result = tamagotchiService.training(
                user,
                request.getSessionId(),
                request.getClickCount(),
                request.getIdempotencyKey(),
                request.isHero()
        );
        Tamagotchi after = tamagotchiService.getByUserId(user.getId());
        if (after.getEvolutionStage() != before) rewardEvolution(user, after);
        return ResponseEntity.ok(result);
    }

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