package com.tamagochi.tamagochi.config;

import com.tamagochi.tamagochi.controller.battle.MeetBattleSocketHandler;
import com.tamagochi.tamagochi.controller.plaza.PlazaSocketHandler;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

@Configuration
@EnableWebSocket
@RequiredArgsConstructor
public class MeetBattleSocketConfig implements WebSocketConfigurer {

    private final MeetBattleSocketHandler handler;
    private final PlazaSocketHandler plazaHandler;

    @Value("${app.cors.allowed-origins:*}")
    private String[] allowedOrigins;

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(handler, "/ws/battle").setAllowedOriginPatterns(allowedOrigins);
        registry.addHandler(plazaHandler, "/ws/plaza").setAllowedOriginPatterns(allowedOrigins);
    }

}
