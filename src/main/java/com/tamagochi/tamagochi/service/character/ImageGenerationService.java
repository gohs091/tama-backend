package com.tamagochi.tamagochi.service.character;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import com.tamagochi.tamagochi.domain.land.LandCatalog;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.MultipartBodyBuilder;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.BodyInserters;
import org.springframework.web.reactive.function.client.WebClient;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
@Slf4j
public class ImageGenerationService {

    private final WebClient webClient;
    private final WebClient openAiClient;
    private final ObjectMapper objectMapper;
    private final ConcurrentHashMap<String, ImageJobResult> jobStore = new ConcurrentHashMap<>();

    @Value("${stability.api-key}")
    private String stabilityApiKey;

    // image.provider: stability(기본, 롤백용) | openai
    @Value("${image.provider:stability}")
    private String provider;

    // 손그림이 무엇인지 분석 (없거나 실패하면 일반 프롬프트로 진행)
    @Autowired(required = false)
    private DoodleSubjectService doodleSubjectService;

    // 처음 그린 그림의 분석 결과 저장소 (없으면 진화 때마다 분석)
    @Autowired(required = false)
    private DoodleOriginService doodleOriginService;
    @Autowired(required = false)
    private com.tamagochi.tamagochi.repository.user.UserRepository userRepository;
    @Autowired(required = false)
    private com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository tamagotchiRepository;

    // 만든 그림을 바로 S3에 올려 둔다 (S3가 꺼져 있으면 아무것도 하지 않는다)
    @Autowired(required = false)
    @org.springframework.context.annotation.Lazy
    private com.tamagochi.tamagochi.service.storage.PetImageService petImageService;

    /** 만든 그림을 S3에 올리고, 그림이 바라보는 쪽을 분석해 끄적이에 적어 둔다. 분석한 방향을 돌려준다 (모르면 null) */
    private String keepImage(String tossUserId, String stage, byte[] image) {
        if (petImageService != null && stage != null) petImageService.saveGenerated(tossUserId, stage.toLowerCase(), image);
        String facing = detectFacing(image);
        if (petImageService != null && stage != null) petImageService.saveGeneratedFacing(tossUserId, stage.toLowerCase(), facing);
        return facing;
    }

    // 완성작은 그리기 전에 콘셉트 하나로 디자인한다 (없거나 실패하면 기존 프롬프트)
    @Autowired(required = false)
    private EvolutionDesignService evolutionDesignService;

    // image.prompt-version: v3(기본, 칸으로 나눈 프롬프트) | v2(이전 프롬프트, 롤백용)
    @Value("${image.prompt-version:v3}")
    private String promptVersion = "v3";

    @Value("${openai.api-key:}")
    private String openAiApiKey;

    @Value("${openai.image-model:gpt-image-1-mini}")
    private String openAiImageModel;

    @Value("${openai.image-quality:medium}")
    private String openAiImageQuality;

    // 잉크 진화 시안 (LandCatalog.INK_STYLE_*). v5면 낙서 측면·스케치 아기 체형·완성작 디자인 후보 방식을 쓴다
    // true면 낙서를 단색 배경으로 받아 배경색만 지운다. false면 모델에게 투명 배경을 직접 받는 예전 방식
    @Value("${image.key-background:true}")
    private boolean keyBackground = false;

    // 맨 바깥 테두리를 한 칸으로 고른다 (OuterOutline). 기본은 끔: 2026-12-07 에 켰다가, 실제 홈 배경에 세워 견줘 본 주인이 같은 날 "지금 그대로 가자 · 테두리 한 칸도 끄자".
    // 끄면 그림 모델이 그린 굵기 그대로다 (그림마다 한 칸 또는 두 칸)
    @Value("${image.outline-one-cell:false}")
    private boolean outlineOneCell = false;

    @Value("${image.ink-style:v0}")
    private String inkStyle = LandCatalog.INK_STYLE_V0;

    // v5 스케치·완성작을 그리는 모델과 품질 (낙서 단계는 openai.image-model 그대로)
    @Value("${image.v5-model:gpt-image-2.6-sunburst}")
    private String v5Model = "gpt-image-2.6-sunburst";

    @Value("${image.v5-quality:low}")
    private String v5Quality = "low";

    // 자는 모습을 PixelLab으로 만든다 (키가 없으면 쓰지 않는다)
    @Autowired(required = false)
    private PixelLabSleepService pixelLabSleepService;

    @Autowired(required = false)
    private FinalDesignService finalDesignService;

    // v6 스케치: 무엇으로 자랐는지 한 줄을 쓰는 글 모델 (없거나 실패하면 기본 한 줄로 그린다)
    @Autowired(required = false)
    private SketchDesignService sketchDesignService;

    @Autowired(required = false)
    private com.tamagochi.tamagochi.service.land.InkLoadoutService inkLoadoutService;

    private static final String OPENAI_URL = "https://api.openai.com";
    private static final String OPENAI_EDIT_ENDPOINT = "/v1/images/edits";
    private static final String OPENAI_GENERATE_ENDPOINT = "/v1/images/generations";
    private static final int MAX_IN_MEMORY_BYTES = 16 * 1024 * 1024;

    private static final String STABILITY_URL = "https://api.stability.ai";
    private static final String SKETCH_ENDPOINT = "/v2beta/stable-image/control/sketch";
    private static final String REMOVE_BG_ENDPOINT = "/v2beta/stable-image/edit/remove-background";

    // ── Prompt v2: 픽셀 아트 / 다마고치 스타일 ────────────────────────────────
    // 롤백: ImageGenerationService_prompt_v1_backup.md 참고

    private static final String NEGATIVE_PROMPT =
            "multiple characters, two characters, three characters, group, friends, companions, " +
            "surrounding characters, background characters, extra characters, other monsters, side characters, " +
            "pattern, tile, repeat, wallpaper, texture background, " +
            "scenery, landscape, environment, backdrop, sky, grass, ocean, forest, city, nature, " +
            "shadow, drop shadow, cast shadow, inner shadow, ground shadow, circular shadow, " +
            "vignette, halo, glow, spotlight, radial gradient, ambient occlusion, background glow, " +
            "ground, floor, detailed background, gradient background, " +
            "photorealistic, hyperrealistic, 3d render, realistic, painting, watercolor, oil paint, " +
            "smooth gradients, anti-aliased, blurry, soft edges, " +
            "human anatomy, ugly, scary, high tech, complex shading";

    public ImageGenerationService(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        this.webClient = WebClient.builder()
                .baseUrl(STABILITY_URL)
                .codecs(c -> c.defaultCodecs().maxInMemorySize(MAX_IN_MEMORY_BYTES))
                .build();
        this.openAiClient = WebClient.builder()
                .baseUrl(OPENAI_URL)
                .codecs(c -> c.defaultCodecs().maxInMemorySize(MAX_IN_MEMORY_BYTES))
                .build();
    }

    public void storeJob(String jobId, ImageJobResult result) {
        jobStore.put(jobId, result);
    }

    // 작업이 실패로 끝났을 때 한 번 할 일 (잡아 둔 생성 한도를 돌려준다). 성공하면 하지 않고 지운다
    private final ConcurrentHashMap<String, Runnable> failureHooks = new ConcurrentHashMap<>();

    /** 이 작업이 실패로 끝나면 hook을 한 번 부른다. 성공하면 부르지 않는다 */
    public void onFailure(String jobId, Runnable hook) {
        if (jobId != null && hook != null) failureHooks.put(jobId, hook);
    }

    /** 작업 결과(성공·실패)를 남긴다. 실패면 onFailure로 등록해 둔 일을 한다 */
    private void finish(String jobId, ImageJobResult result) {
        jobStore.put(jobId, result);
        Runnable hook = failureHooks.remove(jobId);
        if (hook == null || !"FAILED".equals(result.getStatus())) return;
        try {
            hook.run();
        } catch (RuntimeException e) {
            log.warn("실패한 작업의 뒤처리 실패 - job: {}, {}", jobId, e.getMessage());
        }
    }

    /** 작업을 넘기지도 못했을 때(대기 줄이 꽉 참 등): 실패로 남기고 등록해 둔 일을 한다 */
    public void failJob(String jobId, String error) {
        finish(jobId, ImageJobResult.failed(error));
    }

    public ImageJobResult getJob(String jobId) {
        return jobStore.getOrDefault(jobId, ImageJobResult.failed("Job not found"));
    }

    // ----------------------------------------------------------------
    // 낙서(baby) 생성: 손그림 base64 → Stability AI sketch control
    // ----------------------------------------------------------------
    public void generateAsync(String jobId, String imageBase64, String faction) {
        generateAsync(jobId, imageBase64, faction, null);
    }

    // variationSeed: 그림과 팩션이 합쳐지는 방식(FusionMode)을 정한다. 같은 시드는 같은 방식
    @Async("imageExecutor")
    public void generateAsync(String jobId, String imageBase64, String faction, Long variationSeed) {
        generateAsync(jobId, imageBase64, faction, variationSeed, null);
    }

