package com.tamagochi.tamagochi.controller.owndoodle;

import com.tamagochi.tamagochi.controller.dto.OwnDoodleRequest;
import com.tamagochi.tamagochi.controller.dto.TamagotchiResponse;
import com.tamagochi.tamagochi.service.auth.UserIdentity;
import com.tamagochi.tamagochi.service.owndoodle.OwnDoodleService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/own-doodles")
@RequiredArgsConstructor
@ConditionalOnProperty(name = "tamagotchi.own-doodle.enabled", havingValue = "true")
public class OwnDoodleController {

    private final OwnDoodleService ownDoodleService;
    private final UserIdentity userIdentity;

    @GetMapping("/{tossUserId}")
    public ResponseEntity<?> shelf(@PathVariable String tossUserId) {
        return ResponseEntity.ok(ownDoodleService.shelf(userIdentity.resolve(tossUserId)));
    }

    @GetMapping("/{tossUserId}/egg")
    public ResponseEntity<?> egg(@PathVariable String tossUserId) {
        var e = ownDoodleService.egg(userIdentity.resolve(tossUserId));
        return e == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(e);
    }

    @PutMapping("/egg")
    public ResponseEntity<?> keepEgg(@RequestBody OwnDoodleRequest r) {
        ownDoodleService.keepEgg(userIdentity.resolve(r.getTossUserId()), r.getSketch(), r.getShow(), r.getSource());
        return ResponseEntity.ok().build();
    }

    @GetMapping("/{tossUserId}/{id}/images")
    public ResponseEntity<?> images(@PathVariable String tossUserId, @PathVariable String id) {
        return ResponseEntity.ok(ownDoodleService.sides(userIdentity.resolve(tossUserId), id));
    }

    @PostMapping("/read")
    public ResponseEntity<?> read(@RequestBody OwnDoodleRequest r) {
        return ResponseEntity.ok(ownDoodleService.read(userIdentity.resolve(r.getTossUserId()), r.getSketch()));
    }

    @PostMapping("/photo-check")
    public ResponseEntity<?> photoCheck(@RequestBody OwnDoodleRequest r) {
        return ResponseEntity.ok(ownDoodleService.checkPhoto(userIdentity.resolve(r.getTossUserId()), r.getSketch()));
    }

    @PostMapping("/buy")
    public ResponseEntity<?> buy(@RequestBody OwnDoodleRequest r) {
        return ResponseEntity.ok(ownDoodleService.buy(userIdentity.resolve(r.getTossUserId()), r.getSketch(), r.getRequestId(), r.getFaction(), r.getKind()));
    }

    @PostMapping("/hatch")
    public ResponseEntity<?> hatch(@RequestBody OwnDoodleRequest r) {
        return ResponseEntity.ok(ownDoodleService.hatch(userIdentity.resolve(r.getTossUserId()), r.getRequestId(), r.getVia(), r.getFaction(), r.getKind()));
    }

    @PostMapping("/share-card")
    public ResponseEntity<?> shareCard(@RequestBody OwnDoodleRequest r) {
        return ResponseEntity.ok(ownDoodleService.shareCard(userIdentity.resolve(r.getTossUserId()), r.getId()));
    }

    @PostMapping("/retry")
    public ResponseEntity<?> retry(@RequestBody OwnDoodleRequest r) {
        return ResponseEntity.ok(ownDoodleService.retry(userIdentity.resolve(r.getTossUserId()), r.getId()));
    }

    @PostMapping("/adopt")
    public ResponseEntity<?> adopt(@RequestBody OwnDoodleRequest r) {
        return ResponseEntity.ok(TamagotchiResponse.from(ownDoodleService.adopt(userIdentity.resolve(r.getTossUserId()), r.getId(), Boolean.TRUE.equals(r.getReplace()))));
    }
}
