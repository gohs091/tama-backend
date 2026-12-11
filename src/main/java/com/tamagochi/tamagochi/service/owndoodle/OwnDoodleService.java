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
import java.util.ArrayList;
import java.util.List;

/**
 * 나만의 끄적이 (2026-12-06 주인 결정):
 * <ul>
 *   <li>밑그림까지는 무료다. 값(붉은 잉크, 처음에 한 번)을 내면 그때 그림을 만든다: 세 단계의 옆모습 · 뒷모습 · 큰 그림을 한꺼번에 받아 둔다</li>
 *   <li>값을 내고 그린 끄적이는 보관해 두고 다시 쓸 수 있다: 잡혀간 뒤 · 다른 끄적이를 키운 뒤에도 알에 다시 데려온다 (값 없이)</li>
 *   <li>그리다 실패하면 값을 다시 받지 않고 다시 그린다 (이미 그린 그림은 건너뛴다)</li>
 * </ul>
 * tamagotchi.own-doodle.enabled 가 켜져 있을 때만 만들어진다 (운영 기본 끔: 아니면 /api/own-doodles/** 가 404).
 */
@Slf4j
@Service
@ConditionalOnProperty(name = "tamagotchi.own-doodle.enabled", havingValue = "true")
public class OwnDoodleService {

    /** 한 사람이 하루에 밑그림을 읽혀 볼 수 있는 횟수 (글 모델만 부르지만 공짜는 아니다. 서버가 다시 뜨면 처음부터 센다) */
    static final int READS_PER_DAY = 30;
    private final java.util.Map<String, Integer> reads = new java.util.concurrent.ConcurrentHashMap<>();

    /** 밑그림의 가장 큰 크기 (base64 글자 수: 약 3MB) */
    static final int SKETCH_MAX_CHARS = 4_000_000;
    /** 한 끄적이를 다시 그려 볼 수 있는 횟수 (처음 것 포함). 넘으면 고객 문의로 */
    static final int MAX_ATTEMPTS = 6;

    private final OwnDoodleRepository doodles;
    private final TamagotchiRepository pets;
    private final PointService pointService;
    private final PetImageStore store;
    private final OwnDoodlePainter painter;
    private final Clock clock;
    private final int price;
    /** 지금 끄적이를 새 알로 돌린다 (TamagotchiService.reset). 테스트는 다른 것을 끼운다 */
    private java.util.function.Function<User, Tamagotchi> restarter = u -> { throw new IllegalStateException("새 알로 돌리는 길이 없어요."); };

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void useRestarter(com.tamagochi.tamagochi.service.tamagotchi.TamagotchiService tamagotchiService) {
        this.restarter = tamagotchiService::reset;
    }

    void useRestarter(java.util.function.Function<User, Tamagotchi> restarter) {
        this.restarter = restarter;
    }

    /** 저장소의 그림을 받아 온다 (키 → 바이트. PetImageFetcher). 테스트는 다른 것을 끼운다 */
    private java.util.function.Function<String, byte[]> fetcher = key -> null;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void useFetcher(com.tamagochi.tamagochi.service.storage.PetImageFetcher petImageFetcher) {
        this.fetcher = petImageFetcher::fetch;
    }

    void useFetcher(java.util.function.Function<String, byte[]> fetcher) {
        this.fetcher = fetcher;
    }

    public OwnDoodleService(OwnDoodleRepository doodles, TamagotchiRepository pets, PointService pointService, PetImageStore store,
                            OwnDoodlePainter painter, Clock clock, @Value("${tamagotchi.own-doodle.price:27}") int price) {
        this.doodles = doodles;
        this.pets = pets;
        this.pointService = pointService;
        this.store = store;
        this.painter = painter;
        this.clock = clock;
        this.price = price;
    }

    /** 값 · 지금 살 수 있나 · 내가 그린 끄적이들 (새것부터) */
    @Transactional(readOnly = true)
    public OwnDoodleViews.Shelf shelf(User user) {
        boolean locked = story != null && !story.opened(user.getId());
        return new OwnDoodleViews.Shelf(priceFor(user), painter.ready(), doodles.findByUserIdOrderByIdDesc(user.getId()).stream().map(this::view).toList(), locked);
    }

    /** 이야기 (1부 동안 그리기를 잠그고, 쓰러진 스타팅이 남긴 알의 첫 그림은 값을 받지 않는다). 없으면(테스트) 잠그지 않는다 */
    private com.tamagochi.tamagochi.service.invasion.StoryProgress story;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void useStory(com.tamagochi.tamagochi.service.invasion.StoryProgress story) {
        this.story = story;
    }

