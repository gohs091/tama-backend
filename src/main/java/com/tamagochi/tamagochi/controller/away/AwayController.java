package com.tamagochi.tamagochi.controller.away;

import com.tamagochi.tamagochi.controller.dto.AwayRequest;
import com.tamagochi.tamagochi.service.auth.UserIdentity;
import com.tamagochi.tamagochi.service.away.AwayService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 하루 이야기: 내가 없는 동안 끄적이가 광장에서 겨루고 온 이야기 (AwayViews.Day).
 * 이야기가 없는 사람(알 · 침공을 받지 않는 끄적이 · 떠난 끄적이)은 400 AWAY_NOT_READY.
 * tamagotchi.invasion.enabled 와 tamagotchi.away.enabled 가 둘 다 켜져 있을 때만 만들어진다 (아니면 404).
 */
@RestController
@RequestMapping("/api/away")
@RequiredArgsConstructor
@ConditionalOnProperty(name = {"tamagotchi.invasion.enabled", "tamagotchi.away.enabled"}, havingValue = "true")
public class AwayController {

    private final AwayService awayService;
    private final UserIdentity userIdentity;

    /** 오늘의 이야기. 날이 바뀌고 처음 부르면 그날의 이야기가 만들어진다 */
    @GetMapping("/{tossUserId}")
    public ResponseEntity<?> story(@PathVariable String tossUserId) {
        return ResponseEntity.ok(awayService.story(userIdentity.resolve(tossUserId)));
    }

    /** 봤다: 주워 온 응원카드가 있으면 내 응원카드에 들어간다 */
    @PostMapping("/take")
    public ResponseEntity<?> take(@RequestBody AwayRequest r) {
        return ResponseEntity.ok(awayService.take(userIdentity.resolve(r.getTossUserId())));
    }

    /** 개발: 오늘의 이야기를 지금 새로 만든다 (card: true 카드를 주워 오게 · false 못 주워 오게). tamagotchi.invasion.rush-enabled 가 꺼져 있으면 400 AWAY_DEV_OFF */
    @PostMapping("/dev-new")
    public ResponseEntity<?> devNew(@RequestBody AwayRequest r) {
        return ResponseEntity.ok(awayService.devNew(userIdentity.resolve(r.getTossUserId()), r.getCard()));
    }
}
