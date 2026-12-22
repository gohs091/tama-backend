package com.tamagochi.tamagochi.controller.friend;

import com.tamagochi.tamagochi.service.auth.UserIdentity;
import com.tamagochi.tamagochi.service.friend.FriendNoteService;
import com.tamagochi.tamagochi.service.friend.FriendService;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/friends")
@RequiredArgsConstructor
public class FriendController {

    private final FriendService friendService;
    private final FriendNoteService friendNoteService;
    private final UserIdentity userIdentity;

    @Getter
    @Setter
    @NoArgsConstructor
    public static class Request {
        private String tossUserId;
        private String code;
        private String kind;
        private String text;
    }

    @GetMapping("/{tossUserId}")
    public ResponseEntity<?> list(@PathVariable String tossUserId) {
        return ResponseEntity.ok(Map.of("friends", friendService.list(userIdentity.resolve(tossUserId))));
    }

    @PostMapping("/accept")
    public ResponseEntity<?> accept(@RequestBody Request r) {
        return ResponseEntity.ok(friendService.accept(userIdentity.resolve(r.getTossUserId()), r.getCode()));
    }

    @PostMapping("/treat")
    public ResponseEntity<?> treat(@RequestBody Request r) {
        return ResponseEntity.ok(friendService.treat(userIdentity.resolve(r.getTossUserId()), r.getCode(), r.getKind()));
    }

    @PostMapping("/seen")
    public ResponseEntity<?> seen(@RequestBody Request r) {
        friendService.seenTreats(userIdentity.resolve(r.getTossUserId()));
        return ResponseEntity.ok().build();
    }

    @PostMapping("/note")
    public ResponseEntity<?> note(@RequestBody Request r) {
        return ResponseEntity.ok(friendNoteService.leave(userIdentity.resolve(r.getTossUserId()), r.getCode(), r.getText()));
    }

    @PostMapping("/note-seen")
    public ResponseEntity<?> noteSeen(@RequestBody Request r) {
        friendNoteService.seen(userIdentity.resolve(r.getTossUserId()), r.getCode());
        return ResponseEntity.ok().build();
    }

    @PostMapping("/remove")
    public ResponseEntity<?> remove(@RequestBody Request r) {
        friendService.remove(userIdentity.resolve(r.getTossUserId()), r.getCode());
        return ResponseEntity.ok().build();
    }
}
