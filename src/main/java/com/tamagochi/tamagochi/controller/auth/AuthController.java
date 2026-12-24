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

    @PostMapping("/toss")
    public ResponseEntity<?> login(@RequestBody TossLoginRequest request) {
        return ResponseEntity.ok(tossAuthService.login(request.getCode()));
    }

    @lombok.Getter
    @lombok.Setter
    @lombok.NoArgsConstructor
    public static class DeviceLoginRequest {
        private String deviceId;
        private String secret;
    }

    @PostMapping("/device")
    public ResponseEntity<?> device(@RequestBody DeviceLoginRequest request) {
        return ResponseEntity.ok(deviceAuthService.login(request.getDeviceId(), request.getSecret()));
    }
}
