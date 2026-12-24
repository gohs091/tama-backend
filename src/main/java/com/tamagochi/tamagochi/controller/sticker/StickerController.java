package com.tamagochi.tamagochi.controller.sticker;

import com.tamagochi.tamagochi.controller.dto.StickerRequest;
import com.tamagochi.tamagochi.service.auth.UserIdentity;
import com.tamagochi.tamagochi.service.sticker.StickerService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/stickers")
@RequiredArgsConstructor
@ConditionalOnProperty(name = "tamagotchi.sticker.enabled", havingValue = "true")
public class StickerController {

    private final StickerService stickerService;
    private final UserIdentity userIdentity;
    private final com.tamagochi.tamagochi.service.sticker.StickerEventRecorder eventRecorder;

    @GetMapping("/{tossUserId}")
    public ResponseEntity<?> album(@PathVariable String tossUserId) {
        return ResponseEntity.ok(stickerService.album(userIdentity.resolve(tossUserId)));
    }

    @GetMapping("/packs/{tossUserId}")
    public ResponseEntity<?> shop(@PathVariable String tossUserId) {
        return ResponseEntity.ok(stickerService.shop(userIdentity.resolve(tossUserId)));
    }

    @PostMapping("/packs/open")
    public ResponseEntity<?> open(@RequestBody StickerRequest r) {
        return ResponseEntity.ok(stickerService.open(userIdentity.resolve(r.getTossUserId()), r.getPack(), r.getRequestId(),
                r.getPay(), r.getCount()));
    }

    @PostMapping("/events")
    public ResponseEntity<?> event(@RequestBody StickerRequest r) {
        eventRecorder.record(userIdentity.resolve(r.getTossUserId()).getId(), r.getType(), r.getPack(), r.getDetail(), r.getCount());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/exchange")
    public ResponseEntity<?> exchange(@RequestBody StickerRequest r) {
        return ResponseEntity.ok(stickerService.exchange(userIdentity.resolve(r.getTossUserId()), r.getSticker(), r.getRequestId()));
    }
}