    /** 첫날 그린 알 속 밑그림 보관 (12/11 주인: 기기를 바꿔도 알이 남게). 없으면(테스트) 보관하지 않는다 */
    private com.tamagochi.tamagochi.repository.owndoodle.EggSketchRepository eggs;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void useEggs(com.tamagochi.tamagochi.repository.owndoodle.EggSketchRepository eggs) {
        this.eggs = eggs;
    }

    static final int SHOW_MAX_CHARS = 2_000_000;

    /** 첫날 그려 둔 알 속 밑그림 (없으면 null) */
    @Transactional(readOnly = true)
    public OwnDoodleViews.Egg egg(User user) {
        if (eggs == null) return null;
        return eggs.findByUserId(user.getId()).map(e -> new OwnDoodleViews.Egg(e.getSketch(), e.getShowImage())).orElse(null);
    }

    /** 첫날 그린 알 속 밑그림을 맡아 둔다 (다시 그리면 바꾼다). 그림은 만들지 않는다 */
    @Transactional
    public void keepEgg(User user, String sketch, String show) {
        if (sketch == null || !sketch.startsWith("data:image/") || show == null || !show.startsWith("data:image/")) throw new CodedException("NO_SKETCH", "밑그림이 없어요.");
        if (sketch.length() > SKETCH_MAX_CHARS || show.length() > SHOW_MAX_CHARS) throw new CodedException("SKETCH_TOO_BIG", "밑그림이 너무 커요.");
        if (eggs == null) return;
        LocalDateTime now = LocalDateTime.now(clock);
        EggSketch e = eggs.findByUserId(user.getId()).orElse(null);
        if (e == null) eggs.save(EggSketch.of(user.getId(), sketch, show, now));
        else e.keep(sketch, show, now);
    }

    /** 이 사람이 다음 한 마리에 내는 붉은 잉크 */
    private int priceFor(User user) {
        return story != null && story.freeDraw(user.getId()) ? 0 : price;
    }

    /**
     * 결제 전: 밑그림을 무엇으로 읽었는지 알려 준다 (한글 이름. 못 알아보면 null). 그린 사람이 보고 고칠 수 있다 (buy 의 kind).
     * 그림은 만들지 않는다. 하루 READS_PER_DAY 번까지
     */
    public OwnDoodleViews.Read read(User user, String sketchBase64) {
        if (sketchBase64 == null || sketchBase64.isBlank()) throw new CodedException("NO_SKETCH", "밑그림이 없어요.");
        if (sketchBase64.length() > SKETCH_MAX_CHARS) throw new CodedException("SKETCH_TOO_BIG", "밑그림이 너무 커요.");
        if (!painter.ready()) throw new CodedException("OWN_DOODLE_NOT_READY", "지금은 그릴 수 없어요. 잠시 뒤에 다시 해 주세요.");
        PetImage sketch;
        try { sketch = PetImage.fromBase64(sketchBase64); } catch (RuntimeException e) { throw new CodedException("NO_SKETCH", "밑그림을 읽지 못했어요."); }
        String day = user.getId() + ":" + java.time.LocalDate.now(clock);
        if (reads.merge(day, 1, Integer::sum) > READS_PER_DAY) throw new CodedException("OWN_DOODLE_READ_LIMIT", "오늘은 더 읽어 볼 수 없어요. 이름을 직접 적어 주세요.");
        if (reads.size() > 50_000) reads.keySet().removeIf(k -> !k.endsWith(":" + java.time.LocalDate.now(clock)));
        return new OwnDoodleViews.Read(painter.read(sketch));
    }

    /**
     * 값을 내고 밑그림에 숨을 불어넣는다. 붉은 잉크를 받은 다음에야 그림을 만든다.
     * requestId: 앱이 만든 요청 id. 같은 요청이 다시 오면(연결이 끊겨 다시 보냄) 값을 또 받지 않고 그 끄적이를 돌려준다
     */
    @Transactional
    public OwnDoodleViews.Item buy(User user, String sketchBase64, String requestId) {
        return buy(user, sketchBase64, requestId, null);
    }

    /** faction: 진영 (낙서 · 스케치의 색에 쓰인다. 없어도 된다) */
    @Transactional
    public OwnDoodleViews.Item buy(User user, String sketchBase64, String requestId, String faction) {
        return buy(user, sketchBase64, requestId, faction, null);
    }

