package com.tamagochi.tamagochi.service.owndoodle;

import com.tamagochi.tamagochi.domain.owndoodle.EggSketch;
import com.tamagochi.tamagochi.domain.owndoodle.OwnDoodle;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.exception.CodedException;
import com.tamagochi.tamagochi.repository.owndoodle.OwnDoodleRepository;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
import com.tamagochi.tamagochi.service.point.PointService;
import com.tamagochi.tamagochi.service.storage.PetImage;
import com.tamagochi.tamagochi.service.storage.PetImageStore;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Service
@ConditionalOnProperty(name = "tamagotchi.own-doodle.enabled", havingValue = "true")
public class OwnDoodleService {
    static final int READS_PER_DAY = 30;
    private final java.util.Map<String, Integer> reads = new java.util.concurrent.ConcurrentHashMap<>();

    static final int SKETCH_MAX_CHARS = 4_000_000;
    static final int MAX_ATTEMPTS = 6;

    private final OwnDoodleRepository doodles;
    private final TamagotchiRepository pets;
    private final PointService pointService;
    private final PetImageStore store;
    private final OwnDoodlePainter painter;
    private final com.tamagochi.tamagochi.service.storage.PetImageFetcher fetcher;
    private final com.tamagochi.tamagochi.service.tamagotchi.TamagotchiService tamagotchiService;
    private final com.tamagochi.tamagochi.repository.owndoodle.EggSketchRepository eggs;
    private final Clock clock;
    private final int price;

    public OwnDoodleService(OwnDoodleRepository doodles, TamagotchiRepository pets, PointService pointService, PetImageStore store,
                            OwnDoodlePainter painter, com.tamagochi.tamagochi.service.storage.PetImageFetcher fetcher,
                            com.tamagochi.tamagochi.service.tamagotchi.TamagotchiService tamagotchiService,
                            com.tamagochi.tamagochi.repository.owndoodle.EggSketchRepository eggs, Clock clock, @Value("${tamagotchi.own-doodle.price:27}") int price) {
        this.doodles = doodles;
        this.pets = pets;
        this.pointService = pointService;
        this.store = store;
        this.painter = painter;
        this.fetcher = fetcher;
        this.tamagotchiService = tamagotchiService;
        this.eggs = eggs;
        this.clock = clock;
        this.price = price;
    }

    @Transactional(readOnly = true)
    public OwnDoodleViews.Shelf shelf(User user) {
        return new OwnDoodleViews.Shelf(priceFor(user), painter.ready(), doodles.findByUserIdOrderByIdDesc(user.getId()).stream().map(this::view).toList(), false);
    }

    static final int SHOW_MAX_CHARS = 2_000_000;

    @Transactional(readOnly = true)
    public OwnDoodleViews.Egg egg(User user) {
        return eggs.findByUserId(user.getId()).map(e -> new OwnDoodleViews.Egg(e.getSketch(), e.getShowImage(), e.getUpdatedAt() == null ? null : e.getUpdatedAt().toString())).orElse(null);
    }

    @Transactional
    public void keepEgg(User user, String sketch, String show) {
        keepEgg(user, sketch, show, null);
    }

    @Transactional
    public void keepEgg(User user, String sketch, String show, String source) {
        if (source != null && !"draw".equals(source) && !EggSketch.PHOTO.equals(source)) throw new CodedException("BAD_SOURCE", "알을 만든 길이 이상해요.");
        if (sketch == null || !sketch.startsWith("data:image/") || show == null || !show.startsWith("data:image/")) throw new CodedException("NO_SKETCH", "밑그림이 없어요.");
        if (sketch.length() > SKETCH_MAX_CHARS || show.length() > SHOW_MAX_CHARS) throw new CodedException("SKETCH_TOO_BIG", "밑그림이 너무 커요.");
        LocalDateTime now = LocalDateTime.now(clock);
        EggSketch e = eggs.findByUserId(user.getId()).orElse(null);
        if (source == null && e != null && e.isPhoto() && sketch.equals(e.getSketch())) source = EggSketch.PHOTO;
        if (e == null) eggs.save(EggSketch.of(user.getId(), sketch, show, source, now));
        else e.keep(sketch, show, source, now);
    }

    private int priceFor(User user) {
        if (com.tamagochi.tamagochi.domain.auth.StoreUsers.is(user)) return 0;
        return doodles.countByUserId(user.getId()) == 0 ? 0 : price;
    }

