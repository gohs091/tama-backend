package com.tamagochi.tamagochi.controller.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.List;

@Getter
@NoArgsConstructor
public class InkLoadoutRequest {
    private String tossUserId;
    private String mainInkId;
    private List<String> familyInkIds;
}
