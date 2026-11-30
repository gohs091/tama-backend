package com.tamagochi.tamagochi.controller.duel;

import com.tamagochi.tamagochi.controller.dto.DuelRequest;
import com.tamagochi.tamagochi.service.auth.UserIdentity;
import com.tamagochi.tamagochi.service.duel.DuelProfileService;
import com.tamagochi.tamagochi.service.duel.DuelResultRecorder;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * 카드 듀얼 (1판: 판정은 기기에서). 내 듀얼 프로필(모습마다 원재료 · 키운 방향)과 결과 남기기(수집 기록, 보상 없음).
 * tamagotchi.duel.enabled 가 true 일 때만 만들어진다 (꺼져 있으면 /api/duel/** 는 404). 가방은 DuelBagController.
 */
@RestController
@RequestMapping("/api/duel")
@RequiredArgsConstructor
@ConditionalOnProperty(name = "tamagotchi.duel.enabled", havingValue = "true")
public class DuelController {

    private final DuelProfileService profileService;
    private final DuelResultRecorder resultRecorder;
    private final UserIdentity userIdentity;

    /** 지금 끄적이의 듀얼 프로필 (아무것도 쓰지 않는다) */
    @GetMapping("/me/{tossUserId}")
    public ResponseEntity<?> me(@PathVariable String tossUserId) {
        return ResponseEntity.ok(profileService.profile(userIdentity.resolve(tossUserId)));
    }

    /** 듀얼 한 판의 결과. 기록용이라 늘 204 이고 흐름을 막지 않는다 (저장은 따로, 나중에) */
    @PostMapping("/result")
    public ResponseEntity<?> result(@RequestBody DuelRequest r) {
        resultRecorder.record(userIdentity.resolve(r.getTossUserId()).getId(), r);
        return ResponseEntity.noContent().build();
    }
}
