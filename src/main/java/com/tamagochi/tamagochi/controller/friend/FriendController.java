package com.tamagochi.tamagochi.controller.friend;

import com.tamagochi.tamagochi.service.auth.UserIdentity;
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
 * 거절: FRIEND_NOT_FOUND · FRIEND_SELF · FRIEND_FULL (400, {code, message})
 */
@RestController
@RequestMapping("/api/friends")
@RequiredArgsConstructor
public class FriendController {

    private final FriendService friendService;
    private final UserIdentity userIdentity;

    @Getter
    @Setter
    @NoArgsConstructor
    public static class Request {
        private String tossUserId;
        /** 친구의 유저 코드 (초대 주소에 실려 온 값. 하이픈이 있어도 된다) */
        private String code;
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

    @PostMapping("/remove")
    public ResponseEntity<?> remove(@RequestBody Request r) {
        friendService.remove(userIdentity.resolve(r.getTossUserId()), r.getCode());
        return ResponseEntity.ok().build();
    }
}