    /** kind: 그린 사람이 확인 · 고친 이름 (read 의 답을 보고 정한 것. 없어도 된다: 그릴 때 그림을 보고 정한다) */
    @Transactional
    public OwnDoodleViews.Item buy(User user, String sketchBase64, String requestId, String faction, String kind) {
        if (kind != null && kind.trim().length() > 20) throw new CodedException("BAD_KIND", "이름이 너무 길어요.");
        if (requestId == null || !requestId.matches("[A-Za-z0-9_-]{8,40}")) throw new CodedException("BAD_REQUEST_ID", "요청 id 가 이상해요.");
        OwnDoodle again = doodles.findByUserIdAndRequestId(user.getId(), requestId).orElse(null);
        if (again != null) return view(again);
        if (sketchBase64 == null || sketchBase64.isBlank()) throw new CodedException("NO_SKETCH", "밑그림이 없어요.");
        if (sketchBase64.length() > SKETCH_MAX_CHARS) throw new CodedException("SKETCH_TOO_BIG", "밑그림이 너무 커요.");
        if (!painter.ready()) throw new CodedException("OWN_DOODLE_NOT_READY", "지금은 그릴 수 없어요. 잠시 뒤에 다시 해 주세요.");
        PetImage sketch;
        try { sketch = PetImage.fromBase64(sketchBase64); } catch (RuntimeException e) { throw new CodedException("NO_SKETCH", "밑그림을 읽지 못했어요."); }
        if (story != null && !story.opened(user.getId())) throw new CodedException("STORY_LOCKED", "사장을 이기면 그릴 수 있어요.");
        int cost = priceFor(user);
        if (cost > 0 && pointService.getWallet(user).getRedInk() < cost) throw new CodedException("NOT_ENOUGH_RED_INK", "붉은 잉크가 모자라요.");

        OwnDoodle d = OwnDoodle.bought(user.getId(), requestId, faction, kind, cost, LocalDateTime.now(clock));
        d.keepSketch(store.enabled() ? store.put(d.getPublicId(), "sketch", sketch) : null, sketchBase64);
        doodles.save(d);
        // 값은 끄적이 하나에 한 번만 (point_transaction 의 고유 키)
        if (cost > 0) pointService.useRedInk(user, cost, "own-doodle-" + d.getPublicId());
        if (eggs != null) eggs.deleteByUserId(user.getId());   // 숨을 불어넣었다: 알이 깨어났다
        log.info("나만의 끄적이 - 값을 받음: user={}, doodle={}, 붉은 잉크 {}{}", user.getId(), d.getPublicId(), cost, cost == 0 ? " (쓰러진 스타팅이 남긴 알: 값 없음)" : "");
        paintAfterCommit(d.getPublicId());
        return view(d);
    }

    /** 그리다 실패한 끄적이를 다시 그린다 (값은 다시 받지 않는다) */
    @Transactional
    public OwnDoodleViews.Item retry(User user, String publicId) {
        OwnDoodle d = mine(user, publicId);
        if (!OwnDoodle.FAILED.equals(d.getStatus())) return view(d);
        if (d.getAttempts() >= MAX_ATTEMPTS) throw new CodedException("OWN_DOODLE_STUCK", "계속 실패하고 있어요. 문의해 주시면 바로 도와 드릴게요.");
        if (!painter.ready()) throw new CodedException("OWN_DOODLE_NOT_READY", "지금은 그릴 수 없어요. 잠시 뒤에 다시 해 주세요.");
        d.retry();
        paintAfterCommit(d.getPublicId());
        return view(d);
    }

    /**
     * 그린 끄적이를 지금의 알에 데려온다 (값 없이, 몇 번이든). 알일 때만 된다: 잡혀간 뒤 · 떠난 뒤의 새 알.
     * 세 단계의 그림 키를 알에 적어 둬서, 깨어나고 자랄 때 그릴 것이 없다
     */
    @Transactional
    public Tamagotchi adopt(User user, String publicId) {
        return adopt(user, publicId, false);
    }

    /**
     * replace: 지금 키우는 끄적이와 헤어지고 바로 데려온다 (알이 아니어도 된다: 지금 끄적이를 새 알로 돌린 다음 데려온다).
     * 값을 낸 사람이 잡혀갈 때까지 기다리지 않게 하려는 것이다. 탑 원정 중에는 안 된다 (TamagotchiService.reset 이 막는다)
     */
    @Transactional
    public Tamagotchi adopt(User user, String publicId, boolean replace) {
        OwnDoodle d = mine(user, publicId);
        if (!d.isReady()) throw new CodedException("OWN_DOODLE_NOT_READY", "아직 그리는 중이에요.");
        Tamagotchi pet = pets.findActiveByUserId(user.getId()).orElseThrow(() -> new IllegalStateException("다마고치가 존재하지 않습니다."));
        if (replace && pet.getEvolutionStage() != com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage.EGG) pet = restarter.apply(user);
        pet.adoptOwnDoodle(d);
        log.info("나만의 끄적이 - 데려옴: user={}, pet={}, doodle={}", user.getId(), pet.getPublicId(), d.getPublicId());
        return pet;
    }

