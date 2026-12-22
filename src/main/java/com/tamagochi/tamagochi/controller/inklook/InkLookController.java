package com.tamagochi.tamagochi.controller.inklook;

import com.tamagochi.tamagochi.controller.dto.OwnDoodleRequest;
import com.tamagochi.tamagochi.service.auth.UserIdentity;
import com.tamagochi.tamagochi.service.inklook.InkLookService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/ink-looks")
@RequiredArgsConstructor
@ConditionalOnProperty(name = "tamagotchi.own-doodle.enabled", havingValue = "true")
public class InkLookController {

    private final InkLookService inkLookService;
    private final UserIdentity userIdentity;

    @GetMapping("/{tossUserId}")
    public ResponseEntity<?> offer(@PathVariable String tossUserId) {
        return ResponseEntity.ok(inkLookService.offer(userIdentity.resolve(tossUserId)));
    }

    @GetMapping("/{tossUserId}/{id}/image")
    public ResponseEntity<?> image(@PathVariable String tossUserId, @PathVariable String id) {
        return ResponseEntity.ok(inkLookService.image(userIdentity.resolve(tossUserId), id));
    }

    @PostMapping("/buy")
    public ResponseEntity<?> buy(@RequestBody OwnDoodleRequest r) {
        return ResponseEntity.ok(inkLookService.buy(userIdentity.resolve(r.getTossUserId())));
    }

    @PostMapping("/retry")
    public ResponseEntity<?> retry(@RequestBody OwnDoodleRequest r) {
        return ResponseEntity.ok(inkLookService.retry(userIdentity.resolve(r.getTossUserId()), r.getId()));
    }

    @PostMapping("/plain")
    public ResponseEntity<?> plain(@RequestBody OwnDoodleRequest r) {
        return ResponseEntity.ok(inkLookService.plain(userIdentity.resolve(r.getTossUserId())));
    }
}
