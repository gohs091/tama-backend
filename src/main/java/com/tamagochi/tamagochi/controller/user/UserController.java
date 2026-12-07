package com.tamagochi.tamagochi.controller.user;

import com.tamagochi.tamagochi.controller.dto.JoinRequest;
import com.tamagochi.tamagochi.controller.dto.UserResponse;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.service.auth.UserIdentity;
import com.tamagochi.tamagochi.service.user.UserProfileService;
import com.tamagochi.tamagochi.service.user.UserService;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/user")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;
    private final UserProfileService userProfileService;
    private final UserIdentity userIdentity;
    private final com.tamagochi.tamagochi.service.user.UserWithdrawalService userWithdrawalService;

    @PostMapping("/join")
    public ResponseEntity<?> join(@RequestBody JoinRequest request) {
        userIdentity.requireSame(request.getTossUserId());
        User user = userService.createUser(
                request.getTossUserId(),
                request.getNickname()
        );
        return ResponseEntity.ok(UserResponse.from(userProfileService.ensureProfile(user)));
    }

    /** 내 유저 코드와 닉네임 */
    @GetMapping("/me/{tossUserId}")
    public ResponseEntity<?> me(@PathVariable String tossUserId) {
        return ResponseEntity.ok(UserResponse.from(userProfileService.ensureProfile(userIdentity.resolve(tossUserId))));
    }

    @Getter
    @NoArgsConstructor
    public static class NicknameRequest {
        private String tossUserId;
        private String nickname;
    }

    @Getter
    @NoArgsConstructor
    public static class WithdrawRequest {
        private String tossUserId;
    }

    /**
     * 탈퇴(내 정보 지우기). 되돌릴 수 없다: 그림 · 닉네임 · 토스 계정과의 연결을 지운다 (결제 기록은 법이 정한 기간 동안 남는다).
     * 자동 결제가 켜진 화가 회원이면 거절한다. 같은 계정으로 다시 들어오면 새 유저로 처음부터 시작한다
     */
    @PostMapping("/withdraw")
    public ResponseEntity<?> withdraw(@RequestBody WithdrawRequest request) {
        User user = userIdentity.resolve(request.getTossUserId());
        userWithdrawalService.withdraw(user);
        return ResponseEntity.ok(java.util.Map.of("withdrawn", true));
    }

    /** 닉네임 바꾸기 (다른 사람과 같아도 된다) */
    @PostMapping("/nickname")
    public ResponseEntity<?> changeNickname(@RequestBody NicknameRequest request) {
        User user = userIdentity.resolve(request.getTossUserId());
        return ResponseEntity.ok(UserResponse.from(userProfileService.changeNickname(user, request.getNickname())));
    }
}
