package com.tamagochi.tamagochi.controller.auth;

import com.tamagochi.tamagochi.controller.dto.TossLoginRequest;
import com.tamagochi.tamagochi.service.auth.DeviceAuthService;
import com.tamagochi.tamagochi.service.auth.TossAuthService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final TossAuthService tossAuthService;
    private final DeviceAuthService deviceAuthService;

    /** 토스 앱에서 받은 일회용 코드로 로그인하고 토큰을 받는다. */
    @PostMapping("/toss")
    public ResponseEntity<?> login(@RequestBody TossLoginRequest request) {
        return ResponseEntity.ok(tossAuthService.login(request.getCode()));
    }

    /** 스토어판(토스 밖의 앱)의 로그인 요청: 앱이 처음 켤 때 만든 기기 번호와 비밀값 */
    @lombok.Getter
    @lombok.Setter
    @lombok.NoArgsConstructor
    public static class DeviceLoginRequest {
        private String deviceId;
        private String secret;
    }

    /**
     * 스토어판의 로그인: 처음 보는 기기면 손님 사용자를 만들어 묶고, 아는 기기면 비밀값이 맞을 때 토큰을 준다.
     * 답은 토스 로그인과 같은 꼴 {tossUserId, token, expiresInSeconds} + fresh(이번에 만든 계정).
     * 거절: STORE_CLOSED(닫혀 있다) · STORE_BUSY(오늘 새 계정이 너무 많다) · 401(번호 · 비밀값이 틀렸다)
     */
    @PostMapping("/device")
    public ResponseEntity<?> device(@RequestBody DeviceLoginRequest request) {
        return ResponseEntity.ok(deviceAuthService.login(request.getDeviceId(), request.getSecret()));
    }
}

