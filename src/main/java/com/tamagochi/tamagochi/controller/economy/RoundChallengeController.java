package com.tamagochi.tamagochi.controller.economy;

import com.tamagochi.tamagochi.controller.dto.RoundChallengeRequest;
import com.tamagochi.tamagochi.service.auth.UserIdentity;
import com.tamagochi.tamagochi.service.economy.RoundChallengeService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/round-challenge")
@RequiredArgsConstructor
public class RoundChallengeController {

    private final RoundChallengeService roundChallengeService;
    private final UserIdentity userIdentity;

    @PostMapping("/start")
    public ResponseEntity<?> start(@RequestBody RoundChallengeRequest r) {
        return ResponseEntity.ok(roundChallengeService.start(userIdentity.resolve(r.getTossUserId())));
    }

    @PostMapping("/progress")
    public ResponseEntity<?> progress(@RequestBody RoundChallengeRequest r) {
        return ResponseEntity.ok(roundChallengeService.progress(userIdentity.resolve(r.getTossUserId()), r.getRunId(), r.getRounds()));
    }

    @PostMapping("/resume")
    public ResponseEntity<?> resume(@RequestBody RoundChallengeRequest r) {
        return ResponseEntity.ok(roundChallengeService.resume(userIdentity.resolve(r.getTossUserId()), r.getRunId()));
    }

    @PostMapping("/finish")
    public ResponseEntity<?> finish(@RequestBody RoundChallengeRequest r) {
        return ResponseEntity.ok(roundChallengeService.finish(userIdentity.resolve(r.getTossUserId()), r.getRunId(), r.getRounds(), Boolean.TRUE.equals(r.getClear())));
    }

    @PostMapping("/ad-bonus")
    public ResponseEntity<?> adBonus(@RequestBody RoundChallengeRequest r) {
        return ResponseEntity.ok(roundChallengeService.adBonus(userIdentity.resolve(r.getTossUserId()), r.getRunId(), r.getWatchMs()));
    }
}
