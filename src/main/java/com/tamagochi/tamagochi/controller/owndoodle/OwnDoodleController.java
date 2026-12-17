package com.tamagochi.tamagochi.controller.owndoodle;

import com.tamagochi.tamagochi.controller.dto.OwnDoodleRequest;
import com.tamagochi.tamagochi.controller.dto.TamagotchiResponse;
import com.tamagochi.tamagochi.service.auth.UserIdentity;
import com.tamagochi.tamagochi.service.owndoodle.OwnDoodleService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * 나만의 끄적이: 보관함 · 값을 내고 그리기 · 다시 그리기 · 알에 데려오기.
 * tamagotchi.own-doodle.enabled 가 켜져 있을 때만 만들어진다 (아니면 404).
 * 거절: NO_EGG · EGG_NOT_YET · ALREADY_HATCHED(알 깨우기) · NOT_ENOUGH_RED_INK(붉은 잉크가 모자라다) · OWN_DOODLE_NOT_READY(지금은 그릴 수 없다 · 아직 그리는 중) · OWN_DOODLE_NOT_FOUND · OWN_DOODLE_STUCK(계속 실패)
 */
@RestController
@RequestMapping("/api/own-doodles")
@RequiredArgsConstructor
@ConditionalOnProperty(name = "tamagotchi.own-doodle.enabled", havingValue = "true")
public class OwnDoodleController {

    private final OwnDoodleService ownDoodleService;
    private final UserIdentity userIdentity;

    /** 값 · 지금 살 수 있나 · 내가 그린 끄적이들. 그리는 중이면 앱이 이 주소를 다시 불러 진행을 본다 */
    @GetMapping("/{tossUserId}")
    public ResponseEntity<?> shelf(@PathVariable String tossUserId) {
        return ResponseEntity.ok(ownDoodleService.shelf(userIdentity.resolve(tossUserId)));
    }

    /** 첫날 그려 둔 알 속 밑그림 (없으면 204). 기기를 바꿔도 알이 남게 앱이 되찾는다 */
    @GetMapping("/{tossUserId}/egg")
    public ResponseEntity<?> egg(@PathVariable String tossUserId) {
        var e = ownDoodleService.egg(userIdentity.resolve(tossUserId));
        return e == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(e);
    }

    /** 첫날 그린 알 속 밑그림을 맡긴다 (sketch: jpeg data URL · show: 도트 png data URL). 그림은 만들지 않는다 */
    @PutMapping("/egg")
    public ResponseEntity<?> keepEgg(@RequestBody OwnDoodleRequest r) {
        ownDoodleService.keepEgg(userIdentity.resolve(r.getTossUserId()), r.getSketch(), r.getShow(), r.getSource());
        return ResponseEntity.ok().build();
    }

    /** 그려 둔 단계의 옆모습 (BABY · CHILD · ADULT → data URL, 아직 그리지 않은 단계는 빠진다). 앱이 데려올 때 기기에 넣는다 */
    @GetMapping("/{tossUserId}/{id}/images")
    public ResponseEntity<?> images(@PathVariable String tossUserId, @PathVariable String id) {
        return ResponseEntity.ok(ownDoodleService.sides(userIdentity.resolve(tossUserId), id));
    }

    /** 결제 전: 밑그림을 무엇으로 읽었는지 (kind: 한글 이름, 못 알아보면 null). 그림은 만들지 않는다 */
    @PostMapping("/read")
    public ResponseEntity<?> read(@RequestBody OwnDoodleRequest r) {
        return ResponseEntity.ok(ownDoodleService.read(userIdentity.resolve(r.getTossUserId()), r.getSketch()));
    }

    /**
     * 고른 사진으로 끄적이를 만들 수 있는지 미리 본다 (sketch: 사진 base64 또는 data URL). 그림은 만들지 않는다.
     * 답: ok · reject(person | no_subject | many_subjects | unsafe) · kind(읽은 이름). 괜찮으면 앱이 그 사진으로 알을 만든다 (PUT /egg 의 source: "photo")
     */
    @PostMapping("/photo-check")
    public ResponseEntity<?> photoCheck(@RequestBody OwnDoodleRequest r) {
        return ResponseEntity.ok(ownDoodleService.checkPhoto(userIdentity.resolve(r.getTossUserId()), r.getSketch()));
    }

    /** 값을 내고 밑그림에 숨을 불어넣는다 (sketch: 밑그림 base64, requestId: 앱이 만든 요청 id, kind: 확인 · 고친 이름) */
    @PostMapping("/buy")
    public ResponseEntity<?> buy(@RequestBody OwnDoodleRequest r) {
        return ResponseEntity.ok(ownDoodleService.buy(userIdentity.resolve(r.getTossUserId()), r.getSketch(), r.getRequestId(), r.getFaction(), r.getKind()));
    }

    /**
     * 첫날 그려 둔 알을 깨운다: 그 밑그림으로 첫 나만의 끄적이를 값 없이 만든다 (requestId · via: morning | ad | ios · faction · kind).
     * 돌려주는 모양은 buy 와 같다. 거절: NO_EGG(알이 없다) · EGG_NOT_YET(morning 인데 오늘 그렸다) · ALREADY_HATCHED(이미 한 마리가 있다) · BAD_VIA
     */
    @PostMapping("/hatch")
    public ResponseEntity<?> hatch(@RequestBody OwnDoodleRequest r) {
        return ResponseEntity.ok(ownDoodleService.hatch(userIdentity.resolve(r.getTossUserId()), r.getRequestId(), r.getVia(), r.getFaction(), r.getKind()));
    }

    /** 자랑하기 미리보기 그림의 주소 (id: 끄적이). 공유 주소에 붙일 1200×630 카드를 만들어 돌려준다 (그림 모델을 부르지 않는다) */
    @PostMapping("/share-card")
    public ResponseEntity<?> shareCard(@RequestBody OwnDoodleRequest r) {
        return ResponseEntity.ok(ownDoodleService.shareCard(userIdentity.resolve(r.getTossUserId()), r.getId()));
    }

    /** 그리다 멈춘 끄적이를 값 없이 다시 그린다 */
    @PostMapping("/retry")
    public ResponseEntity<?> retry(@RequestBody OwnDoodleRequest r) {
        return ResponseEntity.ok(ownDoodleService.retry(userIdentity.resolve(r.getTossUserId()), r.getId()));
    }

    /** 그린 끄적이를 지금의 알에 데려온다. replace: true 면 지금 키우는 끄적이와 헤어지고 바로 데려온다. 바뀐 끄적이를 돌려준다 */
    @PostMapping("/adopt")
    public ResponseEntity<?> adopt(@RequestBody OwnDoodleRequest r) {
        return ResponseEntity.ok(TamagotchiResponse.from(ownDoodleService.adopt(userIdentity.resolve(r.getTossUserId()), r.getId(), Boolean.TRUE.equals(r.getReplace()))));
    }
}
