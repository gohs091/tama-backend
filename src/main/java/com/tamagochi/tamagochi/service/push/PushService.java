package com.tamagochi.tamagochi.service.push;

import com.fasterxml.jackson.databind.JsonNode;
import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage;
import com.tamagochi.tamagochi.domain.tamagotchi.PetStatus;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.domain.tamagotchi.VitalsRule;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
import com.tamagochi.tamagochi.service.toss.TossPartnerApiClient;
import jakarta.transaction.Transactional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

@Service
@Slf4j
public class PushService {

    static final String SEND_PATH = "/api-partner/v1/apps-in-toss/messenger/send-message";
    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    private final TamagotchiRepository tamagotchiRepository;
    private final StringRedisTemplate redis;
    private final TossPartnerApiClient toss;
    private final VitalsRule vitals;

    @Value("${push.enabled:false}")
    private boolean enabled;

    @Value("${push.code-prefix:doodle-app-}")
    private String codePrefix;

    @Value("${push.inline-particle:}")
    private java.util.Set<String> inlineParticle = java.util.Set.of();

    @Value("${push.codes:}")
    private String codeOverrides = "";

    @Value("${push.kinds:}")
    private String enabledKinds = "";

    boolean kindEnabled(PushKind kind) {
        if (enabledKinds == null || enabledKinds.isBlank()) return true;
        for (String k : enabledKinds.split(",")) if (k.trim().equals(kind.code)) return true;
        return false;
    }

    @Value("${push.agreement-code:doodle-app-hungry}")
    private String agreementCode = "doodle-app-hungry";

    public String agreementCode() {
        return agreementCode;
    }

    String codeOf(PushKind kind) {
        String override = overrideOf(kind);
        return override != null ? override : codePrefix + kind.code;
    }

    private String overrideOf(PushKind kind) {
        for (String pair : (codeOverrides == null ? "" : codeOverrides).split(",")) {
            String[] kv = pair.trim().split("=", 2);
            if (kv.length == 2 && kv[0].trim().equals(kind.code) && !kv[1].isBlank()) return kv[1].trim();
        }
        return null;
    }

    PushKind templateOf(PushKind kind, Tamagotchi pet, LocalDateTime now) {
        if (kind != PushKind.DYING || overrideOf(kind) != null) return kind;
        Tamagotchi.LifeEnd end = vitals == null ? null : pet.lifeEnd(now, vitals);
        if (end == null) return null;
        PushKind as = switch (end.cause()) {
            case STARVE -> PushKind.HUNGRY;
            case EXHAUST -> PushKind.SICK;
            case POOP -> PushKind.POOP;
        };
        return kindEnabled(as) ? as : null;
    }

    public PushService(TamagotchiRepository tamagotchiRepository, StringRedisTemplate redis, TossPartnerApiClient toss, VitalsRule vitals) {
        this.tamagotchiRepository = tamagotchiRepository;
        this.redis = redis;
        this.toss = toss;
        this.vitals = vitals;
    }

    public void seen(Long userId) {
        try {
            redis.opsForValue().set(seenKey(userId), String.valueOf(System.currentTimeMillis()), Duration.ofHours(2));
        } catch (Exception e) {
            log.debug("알림: 접속 기록 실패 - {}", e.getMessage());
        }
    }

    @Scheduled(fixedDelay = 300_000, initialDelay = 120_000)
    @Transactional
    public void tick() {
        if (!enabled) return;
        LocalDateTime now = LocalDateTime.now(KST);
        int sent = 0;
        for (Tamagotchi pet : tamagotchiRepository.findAllByStatus(PetStatus.ACTIVE)) {
            try {
                if (consider(pet, now)) sent++;
            } catch (Exception e) {
                log.warn("알림: 처리 실패 - pet={}: {}", pet.getId(), e.getMessage());
            }
        }
        if (sent > 0) log.info("알림: {}건 보냄", sent);
    }

