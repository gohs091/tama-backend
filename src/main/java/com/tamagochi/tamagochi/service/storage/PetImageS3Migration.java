package com.tamagochi.tamagochi.service.storage;

import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;

@Component
@Order(2)
@Slf4j
public class PetImageS3Migration implements ApplicationRunner {

    private static final int BATCH = 20;

    private final PetImageStore store;
    private final TamagotchiRepository repository;
    private final TransactionTemplate tx;
    private final boolean migrate;

    public PetImageS3Migration(PetImageStore store, TamagotchiRepository repository, TransactionTemplate tx,
                               @Value("${storage.s3.migrate:false}") boolean migrate) {
        this.store = store;
        this.repository = repository;
        this.tx = tx;
        this.migrate = migrate;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!store.enabled() || !migrate) return;
        Thread t = new Thread(this::migrateAll, "pet-image-s3-migration");
        t.setDaemon(true);
        t.start();
    }

    void migrateAll() {
        long after = 0;
        int moved = 0, failed = 0;
        log.info("끄적이 그림 S3 이전 시작");
        while (true) {
            List<Long> ids = repository.findIdsWithBase64Images(after, PageRequest.of(0, BATCH));
            if (ids.isEmpty()) break;
            for (Long id : ids) {
                after = id;
                try {
                    Integer n = tx.execute(s -> migrateOne(id));
                    moved += n == null ? 0 : n;
                } catch (Exception e) {
                    failed++;
                    log.warn("끄적이 그림 S3 이전 실패 - pet id={}: {}", id, e.getMessage());
                }
            }
        }
        log.info("끄적이 그림 S3 이전 끝 - 옮긴 그림 {}장, 실패 {}마리", moved, failed);
    }

    int migrateOne(Long id) {
        Tamagotchi pet = repository.findById(id).orElse(null);
        if (pet == null) return 0;
        pet.assignPublicIdIfMissing();
        int n = 0;
        n += move(pet, "baby", pet.getBabyImageBase64());
        n += move(pet, "child", pet.getChildImageBase64());
        n += move(pet, "adult", pet.getAdultImageBase64());
        return n;
    }

    private int move(Tamagotchi pet, String stage, String base64) {
        if (base64 == null || base64.isBlank()) return 0;
        String key = store.put(pet.getPublicId(), stage, PetImage.fromBase64(base64));
        pet.saveStageImageKey(stage, key);
        return 1;
    }
}
