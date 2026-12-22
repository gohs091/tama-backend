package com.tamagochi.tamagochi.service.storage;

import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
import com.tamagochi.tamagochi.service.tamagotchi.TamagotchiService;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class PetImageService {

    private final PetImageStore store;
    private final TamagotchiRepository tamagotchiRepository;
    private final TamagotchiService tamagotchiService;
    private final com.tamagochi.tamagochi.repository.user.UserRepository userRepository;
    private final com.tamagochi.tamagochi.service.character.DoodleSubjectService doodleSubjectService;

    @Transactional
    public void saveGenerated(String tossUserId, String stage, byte[] image) {
        if (!store.enabled() || tossUserId == null || tossUserId.isBlank() || image == null || image.length == 0) return;
        if (!stage.matches("baby|child|adult")) return;
        try {
            User user = userRepository.findByTossUserId(tossUserId).orElse(null);
            if (user == null) return;
            Tamagotchi pet = tamagotchiRepository.findActiveByUserId(user.getId()).orElse(null);
            if (pet == null) return;
            PetImage petImage = PetImage.fromBase64(java.util.Base64.getEncoder().encodeToString(image));
            String key = store.put(pet.getPublicId(), stage, petImage);
            pet.keepGeneratedImage(stage, key);
            log.info("만든 그림 저장 - user={}, pet={}, stage={}, bytes={}", user.getId(), pet.getPublicId(), stage, image.length);
        } catch (Exception e) {
            log.warn("만든 그림 저장 실패 - stage={}: {}", stage, e.getMessage());
        }
    }

    @Transactional
    public void saveGeneratedFacing(String tossUserId, String stage, String facing) {
        if (tossUserId == null || tossUserId.isBlank() || stage == null || !stage.matches("baby|child|adult")) return;
        try {
            User user = userRepository.findByTossUserId(tossUserId).orElse(null);
            if (user == null) return;
            tamagotchiRepository.findActiveByUserId(user.getId()).ifPresent(pet -> pet.keepGeneratedFacing(stage, facing));
        } catch (Exception e) {
            log.warn("그림 방향 저장 실패 - stage={}: {}", stage, e.getMessage());
        }
    }

    @Transactional
    public Tamagotchi fillFacing(User user, String clientFacing, String imageBase64) {
        Tamagotchi pet = tamagotchiRepository.findActiveByUserId(user.getId())
                .orElseThrow(() -> new IllegalStateException("다마고치가 존재하지 않습니다."));
        String stage = pet.currentStageName();
        if (stage == null || pet.getCurrentFacing() != null) return pet;
        boolean known = Tamagotchi.isFacing(clientFacing);
        String facing = known ? clientFacing : detectFacing(pet, imageBase64);
        if (facing != null) {
            pet.saveStageFacing(stage, facing);
            log.info("그림 방향 채움 - user={}, pet={}, stage={}, facing={}, 폰이 알려 줌={}", user.getId(), pet.getPublicId(), stage, facing, known);
        }
        return pet;
    }

    private String detectFacing(Tamagotchi pet, String imageBase64) {
        try {
            byte[] bytes;
            if (imageBase64 != null && !imageBase64.isBlank()) {
                bytes = PetImage.fromBase64(imageBase64).bytes();
            } else {
                String url = PetImageUrls.of(pet.getCurrentImageKey());
                if (url == null) return null;
                var response = java.net.http.HttpClient.newHttpClient().send(
                        java.net.http.HttpRequest.newBuilder(java.net.URI.create(url)).timeout(java.time.Duration.ofSeconds(10)).build(),
                        java.net.http.HttpResponse.BodyHandlers.ofByteArray());
                if (response.statusCode() != 200) return null;
                bytes = response.body();
            }
            return doodleSubjectService.facing(bytes).orElse(null);
        } catch (Exception e) {
            log.warn("그림 방향 분석 실패 - pet={}: {}", pet.getPublicId(), e.getMessage());
            return null;
        }
    }

    @Transactional
    public void saveImage(User user, String stage, String imageBase64) {
        if (!store.enabled()) {
            if ("sketch".equals(stage)) return;
            tamagotchiService.saveImage(user, stage, imageBase64);
            return;
        }
        Tamagotchi pet = tamagotchiRepository.findActiveByUserId(user.getId())
                .orElseThrow(() -> new IllegalStateException("다마고치가 존재하지 않습니다."));
        PetImage image = PetImage.fromBase64(imageBase64);
        String key = store.put(pet.getPublicId(), stage, image);
        pet.saveStageImageKey(stage, key);
        log.info("끄적이 그림 저장 - user={}, pet={}, stage={}, bytes={}", user.getId(), pet.getPublicId(), stage, image.bytes().length);
    }
}