    public OwnDoodleViews.Read read(User user, String sketchBase64) {
        if (sketchBase64 == null || sketchBase64.isBlank()) throw new CodedException("NO_SKETCH", "밑그림이 없어요.");
        if (sketchBase64.length() > SKETCH_MAX_CHARS) throw new CodedException("SKETCH_TOO_BIG", "밑그림이 너무 커요.");
        if (!painter.ready()) throw new CodedException("OWN_DOODLE_NOT_READY", "지금은 그릴 수 없어요. 잠시 뒤에 다시 해 주세요.");
        PetImage sketch;
        try { sketch = PetImage.fromBase64(sketchBase64); } catch (RuntimeException e) { throw new CodedException("NO_SKETCH", "밑그림을 읽지 못했어요."); }
        countRead(user, "오늘은 더 읽어 볼 수 없어요. 이름을 직접 적어 주세요.");
        try {
            return new OwnDoodleViews.Read(painter.read(sketch));
        } catch (com.tamagochi.tamagochi.service.character.PhotoRejectedException e) {
            throw new CodedException("DOODLE_REJECTED", "이 그림으로는 끄적이를 만들 수 없어요. 다른 그림을 그려 주세요.");
        }
    }

    private void countRead(User user, String over) {
        String day = user.getId() + ":" + java.time.LocalDate.now(clock);
        if (reads.merge(day, 1, Integer::sum) > READS_PER_DAY) throw new CodedException("OWN_DOODLE_READ_LIMIT", over);
        if (reads.size() > 50_000) reads.keySet().removeIf(k -> !k.endsWith(":" + java.time.LocalDate.now(clock)));
    }

    public OwnDoodleViews.PhotoCheck checkPhoto(User user, String photo) {
        if (photo == null || photo.isBlank()) throw new CodedException("NO_SKETCH", "사진이 없어요.");
        if (photo.length() > SKETCH_MAX_CHARS) throw new CodedException("SKETCH_TOO_BIG", "사진이 너무 커요.");
        if (!painter.ready()) throw new CodedException("OWN_DOODLE_NOT_READY", "지금은 만들 수 없어요. 잠시 뒤에 다시 해 주세요.");
        PetImage image;
        try { image = PetImage.fromBase64(photo.startsWith("data:") ? photo.substring(photo.indexOf(',') + 1) : photo); }
        catch (RuntimeException e) { throw new CodedException("NO_SKETCH", "사진을 읽지 못했어요."); }
        countRead(user, "오늘은 사진을 더 볼 수 없어요. 내일 다시 해 주세요.");
        com.tamagochi.tamagochi.service.character.PhotoSubject p = painter.readPhoto(image);
        if (p == null) throw new CodedException("PHOTO_UNREADABLE", "사진을 읽지 못했어요. 잠시 뒤에 다시 해 주세요.");
        log.info("나만의 끄적이 - 사진 확인: user={}, {}", user.getId(), p.usable() ? "괜찮음 (" + p.species() + ")" : "거절 " + p.rejectReason());
        return new OwnDoodleViews.PhotoCheck(p.usable(), p.rejectReason(), p.usable() ? p.species() : null);
    }

    @Transactional
    public OwnDoodleViews.Item buy(User user, String sketchBase64, String requestId) {
        return buy(user, sketchBase64, requestId, null);
    }

    @Transactional
    public OwnDoodleViews.Item buy(User user, String sketchBase64, String requestId, String faction) {
        return buy(user, sketchBase64, requestId, faction, null);
    }

    @Transactional
    public OwnDoodleViews.Item buy(User user, String sketchBase64, String requestId, String faction, String kind) {
        checkRequest(requestId, kind);
        OwnDoodle again = doodles.findByUserIdAndRequestId(user.getId(), requestId).orElse(null);
        if (again != null) return view(again);
        PetImage sketch = sketchOf(sketchBase64);
        int cost = priceFor(user);
        if (cost > 0 && pointService.getWallet(user).getRedInk() < cost) throw new CodedException("NOT_ENOUGH_RED_INK", "붉은 잉크가 모자라요.");
        return create(user, sketch, sketchBase64, requestId, faction, kind, cost, cost == 0 ? "첫 한 마리: 값 없음" : "값을 받음", false);
    }

    static final java.util.Set<String> HATCH_VIA = java.util.Set.of("morning", "ad", "ios");