    // tossUserId: 그림 분석 결과를 저장해 두었다가 스케치·완성작 진화에서 다시 쓴다 (없으면 저장하지 않는다)
    @Async("imageExecutor")
    public void generateAsync(String jobId, String imageBase64, String faction, Long variationSeed, String tossUserId) {
        jobStore.put(jobId, ImageJobResult.pending());
        try {
            String mimeType = extractMimeType(imageBase64);
            byte[] imageBytes = decodeBase64Image(imageBase64);
            Generated generated = generateImage(imageBytes, mimeType, null, null, faction, "baby", "0.70", variationSeed, null, tossUserId);
            byte[] responseBytes = solidBytes(generated);

            if (responseBytes == null || responseBytes.length == 0) {
                finish(jobId, ImageJobResult.failed("Empty image response"));
                return;
            }
            String facing = keepImage(tossUserId, "baby", responseBytes);
            finish(jobId, ImageJobResult.done(toDataUrl(responseBytes), generated.species(), facing, generated.solid()));
            log.info("Baby image generation done for job: {}", jobId);

        } catch (Exception e) {
            log.error("Image generation failed for job: {}", jobId, e);
            finish(jobId, ImageJobResult.failed(e.getMessage()));
        }
    }

    // ----------------------------------------------------------------
    // 스케치/완성작 생성: S3 URL 또는 base64 → Stability AI sketch control
    // stage: baby | child(스케치) | adult(완성작)
    // ----------------------------------------------------------------
    public void generateEvolvedAsync(String jobId, String imageUrl, String imageBase64,
                                     String faction, String stage) {
        generateEvolvedAsync(jobId, imageUrl, imageBase64, faction, stage, null);
    }

    public void generateEvolvedAsync(String jobId, String imageUrl, String imageBase64,
                                     String faction, String stage, String referenceBase64) {
        generateEvolvedAsync(jobId, imageUrl, imageBase64, faction, stage, referenceBase64, null);
    }

    // referenceBase64: 성장 전 단계의 캐릭터 이미지 (있으면 같은 캐릭터로 진화, OpenAI 경로에서만 사용)
    // absorbedInk: 끄적랜드에서 고른 대표 잉크 문장 (서버 고정 문구, 없으면 null)
    @Async("imageExecutor")
    public void generateEvolvedAsync(String jobId, String imageUrl, String imageBase64,
                                     String faction, String stage, String referenceBase64, String absorbedInk) {
        generateEvolvedAsync(jobId, imageUrl, imageBase64, faction, stage, referenceBase64, absorbedInk, null);
    }

    // tossUserId: 처음 그린 그림의 분석 결과를 불러온다 (없으면 그때 한 번 분석해 저장)
    @Async("imageExecutor")
    public void generateEvolvedAsync(String jobId, String imageUrl, String imageBase64,
                                     String faction, String stage, String referenceBase64, String absorbedInk,
                                     String tossUserId) {
        jobStore.put(jobId, ImageJobResult.pending());
        try {
            byte[] imageBytes;
            if (imageUrl != null && !imageUrl.isBlank()) {
                imageBytes = downloadFromUrl(imageUrl);
            } else if (imageBase64 != null && !imageBase64.isBlank()) {
                imageBytes = decodeBase64Image(imageBase64);
            } else {
                finish(jobId, ImageJobResult.failed("imageUrl 또는 imageBase64 중 하나는 필수입니다."));
                return;
            }

            // 진화 단계별 control_strength: 픽셀 아트는 스케치 실루엣을 높게 따를수록 연속성 유지
            String controlStrength = switch (stage) {
                case "child" -> "0.75";
                case "adult" -> "0.80";
                default      -> "0.70";
            };

            String mimeType = (imageUrl != null && !imageUrl.isBlank()) ? "image/jpeg" : extractMimeType(imageBase64);
            boolean hasReference = referenceBase64 != null && !referenceBase64.isBlank();
            byte[] referenceBytes = hasReference ? decodeBase64Image(referenceBase64) : null;
            String referenceMime = hasReference ? extractMimeType(referenceBase64) : null;
            Generated generated = generateImage(imageBytes, mimeType, referenceBytes, referenceMime,
                    faction, stage, controlStrength, null, absorbedInk, tossUserId);
            byte[] responseBytes = solidBytes(generated);

            if (responseBytes == null || responseBytes.length == 0) {
                finish(jobId, ImageJobResult.failed("Empty image response"));
                return;
            }
            String facing = keepImage(tossUserId, stage, responseBytes);
            finish(jobId, ImageJobResult.done(toDataUrl(responseBytes), null, facing, generated.solid()));
            log.info("Evolved ({}) image generation done for job: {}", stage, jobId);

        } catch (Exception e) {
            log.error("Evolved image generation failed for job: {}", jobId, e);
            finish(jobId, ImageJobResult.failed(e.getMessage()));
        }
    }

    // ----------------------------------------------------------------
    // 프로바이더 분기: 최종 투명 PNG 바이트 반환
    // openai    : 편집형 모델이 낙서를 캐릭터로 재해석, 투명 배경 직접 출력 (배경 제거 호출 없음)
    // stability : sketch control + remove-background (롤백용)
    // ----------------------------------------------------------------
    /** 생성된 이미지와, 그 과정에서 분석한 손그림의 정체(한글, 없으면 null). solid: 몸 안 투명 틈은 진짜 배경이라 앱이 메우지 않는다 */
    private record Generated(byte[] bytes, String species, boolean solid) {
        Generated(byte[] bytes, String species) { this(bytes, species, false); }
    }

    /**
     * 앱에 돌려주고 S3에 남길 그림. 몸 안 틈이 진짜 배경인 그림(solid)이 아니면 남은 투명 구멍을 흰색으로 채운다.
     * 전에는 앱이 받은 뒤에 채웠는데, 그러면 S3에는 구멍 난 그림이 남아 서버 그림을 받아 쓰는 폰에서 배경이 비쳤다
     */
    private static byte[] solidBytes(Generated generated) {
        return generated.solid() ? generated.bytes() : SpriteHoles.fillWhite(generated.bytes());
    }

    private Generated generateImage(byte[] imageBytes, String mimeType, byte[] referenceBytes, String referenceMime,
                                    String faction, String stage, String controlStrength, Long variationSeed,
                                    String absorbedInk, String tossUserId) {
        String ink = absorbedInk == null || absorbedInk.isBlank() ? "" : " " + LandCatalog.fillOrigin(absorbedInk, null, null);
        if ("openai".equalsIgnoreCase(provider)) {
            if (!"v2".equalsIgnoreCase(promptVersion)) {
                return generateV3(imageBytes, mimeType, referenceBytes, referenceMime, faction, stage, absorbedInk, tossUserId);
            }
            // v2(롤백용): 이전 프롬프트
            DoodleSubject subject = referenceBytes == null ? describeDoodle(imageBytes, mimeType) : null;
            FusionMode mode = FusionMode.SELF;
            if (subject != null && !subject.isAbstract()) {
                mode = FusionMode.pick(variationSeed, isAnimalLike(subject));
                log.info("합체 방식 - mode: {}, subject: {}, faction: {}", mode, subject.subject(), faction);
            }
            String prompt = buildOpenAiPrompt(faction, stage, referenceBytes != null, subject, mode) + ink;
            byte[] image = binarizeAlpha(callOpenAiEdit(imageBytes, mimeType, referenceBytes, referenceMime, prompt));
            return new Generated(image, subject == null ? null : subject.species());
        }
        byte[] bytes = callStabilitySketch(imageBytes, mimeType, buildFactionPrompt(faction, stage) + ink, controlStrength);
        if (bytes == null || bytes.length == 0) return new Generated(bytes, null);
        return new Generated(removeBackground(bytes), null);
    }

