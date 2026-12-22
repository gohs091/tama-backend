package com.tamagochi.tamagochi.controller.tamagotchi;

import com.tamagochi.tamagochi.controller.dto.EvolveRequest;
import com.tamagochi.tamagochi.controller.dto.TamagotchiResponse;
import com.tamagochi.tamagochi.domain.land.LandCatalog;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.service.auth.UserIdentity;
import com.tamagochi.tamagochi.service.gear.GearService;
import com.tamagochi.tamagochi.service.land.AdventureService;
import com.tamagochi.tamagochi.service.promotion.EvolutionPromotionService;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.service.tamagotchi.TamagotchiService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/dev")
@RequiredArgsConstructor
@ConditionalOnProperty(name = "tamagotchi.dev-tools", havingValue = "true")
public class DevController {

    private final TamagotchiService tamagotchiService;
    private final UserIdentity userIdentity;
    private final AdventureService adventureService;
    private final EvolutionPromotionService evolutionPromotionService;
    private final com.tamagochi.tamagochi.service.yard.YardService yardService;
    private final com.tamagochi.tamagochi.service.lunch.LunchService lunchService;
    private final GearService gearService;

    @PostMapping("/lunch")
    public ResponseEntity<?> lunch(@RequestBody EvolveRequest request, @RequestParam(required = false) String id,
                                   @RequestParam(defaultValue = "1") int count) {
        return ResponseEntity.ok(lunchService.devGive(userIdentity.resolve(request.getTossUserId()), id, count));
    }

    @PostMapping("/gear")
    public ResponseEntity<?> gear(@RequestBody EvolveRequest request, @RequestParam(required = false) String id) {
        return ResponseEntity.ok(gearService.devGive(userIdentity.resolve(request.getTossUserId()), id));
    }

    @PostMapping("/evolve")
    public ResponseEntity<?> evolve(@RequestBody EvolveRequest request) {
        User user = userIdentity.resolve(request.getTossUserId());
        Tamagotchi pet = tamagotchiService.forceEvolve(user);
        evolutionPromotionService.onEvolved(user, pet.getEvolutionStage());
        return ResponseEntity.ok(TamagotchiResponse.from(pet));
    }

    @PostMapping("/level-up")
    public ResponseEntity<?> levelUp(@RequestBody EvolveRequest request) {
        User user = userIdentity.resolve(request.getTossUserId());
        return ResponseEntity.ok(TamagotchiResponse.from(tamagotchiService.devLevelUp(user)));
    }

    @PostMapping("/land/explore")
    public ResponseEntity<?> landExplore(@RequestBody EvolveRequest request,
                                         @RequestParam(defaultValue = "240") int minutes) {
        User user = userIdentity.resolve(request.getTossUserId());
        LandCatalog.regions().stream().filter(LandCatalog.Region::open)
                .forEach(r -> adventureService.devExplore(user, r.id(), minutes));
        return ResponseEntity.ok().build();
    }

    @PostMapping("/fruit")
    public ResponseEntity<?> fruit(@RequestBody EvolveRequest request, @RequestParam(defaultValue = "50") int amount) {
        return ResponseEntity.ok(yardService.devAddFruit(userIdentity.resolve(request.getTossUserId()), amount));
    }
}
