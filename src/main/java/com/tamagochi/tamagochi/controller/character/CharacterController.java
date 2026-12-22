package com.tamagochi.tamagochi.controller.character;

import com.tamagochi.tamagochi.controller.dto.AnalyzeSketchRequest;
import com.tamagochi.tamagochi.controller.dto.CharacterFeaturesResponse;
import com.tamagochi.tamagochi.controller.dto.EvolveImageRequest;
import com.tamagochi.tamagochi.controller.dto.EvolveSketchRequest;
import com.tamagochi.tamagochi.controller.dto.EvolveFeaturesResponse;
import com.tamagochi.tamagochi.controller.dto.FinalDesignsRequest;
import com.tamagochi.tamagochi.service.character.FinalDesignService;
import com.tamagochi.tamagochi.controller.dto.GenerateImageRequest;
import com.tamagochi.tamagochi.controller.dto.GenerateImageResponse;
import com.tamagochi.tamagochi.controller.dto.ImageStatusResponse;
import com.tamagochi.tamagochi.controller.dto.LocalCompositeRequest;
import com.tamagochi.tamagochi.controller.dto.LocalCompositeResponse;
import com.tamagochi.tamagochi.controller.dto.SleepImageRequest;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.service.character.CharacterService;
import com.tamagochi.tamagochi.service.character.ImageGenerationService;
import com.tamagochi.tamagochi.service.character.ImageJobResult;
import com.tamagochi.tamagochi.service.character.ImageQuotaService;
import com.tamagochi.tamagochi.service.character.LocalImageCompositeService;
import com.tamagochi.tamagochi.service.character.SleepImageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import com.tamagochi.tamagochi.service.auth.UserIdentity;
import com.tamagochi.tamagochi.service.land.InkLoadoutService;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/character")
@RequiredArgsConstructor
@Slf4j
public class CharacterController {

    private final CharacterService characterService;
    private final ImageGenerationService imageGenerationService;
    private final LocalImageCompositeService localImageCompositeService;
    private final ImageQuotaService imageQuotaService;
    private final UserIdentity userIdentity;
    private final InkLoadoutService inkLoadoutService;
    private final SleepImageService sleepImageService;
    private final com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository tamagotchiRepository;
    private final com.tamagochi.tamagochi.service.membership.PainterMembershipService membershipService;

    @PostMapping("/analyze")
    public ResponseEntity<CharacterFeaturesResponse> analyze(@RequestBody AnalyzeSketchRequest request) {
        CharacterFeaturesResponse features = characterService.analyze(request.getImageBase64());
        return ResponseEntity.ok(features);
    }

    @PostMapping("/evolve")
    public ResponseEntity<EvolveFeaturesResponse> evolve(@RequestBody EvolveSketchRequest request) {
        EvolveFeaturesResponse features = characterService.evolve(request.getImageBase64(), request.getFaction());
        return ResponseEntity.ok(features);
    }

    @PostMapping("/generate")
    public ResponseEntity<GenerateImageResponse> generate(@RequestBody GenerateImageRequest request) {
        ResponseEntity<GenerateImageResponse> rejected = checkQuota(request.getTossUserId());
        if (rejected != null) return rejected;
        String jobId = newJob(request.getTossUserId());
        return launch(jobId, () -> imageGenerationService.generateAsync(jobId, request.getImageBase64(), request.getFaction(), request.getVariationSeed(), request.getTossUserId()));
    }

