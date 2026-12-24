package com.tamagochi.tamagochi.service.user;

import com.tamagochi.tamagochi.domain.inklook.InkLook;
import com.tamagochi.tamagochi.domain.owndoodle.OwnDoodle;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.repository.character.DoodleOriginRepository;
import com.tamagochi.tamagochi.repository.inklook.InkLookRepository;
import com.tamagochi.tamagochi.repository.membership.PainterMembershipRepository;
import com.tamagochi.tamagochi.repository.owndoodle.OwnDoodleRepository;
import com.tamagochi.tamagochi.repository.plaza.PlazaBlockRepository;
import com.tamagochi.tamagochi.repository.plaza.PlazaMuteRepository;
import com.tamagochi.tamagochi.repository.tamagotchi.PetFormRepository;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
import com.tamagochi.tamagochi.repository.away.AwayStateRepository;
import com.tamagochi.tamagochi.repository.usage.PlazaVisitRepository;
import com.tamagochi.tamagochi.repository.usage.UsageEventRepository;
import com.tamagochi.tamagochi.repository.user.NicknameHistoryRepository;
import com.tamagochi.tamagochi.repository.user.UserRepository;
import com.tamagochi.tamagochi.service.storage.PetImageStore;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
@Slf4j
public class UserWithdrawalService {

    private final UserRepository userRepository;
    private final TamagotchiRepository tamagotchiRepository;
    private final PetFormRepository petFormRepository;
    private final OwnDoodleRepository ownDoodleRepository;
    private final InkLookRepository inkLookRepository;
    private final DoodleOriginRepository doodleOriginRepository;
    private final NicknameHistoryRepository nicknameHistoryRepository;
    private final PlazaBlockRepository plazaBlockRepository;
    private final com.tamagochi.tamagochi.repository.friend.FriendshipRepository friendshipRepository;
    private final com.tamagochi.tamagochi.repository.friend.FriendTreatRepository friendTreatRepository;
    private final com.tamagochi.tamagochi.repository.friend.FriendNoteRepository friendNoteRepository;
    private final PlazaMuteRepository plazaMuteRepository;
    private final PlazaVisitRepository plazaVisitRepository;
    private final UsageEventRepository usageEventRepository;
    private final AwayStateRepository awayStateRepository;
    private final PainterMembershipRepository membershipRepository;
    private final com.tamagochi.tamagochi.repository.owndoodle.EggSketchRepository eggSketchRepository;
    private final PetImageStore petImageStore;
    private final Clock clock;

    public record Result(int pets, int imageSets) {
    }

    @Transactional
    public Result withdraw(User user) {
        LocalDateTime now = LocalDateTime.now(clock);
        Long userId = user.getId();
        String tossUserId = user.getTossUserId();
        boolean renewing = membershipRepository.findByUserIdOrderByCreatedAtDesc(userId).stream()
                .anyMatch(m -> m.isAccessible(now) && m.isAutoRenew());
        if (renewing) {
            throw new IllegalStateException("화가 회원 자동 결제가 켜져 있어요. 토스에서 먼저 해지한 뒤 탈퇴해 주세요.");
        }

        Set<String> publicIds = new LinkedHashSet<>();
        List<Tamagotchi> pets = tamagotchiRepository.findAllByUserId(userId);
        for (Tamagotchi pet : pets) {
            if (pet.getPublicId() != null) publicIds.add(pet.getPublicId());
            pet.eraseForWithdrawal();
        }
        publicIds.addAll(petFormRepository.findPetPublicIdsByUserId(userId));
        List<OwnDoodle> ownDoodles = ownDoodleRepository.findByUserIdOrderByIdDesc(userId);
        ownDoodles.forEach(d -> { if (d.getPublicId() != null) publicIds.add(d.getPublicId()); });
        List<InkLook> inkLooks = inkLookRepository.findByUserId(userId);
        inkLooks.forEach(l -> { if (l.getPublicId() != null) publicIds.add(l.getPublicId()); });
        publicIds.remove(null);
        ownDoodleRepository.deleteAll(ownDoodles);
        inkLookRepository.deleteAll(inkLooks);
        doodleOriginRepository.findByTossUserId(tossUserId).ifPresent(doodleOriginRepository::delete);

        nicknameHistoryRepository.deleteByUserId(userId);
        eggSketchRepository.deleteByUserId(userId);
        plazaBlockRepository.deleteByUserIdOrBlockedUserId(userId, userId);
        friendshipRepository.deleteByUserIdOrFriendUserId(userId, userId);
        friendTreatRepository.deleteByGiverIdOrReceiverId(userId, userId);
        friendNoteRepository.deleteByFromUserIdOrToUserId(userId, userId);
        plazaVisitRepository.deleteByUserId(userId);
        usageEventRepository.deleteAllOfUser(userId);
        awayStateRepository.deleteByUserId(userId);
        if (plazaMuteRepository.existsById(userId)) plazaMuteRepository.deleteById(userId);

        user.withdraw(now);
        userRepository.save(user);

        List<String> toDelete = List.copyOf(publicIds);
        Runnable deleteImages = () -> {
            int files = petImageStore.deleteAll(toDelete);
            log.info("탈퇴 그림 지움 - user={}, 묶음 {}개, 파일 {}개", userId, toDelete.size(), files);
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    deleteImages.run();
                }
            });
        } else {
            deleteImages.run();
        }

        log.info("탈퇴 - user={}, code={}, 끄적이 {}마리, 나만의 끄적이 {}마리, 잉크 모습 {}개", userId, user.getUserCode(), pets.size(), ownDoodles.size(), inkLooks.size());
        return new Result(pets.size() + ownDoodles.size() + inkLooks.size(), toDelete.size());
    }
}
