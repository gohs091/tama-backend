package com.tamagochi.tamagochi.service.tamagotchi;

import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionRules;
import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.exception.CodedException;
import com.tamagochi.tamagochi.service.owndoodle.OwnDoodleService;
import com.tamagochi.tamagochi.service.point.PointService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class EvolutionInk {

    private final PointService pointService;
    private final ObjectProvider<OwnDoodleService> ownDoodles;

    public EvolutionInk(PointService pointService, ObjectProvider<OwnDoodleService> ownDoodles) {
        this.pointService = pointService;
        this.ownDoodles = ownDoodles;
    }

    static String key(Tamagotchi pet, EvolutionStage next) {
        String id = pet.getPublicId() != null ? pet.getPublicId() : "id" + pet.getId();
        return "evolve-ink-" + id + "-" + next.name();
    }

    static int price(User user, Tamagotchi pet, EvolutionStage next) {
        if (com.tamagochi.tamagochi.domain.auth.StoreUsers.is(user)) return 0;
        return pet.evolveInk(next);
    }

    public void pay(User user, Tamagotchi pet, EvolutionStage next) {
        int price = price(user, pet, next);
        if (price <= 0) return;
        if (pointService.getWallet(user).getBalance() < price) throw new CodedException("NOT_ENOUGH_INK", "진화하려면 잉크 " + price + "개가 필요해요.");
        pointService.usePoint(user, price, key(pet, next));
        log.info("진화 잉크 - user={}, pet={}, -> {}, 잉크 {}", user.getId(), pet.getPublicId(), next, price);
    }

    public void gate(User user, Tamagotchi pet) {
        pet.gateOverdueEvolution(next -> {
            int price = price(user, pet, next);
            if (price <= 0) return true;
            if (pointService.getWallet(user).getBalance() < price) {
                log.info("진화 잉크 모자람 - 저절로 진화하지 않고 레벨을 멈춤: user={}, pet={}, -> {}, 잉크 {}", user.getId(), pet.getPublicId(), next, price);
                return false;
            }
            pointService.usePoint(user, price, key(pet, next));
            log.info("진화 잉크 (저절로 진화) - user={}, pet={}, -> {}, 잉크 {}", user.getId(), pet.getPublicId(), next, price);
            return true;
        });
    }

    public void grown(Tamagotchi pet) {
        if (pet == null || pet.getOwnDoodleId() == null) return;
        OwnDoodleService service = ownDoodles.getIfAvailable();
        if (service != null) service.grown(pet);
    }
}