    @Transactional
    public OwnDoodleViews.Item hatch(User user, String requestId, String via, String faction, String kind) {
        checkRequest(requestId, kind);
        if (via == null || !HATCH_VIA.contains(via)) throw new CodedException("BAD_VIA", "알을 깨우는 길이 이상해요.");
        OwnDoodle again = doodles.findByUserIdAndRequestId(user.getId(), requestId).orElse(null);
        if (again != null) return view(again);
        if (doodles.countByUserId(user.getId()) > 0) throw new CodedException("ALREADY_HATCHED", "알은 이미 깨어났어요.");
        EggSketch egg = eggs.findByUserId(user.getId()).orElse(null);
        if (egg == null) throw new CodedException("NO_EGG", "깨울 알이 없어요.");
        if ("morning".equals(via) && (egg.getUpdatedAt() == null || !egg.getUpdatedAt().toLocalDate().isBefore(java.time.LocalDate.now(clock))))
            throw new CodedException("EGG_NOT_YET", "내일 아침에 깨어나요.");
        String raw = egg.getSketch();
        String base64 = raw.startsWith("data:") ? raw.substring(raw.indexOf(',') + 1) : raw;
        PetImage sketch = sketchOf(base64);
        return create(user, sketch, base64, requestId, faction, kind, 0, "알이 깨어남 (" + via + (egg.isPhoto() ? " · 사진" : "") + ")", egg.isPhoto());
    }

    @Transactional
    public OwnDoodleViews.Item retry(User user, String publicId) {
        OwnDoodle d = mine(user, publicId);
        if (!OwnDoodle.FAILED.equals(d.getStatus())) return view(d);
        if (d.getAttempts() >= MAX_ATTEMPTS) throw new CodedException("OWN_DOODLE_STUCK", "계속 실패하고 있어요. 문의해 주시면 바로 도와 드릴게요.");
        if (rejected(d)) throw new CodedException("DOODLE_REJECTED", "이 그림으로는 끄적이를 만들 수 없어요. 문의해 주시면 도와 드릴게요.");
        if (!painter.ready()) throw new CodedException("OWN_DOODLE_NOT_READY", "지금은 그릴 수 없어요. 잠시 뒤에 다시 해 주세요.");
        d.retry();
        paintAfterCommit(d.getPublicId());
        return view(d);
    }

    @Transactional
    public Tamagotchi adopt(User user, String publicId) {
        return adopt(user, publicId, false);
    }

    @Transactional
    public Tamagotchi adopt(User user, String publicId, boolean replace) {
        OwnDoodle d = mine(user, publicId);
        if (!d.hatchable()) throw new CodedException("OWN_DOODLE_NOT_READY", "아직 그리는 중이에요.");
        Tamagotchi pet = pets.findActiveByUserId(user.getId()).orElseThrow(() -> new IllegalStateException("다마고치가 존재하지 않습니다."));
        if (replace && pet.getEvolutionStage() != com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage.EGG) pet = tamagotchiService.reset(user);
        pet.adoptOwnDoodle(d);
        log.info("나만의 끄적이 - 데려옴: user={}, pet={}, doodle={}", user.getId(), pet.getPublicId(), d.getPublicId());
        return pet;
    }

    @Transactional(readOnly = true)
    public java.util.Map<String, String> sides(User user, String publicId) {
        OwnDoodle d = mine(user, publicId);
        if (!d.hatchable()) throw new CodedException("OWN_DOODLE_NOT_READY", "아직 그리는 중이에요.");
        java.util.Map<String, String> out = new java.util.LinkedHashMap<>();
        for (String stage : OwnDoodle.STAGES) {
            String key = d.key(stage);
            if (key == null) continue;
            byte[] bytes = fetcher.fetch(key);
            if (bytes == null || bytes.length == 0) throw new CodedException("OWN_DOODLE_IMAGE_MISSING", "그림을 받아 오지 못했어요. 잠시 뒤에 다시 해 주세요.");
            out.put(stage.toUpperCase(), "data:" + (key.endsWith(".png") ? "image/png" : "image/jpeg") + ";base64," + java.util.Base64.getEncoder().encodeToString(bytes));
        }
        return out;
    }

