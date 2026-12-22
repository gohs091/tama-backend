package com.tamagochi.tamagochi.service.duel;

import com.tamagochi.tamagochi.domain.land.LandCatalog;
import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage;
import com.tamagochi.tamagochi.domain.tamagotchi.PetForm;
import com.tamagochi.tamagochi.domain.tamagotchi.PetGrowDay;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.repository.tamagotchi.PetFormRepository;
import com.tamagochi.tamagochi.repository.tamagotchi.PetGrowDayRepository;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
import com.tamagochi.tamagochi.service.duel.DuelViews.*;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "tamagotchi.duel.enabled", havingValue = "true")
public class DuelProfileService {

    static final String NONE = "NONE";
    private static final List<EvolutionStage> FORM_STAGES = List.of(EvolutionStage.BABY, EvolutionStage.CHILD, EvolutionStage.ADULT);

    private final TamagotchiRepository tamagotchiRepository;
    private final PetFormRepository formRepository;
    private final PetGrowDayRepository growRepository;

    @Transactional(readOnly = true)
    public Profile profile(User user) {
        return profile(tamagotchiRepository.findActiveByUserId(user.getId()).orElse(null));
    }

    public Profile profile(Tamagotchi pet) {
        if (pet == null) return new Profile(false, "NO_PET", null, Arrays.asList(null, null), List.of(), null);
        String petId = pet.getPublicId();
        List<PetGrowDay> days = petId == null ? List.of() : growRepository.findByPetPublicIdOrderByGrowDateAsc(petId);
        Grow grow = grow(days);
        EvolutionStage stage = pet.getEvolutionStage() == null ? EvolutionStage.EGG : pet.getEvolutionStage();
        Pet view = petView(pet, stage);
        if (stage == EvolutionStage.EGG) return new Profile(false, "EGG", view, Arrays.asList(null, null), List.of(), grow);

        Map<String, PetForm> byStage = new HashMap<>();
        if (petId != null) {
            for (PetForm f : formRepository.findByPetPublicIdOrderByIdAsc(petId)) byStage.putIfAbsent(f.getStage(), f);
        }
        List<Form> forms = new ArrayList<>();
        for (int k = 0; k < FORM_STAGES.size() && FORM_STAGES.get(k).ordinal() <= stage.ordinal(); k++) {
            EvolutionStage s = FORM_STAGES.get(k);
            forms.add(formView(s, k, byStage.get(s.name()), days));
        }
        List<String> lineage = Arrays.asList(inkIdOf(forms, 1), inkIdOf(forms, 2));
        return new Profile(true, null, view, lineage, forms, grow);
    }

    private static String inkIdOf(List<Form> forms, int duelStage) {
        if (forms.size() <= duelStage) return null;
        Ink ink = forms.get(duelStage).ink();
        return ink == null ? null : ink.id();
    }

    private static Pet petView(Tamagotchi pet, EvolutionStage stage) {
        Integer grown = stage == EvolutionStage.EGG ? null : stage.ordinal() - 1;
        String next = null;
        if (stage == EvolutionStage.BABY || stage == EvolutionStage.CHILD) {
            next = pet.getInkMain() != null ? pet.getInkMain() : pet.getInkFamily1();
        }
        return new Pet(pet.getPublicId(), stage.name(), grown, nz(pet.getLevel()), nz(pet.getMight()), nz(pet.getWeightDg()),
                pet.getStrength(), pet.satiety(), pet.getFaction(), Boolean.TRUE.equals(pet.getLegendGlow()), next);
    }

    private static Form formView(EvolutionStage stage, int duelStage, PetForm f, List<PetGrowDay> days) {
        if (f == null) {
            return new Form(stage.name(), duelStage, false, NONE, null, null, null, null, null, null, null, null);
        }
        return new Form(stage.name(), duelStage, true, f.getInkSource(), f.getHow(), f.getCreatedAt(),
                inkView(f.getInkUsed(), f.getInkGrade(), f.getInkRegion()),
                new Slots(f.getInkMain(), f.getInkFamily1(), f.getInkFamily2()),
                new At(f.getLevel(), f.getMight(), f.getWeightDg(), f.getStrength(), f.getSatiety(), f.getFaction(),
                        f.isLegendGlowBefore(), f.getChampionTier(), f.getSparWins(), f.getSparLosses()),
                growUntil(days, f.getCreatedAt().toLocalDate()), f.getEffectRoll(), f.getEffectPick());
    }

    static Ink inkView(String id, String grade, String region) {
        if (id == null) return null;
        Optional<LandCatalog.Ink> ink = LandCatalog.ink(id);
        String family = ink.map(LandCatalog.Ink::family).orElse(null);
        if (family == null && id.startsWith("family.")) family = id.substring("family.".length());
        String body = ink.map(LandCatalog.Ink::body).map(Enum::name).orElse(null);
        return new Ink(id, grade, family, region, body);
    }

    private static GrowSum growUntil(List<PetGrowDay> days, LocalDate until) {
        int hunts = 0, trainings = 0, meats = 0, pills = 0;
        for (PetGrowDay d : days) {
            if (d.getGrowDate().isAfter(until)) continue;
            hunts += d.getHunts();
            trainings += d.getTrainings();
            meats += d.getMeats();
            pills += d.getPills();
        }
        return new GrowSum(hunts, trainings, meats, pills);
    }

    private static Grow grow(List<PetGrowDay> days) {
        int hunts = 0, trainings = 0, meats = 0, pills = 0, starveSpells = 0, exhaustSpells = 0;
        long starveMinutes = 0, exhaustMinutes = 0;
        LocalDate since = null;
        LocalDateTime lastHunt = null, lastTrain = null, lastMeat = null, lastPill = null;
        for (PetGrowDay d : days) {
            if (since == null || d.getGrowDate().isBefore(since)) since = d.getGrowDate();
            hunts += d.getHunts();
            trainings += d.getTrainings();
            meats += d.getMeats();
            pills += d.getPills();
            starveSpells += d.getStarveSpells();
            starveMinutes += d.getStarveMinutes();
            exhaustSpells += d.getExhaustSpells();
            exhaustMinutes += d.getExhaustMinutes();
            lastHunt = later(lastHunt, d.getLastHuntAt());
            lastTrain = later(lastTrain, d.getLastTrainAt());
            lastMeat = later(lastMeat, d.getLastMeatAt());
            lastPill = later(lastPill, d.getLastPillAt());
        }
        return new Grow(days.size(), since, hunts, trainings, meats, pills, starveSpells, starveMinutes, exhaustSpells, exhaustMinutes,
                lastHunt, lastTrain, lastMeat, lastPill);
    }

    private static LocalDateTime later(LocalDateTime a, LocalDateTime b) {
        if (a == null) return b;
        if (b == null) return a;
        return b.isAfter(a) ? b : a;
    }

    private static int nz(Integer v) {
        return v == null ? 0 : v;
    }
}
