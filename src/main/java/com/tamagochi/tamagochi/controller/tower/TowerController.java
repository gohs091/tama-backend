package com.tamagochi.tamagochi.controller.tower;

import com.tamagochi.tamagochi.controller.dto.TowerRequest;
import com.tamagochi.tamagochi.domain.tower.TowerCombatCatalog;
import com.tamagochi.tamagochi.domain.tower.TowerMap;
import com.tamagochi.tamagochi.domain.tower.TowerMapCatalog;
import com.tamagochi.tamagochi.exception.CodedException;
import com.tamagochi.tamagochi.service.auth.UserIdentity;
import com.tamagochi.tamagochi.service.tower.TowerService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/tower")
@RequiredArgsConstructor
public class TowerController {

    private final TowerService towerService;
    private final UserIdentity userIdentity;

    @GetMapping("/{tossUserId}")
    public ResponseEntity<?> get(@PathVariable String tossUserId) {
        return ResponseEntity.ok(towerService.get(userIdentity.resolve(tossUserId)));
    }

    public record FloorMaps(int floor, String faction, int mapsPerFloor, List<TowerMap> maps) {}

    @GetMapping("/maps/{floor:\\d{1,4}}")
    public ResponseEntity<?> floorMaps(@PathVariable int floor) {
        List<TowerMap> maps = TowerMapCatalog.floorMaps(floor);
        if (maps.isEmpty()) throw new CodedException("NO_MAP_DATA", "아직 맵이 없는 층이에요.");
        return ResponseEntity.ok(new FloorMaps(floor, maps.get(0).faction(), maps.size(), maps));
    }

    @GetMapping("/maps/{floor:\\d{1,4}}/{map:\\d{1,4}}")
    public ResponseEntity<?> map(@PathVariable int floor, @PathVariable int map) {
        return ResponseEntity.ok(TowerMapCatalog.map(floor, map)
                .orElseThrow(() -> new CodedException("NO_MAP_DATA", "아직 맵이 없는 층이에요.")));
    }

    @GetMapping("/combat")
    public ResponseEntity<?> combat() {
        return ResponseEntity.ok(TowerCombatCatalog.combat());
    }

    @PostMapping("/depart")
    public ResponseEntity<?> depart(@RequestBody TowerRequest r) {
        return ResponseEntity.ok(towerService.depart(userIdentity.resolve(r.getTossUserId()), r.getFloor()));
    }

    @PostMapping("/clear-map")
    public ResponseEntity<?> clearMap(@RequestBody TowerRequest r) {
        return ResponseEntity.ok(towerService.clearMap(userIdentity.resolve(r.getTossUserId()),
                r.getRunId(), r.getFloor(), r.getMap()));
    }

    @PostMapping("/return")
    public ResponseEntity<?> returnHome(@RequestBody TowerRequest r) {
        return ResponseEntity.ok(towerService.returnHome(userIdentity.resolve(r.getTossUserId())));
    }
}
