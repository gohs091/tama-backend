package com.tamagochi.tamagochi.controller.tower;

import com.tamagochi.tamagochi.service.auth.UserIdentity;
import com.tamagochi.tamagochi.service.tower.TowerInventoryService;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/tower/inventory")
@RequiredArgsConstructor
public class TowerInventoryController {

    private final TowerInventoryService inventoryService;
    private final UserIdentity userIdentity;

    @Getter
    @NoArgsConstructor
    public static class SaveRequest {
        private String tossUserId;
        private List<TowerInventoryService.Item> bag;
        private Map<String, TowerInventoryService.Item> equip;
        private TowerInventoryService.Doodles doodles;
    }

    @GetMapping("/{tossUserId}")
    public ResponseEntity<?> get(@PathVariable String tossUserId) {
        return ResponseEntity.ok(inventoryService.get(userIdentity.resolve(tossUserId)));
    }

    @PutMapping
    public ResponseEntity<?> save(@RequestBody SaveRequest r) {
        return ResponseEntity.ok(inventoryService.save(userIdentity.resolve(r.getTossUserId()),
                new TowerInventoryService.Data(r.getBag(), r.getEquip(), r.getDoodles())));
    }
}