    boolean consider(Tamagotchi pet, LocalDateTime now) {
        if (pet.isDead() || pet.getEvolutionStage() == EvolutionStage.EGG) return false;
        pet.markTrainingBaseline(now);
        List<PushKind> due = PushRules.applicable(snapshot(pet, now, vitals), now);
        for (PushKind k : PushKind.values()) {
            if (k.episode == PushKind.Episode.UNTIL_RESOLVED && !due.contains(k)) redis.delete(episodeKey(pet, k));
        }
        User user = pet.getUser();
        if (due.isEmpty() || user == null || !user.isPushAgreed()) return false;
        String anonKey = anonKey(user.getTossUserId());
        if (anonKey == null || seenRecently(user.getId(), now)) return false;
        boolean cooling = redis.opsForValue().get(cooldownKey(pet)) != null;
        String dayKey = dayKey(pet, now.toLocalDate());
        String countText = redis.opsForValue().get(dayKey);
        int count = countText == null ? 0 : Integer.parseInt(countText);
        boolean dailyFull = count >= PushRules.DAILY_MAX;

        for (PushKind kind : due) {
            if (!kindEnabled(kind) || !PushRules.allowedAt(kind, now)) continue;
            if (!PushRules.urgent(kind) && (cooling || dailyFull)) continue;
            if (redis.opsForValue().get(episodeKey(pet, kind)) != null) continue;
            if (redis.opsForValue().get(failKey(pet, kind)) != null) continue;
            PushKind as = templateOf(kind, pet, now);
            if (as == null) continue;
            String petName = inlineParticle.contains(as.code) ? PushRules.calling(pet.getName()) : PushRules.withParticle(pet.getName(), as.particle);
            if (!send(anonKey, as, petName, pet)) {
                redis.opsForValue().set(failKey(pet, kind), "1", PushRules.RETRY_AFTER_FAIL);
                return false;
            }
            redis.opsForValue().set(episodeKey(pet, kind), "1", kind.episode == PushKind.Episode.ONCE_PER_STAGE ? Duration.ofDays(60) : Duration.ofDays(3));
            if (as != kind) redis.opsForValue().set(episodeKey(pet, as), "1", Duration.ofDays(3));
            if (as != kind) log.info("알림: 곧 떠나요를 {} 문구로 보냄 - pet={}", as.code, pet.getId());
            redis.opsForValue().set(cooldownKey(pet), "1", PushRules.COOLDOWN);
            redis.opsForValue().set(dayKey, String.valueOf(count + 1), Duration.ofHours(30));
            return true;
        }
        return false;
    }

    public boolean sendEvent(Tamagotchi pet, String kind, String episode, int dailyMax, LocalDateTime now) {
        return sendEvent(pet, kind, episode, dailyMax, now, null);
    }

    public boolean eventOn(String kind) {
        return enabled && eventEnabled(kind);
    }

    public boolean sendEvent(Tamagotchi pet, String kind, String episode, int dailyMax, LocalDateTime now, String name) {
        if (!enabled || !eventEnabled(kind) || pet == null || pet.isDead()) return false;
        if (now.getHour() < 8 || now.getHour() >= 22) return false;
        User user = pet.getUser();
        if (user == null || !user.isPushAgreed()) return false;
        String anonKey = anonKey(user.getTossUserId());
        if (anonKey == null || seenRecently(user.getId(), now)) return false;
        String epKey = "push:ev:" + pet.getId() + ":" + kind + ":" + episode, dayKey = "push:evday:" + pet.getId() + ":" + kind + ":" + now.toLocalDate();
        if (redis.opsForValue().get(epKey) != null) return false;
        String countText = redis.opsForValue().get(dayKey);
        int count = countText == null ? 0 : Integer.parseInt(countText);
        if (count >= dailyMax) return false;
        redis.opsForValue().set(epKey, "1", Duration.ofDays(2));
        String code = codeOf(kind);
        String petName = name != null && !name.isBlank() ? name
                : inlineParticle.contains(kind) ? PushRules.calling(pet.getName()) : PushRules.withParticle(pet.getName(), PushKind.Particle.SUBJECT);
        try {
            JsonNode res = toss.post(SEND_PATH, Map.of("templateSetCode", code, "context", Map.of("petName", petName)), Map.of("x-anon-key", anonKey));
            if (!"SUCCESS".equals(res.path("resultType").asText())) {
                log.warn("알림: 실패 - pet={}, kind={}, 응답={}", pet.getId(), code, res.toString().substring(0, Math.min(300, res.toString().length())));
                return false;
            }
        } catch (Exception e) {
            log.warn("알림: 실패 - pet={}, kind={}: {}", pet.getId(), code, e.getMessage());
            return false;
        }
        redis.opsForValue().set(dayKey, String.valueOf(count + 1), Duration.ofHours(30));
        log.info("알림: 보냄 - pet={}, kind={}", pet.getId(), code);
        return true;
    }

