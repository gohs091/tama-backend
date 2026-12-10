package com.tamagochi.tamagochi.service.inklook;

import com.tamagochi.tamagochi.domain.inklook.InkLook;
import com.tamagochi.tamagochi.domain.land.LandCatalog;
import com.tamagochi.tamagochi.domain.owndoodle.OwnDoodle;
import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage;
import com.tamagochi.tamagochi.domain.tamagotchi.StarterCatalog;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.exception.CodedException;
import com.tamagochi.tamagochi.repository.inklook.InkLookRepository;
import com.tamagochi.tamagochi.repository.owndoodle.OwnDoodleRepository;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
import com.tamagochi.tamagochi.service.point.PointService;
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
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

/**
 * 잉크를 발라 진화하기 (스타팅 · 나만의 끄적이). 2026-12-06 · 12-07 주인:
 * 값은 따로 붉은 잉크 5개, 그리기 전에 받는다. 한 번 그린 모습은 저장해 두고 같은 끄적이 · 같은 단계 · 같은 잉크면 값 없이 그대로 다시 입는다.
 * <ol>
 *   <li>앱이 잉크를 넣고(있던 잉크 한 칸: InkLoadoutService) buy 를 부른다 → 없던 모습이면 값을 받고 그리기 시작, 있던 모습이면 값 없이 고른다</li>
 *   <li>다 그리면(또는 있던 모습을 고르면) 끄적이에게 "다음 진화에 이 모습" 이라고 적어 둔다 (Tamagotchi.keepInkLook)</li>
 *   <li>진화하는 순간 끄적이가 그 모습을 입는다 (Tamagotchi.evolve 가 맡아 둔 그림을 쓴다). 그대로 자라려면 plain 으로 지운다</li>
 * </ol>
 * 나만의 끄적이와 같은 스위치(tamagotchi.own-doodle.enabled)를 쓴다: 값을 내고 그림을 만드는 일은 한 스위치로 켜고 끈다.
 */
@Slf4j
@Service
@ConditionalOnProperty(name = "tamagotchi.own-doodle.enabled", havingValue = "true")
public class InkLookService {

    /** 한 모습을 다시 그려 볼 수 있는 횟수 (처음 것 포함). 넘으면 고객 문의로 */
    static final int MAX_ATTEMPTS = 6;
    /** 서버에 든 스타팅 그림을 가리키는 머리 (InkLook 의 originRef · baseRef) */
    public static final String RES = "res:";

    private final InkLookRepository looks;
    private final TamagotchiRepository pets;
    private final OwnDoodleRepository doodles;
    private final PointService pointService;
    private final PetImageStore store;
    private final InkLookPainter painter;
    private final Clock clock;
    private final int price;

    /** 저장소의 그림을 받아 온다 (키 → 바이트. PetImageFetcher). 테스트는 다른 것을 끼운다 */
    private Function<String, byte[]> fetcher = key -> null;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void useFetcher(com.tamagochi.tamagochi.service.storage.PetImageFetcher petImageFetcher) {
        this.fetcher = petImageFetcher::fetch;
    }

    void useFetcher(Function<String, byte[]> fetcher) {
        this.fetcher = fetcher;
    }

    public InkLookService(InkLookRepository looks, TamagotchiRepository pets, OwnDoodleRepository doodles, PointService pointService, PetImageStore store,
                          InkLookPainter painter, Clock clock, @Value("${tamagotchi.ink-look.price:5}") int price) {
        this.looks = looks;
        this.pets = pets;
        this.doodles = doodles;
        this.pointService = pointService;
        this.store = store;
        this.painter = painter;
        this.clock = clock;
        this.price = price;
    }

    /** 이야기 (1부 동안 스타팅의 잉크 진화를 잠근다). 없으면(테스트) 잠그지 않는다 */
    private com.tamagochi.tamagochi.service.invasion.StoryProgress story;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void useStory(com.tamagochi.tamagochi.service.invasion.StoryProgress story) {
        this.story = story;
    }

    private boolean locked(User user, Tamagotchi pet) {
        return story != null && pet != null && pet.isStarter() && !story.opened(user.getId());
    }

