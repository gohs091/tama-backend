package com.tamagochi.tamagochi.service.tamagotchi;

import com.tamagochi.tamagochi.domain.spar.SparRoster;
import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage;
import com.tamagochi.tamagochi.domain.tamagotchi.LevelRules;
import com.tamagochi.tamagochi.domain.tamagotchi.PetForm;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.domain.tamagotchi.TrainingSession;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.repository.tamagotchi.PetFormRepository;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
import com.tamagochi.tamagochi.service.auth.AuthTokenService;
import com.tamagochi.tamagochi.service.plaza.HuntService;
import com.tamagochi.tamagochi.service.user.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 실제 앱(메모리 DB)에서 진화가 일어나는 길마다 pet_form 에 한 줄이 남는지 본다: 요청 → 커밋 → 기록용 실행기 → 테이블.
 * 저장은 다른 스레드에서 하므로 줄이 나타날 때까지 잠깐 기다린다. Redis 는 흉내.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PetFormRecordIntegrationTest {

    @MockitoBean StringRedisTemplate redisTemplate;
    @MockitoSpyBean PetFormRepository forms;

    @Autowired MockMvc mvc;
    @Autowired AuthTokenService tokens;
    @Autowired UserService userService;
    @Autowired TamagotchiRepository tamagotchiRepository;
    @Autowired TamagotchiService tamagotchiService;
    @Autowired TrainingSessionService trainingSessionService;
    @Autowired EvolutionGaugeClaimService claimService;
    @Autowired HuntService huntService;
    @Autowired PetFormRecorder recorder;
    @Autowired PlatformTransactionManager txManager;
    @Autowired JdbcTemplate jdbc;
    @Autowired java.time.Clock clock;

    private String tossUserId;
    private String bearer;
    private User user;

    @Autowired com.tamagochi.tamagochi.repository.point.PointWalletRepository walletRepository;

    private void giveInk(int amount) {
        com.tamagochi.tamagochi.domain.point.PointWallet wallet = walletRepository.findByUserId(user.getId()).orElseThrow();
        wallet.charge(amount);
        walletRepository.save(wallet);
    }

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(ops);
        when(ops.setIfAbsent(anyString(), anyString(), anyLong(), any())).thenReturn(true);
        tossUserId = "toss_form_" + System.nanoTime();
        user = userService.createUser(tossUserId, "모습");
        giveInk(100_000);   // 진화에는 검은 잉크가 든다 (EvolutionInk): 이 테스트는 기록만 본다
        bearer = "Bearer " + tokens.issue(tossUserId);
    }

    private Tamagotchi save(Tamagotchi.TamagotchiBuilder pet) {
        return tamagotchiRepository.save(pet.user(user).name("끄적이").build());
    }

    private static Tamagotchi.TamagotchiBuilder pet(EvolutionStage stage) {
        return Tamagotchi.builder().evolutionStage(stage).hunger(40).strength(60);
    }

    /** 진화 가능 구간에 들어선 낙서. 잉크 칸 셋이 차 있다 */
    private static Tamagotchi.TamagotchiBuilder babyInZone() {
        return pet(EvolutionStage.BABY).level(LevelRules.zoneStart(EvolutionStage.BABY)).exp(3).stageStartLevel(LevelRules.START_LEVEL)
                .pendingExp(0).weightDg(101).might(27).faction("ns")
                .inkMain("white-tiger").inkFamily1("family.beast").inkFamily2("rabbit");
    }

    /** 진화 가능 구간의 마지막 레벨에서, 경험치 1만 더 받으면 저절로 진화하는 낙서 */
    private static Tamagotchi.TamagotchiBuilder babyAboutToEvolve() {
        return pet(EvolutionStage.BABY).level(LevelRules.zoneEnd(EvolutionStage.BABY)).exp(LevelRules.ZONE_EXP_PER_LEVEL - 1)
                .stageStartLevel(LevelRules.START_LEVEL).pendingExp(0).weightDg(LevelRules.START_WEIGHT_DG).might(5).inkMain("rabbit");
    }

    private List<PetForm> rows(String petId) { return forms.findByPetPublicIdOrderByIdAsc(petId); }

    private List<PetForm> awaitRows(String petId, int n) {
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> assertThat(rows(petId)).hasSize(n));
        return rows(petId);
    }

    /** 지금까지 넣은 기록이 모두 저장될 때까지 기다린다: 실행기는 스레드 하나라, 표시 줄 하나가 나타나면 앞의 것은 다 끝났다 */
    private void drain() {
        Tamagotchi marker = Tamagotchi.builder().evolutionStage(EvolutionStage.EGG).hunger(50).strength(50).build();
        marker.hatch();
        recorder.record(-System.nanoTime(), marker);
        awaitRows(marker.getPublicId(), 1);
    }

    private void postJson(String path, String body) throws Exception {
        mvc.perform(post(path).header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("알 깨우기: 잉크 없는 낙서 줄이 남는다")
    void hatch() throws Exception {
        String petId = save(pet(EvolutionStage.EGG)).getPublicId();

        postJson("/api/tamagotchi/hatch", "{\"tossUserId\":\"" + tossUserId + "\",\"idempotencyKey\":\"k1\",\"redInk\":true}");

        PetForm f = awaitRows(petId, 1).get(0);
        assertThat(f.getUserId()).isEqualTo(user.getId());
        assertThat(f.getStage()).isEqualTo("BABY");
        assertThat(f.getFromStage()).isEqualTo("EGG");
        assertThat(f.getHow()).isEqualTo("HATCH");
        assertThat(f.getInkUsed()).isNull();
        assertThat(f.getInkSource()).isEqualTo("RECORDED");
        assertThat(f.getCreatedAt()).isNotNull();
    }

    @Test
    @DisplayName("직접 진화: 잉크 칸 셋과 진화 직전 스탯이 남고, 응답과 끄적이는 그대로다")
    void manualEvolve() throws Exception {
        String petId = save(babyInZone()).getPublicId();

        mvc.perform(post("/api/tamagotchi/evolve").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tossUserId\":\"" + tossUserId + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.evolutionStage").value("CHILD"))
                .andExpect(jsonPath("$.legendGlow").value(true));

        PetForm f = awaitRows(petId, 1).get(0);
        assertThat(f.getStage()).isEqualTo("CHILD");
        assertThat(f.getHow()).isEqualTo("MANUAL");
        assertThat(f.getInkMain()).isEqualTo("white-tiger");
        assertThat(f.getInkFamily1()).isEqualTo("family.beast");
        assertThat(f.getInkFamily2()).isEqualTo("rabbit");
        assertThat(f.getInkGrade()).isEqualTo("LEGEND");
        assertThat(f.getLevel()).isEqualTo(LevelRules.zoneStart(EvolutionStage.BABY));
        assertThat(f.getMight()).isEqualTo(27);
        assertThat(f.getWeightDg()).isEqualTo(101);
        assertThat(f.getStrength()).isEqualTo(60);
        assertThat(f.getSatiety()).isEqualTo(60);
        assertThat(f.getFaction()).isEqualTo("ns");
        assertThat(f.isLegendGlowBefore()).isFalse();
        assertThat(f.getEffectRoll()).isBetween(0.0, 1.0);
        assertThat(f.getEffectPick()).isBetween(0.0, 1.0);
        Tamagotchi after = tamagotchiRepository.findActiveByUserId(user.getId()).orElseThrow();
        assertThat(after.getInkMain()).isNull();   // 진화는 원래대로 칸을 비운다
        assertThat(after.legendGlow()).isTrue();
    }

    @Test
    @DisplayName("트레이닝 경험치로 저절로 진화: 트레이닝 직전 값이 아니라 진화 직전 값이 남는다 (AUTO)")
    void trainingAutoEvolve() {
        String petId = save(babyAboutToEvolve()).getPublicId();
        TrainingSession session = tamagotchiService.startTraining(user, null);
        jdbc.update("update training_session set started_at = ? where id = ?", LocalDateTime.now(clock).minusSeconds(15), session.getId());

        tamagotchiService.training(user, session.getId(), 30, "train-" + System.nanoTime());

        PetForm f = awaitRows(petId, 1).get(0);
        assertThat(f.getStage()).isEqualTo("CHILD");
        assertThat(f.getHow()).isEqualTo("AUTO");
        assertThat(f.getInkMain()).isEqualTo("rabbit");
        assertThat(f.getInkGrade()).isEqualTo("COMMON");
        assertThat(f.getLevel()).isEqualTo(LevelRules.zoneEnd(EvolutionStage.BABY) + 1);
        assertThat(f.getStrength()).isEqualTo(50);   // 트레이닝이 파워 10을 쓴 뒤에 진화했다
        assertThat(f.getMight()).isGreaterThan(5);
    }

    @Test
    @DisplayName("광장 사냥 경험치로 저절로 진화해도 남는다")
    void huntAutoEvolve() {
        String petId = save(babyAboutToEvolve()).getPublicId();

        huntService.hunt(user.getId(), SparRoster.all().get(0).id(), false);

        PetForm f = awaitRows(petId, 1).get(0);
        assertThat(f.getStage()).isEqualTo("CHILD");
        assertThat(f.getHow()).isEqualTo("AUTO");
        assertThat(f.getInkMain()).isEqualTo("rabbit");
    }

    @Test
    @DisplayName("광고 경험치를 받다 저절로 진화해도 남는다")
    void claimAutoEvolve() {
        String petId = save(babyAboutToEvolve().exp(0).pendingExp(LevelRules.ZONE_EXP_PER_LEVEL)).getPublicId();

        claimService.claim(user);

        PetForm f = awaitRows(petId, 1).get(0);
        assertThat(f.getStage()).isEqualTo("CHILD");
        assertThat(f.getHow()).isEqualTo("AUTO");
    }

    @Test
    @DisplayName("진화가 없는 사냥은 남기지 않는다")
    void huntWithoutEvolve_recordsNothing() {
        String petId = save(pet(EvolutionStage.BABY)).getPublicId();

        huntService.hunt(user.getId(), SparRoster.all().get(0).id(), false);

        drain();
        assertThat(rows(petId)).isEmpty();
    }

    @Test
    @DisplayName("되돌려진 트랜잭션의 진화 · 부화는 남지 않는다")
    void rolledBack_recordsNothing() {
        String petId = save(babyInZone()).getPublicId();

        new TransactionTemplate(txManager).executeWithoutResult(tx -> {
            tamagotchiService.evolve(user);
            tx.setRollbackOnly();
        });

        drain();
        assertThat(rows(petId)).isEmpty();
        assertThat(tamagotchiRepository.findActiveByUserId(user.getId()).orElseThrow().getEvolutionStage()).isEqualTo(EvolutionStage.BABY);
    }

    @Test
    @DisplayName("같은 끄적이의 같은 모습이 두 번 들어와도 한 줄이고, 예외는 밖으로 나오지 않는다")
    void duplicate_oneRow() {
        Tamagotchi pet = Tamagotchi.builder().evolutionStage(EvolutionStage.EGG).hunger(50).strength(50).build();
        pet.hatch();
        recorder.record(user.getId(), pet);
        Tamagotchi same = Tamagotchi.builder().publicId(pet.getPublicId()).evolutionStage(EvolutionStage.EGG).hunger(50).strength(50).build();
        same.hatch();
        recorder.record(user.getId(), same);

        drain();
        assertThat(rows(pet.getPublicId())).hasSize(1);
    }

    @Test
    @DisplayName("테이블의 유니크 제약: 같은 끄적이 · 같은 모습은 두 줄이 될 수 없다")
    void uniquePerPetAndStage() {
        Tamagotchi pet = Tamagotchi.builder().evolutionStage(EvolutionStage.EGG).hunger(50).strength(50).build();
        pet.hatch();
        var trace = pet.takeEvolutionTraces().get(0);
        forms.saveAndFlush(new PetForm(user.getId(), trace, null, null, 0.1, 0.2, LocalDateTime.now()));

        assertThatThrownBy(() -> forms.saveAndFlush(new PetForm(user.getId(), trace, null, null, 0.3, 0.4, LocalDateTime.now())))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("모습 기록 저장이 실패해도 진화 요청은 성공하고 끄적이는 진화한다")
    void storeFailure_doesNotBlockEvolution() throws Exception {
        doThrow(new IllegalStateException("DB 끊김")).when(forms).existsByPetPublicIdAndStage(anyString(), anyString());
        save(babyInZone());

        mvc.perform(post("/api/tamagotchi/evolve").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tossUserId\":\"" + tossUserId + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.evolutionStage").value("CHILD"));

        assertThat(tamagotchiRepository.findActiveByUserId(user.getId()).orElseThrow().getEvolutionStage()).isEqualTo(EvolutionStage.CHILD);
    }
}
