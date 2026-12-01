package com.tamagochi.tamagochi.controller.sticker;

import com.tamagochi.tamagochi.controller.dto.StickerRequest;
import com.tamagochi.tamagochi.service.auth.UserIdentity;
import com.tamagochi.tamagochi.service.sticker.StickerService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * 스티커 봉지: 수첩(처음 열면 첫 선물) · 문구점(확률 표) · 뜯기 · 별가루로 바꾸기 (설계 3판).
 * tamagotchi.sticker.enabled 가 true 일 때만 만들어진다 (꺼져 있으면 /api/stickers/** 는 404)
 */
@RestController
@RequestMapping("/api/stickers")
@RequiredArgsConstructor
@ConditionalOnProperty(name = "tamagotchi.sticker.enabled", havingValue = "true")
public class StickerController {

    private final StickerService stickerService;
    private final UserIdentity userIdentity;
    private final com.tamagochi.tamagochi.service.sticker.StickerEventRecorder eventRecorder;

    /** 스티커 수첩. 처음 부르면 첫 선물(스티커 다섯 장 + 쿠폰)을 한 번 준다 */
    @GetMapping("/{tossUserId}")
    public ResponseEntity<?> album(@PathVariable String tossUserId) {
        return ResponseEntity.ok(stickerService.album(userIdentity.resolve(tossUserId)));
    }

    /** 문구점: 봉지 · 값 셋 · 확률 표 · 규칙 문장 · 천장 · 판 번호 (아무것도 쓰지 않는다) */
    @GetMapping("/packs/{tossUserId}")
    public ResponseEntity<?> shop(@PathVariable String tossUserId) {
        return ResponseEntity.ok(stickerService.shop(userIdentity.resolve(tossUserId)));
    }

    /** 봉지 뜯기 (같은 requestId 는 같은 결과). tamagotchi.sticker.open-enabled 가 꺼져 있으면 400 PACK_OPEN_OFF (아무것도 쓰지 않는다) */
    @PostMapping("/packs/open")
    public ResponseEntity<?> open(@RequestBody StickerRequest r) {
        return ResponseEntity.ok(stickerService.open(userIdentity.resolve(r.getTossUserId()), r.getPack(), r.getRequestId(),
                r.getPay(), r.getCount()));
    }

    /**
     * 화면 사건(문구점 열기 · 확률 화면 · 사기 취소 · 수첩 열기 · 뜯기 연출). 기록용이라 늘 204 이고 흐름을 막지 않는다
     * (모르는 사건 · 값은 조용히 버린다). 인증은 다른 API 와 같다
     */
    @PostMapping("/events")
    public ResponseEntity<?> event(@RequestBody StickerRequest r) {
        eventRecorder.record(userIdentity.resolve(r.getTossUserId()).getId(), r.getType(), r.getPack(), r.getDetail(), r.getCount());
        return ResponseEntity.noContent().build();
    }

    /** 별가루로 바꾸기 (같은 requestId 는 같은 결과) */
    @PostMapping("/exchange")
    public ResponseEntity<?> exchange(@RequestBody StickerRequest r) {
        return ResponseEntity.ok(stickerService.exchange(userIdentity.resolve(r.getTossUserId()), r.getSticker(), r.getRequestId()));
    }
}
