package com.tamagochi.tamagochi.service.push;

public enum PushKind {
    DYING("dying", Particle.SUBJECT, Episode.UNTIL_RESOLVED),
    POOP("poop", Particle.SUBJECT, Episode.UNTIL_RESOLVED),
    HUNGRY("hungry", Particle.SUBJECT, Episode.UNTIL_RESOLVED),
    SICK("sick", Particle.POSSESSIVE, Episode.UNTIL_RESOLVED),
    EVO_READY("evo-ready", Particle.SUBJECT, Episode.ONCE_PER_STAGE),
    EVO_SOON("evo-soon", Particle.SUBJECT, Episode.ONCE_PER_STAGE),
    SLEEPY("sleepy", Particle.SUBJECT, Episode.UNTIL_RESOLVED),
    BORED("bored", Particle.SUBJECT, Episode.UNTIL_RESOLVED);

    public enum Particle { SUBJECT, POSSESSIVE }

    public enum Episode { UNTIL_RESOLVED, ONCE_PER_STAGE }

    public final String code;
    public final Particle particle;
    public final Episode episode;

    PushKind(String code, Particle particle, Episode episode) {
        this.code = code;
        this.particle = particle;
        this.episode = episode;
    }
}