    // v3: 낙서는 그림 그대로 살리고(합체 없음), 진화는 처음 그림의 정체를 이어서 쓴다
    private Generated generateV3(byte[] imageBytes, String mimeType, byte[] referenceBytes, String referenceMime,
                                 String faction, String stage, String absorbedInk, String tossUserId) {
        boolean evolving = referenceBytes != null;
        String colors = getFactionPixelColors(faction);
        DoodleSubject subject;
        String prompt;
        boolean v5 = LandCatalog.isV5(inkStyle);
        if (evolving && LandCatalog.isV6(inkStyle) && "child".equals(stage)) {
            // v6 스케치: 아기 그림에 덧붙이지 않고, 한 줄 설명(무엇으로 자랐는지)으로 새로 그린다
            subject = originFor(tossUserId, imageBytes, mimeType);
            return new Generated(sketchV6(imageBytes, mimeType, referenceBytes, faction, subject, tossUserId), null, true);
        }
        if (evolving && v5 && "child".equals(stage)) {
            // v5 스케치: 아기 체형 + 측면, sunburst로 그린다 (64칸 다시 찍기는 binarizeAlpha 안에서 모든 그림에 한다)
            subject = originFor(tossUserId, imageBytes, mimeType);
            prompt = ImagePromptV3.sketchV5(subject, absorbedInk);
            byte[] image = binarizeAlpha(callOpenAiEdit(imageBytes, mimeType, referenceBytes, referenceMime, prompt, v5Model, v5Quality));
            return new Generated(image, null, true);
        }
        if (evolving) {
            subject = originFor(tossUserId, imageBytes, mimeType);
            String champion = ImagePromptV3.champion(championTier(tossUserId));
            prompt = ImagePromptV3.evolve(stage, subject, faction, colors, getFactionThemeMotifs(faction), absorbedInk) + champion;
            if ("adult".equals(stage) && evolutionDesignService != null) {
                String inkText = absorbedInk == null ? null
                        : LandCatalog.fillOrigin(absorbedInk, subject == null ? null : subject.subject(), subject == null ? null : subject.traits());
                var brief = evolutionDesignService.designFinal(referenceBytes, referenceMime, subject, inkText, getFactionThemeMotifs(faction), colors);
                if (brief.isPresent()) {
                    String designed = ImagePromptV3.finalFromBrief(brief.get()) + champion;
                    try {
                        byte[] image = binarizeAlpha(callOpenAiEdit(imageBytes, mimeType, referenceBytes, referenceMime, designed));
                        if (image != null && image.length > 0) return new Generated(image, null);
                    } catch (Exception e) {
                        // 안전 필터 거절 등: 거절된 요청은 과금되지 않으므로 기존 프롬프트로 한 번 그린다
                        log.warn("디자인 완성작 생성 실패, 기존 프롬프트로 다시 그림: {}", e.getMessage());
                    }
                }
            }
        } else {
            subject = describeDoodle(imageBytes, mimeType);
            if (subject != null && !subject.isAbstract()) {
                saveOrigin(tossUserId, subject);
                log.info("v3 낙서 - subject: {}, kind: {}, bodyPlan: {}, faction: {}", subject.subject(), subject.kind(), subject.bodyPlan(), faction);
                if (LandCatalog.isV6(inkStyle) && ImagePromptV3.babyLookFits(subject)) {
                    try {
                        byte[] image = babyV6(imageBytes, mimeType, subject, colors);
                        if (image != null && image.length > 0) return new Generated(image, subject.species());
                    } catch (Exception e) {
                        // 안전 필터 거절 등: 부화가 막히지 않게 예전 방식으로 한 번 그린다
                        log.warn("v6 낙서 생성 실패, 예전 방식으로 다시 그림: {}", e.getMessage());
                    }
                }
                prompt = v5 ? ImagePromptV3.babyV5(subject, colors) : ImagePromptV3.baby(subject, colors);
            } else {
                // 무엇인지 모르는 그림은 이전과 같은 일반 프롬프트로 만든다.
                // 이전 끄적이의 정체가 남아 있으면 지운다 (유저마다 한 줄이라, 남겨 두면 새 끄적이의 진화가 이전 끄적이의 정체로 그려진다)
                if (doodleOriginService != null) doodleOriginService.forget(tossUserId);
                prompt = buildOpenAiPrompt(faction, stage, false, subject, FusionMode.SELF);
            }
        }
        // 낙서: 투명 배경을 달라고 하지 않고 단색 배경으로 받아 그 색만 지운다 (몸 안에 투명이 생길 수 없다)
        ChromaKey.Key key = !evolving && keyBackground ? ChromaKey.pick(imageBytes, colors) : null;
        if (key != null) {
            byte[] keyed = keyedEdit(imageBytes, mimeType, ChromaKey.prompt(prompt, key));
            if (keyed != null) return new Generated(binarizeAlpha(keyed), subject == null ? null : subject.species(), true);
            // 배경이 단색이 아니었거나, 배경색을 지웠더니 몸까지 지워졌다
            log.warn("단색 배경({})으로 받지 못해 투명 배경으로 다시 그림", key);
        }
        byte[] image = binarizeAlpha(callOpenAiEdit(imageBytes, mimeType, referenceBytes, referenceMime, prompt));
        return new Generated(image, evolving || subject == null ? null : subject.species());
    }

    /** 단색 배경으로 그리게 한 뒤 배경색을 지운 그림. 모델이 배경을 단색으로 칠하지 않았으면 null */
    private byte[] keyedEdit(byte[] sketchBytes, String sketchMime, String prompt) {
        MultipartBodyBuilder builder = new MultipartBodyBuilder();
        addImagePart(builder, "image", sketchBytes, sketchMime, sketchMime.contains("png") ? "sketch.png" : "sketch.jpg");
        byte[] raw = postOpenAiEdit(builder, prompt, openAiImageModel, openAiImageQuality, "opaque");
        return raw == null ? null : ChromaKey.cut(raw);
    }

    /** 저장된 그림 분석을 읽고, 없으면(저장 기능 이전에 만든 유저) 지금 한 번 분석해 저장한다 */
    /** 이번 단계의 친구 배틀 전적 등급 (진화 그림에 반영). 찾지 못하면 0 */
    private int championTier(String tossUserId) {
        if (tossUserId == null || userRepository == null || tamagotchiRepository == null) return 0;
        try {
            return userRepository.findByTossUserId(tossUserId)
                    .flatMap(u -> tamagotchiRepository.findActiveByUserId(u.getId()))
                    .map(com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi::championTier)
                    .orElse(0);
        } catch (Exception e) {
            log.warn("champion tier lookup failed: {}", e.getMessage());
            return 0;
        }
    }

    /**
     * v6 스케치. 그림은 세 장을 넣는다: 화풍 참고 두 장(잘 다듬어진 샘플), 지금 모습(아기).
     * 지금 모습은 밝은 바탕에 올려 넣는다: 투명 배경 그대로 넣으면 어두운 테두리를 배경으로 읽어 테두리가 빠진다.
     * 글 모델이 실패하면 기본 한 줄로 그대로 그린다 (진화가 막히지 않게).
     */
    private byte[] sketchV6(byte[] doodle, String doodleMime, byte[] current, String faction, DoodleSubject subject, String tossUserId) {
        return sketchV6(sketchSource(doodle, doodleMime, current, faction, subject, tossUserId), tossUserId, null);
    }

    /** designIndex: 사용자가 고른 후보 번호. 없으면 서버가 지난번과 다른 후보를 고른다 */
    private byte[] sketchV6(SketchDesignService.Source source, String tossUserId, Integer designIndex) {
        String line = sketchDesignService == null ? null
                : sketchDesignService.pick(designOwner(tossUserId), source, designIndex)
                        .map(c -> c.path("line").asText("")).filter(s -> !s.isBlank()).orElse(null);
        if (line == null) line = ImagePromptV3.sketchFallbackLineV6(source.origin(), source.inkTheme());
        log.info("v6 스케치 - user: {}, faction: {}, 고른 번호: {}, 한 줄: {}", tossUserId, source.faction(), designIndex, line);
        return binarizeAlpha(callOpenAiEditImages(java.util.List.of(sketchStyle(1), sketchStyle(2), source.babyPng()),
                ImagePromptV3.sketchV6(source.faction(), line), v5Model, v5Quality));
    }

    private SketchDesignService.Source sketchSource(byte[] doodle, String doodleMime, byte[] current, String faction, DoodleSubject subject, String tossUserId) {
        byte[] flat = SpriteBackdrop.flatten(current);
        return new SketchDesignService.Source(flat != null ? flat : current, doodle, doodleMime, subject, faction, inkTheme(tossUserId));
    }

    /** v6 스케치를 쓰는가: 그리기 전에 후보 3개를 보여 주고 고르게 한다 */
    public boolean sketchDesignEnabled() {
        return LandCatalog.isV6(inkStyle) && sketchDesignService != null && "openai".equalsIgnoreCase(provider);
    }

    /** 스케치 후보 3개(한글 한 줄). v6이 아니거나 실패하면 빈 목록 */
    public java.util.List<SketchDesignService.Choice> sketchChoices(String tossUserId, String doodleBase64, String babyBase64, String faction, boolean refresh) {
        if (!sketchDesignEnabled()) return java.util.List.of();
        byte[] doodle = decodeBase64Image(doodleBase64);
        String doodleMime = extractMimeType(doodleBase64);
        DoodleSubject subject = originFor(tossUserId, doodle, doodleMime);
        return sketchDesignService.choices(designOwner(tossUserId),
                sketchSource(doodle, doodleMime, decodeBase64Image(babyBase64), faction, subject, tossUserId), refresh);
    }

    /** v6 스케치 그리기: 고른 후보(designIndex)를 그린다. 후보가 아직 없으면 지금 만든다 (예전 앱, 구간 끝 자동 진화) */
    @Async("imageExecutor")
    public void generateSketchAsync(String jobId, String tossUserId, String doodleBase64, String babyBase64, String faction, Integer designIndex) {
        jobStore.put(jobId, ImageJobResult.pending());
        try {
            byte[] doodle = decodeBase64Image(doodleBase64);
            String doodleMime = extractMimeType(doodleBase64);
            DoodleSubject subject = originFor(tossUserId, doodle, doodleMime);
            byte[] image = sketchV6(sketchSource(doodle, doodleMime, decodeBase64Image(babyBase64), faction, subject, tossUserId), tossUserId, designIndex);
            if (image == null || image.length == 0) {
                finish(jobId, ImageJobResult.failed("Empty image response"));
                return;
            }
            String facing = keepImage(tossUserId, "child", image);
            finish(jobId, ImageJobResult.done(toDataUrl(image), null, facing, true));
            log.info("Sketch (v6) image generation done for job: {}", jobId);
        } catch (Exception e) {
            log.error("Sketch image generation failed for job: {}", jobId, e);
            finish(jobId, ImageJobResult.failed(e.getMessage()));
        }
    }

