package com.tamagochi.tamagochi.service.land;

import com.tamagochi.tamagochi.domain.land.LandCatalog;
import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.repository.land.LandInkRepository;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
import com.tamagochi.tamagochi.service.land.AdventureService.InkView;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class InkLoadoutService {

    private final TamagotchiRepository tamagotchiRepository;
    private final LandInkRepository inkRepository;

    @Value("${image.ink-style:v0}")
    private String inkStyle = LandCatalog.INK_STYLE_V0;

    public record Loadout(InkView main, List<InkView> families) {}

    @Transactional
    public Loadout get(User user) {
        return view(pet(user));
    }

    @Transactional
    public Loadout set(User user, String mainId, List<String> familyIds) {
        Tamagotchi pet = pet(user);
        if (pet.getEvolutionStage() != EvolutionStage.BABY && pet.getEvolutionStage() != EvolutionStage.CHILD) {
            throw new IllegalStateException("진화할 수 있는 단계에서만 고를 수 있어요.");
        }
        String chosen = blankToNull(mainId);
        if (chosen == null && familyIds != null) {
            chosen = familyIds.stream().map(InkLoadoutService::blankToNull).filter(Objects::nonNull).findFirst().orElse(null);
        }
        if (chosen != null) {
            LandCatalog.ink(chosen).orElseThrow(() -> new IllegalArgumentException("알 수 없는 잉크예요."));
            String id = chosen;
            boolean owned = inkRepository.findByUserIdOrderByFoundAtAsc(user.getId()).stream().anyMatch(i -> id.equals(i.getInkId()));
            if (!owned) throw new IllegalStateException("아직 찾지 못한 잉크예요.");
        }
        pet.setInkLoadout(chosen, null, null);
        return view(pet);
    }

    @Transactional
    public String promptFor(User user, String stage) {
        Tamagotchi pet = tamagotchiRepository.findActiveByUserId(user.getId()).orElse(null);
        if (pet == null) return null;
        return LandCatalog.singleInkPrompt(singleInk(pet), stage, inkStyle);
    }

    @Transactional
    public String themeFor(User user) {
        Tamagotchi pet = tamagotchiRepository.findActiveByUserId(user.getId()).orElse(null);
        if (pet == null) return null;
        return LandCatalog.singleInkTheme(singleInk(pet));
    }

    private static String singleInk(Tamagotchi pet) {
        return pet.getInkMain() != null ? pet.getInkMain() : pet.getInkFamily1();
    }

    private Loadout view(Tamagotchi pet) {
        InkView main = LandCatalog.ink(pet.getInkMain()).map(InkView::of).orElse(null);
        List<InkView> families = java.util.stream.Stream.of(pet.getInkFamily1(), pet.getInkFamily2())
                .map(LandCatalog::ink).flatMap(java.util.Optional::stream).map(InkView::of).toList();
        return new Loadout(main, families);
    }

    private Tamagotchi pet(User user) {
        return tamagotchiRepository.findActiveByUserId(user.getId())
                .orElseThrow(() -> new IllegalStateException("끄적이가 없어요."));
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s;
    }
}