    @Transactional(readOnly = true)
    public OwnDoodleViews.ShareCard shareCard(User user, String publicId) {
        OwnDoodle d = mine(user, publicId);
        String key = null;
        for (int i = OwnDoodle.STAGES.size() - 1; i >= 0 && key == null; i--) key = d.key(OwnDoodle.STAGES.get(i));
        if (key == null) throw new CodedException("OWN_DOODLE_NOT_READY", "아직 그리는 중이에요.");
        byte[] side = fetcher.fetch(key);
        if (side == null || side.length == 0) throw new CodedException("OWN_DOODLE_IMAGE_MISSING", "그림을 받아 오지 못했어요. 잠시 뒤에 다시 해 주세요.");
        byte[] card;
        try {
            card = ShareCardImage.compose(side);
        } catch (RuntimeException e) {
            throw new CodedException("OWN_DOODLE_IMAGE_MISSING", "그림을 받아 오지 못했어요. 잠시 뒤에 다시 해 주세요.");
        }
        String url = url(store.put(d.getPublicId(), "share", new com.tamagochi.tamagochi.service.storage.PetImage(card, "image/png", "png")));
        if (url == null) throw new CodedException("OWN_DOODLE_IMAGE_MISSING", "그림 주소를 만들지 못했어요.");
        return new OwnDoodleViews.ShareCard(url);
    }

    @Transactional(readOnly = true)
    public java.util.Optional<OwnDoodleViews.Job> job(String publicId) {
        OwnDoodle d = doodles.findByPublicId(publicId).orElse(null);
        if (d == null || !OwnDoodle.PAINTING.equals(d.getStatus())) return java.util.Optional.empty();
        java.util.Map<String, String> have = new java.util.LinkedHashMap<>();
        for (String slot : OwnDoodle.SLOTS) if (d.key(slot) != null) have.put(slot, d.key(slot));
        return java.util.Optional.of(new OwnDoodleViews.Job(d.getPublicId(), d.getUserId(), d.getSketchKey(), d.getSketchData(), d.missing(), have, d.getKind(), d.getFaction(), d.isPhoto()));
    }

    @Transactional
    public void painted(String publicId, String slot, String key, String facing) {
        OwnDoodle d = doodles.findByPublicId(publicId).orElseThrow();
        d.keep(slot, key);
        if (!OwnDoodle.STAGES.contains(slot)) return;
        if (facing != null) d.keepFacing(slot, facing);
        for (Tamagotchi pet : pets.findAllByOwnDoodleIdAndStatus(publicId, com.tamagochi.tamagochi.domain.tamagotchi.PetStatus.ACTIVE)) {
            if (pet.isDead() || pet.lookId(slot) != null) continue;
            pet.saveStageImageKey(slot, key);
            pet.saveStageFacing(slot, d.facing(slot));
        }
    }

    @Transactional
    public void grown(Tamagotchi pet) {
        if (pet == null || pet.getOwnDoodleId() == null) return;
        String stage = pet.currentStageName();
        int index = stage == null ? -1 : OwnDoodle.STAGES.indexOf(stage);
        if (index <= 0) return;
        doodles.findByPublicId(pet.getOwnDoodleId()).ifPresent(d -> {
            if (!d.grow(index)) return;
            log.info("나만의 끄적이 - 자라서 그림: doodle={}, {} 까지, 그릴 것 {}", d.getPublicId(), stage, d.missing());
            paintAfterCommit(d.getPublicId());
        });
    }

    @Transactional
    public void named(String publicId, String kind) {
        doodles.findByPublicId(publicId).ifPresent(d -> d.keepKind(kind));
    }

    @Transactional
    public void finished(String publicId) {
        OwnDoodle d = doodles.findByPublicId(publicId).orElseThrow();
        if (OwnDoodle.PAINTING.equals(d.getStatus()) && d.getPaintUpTo() != null && !d.missing().isEmpty()) {
            log.info("나만의 끄적이 - 그리는 동안 자람, 이어 그림: doodle={}, 남은 그림 {}", publicId, d.missing());
            paintAfterCommit(publicId);
            return;
        }
        d.ready(LocalDateTime.now(clock));
        log.info("나만의 끄적이 - 다 그림: doodle={}, 시도 {}번", publicId, d.getAttempts());
    }

    @Transactional
    public void forgetPhoto(String publicId) {
        doodles.findByPublicId(publicId).ifPresent(OwnDoodle::forgetPhoto);
    }

    @Transactional
    public void failed(String publicId, String reason) {
        doodles.findByPublicId(publicId).ifPresent(d -> {
            if (d.getPaidRedInk() == 0 && d.key("baby") == null && reason != null && reason.startsWith(com.tamagochi.tamagochi.service.character.PhotoRejectedException.PREFIX)) {
                log.warn("나만의 끄적이 - 거절, 치움: doodle={}, user={}, 사진 {}, 까닭: {}", publicId, d.getUserId(), d.isPhoto(), reason);
                doodles.delete(d);
                return;
            }
            d.failed(reason);
            log.warn("나만의 끄적이 - 그리다 멈춤: doodle={}, 남은 그림 {}, 까닭: {}", publicId, d.missing(), reason);
        });
    }

