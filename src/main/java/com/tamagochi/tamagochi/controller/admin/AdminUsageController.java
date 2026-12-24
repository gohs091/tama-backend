package com.tamagochi.tamagochi.controller.admin;

import com.tamagochi.tamagochi.exception.ForbiddenException;
import com.tamagochi.tamagochi.service.usage.UsageSummaryService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

@RestController
@RequestMapping("/api/admin/usage-summary")
@RequiredArgsConstructor
@ConditionalOnExpression("!'${tamagotchi.admin.key:}'.isEmpty()")
public class AdminUsageController {

    private final UsageSummaryService usageSummary;

    @Value("${tamagotchi.admin.key:}")
    private String adminKey;

    @GetMapping
    public ResponseEntity<UsageSummaryService.Summary> summary(@RequestHeader(value = "X-Admin-Key", required = false) String key,
                                                               @RequestParam(defaultValue = "14") int days,
                                                               @RequestParam(required = false) String prefix) {
        if (key == null || !MessageDigest.isEqual(key.getBytes(StandardCharsets.UTF_8), adminKey.getBytes(StandardCharsets.UTF_8))) {
            throw new ForbiddenException("관리자 키가 필요해요.");
        }
        return ResponseEntity.ok(usageSummary.summary(days, prefix));
    }
}
