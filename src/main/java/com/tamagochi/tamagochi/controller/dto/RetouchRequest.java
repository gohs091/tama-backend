package com.tamagochi.tamagochi.controller.dto;

import com.tamagochi.tamagochi.service.retouch.RetouchService;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.List;

@Getter
@NoArgsConstructor
public class RetouchRequest {
    private String tossUserId;
    private String stage;
    private List<RetouchService.Change> changes;
}