    /**
     * v6 낙서 (생물 낙서). 그림은 세 장을 넣는다: 화풍 참고 두 장(잘 다듬어진 낙서 단계 샘플), 유저가 그린 낙서.
     * 스케치·완성작과 같은 모델(image.v5-model)로 그린다: mini는 색칠한 낙서의 붓 자국을 무늬로 베끼고 얼굴을 뭉갰다.
     */
    private byte[] babyV6(byte[] doodle, String doodleMime, DoodleSubject subject, String colors) {
        log.info("v6 낙서 - subject: {}, 한 줄: {}", subject.subject(), subject.look());
        MultipartBodyBuilder builder = new MultipartBodyBuilder();
        addImagePart(builder, "image[]", styleRef("baby-style", 1), "image/png", "image1.png");
        addImagePart(builder, "image[]", styleRef("baby-style", 2), "image/png", "image2.png");
        addImagePart(builder, "image[]", doodle, doodleMime, doodleMime.contains("png") ? "doodle.png" : "doodle.jpg");
        return binarizeAlpha(postOpenAiEdit(builder, ImagePromptV3.babyV6(subject, colors), v5Model, v5Quality));
    }

    private static final Map<String, byte[]> STYLE_REFS = new ConcurrentHashMap<>();

    /** v6 스케치의 화풍 참고 그림 (resources/sketch-style/ref1.png, ref2.png). 처음 쓸 때 한 번 읽는다 */
    static byte[] sketchStyle(int n) {
        return styleRef("sketch-style", n);
    }

    /** 화풍 참고 그림 (resources/{dir}/ref{n}.png). 처음 쓸 때 한 번 읽는다 */
    static byte[] styleRef(String dir, int n) {
        return STYLE_REFS.computeIfAbsent(dir + "/ref" + n + ".png", path -> {
            try (var in = ImageGenerationService.class.getResourceAsStream("/" + path)) {
                if (in == null) throw new IllegalStateException("화풍 참고 그림이 없어요: " + path);
                return in.readAllBytes();
            } catch (java.io.IOException e) {
                throw new IllegalStateException("화풍 참고 그림을 읽지 못했어요: " + e.getMessage(), e);
            }
        });
    }

    private DoodleSubject originFor(String tossUserId, byte[] imageBytes, String mimeType) {
        if (doodleOriginService != null) {
            DoodleSubject saved = doodleOriginService.find(tossUserId).orElse(null);
            if (saved != null) return saved;
        }
        DoodleSubject described = describeGrownDoodle(imageBytes, mimeType);
        if (described != null && !described.isAbstract()) saveOrigin(tossUserId, described);
        return described;
    }

    private void saveOrigin(String tossUserId, DoodleSubject subject) {
        if (doodleOriginService != null) doodleOriginService.save(tossUserId, subject);
    }

    // ----------------------------------------------------------------
    // v5 완성작: 디자인 후보(Redis)에서 고른 하나를 글로만 그린다. 후보가 없으면 지금 만들고 무작위로 하나 고른다
    // ----------------------------------------------------------------
    public boolean finalDesignEnabled() {
        return LandCatalog.isV5(inkStyle) && finalDesignService != null && "openai".equalsIgnoreCase(provider);
    }

    /** 완성작 후보 3개 (한글 이름·한 줄·몸 종류). v5가 아니거나 실패하면 빈 목록 */
    public java.util.List<FinalDesignService.Choice> finalChoices(String tossUserId, String doodleBase64, String sketchBase64, boolean refresh) {
        if (!finalDesignEnabled()) return java.util.List.of();
        byte[] doodle = decodeBase64Image(doodleBase64);
        String doodleMime = extractMimeType(doodleBase64);
        DoodleSubject subject = originFor(tossUserId, doodle, doodleMime);
        return finalDesignService.choices(designOwner(tossUserId), decodeBase64Image(sketchBase64), doodle, doodleMime,
                subject == null ? null : subject.subject(), inkTheme(tossUserId), refresh);
    }

    /**
     * 후보 저장 키: 유저 + 지금 끄적이의 공개 ID. 끄적이를 새로 키우면 이전 끄적이의 후보가 다시 나오지 않는다.
     * 행 번호(id)로 묶으면 안 된다: 다시 그리거나 죽은 뒤 새 알로 시작해도 같은 행을 다시 쓰기 때문에,
     * 호랑이였던 이전 끄적이의 후보 세 개가 새로 그린 토끼에게 그대로 나왔다 (2026-11-23). 공개 ID는 그때마다 새로 받는다.
     */
    private String designOwner(String tossUserId) {
        if (userRepository == null || tamagotchiRepository == null || tossUserId == null) return tossUserId;
        try {
            return userRepository.findByTossUserId(tossUserId)
                    .flatMap(u -> tamagotchiRepository.findActiveByUserId(u.getId()))
                    .map(p -> tossUserId + ":" + (p.getPublicId() != null ? p.getPublicId() : String.valueOf(p.getId())))
                    .orElse(tossUserId);
        } catch (Exception e) {
            return tossUserId;
        }
    }

    private String inkTheme(String tossUserId) {
        if (inkLoadoutService == null || userRepository == null || tossUserId == null) return null;
        try {
            return userRepository.findByTossUserId(tossUserId).map(inkLoadoutService::themeFor).orElse(null);
        } catch (Exception e) {
            return null;
        }
    }

    @Async("imageExecutor")
    public void generateFinalAsync(String jobId, String tossUserId, String doodleBase64, String sketchBase64, Integer designIndex) {
        jobStore.put(jobId, ImageJobResult.pending());
        try {
            var design = finalDesignService.pick(designOwner(tossUserId), designIndex).orElse(null);
            if (design == null) {
                // 앱이 후보를 먼저 받지 않았으면 지금 만든다 (예전 앱, 구간 끝 자동 진화 등)
                if (finalChoices(tossUserId, doodleBase64, sketchBase64, false).isEmpty()) {
                    finish(jobId, ImageJobResult.failed("완성작 디자인 실패"));
                    return;
                }
                design = finalDesignService.pick(designOwner(tossUserId), designIndex).orElseThrow();
            }
            log.info("v5 완성작 - user: {}, 후보: {} ({})", tossUserId, design.path("nameKo").asText(), design.path("body").asText());
            byte[] image = binarizeAlpha(callOpenAiGenerate(ImagePromptV3.finalFromDesignV5(design), v5Model, v5Quality));
            if (image == null || image.length == 0) {
                finish(jobId, ImageJobResult.failed("Empty image response"));
                return;
            }
            String facing = keepImage(tossUserId, "adult", image);
            finish(jobId, ImageJobResult.done(toDataUrl(image), null, facing, true));
        } catch (Exception e) {
            log.error("Final image generation failed for job: {}", jobId, e);
            finish(jobId, ImageJobResult.failed(e.getMessage()));
        }
    }

    /** OpenAI images/generations: 그림 입력 없이 글로만 그린다 (v5 완성작) */
    private byte[] callOpenAiGenerate(String prompt, String model, String quality) {
        Map<String, Object> body = Map.of("model", model, "prompt", prompt, "size", "1024x1024", "quality", quality,
                "background", "transparent", "output_format", "png");
        String json = openAiClient.post()
                .uri(OPENAI_GENERATE_ENDPOINT)
                .header("Authorization", "Bearer " + openAiApiKey)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(body)
                .retrieve()
                .bodyToMono(String.class)
                .timeout(Duration.ofSeconds(180))
                .block();
        try {
            String b64 = objectMapper.readTree(json).path("data").path(0).path("b64_json").asText("");
            return b64.isEmpty() ? null : Base64.getDecoder().decode(b64);
        } catch (Exception e) {
            throw new IllegalStateException("OpenAI 응답 파싱 실패: " + e.getMessage(), e);
        }
    }

