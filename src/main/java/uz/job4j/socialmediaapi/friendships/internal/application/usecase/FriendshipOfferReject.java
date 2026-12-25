package uz.job4j.socialmediaapi.friendships.internal.application.usecase;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import uz.job4j.socialmediaapi.friendships.internal.application.model.FriendshipOfferRejectCommand;
import uz.job4j.socialmediaapi.friendships.internal.application.port.FriendshipOfferRepository;
import uz.job4j.socialmediaapi.friendships.internal.application.port.model.UpdateFriendshipOfferStatusRequest;
import uz.job4j.socialmediaapi.friendships.internal.application.service.FriendshipOfferDecisionErrors;
import uz.job4j.socialmediaapi.friendships.internal.application.service.ProcessLog;
import uz.job4j.socialmediaapi.friendships.internal.domain.exception.FriendshipOfferActorMismatchException;
import uz.job4j.socialmediaapi.friendships.internal.domain.exception.FriendshipOfferAlreadyAcceptedException;
import uz.job4j.socialmediaapi.friendships.internal.domain.exception.FriendshipOfferNotFoundException;
import uz.job4j.socialmediaapi.friendships.internal.domain.model.FriendshipOfferStatus;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

/**
 * Отклонение заявки в друзья, см. «3. Отклонение заявки» в {@code docs/process/friendship_transitions.puml}.
 *
 * <p>Меняется только статус: дружба не создаётся, подписка отправителя на получателя остаётся.
 * Статус меняется одним условным {@code UPDATE} (заявка ещё {@code PENDING}, действует её получатель):
 * из одновременных решений по одной заявке записывает ровно одно; повтор того же решения — успех без записей.
 *
 * <p>После фиксации транзакции в журнал пишется событие об отклонении ({@link ProcessLog}); повтор его не пишет.
 */
@Service
@RequiredArgsConstructor
public class FriendshipOfferReject {

    /** Хранилище заявок в друзья. */
    private final FriendshipOfferRepository friendshipOfferRepository;

    /** Выбирает ошибку, если заявку не удалось отклонить. */
    private final FriendshipOfferDecisionErrors decisionErrors;

    /** Источник времени решения. */
    private final Clock clock;

    /** Пишет событие процесса после фиксации транзакции. */
    private final ProcessLog processLog;

    /**
     * Отклоняет заявку в статусе {@code PENDING}. Повтор для уже отклонённой заявки — успех без записей.
     *
     * @param command заявка и пользователь, который её отклоняет
     * @throws FriendshipOfferNotFoundException        заявки нет
     * @throws FriendshipOfferActorMismatchException   отклоняет не получатель заявки
     * @throws FriendshipOfferAlreadyAcceptedException заявка уже принята
     */
    @Transactional
    public void reject(FriendshipOfferRejectCommand command) {
        Instant now = clock.instant();
        UpdateFriendshipOfferStatusRequest request = new UpdateFriendshipOfferStatusRequest(
                command.offerId(), command.actorId(), FriendshipOfferStatus.REJECTED, now
        );
        if (friendshipOfferRepository.updateStatusIfPending(request).isEmpty()) {
            Optional<RuntimeException> failure = decisionErrors.failure(
                    command.offerId(), command.actorId(), FriendshipOfferStatus.REJECTED, now);
            if (failure.isPresent()) {
                throw failure.get();
            }
            return;
        }
        processLog.rejected(command.actorId(), command.offerId());
    }
}
