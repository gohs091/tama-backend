package com.tamagochi.tamagochi.controller.invasion;

import com.tamagochi.tamagochi.controller.dto.InvasionRequest;
import com.tamagochi.tamagochi.service.auth.UserIdentity;
import com.tamagochi.tamagochi.service.invasion.InvasionService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * 침공: 홈의 상태 · 맞서기 · 끝내기 · 미루기 · 카드 고르기 · 다시 시작 · 패시브 · 퀘스트 보상.
 * 맞서기만 판(InvasionViews.Fight)을 돌려주고, 나머지는 모두 침공 상태(InvasionViews.Home)를 돌려준다.
 * 침공이 없는 사람(알 · 스타팅이 아닌 끄적이 · 떠난 끄적이)은 400 INVASION_NOT_READY.
 * tamagotchi.invasion.enabled 가 켜져 있을 때만 만들어진다 (아니면 404).
 */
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

    /** 침공이 와서 맞서기를 눌렀다 (bonus: true 면 덤 침공에). 아직 시각이 안 됐으면 400 INVASION_NOT_DUE */
    @PostMapping("/fight")
    public ResponseEntity<?> fight(@RequestBody InvasionRequest r) {
        return ResponseEntity.ok(invasionService.fight(userIdentity.resolve(r.getTossUserId()), Boolean.TRUE.equals(r.getBonus()), Boolean.TRUE.equals(r.getManual()), Boolean.TRUE.equals(r.getEarly())));
    }

    /** 응원 시간이 끝났다: 두드린 수(taps)와 카드가 터진 때(burstAt, ms)를 알린다. 세 합으로 나눈 판을 본 앱은 합마다 두드린 수(tapsByAct)를 알린다 */
    @PostMapping("/finish")
    public ResponseEntity<?> finish(@RequestBody InvasionRequest r) {
        return ResponseEntity.ok(invasionService.finish(userIdentity.resolve(r.getTossUserId()), r.getTaps() == null ? 0 : r.getTaps(), r.getBurstAt(), r.getTapsByAct()));
    }

    /** 광고를 본 뒤에 부른다 */
    /** 기술 싸움이 끝났다: 이겼나 · 싸움 뒤의 판 */
    @PostMapping("/night")
    public ResponseEntity<?> night(@RequestBody InvasionRequest r) {
        return ResponseEntity.ok(invasionService.night(userIdentity.resolve(r.getTossUserId()), Boolean.TRUE.equals(r.getWon()), r.getRun()));
    }

    /** 기술 싸움에서 지켜 낸 뒤 보상을 골랐다: 보상이 든 판 */
    @PostMapping("/reward")
    public ResponseEntity<?> reward(@RequestBody InvasionRequest r) {
        return ResponseEntity.ok(invasionService.reward(userIdentity.resolve(r.getTossUserId()), r.getRun()));
    }

    /** 기술 싸움의 판을 적어 둔다 (돌봐서 돌아온 체력 · SP, 고른 갈래) */
    @PostMapping("/run")
    public ResponseEntity<?> saveRun(@RequestBody InvasionRequest r) {
        return ResponseEntity.ok(invasionService.saveRun(userIdentity.resolve(r.getTossUserId()), r.getRun()));
    }

    @PostMapping("/postpone")
    public ResponseEntity<?> postpone(@RequestBody InvasionRequest r) {
        return ResponseEntity.ok(invasionService.postpone(userIdentity.resolve(r.getTossUserId())));
    }

    /** 보지 못한 채 일어난 일의 알림을 봤다 (끄적이가 바뀌어 새로 시작 · 맞서다 나가서 결판남): 지운다 */
    @PostMapping("/notice-ack")
    public ResponseEntity<?> ackNotice(@RequestBody InvasionRequest r) {
        return ResponseEntity.ok(invasionService.ackNotice(userIdentity.resolve(r.getTossUserId())));
    }

    /** 와 있는 덤 침공을 맞서지 않고 보낸다 */
    @PostMapping("/bonus-skip")
    public ResponseEntity<?> skipBonus(@RequestBody InvasionRequest r) {
        return ResponseEntity.ok(invasionService.skipBonus(userIdentity.resolve(r.getTossUserId())));
    }

    @PostMapping("/pick")
    public ResponseEntity<?> pick(@RequestBody InvasionRequest r) {
        return ResponseEntity.ok(invasionService.pick(userIdentity.resolve(r.getTossUserId()), r.getCard()));
    }

    /** 잡혀간 끄적이를 되사 오는 값 {red, black}. 잡혀가지 않았거나 되사 올 것이 없으면 본문 없이 204 */
    @GetMapping("/buy-back/{tossUserId}")
    public ResponseEntity<?> buyBackPrice(@PathVariable String tossUserId) {
        var price = invasionService.buyBackPrice(userIdentity.resolve(tossUserId));
        return price == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(price);
    }

    /** 잡혀간 끄적이를 되사 온다 (pay: red | black). 낙서부터 다시 시작하고, 닿았던 단계까지 진화 값이 싸진다. 거절: INVASION_NOT_CAPTURED · NOT_ENOUGH_RED_INK · NOT_ENOUGH_INK */
    @PostMapping("/buy-back")
    public ResponseEntity<?> buyBack(@RequestBody InvasionRequest r) {
        return ResponseEntity.ok(invasionService.buyBack(userIdentity.resolve(r.getTossUserId()), r.getPay()));
    }

    /** 잡혀간 뒤에만 된다 (아니면 400 INVASION_NOT_CAPTURED). 끄적이가 새 알이 된다 */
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

    @PostMapping("/claim")
    public ResponseEntity<?> claim(@RequestBody InvasionRequest r) {
        return ResponseEntity.ok(invasionService.claim(userIdentity.resolve(r.getTossUserId()), r.getQuest()));
    }

    /** 개발: 소화한 양(digested) · 파워(strength)를 정해 놓는다. tamagotchi.invasion.rush-enabled 가 꺼져 있으면 400 INVASION_RUSH_OFF */
    @PostMapping("/dev-condition")
    public ResponseEntity<?> devCondition(@RequestBody InvasionRequest r) {
        return ResponseEntity.ok(invasionService.devCondition(userIdentity.resolve(r.getTossUserId()), r.getDigested(), r.getStrength()));
    }

    /** 개발: 기다리지 않고 바로 침공. tamagotchi.invasion.rush-enabled 가 꺼져 있으면 400 INVASION_RUSH_OFF */
    @PostMapping("/rush")
    public ResponseEntity<?> rush(@RequestBody InvasionRequest r) {
        return ResponseEntity.ok(invasionService.rush(userIdentity.resolve(r.getTossUserId()), Boolean.TRUE.equals(r.getBonus())));
    }
}
