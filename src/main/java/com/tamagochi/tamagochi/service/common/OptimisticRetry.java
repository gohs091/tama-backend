package com.tamagochi.tamagochi.service.common;

import com.tamagochi.tamagochi.exception.CodedException;
import jakarta.persistence.EntityManager;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.function.Supplier;

@Component
public class OptimisticRetry {

    static final int ATTEMPTS = 5;

    private final TransactionTemplate tx;
    private final EntityManager entityManager;

    public OptimisticRetry(PlatformTransactionManager transactionManager, EntityManager entityManager) {
        this.tx = new TransactionTemplate(transactionManager);
        this.entityManager = entityManager;
    }

    public <T> T run(Supplier<T> work) {
        for (int attempt = 1; ; attempt++) {
            try {
                return tx.execute(status -> work.get());
            } catch (ConcurrencyFailureException | DataIntegrityViolationException e) {
                if (attempt >= ATTEMPTS) throw new CodedException("BUSY", "요청이 겹쳤어요. 잠시 후 다시 해 주세요.");
                entityManager.clear();
            }
        }
    }
}
