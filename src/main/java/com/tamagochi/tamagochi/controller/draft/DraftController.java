package com.tamagochi.tamagochi.controller.draft;

import com.tamagochi.tamagochi.controller.dto.DraftRequest;
import com.tamagochi.tamagochi.service.auth.UserIdentity;
import com.tamagochi.tamagochi.service.draft.DraftConflict;
import com.tamagochi.tamagochi.service.draft.DraftService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 오늘의 드래프트 (draft-api-note.md): 오늘 · 런 열기 · 계책 고르기 · 판 열기 · 판 보기 · 한 수 · 보상.
 * 듀얼(tamagotchi.duel.enabled)과 드래프트(tamagotchi.draft.enabled)가 둘 다 켜져 있을 때만 만들어진다 (아니면 404).
 */
@RestController
@RequestMapping("/api/duel/draft")
@RequiredArgsConstructor
@ConditionalOnProperty(name = {"tamagotchi.duel.enabled", "tamagotchi.draft.enabled"}, havingValue = "true")
public class DraftController {

    private final DraftService draftService;
    private final UserIdentity userIdentity;

    @GetMapping("/today/{tossUserId}")
    public ResponseEntity<?> today(@PathVariable String tossUserId) {
        return ResponseEntity.ok(draftService.today(userIdentity.resolve(tossUserId)));
    }

    @PostMapping("/start")
    public ResponseEntity<?> start(@RequestBody DraftRequest r) {
        return ResponseEntity.ok(draftService.start(userIdentity.resolve(r.getTossUserId())));
    }

    @PostMapping("/pick")
    public ResponseEntity<?> pick(@RequestBody DraftRequest r) {
        return ResponseEntity.ok(draftService.pick(userIdentity.resolve(r.getTossUserId()), r.getRunId(), r.getN(), r.getCard()));
    }

    @PostMapping("/game")
    public ResponseEntity<?> game(@RequestBody DraftRequest r) {
        return ResponseEntity.ok(draftService.game(userIdentity.resolve(r.getTossUserId()), r.getRunId()));
    }

    @GetMapping("/game/{gameId}/{tossUserId}")
    public ResponseEntity<?> view(@PathVariable long gameId, @PathVariable String tossUserId) {
        return ResponseEntity.ok(draftService.view(userIdentity.resolve(tossUserId), gameId));
    }

    @PostMapping("/move")
    public ResponseEntity<?> move(@RequestBody DraftRequest r) {
        return ResponseEntity.ok(draftService.move(userIdentity.resolve(r.getTossUserId()), r.getGameId(), r.getK(), r.getMove()));
    }

    @PostMapping("/reward")
    public ResponseEntity<?> reward(@RequestBody DraftRequest r) {
        return ResponseEntity.ok(draftService.reward(userIdentity.resolve(r.getTossUserId()), r.getRunId(), r.getRequestId()));
    }

    /** 409: 지금 상태와 함께 (PICK_MISMATCH + run · MOVE_MISMATCH + game · NO_FOE + run) */
    @ExceptionHandler(DraftConflict.class)
    public ResponseEntity<?> conflict(DraftConflict e) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", e.getCode());
        body.put("message", e.getMessage());
        if (e.getKey() != null) body.put(e.getKey(), e.getState());
        return ResponseEntity.status(HttpStatus.CONFLICT).body(body);
    }
}