    /** 지금 끄적이가 잉크를 발라 자랄 수 있나 · 값 · 있던 모습 · 입고 있는 모습 */
    @Transactional(readOnly = true)
    public InkLookViews.Offer offer(User user) {
        Tamagotchi pet = pets.findActiveByUserId(user.getId()).orElse(null);
        // 1부(사장을 이기기 전)의 스타팅에게는 바를 자리를 내지 않는다: 앱은 묻지 않고 그대로 자란다
        String stage = locked(user, pet) ? null : nextStage(pet), ink = pet == null ? null : inkOf(pet);
        InkLook have = stage == null || ink == null ? null : looks.findByUserIdAndOwnerKeyAndStageAndInkId(user.getId(), ownerKey(pet), stage, ink).orElse(null);
        Map<String, InkLookViews.Look> wearing = new LinkedHashMap<>();
        if (pet != null) {
            for (String st : InkLook.STAGES) {
                String id = pet.lookId(st);
                if (id != null) looks.findByPublicId(id).filter(l -> l.getUserId().equals(user.getId())).ifPresent(l -> wearing.put(st, view(l)));
            }
        }
        boolean chosen = have != null && have.getPublicId().equals(pet.getPendingLookId());
        return new InkLookViews.Offer(price, painter.ready(), stage, ink, have == null ? null : view(have), chosen, wearing);
    }

    /**
     * 넣어 둔 잉크를 발라 다음 단계의 모습을 받는다. 없던 모습이면 붉은 잉크를 받은 다음에야 그리고, 있던 모습이면 값 없이 고른다.
     * 같은 요청이 겹쳐 와도 값은 한 번이다: 모습은 (사람, 끄적이, 단계, 잉크)에 한 벌뿐이고, 값의 키는 그 모습의 id 다
     */
    @Transactional
    public InkLookViews.Look buy(User user) {
        Tamagotchi pet = pets.findActiveByUserId(user.getId()).orElseThrow(() -> new CodedException("INK_LOOK_NOT_NOW", "지금은 잉크를 바를 수 없어요."));
        if (locked(user, pet)) throw new CodedException("STORY_LOCKED", "사장을 이기면 잉크를 바를 수 있어요.");
        String stage = nextStage(pet);
        if (stage == null) throw new CodedException("INK_LOOK_NOT_NOW", "지금은 잉크를 바를 수 없어요.");
        String ink = inkOf(pet);
        if (ink == null) throw new CodedException("INK_LOOK_NO_INK", "바를 잉크를 먼저 골라 주세요.");
        String owner = ownerKey(pet);
        InkLook have = looks.findByUserIdAndOwnerKeyAndStageAndInkId(user.getId(), owner, stage, ink).orElse(null);
        if (have != null) {
            if (have.isReady()) choose(pet, have);   // 전에 그려 둔 모습: 값 없이 그대로
            return view(have);
        }
        if (!painter.ready()) throw new CodedException("INK_LOOK_NOT_READY", "지금은 그릴 수 없어요. 잠시 뒤에 다시 해 주세요.");
        if (pointService.getWallet(user).getRedInk() < price) throw new CodedException("NOT_ENOUGH_RED_INK", "붉은 잉크가 모자라요.");

        String prev = "child".equals(stage) ? "baby" : "child";
        String origin, base, kind;
        if (pet.isStarter()) {
            origin = starterRef(pet.getStarterId(), "baby");
            base = starterRef(pet.getStarterId(), prev);
            kind = StarterCatalog.find(pet.getStarterId()).map(StarterCatalog.Starter::kind).orElse(null);
        } else {
            OwnDoodle d = doodles.findByPublicId(pet.getOwnDoodleId()).filter(x -> x.getUserId().equals(user.getId()) && x.isReady())
                    .orElseThrow(() -> new CodedException("INK_LOOK_NOT_NOW", "끄적이의 그림을 찾지 못했어요."));
            origin = d.getSketchKey() != null ? d.getSketchKey() : d.key("baby");
            base = d.key(prev);
            kind = d.getKind();
        }
        // 스케치를 잉크 모습으로 입고 있으면 완성작은 그 모습에서 자란다
        String worn = "adult".equals(stage) ? pet.lookId("child") : null;
        if (worn != null) {
            String wornSide = looks.findByPublicId(worn).filter(l -> l.getUserId().equals(user.getId()) && l.isReady()).map(InkLook::getSideKey).orElse(null);
            if (wornSide != null) base = wornSide;
        }

        InkLook l = InkLook.bought(user.getId(), owner, stage, ink, origin, base, kind, pet.getFaction(), price, LocalDateTime.now(clock));
        looks.save(l);
        // 값은 모습 하나에 한 번만 (point_transaction 의 고유 키)
        pointService.useRedInk(user, price, "ink-look-" + l.getPublicId());
        log.info("잉크 진화 - 값을 받음: user={}, {} {} + {} → look={}, 붉은 잉크 {}", user.getId(), owner, stage, ink, l.getPublicId(), price);
        paintAfterCommit(l.getPublicId());
        return view(l);
    }