    // ----------------------------------------------------------------
    // 자는 모습: 지금 단계의 캐릭터 이미지를 엎드려 자는 같은 캐릭터로 다시 그린다
    // 실패하면 onFail 을 부른다 (결제한 잉크를 돌려주는 데 쓴다)
    // ----------------------------------------------------------------
    @Async("imageExecutor")
    public void generateSleepAsync(String jobId, String imageBase64, String faction, String tossUserId,
                                   com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage stage, Runnable onFail) {
        jobStore.put(jobId, ImageJobResult.pending());
        try {
            String mimeType = extractMimeType(imageBase64);
            byte[] spriteBytes = decodeBase64Image(imageBase64);
            // v5 완성작은 처음 낙서와 다른 존재로 다시 태어난 모습이다. 낙서의 키워드(부위·특징)를 함께 주면 모델이 그림보다 키워드를 따라
            // 낙서 모습으로 되돌려 그린다 (2026-11-12 확인: 완성작 3마리 모두 그랬고, 키워드를 빼자 3마리 모두 완성작 그대로 그렸다).
            // 그릴 모델도 완성작을 그린 모델로 맞춘다: 도트 굵기와 세부(갈기·관·무늬)가 깨어 있는 모습과 같아진다.
            // 스케치도 같다 (2026-11-23): 후보를 골라 새로 그린 스케치(분홍 토끼 → 호랑이)의 자는 모습이 낙서 키워드를 따라 분홍 토끼로 나왔다.
            // 스케치는 자세만 낙서 단계처럼 엎드린 자세 그대로 둔다.
            boolean reborn = rebornFinal(stage);
            boolean redrawn = reborn || redrawnSketch(stage);
            DoodleSubject subject = redrawn ? null : originFor(tossUserId, spriteBytes, mimeType);
            String model = redrawn ? v5Model : openAiImageModel, quality = redrawn ? v5Quality : openAiImageQuality;
            // 진영 색은 넣지 않는다: 자는 모습은 지금 모습의 색 그대로여야 한다
            // 완성작은 앉아서 조는 자세로: 엎드리면 얼굴이 작아지고 사람형은 형태가 뭉개진다
            String prompt = ImagePromptV3.sleep(subject == null || subject.isAbstract() ? null : subject, reborn);
            // 낙서·스케치는 PixelLab이 넣은 그림을 그대로 움직여 만든다: 색·무늬·팔다리가 남는다 (그림 모델은 색이 틀어지고 무늬가 빠졌다).
            // 완성작은 앉아서 조는 자세로 정했고 PixelLab으로는 아직 뽑아 보지 않아, 지금처럼 그림 모델로 그린다.
            // 만들지 못했으면(키 없음·실패·제때 오지 않음) 아래에서 그림 모델로 그린다.
            byte[] moved = !reborn && pixelLabSleepService != null && pixelLabSleepService.enabled() ? pixelLabSleepService.sleep(spriteBytes) : null;
            Generated drawn = moved != null ? new Generated(moved, null, true) : drawSleep(spriteBytes, mimeType, prompt, model, quality);
            byte[] image = drawn.bytes();
            if (moved == null && image != null && image.length > 0 && SpriteOutline.lost(spriteBytes, image)) {
                // 그래도 테두리가 빠졌으면 한 번만 다시 그린다 (자는 모습은 단계마다 한 번만 만들 수 있어 그대로 내보내면 고칠 길이 없다)
                log.warn("Sleep image lost its outline, drawing once more - job: {}", jobId);
                Generated again = drawSleep(spriteBytes, mimeType, prompt, model, quality);
                if (again.bytes() != null && again.bytes().length > 0 && !SpriteOutline.lost(spriteBytes, again.bytes())) {
                    drawn = again;
                    image = again.bytes();
                }
            }
            if (image == null || image.length == 0) {
                finish(jobId, ImageJobResult.failed("Empty image response"));
                if (onFail != null) onFail.run();
                return;
            }
            finish(jobId, ImageJobResult.done(toDataUrl(image), null, detectFacing(image), drawn.solid()));
            log.info("Sleep image generation done for job: {}", jobId);
        } catch (Exception e) {
            log.error("Sleep image generation failed for job: {}", jobId, e);
            finish(jobId, ImageJobResult.failed(e.getMessage()));
            if (onFail != null) onFail.run();
        }
    }

    /**
     * 자는 모습 한 장. 낙서 단계 그림처럼 단색 배경으로 받아 그 색만 지운다:
     * 투명 배경을 직접 달라고 하면 어디를 비울지를 모델이 정해서, 어두운 테두리와 밝은 얼굴을 배경처럼 비워 버리는 일이 있었다
     * (2026-11-23 진한 회색 몸에 밝은 얼굴인 토끼: 얼굴 쪽 테두리가 사라졌는데, 몸이 어두워 테두리 검사도 통과했다).
     * 단색 배경으로 받지 못했으면(모델이 지시를 어김, 배경색과 몸 색이 겹쳐 몸까지 지워짐) 예전처럼 투명 배경으로 받는다.
     * solid: 단색 배경으로 받은 그림은 몸 안 틈이 진짜 배경이다 (앱이 흰색으로 메우지 않는다)
     */
    private Generated drawSleep(byte[] sprite, String mimeType, String prompt, String model, String quality) {
        if (keyBackground) {
            try {
                ChromaKey.Key key = ChromaKey.pick(sprite);
                byte[] onKey = SpriteBackdrop.flatten(sprite, key.rgb);
                if (onKey != null) {
                    MultipartBodyBuilder builder = new MultipartBodyBuilder();
                    addImagePart(builder, "image", onKey, "image/png", "sprite.png");
                    byte[] raw = postOpenAiEdit(builder, ChromaKey.prompt(prompt, key), model, quality, "opaque");
                    byte[] cut = raw == null ? null : ChromaKey.cut(raw);
                    if (cut != null) return new Generated(binarizeAlpha(cut), null, true);
                    log.warn("자는 모습을 단색 배경({})으로 받지 못해 투명 배경으로 다시 그림", key);
                }
            } catch (Exception e) {
                log.warn("자는 모습 단색 배경 그리기 실패, 투명 배경으로 다시 그림: {}", e.getMessage());
            }
        }
        // 투명 배경 그대로 보내면 모델이 어두운 테두리를 배경으로 여겨 지운다 → 옅은 단색 배경을 깔아 보낸다
        byte[] flat = SpriteBackdrop.flatten(sprite);
        byte[] input = flat != null ? flat : sprite;
        String inputMime = flat != null ? "image/png" : mimeType;
        return new Generated(binarizeAlpha(callOpenAiEdit(input, inputMime, null, null, prompt, model, quality)), null);
    }

    /** v5 모델로 그린 스케치인가 (v5·v6 방식). 자는 모습을 그릴 때 낙서 키워드를 빼고 스케치를 그린 모델을 쓴다. 자세는 엎드린 자세 그대로 */
    boolean redrawnSketch(com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage stage) {
        return stage == com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage.CHILD && LandCatalog.isV5(inkStyle);
    }

    /** 낙서와 다른 존재로 다시 태어난 완성작인가 (v5 방식의 완성작). 자는 모습을 그릴 때 낙서 키워드를 빼고 완성작을 그린 모델을 쓴다 */
    boolean rebornFinal(com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage stage) {
        return stage == com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage.ADULT && LandCatalog.isV5(inkStyle);
    }

    // ----------------------------------------------------------------
    // OpenAI images/edits 호출 (gpt-image 계열)
    // 이미지 순서: 참조(성장 전 캐릭터)가 있으면 1번, 원본 낙서는 그 다음
    // ----------------------------------------------------------------
    private byte[] callOpenAiEdit(byte[] sketchBytes, String sketchMime, byte[] referenceBytes, String referenceMime,
                                  String prompt) {
        return callOpenAiEdit(sketchBytes, sketchMime, referenceBytes, referenceMime, prompt, openAiImageModel, openAiImageQuality);
    }

    private byte[] callOpenAiEdit(byte[] sketchBytes, String sketchMime, byte[] referenceBytes, String referenceMime,
                                  String prompt, String model, String quality) {
        MultipartBodyBuilder builder = new MultipartBodyBuilder();
        String field = referenceBytes != null ? "image[]" : "image";
        if (referenceBytes != null) {
            addImagePart(builder, field, referenceBytes, referenceMime, "current.png");
        }
        addImagePart(builder, field, sketchBytes, sketchMime, sketchMime.contains("png") ? "sketch.png" : "sketch.jpg");
        return postOpenAiEdit(builder, prompt, model, quality);
    }

    /** PNG 여러 장을 주어진 순서대로(image 1, 2, 3 ...) 넣는 images/edits 호출 */
    private byte[] callOpenAiEditImages(java.util.List<byte[]> pngs, String prompt, String model, String quality) {
        MultipartBodyBuilder builder = new MultipartBodyBuilder();
        for (int i = 0; i < pngs.size(); i++) {
            addImagePart(builder, "image[]", pngs.get(i), "image/png", "image" + (i + 1) + ".png");
        }
        return postOpenAiEdit(builder, prompt, model, quality);
    }

    private byte[] postOpenAiEdit(MultipartBodyBuilder builder, String prompt, String model, String quality) {
        return postOpenAiEdit(builder, prompt, model, quality, "transparent");
    }

    private byte[] postOpenAiEdit(MultipartBodyBuilder builder, String prompt, String model, String quality, String background) {
        builder.part("model", model);
        builder.part("prompt", prompt);
        builder.part("size", "1024x1024");
        builder.part("quality", quality);
        builder.part("background", background);
        builder.part("output_format", "png");

        String json = openAiClient.post()
                .uri(OPENAI_EDIT_ENDPOINT)
                .header("Authorization", "Bearer " + openAiApiKey)
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .body(BodyInserters.fromMultipartData(builder.build()))
                .retrieve()
                .bodyToMono(String.class)
                .timeout(Duration.ofSeconds(180))
                .block();

        try {
            String b64 = objectMapper.readTree(json).path("data").path(0).path("b64_json").asText("");
            return b64.isEmpty() ? null : Base64.getDecoder().decode(b64);
        } catch (Exception e) {
            throw new IllegalStateException("OpenAI 응답 파싱 실패: " + e.getMessage(), e);
        }
    }

    /**
     * 픽셀 아트용 알파 정리: 알파 128 미만은 투명, 이상은 불투명으로 나누고, 몸 안쪽의 투명 구멍은 채운다.
     * 모델이 지시를 어기고 그리는 흐린 그림자/번짐과 반투명 가장자리를 없애고, 배경이 비쳐 색이 달라 보이는 것을 막는다.
     * 실패하면 원본을 그대로 반환.
     */
    byte[] binarizeAlpha(byte[] png) {
        if (png == null || png.length == 0) return png;
        byte[] cleaned = SpriteAlpha.clean(png);
        if (cleaned == null) {
            log.warn("알파 정리 실패, 원본 사용");
            return png;
        }
        // 도트 크기가 그림마다 달라 같은 격자로 다시 찍는다
        byte[] snapped = PixelSnap.snap(cleaned, outlineOneCell);
        if (snapped == null) {
            log.warn("격자 맞추기 실패, 알파만 정리한 그림 사용");
            return cleaned;
        }
        return snapped;
    }

