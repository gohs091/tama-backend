package com.tamagochi.tamagochi.controller.invasion;

import com.tamagochi.tamagochi.controller.dto.InvasionRequest;
import com.tamagochi.tamagochi.service.auth.UserIdentity;
import com.tamagochi.tamagochi.service.invasion.InvasionService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/invasion")
@RequiredArgsConstructor
@ConditionalOnProperty(name = "tamagotchi.invasion.enabled", havingValue = "true")
public class InvasionController {

    private final InvasionService invasionService;
    private final UserIdentity userIdentity;

    @GetMapping("/{tossUserId}")
    public ResponseEntity<?> home(@PathVariable String tossUserId) {
        return ResponseEntity.ok(invasionService.home(userIdentity.resolve(tossUserId)));
    }

    @PostMapping("/fight")
    public ResponseEntity<?> fight(@RequestBody InvasionRequest r) {
        return ResponseEntity.ok(invasionService.fight(userIdentity.resolve(r.getTossUserId()), Boolean.TRUE.equals(r.getBonus()), Boolean.TRUE.equals(r.getManual()), Boolean.TRUE.equals(r.getEarly()), Boolean.TRUE.equals(r.getCorner())));
    }

    @PostMapping("/finish")
    public ResponseEntity<?> finish(@RequestBody InvasionRequest r) {
        return ResponseEntity.ok(invasionService.finish(userIdentity.resolve(r.getTossUserId()), r.getTaps() == null ? 0 : r.getTaps(), r.getBurstAt(), r.getTapsByAct()));
    }

    @PostMapping("/night")
    public ResponseEntity<?> night(@RequestBody InvasionRequest r) {
        return ResponseEntity.ok(invasionService.night(userIdentity.resolve(r.getTossUserId()), Boolean.TRUE.equals(r.getWon()), r.getRun(), Boolean.TRUE.equals(r.getCorner())));
    }

    @PostMapping("/corner-item")
    public ResponseEntity<?> cornerItem(@RequestBody InvasionRequest r) {
        return ResponseEntity.ok(invasionService.buyCornerItem(userIdentity.resolve(r.getTossUserId()), r.getRequestId()));
    }

    @PostMapping("/reward")
    public ResponseEntity<?> reward(@RequestBody InvasionRequest r) {
        return ResponseEntity.ok(invasionService.reward(userIdentity.resolve(r.getTossUserId()), r.getRun()));
    }

    @PostMapping("/run")
    public ResponseEntity<?> saveRun(@RequestBody InvasionRequest r) {
        return ResponseEntity.ok(invasionService.saveRun(userIdentity.resolve(r.getTossUserId()), r.getRun()));
    }

    @PostMapping("/postpone")
    public ResponseEntity<?> postpone(@RequestBody InvasionRequest r) {
        return ResponseEntity.ok(invasionService.postpone(userIdentity.resolve(r.getTossUserId())));
    }

    @PostMapping("/notice-ack")
    public ResponseEntity<?> ackNotice(@RequestBody InvasionRequest r) {
        return ResponseEntity.ok(invasionService.ackNotice(userIdentity.resolve(r.getTossUserId())));
    }

    @PostMapping("/bonus-skip")
    public ResponseEntity<?> skipBonus(@RequestBody InvasionRequest r) {
        return ResponseEntity.ok(invasionService.skipBonus(userIdentity.resolve(r.getTossUserId())));
    }

    @PostMapping("/pick")
    public ResponseEntity<?> pick(@RequestBody InvasionRequest r) {
        return ResponseEntity.ok(invasionService.pick(userIdentity.resolve(r.getTossUserId()), r.getCard()));
    }

    @GetMapping("/buy-back/{tossUserId}")
    public ResponseEntity<?> buyBackPrice(@PathVariable String tossUserId) {
        var price = invasionService.buyBackPrice(userIdentity.resolve(tossUserId));
        return price == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(price);
    }

    @PostMapping("/buy-back")
    public ResponseEntity<?> buyBack(@RequestBody InvasionRequest r) {
        return ResponseEntity.ok(invasionService.buyBack(userIdentity.resolve(r.getTossUserId()), r.getPay()));
    }

    @PostMapping("/restart")
    public ResponseEntity<?> restart(@RequestBody InvasionRequest r) {
        return ResponseEntity.ok(invasionService.restart(userIdentity.resolve(r.getTossUserId()), r.getStarter()));
    }

    @PostMapping("/learn")
    public ResponseEntity<?> learn(@RequestBody InvasionRequest r) {
        return ResponseEntity.ok(invasionService.learn(userIdentity.resolve(r.getTossUserId()), r.getPassive()));
    }

    @PostMapping("/unlearn")
    public ResponseEntity<?> unlearn(@RequestBody InvasionRequest r) {
        return ResponseEntity.ok(invasionService.unlearn(userIdentity.resolve(r.getTossUserId())));
    }

    @PostMapping("/mastery")
    public ResponseEntity<?> mastery(@RequestBody InvasionRequest r) {
        return ResponseEntity.ok(invasionService.master(userIdentity.resolve(r.getTossUserId()), r.getSkill(), r.getLevel()));
    }

    @PostMapping("/claim")
    public ResponseEntity<?> claim(@RequestBody InvasionRequest r) {
        return ResponseEntity.ok(invasionService.claim(userIdentity.resolve(r.getTossUserId()), r.getQuest()));
    }

    @PostMapping("/dev-condition")
    public ResponseEntity<?> devCondition(@RequestBody InvasionRequest r) {
        return ResponseEntity.ok(invasionService.devCondition(userIdentity.resolve(r.getTossUserId()), r.getDigested(), r.getStrength()));
    }

    @PostMapping("/rush")
    public ResponseEntity<?> rush(@RequestBody InvasionRequest r) {
        return ResponseEntity.ok(invasionService.rush(userIdentity.resolve(r.getTossUserId()), Boolean.TRUE.equals(r.getBonus())));
    }
}
