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

@Slf4j
@Service
@ConditionalOnProperty(name = "tamagotchi.own-doodle.enabled", havingValue = "true")
public class InkLookService {
    static final int MAX_ATTEMPTS = 6;
    public static final String RES = "res:";

    private final InkLookRepository looks;
    private final TamagotchiRepository pets;
    private final OwnDoodleRepository doodles;
    private final PointService pointService;
    private final PetImageStore store;
    private final InkLookPainter painter;
    private final com.tamagochi.tamagochi.service.storage.PetImageFetcher fetcher;
    private final Clock clock;
    private final int price;

    public InkLookService(InkLookRepository looks, TamagotchiRepository pets, OwnDoodleRepository doodles, PointService pointService, PetImageStore store,
                          InkLookPainter painter, com.tamagochi.tamagochi.service.storage.PetImageFetcher fetcher, Clock clock, @Value("${tamagotchi.ink-look.price:5}") int price) {
        this.looks = looks;
        this.pets = pets;
        this.doodles = doodles;
        this.pointService = pointService;
        this.store = store;
        this.painter = painter;
        this.fetcher = fetcher;
        this.clock = clock;
        this.price = price;
    }

    @Transactional(readOnly = true)
    public InkLookViews.Offer offer(User user) {
        Tamagotchi pet = pets.findActiveByUserId(user.getId()).orElse(null);
        String stage = nextStage(pet), ink = pet == null ? null : inkOf(pet);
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

    @Transactional
    public InkLookViews.Look buy(User user) {
        Tamagotchi pet = pets.findActiveByUserId(user.getId()).orElseThrow(() -> new CodedException("INK_LOOK_NOT_NOW", "지금은 잉크를 바를 수 없어요."));
        String stage = nextStage(pet);
        if (stage == null) throw new CodedException("INK_LOOK_NOT_NOW", "지금은 잉크를 바를 수 없어요.");
        String ink = inkOf(pet);
        if (ink == null) throw new CodedException("INK_LOOK_NO_INK", "바를 잉크를 먼저 골라 주세요.");
        String owner = ownerKey(pet);
        InkLook have = looks.findByUserIdAndOwnerKeyAndStageAndInkId(user.getId(), owner, stage, ink).orElse(null);
        if (have != null) {
            if (have.isReady()) choose(pet, have);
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
            OwnDoodle d = doodles.findByPublicId(pet.getOwnDoodleId()).filter(x -> x.getUserId().equals(user.getId()) && x.key(prev) != null)
                    .orElseThrow(() -> new CodedException("INK_LOOK_NOT_NOW", "끄적이의 그림을 찾지 못했어요."));
            origin = d.getSketchKey() != null ? d.getSketchKey() : d.key("baby");
            base = d.key(prev);
            kind = d.getKind();
        }
        String worn = "adult".equals(stage) ? pet.lookId("child") : null;
        if (worn != null) {
            String wornSide = looks.findByPublicId(worn).filter(l -> l.getUserId().equals(user.getId()) && l.isReady()).map(InkLook::getSideKey).orElse(null);
            if (wornSide != null) base = wornSide;
        }

        InkLook l = InkLook.bought(user.getId(), owner, stage, ink, origin, base, kind, pet.getFaction(), price, LocalDateTime.now(clock));
        looks.save(l);
        pointService.useRedInk(user, price, "ink-look-" + l.getPublicId());
        log.info("잉크 진화 - 값을 받음: user={}, {} {} + {} → look={}, 붉은 잉크 {}", user.getId(), owner, stage, ink, l.getPublicId(), price);
        paintAfterCommit(l.getPublicId());
        return view(l);
    }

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

    @Transactional
    public InkLookViews.Offer plain(User user) {
        pets.findActiveByUserId(user.getId()).ifPresent(Tamagotchi::dropInkLook);
        return offer(user);
    }

    @Transactional(readOnly = true)
    public Map<String, String> image(User user, String publicId) {
        InkLook l = mine(user, publicId);
        if (!l.isReady()) throw new CodedException("INK_LOOK_NOT_READY", "아직 그리는 중이에요.");
        byte[] bytes = fetcher.fetch(l.getSideKey());
        if (bytes == null || bytes.length == 0) throw new CodedException("INK_LOOK_IMAGE_MISSING", "그림을 받아 오지 못했어요. 잠시 뒤에 다시 해 주세요.");
        Map<String, String> out = new LinkedHashMap<>();
        out.put("stage", l.getStage().toUpperCase());
        out.put("image", "data:" + (l.getSideKey().endsWith(".png") ? "image/png" : "image/jpeg") + ";base64," + java.util.Base64.getEncoder().encodeToString(bytes));
        out.put("facing", l.getFacing());
        return out;
    }

    @Transactional(readOnly = true)
    public Optional<InkLookViews.Job> job(String publicId) {
        InkLook l = looks.findByPublicId(publicId).orElse(null);
        if (l == null || !InkLook.PAINTING.equals(l.getStatus())) return Optional.empty();
        return Optional.of(new InkLookViews.Job(l.getPublicId(), l.getStage(), l.getInkId(), l.getOriginRef(), l.getBaseRef(), l.getKind(), l.getFaction(), l.missing(), l.getSideKey()));
    }

    @Transactional
    public void painted(String publicId, String slot, String key, String facing) {
        InkLook l = looks.findByPublicId(publicId).orElseThrow();
        l.keep(slot, key);
        if ("side".equals(slot) && facing != null) l.keepFacing(facing);
    }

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

    static String nextStage(Tamagotchi pet) {
        if (pet == null || !pet.isReadyMade() || pet.isDead()) return null;
        return pet.getEvolutionStage() == EvolutionStage.BABY ? "child" : pet.getEvolutionStage() == EvolutionStage.CHILD ? "adult" : null;
    }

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