    private void addImagePart(MultipartBodyBuilder builder, String field, byte[] bytes, String mime, String filename) {
        builder.part(field, bytes)
                .header("Content-Disposition", "form-data; name=\"" + field + "\"; filename=\"" + filename + "\"")
                .header("Content-Type", mime);
    }

    /** 만들어진 그림이 바라보는 쪽(left | right | front). 분석이 없거나 실패하면 null — 앱은 방향 없이(뒤집지 않고) 보여준다 */
    private String detectFacing(byte[] png) {
        return doodleSubjectService == null ? null : doodleSubjectService.facing(png).orElse(null);
    }

    /** 나만의 끄적이: 그린 사람이 알려 준 이름. own* 가 그리는 동안만(그 스레드에서만) 들어 있다 */
    private final ThreadLocal<String> ownHint = new ThreadLocal<>();

    /**
     * 이미 태어난 끄적이의 밑그림을 다시 읽는다 (진화 · 잉크 모습 · 저장해 둔 정체가 없을 때).
     * 부적절한 그림은 처음 만들 때(describeDoodle) 막는다. 여기서는 막지 않는다: 값을 받고 단계가 오른 뒤라, 막으면 그림 없는 끄적이가 남는다 (2026-12-16)
     */
    private DoodleSubject describeGrownDoodle(byte[] imageBytes, String mimeType) {
        try {
            return describeDoodle(imageBytes, mimeType);
        } catch (PhotoRejectedException e) {
            log.warn("손그림 분석 - 부적절로 읽었지만 이미 태어난 끄적이라 막지 않는다");
            return null;
        }
    }

    /** 밑그림을 읽는다. 부적절한 그림이면 PhotoRejectedException (처음 만들 때 · 결제 전 읽기에서 막는다) */
    private DoodleSubject describeDoodle(byte[] imageBytes, String mimeType) {
        if (doodleSubjectService == null) return null;
        String hint = ownHint.get();   // 나만의 끄적이를 그리는 중일 때만 있다. 평소에는 지금까지와 같은 호출이다
        DoodleSubject subject = (hint == null ? doodleSubjectService.describe(imageBytes, mimeType) : doodleSubjectService.describe(imageBytes, mimeType, hint)).orElse(null);
        log.info("손그림 분석 - subject: {}, kind: {}", subject == null ? "(분석 실패)" : subject.subject(),
                subject == null ? "-" : subject.kind());
        return subject;
    }

    // ----------------------------------------------------------------
    // OpenAI용 프롬프트
    // - 스타일 지시를 맨 앞에: 뒤에 두면 대상 설명에 밀려 매끈한 벡터 그림이 나온다
    // - 낙서가 무엇인지(subject)를 알면 그 대상 자체를 캐릭터로 만들게 한다 (칼 → 칼 캐릭터)
    // - 참조 이미지(성장 전 모습)가 있으면 같은 캐릭터가 성장한 모습으로 그린다
    // ----------------------------------------------------------------
    static final String PIXEL_STYLE =
            "Create a 16-bit PIXEL ART sprite, like a retro handheld tamagotchi / Game Boy Advance game: " +
            "the image must be made of clearly visible chunky square pixels with hard stair-stepped edges, " +
            "a very low-resolution look (about 48x48 pixels upscaled), bold dark pixel outlines, flat colors " +
            "with at most 2 shades per color, NO smooth vector lines, NO smooth curves, NO gradients, NO anti-aliasing. ";

    String buildOpenAiPrompt(String faction, String stage, boolean hasReference) {
        return buildOpenAiPrompt(faction, stage, hasReference, null);
    }

    String buildOpenAiPrompt(String faction, String stage, boolean hasReference, DoodleSubject subject) {
        return buildOpenAiPrompt(faction, stage, hasReference, subject, FusionMode.SELF);
    }

    static boolean isAnimalLike(DoodleSubject subject) {
        String kind = subject.kind() == null ? "" : subject.kind().toLowerCase();
        return kind.equals("animal") || kind.equals("creature") || kind.equals("person");
    }

    String buildOpenAiPrompt(String faction, String stage, boolean hasReference, DoodleSubject subject, FusionMode mode) {
        boolean fused = !hasReference && mode != FusionMode.SELF && subject != null && !subject.isAbstract();
        String stageText = switch (stage) {
            case "child" -> "It is a clearly EVOLVED form of the baby: noticeably bigger and sturdier body, " +
                            "one signature feature clearly added, and more detail than the baby form.";
            case "adult" -> "It is the fully evolved, powerful final form: large, imposing, richly detailed, with prominent " +
                            "iconic features and a strong, heroic pose.";
            default      -> fused
                    ? "It is a small, cute baby form of the faction creature; do not add accessories other than the drawn object."
                    : "It is a small, cute baby form: a simple, rounded chibi version of the doodle with big cute eyes " +
                      "and tiny limbs. Preserve the pose and outline of the doodle; " +
                      "do not add new accessories, armor or props.";
        };
        String tail = "Use this color scheme as the dominant colors of the whole sprite: " + getFactionPixelColors(faction) +
                " (you may add one or two small accent colors so that different parts are easy to tell apart). " +
                buildThemeText(faction, stage, fused) + " " + stageText + " " +
                "Single character centered, filling about 70% of the frame, transparent background, " +
                "no shadow, no glow, no ground, no other characters.";

        if (hasReference) {
            return PIXEL_STYLE +
                    "You are given two images. Image 1 is the CURRENT form of a tamagotchi-style pet: keep its face, " +
                    "colors, markings and recognizable identity. Image 2 is the original doodle the player drew; " +
                    "use it only as a hint for identifying features. Draw the NEXT evolved form of the SAME creature. " +
                    "Keep the same composition as image 1: if the creature holds, rides or merges with the drawn object, " +
                    "it keeps doing so, and the drawn object stays clearly recognizable and grows together with the creature. " +
                    "Never draw blueprints, diagrams or text. " + tail;
        }

        if (fused) {
            String name = subject.subject();
            String keep = " The drawn " + name + " keeps its exact shape from the doodle, stays clearly recognizable " +
                    "and takes up at least half of the sprite's size.";
            String composition = switch (mode) {
                case HELD -> "The player drew a rough doodle of " + name + ". The character is a cute baby creature of the " +
                        "faction theme below (NOT the doodle itself) that is holding, wielding or carrying the drawn " + name + "." + keep;
                case FEATURE -> "The player drew a rough doodle of " + name + ". The character is a cute baby creature of the " +
                        "faction theme below. The drawn " + name + " is physically part of the creature's own body: it IS one of " +
                        "its body parts, such as its horn, tail, wing, crest or shell (choose the part that fits the shape best), " +
                        "growing out of the body. It is NOT held in a hand and NOT a separate object." + keep;
                default -> "The player drew a rough doodle of " + name + ". The character is a cute baby creature of the " +
                        "faction theme below riding on the drawn " + name + ", which has become its vehicle or mount " +
                        "(flying, rolling or floating)." + keep;
            };
            String parts = subject.parts() == null || subject.parts().isBlank() ? "" :
                    " Keep the drawn object's parts as in the doodle: " + subject.parts() + ".";
            return PIXEL_STYLE + "The sprite shows ONE cute tamagotchi-style pet. " + composition + parts +
                    " Fill the whole sprite with solid flat colors; nothing may be see-through or white. " +
                    "Do not draw blueprints, diagrams or text. " + tail;
        }

        if (subject != null && !subject.isAbstract()) {
            String identity = switch (subject.kind().toLowerCase()) {
                case "animal", "creature", "person" ->
                        "The doodle depicts " + subject.subject() + ". Draw that same " + "character as a cute pet: keep its silhouette, " +
                        "proportions and pose.";
                default ->
                        "The doodle depicts " + subject.subject() + ". The " + subject.subject() + " itself is the character, " +
                        "NOT an animal: keep its exact silhouette and proportions. Give it a simple cute pixel face " +
                        "(two dot eyes and a small smile) on its main body part, plus tiny stubby arms and legs.";
            };
            String parts = subject.parts() == null || subject.parts().isBlank() ? "" :
                    " Keep every part in the same position as in the doodle: " + subject.parts() + ".";
            return PIXEL_STYLE + "The sprite shows ONE cute tamagotchi-style pet based on the player's rough doodle. " +
                    identity + parts +
                    " Fill the whole body with solid flat colors; nothing may be see-through or white. " +
                    "Do not draw blueprints, diagrams or text, and do not invent an unrelated creature. " + tail;
        }

        return PIXEL_STYLE +
                "The input image is a rough doodle drawn by a player (black outlines, empty unfilled interior). " +
                "Draw it as ONE cute tamagotchi-style pet that is clearly recognizable as that same drawing. " +
                "If it depicts an animal or creature: keep its silhouette, ears, tail and pose. " +
                "If it depicts an object: do NOT replace it with an unrelated animal; turn the object itself into a living " +
                "character that keeps the object's silhouette and key parts, with a cute face and tiny arms and legs. " +
                "Keep every identifying feature of the doodle (shape, proportions, ears, tail, whiskers, eyes, mouth). " +
                "Fill the whole body with solid flat colors; no part of the body may be see-through or white. " +
                "Do not draw blueprints, diagrams or text, and do not invent an unrelated creature. " + tail;
    }

