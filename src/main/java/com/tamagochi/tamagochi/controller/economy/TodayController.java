package com.tamagochi.tamagochi.controller.economy;

import com.tamagochi.tamagochi.controller.dto.TodayRequest;
import com.tamagochi.tamagochi.service.auth.UserIdentity;
import com.tamagochi.tamagochi.service.economy.TodayService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * 오늘의 할 일: 출석 도장과 잉크 퀘스트. 모든 응답은 같은 모양(TodayService.TodayView)이다.
 * 출석(economy.attendance.enabled)과 퀘스트(economy.quest.enabled)가 둘 다 꺼져 있으면 이 API 는 없다 (404, 예전 서버와 같다).
 * 하나만 켜져 있으면 꺼진 쪽은 enabled=false 로 비워 보이고, 꺼진 쪽의 POST 는 ATTENDANCE_OFF · QUEST_OFF 로 거절한다.
 */
@RestController
@RequestMapping("/api/today")
@RequiredArgsConstructor
@ConditionalOnExpression("${economy.attendance.enabled:false} or ${economy.quest.enabled:false}")
public class TodayController {

    private final TodayService todayService;
    private final UserIdentity userIdentity;

    /** 지금 상태. 아무것도 주지 않는다 (접속 보상도 여기서 받지 않는다) */
    @GetMapping
    public ResponseEntity<?> get(@RequestParam(required = false) String tossUserId) {
        return ResponseEntity.ok(todayService.view(userIdentity.resolve(tossUserId)));
    }

    /** 오늘 도장을 찍는다. 날짜는 서버가 정한다 */
    @PostMapping("/attend")
    public ResponseEntity<?> attend(@RequestBody TodayRequest request) {
        return ResponseEntity.ok(todayService.attend(userIdentity.resolve(request.getTossUserId())));
    }

    /** 끝낸 퀘스트의 잉크를 받는다. 끝냈는지는 서버가 다시 센다 */
    @PostMapping("/quests/{id}/claim")
    public ResponseEntity<?> claim(@PathVariable String id, @RequestBody TodayRequest request) {
        return ResponseEntity.ok(todayService.claimQuest(userIdentity.resolve(request.getTossUserId()), id));
    }
}
