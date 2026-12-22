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

@Slf4j
@Service
@ConditionalOnProperty(name = {"tamagotchi.duel.enabled", "tamagotchi.sticker.enabled"}, havingValue = "true")
public class DuelBagService {
    static final Pattern PLAN = Pattern.compile("[A-Za-z0-9_-]{1,20}");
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

    public Bag get(User user) {
        String petId = currentPetId(user);
        return bagRepository.findByPetPublicId(petId).map(DuelBagService::view).orElseGet(() -> empty(petId));
    }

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
                throw new CodedException("UNKNOWN_STICKER", "없는 계책이에요.");
            }
        }
        Set<String> owned = stockRepository.findByUserId(userId).stream().map(StickerStock::getStickerId).collect(Collectors.toSet());
        Map<String, Integer> count = new HashMap<>();
        for (String id : clean) {
            if (id == null) continue;
            if (!owned.contains(id)) throw new CodedException("NOT_OWNED", "가지지 않은 계책은 넣을 수 없어요.");
            if (count.merge(id, 1, Integer::sum) > OWNED_PER_STICKER) {
                throw new CodedException("TOO_MANY", "같은 계책은 가진 수만큼만 넣을 수 있어요.");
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
