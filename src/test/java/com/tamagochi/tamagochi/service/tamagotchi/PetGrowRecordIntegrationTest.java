package com.tamagochi.tamagochi.service.tamagotchi;

import com.tamagochi.tamagochi.domain.spar.SparRoster;
import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage;
import com.tamagochi.tamagochi.domain.tamagotchi.PetGrowDay;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.domain.tamagotchi.TrainingSession;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.repository.tamagotchi.PetGrowDayRepository;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
import com.tamagochi.tamagochi.service.auth.AuthTokenService;
import com.tamagochi.tamagochi.service.plaza.HuntService;
import com.tamagochi.tamagochi.service.plaza.PlazaService;
import com.tamagochi.tamagochi.service.point.PointService;
import com.tamagochi.tamagochi.service.user.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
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

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 실제 앱(메모리 DB)에서 사냥 · 트레이닝 · 먹이 · 알약 · 한 판만큼 회복이 pet_grow_day 에 모이는지 본다.
 * 쓰기는 기록기가 모아 두었다가 하므로 테스트는 flush() 를 직접 부른다. Redis 는 흉내.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PetGrowRecordIntegrationTest {

    @MockitoBean StringRedisTemplate redisTemplate;
    @MockitoSpyBean PetGrowDayRepository days;

    @Autowired MockMvc mvc;
    @Autowired AuthTokenService tokens;
    @Autowired UserService userService;
    @Autowired PointService pointService;
    @Autowired TamagotchiRepository tamagotchiRepository;
    @Autowired TamagotchiService tamagotchiService;
    @Autowired HuntService huntService;
    @Autowired PetGrowRecorder recorder;
    @Autowired PlatformTransactionManager txManager;
    @Autowired JdbcTemplate jdbc;
    @Autowired Clock clock;

    private String tossUserId;
    private String bearer;
    private User user;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(ops);
        when(ops.setIfAbsent(anyString(), anyString(), anyLong(), any())).thenReturn(true);
        tossUserId = "toss_grow_" + System.nanoTime();
        user = userService.createUser(tossUserId, "키움");
        bearer = "Bearer " + tokens.issue(tossUserId);
        pointService.earnPoint(user, 500, "grow-seed-" + System.nanoTime());   // 먹이 · 알약 값
    }

    private Tamagotchi save(Tamagotchi.TamagotchiBuilder pet) {
        return tamagotchiRepository.save(pet.user(user).name("끄적이").build());
    }

    private static Tamagotchi.TamagotchiBuilder baby() {
        return Tamagotchi.builder().evolutionStage(EvolutionStage.BABY).hunger(40).strength(60);
    }

    private List<PetGrowDay> rows(String petId) {
        recorder.flush();
        return days.findByPetPublicIdOrderByGrowDateAsc(petId);
    }

    private PetGrowDay today(String petId) {
        List<PetGrowDay> r = rows(petId);
        assertThat(r).hasSize(1);
        assertThat(r.get(0).getGrowDate()).isEqualTo(LocalDate.now(clock));
        return r.get(0);
    }

    private void post(String path, String key) throws Exception {
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(path).header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tossUserId\":\"" + tossUserId + "\",\"idempotencyKey\":\"" + key + "-" + tossUserId + "\"}"))
                .andExpect(status().isOk());
    }

    private String enemy() {
        return SparRoster.all().get(0).id();
    }

    @Test
    @DisplayName("광장에서 세 마리를 잡으면 한 줄에 3, 마지막 사냥 시각이 남는다 (쓰기는 한 번)")
    void hunts() {
        String petId = save(baby()).getPublicId();

        for (int i = 0; i < 3; i++) {
            PlazaService.HuntResult r = huntService.hunt(user.getId(), enemy(), false);
            assertThat(r.ok()).isTrue();
        }

        PetGrowDay row = today(petId);
        assertThat(row.getHunts()).isEqualTo(3);
        assertThat(row.getLastHuntAt()).isNotNull();
        assertThat(row.getTrainings()).isZero();
        assertThat(row.getUserId()).isEqualTo(user.getId());
    }

    @Test
    @DisplayName("못 하는 상태의 사냥(알)은 세지 않는다")
    void blockedHunt_notCounted() {
        String petId = save(Tamagotchi.builder().evolutionStage(EvolutionStage.EGG).hunger(40).strength(60)).getPublicId();

        assertThat(huntService.hunt(user.getId(), enemy(), false).ok()).isFalse();

        assertThat(rows(petId)).isEmpty();
    }

    @Test
    @DisplayName("트레이닝 한 판은 trainings 1")
    void training() {
        String petId = save(baby()).getPublicId();
        TrainingSession session = tamagotchiService.startTraining(user, null);
        jdbc.update("update training_session set started_at = ? where id = ?", LocalDateTime.now(clock).minusSeconds(15), session.getId());

        tamagotchiService.training(user, session.getId(), 30, "train-" + System.nanoTime());

        PetGrowDay row = today(petId);
        assertThat(row.getTrainings()).isEqualTo(1);
        assertThat(row.getLastTrainAt()).isNotNull();
    }

    @Test
    @DisplayName("고기 · 알약 · 한 판만큼 회복이 먹인 개수만큼 쌓이고, 응답은 그대로다")
    void care() throws Exception {
        String petId = save(baby().hunger(60).strength(40)).getPublicId();

        post("/api/tamagotchi/feed", "f1");
        post("/api/tamagotchi/pill", "p1");
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/tamagotchi/recover").header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tossUserId\":\"" + tossUserId + "\",\"idempotencyKey\":\"r1-" + tossUserId + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.evolutionStage").value("BABY"));

        PetGrowDay row = today(petId);
        assertThat(row.getMeats()).isEqualTo(1 + 4);   // 고기 1 + 회복 4
        assertThat(row.getPills()).isEqualTo(1 + 4);
        assertThat(row.getLastMeatAt()).isNotNull();
        assertThat(row.getLastPillAt()).isNotNull();
        assertThat(row.getStarveSpells()).isZero();
    }

    @Test
    @DisplayName("굶주린(포만감 0) 지 90분 된 끄적이를 먹이면 굶주림 구간 하나, 약 90분이 남는다")
    void starveSpellEndedByFeeding() throws Exception {
        String petId = save(baby().hunger(100).hungryStartedAt(LocalDateTime.now().minusMinutes(90))).getPublicId();

        post("/api/tamagotchi/feed", "f1");

        PetGrowDay row = today(petId);
        assertThat(row.getStarveSpells()).isEqualTo(1);
        assertThat(row.getStarveMinutes()).isBetween(89L, 91L);
        assertThat(tamagotchiRepository.findActiveByUserId(user.getId()).orElseThrow().getHungryStartedAt()).isNull();
    }

    @Test
    @DisplayName("되돌려진 트랜잭션의 사냥은 세지 않는다")
    void rolledBack_notCounted() {
        String petId = save(baby()).getPublicId();

        new TransactionTemplate(txManager).executeWithoutResult(tx -> {
            huntService.hunt(user.getId(), enemy(), false);
            tx.setRollbackOnly();
        });

        assertThat(rows(petId)).isEmpty();
    }

    @Test
    @DisplayName("기록 저장소가 예외를 던져도 사냥 · 트레이닝 · 먹이 · 알약은 그대로 되고, 쓰기도 밖으로 던지지 않는다")
    void storeFailure_doesNotBlock() throws Exception {
        doThrow(new IllegalStateException("DB 끊김")).when(days).findByPetPublicIdAndGrowDate(anyString(), any());
        doThrow(new IllegalStateException("DB 끊김")).when(days).saveAndFlush(any());
        save(baby().hunger(50).strength(50));

        assertThat(huntService.hunt(user.getId(), enemy(), false).ok()).isTrue();
        TrainingSession session = tamagotchiService.startTraining(user, null);
        jdbc.update("update training_session set started_at = ? where id = ?", LocalDateTime.now(clock).minusSeconds(15), session.getId());
        tamagotchiService.training(user, session.getId(), 30, "train-" + System.nanoTime());
        post("/api/tamagotchi/feed", "f1");
        post("/api/tamagotchi/pill", "p1");

        assertThatCode(() -> recorder.flush()).doesNotThrowAnyException();
        Tamagotchi after = tamagotchiRepository.findActiveByUserId(user.getId()).orElseThrow();
        assertThat(after.getFeedCount()).isEqualTo(1);
        assertThat(after.wins() + after.losses()).isEqualTo(1);
    }
}
