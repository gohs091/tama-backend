package com.tamagochi.tamagochi.controller.sticker;

import com.tamagochi.tamagochi.controller.dto.StickerRequest;
import com.tamagochi.tamagochi.service.auth.UserIdentity;
import com.tamagochi.tamagochi.service.sticker.StickerScrollService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * 두루마리 보상 (rank-api-note.md 2절): 등급마다 절반 · 전부, 다 모음. 받기는 한 번만.
 * 스티커(tamagotchi.sticker.enabled)와 두루마리 보상(tamagotchi.sticker.scroll-reward-enabled)이 둘 다 켜져 있을 때만 만들어진다 (아니면 404).
 */
@RestController
@RequestMapping("/api/stickers/scroll")
@RequiredArgsConstructor
@ConditionalOnProperty(name = {"tamagotchi.sticker.enabled", "tamagotchi.sticker.scroll-reward-enabled"}, havingValue = "true")
public class StickerScrollController {

    private final StickerScrollService scrollService;
    private final UserIdentity userIdentity;

    @GetMapping("/{tossUserId}")
    public ResponseEntity<?> view(@PathVariable String tossUserId) {
        return ResponseEntity.ok(scrollService.view(userIdentity.resolve(tossUserId)));
    }

    @PostMapping("/{rewardId}/claim")
    public ResponseEntity<?> claim(@PathVariable String rewardId, @RequestBody StickerRequest r) {
        return ResponseEntity.ok(scrollService.claim(userIdentity.resolve(r.getTossUserId()), rewardId));
    }
}
