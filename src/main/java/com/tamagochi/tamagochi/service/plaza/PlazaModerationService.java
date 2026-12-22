package com.tamagochi.tamagochi.service.plaza;

import com.tamagochi.tamagochi.domain.plaza.PlazaBlock;
import com.tamagochi.tamagochi.domain.plaza.PlazaReport;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.repository.plaza.PlazaBlockRepository;
import com.tamagochi.tamagochi.repository.plaza.PlazaMuteRepository;
import com.tamagochi.tamagochi.repository.plaza.PlazaReportRepository;
import com.tamagochi.tamagochi.repository.user.UserRepository;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.stream.Collectors;

@Slf4j
@Service
public class PlazaModerationService implements PlazaService.Moderation {

    private final PlazaService plazaService;
    private final UserRepository userRepository;
    private final PlazaBlockRepository blockRepository;
    private final PlazaReportRepository reportRepository;
    private final PlazaMuteRepository muteRepository;
    static final int QUEUE_MAX = 10_000;
    private final ExecutorService executor;

    @org.springframework.beans.factory.annotation.Autowired
    public PlazaModerationService(PlazaService plazaService, UserRepository userRepository, PlazaBlockRepository blockRepository,
                                  PlazaReportRepository reportRepository, PlazaMuteRepository muteRepository) {
        this(plazaService, userRepository, blockRepository, reportRepository, muteRepository,
                PlazaHuntRunner.boundedExecutor("plaza-moderation", QUEUE_MAX));
    }

    PlazaModerationService(PlazaService plazaService, UserRepository userRepository, PlazaBlockRepository blockRepository,
                           PlazaReportRepository reportRepository, PlazaMuteRepository muteRepository, ExecutorService executor) {
        this.executor = executor;
        this.plazaService = plazaService;
        this.userRepository = userRepository;
        this.blockRepository = blockRepository;
        this.reportRepository = reportRepository;
        this.muteRepository = muteRepository;
    }

    @PostConstruct
    void install() {
        plazaService.setModeration(this);
    }

    @PreDestroy
    void stop() {
        executor.shutdown();
        try {
            if (!executor.awaitTermination(5, java.util.concurrent.TimeUnit.SECONDS)) log.warn("광장 차단 · 신고 저장이 5초 안에 끝나지 않음");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public void block(long userId, String targetCode, boolean on) {
        try {
            executor.execute(() -> {
                try {
                    saveBlock(userId, targetCode, on);
                } catch (Exception e) {
                    log.warn("광장 차단 저장 실패 - user: {}, on: {}", userId, on, e);
                }
            });
        } catch (RejectedExecutionException e) {
            log.warn("광장 차단 저장이 밀려 버림 - user: {}", userId);
        }
    }

    @Override
    public void report(long reporterId, String targetCode, String why, List<String> lines, String roomKey) {
        try {
            executor.execute(() -> {
                try {
                    saveReport(reporterId, targetCode, why, lines, roomKey);
                } catch (Exception e) {
                    log.warn("광장 신고 저장 실패 - reporter: {}", reporterId, e);
                }
            });
        } catch (RejectedExecutionException e) {
            log.warn("광장 신고 저장이 밀려 버림 - reporter: {}", reporterId);
        }
    }

    public void saveBlock(long userId, String targetCode, boolean on) {
        User target = targetCode == null || targetCode.isBlank() ? null : userRepository.findByUserCode(targetCode).orElse(null);
        if (target == null || target.getId().equals(userId)) return;
        if (!on) {
            blockRepository.deleteByUserIdAndBlockedUserId(userId, target.getId());
            return;
        }
        if (blockRepository.existsByUserIdAndBlockedUserId(userId, target.getId())) return;
        try {
            blockRepository.saveAndFlush(new PlazaBlock(userId, target.getId()));
        } catch (DataIntegrityViolationException e) {
        }
    }

    @Transactional
    public void saveReport(long reporterId, String targetCode, String why, List<String> lines, String roomKey) {
        User target = targetCode == null || targetCode.isBlank() ? null : userRepository.findByUserCode(targetCode).orElse(null);
        if (target == null || target.getId().equals(reporterId)) return;
        reportRepository.save(new PlazaReport(reporterId, target.getId(), why, String.join("\n", lines), roomKey));
    }

    @Transactional(readOnly = true)
    public Set<String> blockedCodes(long userId) {
        List<Long> ids = blockRepository.findByUserId(userId).stream().map(PlazaBlock::getBlockedUserId).toList();
        return userRepository.findAllById(ids).stream().map(User::getUserCode).filter(c -> c != null).collect(Collectors.toSet());
    }

    @Transactional(readOnly = true)
    public long mutedUntil(long userId) {
        return muteRepository.findById(userId).map(m -> m.getUntil().toEpochMilli()).orElse(0L);
    }
}
