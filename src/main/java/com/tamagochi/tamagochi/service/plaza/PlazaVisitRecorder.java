package com.tamagochi.tamagochi.service.plaza;

import com.tamagochi.tamagochi.service.usage.UsageRecorder;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class PlazaVisitRecorder implements PlazaService.Visits {

    private final PlazaService plazaService;
    private final UsageRecorder usageRecorder;

    @PostConstruct
    void install() {
        plazaService.setVisits(this);
    }

    @Override
    public void left(long userId, String kind, long enteredAt, long leftAt, int kills, int chats) {
        usageRecorder.plazaVisit(userId, kind, enteredAt, leftAt, kills, chats);
    }
}
