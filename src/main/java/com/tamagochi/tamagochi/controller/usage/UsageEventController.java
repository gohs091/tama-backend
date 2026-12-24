package com.tamagochi.tamagochi.controller.usage;

import com.fasterxml.jackson.databind.JsonNode;
import com.tamagochi.tamagochi.service.auth.UserIdentity;
import com.tamagochi.tamagochi.service.usage.UsageEventService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/usage-events")
@RequiredArgsConstructor
public class UsageEventController {

    private final UserIdentity identity;
    private final UsageEventService usageEvents;

    @PostMapping
    public ResponseEntity<Void> record(@RequestBody JsonNode body) {
        usageEvents.record(identity.current().getId(), body);
        return ResponseEntity.noContent().build();
    }
}