    /** 그리다 실패한 모습을 다시 그린다 (값은 다시 받지 않는다) */
    @Transactional
    public InkLookViews.Look retry(User user, String publicId) {
        InkLook l = mine(user, publicId);
        if (!InkLook.FAILED.equals(l.getStatus())) return view(l);
        if (l.getAttempts() >= MAX_ATTEMPTS) throw new CodedException("INK_LOOK_STUCK", "계속 실패하고 있어요. 문의해 주시면 바로 도와 드릴게요.");
        if (!painter.ready()) throw new CodedException("INK_LOOK_NOT_READY", "지금은 그릴 수 없어요. 잠시 뒤에 다시 해 주세요.");
        l.retry();
        paintAfterCommit(l.getPublicId());
        return view(l);
    }

    /** 잉크 모습을 입지 않기로 한다: 다음 진화는 원래 모습으로 자란다. 그려 둔 모습은 그대로 남는다 (다음에 값 없이 다시 고를 수 있다) */
    @Transactional
    public InkLookViews.Offer plain(User user) {
        pets.findActiveByUserId(user.getId()).ifPresent(Tamagotchi::dropInkLook);
        return offer(user);
    }

    /** 다 그린 모습의 옆모습을 그림째로 (data URL). 앱이 진화할 때 기기에 넣는다 (다른 출처의 그림은 기기에 넣지 못할 수 있어 서버가 받아 넘긴다) */
    @Transactional(readOnly = true)
    public Map<String, String> image(User user, String publicId) {
        InkLook l = mine(user, publicId);
        if (!l.isReady()) throw new CodedException("INK_LOOK_NOT_READY", "아직 그리는 중이에요.");
        byte[] bytes = fetcher.apply(l.getSideKey());
        if (bytes == null || bytes.length == 0) throw new CodedException("INK_LOOK_IMAGE_MISSING", "그림을 받아 오지 못했어요. 잠시 뒤에 다시 해 주세요.");
        Map<String, String> out = new LinkedHashMap<>();
        out.put("stage", l.getStage().toUpperCase());
        out.put("image", "data:" + (l.getSideKey().endsWith(".png") ? "image/png" : "image/jpeg") + ";base64," + java.util.Base64.getEncoder().encodeToString(bytes));
        out.put("facing", l.getFacing());
        return out;
    }

    // ── 그리는 쪽(InkLookPainter)이 부른다 ──

    /** 그릴 것. 그릴 것이 없으면(다 그렸다 · 그리는 중이 아니다) 빈 값 */
    @Transactional(readOnly = true)
    public Optional<InkLookViews.Job> job(String publicId) {
        InkLook l = looks.findByPublicId(publicId).orElse(null);
        if (l == null || !InkLook.PAINTING.equals(l.getStatus())) return Optional.empty();
        return Optional.of(new InkLookViews.Job(l.getPublicId(), l.getStage(), l.getInkId(), l.getOriginRef(), l.getBaseRef(), l.getKind(), l.getFaction(), l.missing(), l.getSideKey()));
    }

    /** 그림 한 장을 올렸다 (옆모습이면 바라보는 쪽도). 그리다 멈춰도 여기까지는 남는다 */
    @Transactional
    public void painted(String publicId, String slot, String key, String facing) {
        InkLook l = looks.findByPublicId(publicId).orElseThrow();
        l.keep(slot, key);
        if ("side".equals(slot) && facing != null) l.keepFacing(facing);
    }

