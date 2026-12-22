package com.tamagochi.tamagochi.controller.gear;

import com.tamagochi.tamagochi.controller.dto.GearRequest;
import com.tamagochi.tamagochi.service.auth.UserIdentity;
import com.tamagochi.tamagochi.service.gear.GearService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/gear")
@RequiredArgsConstructor
public class GearController {

    private final GearService gearService;
    private final UserIdentity userIdentity;

    @GetMapping("/{tossUserId}")
    public ResponseEntity<?> get(@PathVariable String tossUserId) {
        return ResponseEntity.ok(gearService.get(userIdentity.resolve(tossUserId)));
    }

    @PostMapping("/buy")
    public ResponseEntity<?> buy(@RequestBody GearRequest r) {
        return ResponseEntity.ok(gearService.buy(userIdentity.resolve(r.getTossUserId()), r.getId()));
    }

    @PostMapping("/equip")
    public ResponseEntity<?> equip(@RequestBody GearRequest r) {
        return ResponseEntity.ok(gearService.equip(userIdentity.resolve(r.getTossUserId()), r.getId()));
    }
}
