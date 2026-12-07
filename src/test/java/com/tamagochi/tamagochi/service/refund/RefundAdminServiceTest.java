package com.tamagochi.tamagochi.service.refund;

import com.tamagochi.tamagochi.domain.membership.PainterMembership;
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
import com.tamagochi.tamagochi.service.point.IapOrderStatusReader;
import com.tamagochi.tamagochi.service.point.IapOrderStatusReader.IapOrderStatus;
import com.tamagochi.tamagochi.service.refund.RefundAdminService.InkOrder;
import com.tamagochi.tamagochi.service.refund.RefundAdminService.Lookup;
import com.tamagochi.tamagochi.service.refund.RefundAdminService.MembershipOrder;
import com.tamagochi.tamagochi.service.refund.RefundAdminService.Recent;
import com.tamagochi.tamagochi.service.refund.RefundAdminService.ReclaimResult;
import com.tamagochi.tamagochi.service.refund.RefundAdminService.ScanResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RefundAdminServiceTest {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 7, 12, 0);
    private static final String WEEK_SKU = "sub.p7f.mw56h3ji.8ad5fe2662";

    private PointTransactionRepository transactions;
    private PointWalletRepository wallets;
    private PainterMembershipRepository memberships;
    private UserRepository users;
    private IapOrderStatusReader reader;
    private RefundAdminService service;

    /** 내역 표 흉내: 키 → 내역 */
    private final Map<String, PointTransaction> rows = new HashMap<>();
    private long nextId = 100;
    private User user;

    @BeforeEach
    void setUp() {
        transactions = mock(PointTransactionRepository.class);
        wallets = mock(PointWalletRepository.class);
        memberships = mock(PainterMembershipRepository.class);
        users = mock(UserRepository.class);
        reader = mock(IapOrderStatusReader.class);
        when(reader.enabled()).thenReturn(true);
        when(transactions.findWithUserByIdempotencyKey(anyString())).thenAnswer(i -> Optional.ofNullable(rows.get(i.<String>getArgument(0))));
        when(transactions.save(any(PointTransaction.class))).thenAnswer(i -> {
            PointTransaction t = i.getArgument(0);
            rows.put(t.getIdempotencyKey(), t);
            return t;
        });
        when(memberships.findByOrderId(anyString())).thenReturn(Optional.empty());

        service = new RefundAdminService(transactions, wallets, memberships, users, mock(NicknameHistoryRepository.class), reader,
                Clock.fixed(NOW.atZone(KST).toInstant(), KST));
        user = User.builder().id(1L).tossUserId("toss_u1").nickname("용감한 연필").userCode("K7Q29XMA").build();
    }

    private PointWallet wallet(int redInk, int ink) {
        PointWallet wallet = PointWallet.builder().user(user).balance(ink).redInk(redInk).build();
        when(wallets.findByUserId(1L)).thenReturn(Optional.of(wallet));
        return wallet;
    }

    /** 인앱결제 지급 내역을 하나 넣는다. red 가 아니면 예전 앱의 검은 잉크 주문 */
    private PointTransaction purchase(String orderId, int amount, boolean red, LocalDateTime at) {
        PointTransaction t = PointTransaction.builder().id(nextId++).user(user).idempotencyKey("iap-" + orderId)
                .type(TransactionType.EARN).amount(amount).status(TransactionStatus.SUCCESS)
                .currency(red ? PointTransaction.RED_INK : null).createdAt(at).build();
        rows.put(t.getIdempotencyKey(), t);
        return t;
    }

    private void toss(String orderId, String status) {
        when(reader.read(orderId)).thenReturn(new IapOrderStatus(orderId, status, null, "2026-12-06T09:00:00", null, true));
    }

    // ---------- 잉크 거두기 ----------

    @Test
    @DisplayName("환불된 붉은 잉크 주문: 준 만큼 지갑에서 빼고 거둔 기록(refund-주문 번호, USE, RED)을 남긴다")
    void reclaimNormal() {
        purchase("o1", 10, true, NOW.minusDays(2));
        PointWallet wallet = wallet(10, 300);
        toss("o1", "REFUNDED");

        ReclaimResult result = service.reclaim("o1", null, "콘솔에서 승인", false);

        assertThat(result.reclaimed()).isEqualTo(10);
        assertThat(result.shortfall()).isZero();
        assertThat(result.alreadyReclaimed()).isFalse();
        assertThat(result.currency()).isEqualTo("RED");
        assertThat(result.wallet().redInk()).isZero();
        assertThat(wallet.redInkBalance()).isZero();
        assertThat(wallet.getBalance()).isEqualTo(300);   // 검은 잉크는 건드리지 않는다
        PointTransaction row = rows.get("refund-o1");
        assertThat(row.getType()).isEqualTo(TransactionType.USE);
        assertThat(row.getCurrency()).isEqualTo(PointTransaction.RED_INK);
        assertThat(row.getAmount()).isEqualTo(10);
        assertThat(row.getUser()).isSameAs(user);
    }

    @Test
    @DisplayName("지갑이 모자라면 있는 만큼만 빼고(0 아래로 내려가지 않는다) 못 거둔 양을 알려 준다")
    void reclaimShortfall() {
        purchase("o1", 10, true, NOW.minusDays(2));
        PointWallet wallet = wallet(4, 0);
        toss("o1", "REFUNDED");

        ReclaimResult result = service.reclaim("o1", null, null, false);

        assertThat(result.reclaimed()).isEqualTo(4);
        assertThat(result.shortfall()).isEqualTo(6);
        assertThat(wallet.redInkBalance()).isZero();
        assertThat(rows.get("refund-o1").getAmount()).isEqualTo(4);
    }

    @Test
    @DisplayName("지갑이 비어 있으면 0개를 거둔 것으로 기록한다")
    void reclaimEmptyWallet() {
        purchase("o1", 10, true, NOW.minusDays(2));
        PointWallet wallet = wallet(0, 50);
        toss("o1", "REFUNDED");

        ReclaimResult result = service.reclaim("o1", null, null, false);

        assertThat(result.reclaimed()).isZero();
        assertThat(result.shortfall()).isEqualTo(10);
        assertThat(wallet.redInkBalance()).isZero();
        assertThat(wallet.getBalance()).isEqualTo(50);
        assertThat(rows.get("refund-o1").getAmount()).isZero();
    }

    @Test
    @DisplayName("같은 주문을 다시 부르면 또 빼지 않고 처음 결과를 돌려준다")
    void reclaimTwice() {
        purchase("o1", 10, true, NOW.minusDays(2));
        PointWallet wallet = wallet(25, 0);
        toss("o1", "REFUNDED");

        ReclaimResult first = service.reclaim("o1", null, null, false);
        ReclaimResult second = service.reclaim("o1", null, null, false);

        assertThat(first.reclaimed()).isEqualTo(10);
        assertThat(second.reclaimed()).isEqualTo(10);
        assertThat(second.shortfall()).isZero();
        assertThat(second.alreadyReclaimed()).isTrue();
        assertThat(wallet.redInkBalance()).isEqualTo(15);   // 한 번만 빠졌다
        verify(transactions, times(1)).save(any(PointTransaction.class));
        verify(reader, times(1)).read("o1");               // 이미 거둔 주문은 토스에 다시 묻지도 않는다
    }

    @Test
    @DisplayName("예전 앱 주문(검은 잉크)은 검은 잉크를 빼고 붉은 잉크는 그대로 둔다")
    void reclaimLegacy() {
        purchase("old-1", 1500, false, NOW.minusDays(2));
        PointWallet wallet = wallet(7, 2000);
        toss("old-1", "REFUNDED");

        ReclaimResult result = service.reclaim("old-1", null, null, false);

        assertThat(result.currency()).isEqualTo("INK");
        assertThat(result.reclaimed()).isEqualTo(1500);
        assertThat(wallet.getBalance()).isEqualTo(500);
        assertThat(wallet.redInkBalance()).isEqualTo(7);
        assertThat(rows.get("refund-old-1").getCurrency()).isNull();
        assertThat(rows.get("refund-old-1").getType()).isEqualTo(TransactionType.USE);
    }

    @Test
    @DisplayName("토스 상태가 REFUNDED 가 아니면 거절하고 아무것도 빼지 않는다")
    void reclaimRefusedWhenNotRefunded() {
        purchase("o1", 10, true, NOW.minusDays(2));
        PointWallet wallet = wallet(10, 0);
        toss("o1", "PURCHASED");

        assertThatThrownBy(() -> service.reclaim("o1", null, null, false))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("PURCHASED");

        assertThat(wallet.redInkBalance()).isEqualTo(10);
        verify(transactions, never()).save(any(PointTransaction.class));
    }

    @Test
    @DisplayName("force 면 토스에 묻지 않고 거둔다")
    void reclaimForced() {
        purchase("o1", 10, true, NOW.minusDays(2));
        PointWallet wallet = wallet(10, 0);
        toss("o1", "PURCHASED");

        ReclaimResult result = service.reclaim("o1", null, "애플 환불", true);

        assertThat(result.reclaimed()).isEqualTo(10);
        assertThat(wallet.redInkBalance()).isZero();
        verify(reader, never()).read(anyString());
    }

    @Test
    @DisplayName("토스 확인이 꺼진 서버에서는 묻지 않고 거둔다")
    void reclaimWhenCheckOff() {
        when(reader.enabled()).thenReturn(false);
        purchase("o1", 10, true, NOW.minusDays(2));
        PointWallet wallet = wallet(10, 0);

        assertThat(service.reclaim("o1", null, null, false).reclaimed()).isEqualTo(10);
        assertThat(wallet.redInkBalance()).isZero();
        verify(reader, never()).read(anyString());
    }

    @Test
    @DisplayName("거둘 양을 정할 수 있다. 0 이하이거나 그 주문이 준 양보다 많으면 거절한다")
    void reclaimAmount() {
        purchase("o1", 10, true, NOW.minusDays(2));
        PointWallet wallet = wallet(10, 0);
        toss("o1", "REFUNDED");

        assertThatThrownBy(() -> service.reclaim("o1", 11, null, false)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.reclaim("o1", 0, null, false)).isInstanceOf(IllegalArgumentException.class);
        assertThat(wallet.redInkBalance()).isEqualTo(10);

        ReclaimResult result = service.reclaim("o1", 3, null, false);
        assertThat(result.requested()).isEqualTo(3);
        assertThat(result.reclaimed()).isEqualTo(3);
        assertThat(result.shortfall()).isZero();
        assertThat(wallet.redInkBalance()).isEqualTo(7);
    }

    @Test
    @DisplayName("화가 회원 주문은 여기서 거두지 않는다고 알려 준다")
    void reclaimMembership() {
        when(memberships.findByOrderId("m1")).thenReturn(Optional.of(PainterMembership.start(1L, "m1", WEEK_SKU, NOW, NOW.plusDays(7))));

        assertThatThrownBy(() -> service.reclaim("m1", null, null, true))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("화가 회원");
        verify(transactions, never()).save(any(PointTransaction.class));
    }

    @Test
    @DisplayName("없는 주문은 거절한다")
    void reclaimUnknownOrder() {
        assertThatThrownBy(() -> service.reclaim("nope", null, null, true)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.reclaim("  ", null, null, true)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("거둔 기록 자리(refund-주문 번호)에 다른 내역이 있으면 거둔 것으로 치지 않고 거절한다")
    void reclaimKeyTakenByOtherRow() {
        purchase("o1", 10, true, NOW.minusDays(2));
        PointWallet wallet = wallet(10, 0);
        // 앱이 정한 키로 남은 검은 잉크 사용 내역 (붉은 잉크 주문의 거둔 기록이 아니다)
        rows.put("refund-o1", PointTransaction.builder().id(nextId++).user(user).idempotencyKey("refund-o1")
                .type(TransactionType.USE).amount(3).status(TransactionStatus.SUCCESS).createdAt(NOW).build());

        assertThatThrownBy(() -> service.reclaim("o1", null, null, true)).isInstanceOf(IllegalStateException.class);
        assertThat(wallet.redInkBalance()).isEqualTo(10);
        InkOrder order = (InkOrder) service.lookup("o1", null, null).orders().get(0);
        assertThat(order.reclaim().done()).isFalse();
    }

    // ---------- 찾기 ----------

    @Test
    @DisplayName("주문 번호로 찾기: 잉크 주문의 유저 · 상품 · 지금 지갑 · 그 뒤로 쓴 양 · 판단을 준다")
    void lookupInkByOrderId() {
        PointTransaction t = purchase("o1", 10, true, LocalDateTime.of(2026, 12, 5, 9, 30, 15));
        wallet(4, 120);
        when(transactions.sumAfterExcept(1L, TransactionType.USE, "RED", t.getId(), "refund-")).thenReturn(6L);
        when(transactions.sumAfterWithPrefix(1L, TransactionType.EARN, "RED", t.getId(), "iap-")).thenReturn(0L);

        Lookup found = service.lookup(" o1 ", null, null);

        assertThat(found.orders()).hasSize(1);
        InkOrder order = (InkOrder) found.orders().get(0);
        assertThat(order.kind()).isEqualTo("INK");
        assertThat(order.orderId()).isEqualTo("o1");
        assertThat(order.user().id()).isEqualTo(1L);
        assertThat(order.user().userCode()).isEqualTo("K7Q2-9XMA");
        assertThat(order.user().nickname()).isEqualTo("용감한 연필");
        assertThat(order.purchasedAt()).isEqualTo("2026-12-05T09:30:15");
        assertThat(order.currency()).isEqualTo("RED");
        assertThat(order.legacy()).isFalse();
        assertThat(order.granted()).isEqualTo(10);
        assertThat(order.product().name()).isEqualTo("붉은 잉크 10개");
        assertThat(order.product().priceWon()).isEqualTo(1100);
        assertThat(order.wallet().redInk()).isEqualTo(4);
        assertThat(order.wallet().ink()).isEqualTo(120);
        assertThat(order.redInkSpentAfter()).isEqualTo(6);
        assertThat(order.redInkBoughtAfter()).isZero();
        assertThat(order.inkSpentAfter()).isNull();
        assertThat(order.hint()).isEqualTo(RefundHints.InkUse.PARTIAL);
        assertThat(order.refundableAmount()).isEqualTo(4);
        assertThat(order.reclaim().done()).isFalse();
    }

    @Test
    @DisplayName("이미 거둔 주문은 거둔 양과 함께 보인다")
    void lookupShowsReclaim() {
        purchase("o1", 33, true, NOW.minusDays(3));
        wallet(33, 0);
        toss("o1", "REFUNDED");
        service.reclaim("o1", null, null, false);

        InkOrder order = (InkOrder) service.lookup("o1", null, null).orders().get(0);

        assertThat(order.product().priceWon()).isEqualTo(3300);
        assertThat(order.reclaim().done()).isTrue();
        assertThat(order.reclaim().amount()).isEqualTo(33);
    }

    @Test
    @DisplayName("예전 앱 주문은 검은 잉크 잔액으로 판단하고 그 뒤로 쓴 검은 잉크를 준다")
    void lookupLegacy() {
        PointTransaction t = purchase("old-1", 4500, false, NOW.minusDays(30));
        wallet(0, 0);
        when(transactions.sumBlackAfterExcept(1L, TransactionType.USE, t.getId(), "refund-")).thenReturn(5200L);

        InkOrder order = (InkOrder) service.lookup("old-1", null, null).orders().get(0);

        assertThat(order.legacy()).isTrue();
        assertThat(order.currency()).isEqualTo("INK");
        assertThat(order.product().priceWon()).isEqualTo(3300);
        assertThat(order.inkSpentAfter()).isEqualTo(5200);
        assertThat(order.hint()).isEqualTo(RefundHints.InkUse.USED);
        assertThat(order.refundableAmount()).isZero();
    }

    @Test
    @DisplayName("주문 번호로 찾기: 화가 회원 주문은 상태와 일할 계산을 준다")
    void lookupMembershipByOrderId() {
        // 이틀 반 전에 결제한 1주 상품: 3일째를 쓰는 중 → 남은 4일치
        LocalDateTime paidAt = NOW.minusDays(2).minusHours(12);
        when(memberships.findByOrderId("m1")).thenReturn(Optional.of(PainterMembership.start(1L, "m1", WEEK_SKU, paidAt, paidAt.plusDays(7))));
        when(users.findById(1L)).thenReturn(Optional.of(user));

        Lookup found = service.lookup("m1", null, null);

        assertThat(found.orders()).hasSize(1);
        MembershipOrder order = (MembershipOrder) found.orders().get(0);
        assertThat(order.kind()).isEqualTo("MEMBERSHIP");
        assertThat(order.user().nickname()).isEqualTo("용감한 연필");
        assertThat(order.planName()).isEqualTo("화가 회원 1주");
        assertThat(order.cycleDays()).isEqualTo(7);
        assertThat(order.priceWon()).isEqualTo(1980);
        assertThat(order.status()).isEqualTo("ACTIVE");
        assertThat(order.accessGranted()).isTrue();
        assertThat(order.autoRenew()).isTrue();
        assertThat(order.revokedAt()).isNull();
        assertThat(order.proRata()).isEqualTo(new RefundHints.ProRata(3, 7, 4, 1131));   // 1980 × 4 / 7 = 1131.4
    }

    @Test
    @DisplayName("유저 코드로 찾기: 그 유저의 잉크 · 화가 회원 주문을 새것부터 준다")
    void lookupByCode() {
        PointTransaction older = purchase("o1", 10, true, NOW.minusDays(9));
        PointTransaction newer = purchase("o2", 60, true, NOW.minusDays(1));
        wallet(70, 0);
        when(users.findByUserCode("K7Q29XMA")).thenReturn(Optional.of(user));
        when(transactions.findByUserAndKeyPrefix(eq(1L), eq(TransactionType.EARN), eq("iap-"), any())).thenReturn(List.of(newer, older));
        when(memberships.findByUserIdOrderByCreatedAtDesc(1L))
                .thenReturn(List.of(PainterMembership.start(1L, "m1", WEEK_SKU, NOW.minusDays(4), NOW.plusDays(3))));

        Lookup found = service.lookup(null, "k7q2-9xma", null);

        assertThat(found.users()).hasSize(1);
        assertThat(found.users().get(0).wallet().redInk()).isEqualTo(70);
        assertThat(found.orders()).extracting(RefundAdminService.OrderView::orderId).containsExactly("o2", "m1", "o1");
    }

    @Test
    @DisplayName("찾을 것을 하나도 안 넣거나 유저 코드 형식이 아니면 거절한다")
    void lookupNeedsSomething() {
        assertThatThrownBy(() -> service.lookup(null, " ", "")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.lookup(null, "abc", null)).isInstanceOf(IllegalArgumentException.class);
    }

    // ---------- 최근 주문 · 환불된 주문 찾기 ----------

    @Test
    @DisplayName("최근 주문: 잉크와 화가 회원 주문을 새것부터 섞어 주고 토스에 묻지 않는다")
    void recent() {
        PointTransaction a = purchase("o1", 10, true, NOW.minusDays(5));
        PointTransaction b = purchase("o2", 1500, false, NOW.minusDays(1));
        when(transactions.findByKeyPrefixSince(eq(TransactionType.EARN), eq("iap-"), eq(NOW.minusDays(30)), any())).thenReturn(List.of(b, a));
        when(transactions.findWithUserByIdempotencyKeyIn(anyCollection())).thenReturn(List.of(
                PointTransaction.builder().id(nextId++).user(user).idempotencyKey("refund-o1").type(TransactionType.USE)
                        .amount(10).status(TransactionStatus.SUCCESS).currency(PointTransaction.RED_INK).createdAt(NOW).build()));
        when(memberships.findTop200ByCreatedAtGreaterThanEqualOrderByCreatedAtDesc(NOW.minusDays(30)))
                .thenReturn(List.of(PainterMembership.start(1L, "m1", WEEK_SKU, NOW.minusDays(3), NOW.plusDays(4))));
        when(users.findAllById(any())).thenReturn(List.of(user));

        Recent recent = service.recent(30);

        assertThat(recent.orders()).extracting(RefundAdminService.RecentRow::orderId).containsExactly("o2", "m1", "o1");
        assertThat(recent.orders().get(0).priceWon()).isEqualTo(1100);
        assertThat(recent.orders().get(0).reclaimed()).isFalse();
        assertThat(recent.orders().get(1).name()).isEqualTo("화가 회원 1주");
        assertThat(recent.orders().get(1).user().nickname()).isEqualTo("용감한 연필");
        assertThat(recent.orders().get(2).reclaimed()).isTrue();
        assertThat(recent.orders().get(2).reclaimedAmount()).isEqualTo(10);
        verify(reader, never()).read(anyString());
    }

    @Test
    @DisplayName("환불된 주문 찾기: 아직 거두지 않은 주문만 토스에 묻고 환불된 것만 돌려준다")
    void scan() {
        PointTransaction a = purchase("o1", 10, true, NOW.minusDays(5));
        PointTransaction b = purchase("o2", 33, true, NOW.minusDays(3));
        PointTransaction c = purchase("o3", 60, true, NOW.minusDays(1));
        wallet(100, 0);
        when(transactions.findByKeyPrefixSince(eq(TransactionType.EARN), eq("iap-"), eq(NOW.minusDays(14)), any())).thenReturn(List.of(c, b, a));
        when(transactions.findWithUserByIdempotencyKeyIn(anyCollection())).thenReturn(List.of(
                PointTransaction.builder().id(nextId++).user(user).idempotencyKey("refund-o1").type(TransactionType.USE)
                        .amount(10).status(TransactionStatus.SUCCESS).currency(PointTransaction.RED_INK).createdAt(NOW).build()));
        toss("o2", "REFUNDED");
        toss("o3", "PURCHASED");

        ScanResult result = service.scan(14);

        assertThat(result.candidates()).isEqualTo(2);
        assertThat(result.checked()).isEqualTo(2);
        assertThat(result.stoppedEarly()).isFalse();
        assertThat(result.refunded()).hasSize(1);
        assertThat(result.refunded().get(0).order().orderId()).isEqualTo("o2");
        assertThat(result.refunded().get(0).toss().status()).isEqualTo("REFUNDED");
        verify(reader, never()).read("o1");   // 이미 거둔 주문은 묻지 않는다
    }

    @Test
    @DisplayName("환불된 주문 찾기: 토스 호출이 3번 연달아 실패하면 멈추고 그렇게 알린다")
    void scanStopsOnRepeatedErrors() {
        List<PointTransaction> orders = new ArrayList<>();
        for (int i = 0; i < 6; i++) orders.add(purchase("o" + i, 10, true, NOW.minusDays(1).minusMinutes(i)));
        wallet(100, 0);
        when(transactions.findByKeyPrefixSince(eq(TransactionType.EARN), eq("iap-"), any(), any())).thenReturn(orders);
        when(transactions.findWithUserByIdempotencyKeyIn(anyCollection())).thenReturn(List.of());
        toss("o0", "REFUNDED");
        when(reader.read("o1")).thenThrow(new IllegalStateException("토스 서버 호출에 실패했습니다."));
        when(reader.read("o2")).thenThrow(new IllegalStateException("토스 서버 호출에 실패했습니다."));
        when(reader.read("o3")).thenThrow(new IllegalStateException("토스 서버 호출에 실패했습니다."));

        ScanResult result = service.scan(14);

        assertThat(result.stoppedEarly()).isTrue();
        assertThat(result.checked()).isEqualTo(1);
        assertThat(result.failed()).isEqualTo(3);
        assertThat(result.refunded()).hasSize(1);
        assertThat(result.message()).contains("멈췄어요");
        verify(reader, never()).read("o4");
        verify(reader, never()).read("o5");
    }

    @Test
    @DisplayName("환불된 주문 찾기: 토스 확인이 꺼진 서버에서는 묻지 않고 '확인 꺼짐'이라고 알린다")
    void scanWhenCheckOff() {
        when(reader.enabled()).thenReturn(false);

        ScanResult result = service.scan(14);

        assertThat(result.checkOff()).isTrue();
        assertThat(result.refunded()).isEmpty();
        assertThat(result.message()).startsWith("확인 꺼짐");
        verify(reader, never()).read(anyString());
    }
}