    // ----------------------------------------------------------------
    // Stability AI sketch endpoint 공통 호출
    // ----------------------------------------------------------------
    private byte[] callStabilitySketch(byte[] imageBytes, String mimeType, String prompt, String controlStrength) {
        String ext = mimeType.contains("png") ? "sketch.png" : "sketch.jpg";
        MultipartBodyBuilder builder = new MultipartBodyBuilder();
        builder.part("image", imageBytes)
                .header("Content-Disposition", "form-data; name=\"image\"; filename=\"" + ext + "\"")
                .header("Content-Type", mimeType);
        builder.part("prompt", prompt);
        builder.part("negative_prompt", NEGATIVE_PROMPT);
        builder.part("control_strength", controlStrength);
        builder.part("output_format", "jpeg");

        return webClient.post()
                .uri(SKETCH_ENDPOINT)
                .header("Authorization", "Bearer " + stabilityApiKey)
                .header("Accept", "image/*")
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .body(BodyInserters.fromMultipartData(builder.build()))
                .retrieve()
                .bodyToMono(byte[].class)
                .block();
    }

    // ----------------------------------------------------------------
    // 팩션 × 단계 프롬프트 (v2 — 픽셀 아트 / 다마고치 스타일)
    // ----------------------------------------------------------------
    private String buildFactionPrompt(String faction, String stage) {
        String factionColors = getFactionPixelColors(faction);
        String stageModifier = switch (stage) {
            case "child" -> ", slightly larger sprite, evolved form with more details, " +
                            "additional small accessories or features";
            case "adult"  -> ", large detailed sprite, fully evolved powerful form, " +
                            "prominent faction-colored armor or features, iconic silhouette";
            default       -> ", small cute baby form, simple round shape";
        };
        return "pixel art, 16-bit retro game sprite, tamagotchi creature, " +
                "cute chibi character, " + factionColors + ", " +
                "bold black pixel outlines, flat solid colors, limited color palette, " +
                "sharp pixel edges, no gradients, no anti-aliasing, " +
                "ONLY ONE character, single sprite centered, " +
                "filling 70% of frame, pure solid white background, no shadow, no vignette, no glow, isolated sprite" +
                stageModifier;
    }

    // ----------------------------------------------------------------
    // 팩션 테마 (디지몬 소속 필드 컨셉): 단계가 오를수록 테마 반영이 커진다 (낙서 20% → 스케치 50% → 완성작 80%)
    // 테마는 사용자의 그림을 대체하지 않고 장식·질감·소품으로 입힌다
    // ----------------------------------------------------------------
    String buildThemeText(String faction, String stage) {
        return buildThemeText(faction, stage, false);
    }

    // fused: 그림과 팩션 생물이 따로 존재하는 합체 방식(HELD/FEATURE/MOUNT)의 낙서 — 처음부터 팩션 생물이 등장한다
    String buildThemeText(String faction, String stage, boolean fused) {
        String motifs = getFactionThemeMotifs(faction);
        if (fused && !"child".equals(stage) && !"adult".equals(stage)) {
            return "Faction theme: " + motifs + ". The character itself is a baby creature of this faction " +
                    "(theme about 60%), expressed on the creature's own body. The player's drawn object must remain " +
                    "clearly recognizable and large.";
        }
        String intensity = switch (stage) {
            case "child" -> "about 50%: two or three of these motifs are clearly visible";
            case "adult" -> "about 80%: these motifs are prominent and make up the character's iconic look";
            default      -> "about 20%: only a subtle hint, such as the color scheme and at most one tiny motif";
        };
        return "Faction theme: " + motifs + ". Apply the theme at " + intensity + ". " +
                "The theme must never replace the player's drawing: keep the doodle's silhouette and identity, " +
                "and express the theme through decoration, texture and small parts.";
    }

    String getFactionThemeMotifs(String faction) {
        return switch (faction) {
            case "nature-spirits"     -> "wild beast (canine or feline) traits: fur tufts, pointed animal ears, a bushy tail, paws and claws";
            case "deep-savers"        -> "aquatic creature traits: fins, scales, water droplets, bubbles, shell or coral parts";
            case "nightmare-soldiers" -> "haunted house traits: friendly spooky ghost wisps, a tattered sheet-like cloak, cobwebs, candle-like glow, glowing eyes, little stitched patches";
            case "wind-guardians"     -> "canyon and valley traits: layered rock-ridge textures, small waterfalls and mist, wind-swept feathers, a bird-of-prey crest and wings";
            case "metal-empire"       -> "machine and cyborg traits: metal plating, bolts and gears, mechanical joints, antenna, a visor, robotic limbs";
            case "virus-busters"      -> "heroic justice fighter: a hero emblem, a cape or scarf, protective gear, a shield, a brave cheerful look";
            case "dragons-roar"       -> "dragon and dinosaur traits: scales, horns, spikes along the back, claws, a thick tail, small flames";
            case "jungle-troopers"    -> "plant and insect traits: leaves, vines, flower buds, antennae, insect wings or shell plates";
            case "dark-area"          -> "demon lord and beast-demon traits from the underworld where the data of the dead and deleted gathers: " +
                                         "curved demon horns, dark bat-like wings, bone or skull ornaments, chains, " +
                                         "dark gothic armor, plus pale bone-white and bright violet accents so the sprite stays readable " +
                                         "on dark backgrounds. The sprite itself must stay solid, clean and fully intact";
            case "trash"              -> "chaotic patchwork of recycled junk from a landfill: bottle caps, can lids, cardboard and mismatched colorful scraps";
            case "space"              -> "outer space traits: star speckles, a tiny planet ring or crescent moon, a glass helmet-like dome, comet-tail trails, glowing constellation dots";
            case "desert"             -> "desert traits: cactus spines and flowers, sand-dune curves, a wrapped scarf, a scarab or scorpion tail, sun-baked cracked patterns";
            case "snowfield"          -> "snowfield traits: icicles, snowflake crystals, fluffy snow fur, a knitted scarf, a frosty breath puff";
            case "volcano"            -> "volcano traits: glowing lava cracks, small flames, obsidian rock plates, ember sparks, a steaming vent";
            case "candy-land"         -> "candy land traits: lollipops, frosting drips, sprinkles, cookie and macaron parts, a whipped-cream swirl";
            case "ninja"              -> "ninja traits: a headband with a flowing tail, a face wrap, shuriken, a scroll, swift shadow-like wisps";
            case "magic-school"       -> "magic school traits: a pointed wizard hat or robe, a star-tipped wand, floating spell books, sparkling rune circles, small stars";
            default                   -> "a cute, neutral look";
        };
    }

    String getFactionPixelColors(String faction) {
        return switch (faction) {
            case "nature-spirits"     -> "green and brown color scheme";
            case "deep-savers"        -> "blue and cyan color scheme";
            case "nightmare-soldiers" -> "dark purple and black color scheme";
            case "wind-guardians"     -> "light blue and white color scheme";
            case "metal-empire"       -> "silver and gold color scheme";
            case "virus-busters"      -> "pink and white color scheme";
            case "dragons-roar"       -> "orange and red color scheme";
            case "jungle-troopers"    -> "olive green and tan color scheme";
            case "dark-area"          -> "dark indigo and deep purple color scheme";
            case "trash"              -> "rainbow multicolor scheme";
            case "space"              -> "deep navy and bright violet with star yellow color scheme";
            case "desert"             -> "sand yellow and terracotta orange color scheme";
            case "snowfield"          -> "ice blue and snow white color scheme";
            case "volcano"            -> "lava red and charcoal black with ember orange color scheme";
            case "candy-land"         -> "pastel pink, mint and cream color scheme";
            case "ninja"              -> "charcoal black and crimson red color scheme";
            case "magic-school"       -> "royal purple and gold color scheme";
            default                   -> "warm cream and light color scheme";
        };
    }

    // ----------------------------------------------------------------
    // 유틸
    // ----------------------------------------------------------------
    private byte[] decodeBase64Image(String base64) {
        String clean = base64.contains(",") ? base64.substring(base64.indexOf(',') + 1) : base64;
        return Base64.getDecoder().decode(clean);
    }

    private String extractMimeType(String base64) {
        if (base64.startsWith("data:")) {
            int semi = base64.indexOf(';');
            if (semi > 5) return base64.substring(5, semi); // "data:" = 5 chars
        }
        return "image/jpeg";
    }

    private byte[] downloadFromUrl(String url) throws Exception {
        HttpClient client = HttpClient.newHttpClient();
        HttpRequest req = HttpRequest.newBuilder().uri(URI.create(url)).GET().build();
        HttpResponse<byte[]> response = client.send(req, HttpResponse.BodyHandlers.ofByteArray());
        if (response.statusCode() != 200) {
            throw new IllegalStateException("S3 이미지 다운로드 실패: HTTP " + response.statusCode());
        }
        return response.body();
    }

