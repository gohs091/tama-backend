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

/**
 * 친구: 초대 주소로 맺기 · 내 친구들 · 끊기.
 * 거절: FRIEND_NOT_FOUND · FRIEND_SELF · FRIEND_FULL · NOTE_EMPTY · NOTE_BANNED · NOTE_MUTED (400, {code, message})
 */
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
        /** 친구의 유저 코드 (초대 주소에 실려 온 값. 하이픈이 있어도 된다) */
        private String code;
        /** 덤으로 먹이기: meat · pill */
        private String kind;
        /** 한마디 남기기: 남길 말 */
        private String text;
    }

    /** 내 친구들과 그 끄적이 */
    @GetMapping("/{tossUserId}")
    public ResponseEntity<?> list(@PathVariable String tossUserId) {
        return ResponseEntity.ok(Map.of("friends", friendService.list(userIdentity.resolve(tossUserId))));
    }

    /** 초대 주소로 들어왔다: 그 주소를 보낸 사람과 친구가 된다. 답: {friend, fresh} */
    @PostMapping("/accept")
    public ResponseEntity<?> accept(@RequestBody Request r) {
        return ResponseEntity.ok(friendService.accept(userIdentity.resolve(r.getTossUserId()), r.getCode()));
    }

    /** 내 끄적이에게 먹일 때 놀러 온 친구(code)의 끄적이도 덤으로 먹는다. 답: {ok, left} */
    @PostMapping("/treat")
    public ResponseEntity<?> treat(@RequestBody Request r) {
        return ResponseEntity.ok(friendService.treat(userIdentity.resolve(r.getTossUserId()), r.getCode(), r.getKind()));
    }

    /** 친구들이 준 고기 · 알약을 봤다 */
    @PostMapping("/seen")
    public ResponseEntity<?> seen(@RequestBody Request r) {
        friendService.seenTreats(userIdentity.resolve(r.getTossUserId()));
        return ResponseEntity.ok().build();
    }

    /** 친구(code)에게 한마디를 남긴다 (다시 남기면 덮어쓴다). 답: {text} — 다듬어져 남은 말 */
    @PostMapping("/note")
    public ResponseEntity<?> note(@RequestBody Request r) {
        return ResponseEntity.ok(friendNoteService.leave(userIdentity.resolve(r.getTossUserId()), r.getCode(), r.getText()));
    }

    /** 친구(code)가 남긴 한마디를 봤다 */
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