    private static void checkRequest(String requestId, String kind) {
        if (kind != null && kind.trim().length() > 20) throw new CodedException("BAD_KIND", "이름이 너무 길어요.");
        if (kind != null && com.tamagochi.tamagochi.service.plaza.ChatRules.banned(kind)) throw new CodedException("BAD_KIND", "이 이름은 쓸 수 없어요.");
        if (requestId == null || !requestId.matches("[A-Za-z0-9_-]{8,40}")) throw new CodedException("BAD_REQUEST_ID", "요청 id 가 이상해요.");
    }

    private PetImage sketchOf(String sketchBase64) {
        if (sketchBase64 == null || sketchBase64.isBlank()) throw new CodedException("NO_SKETCH", "밑그림이 없어요.");
        if (sketchBase64.length() > SKETCH_MAX_CHARS) throw new CodedException("SKETCH_TOO_BIG", "밑그림이 너무 커요.");
        if (!painter.ready()) throw new CodedException("OWN_DOODLE_NOT_READY", "지금은 그릴 수 없어요. 잠시 뒤에 다시 해 주세요.");
        try { return PetImage.fromBase64(sketchBase64); } catch (RuntimeException e) { throw new CodedException("NO_SKETCH", "밑그림을 읽지 못했어요."); }
    }

    private OwnDoodleViews.Item create(User user, PetImage sketch, String sketchBase64, String requestId, String faction, String kind, int cost, String why, boolean photo) {
        if (com.tamagochi.tamagochi.domain.auth.StoreUsers.is(user)
                && doodles.countByUserId(user.getId()) >= com.tamagochi.tamagochi.domain.auth.StoreUsers.DOODLE_CAP) {
            throw new CodedException("OWN_DOODLE_LIMIT", "끄적이는 " + com.tamagochi.tamagochi.domain.auth.StoreUsers.DOODLE_CAP + "마리까지 만들 수 있어요.");
        }
        OwnDoodle d = OwnDoodle.bought(user.getId(), requestId, faction, kind, cost, LocalDateTime.now(clock));
        if (photo) d.keepPhoto(sketchBase64);
        else d.keepSketch(store.enabled() ? store.put(d.getPublicId(), "sketch", sketch) : null, sketchBase64);
        doodles.save(d);
        if (cost > 0) pointService.useRedInk(user, cost, "own-doodle-" + d.getPublicId());
        eggs.deleteByUserId(user.getId());
        log.info("나만의 끄적이 - {}: user={}, doodle={}, 붉은 잉크 {}", why, user.getId(), d.getPublicId(), cost);
        paintAfterCommit(d.getPublicId());
        return view(d);
    }

    private OwnDoodle mine(User user, String publicId) {
        OwnDoodle d = publicId == null ? null : doodles.findByPublicId(publicId).orElse(null);
        if (d == null || !d.getUserId().equals(user.getId())) throw new CodedException("OWN_DOODLE_NOT_FOUND", "그런 끄적이가 없어요.");
        return d;
    }

    private void paintAfterCommit(String publicId) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) { painter.paint(publicId); return; }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                try { painter.paint(publicId); } catch (RuntimeException e) { log.error("나만의 끄적이 - 그리기를 시작하지 못함: doodle={}", publicId, e); }
            }
        });
    }

    private OwnDoodleViews.Item view(OwnDoodle d) {
        List<OwnDoodleViews.Look> looks = OwnDoodle.STAGES.stream()
                .map(st -> new OwnDoodleViews.Look(url(d.key(st)), url(d.key(st + "-back")), url(d.key(st + "-thumb")), d.facing(st))).toList();
        int total = d.needed().size();
        return new OwnDoodleViews.Item(d.getPublicId(), d.getStatus(), d.getKind(), url(d.getSketchKey()), looks,
                total - d.missing().size(), total, OwnDoodle.FAILED.equals(d.getStatus()) && d.getAttempts() < MAX_ATTEMPTS && !rejected(d),
                OwnDoodle.FAILED.equals(d.getStatus()) && d.getFailReason() != null ? d.getFailReason().substring(0, Math.min(120, d.getFailReason().length())) : null);
    }

    private static boolean rejected(OwnDoodle d) {
        return d.getFailReason() != null && d.getFailReason().startsWith(com.tamagochi.tamagochi.service.character.PhotoRejectedException.PREFIX);
    }

    private String url(String key) {
        return key == null ? null : store.url(key).orElse(null);
    }
}