    /** 다 그렸다. 그 끄적이가 아직 그 잉크를 넣은 채 그 단계를 기다리고 있으면 다음 진화에 이 모습을 입기로 한다 */
    @Transactional
    public void finished(String publicId) {
        InkLook l = looks.findByPublicId(publicId).orElseThrow();
        l.ready(LocalDateTime.now(clock));
        Tamagotchi pet = pets.findActiveByUserId(l.getUserId()).orElse(null);
        boolean wanted = pet != null && l.getStage().equals(nextStage(pet)) && l.getOwnerKey().equals(ownerKey(pet)) && l.getInkId().equals(inkOf(pet));
        if (wanted) choose(pet, l);
        log.info("잉크 진화 - 다 그림: look={}, 시도 {}번{}", publicId, l.getAttempts(), wanted ? "" : " (끄적이가 바뀌었거나 잉크를 바꿨다: 보관만 한다)");
    }

    @Transactional
    public void failed(String publicId, String reason) {
        looks.findByPublicId(publicId).ifPresent(l -> {
            l.failed(reason);
            log.warn("잉크 진화 - 그리다 멈춤: look={}, 남은 그림 {}, 까닭: {}", publicId, l.missing(), reason);
        });
    }

    // ── 안쪽 ──

    /** 이 끄적이가 잉크를 발라 될 수 있는 다음 단계 (child · adult). 그림이 다 있는 끄적이(스타팅 · 나만의 끄적이)의 낙서 · 스케치만 */
    static String nextStage(Tamagotchi pet) {
        if (pet == null || !pet.isReadyMade() || pet.isDead()) return null;
        return pet.getEvolutionStage() == EvolutionStage.BABY ? "child" : pet.getEvolutionStage() == EvolutionStage.CHILD ? "adult" : null;
    }

    /** 넣어 둔 잉크 (한 칸. 예전 데이터면 첫 계열 칸). 모르는 잉크는 없는 것으로 본다 */
    static String inkOf(Tamagotchi pet) {
        String id = pet.getInkMain() != null ? pet.getInkMain() : pet.getInkFamily1();
        return id != null && LandCatalog.ink(id).isPresent() ? id : null;
    }

    static String ownerKey(Tamagotchi pet) {
        return pet.isStarter() ? pet.getStarterId() : "own:" + pet.getOwnDoodleId();
    }

    static String starterRef(String starterId, String stage) {
        return RES + "starters/" + starterId + "/" + stage + ".png";
    }

    private void choose(Tamagotchi pet, InkLook l) {
        pet.keepInkLook(l.getStage(), l.getPublicId(), l.getSideKey(), l.getFacing());
    }

    private InkLook mine(User user, String publicId) {
        InkLook l = publicId == null ? null : looks.findByPublicId(publicId).orElse(null);
        if (l == null || !l.getUserId().equals(user.getId())) throw new CodedException("INK_LOOK_NOT_FOUND", "그런 모습이 없어요.");
        return l;
    }

    /** 값을 받은 것이 확정된 뒤에(커밋 뒤) 그리기를 시작한다: 되돌려진 요청으로 그림을 만들지 않는다 */
    private void paintAfterCommit(String publicId) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) { painter.paint(publicId); return; }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                try { painter.paint(publicId); } catch (RuntimeException e) { log.error("잉크 진화 - 그리기를 시작하지 못함: look={}", publicId, e); }
            }
        });
    }

    private InkLookViews.Look view(InkLook l) {
        return new InkLookViews.Look(l.getPublicId(), l.getStage(), l.getInkId(), l.getStatus(), InkLook.SLOTS.size() - l.missing().size(), InkLook.SLOTS.size(),
                InkLook.FAILED.equals(l.getStatus()) && l.getAttempts() < MAX_ATTEMPTS, url(l.getSideKey()), url(l.getBackKey()), url(l.getThumbKey()), l.getFacing());
    }

    private String url(String key) {
        return key == null ? null : store.url(key).orElse(null);
    }
}
