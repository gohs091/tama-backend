package com.tamagochi.tamagochi.controller.point;

import com.tamagochi.tamagochi.controller.dto.EarnPointRequest;
import com.tamagochi.tamagochi.controller.dto.ExchangeInkRequest;
import com.tamagochi.tamagochi.controller.dto.InkBathRequest;
import com.tamagochi.tamagochi.controller.dto.PointBalanceResponse;
import com.tamagochi.tamagochi.controller.dto.PointTransactionResponse;
import com.tamagochi.tamagochi.controller.dto.PouchSettleRequest;
import com.tamagochi.tamagochi.controller.dto.PurchasePointRequest;
import com.tamagochi.tamagochi.controller.dto.VisitRewardRequest;
import com.tamagochi.tamagochi.domain.point.PointTransaction;
import com.tamagochi.tamagochi.domain.point.PointWallet;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.service.auth.UserIdentity;
import com.tamagochi.tamagochi.service.point.InkBathService;
import com.tamagochi.tamagochi.service.point.InkPouchService;
import com.tamagochi.tamagochi.service.point.PointService;
import com.tamagochi.tamagochi.service.point.VisitRewardService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/point")
@RequiredArgsConstructor
public class PointController {

    private final PointService pointService;
    private final UserIdentity userIdentity;
    private final InkBathService inkBathService;
    private final VisitRewardService visitRewardService;
    private final InkPouchService inkPouchService;

    /** 접속 보상: 4시간마다 앱에 들어오면 잉크 100. 아직이면 받지 않고 남은 시간만 알려준다 */
    @PostMapping("/visit-reward")
    public ResponseEntity<?> visitReward(@RequestBody VisitRewardRequest request) {
        return ResponseEntity.ok(visitRewardService.claim(userIdentity.resolve(request.getTossUserId())));
    }

    @PostMapping("/earn")
    public ResponseEntity<?> earn(@RequestBody EarnPointRequest request) {
        User user = userIdentity.resolve(request.getTossUserId());

        PointTransaction transaction = pointService.earnAdReward(
                user,
                request.getIdempotencyKey(),
                request.getWatchMs()
        );
        return ResponseEntity.ok(PointTransactionResponse.from(transaction));
    }

    /** 광고 보상을 지금 받을 수 있는지, 다음까지 몇 초인지, 오늘 몇 번 남았는지 */
    @GetMapping("/ad-reward/{tossUserId}")
    public ResponseEntity<?> adRewardStatus(@PathVariable String tossUserId) {
        return ResponseEntity.ok(pointService.adRewardStatus(userIdentity.resolve(tossUserId)));
    }

    /** 잉크 주머니: 사냥으로 쌓인 양 · 상한 · 광고 정산 배수 · 오늘 남은 광고 · 다음 광고 시각 */
    @GetMapping("/pouch/{tossUserId}")
    public ResponseEntity<?> pouch(@PathVariable String tossUserId) {
        return ResponseEntity.ok(inkPouchService.view(userIdentity.resolve(tossUserId)));
    }

    /** 잉크 주머니 정산. 그대로 받거나 광고를 보고 3배로. 막히면 code(POUCH_EMPTY · AD_COOLDOWN · AD_DAILY_LIMIT · AD_SHORT_WATCH)와 함께 400 */
    @PostMapping("/pouch/settle")
    public ResponseEntity<?> settlePouch(@RequestBody PouchSettleRequest request) {
        User user = userIdentity.resolve(request.getTossUserId());
        return ResponseEntity.ok(inkPouchService.settle(user, Boolean.TRUE.equals(request.getWithAd()),
                request.getRequestId(), request.getWatchMs()));
    }

    @PostMapping("/purchase")
    public ResponseEntity<?> purchase(@RequestBody PurchasePointRequest request) {
        User user = userIdentity.resolve(request.getTossUserId());

        PointTransaction transaction = pointService.purchasePoint(
                user, request.getOrderId(), request.getSku(), Boolean.TRUE.equals(request.getRedInk()));
        return ResponseEntity.ok(PointTransactionResponse.from(transaction));
    }

    /** 붉은 잉크로 검은 잉크를 바꾼다. 바꾼 뒤의 두 잔액을 돌려준다 */
    @PostMapping("/exchange")
    public ResponseEntity<?> exchange(@RequestBody ExchangeInkRequest request) {
        User user = userIdentity.resolve(request.getTossUserId());

        PointWallet wallet = pointService.exchangeInk(user, request.getPackId(), request.getRequestId());
        return ResponseEntity.ok(PointBalanceResponse.from(wallet));
    }

    @GetMapping("/balance/{tossUserId}")
    public ResponseEntity<?> balance(@PathVariable String tossUserId) {
        User user = userIdentity.resolve(tossUserId);

        PointWallet wallet = pointService.getWallet(user);
        return ResponseEntity.ok(PointBalanceResponse.from(wallet));
    }

    @GetMapping("/ink-bath/{tossUserId}")
    public ResponseEntity<?> inkBathStatus(@PathVariable String tossUserId) {
        return ResponseEntity.ok(inkBathService.status(userIdentity.resolve(tossUserId)));
    }

    @PostMapping("/ink-bath/start")
    public ResponseEntity<?> inkBathStart(@RequestBody InkBathRequest request) {
        return ResponseEntity.ok(inkBathService.start(userIdentity.resolve(request.getTossUserId())));
    }

    @PostMapping("/ink-bath/stop")
    public ResponseEntity<?> inkBathStop(@RequestBody InkBathRequest request) {
        return ResponseEntity.ok(inkBathService.stop(userIdentity.resolve(request.getTossUserId())));
    }
}
