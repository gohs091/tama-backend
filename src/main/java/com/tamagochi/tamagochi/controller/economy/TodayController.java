package com.tamagochi.tamagochi.controller.economy;

import com.tamagochi.tamagochi.controller.dto.TodayRequest;
import com.tamagochi.tamagochi.service.auth.UserIdentity;
import com.tamagochi.tamagochi.service.economy.TodayService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/today")
@RequiredArgsConstructor
@ConditionalOnExpression("${economy.attendance.enabled:false} or ${economy.quest.enabled:false}")
public class TodayController {

    private final TodayService todayService;
    private final UserIdentity userIdentity;

    @GetMapping
    public ResponseEntity<?> get(@RequestParam(required = false) String tossUserId) {
        return ResponseEntity.ok(todayService.view(userIdentity.resolve(tossUserId)));
    }

    @PostMapping("/attend")
    public ResponseEntity<?> attend(@RequestBody TodayRequest request) {
        return ResponseEntity.ok(todayService.attend(userIdentity.resolve(request.getTossUserId())));
    }

    @PostMapping("/quests/{id}/claim")
    public ResponseEntity<?> claim(@PathVariable String id, @RequestBody TodayRequest request) {
        return ResponseEntity.ok(todayService.claimQuest(userIdentity.resolve(request.getTossUserId()), id));
    }
}
