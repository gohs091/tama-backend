package com.tamagochi.tamagochi.controller.duel;

import com.tamagochi.tamagochi.controller.dto.DuelRequest;
import com.tamagochi.tamagochi.service.auth.UserIdentity;
import com.tamagochi.tamagochi.service.duel.DuelBagService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * 듀얼 가방: 끄적이마다 주머니 다섯과 작전. 가진 스티커만 넣을 수 있다.
 * 듀얼(tamagotchi.duel.enabled)과 스티커(tamagotchi.sticker.enabled)가 둘 다 켜져 있을 때만 만들어진다 (아니면 404).
 */
@RestController
@RequestMapping("/api/duel/bag")
@RequiredArgsConstructor
@ConditionalOnProperty(name = {"tamagotchi.duel.enabled", "tamagotchi.sticker.enabled"}, havingValue = "true")
public class DuelBagController {

    private final DuelBagService bagService;
    private final UserIdentity userIdentity;

    /** 지금 끄적이의 가방 (저장한 적이 없으면 빈 가방) */
    @GetMapping("/{tossUserId}")
    public ResponseEntity<?> get(@PathVariable String tossUserId) {
        return ResponseEntity.ok(bagService.get(userIdentity.resolve(tossUserId)));
    }

    /** 가방을 통째로 바꾼다 */
    @PutMapping
    public ResponseEntity<?> put(@RequestBody DuelRequest r) {
        return ResponseEntity.ok(bagService.put(userIdentity.resolve(r.getTossUserId()), r.getPetId(), r.getPockets(), r.getPlan()));
    }
}
