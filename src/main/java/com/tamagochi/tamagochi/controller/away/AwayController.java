package com.tamagochi.tamagochi.controller.away;

import com.tamagochi.tamagochi.controller.dto.AwayRequest;
import com.tamagochi.tamagochi.service.auth.UserIdentity;
import com.tamagochi.tamagochi.service.away.AwayService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/away")
@RequiredArgsConstructor
@ConditionalOnProperty(name = {"tamagotchi.invasion.enabled", "tamagotchi.away.enabled"}, havingValue = "true")
public class AwayController {

    private final AwayService awayService;
    private final UserIdentity userIdentity;

    @GetMapping("/{tossUserId}")
    public ResponseEntity<?> story(@PathVariable String tossUserId) {
        return ResponseEntity.ok(awayService.story(userIdentity.resolve(tossUserId)));
    }

    @PostMapping("/take")
    public ResponseEntity<?> take(@RequestBody AwayRequest r) {
        return ResponseEntity.ok(awayService.take(userIdentity.resolve(r.getTossUserId())));
    }

    @PostMapping("/dev-new")
    public ResponseEntity<?> devNew(@RequestBody AwayRequest r) {
        return ResponseEntity.ok(awayService.devNew(userIdentity.resolve(r.getTossUserId()), r.getCard()));
    }
}