    @PostMapping("/generate-evolved")
    public ResponseEntity<GenerateImageResponse> generateEvolved(@RequestBody EvolveImageRequest request) {
        ResponseEntity<GenerateImageResponse> rejected = checkQuota(request.getTossUserId());
        if (rejected != null) return rejected;
        String stage = request.getStage() == null ? "" : request.getStage().toLowerCase();
        if ((stage.equals("child") || stage.equals("adult"))
                && !imageQuotaService.tryAcquireEvolved(request.getTossUserId(), stage)) {
            imageQuotaService.release(request.getTossUserId());
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).build();
        }
        String jobId = newJob(request.getTossUserId());
        if ("adult".equals(request.getStage()) && imageGenerationService.finalDesignEnabled()) {
            return launch(jobId, () -> imageGenerationService.generateFinalAsync(jobId, request.getTossUserId(), request.getImageBase64(),
                    request.getReferenceImageBase64(), request.getDesignIndex()));
        }
        if ("child".equals(request.getStage()) && imageGenerationService.sketchDesignEnabled()
                && request.getImageBase64() != null && request.getReferenceImageBase64() != null) {
            return launch(jobId, () -> imageGenerationService.generateSketchAsync(jobId, request.getTossUserId(), request.getImageBase64(),
                    request.getReferenceImageBase64(), request.getFaction(), request.getDesignIndex()));
        }
        return launch(jobId, () -> imageGenerationService.generateEvolvedAsync(
                jobId,
                request.getImageUrl(),
                request.getImageBase64(),
                request.getFaction(),
                request.getStage(),
                request.getReferenceImageBase64(),
                absorbedInk(request.getTossUserId(), request.getStage()),
                request.getTossUserId()
        ));
    }

    public record FinalDesignsResponse(boolean enabled, List<FinalDesignService.Choice> designs) {}

    @PostMapping("/final-designs")
    public ResponseEntity<FinalDesignsResponse> finalDesigns(@RequestBody FinalDesignsRequest request) {
        if (request.getTossUserId() == null || request.getTossUserId().isBlank()) return ResponseEntity.badRequest().build();
        if (!imageGenerationService.finalDesignEnabled()) return ResponseEntity.ok(new FinalDesignsResponse(false, List.of()));
        if (request.getImageBase64() == null || request.getReferenceImageBase64() == null) return ResponseEntity.badRequest().build();
        List<FinalDesignService.Choice> designs = imageGenerationService.finalChoices(request.getTossUserId(),
                request.getImageBase64(), request.getReferenceImageBase64(), request.isRefresh());
        if (designs.isEmpty()) return ResponseEntity.status(HttpStatus.BAD_GATEWAY).build();
        return ResponseEntity.ok(new FinalDesignsResponse(true, designs));
    }

    public record SketchDesignsResponse(boolean enabled, List<com.tamagochi.tamagochi.service.character.SketchDesignService.Choice> designs) {}

    @PostMapping("/sketch-designs")
    public ResponseEntity<SketchDesignsResponse> sketchDesigns(@RequestBody FinalDesignsRequest request) {
        if (request.getTossUserId() == null || request.getTossUserId().isBlank()) return ResponseEntity.badRequest().build();
        if (!imageGenerationService.sketchDesignEnabled()) return ResponseEntity.ok(new SketchDesignsResponse(false, List.of()));
        if (request.getImageBase64() == null || request.getReferenceImageBase64() == null) return ResponseEntity.badRequest().build();
        var designs = imageGenerationService.sketchChoices(request.getTossUserId(),
                request.getImageBase64(), request.getReferenceImageBase64(), request.getFaction(), request.isRefresh());
        if (designs.isEmpty()) return ResponseEntity.status(HttpStatus.BAD_GATEWAY).build();
        return ResponseEntity.ok(new SketchDesignsResponse(true, designs));
    }

    @PostMapping("/generate-sleep")
    public ResponseEntity<GenerateImageResponse> generateSleep(@RequestBody SleepImageRequest request) {
        ResponseEntity<GenerateImageResponse> rejected = checkQuota(request.getTossUserId());
        if (rejected != null) return rejected;
        User user;
        SleepImageService.Start start;
        try {
            user = userIdentity.resolve(request.getTossUserId());
            start = sleepImageService.begin(user, request.getStage(), request.getIdempotencyKey(), request.isRedo());
        } catch (RuntimeException e) {
            imageQuotaService.release(request.getTossUserId());
            throw e;
        }
        String jobId = newJob(request.getTossUserId());
        return launch(jobId, () -> imageGenerationService.generateSleepAsync(jobId, request.getImageBase64(), request.getFaction(), request.getTossUserId(), start.stage(),
                () -> sleepImageService.abort(user, start, request.getIdempotencyKey())));
    }

    @PostMapping("/generate-local")
    public ResponseEntity<LocalCompositeResponse> generateLocal(@RequestBody LocalCompositeRequest request) {
        try {
            String dataUrl = localImageCompositeService.generate(request.getImageBase64(), request.getFaction());
            return ResponseEntity.ok(LocalCompositeResponse.ok(dataUrl));
        } catch (Exception e) {
            log.error("로컬 이미지 합성 실패", e);
            return ResponseEntity.internalServerError().body(LocalCompositeResponse.fail(e.getMessage()));
        }
    }

    private String absorbedInk(String tossUserId, String stage) {
        try {
            return inkLoadoutService.promptFor(userIdentity.resolve(tossUserId), stage);
        } catch (IllegalStateException e) {
            return null;
        }
    }

    private String newJob(String tossUserId) {
        String jobId = UUID.randomUUID().toString();
        imageGenerationService.storeJob(jobId, ImageJobResult.pending());
        imageGenerationService.onFailure(jobId, () -> imageQuotaService.release(tossUserId));
        return jobId;
    }

    private ResponseEntity<GenerateImageResponse> launch(String jobId, Runnable start) {
        try {
            start.run();
        } catch (RuntimeException e) {
            imageGenerationService.failJob(jobId, e.getMessage());
            throw e;
        }
        return ResponseEntity.ok(new GenerateImageResponse(jobId));
    }

    private boolean isPainter(String tossUserId) {
        try {
            return membershipService.isPainter(userIdentity.resolve(tossUserId).getId());
        } catch (RuntimeException e) {
            return false;
        }
    }

    private boolean isStarterPet(String tossUserId) {
        try {
            return tamagotchiRepository.findActiveByUserId(userIdentity.resolve(tossUserId).getId())
                    .map(com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi::isReadyMade).orElse(false);
        } catch (RuntimeException e) {
            return false;
        }
    }

    private ResponseEntity<GenerateImageResponse> checkQuota(String tossUserId) {
        if (tossUserId == null || tossUserId.isBlank()) {
            return ResponseEntity.badRequest().build();
        }
        if (isStarterPet(tossUserId)) {
            return ResponseEntity.status(HttpStatus.CONFLICT).build();
        }
        if (!imageQuotaService.tryAcquire(tossUserId, () -> isPainter(tossUserId))) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).build();
        }
        return null;
    }

    @GetMapping("/status/{jobId}")
    public ResponseEntity<ImageStatusResponse> status(@PathVariable String jobId) {
        ImageJobResult result = imageGenerationService.getJob(jobId);
        return ResponseEntity.ok(new ImageStatusResponse(result.getStatus(), result.getImageDataUrl(), result.getError(), result.getSpecies(), result.getFacing(), result.isSolid()));
    }
}
