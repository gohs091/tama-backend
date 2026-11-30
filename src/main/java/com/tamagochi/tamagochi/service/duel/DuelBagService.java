package com.tamagochi.tamagochi.service.duel;

import com.tamagochi.tamagochi.domain.duel.DuelBag;
import com.tamagochi.tamagochi.domain.sticker.StickerCatalog;
import com.tamagochi.tamagochi.domain.sticker.StickerStock;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.exception.CodedException;
import com.tamagochi.tamagochi.repository.duel.DuelBagRepository;
import com.tamagochi.tamagochi.repository.sticker.StickerStockRepository;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
import com.tamagochi.tamagochi.service.duel.DuelViews.Bag;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 듀얼 가방 (GET · PUT /api/duel/bag): 끄적이마다 주머니 다섯과 작전 하나 (duel_bag).
 * 저장할 때 서버가 보는 것은 셋뿐이다: 스티커 표에 있는 id 인가, 그 사람이 가진 스티커인가(sticker_stock),
 * 같은 스티커를 가진 수보다 많이 넣지 않았나 (스티커는 사람마다 한 장이라 같은 스티커는 한 번).
 * 몸 전용 · 연필심 합 · 빈 칸 같은 나머지 가방 규칙은 프론트 규칙이 바뀔 수 있어 막지 않는다.
 * 듀얼(tamagotchi.duel.enabled)과 스티커(tamagotchi.sticker.enabled)가 둘 다 켜져 있을 때만 만들어진다.
 */
@Slf4j
@Service
@ConditionalOnProperty(name = {"tamagotchi.duel.enabled", "tamagotchi.sticker.enabled"}, havingValue = "true")
public class DuelBagService {

    /** 작전 프리셋 id 의 꼴 (목록은 보지 않는다: 프론트가 늘릴 수 있다) */
    static final Pattern PLAN = Pattern.compile("[A-Za-z0-9_-]{1,20}");
    /** 사람마다 가진 장 수: 스티커는 한 번 얻으면 한 장이고 겹친 것은 별가루가 된다 (StickerStock) */
    static final int OWNED_PER_STICKER = 1;

    private final TamagotchiRepository tamagotchiRepository;
    private final DuelBagRepository bagRepository;
    private final StickerStockRepository stockRepository;
    private final StickerCatalog catalog;
    private final Clock clock;
    private final TransactionTemplate tx;

    public DuelBagService(TamagotchiRepository tamagotchiRepository, DuelBagRepository bagRepository,
                          StickerStockRepository stockRepository, StickerCatalog catalog, Clock clock,
                          PlatformTransactionManager txManager) {
        this.tamagotchiRepository = tamagotchiRepository;
        this.bagRepository = bagRepository;
        this.stockRepository = stockRepository;
        this.catalog = catalog;
        this.clock = clock;
        this.tx = new TransactionTemplate(txManager);
    }

    /** 지금 끄적이의 가방 (저장한 적이 없으면 빈 가방). 아무것도 쓰지 않는다 */
    public Bag get(User user) {
        String petId = currentPetId(user);
        return bagRepository.findByPetPublicId(petId).map(DuelBagService::view).orElseGet(() -> empty(petId));
    }

    /** 가방을 통째로 바꾼다. petId 를 주면 지금 끄적이여야 한다. 거절하면 아무것도 바뀌지 않는다 */
    public Bag put(User user, String petId, List<String> pockets, String plan) {
        String current = currentPetId(user);
        if (petId != null && !petId.isBlank() && !petId.equals(current)) {
            throw new CodedException("NOT_MY_PET", "지금 키우는 끄적이의 가방만 바꿀 수 있어요.");
        }
        List<String> clean = check(user.getId(), pockets);
        String planId = cleanPlan(plan);
        try {
            return save(user.getId(), current, clean, planId);
        } catch (DataIntegrityViolationException e) {
            // 같은 끄적이의 첫 저장이 둘 겹쳤다: 먼저 생긴 줄을 바꾼다
            return save(user.getId(), current, clean, planId);
        }
    }

    private Bag save(Long userId, String petId, List<String> pockets, String planId) {
        return tx.execute(st -> {
            LocalDateTime now = LocalDateTime.now(clock);
            DuelBag bag = bagRepository.findByPetPublicId(petId).orElseGet(() -> new DuelBag(userId, petId, now));
            bag.replace(pockets, planId, now);
            DuelBag saved = bagRepository.saveAndFlush(bag);
            log.info("듀얼 가방 저장 - user: {}, pet: {}, pockets: {}, plan: {}", userId, petId, pockets, planId);
            return view(saved);
        });
    }

    private List<String> check(Long userId, List<String> pockets) {
        if (pockets == null || pockets.size() != DuelBag.SIZE) {
            throw new CodedException("BAD_BAG", "주머니는 다섯 개예요.");
        }
        List<String> clean = new ArrayList<>(DuelBag.SIZE);
        for (String p : pockets) clean.add(p == null || p.isBlank() ? null : p.trim());
        for (String id : clean) {
            if (id != null && catalog.sticker(id).isEmpty()) {
                throw new CodedException("UNKNOWN_STICKER", "없는 스티커예요.");
            }
        }
        Set<String> owned = stockRepository.findByUserId(userId).stream().map(StickerStock::getStickerId).collect(Collectors.toSet());
        Map<String, Integer> count = new HashMap<>();
        for (String id : clean) {
            if (id == null) continue;
            if (!owned.contains(id)) throw new CodedException("NOT_OWNED", "가지지 않은 스티커는 넣을 수 없어요.");
            if (count.merge(id, 1, Integer::sum) > OWNED_PER_STICKER) {
                throw new CodedException("TOO_MANY", "같은 스티커는 가진 수만큼만 넣을 수 있어요.");
            }
        }
        return clean;
    }

    private static String cleanPlan(String plan) {
        if (plan == null || plan.isBlank()) return null;
        String p = plan.trim();
        if (!PLAN.matcher(p).matches()) throw new CodedException("BAD_PLAN", "작전을 알 수 없어요.");
        return p;
    }

    private String currentPetId(User user) {
        Tamagotchi pet = tamagotchiRepository.findActiveByUserId(user.getId()).orElse(null);
        if (pet == null || pet.getPublicId() == null) throw new CodedException("NO_PET", "지금 키우는 끄적이가 없어요.");
        return pet.getPublicId();
    }

    private static Bag view(DuelBag b) {
        return new Bag(b.getPetPublicId(), b.pockets(), b.getPlanId(), true, b.getUpdatedAt());
    }

    private static Bag empty(String petId) {
        return new Bag(petId, new ArrayList<>(Collections.nCopies(DuelBag.SIZE, null)), null, false, null);
    }
}
