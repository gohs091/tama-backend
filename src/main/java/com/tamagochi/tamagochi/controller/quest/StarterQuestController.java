package com.tamagochi.tamagochi.controller.quest;

import com.tamagochi.tamagochi.controller.dto.StarterQuestRequest;
import com.tamagochi.tamagochi.service.auth.UserIdentity;
import com.tamagochi.tamagochi.service.quest.StarterQuestService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/quests/starter")
@RequiredArgsConstructor
public class StarterQuestController {

    private final StarterQuestService starterQuestService;
    private final UserIdentity userIdentity;

    @GetMapping
    public ResponseEntity<?> get(@RequestParam(required = false) String tossUserId) {
        return ResponseEntity.ok(starterQuestService.get(userIdentity.resolve(tossUserId)));
    }

    @PostMapping("/{id}/claim")
    public ResponseEntity<?> claim(@PathVariable String id, @RequestBody StarterQuestRequest request) {
        return ResponseEntity.ok(starterQuestService.claim(userIdentity.resolve(request.getTossUserId()), id));
    }

    @PostMapping("/{id}/done")
    public ResponseEntity<?> done(@PathVariable String id, @RequestBody StarterQuestRequest request) {
        return ResponseEntity.ok(starterQuestService.reportDone(userIdentity.resolve(request.getTossUserId()), id));
    }
}
