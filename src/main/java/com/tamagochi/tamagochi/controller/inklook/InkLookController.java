package com.tamagochi.tamagochi.controller.inklook;

import com.tamagochi.tamagochi.controller.dto.OwnDoodleRequest;
import com.tamagochi.tamagochi.service.auth.UserIdentity;
import com.tamagochi.tamagochi.service.inklook.InkLookService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * 잉크를 발라 진화하기 (스타팅 · 나만의 끄적이): 지금 바를 수 있나 · 값을 내고 그리기 · 다시 그리기 · 그대로 자라기 · 그린 그림 받기.
 * 바를 잉크는 있던 잉크 한 칸(/api/land/loadout)에 넣은 것이다. tamagotchi.own-doodle.enabled 가 켜져 있을 때만 만들어진다 (아니면 404).
 * 거절: NOT_ENOUGH_RED_INK · INK_LOOK_NOT_NOW(바를 수 없는 끄적이 · 단계) · INK_LOOK_NO_INK(넣은 잉크가 없다) · INK_LOOK_NOT_READY(지금은 그릴 수 없다 · 아직 그리는 중) · INK_LOOK_NOT_FOUND · INK_LOOK_STUCK
 */
@RestController
@RequestMapping("/api/ink-looks")
@RequiredArgsConstructor
@ConditionalOnProperty(name = "tamagotchi.own-doodle.enabled", havingValue = "true")
public class InkLookController {

    private final InkLookService inkLookService;
    private final UserIdentity userIdentity;

    /** 값 · 다음 단계 · 넣은 잉크 · 그 잉크의 모습(있으면) · 입고 있는 모습. 그리는 중이면 앱이 이 주소를 다시 불러 진행을 본다 */
    @GetMapping("/{tossUserId}")
    public ResponseEntity<?> offer(@PathVariable String tossUserId) {
        return ResponseEntity.ok(inkLookService.offer(userIdentity.resolve(tossUserId)));
    }

    /** 다 그린 모습의 옆모습 (stage · image: data URL · facing). 앱이 진화할 때 기기에 넣는다 */
    @GetMapping("/{tossUserId}/{id}/image")
    public ResponseEntity<?> image(@PathVariable String tossUserId, @PathVariable String id) {
        return ResponseEntity.ok(inkLookService.image(userIdentity.resolve(tossUserId), id));
    }

    /** 넣어 둔 잉크를 바른다: 없던 모습이면 값을 내고 그리기 시작, 있던 모습이면 값 없이 고른다 */
    @PostMapping("/buy")
    public ResponseEntity<?> buy(@RequestBody OwnDoodleRequest r) {
        return ResponseEntity.ok(inkLookService.buy(userIdentity.resolve(r.getTossUserId())));
    }

    /** 그리다 멈춘 모습을 값 없이 다시 그린다 */
    @PostMapping("/retry")
    public ResponseEntity<?> retry(@RequestBody OwnDoodleRequest r) {
        return ResponseEntity.ok(inkLookService.retry(userIdentity.resolve(r.getTossUserId()), r.getId()));
    }

    /** 잉크 모습을 입지 않기로 한다 (원래 모습으로 자란다) */
    @PostMapping("/plain")
    public ResponseEntity<?> plain(@RequestBody OwnDoodleRequest r) {
        return ResponseEntity.ok(inkLookService.plain(userIdentity.resolve(r.getTossUserId())));
    }
}
