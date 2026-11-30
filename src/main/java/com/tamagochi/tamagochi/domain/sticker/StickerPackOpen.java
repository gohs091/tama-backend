package com.tamagochi.tamagochi.domain.sticker;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * 봉지를 뜯은 기록 (한 봉지에 한 줄). 누가 · 언제 · 어느 봉지(그때의 표 판 번호) · 무엇으로(pay) · 얼마를(price) ·
 * 무엇이 나왔나 · 천장이었나를 남겨 확률대로 나왔는지 나중에 셀 수 있게 한다(설계 7.3 · 8절).
 * 한 요청(request_id)에 5봉지를 뜯으면 seq 1 ~ 5 의 다섯 줄이다. (user_id, request_id, seq) 가 고유해서 같은 요청이 두 번 와도
 * 줄이 늘지 않고, 두 번째 요청에는 이 줄들의 result 를 그대로 돌려준다.
 * 광장에서 스티커 한 장이 그대로 떨어진 것도 pay = HUNT 로 한 줄 적는다(천장 세기와는 상관없다).
 * result: [{"slot":1,"id":"ice","tier":"STAR","isNew":true,"dust":0}, …] (JSON)
 */
@Entity
@Table(name = "sticker_pack_open",
        uniqueConstraints = @UniqueConstraint(name = "uk_sticker_pack_open_req", columnNames = {"user_id", "request_id", "seq"}),
        indexes = @Index(name = "idx_sticker_pack_open_user", columnList = "user_id, pay, created_at"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class StickerPackOpen {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "pack_id", nullable = false, length = 40)
    private String packId;

    /** 그때의 봉지 표 판 번호 (sticker-packs.json 의 version) */
    @Column(name = "pack_version", nullable = false)
    private int packVersion;

    @Column(name = "request_id", nullable = false, length = 64)
    private String requestId;

    /** 한 요청 안에서 몇 번째 봉지인가 (1부터) */
    @Column(name = "seq", nullable = false)
    private int seq;

    @Enumerated(EnumType.STRING)
    @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.VARCHAR)   // MySQL enum(...) 칸이 아니라 varchar: 값이 늘어도 ddl-auto update 가 칸을 못 넓히는 일이 없게
    @Column(name = "pay", nullable = false, length = 10)
    private PackPay pay;

    /** 이 봉지에 낸 값 (pay 의 단위: 잉크 · 붉은 잉크 · 쿠폰 장 수. 광장 덤은 0) */
    @Column(name = "price", nullable = false)
    private int price;

    @Column(name = "result", nullable = false, length = 1000)
    private String result;

    /** 천장으로 고른 장이 있었나 */
    @Column(name = "pity", nullable = false)
    private boolean pity;

    /** 이 봉지로 받은 별가루 */
    @Column(name = "dust", nullable = false)
    private int dust;

    /** 한 요청에 뜯은 봉지 수 (1 · 5. 광장 덤은 1) */
    @Column(name = "batch", nullable = false)
    private int batch;

    /** 이 봉지를 넣은 뒤 가진 스티커 장수 */
    @Column(name = "owned_after", nullable = false)
    private int ownedAfter;

    /**
     * 값을 낸 기록의 키: point_transaction.idempotency_key 와 같은 글자 (잉크 · 붉은 잉크).
     * 붉은 잉크로 뜯은 것을 결제 흐름의 붉은 잉크 USE 내역과 이어 볼 수 있다. 쿠폰 · 광장 덤은 null
     */
    @Column(name = "pay_ref", length = 100)
    private String payRef;

    /** 광장 덤이면 그 적 */
    @Column(name = "enemy", length = 40)
    private String enemy;

    /** 광장 덤이면 그날(한국 날짜) 그 사람이 잡은 몇 마리째인가 (서버가 켜진 뒤부터 센다) */
    @Column(name = "kill_no")
    private Integer killNo;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public StickerPackOpen(Long userId, String packId, int packVersion, String requestId, int seq, PackPay pay, int price,
                           String result, boolean pity, int dust, int batch, int ownedAfter, String payRef, String enemy,
                           Integer killNo, Instant createdAt) {
        this.batch = batch;
        this.ownedAfter = ownedAfter;
        this.payRef = payRef;
        this.enemy = enemy;
        this.killNo = killNo;
        this.userId = userId;
        this.packId = packId;
        this.packVersion = packVersion;
        this.requestId = requestId;
        this.seq = seq;
        this.pay = pay;
        this.price = price;
        this.result = result;
        this.pity = pity;
        this.dust = dust;
        this.createdAt = createdAt;
    }
}
