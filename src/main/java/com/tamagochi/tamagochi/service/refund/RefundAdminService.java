package com.tamagochi.tamagochi.service.refund;

import com.tamagochi.tamagochi.domain.membership.PainterMembership;
import com.tamagochi.tamagochi.domain.point.IapProduct;
import com.tamagochi.tamagochi.domain.point.PointTransaction;
import com.tamagochi.tamagochi.domain.point.PointWallet;
import com.tamagochi.tamagochi.domain.point.TransactionStatus;
import com.tamagochi.tamagochi.domain.point.TransactionType;
import com.tamagochi.tamagochi.domain.refund.RefundHints;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.repository.membership.PainterMembershipRepository;
import com.tamagochi.tamagochi.repository.point.PointTransactionRepository;
import com.tamagochi.tamagochi.repository.point.PointWalletRepository;
import com.tamagochi.tamagochi.repository.user.NicknameHistoryRepository;
import com.tamagochi.tamagochi.repository.user.UserRepository;
import com.tamagochi.tamagochi.service.membership.PainterMembershipService;
import com.tamagochi.tamagochi.service.point.IapOrderStatusReader;
import com.tamagochi.tamagochi.service.point.IapOrderStatusReader.IapOrderStatus;
import com.tamagochi.tamagochi.service.point.PointService;
import com.tamagochi.tamagochi.service.user.NicknameRules;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * 환불 처리 화면(관리자)의 일: 주문을 찾아 "산 것이 남아 있는지" 보여 주고, 환불이 끝난 주문의 잉크를 거둔다.
 * <p>
 * 환불 흐름: 유저가 토스 앱에서 환불을 요청 → 토스 콘솔 "환불 내역"에 주문 번호가 뜬다 → 주인이 7영업일 안에 승인/반려한다.
 * 토스는 산 것을 썼는지 모르므로 판단은 우리 기록으로 한다. 환불이 끝나도 잉크는 저절로 빠지지 않아서 여기서 거둔다.
 * (정기결제인 화가 회원은 토스 웹훅이 REVOKED 를 알려 주면 {@link PainterMembershipService} 가 혜택을 거둔다.)
 * <p>
 * 잉크 주문 = point_transaction 에서 키가 "iap-" + 주문 번호인 지급(EARN) 내역. 거둔 기록 = 키가 "refund-" + 주문 번호인 사용(USE) 내역.
 * 거둔 기록이 있으면 다시 거두지 않는다.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class RefundAdminService {

    /** 환불된 주문의 잉크를 거둔 내역의 키 앞머리 (point_transaction.idempotency_key = 이것 + 주문 번호) */
    public static final String REFUND_KEY_PREFIX = "refund-";

    static final int MAX_ORDERS = 200;          // 최근 주문 · 찾기 결과의 상한
    static final int MAX_SCAN = 100;            // 한 번에 토스에 묻는 주문 수
    static final int MAX_SCAN_ERRORS = 3;       // 토스 호출이 이만큼 연달아 실패하면 멈춘다
    private static final int MAX_USERS = 20;            // 닉네임으로 찾을 때 보는 유저 수
    private static final int MAX_ORDERS_PER_USER = 50;  // 유저 한 명에게서 보는 잉크 주문 수
    private static final int MAX_NOTE = 200;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");

    private final PointTransactionRepository transactionRepository;
    private final PointWalletRepository walletRepository;
    private final PainterMembershipRepository membershipRepository;
    private final UserRepository userRepository;
    private final NicknameHistoryRepository historyRepository;
    private final IapOrderStatusReader statusReader;
    private final Clock clock;

    // ---------- 화면에 주는 모양 ----------

    public record UserView(Long id, String userCode, String nickname) {
    }

    /** 지금 지갑: 붉은 잉크와 검은 잉크 */
    public record WalletView(int redInk, int ink) {
    }

    public record FoundUser(Long id, String userCode, String nickname, WalletView wallet) {
    }

    public record ProductView(String name, String sku, int priceWon) {
    }

    /** 이미 거뒀는지와 거둔 양 · 시각 */
    public record ReclaimView(boolean done, int amount, String at) {
    }

    /** 주문 한 건. kind 는 INK(잉크 묶음) 또는 MEMBERSHIP(화가 회원) */
    public interface OrderView {
        String kind();

        String orderId();

        /** 정렬용: 산 시각 */
        String at();
    }

    /**
     * 잉크 주문. currency 는 RED(붉은 잉크) 또는 INK(예전 앱의 검은 잉크, legacy = true).
     * hint · refundableAmount 는 그 주문이 준 잉크와 같은 잉크의 지금 잔액으로 어림한 것이다 ({@link RefundHints#judgeInk}).
     * product 는 지급량으로 거꾸로 찾은 상품이라 표에 없는 양이면 null 이다.
     * inkSpentAfter(그 뒤로 쓴 검은 잉크)는 예전 앱 주문에만 있다.
     */
    public record InkOrder(String kind, String orderId, UserView user, String purchasedAt, String currency, boolean legacy,
                           int granted, ProductView product, WalletView wallet,
                           long redInkSpentAfter, long redInkBoughtAfter, Long inkSpentAfter,
                           RefundHints.InkUse hint, int refundableAmount, ReclaimView reclaim) implements OrderView {
        @Override
        public String at() {
            return purchasedAt;
        }
    }

    /** 화가 회원 주문. planName · cycleDays · priceWon · proRata 는 표에 없는 SKU 면 null 이다 */
    public record MembershipOrder(String kind, String orderId, UserView user, String sku, String planName, Integer cycleDays,
                                  Integer priceWon, String status, boolean accessGranted, boolean autoRenew,
                                  String createdAt, String expiresAt, String revokedAt, RefundHints.ProRata proRata) implements OrderView {
        @Override
        public String at() {
            return createdAt;
        }
    }

    public record Lookup(List<FoundUser> users, List<OrderView> orders) {
    }

    /** 최근 주문 표의 한 줄 (토스에 묻지 않고, 잔액도 보지 않는 가벼운 줄) */
    public record RecentRow(String kind, String orderId, UserView user, String at, String name, Integer priceWon,
                            String status, boolean reclaimed, int reclaimedAmount) {
    }

    public record Recent(int days, List<RecentRow> orders) {
    }

    /**
     * 잉크를 거둔 결과. requested: 거두려던 양(이미 거둔 주문을 다시 부르면 null), reclaimed: 실제로 거둔 양,
     * shortfall: 지갑이 모자라 못 거둔 양(다시 부른 경우에는 그 주문이 준 양에서 거둔 양을 뺀 것), alreadyReclaimed: 전에 이미 거둔 주문이라 이번에는 빼지 않았다.
     */
    public record ReclaimResult(String orderId, String currency, Integer requested, int reclaimed, int shortfall,
                                boolean alreadyReclaimed, WalletView wallet, String reclaimedAt, String message) {
    }

    public record ScanHit(InkOrder order, IapOrderStatus toss) {
    }

    /**
     * 환불된 주문 찾기의 결과. candidates: 아직 거두지 않은 최근 잉크 주문 수, checked: 토스가 답한 수, failed: 토스 호출이 실패한 수,
     * stoppedEarly: 연달아 실패해서 중간에 멈췄다, checkOff: 이 서버는 토스 확인이 꺼져 있다, refunded: 환불이 끝난 주문들.
     */
    public record ScanResult(int days, int candidates, int checked, int failed, boolean stoppedEarly, boolean checkOff,
                             String message, List<ScanHit> refunded) {
    }

    // ---------- 찾기 ----------

    /** 주문 번호 · 유저 코드 · 닉네임(지금 · 예전) 가운데 넣은 것으로 주문을 찾는다. 새것부터 */
    public Lookup lookup(String orderId, String code, String nickname) {
        boolean byOrder = orderId != null && !orderId.isBlank();
        boolean byCode = code != null && !code.isBlank();
        boolean byNickname = nickname != null && !nickname.isBlank();
        if (!byOrder && !byCode && !byNickname) {
            throw new IllegalArgumentException("주문 번호 · 유저 코드 · 닉네임 가운데 하나를 넣어 주세요.");
        }

        Map<Long, WalletView> wallets = new HashMap<>();
        Map<String, OrderView> orders = new LinkedHashMap<>();   // 종류 + 주문 번호로 겹치지 않게
        if (byOrder) {
            String id = cleanOrderId(orderId);
            findInkPurchase(id).ifPresent(t -> orders.put("INK " + id, inkOrder(t, wallets)));
            membershipRepository.findByOrderId(id).ifPresent(m -> orders.put("MEMBERSHIP " + id,
                    membershipOrder(m, userRepository.findById(m.getUserId()).orElse(null))));
        }

        Map<Long, User> users = new LinkedHashMap<>();
        if (byCode) {
            String normalized = NicknameRules.normalizeCode(code);
            if (normalized == null) throw new IllegalArgumentException("유저 코드 형식이 아니에요.");
            userRepository.findByUserCode(normalized).ifPresent(u -> users.put(u.getId(), u));
        }
        if (byNickname) {
            String n = nickname.strip();
            userRepository.findTop50ByNickname(n).forEach(u -> users.putIfAbsent(u.getId(), u));
            historyRepository.findTop50ByNicknameOrderByChangedAtDesc(n)
                    .forEach(h -> userRepository.findById(h.getUserId()).ifPresent(u -> users.putIfAbsent(u.getId(), u)));
        }
        List<FoundUser> found = new ArrayList<>();
        for (User u : users.values().stream().limit(MAX_USERS).toList()) {
            found.add(new FoundUser(u.getId(), NicknameRules.formatCode(u.getUserCode()), u.getNickname(), walletOf(u.getId(), wallets)));
            transactionRepository.findByUserAndKeyPrefix(u.getId(), TransactionType.EARN, PointService.IAP_KEY_PREFIX,
                            PageRequest.of(0, MAX_ORDERS_PER_USER))
                    .forEach(t -> orders.putIfAbsent("INK " + orderIdOf(t), inkOrder(t, wallets)));
            membershipRepository.findByUserIdOrderByCreatedAtDesc(u.getId())
                    .forEach(m -> orders.putIfAbsent("MEMBERSHIP " + m.getOrderId(), membershipOrder(m, u)));
        }

        List<OrderView> sorted = orders.values().stream()
                .sorted(Comparator.comparing(OrderView::at, Comparator.nullsLast(Comparator.reverseOrder())))
                .limit(MAX_ORDERS)
                .toList();
        return new Lookup(found, sorted);
    }

    /** 토스에 그 주문의 지금 상태를 묻는다 (확인이 꺼진 서버에서는 "확인 꺼짐") */
    public IapOrderStatus tossStatus(String orderId) {
        return statusReader.read(cleanOrderId(orderId));
    }

    // ---------- 잉크 거두기 ----------

    /**
     * 환불된 주문의 잉크를 지갑에서 뺀다. 붉은 잉크 주문이면 붉은 잉크를, 예전 앱 주문이면 검은 잉크를 뺀다.
     * amount 를 비우면 그 주문이 준 만큼. 지갑이 모자라면 있는 만큼만 빼고(0 아래로 내려가지 않는다) 못 뺀 양을 알려 준다.
     * 같은 주문을 다시 부르면 또 빼지 않고 처음 결과를 돌려준다 (하나도 못 뺀 경우에도 기록은 남는다).
     * 토스에서 환불(REFUNDED)이 끝난 주문만 거둔다. force 이거나 토스 확인이 꺼진 서버면 묻지 않는다.
     */
    @Transactional
    public ReclaimResult reclaim(String rawOrderId, Integer amount, String note, boolean force) {
        String orderId = cleanOrderId(rawOrderId);
        PointTransaction purchase = findInkPurchase(orderId).orElse(null);
        if (purchase == null) {
            if (membershipRepository.findByOrderId(orderId).isPresent()) {
                throw new IllegalStateException("화가 회원 주문은 여기서 거두지 않아요. 토스가 환불(REVOKED)을 알려 주면 서버가 혜택을 알아서 거둬요.");
            }
            throw new IllegalArgumentException("그런 잉크 주문이 없어요.");
        }
        boolean red = PointTransaction.RED_INK.equals(purchase.getCurrency());
        String currency = red ? "RED" : "INK";
        User user = purchase.getUser();
        int granted = purchase.getAmount();

        String refundKey = REFUND_KEY_PREFIX + orderId;
        PointTransaction done = transactionRepository.findWithUserByIdempotencyKey(refundKey).orElse(null);
        if (done != null) {
            if (!isReclaimOf(done, purchase)) {
                throw new IllegalStateException("이 주문의 거둔 기록 자리를 다른 내역이 쓰고 있어요. 개발자에게 알려 주세요.");
            }
            return new ReclaimResult(orderId, currency, null, done.getAmount(), Math.max(0, granted - done.getAmount()), true,
                    walletOf(user.getId(), new HashMap<>()), time(done.getCreatedAt()), "이미 거둔 주문이에요. 다시 빼지 않았어요.");
        }

        int requested = amount == null ? granted : amount;
        if (requested <= 0 || requested > granted) {
            throw new IllegalArgumentException("거둘 양은 1개부터 그 주문이 준 " + granted + "개까지예요.");
        }

        String tossSeen;
        if (force) {
            tossSeen = "확인 안 함(force)";
        } else if (!statusReader.enabled()) {
            tossSeen = "확인 꺼짐";
        } else {
            IapOrderStatus status = statusReader.read(orderId);
            if (!status.refunded()) {
                throw new IllegalStateException("토스에서 아직 환불이 끝난 주문이 아니에요 (지금 상태: " + status.status() + "). 환불이 끝난 뒤에 거둬 주세요.");
            }
            tossSeen = status.status();
        }

        PointWallet wallet = walletRepository.findByUserId(user.getId())
                .orElseThrow(() -> new IllegalStateException("지갑이 존재하지 않습니다."));
        int have = Math.max(0, red ? wallet.redInkBalance() : wallet.getBalance());
        int take = Math.min(requested, have);
        if (take > 0) {
            if (red) wallet.useRedInk(take);
            else wallet.use(take);
        }
        PointTransaction saved = transactionRepository.save(PointTransaction.builder()
                .user(user)
                .idempotencyKey(refundKey)
                .type(TransactionType.USE)
                .amount(take)
                .status(TransactionStatus.SUCCESS)
                .currency(purchase.getCurrency())
                .build());
        int shortfall = requested - take;
        log.info("환불 잉크 거두기 - order: {}, userId: {}, 재화: {}, 준 양: {}, 거두려던 양: {}, 거둔 양: {}, 못 거둔 양: {}, 토스: {}, note: {}",
                orderId, user.getId(), currency, granted, requested, take, shortfall, tossSeen, cleanNote(note));

        LocalDateTime at = saved != null && saved.getCreatedAt() != null ? saved.getCreatedAt() : LocalDateTime.now(clock);
        String message = shortfall > 0
                ? take + "개를 거뒀어요. 지갑에 남은 것이 모자라 " + shortfall + "개는 거두지 못했어요."
                : take + "개를 거뒀어요.";
        return new ReclaimResult(orderId, currency, requested, take, shortfall, false,
                new WalletView(wallet.redInkBalance(), wallet.getBalance()), time(at), message);
    }

    // ---------- 최근 주문 · 환불된 주문 찾기 ----------

    /** 최근 days 일의 잉크 · 화가 회원 주문. 토스에 묻지 않는다. 새것부터 200건까지 */
    public Recent recent(int days) {
        int d = Math.max(1, Math.min(days, 365));
        LocalDateTime since = LocalDateTime.now(clock).minusDays(d);
        List<PointTransaction> ink = recentInkPurchases(since);
        Map<String, PointTransaction> reclaims = reclaimsOf(ink);

        List<RecentRow> rows = new ArrayList<>();
        for (PointTransaction t : ink) {
            boolean red = PointTransaction.RED_INK.equals(t.getCurrency());
            IapProduct product = IapProduct.findByGranted(t.getAmount(), red).orElse(null);
            PointTransaction reclaim = reclaims.get(orderIdOf(t));
            rows.add(new RecentRow("INK", orderIdOf(t), userView(t.getUser()), time(t.getCreatedAt()),
                    red ? "붉은 잉크 " + t.getAmount() + "개" : "검은 잉크 " + t.getAmount() + "개 (예전 앱)",
                    product == null ? null : product.getPriceWon(), null, reclaim != null, reclaim == null ? 0 : reclaim.getAmount()));
        }
        List<PainterMembership> memberships = membershipRepository.findTop200ByCreatedAtGreaterThanEqualOrderByCreatedAtDesc(since);
        Map<Long, User> users = new HashMap<>();
        userRepository.findAllById(memberships.stream().map(PainterMembership::getUserId).distinct().toList())
                .forEach(u -> users.put(u.getId(), u));
        for (PainterMembership m : memberships) {
            PainterMembershipService.Plan plan = PainterMembershipService.PLANS.get(m.getSku());
            rows.add(new RecentRow("MEMBERSHIP", m.getOrderId(), userView(users.get(m.getUserId()), m.getUserId()), time(m.getCreatedAt()),
                    plan == null ? "화가 회원" : plan.name(), plan == null ? null : plan.priceWon(), m.getStatus(), false, 0));
        }
        rows.sort(Comparator.comparing(RecentRow::at, Comparator.nullsLast(Comparator.reverseOrder())));
        return new Recent(d, rows.size() > MAX_ORDERS ? List.copyOf(rows.subList(0, MAX_ORDERS)) : rows);
    }

    /**
     * 최근 days 일의 잉크 주문 가운데 아직 거두지 않은 것을 토스에 하나씩 물어, 환불이 끝난 것을 돌려준다.
     * 한 번에 100건까지(새것부터). 토스 호출이 연달아 실패하면 멈추고 그렇게 알린다.
     */
    public ScanResult scan(int days) {
        int d = Math.max(1, Math.min(days, 90));
        if (!statusReader.enabled()) {
            return new ScanResult(d, 0, 0, 0, false, true, "확인 꺼짐: 이 서버는 토스에 주문 상태를 묻지 않아서 찾을 수 없어요.", List.of());
        }
        List<PointTransaction> ink = recentInkPurchases(LocalDateTime.now(clock).minusDays(d));
        Map<String, PointTransaction> reclaims = reclaimsOf(ink);
        List<PointTransaction> candidates = ink.stream().filter(t -> !reclaims.containsKey(orderIdOf(t))).toList();

        Map<Long, WalletView> wallets = new HashMap<>();
        List<ScanHit> hits = new ArrayList<>();
        int checked = 0, failed = 0, failedInARow = 0;
        boolean stopped = false;
        for (PointTransaction t : candidates.stream().limit(MAX_SCAN).toList()) {
            String orderId = orderIdOf(t);
            IapOrderStatus status = null;
            try {
                status = statusReader.read(orderId);
            } catch (RuntimeException e) {
                log.warn("환불된 주문 찾기 - 토스 호출 실패 order: {}, 까닭: {}", orderId, e.getMessage());
            }
            if (status == null || "ERROR".equals(status.status())) {
                failed++;
                if (++failedInARow >= MAX_SCAN_ERRORS) {
                    stopped = true;
                    break;
                }
                continue;
            }
            failedInARow = 0;
            checked++;
            if (status.refunded()) hits.add(new ScanHit(inkOrder(t, wallets), status));
        }

        String message;
        if (stopped) {
            message = "토스 호출이 " + MAX_SCAN_ERRORS + "번 연달아 실패해서 멈췄어요. " + candidates.size() + "건 가운데 " + checked + "건만 확인했어요. 잠시 뒤에 다시 해 주세요.";
        } else if (candidates.size() > MAX_SCAN) {
            message = "거두지 않은 주문이 " + candidates.size() + "건이라 새것부터 " + MAX_SCAN + "건만 확인했어요.";
        } else {
            message = candidates.size() + "건 가운데 " + checked + "건을 확인했어요." + (failed > 0 ? " (" + failed + "건은 토스 호출 실패)" : "");
        }
        log.info("환불된 주문 찾기 - days: {}, 대상: {}, 확인: {}, 실패: {}, 환불됨: {}, 멈춤: {}", d, candidates.size(), checked, failed, hits.size(), stopped);
        return new ScanResult(d, candidates.size(), checked, failed, stopped, false, message, hits);
    }

    // ---------- 안쪽 ----------

    /** 키가 "iap-" + 주문 번호인 지급 내역 (유저가 만든 다른 내역이 같은 키를 쓴 경우를 거르려고 지급(EARN)만 본다) */
    private Optional<PointTransaction> findInkPurchase(String orderId) {
        return transactionRepository.findWithUserByIdempotencyKey(PointService.IAP_KEY_PREFIX + orderId)
                .filter(t -> t.getType() == TransactionType.EARN);
    }

    private List<PointTransaction> recentInkPurchases(LocalDateTime since) {
        return transactionRepository.findByKeyPrefixSince(TransactionType.EARN, PointService.IAP_KEY_PREFIX, since, PageRequest.of(0, MAX_ORDERS));
    }

    /** 주문 번호 → 그 주문의 거둔 기록 (있는 것만) */
    private Map<String, PointTransaction> reclaimsOf(List<PointTransaction> purchases) {
        Map<String, PointTransaction> out = new HashMap<>();
        if (purchases.isEmpty()) return out;
        Map<String, PointTransaction> byOrder = new HashMap<>();
        purchases.forEach(t -> byOrder.put(orderIdOf(t), t));
        List<String> keys = byOrder.keySet().stream().map(id -> REFUND_KEY_PREFIX + id).toList();
        for (PointTransaction r : transactionRepository.findWithUserByIdempotencyKeyIn(keys)) {
            String orderId = r.getIdempotencyKey().substring(REFUND_KEY_PREFIX.length());
            PointTransaction purchase = byOrder.get(orderId);
            if (purchase != null && isReclaimOf(r, purchase)) out.put(orderId, r);
        }
        return out;
    }

    /** 그 주문의 거둔 기록이 맞는가: 같은 유저의, 같은 잉크를 뺀(USE) 내역이어야 한다 */
    private static boolean isReclaimOf(PointTransaction reclaim, PointTransaction purchase) {
        return reclaim.getType() == TransactionType.USE
                && Objects.equals(reclaim.getUser().getId(), purchase.getUser().getId())
                && Objects.equals(reclaim.getCurrency(), purchase.getCurrency());
    }

    private InkOrder inkOrder(PointTransaction t, Map<Long, WalletView> wallets) {
        String orderId = orderIdOf(t);
        boolean red = PointTransaction.RED_INK.equals(t.getCurrency());
        Long userId = t.getUser().getId();
        WalletView wallet = walletOf(userId, wallets);
        RefundHints.InkJudgement judgement = RefundHints.judgeInk(t.getAmount(), red ? wallet.redInk() : wallet.ink());

        long redSpent = transactionRepository.sumAfterExcept(userId, TransactionType.USE, PointTransaction.RED_INK, t.getId(), REFUND_KEY_PREFIX);
        long redBought = transactionRepository.sumAfterWithPrefix(userId, TransactionType.EARN, PointTransaction.RED_INK, t.getId(), PointService.IAP_KEY_PREFIX);
        Long inkSpent = red ? null : transactionRepository.sumBlackAfterExcept(userId, TransactionType.USE, t.getId(), REFUND_KEY_PREFIX);

        PointTransaction reclaim = transactionRepository.findWithUserByIdempotencyKey(REFUND_KEY_PREFIX + orderId)
                .filter(r -> isReclaimOf(r, t)).orElse(null);
        ProductView product = IapProduct.findByGranted(t.getAmount(), red)
                .map(p -> new ProductView(p.getDisplayName(), p.getSku(), p.getPriceWon())).orElse(null);
        return new InkOrder("INK", orderId, userView(t.getUser()), time(t.getCreatedAt()), red ? "RED" : "INK", !red,
                t.getAmount(), product, wallet, redSpent, redBought, inkSpent,
                judgement.hint(), judgement.refundableAmount(),
                reclaim == null ? new ReclaimView(false, 0, null) : new ReclaimView(true, reclaim.getAmount(), time(reclaim.getCreatedAt())));
    }

    private MembershipOrder membershipOrder(PainterMembership m, User user) {
        PainterMembershipService.Plan plan = PainterMembershipService.PLANS.get(m.getSku());
        RefundHints.ProRata proRata = null;
        Integer cycleDays = null;
        if (plan != null) {
            cycleDays = (int) plan.cycle().toDays();
            // 지금 이용 기간: 끝나는 시각에서 주기만큼 앞. 끝나는 시각을 모르면 결제한 때부터
            LocalDateTime end = m.getExpiresAt() != null ? m.getExpiresAt() : m.getCreatedAt().plus(plan.cycle());
            // 이미 환불 · 회수된 주문이면 그때까지 쓴 것으로 센다
            LocalDateTime usedUntil = m.getRevokedAt() != null ? m.getRevokedAt() : LocalDateTime.now(clock);
            proRata = RefundHints.proRata(end.minus(plan.cycle()), usedUntil, cycleDays, plan.priceWon());
        }
        return new MembershipOrder("MEMBERSHIP", m.getOrderId(), userView(user, m.getUserId()), m.getSku(),
                plan == null ? null : plan.name(), cycleDays, plan == null ? null : plan.priceWon(),
                m.getStatus(), m.isAccessGranted(), m.isAutoRenew(),
                time(m.getCreatedAt()), time(m.getExpiresAt()), time(m.getRevokedAt()), proRata);
    }

    private WalletView walletOf(Long userId, Map<Long, WalletView> cache) {
        return cache.computeIfAbsent(userId, id -> walletRepository.findByUserId(id)
                .map(w -> new WalletView(w.redInkBalance(), w.getBalance()))
                .orElse(new WalletView(0, 0)));
    }

    private static UserView userView(User u) {
        return new UserView(u.getId(), NicknameRules.formatCode(u.getUserCode()), u.getNickname());
    }

    /** 유저를 못 찾은 주문(지워진 유저)은 번호만 싣는다 */
    private static UserView userView(User u, Long userId) {
        return u != null ? userView(u) : new UserView(userId, null, null);
    }

    private static String orderIdOf(PointTransaction purchase) {
        return purchase.getIdempotencyKey().substring(PointService.IAP_KEY_PREFIX.length());
    }

    private static String cleanOrderId(String raw) {
        String s = raw == null ? "" : raw.strip();
        if (s.isEmpty() || s.length() > 100 || s.chars().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("주문 번호가 올바르지 않습니다.");
        }
        return s;
    }

    /** 로그에 남길 메모: 줄바꿈을 지우고 길이를 자른다 */
    private static String cleanNote(String note) {
        if (note == null) return "";
        String s = note.replaceAll("[\\p{Cntrl}]+", " ").strip();
        return s.length() > MAX_NOTE ? s.substring(0, MAX_NOTE) : s;
    }

    private static String time(LocalDateTime t) {
        return t == null ? null : t.format(TIME);
    }
}
