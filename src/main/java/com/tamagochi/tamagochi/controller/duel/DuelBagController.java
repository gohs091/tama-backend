package com.tamagochi.tamagochi.controller.duel;

import com.tamagochi.tamagochi.controller.dto.DuelRequest;
import com.tamagochi.tamagochi.service.auth.UserIdentity;
import com.tamagochi.tamagochi.service.duel.DuelBagService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/duel/bag")
@RequiredArgsConstructor
@ConditionalOnProperty(name = {"tamagotchi.duel.enabled", "tamagotchi.sticker.enabled"}, havingValue = "true")
public class DuelBagController {

    private final DuelBagService bagService;
    private final UserIdentity userIdentity;

    @GetMapping("/{tossUserId}")
    public ResponseEntity<?> get(@PathVariable String tossUserId) {
        return ResponseEntity.ok(bagService.get(userIdentity.resolve(tossUserId)));
    }

    @PutMapping
    public ResponseEntity<?> put(@RequestBody DuelRequest r) {
        return ResponseEntity.ok(bagService.put(userIdentity.resolve(r.getTossUserId()), r.getPetId(), r.getPockets(), r.getPlan()));
    }
}
