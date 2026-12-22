package com.tamagochi.tamagochi.service.push;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

public final class PushRules {
    public static final int HUNGRY_SATIATION = 20;
    public static final int SICK_STRENGTH = 20;
    public static final int POOP_WARN = com.tamagochi.tamagochi.domain.tamagotchi.DebuffRules.DIRTY_AT;
    public static final Duration BORED_AFTER = Duration.ofHours(24);
    public static final Duration SEEN_RECENTLY = Duration.ofMinutes(30);
    public static final Duration COOLDOWN = Duration.ofHours(3);
    public static final int DAILY_MAX = 2;
    public static final Duration DYING_WITHIN = Duration.ofMinutes(90);
    public static final int DYING_FROM_HOUR = 7;
    public static final int OVERNIGHT_WARN_FROM_HOUR = 21;
    public static final Duration MORNING_MARGIN = Duration.ofHours(1);
    public static final Duration RETRY_AFTER_FAIL = Duration.ofHours(1);

    private PushRules() {
    }

    public record Pet(boolean alive, boolean egg, boolean sleeping, boolean adventuring,
                      int satiation, int strength, int poop, int level, int evolutionLevel, boolean inEvolutionZone,
                      boolean sleepy, LocalDateTime lastTrainedAt, Duration lifeLeft) {
    }

    public static boolean urgent(PushKind kind) {
        return kind == PushKind.DYING;
    }

    public static List<PushKind> applicable(Pet p, LocalDateTime now) {
        List<PushKind> out = new ArrayList<>();
        if (!p.alive() || p.egg() || p.adventuring()) return out;
        if (p.sleeping()) return out;
        if (dying(p.lifeLeft(), now)) out.add(PushKind.DYING);
        if (p.poop() >= POOP_WARN) out.add(PushKind.POOP);
        if (p.satiation() <= HUNGRY_SATIATION) out.add(PushKind.HUNGRY);
        if (p.strength() <= SICK_STRENGTH) out.add(PushKind.SICK);
        if (p.inEvolutionZone()) out.add(PushKind.EVO_READY);
        if (p.evolutionLevel() > 0 && p.level() == p.evolutionLevel() - 1) out.add(PushKind.EVO_SOON);
        if (p.sleepy()) out.add(PushKind.SLEEPY);
        if (p.lastTrainedAt() != null && !p.lastTrainedAt().isAfter(now.minus(BORED_AFTER))) out.add(PushKind.BORED);
        return out;
    }

    static boolean dying(Duration lifeLeft, LocalDateTime now) {
        if (lifeLeft == null) return false;
        if (lifeLeft.compareTo(DYING_WITHIN) <= 0) return true;
        if (now.getHour() < OVERNIGHT_WARN_FROM_HOUR) return false;
        LocalDateTime morning = now.toLocalDate().plusDays(1).atTime(DYING_FROM_HOUR, 0);
        return now.plus(lifeLeft).isBefore(morning.plus(MORNING_MARGIN));
    }

    public static boolean allowedAt(PushKind kind, LocalDateTime now) {
        int h = now.getHour();
        if (kind == PushKind.DYING) return h >= DYING_FROM_HOUR;
        if (kind == PushKind.SLEEPY) return h >= 20 && h < 23;
        return h >= 8 && h < 22;
    }

    public static String calling(String name) {
        String n = name == null || name.isBlank() ? "끄적이" : name.trim();
        char last = n.charAt(n.length() - 1);
        boolean batchim = last >= 0xAC00 && last <= 0xD7A3 && (last - 0xAC00) % 28 != 0;
        return batchim ? n + "이" : n;
    }

    public static String withParticle(String name, PushKind.Particle particle) {
        String n = name == null || name.isBlank() ? "끄적이" : name.trim();
        if (particle == PushKind.Particle.POSSESSIVE) return n + "의";
        char last = n.charAt(n.length() - 1);
        boolean batchim = last >= 0xAC00 && last <= 0xD7A3 && (last - 0xAC00) % 28 != 0;
        return n + (batchim ? "이" : "가");
    }
}
