package com.tamagochi.tamagochi.controller.duel;

import com.tamagochi.tamagochi.controller.dto.DuelRequest;
import com.tamagochi.tamagochi.exception.ErrorResponse;
import com.tamagochi.tamagochi.service.auth.UserIdentity;
import com.tamagochi.tamagochi.service.duel.DuelLeagueService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/duel/league")
@RequiredArgsConstructor
@ConditionalOnProperty(name = {"tamagotchi.duel.enabled", "tamagotchi.duel.league-enabled"}, havingValue = "true")
public class DuelLeagueController {

    private final DuelLeagueService leagueService;
    private final UserIdentity userIdentity;

    @GetMapping("/today/{tossUserId}")
    public ResponseEntity<?> today(@PathVariable String tossUserId) {
        return ResponseEntity.ok(leagueService.today(userIdentity.resolve(tossUserId)));
    }

    @PostMapping("/entry")
    public ResponseEntity<?> enter(@RequestBody DuelRequest r) {
        return ResponseEntity.ok(leagueService.enter(userIdentity.resolve(r.getTossUserId())));
    }

    @PostMapping("/cancel")
    public ResponseEntity<?> cancel(@RequestBody DuelRequest r) {
        return ResponseEntity.ok(leagueService.cancel(userIdentity.resolve(r.getTossUserId())));
    }

    @GetMapping("/result/{leagueId}/{tossUserId}")
    public ResponseEntity<?> result(@PathVariable long leagueId, @PathVariable String tossUserId) {
        Long userId = userIdentity.resolve(tossUserId).getId();
        return leagueService.result(leagueId, userId)
                .<ResponseEntity<?>>map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.status(HttpStatus.NOT_FOUND).body(ErrorResponse.of("LEAGUE_NOT_FOUND", "대회를 찾을 수 없어요.")));
    }
}
