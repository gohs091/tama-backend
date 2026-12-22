package com.tamagochi.tamagochi.controller.duel;

import com.tamagochi.tamagochi.controller.dto.DuelRequest;
import com.tamagochi.tamagochi.service.auth.UserIdentity;
import com.tamagochi.tamagochi.service.duel.DuelProfileService;
import com.tamagochi.tamagochi.service.duel.DuelResultRecorder;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/duel")
@RequiredArgsConstructor
@ConditionalOnProperty(name = "tamagotchi.duel.enabled", havingValue = "true")
public class DuelController {

    private final DuelProfileService profileService;
    private final DuelResultRecorder resultRecorder;
    private final UserIdentity userIdentity;

    @GetMapping("/me/{tossUserId}")
    public ResponseEntity<?> me(@PathVariable String tossUserId) {
        return ResponseEntity.ok(profileService.profile(userIdentity.resolve(tossUserId)));
    }

    @PostMapping("/result")
    public ResponseEntity<?> result(@RequestBody DuelRequest r) {
        resultRecorder.record(userIdentity.resolve(r.getTossUserId()).getId(), r);
        return ResponseEntity.noContent().build();
    }
}
