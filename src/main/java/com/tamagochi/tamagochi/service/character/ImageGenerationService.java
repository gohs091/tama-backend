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

    @Value("${image.provider:stability}")
    private String provider;

    @Autowired(required = false)
    private DoodleSubjectService doodleSubjectService;

    @Autowired(required = false)
    private DoodleOriginService doodleOriginService;
    @Autowired(required = false)
    private com.tamagochi.tamagochi.repository.user.UserRepository userRepository;
    @Autowired(required = false)
    private com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository tamagotchiRepository;

    @Autowired(required = false)
    @org.springframework.context.annotation.Lazy
    private com.tamagochi.tamagochi.service.storage.PetImageService petImageService;

    private String keepImage(String tossUserId, String stage, byte[] image) {
        if (petImageService != null && stage != null) petImageService.saveGenerated(tossUserId, stage.toLowerCase(), image);
        String facing = detectFacing(image);
        if (petImageService != null && stage != null) petImageService.saveGeneratedFacing(tossUserId, stage.toLowerCase(), facing);
        return facing;
    }

    @Autowired(required = false)
    private EvolutionDesignService evolutionDesignService;

    @Value("${image.prompt-version:v3}")
    private String promptVersion = "v3";

    @Value("${openai.api-key:}")
    private String openAiApiKey;

    @Value("${openai.image-model:gpt-image-1-mini}")
    private String openAiImageModel;

    @Value("${openai.image-quality:medium}")
    private String openAiImageQuality;

    @Value("${image.key-background:true}")
    private boolean keyBackground = false;

    @Value("${image.outline-one-cell:false}")
    private boolean outlineOneCell = false;

    @Value("${image.ink-style:v0}")
    private String inkStyle = LandCatalog.INK_STYLE_V0;

    @Value("${image.v5-model:gpt-image-2.6-sunburst}")
    private String v5Model = "gpt-image-2.6-sunburst";

    @Value("${image.v5-quality:low}")
    private String v5Quality = "low";

    @Autowired(required = false)
    private PixelLabSleepService pixelLabSleepService;

    @Autowired(required = false)
    private FinalDesignService finalDesignService;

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

    private final ConcurrentHashMap<String, Runnable> failureHooks = new ConcurrentHashMap<>();

    public void onFailure(String jobId, Runnable hook) {
        if (jobId != null && hook != null) failureHooks.put(jobId, hook);
    }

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

    public void failJob(String jobId, String error) {
        finish(jobId, ImageJobResult.failed(error));
    }

    public ImageJobResult getJob(String jobId) {
        return jobStore.getOrDefault(jobId, ImageJobResult.failed("Job not found"));
    }

    public void generateAsync(String jobId, String imageBase64, String faction) {
        generateAsync(jobId, imageBase64, faction, null);
    }

    @Async("imageExecutor")
    public void generateAsync(String jobId, String imageBase64, String faction, Long variationSeed) {
        generateAsync(jobId, imageBase64, faction, variationSeed, null);
    }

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

    public void generateEvolvedAsync(String jobId, String imageUrl, String imageBase64,
                                     String faction, String stage) {
        generateEvolvedAsync(jobId, imageUrl, imageBase64, faction, stage, null);
    }

    public void generateEvolvedAsync(String jobId, String imageUrl, String imageBase64,
                                     String faction, String stage, String referenceBase64) {
        generateEvolvedAsync(jobId, imageUrl, imageBase64, faction, stage, referenceBase64, null);
    }

    @Async("imageExecutor")
    public void generateEvolvedAsync(String jobId, String imageUrl, String imageBase64,
                                     String faction, String stage, String referenceBase64, String absorbedInk) {
        generateEvolvedAsync(jobId, imageUrl, imageBase64, faction, stage, referenceBase64, absorbedInk, null);
    }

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

    private record Generated(byte[] bytes, String species, boolean solid) {
        Generated(byte[] bytes, String species) { this(bytes, species, false); }
    }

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

    private Generated generateV3(byte[] imageBytes, String mimeType, byte[] referenceBytes, String referenceMime,
                                 String faction, String stage, String absorbedInk, String tossUserId) {
        boolean evolving = referenceBytes != null;
        String colors = getFactionPixelColors(faction);
        DoodleSubject subject;
        String prompt;
        boolean v5 = LandCatalog.isV5(inkStyle);
        if (evolving && LandCatalog.isV6(inkStyle) && "child".equals(stage)) {
            subject = originFor(tossUserId, imageBytes, mimeType);
            return new Generated(sketchV6(imageBytes, mimeType, referenceBytes, faction, subject, tossUserId), null, true);
        }
        if (evolving && v5 && "child".equals(stage)) {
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
                        log.warn("v6 낙서 생성 실패, 예전 방식으로 다시 그림: {}", e.getMessage());
                    }
                }
                prompt = v5 ? ImagePromptV3.babyV5(subject, colors) : ImagePromptV3.baby(subject, colors);
            } else {
                if (doodleOriginService != null) doodleOriginService.forget(tossUserId);
                prompt = buildOpenAiPrompt(faction, stage, false, subject, FusionMode.SELF);
            }
        }
        ChromaKey.Key key = !evolving && keyBackground ? ChromaKey.pick(imageBytes, colors) : null;
        if (key != null) {
            byte[] keyed = keyedEdit(imageBytes, mimeType, ChromaKey.prompt(prompt, key));
            if (keyed != null) return new Generated(binarizeAlpha(keyed), subject == null ? null : subject.species(), true);
            log.warn("단색 배경({})으로 받지 못해 투명 배경으로 다시 그림", key);
        }
        byte[] image = binarizeAlpha(callOpenAiEdit(imageBytes, mimeType, referenceBytes, referenceMime, prompt));
        return new Generated(image, evolving || subject == null ? null : subject.species());
    }

    private byte[] keyedEdit(byte[] sketchBytes, String sketchMime, String prompt) {
        MultipartBodyBuilder builder = new MultipartBodyBuilder();
        addImagePart(builder, "image", sketchBytes, sketchMime, sketchMime.contains("png") ? "sketch.png" : "sketch.jpg");
        byte[] raw = postOpenAiEdit(builder, prompt, openAiImageModel, openAiImageQuality, "opaque");
        return raw == null ? null : ChromaKey.cut(raw);
    }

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

    private byte[] sketchV6(byte[] doodle, String doodleMime, byte[] current, String faction, DoodleSubject subject, String tossUserId) {
        return sketchV6(sketchSource(doodle, doodleMime, current, faction, subject, tossUserId), tossUserId, null);
    }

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

    public boolean sketchDesignEnabled() {
        return LandCatalog.isV6(inkStyle) && sketchDesignService != null && "openai".equalsIgnoreCase(provider);
    }

    public java.util.List<SketchDesignService.Choice> sketchChoices(String tossUserId, String doodleBase64, String babyBase64, String faction, boolean refresh) {
        if (!sketchDesignEnabled()) return java.util.List.of();
        byte[] doodle = decodeBase64Image(doodleBase64);
        String doodleMime = extractMimeType(doodleBase64);
        DoodleSubject subject = originFor(tossUserId, doodle, doodleMime);
        return sketchDesignService.choices(designOwner(tossUserId),
                sketchSource(doodle, doodleMime, decodeBase64Image(babyBase64), faction, subject, tossUserId), refresh);
    }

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

    private byte[] babyV6(byte[] doodle, String doodleMime, DoodleSubject subject, String colors) {
        log.info("v6 낙서 - subject: {}, 한 줄: {}", subject.subject(), subject.look());
        MultipartBodyBuilder builder = new MultipartBodyBuilder();
        addImagePart(builder, "image[]", styleRef("baby-style", 1), "image/png", "image1.png");
        addImagePart(builder, "image[]", styleRef("baby-style", 2), "image/png", "image2.png");
        addImagePart(builder, "image[]", doodle, doodleMime, doodleMime.contains("png") ? "doodle.png" : "doodle.jpg");
        return binarizeAlpha(postOpenAiEdit(builder, ImagePromptV3.babyV6(subject, colors), v5Model, v5Quality));
    }

    private static final Map<String, byte[]> STYLE_REFS = new ConcurrentHashMap<>();

    static byte[] sketchStyle(int n) {
        return styleRef("sketch-style", n);
    }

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

    public boolean finalDesignEnabled() {
        return LandCatalog.isV5(inkStyle) && finalDesignService != null && "openai".equalsIgnoreCase(provider);
    }

    public java.util.List<FinalDesignService.Choice> finalChoices(String tossUserId, String doodleBase64, String sketchBase64, boolean refresh) {
        if (!finalDesignEnabled()) return java.util.List.of();
        byte[] doodle = decodeBase64Image(doodleBase64);
        String doodleMime = extractMimeType(doodleBase64);
        DoodleSubject subject = originFor(tossUserId, doodle, doodleMime);
        return finalDesignService.choices(designOwner(tossUserId), decodeBase64Image(sketchBase64), doodle, doodleMime,
                subject == null ? null : subject.subject(), inkTheme(tossUserId), refresh);
    }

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

    @Async("imageExecutor")
    public void generateSleepAsync(String jobId, String imageBase64, String faction, String tossUserId,
                                   com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage stage, Runnable onFail) {
        jobStore.put(jobId, ImageJobResult.pending());
        try {
            String mimeType = extractMimeType(imageBase64);
            byte[] spriteBytes = decodeBase64Image(imageBase64);
            boolean reborn = rebornFinal(stage);
            boolean redrawn = reborn || redrawnSketch(stage);
            DoodleSubject subject = redrawn ? null : originFor(tossUserId, spriteBytes, mimeType);
            String model = redrawn ? v5Model : openAiImageModel, quality = redrawn ? v5Quality : openAiImageQuality;
            String prompt = ImagePromptV3.sleep(subject == null || subject.isAbstract() ? null : subject, reborn);
            byte[] moved = !reborn && pixelLabSleepService != null && pixelLabSleepService.enabled() ? pixelLabSleepService.sleep(spriteBytes) : null;
            Generated drawn = moved != null ? new Generated(moved, null, true) : drawSleep(spriteBytes, mimeType, prompt, model, quality);
            byte[] image = drawn.bytes();
            if (moved == null && image != null && image.length > 0 && SpriteOutline.lost(spriteBytes, image)) {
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
        byte[] flat = SpriteBackdrop.flatten(sprite);
        byte[] input = flat != null ? flat : sprite;
        String inputMime = flat != null ? "image/png" : mimeType;
        return new Generated(binarizeAlpha(callOpenAiEdit(input, inputMime, null, null, prompt, model, quality)), null);
    }

    boolean redrawnSketch(com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage stage) {
        return stage == com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage.CHILD && LandCatalog.isV5(inkStyle);
    }

    boolean rebornFinal(com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage stage) {
        return stage == com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage.ADULT && LandCatalog.isV5(inkStyle);
    }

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

    byte[] binarizeAlpha(byte[] png) {
        if (png == null || png.length == 0) return png;
        byte[] cleaned = SpriteAlpha.clean(png);
        if (cleaned == null) {
            log.warn("알파 정리 실패, 원본 사용");
            return png;
        }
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

    private String detectFacing(byte[] png) {
        return doodleSubjectService == null ? null : doodleSubjectService.facing(png).orElse(null);
    }

    private final ThreadLocal<String> ownHint = new ThreadLocal<>();

    private DoodleSubject describeGrownDoodle(byte[] imageBytes, String mimeType) {
        try {
            return describeDoodle(imageBytes, mimeType);
        } catch (PhotoRejectedException e) {
            log.warn("손그림 분석 - 부적절로 읽었지만 이미 태어난 끄적이라 막지 않는다");
            return null;
        }
    }

    private DoodleSubject describeDoodle(byte[] imageBytes, String mimeType) {
        if (doodleSubjectService == null) return null;
        String hint = ownHint.get();
        DoodleSubject subject = (hint == null ? doodleSubjectService.describe(imageBytes, mimeType) : doodleSubjectService.describe(imageBytes, mimeType, hint)).orElse(null);
        log.info("손그림 분석 - subject: {}, kind: {}", subject == null ? "(분석 실패)" : subject.subject(),
                subject == null ? "-" : subject.kind());
        return subject;
    }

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

    String buildThemeText(String faction, String stage) {
        return buildThemeText(faction, stage, false);
    }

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

    private byte[] decodeBase64Image(String base64) {
        String clean = base64.contains(",") ? base64.substring(base64.indexOf(',') + 1) : base64;
        return Base64.getDecoder().decode(clean);
    }

    private String extractMimeType(String base64) {
        if (base64.startsWith("data:")) {
            int semi = base64.indexOf(';');
            if (semi > 5) return base64.substring(5, semi);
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

    public boolean ownDoodleReady() {
        return openAiApiKey != null && !openAiApiKey.isBlank() && sketchDesignEnabled() && finalDesignEnabled();
    }

    public record OwnImage(byte[] png, String kind) {}

    public String ownRead(byte[] sketch, String mime) {
        DoodleSubject subject = describeDoodle(sketch, mime);
        return subject == null ? null : subject.species();
    }

    public <T> T withOwnHint(String hint, java.util.function.Supplier<T> work) {
        ownHint.set(hint == null || hint.isBlank() ? null : hint);
        try {
            return work.get();
        } finally {
            ownHint.remove();
        }
    }

    public OwnImage ownBaby(byte[] sketch, String mime, String faction) {
        Generated g = generateImage(sketch, mime, null, null, faction == null ? "" : faction, "baby", "0.70", null, null, null);
        return new OwnImage(needImage(solidBytes(g), "낙서"), g.species());
    }

    public PhotoSubject ownPhotoRead(byte[] photo, String mime) {
        if (doodleSubjectService == null) return null;
        PhotoSubject p = doodleSubjectService.describePhoto(photo, mime).orElse(null);
        if (p == null) p = doodleSubjectService.describePhoto(photo, mime).orElse(null);
        log.info("사진 읽기 - {}", p == null ? "(읽지 못함)" : p.usable() ? p.subject() + " (" + p.kind() + ")" : "거절: " + p.rejectReason());
        return p;
    }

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

    public byte[] ownChild(byte[] sketch, String mime, byte[] baby, String givenFaction) {
        return ownChild(sketch, mime, baby, givenFaction, null);
    }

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

    public byte[] ownAdult(byte[] sketch, String mime, byte[] child) {
        return ownAdult(sketch, mime, child, null);
    }

    public byte[] ownAdult(byte[] sketch, String mime, byte[] child, String inkTheme) {
        DoodleSubject subject = describeGrownDoodle(sketch, mime);
        var design = finalDesignService.designOne(child, sketch, mime, subject == null ? null : subject.subject(), inkTheme)
                .orElseThrow(() -> new IllegalStateException("완성작 디자인 실패"));
        log.info("나만의 끄적이 완성작{} - 후보: {} ({})", inkTheme == null ? "" : " (잉크)", design.path("nameKo").asText(), design.path("body").asText());
        return needImage(binarizeAlpha(callOpenAiGenerate(ImagePromptV3.finalFromDesignV5(design), v5Model, v5Quality)), "완성작");
    }

    public byte[] ownRedraw(byte[] side, String prompt, boolean pixel) {
        byte[] raw = callOpenAiEditImages(java.util.List.of(side), prompt, v5Model, v5Quality);
        return needImage(pixel ? binarizeAlpha(raw) : raw, "다시 그린");
    }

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
