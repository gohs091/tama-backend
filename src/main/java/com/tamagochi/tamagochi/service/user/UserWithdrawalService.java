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

/**
 * 탈퇴(내 정보 지우기). 되돌릴 수 없다.
 *
 * 지우는 것: 토스 계정과의 연결 · 닉네임(과 바꾼 기록) · 그린 그림과 그 그림으로 만든 그림(끄적이 · 나만의 끄적이 · 잉크 모습, S3 파일까지)
 * · 그림 분석 기록 · 광장의 차단 · 채팅 제한 · 다녀간 기록.
 * 남기는 것: 결제 기록(지갑 내역 · 화가 회원: 전자상거래법 5년)과 신고 기록(분쟁 처리 3년), 그리고 누구의 것인지 알 수 없게 된 게임 기록.
 * 유저 행은 지우지 않고 묘비로 남긴다({@link User#withdraw}): 결제 기록이 이 유저 번호를 가리키고, 유저 코드로 지난 결제 문의에 답해야 해서다.
 *
 * 같은 토스 계정으로 다시 들어오면 새 유저로 처음부터 시작한다 (남은 잉크 · 끄적이는 돌아오지 않는다).
 */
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
    private final AwayStateRepository awayStateRepository;
    private final PainterMembershipRepository membershipRepository;
    private final PetImageStore petImageStore;
    private final Clock clock;

    /** 알 속 밑그림 보관 (나만의 끄적이가 켜져 있을 때만 쓰이지만 표는 늘 있다). 테스트는 끼우지 않아도 된다 */
    private com.tamagochi.tamagochi.repository.owndoodle.EggSketchRepository eggSketchRepository;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void useEggSketches(com.tamagochi.tamagochi.repository.owndoodle.EggSketchRepository eggSketchRepository) {
        this.eggSketchRepository = eggSketchRepository;
    }

    /** 탈퇴 결과: 그림을 지운 끄적이 수(나만의 끄적이 · 잉크 모습 포함)와 S3 에서 지울 그림 묶음 수 */
    public record Result(int pets, int imageSets) {
    }

    /**
     * 자동 결제가 켜진 화가 회원이면 거절한다: 탈퇴해도 토스의 정기결제는 계속 청구되므로 먼저 해지해야 한다.
     * 해지했지만 기간이 남은 회원은 탈퇴할 수 있다 (남은 기간의 혜택은 사라진다).
     */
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

        // 그림이 올라간 자리(public/pets/{publicId}/): 지금 끄적이 · 예전에 키운 끄적이(모습 기록에 남은 id) · 나만의 끄적이 · 잉크 모습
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

        // 닉네임 기록 · 광장에 남은 것
        nicknameHistoryRepository.deleteByUserId(userId);
        if (eggSketchRepository != null) eggSketchRepository.deleteByUserId(userId);   // 첫날 그린(또는 사진으로 만든) 알 속 밑그림
        plazaBlockRepository.deleteByUserIdOrBlockedUserId(userId, userId);
        friendshipRepository.deleteByUserIdOrFriendUserId(userId, userId);   // 친구: 내가 든 줄과 나를 든 줄
        friendTreatRepository.deleteByGiverIdOrReceiverId(userId, userId);   // 친구에게 덤으로 먹인 기록
        friendNoteRepository.deleteByFromUserIdOrToUserId(userId, userId);   // 친구와 주고받은 한마디
        plazaVisitRepository.deleteByUserId(userId);
        awayStateRepository.deleteByUserId(userId);   // 하루 이야기 (만난 끄적이들의 이름 · 그림 주소가 적혀 있다)
        if (plazaMuteRepository.existsById(userId)) plazaMuteRepository.deleteById(userId);

        user.withdraw(now);
        userRepository.save(user);

        // S3 의 그림은 DB 가 확정된 뒤에 지운다 (되돌려졌는데 그림만 사라지는 일이 없게). 실패는 로그에 남는다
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
