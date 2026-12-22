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

    @GetMapping("/ad-reward/{tossUserId}")
    public ResponseEntity<?> adRewardStatus(@PathVariable String tossUserId) {
        return ResponseEntity.ok(pointService.adRewardStatus(userIdentity.resolve(tossUserId)));
    }

    @GetMapping("/pouch/{tossUserId}")
    public ResponseEntity<?> pouch(@PathVariable String tossUserId) {
        return ResponseEntity.ok(inkPouchService.view(userIdentity.resolve(tossUserId)));
    }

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
