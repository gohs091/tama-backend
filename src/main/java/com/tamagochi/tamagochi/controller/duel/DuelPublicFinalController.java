package com.tamagochi.tamagochi.controller.duel;

import com.tamagochi.tamagochi.exception.ErrorResponse;
import com.tamagochi.tamagochi.service.auth.UserIdentity;
import com.tamagochi.tamagochi.service.duel.DuelPublicFinalService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/duel/league/final")
@RequiredArgsConstructor
@ConditionalOnExpression("${tamagotchi.duel.enabled:false} and ${tamagotchi.duel.league-enabled:false} and ${tamagotchi.duel.public-final-enabled:true}")
public class DuelPublicFinalController {

    private final DuelPublicFinalService service;
    private final UserIdentity userIdentity;

    @GetMapping("/latest/{tossUserId}")
    public ResponseEntity<?> latest(@PathVariable String tossUserId) {
        userIdentity.resolve(tossUserId);
        return service.latest()
                .<ResponseEntity<?>>map(v -> ResponseEntity.ok().cacheControl(CacheControl.maxAge(DuelPublicFinalService.TTL).cachePrivate()).body(v))
                .orElseGet(() -> ResponseEntity.status(HttpStatus.NOT_FOUND).body(ErrorResponse.of("FINAL_NOT_FOUND", "다시 볼 결승이 아직 없어요.")));
    }
}