    boolean eventEnabled(String kind) {
        if (enabledKinds == null) return false;
        for (String k : enabledKinds.split(",")) if (k.trim().equals(kind)) return true;
        return false;
    }

    private String codeOf(String kind) {
        for (String pair : (codeOverrides == null ? "" : codeOverrides).split(",")) {
            String[] kv = pair.trim().split("=", 2);
            if (kv.length == 2 && kv[0].trim().equals(kind) && !kv[1].isBlank()) return kv[1].trim();
        }
        return codePrefix + kind;
    }

    private boolean send(String anonKey, PushKind kind, String petName, Tamagotchi pet) {
        String code = codeOf(kind);
        try {
            JsonNode res = toss.post(SEND_PATH, Map.of("templateSetCode", code, "context", Map.of("petName", petName)), Map.of("x-anon-key", anonKey));
            boolean ok = "SUCCESS".equals(res.path("resultType").asText());
            if (ok) log.info("알림: 보냄 - pet={}, kind={}", pet.getId(), code);
            else log.warn("알림: 실패 - pet={}, kind={}, 응답={}", pet.getId(), code, res.toString().substring(0, Math.min(300, res.toString().length())));
            return ok;
        } catch (Exception e) {
            log.warn("알림: 실패 - pet={}, kind={}: {}", pet.getId(), code, e.getMessage());
            return false;
        }
    }

    static PushRules.Pet snapshot(Tamagotchi p, LocalDateTime now, VitalsRule vitals) {
        return new PushRules.Pet(!p.isDead(), p.getEvolutionStage() == EvolutionStage.EGG, p.isSleeping(), p.isAdventuring(),
                100 - p.getHunger(), p.getStrength(), p.getPoopCount(), p.level(), p.evolutionLevel(), p.isInEvolutionZone(),
                p.isSleepy(now), p.getLastTrainedAt(), vitals == null ? null : p.lifeLeft(now, vitals));
    }

    static String anonKey(String tossUserId) {
        if (tossUserId == null || !tossUserId.startsWith("toss_") || tossUserId.length() <= 5) return null;
        return tossUserId.substring(5);
    }

    private boolean seenRecently(Long userId, LocalDateTime now) {
        String at = redis.opsForValue().get(seenKey(userId));
        if (at == null) return false;
        return System.currentTimeMillis() - Long.parseLong(at) < PushRules.SEEN_RECENTLY.toMillis();
    }

    private static String seenKey(Long userId) { return "push:seen:" + userId; }
    private static String cooldownKey(Tamagotchi p) { return "push:cool:" + p.getId(); }
    private static String dayKey(Tamagotchi p, LocalDate d) { return "push:day:" + p.getId() + ":" + d; }
    private static String failKey(Tamagotchi p, PushKind k) { return "push:fail:" + p.getId() + ":" + k.code; }
    static String episodeKey(Tamagotchi p, PushKind k) {
        return "push:ep:" + p.getId() + ":" + k.code
                + (k.episode == PushKind.Episode.ONCE_PER_STAGE ? ":" + p.getPublicId() + ":" + p.getEvolutionStage() : "");
    }
}
