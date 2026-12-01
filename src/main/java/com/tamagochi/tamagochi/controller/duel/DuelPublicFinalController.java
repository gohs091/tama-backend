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

/**
 * 지난 결승 다시 보기 (final-replay-api-note.md): 가장 최근에 끝난 매일 대회의 결승 한 판을 로그인한 사람 누구나. 판에 끼지 않아도 된다. 아무것도 쓰지 않는다.
 * 결승이 없으면(끝난 대회가 아직 없다) 404 FINAL_NOT_FOUND. 응답은 모두에게 같아 60초 캐시해도 된다.
 * 듀얼 · 매일 대회 · tamagotchi.duel.public-final-enabled(DUEL_PUBLIC_FINAL_ENABLED, 기본 켬)가 모두 켜져 있을 때만 만들어진다 (아니면 404).
 */
@RestController
@RequestMapping("/api/duel/league/final")
@RequiredArgsConstructor
@ConditionalOnExpression("${tamagotchi.duel.enabled:false} and ${tamagotchi.duel.league-enabled:false} and ${tamagotchi.duel.public-final-enabled:true}")
public class DuelPublicFinalController {

    private final DuelPublicFinalService service;
    private final UserIdentity userIdentity;

    @GetMapping("/latest/{tossUserId}")
    public ResponseEntity<?> latest(@PathVariable String tossUserId) {
        userIdentity.resolve(tossUserId);   // 로그인한 본인만 (누구의 결승이든 볼 수 있다)
        return service.latest()
                .<ResponseEntity<?>>map(v -> ResponseEntity.ok().cacheControl(CacheControl.maxAge(DuelPublicFinalService.TTL).cachePrivate()).body(v))
                .orElseGet(() -> ResponseEntity.status(HttpStatus.NOT_FOUND).body(ErrorResponse.of("FINAL_NOT_FOUND", "다시 볼 결승이 아직 없어요.")));
    }
}
