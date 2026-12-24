package com.tamagochi.tamagochi.controller.retouch;

import com.tamagochi.tamagochi.controller.dto.RetouchRequest;
import com.tamagochi.tamagochi.service.auth.UserIdentity;
import com.tamagochi.tamagochi.service.retouch.RetouchService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/tamagotchi/retouch")
@RequiredArgsConstructor
@ConditionalOnProperty(name = "tamagotchi.retouch.enabled", havingValue = "true")
public class RetouchController {

    private final RetouchService retouchService;
    private final UserIdentity userIdentity;

    @GetMapping("/{stage}/{tossUserId}")
    public ResponseEntity<?> view(@PathVariable String stage, @PathVariable String tossUserId) {
        return ResponseEntity.ok(retouchService.view(userIdentity.resolve(tossUserId), stage));
    }

    @PostMapping("/save")
    public ResponseEntity<?> save(@RequestBody RetouchRequest r) {
        return ResponseEntity.ok(retouchService.save(userIdentity.resolve(r.getTossUserId()), r.getStage(), r.getChanges()));
    }

    @PostMapping("/revert")
    public ResponseEntity<?> revert(@RequestBody RetouchRequest r) {
        return ResponseEntity.ok(retouchService.revert(userIdentity.resolve(r.getTossUserId()), r.getStage()));
    }
}
