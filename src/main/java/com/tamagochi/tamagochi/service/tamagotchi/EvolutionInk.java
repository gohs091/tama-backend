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

/**
 * 진화의 검은 잉크 (2026-12-12 주인: 나만의 끄적이의 진화 그림 값을 광고 수익이 내게. 스타팅도 똑같이 받는다).
 * <ul>
 *   <li>직접 진화(TamagotchiService.evolve): 모자라면 NOT_ENOUGH_INK 로 거절하고 진화하지 않는다</li>
 *   <li>구간 끝을 넘겨 저절로 진화(경험치를 주는 곳: 트레이닝 · 경험치 받기 · 광장 사냥): 잉크가 있으면 받고 진화, 모자라면 레벨이 구간 끝에서 멈춘다</li>
 *   <li>값은 끄적이 · 단계마다 한 번 (point_transaction 의 고유 키). 개발용 강제 진화 · 레벨 업은 받지 않는다</li>
 * </ul>
 * 진화한 끄적이가 나만의 끄적이면 그 단계의 그림을 그리게 한다 (OwnDoodleService.grown). 나만의 끄적이가 꺼진 서버에는 그 서비스가 없다.
 */
@Slf4j
@Component
public class EvolutionInk {

    private final PointService pointService;
    /** 나만의 끄적이 (꺼져 있으면 없다). 그쪽이 TamagotchiService 를 쓰니 서로 물리지 않게 쓸 때 찾는다 */
    private final ObjectProvider<OwnDoodleService> ownDoodles;

    public EvolutionInk(PointService pointService, ObjectProvider<OwnDoodleService> ownDoodles) {
        this.pointService = pointService;
        this.ownDoodles = ownDoodles;
    }

    /** 이 끄적이가 next 로 진화하는 값의 고유 키: 끄적이 · 단계마다 한 번만 받는다 */
    static String key(Tamagotchi pet, EvolutionStage next) {
        String id = pet.getPublicId() != null ? pet.getPublicId() : "id" + pet.getId();
        return "evolve-ink-" + id + "-" + next.name();
    }

    /**
     * 이 사람이 이 아이를 next 로 키우는 데 내는 검은 잉크. 되사 온 아이는 닿았던 단계까지 싸고,
     * 스토어판(유료 앱) 사용자에게는 받지 않는다: 광고로 잉크를 모을 길이 없어서 자라는 것은 돌본 만큼으로만 정한다.
     * (응답의 evolveInk 는 끄적이만 보고 만든 값이라 스토어판 앱은 그 값을 보여 주지 않는다)
     */
    static int price(User user, Tamagotchi pet, EvolutionStage next) {
        if (com.tamagochi.tamagochi.domain.auth.StoreUsers.is(user)) return 0;
        return pet.evolveInk(next);
    }

    /** 직접 진화 전에 값을 받는다. 모자라면 NOT_ENOUGH_INK (아무것도 바꾸지 않는다) */
    public void pay(User user, Tamagotchi pet, EvolutionStage next) {
        int price = price(user, pet, next);
        if (price <= 0) return;
        if (pointService.getWallet(user).getBalance() < price) throw new CodedException("NOT_ENOUGH_INK", "진화하려면 잉크 " + price + "개가 필요해요.");
        pointService.usePoint(user, price, key(pet, next));
        log.info("진화 잉크 - user={}, pet={}, -> {}, 잉크 {}", user.getId(), pet.getPublicId(), next, price);
    }

    /** 경험치를 주기 전에 부른다: 구간 끝을 넘겨 저절로 진화할 때 잉크가 있으면 받고 진화, 모자라면 레벨을 멈춘다 */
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

    /** 진화가 있었을 수 있는 곳 뒤에 부른다: 나만의 끄적이면 지금 단계까지 그림을 그리게 한다 (이미 그렸으면 아무것도 안 한다) */
    public void grown(Tamagotchi pet) {
        if (pet == null || pet.getOwnDoodleId() == null) return;
        OwnDoodleService service = ownDoodles.getIfAvailable();
        if (service != null) service.grown(pet);
    }
}