    // ----------------------------------------------------------------
    // Stability AI remove-background 호출
    // 색상 기반 휴리스틱 없이 AI 세그멘테이션으로 배경 제거 → 투명 PNG 반환
    // ----------------------------------------------------------------
    private byte[] removeBackground(byte[] imageBytes) {
        try {
            MultipartBodyBuilder builder = new MultipartBodyBuilder();
            builder.part("image", imageBytes)
                    .header("Content-Disposition", "form-data; name=\"image\"; filename=\"image.jpg\"")
                    .header("Content-Type", "image/jpeg");
            builder.part("output_format", "png");

            byte[] result = webClient.post()
                    .uri(REMOVE_BG_ENDPOINT)
                    .header("Authorization", "Bearer " + stabilityApiKey)
                    .header("Accept", "image/*")
                    .contentType(MediaType.MULTIPART_FORM_DATA)
                    .body(BodyInserters.fromMultipartData(builder.build()))
                    .retrieve()
                    .bodyToMono(byte[].class)
                    .block();

            if (result == null || result.length == 0) {
                log.warn("removeBackground: empty response, using original");
                return imageBytes;
            }
            return result;
        } catch (Exception e) {
            log.warn("removeBackground failed, using original: {}", e.getMessage());
            return imageBytes;
        }
    }

    // ----------------------------------------------------------------
    // 나만의 끄적이 (owndoodle.ImageOwnDoodlePainter): 지금 키우는 끄적이와 상관없이 그림만 만들어 돌려준다.
    // 저장 · 값 받기 · 다시 그리기는 부른 쪽이 맡는다. 디자인 후보는 저장하지 않고 서버가 하나를 고른다 (고르는 것은 잉크로만: 2026-12-06 주인)
    // ----------------------------------------------------------------

    /** 그릴 수 있나: OpenAI 키가 있고, 스케치(v6) · 완성작(v5) 디자인을 쓸 수 있다 */
    public boolean ownDoodleReady() {
        return openAiApiKey != null && !openAiApiKey.isBlank() && sketchDesignEnabled() && finalDesignEnabled();
    }

    /** 그림 한 장과, 그림을 보고 알아본 이름 (낙서에서만. 모르면 null) */
    public record OwnImage(byte[] png, String kind) {}

    /** 밑그림을 무엇으로 읽었나 (한글 이름. 모르면 null). 결제 전에 보여 주고 고치게 한다: 글 모델만 부른다 (그림을 만들지 않는다) */
    public String ownRead(byte[] sketch, String mime) {
        DoodleSubject subject = describeDoodle(sketch, mime);
        return subject == null ? null : subject.species();
    }

    /** hint: 그린 사람이 알려 준 이름 (없으면 null). 이 스레드에서 그리는 동안 그림 분석이 그 말을 믿는다 */
    public <T> T withOwnHint(String hint, java.util.function.Supplier<T> work) {
        ownHint.set(hint == null || hint.isBlank() ? null : hint);
        try {
            return work.get();
        } finally {
            ownHint.remove();
        }
    }

    /** 밑그림 → 낙서 (끄적이의 첫 그림과 같은 길) */
    public OwnImage ownBaby(byte[] sketch, String mime, String faction) {
        // 진영이 없으면 중립 색으로 (진영 표는 null 을 받지 못한다)
        Generated g = generateImage(sketch, mime, null, null, faction == null ? "" : faction, "baby", "0.70", null, null, null);
        return new OwnImage(needImage(solidBytes(g), "낙서"), g.species());
    }

    /** 사진에서 주인공을 읽는다 (그림은 만들지 않는다). 지금 읽지 못하면 null */
    public PhotoSubject ownPhotoRead(byte[] photo, String mime) {
        if (doodleSubjectService == null) return null;
        PhotoSubject p = doodleSubjectService.describePhoto(photo, mime).orElse(null);
        // 한 번 못 읽으면 한 번 더 (2026-12-16 운영: 고를 때는 읽힌 사진이 그릴 때 한 번 안 읽혀 알이 멈췄고, 다시 그리니 됐다)
        if (p == null) p = doodleSubjectService.describePhoto(photo, mime).orElse(null);
        log.info("사진 읽기 - {}", p == null ? "(읽지 못함)" : p.usable() ? p.subject() + " (" + p.kind() + ")" : "거절: " + p.rejectReason());
        return p;
    }

    /**
     * 사진 → 낙서 (2026-12-14): 사진의 주인공을 읽고, 화풍 참고 두 장 + 사진으로 낙서 옆모습 한 장을 그린다 (babyV6 와 같은 모델 · 같은 뒤처리).
     * 사람이 주인공이거나 주인공이 없으면 PhotoRejectedException (그리지 않는다).
     */
    public OwnImage ownPhotoBaby(byte[] photo, String mime) {
        PhotoSubject p = ownPhotoRead(photo, mime);
        if (p == null) throw new IllegalStateException("사진을 읽지 못했어요.");
        if (!p.usable()) throw new PhotoRejectedException(p.rejectReason());
        log.info("사진 낙서 - subject: {}, 한 줄: {}", p.subject(), p.look());
        String photoMime = mime != null && mime.contains("png") ? "image/png" : "image/jpeg";
        MultipartBodyBuilder builder = new MultipartBodyBuilder();
        addImagePart(builder, "image[]", styleRef("baby-style", 1), "image/png", "image1.png");
        addImagePart(builder, "image[]", styleRef("baby-style", 2), "image/png", "image2.png");
        addImagePart(builder, "image[]", photo, photoMime, photoMime.contains("png") ? "photo.png" : "photo.jpg");
        return new OwnImage(needImage(binarizeAlpha(postOpenAiEdit(builder, ImagePromptV3.photoBaby(p), v5Model, v5Quality)), "낙서"), p.species());
    }

    /** 낙서 → 스케치: 무엇으로 자랄지 한 줄을 디자인해서 새로 그린다 (v6) */
    public byte[] ownChild(byte[] sketch, String mime, byte[] baby, String givenFaction) {
        return ownChild(sketch, mime, baby, givenFaction, null);
    }

    /** inkTheme: 바른 잉크의 설명 (잉크를 발라 진화하기: InkLook. 없으면 null = 원래 모습) */
    public byte[] ownChild(byte[] sketch, String mime, byte[] baby, String givenFaction, String inkTheme) {
        String faction = givenFaction == null ? "" : givenFaction;
        DoodleSubject subject = describeGrownDoodle(sketch, mime);
        byte[] flat = SpriteBackdrop.flatten(baby);
        SketchDesignService.Source source = new SketchDesignService.Source(flat != null ? flat : baby, sketch, mime, subject, faction, inkTheme);
        String line = sketchDesignService.designOne(source).map(c -> c.path("line").asText("")).filter(s -> !s.isBlank())
                .orElseGet(() -> ImagePromptV3.sketchFallbackLineV6(subject, inkTheme));
        log.info("나만의 끄적이 스케치{} - 한 줄: {}", inkTheme == null ? "" : " (잉크)", line);
        return needImage(binarizeAlpha(callOpenAiEditImages(java.util.List.of(sketchStyle(1), sketchStyle(2), source.babyPng()),
                ImagePromptV3.sketchV6(faction, line), v5Model, v5Quality)), "스케치");
    }

    /** 스케치 → 완성작: 디자인 하나를 글로만 그린다 (v5) */
    public byte[] ownAdult(byte[] sketch, String mime, byte[] child) {
        return ownAdult(sketch, mime, child, null);
    }

    /** inkTheme: 바른 잉크의 설명 (잉크를 발라 진화하기: InkLook. 없으면 null = 원래 모습) */
    public byte[] ownAdult(byte[] sketch, String mime, byte[] child, String inkTheme) {
        DoodleSubject subject = describeGrownDoodle(sketch, mime);
        var design = finalDesignService.designOne(child, sketch, mime, subject == null ? null : subject.subject(), inkTheme)
                .orElseThrow(() -> new IllegalStateException("완성작 디자인 실패"));
        log.info("나만의 끄적이 완성작{} - 후보: {} ({})", inkTheme == null ? "" : " (잉크)", design.path("nameKo").asText(), design.path("body").asText());
        return needImage(binarizeAlpha(callOpenAiGenerate(ImagePromptV3.finalFromDesignV5(design), v5Model, v5Quality)), "완성작");
    }

    /** 옆모습 한 장을 보고 같은 아이의 다른 그림을 그린다 (뒷모습 · 큰 그림). pixel: 도트 그림이라 칸에 맞춰 다시 찍는다 */
    public byte[] ownRedraw(byte[] side, String prompt, boolean pixel) {
        byte[] raw = callOpenAiEditImages(java.util.List.of(side), prompt, v5Model, v5Quality);
        return needImage(pixel ? binarizeAlpha(raw) : raw, "다시 그린");
    }

    /** 그림이 바라보는 쪽 (left · right · front. 모르면 null) */
    public String ownFacing(byte[] png) {
        return detectFacing(png);
    }

    private static byte[] needImage(byte[] png, String what) {
        if (png == null || png.length == 0) throw new IllegalStateException(what + " 그림이 비었어요.");
        return png;
    }

    private String toDataUrl(byte[] imageBytes) {
        return "data:image/png;base64," + Base64.getEncoder().encodeToString(imageBytes);
    }

    @Getter
    @Setter
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class StabilityApiResponse {
        private String image;
        private String finish_reason;
    }
}