    /**
     * 다 그린 끄적이의 세 단계 옆모습을 그림째로 (BABY · CHILD · ADULT → data URL). 앱이 데려올 때 기기에 넣는다:
     * 앱이 CDN 에서 직접 받으면 다른 출처라 기기에 넣지 못할 수 있어서 서버가 받아 넘긴다 (원본 밑그림을 주는 것과 같은 길)
     */
    @Transactional(readOnly = true)
    public java.util.Map<String, String> sides(User user, String publicId) {
        OwnDoodle d = mine(user, publicId);
        if (!d.isReady()) throw new CodedException("OWN_DOODLE_NOT_READY", "아직 그리는 중이에요.");
        java.util.Map<String, String> out = new java.util.LinkedHashMap<>();
        for (String stage : OwnDoodle.STAGES) {
            String key = d.key(stage);
            byte[] bytes = fetcher.apply(key);
            if (bytes == null || bytes.length == 0) throw new CodedException("OWN_DOODLE_IMAGE_MISSING", "그림을 받아 오지 못했어요. 잠시 뒤에 다시 해 주세요.");
            out.put(stage.toUpperCase(), "data:" + (key.endsWith(".png") ? "image/png" : "image/jpeg") + ";base64," + java.util.Base64.getEncoder().encodeToString(bytes));
        }
        return out;
    }

    // ── 그리는 쪽(OwnDoodlePainter)이 부른다 ──

    /** 그릴 것: 밑그림과 아직 없는 그림 자리. 그릴 것이 없으면(다 그렸다 · 그리는 중이 아니다) 빈 값 */
    @Transactional(readOnly = true)
    public java.util.Optional<OwnDoodleViews.Job> job(String publicId) {
        OwnDoodle d = doodles.findByPublicId(publicId).orElse(null);
        if (d == null || !OwnDoodle.PAINTING.equals(d.getStatus())) return java.util.Optional.empty();
        List<String> have = new ArrayList<>(OwnDoodle.SLOTS);
        have.removeAll(d.missing());
        return java.util.Optional.of(new OwnDoodleViews.Job(d.getPublicId(), d.getUserId(), d.getSketchKey(), d.getSketchData(), d.missing(),
                have.stream().collect(java.util.stream.Collectors.toMap(s -> s, d::key)), d.getKind(), d.getFaction()));
    }

    /** 그림 한 장을 올렸다 (옆모습이면 바라보는 쪽도). 그리다 멈춰도 여기까지는 남는다 */
    @Transactional
    public void painted(String publicId, String slot, String key, String facing) {
        OwnDoodle d = doodles.findByPublicId(publicId).orElseThrow();
        d.keep(slot, key);
        if (OwnDoodle.STAGES.contains(slot) && facing != null) d.keepFacing(slot, facing);
    }

    @Transactional
    public void named(String publicId, String kind) {
        doodles.findByPublicId(publicId).ifPresent(d -> d.keepKind(kind));
    }

    @Transactional
    public void finished(String publicId) {
        OwnDoodle d = doodles.findByPublicId(publicId).orElseThrow();
        d.ready(LocalDateTime.now(clock));
        log.info("나만의 끄적이 - 다 그림: doodle={}, 시도 {}번", publicId, d.getAttempts());
    }

    @Transactional
    public void failed(String publicId, String reason) {
        doodles.findByPublicId(publicId).ifPresent(d -> {
            d.failed(reason);
            log.warn("나만의 끄적이 - 그리다 멈춤: doodle={}, 남은 그림 {}, 까닭: {}", publicId, d.missing(), reason);
        });
    }

    // ── 안쪽 ──

    private OwnDoodle mine(User user, String publicId) {
        OwnDoodle d = publicId == null ? null : doodles.findByPublicId(publicId).orElse(null);
        if (d == null || !d.getUserId().equals(user.getId())) throw new CodedException("OWN_DOODLE_NOT_FOUND", "그런 끄적이가 없어요.");
        return d;
    }

    /** 값을 받은 것이 확정된 뒤에(커밋 뒤) 그리기를 시작한다: 되돌려진 요청으로 그림을 만들지 않는다 */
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
        return new OwnDoodleViews.Item(d.getPublicId(), d.getStatus(), d.getKind(), url(d.getSketchKey()), looks,
                OwnDoodle.SLOTS.size() - d.missing().size(), OwnDoodle.SLOTS.size(), OwnDoodle.FAILED.equals(d.getStatus()) && d.getAttempts() < MAX_ATTEMPTS);
    }

    private String url(String key) {
        return key == null ? null : store.url(key).orElse(null);
    }
}
