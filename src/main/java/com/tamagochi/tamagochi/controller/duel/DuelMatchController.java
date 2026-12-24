package com.tamagochi.tamagochi.controller.duel;

import com.tamagochi.tamagochi.exception.ErrorResponse;
import com.tamagochi.tamagochi.service.auth.UserIdentity;
import com.tamagochi.tamagochi.service.duel.DuelMatchBook;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/duel/match")
@RequiredArgsConstructor
@ConditionalOnExpression("${tamagotchi.duel.enabled:false} and (${tamagotchi.duel.friendly-enabled:false} or ${tamagotchi.duel.league-enabled:false})")
public class DuelMatchController {

    private final DuelMatchBook book;
    private final UserIdentity userIdentity;

    @GetMapping("/{matchId}/{tossUserId}")
    public ResponseEntity<?> match(@PathVariable long matchId, @PathVariable String tossUserId) {
        Long userId = userIdentity.resolve(tossUserId).getId();
        return book.view(matchId, userId)
                .<ResponseEntity<?>>map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.status(HttpStatus.NOT_FOUND).body(ErrorResponse.of("MATCH_NOT_FOUND", "겨루기 판을 찾을 수 없어요.")));
    }
}
